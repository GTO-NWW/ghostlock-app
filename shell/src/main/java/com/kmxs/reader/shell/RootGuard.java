package com.kmxs.reader.shell;

import android.content.Context;
import android.os.Process;
import android.util.Log;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * 纯 root 的“反冻结/反清理”加固。
 *
 * <p>为什么需要：HyperOS 的 Greeze（system_server 里的 {@code com.miui.server.greeze}）会把后台进程冻进
 * {@code /sys/fs/cgroup/apps/uid_X/pid_Y} 并写 {@code cgroup.freeze=1}，另外还有 binder 冻结、
 * 安全中心/桌面的一键清理 {@code killBackgroundProcesses}。
 *
 * <p>做法：
 * <ul>
 *   <li>把本进程和抓包进程挪到自建的 {@code /sys/fs/cgroup/sys_keep}。Greeze 只按
 *       {@code apps/uid_X/pid_Y} 写 freeze 文件，写不到我们 → 冻不住；</li>
 *   <li>把包名写进 {@code MILLET_NO_RESTRICT_APP}，让 Greeze 的 PolicyMaker 直接判 CANNOT_FREEZE，
 *       连 binder 冻结都不会做；</li>
 *   <li>用 root 常驻 watchdog 定时重新归位、解冻、压 oom、被杀后拉起进程。</li>
 * </ul>
 */
public final class RootGuard {

    private static final String TAG = TmpShellProcess.TAG;
    /** 抓包二进制/脚本的落盘目录（普通 app 无法 ls /data/local/tmp，再加点开头更低调）。 */
    public static final String BIN_DIR = "/data/local/tmp/.g";
    /** 自建 cgroup 名字，别用 ghost_ 这类好猜的前缀。 */
    static final String KEEP_DIR = "/sys/fs/cgroup/sys_keep";
    private static final String WATCHDOG = BIN_DIR + "/k.sh";
    private static final String WATCHDOG_LOG = BIN_DIR + "/k.log";
    private static final String WATCHDOG_NAME = BIN_DIR + "/k.name";
    private static final String WATCHDOG_PID = BIN_DIR + "/k.pid";
    private static final long LOG_LIMIT = 256L * 1024L;
    private static final long TICK_MS = 30_000L;

    /**
     * 总开关：为 false 时只做一次性加固（白名单 + cgroup 归位），不常驻 watchdog、
     * 也不做定时自愈。改回 true 即可恢复。
     */
    public static final boolean WATCHDOG_ENABLED = false;

    private static volatile boolean tickerStarted;

    private RootGuard() {
    }

    /**
     * 记下这次要跑哪个二进制，并让 watchdog 盯着它。
     */
    public static void rememberProfile(Context context, LaunchProfile profile) {
        if (profile == null) {
            return;
        }
        profile.save(context);
        installAsync(context);
    }

    /**
     * 每次主进程启动都跑一遍：加白名单、建 cgroup、归位自己；watchdog 打开时再把它拉起来。
     */
    public static void installAsync(Context context) {
        Context app = context.getApplicationContext();
        String pkg = app.getPackageName();
        if (!isSafePackage(pkg)) {
            return;
        }
        LaunchProfile profile = LaunchProfile.load(app);
        String watchName = profile == null ? TmpShellProcess.DEFAULT_NAME : profile.name;
        int uid = Process.myUid();
        long self = Process.myPid();
        String script = hardeningScript(pkg, uid, self);
        if (WATCHDOG_ENABLED) {
            script += watchdogScript(pkg, uid)
                    + "echo " + quote(watchName) + " > " + WATCHDOG_NAME + "\n"
                    + watchdogLaunch(watchName);
        } else {
            script += watchdogStop();
        }
        final String payload = script;
        new Thread(() -> {
            try {
                TmpShellProcess.ExecResult result = TmpShellProcess.execOnce(payload);
                Log.i(TAG, "root guard code=" + result.code + "\n" + result.output.trim());
            } catch (IOException e) {
                Log.w(TAG, "root guard failed", e);
            }
        }, "root-guard").start();
        if (WATCHDOG_ENABLED) {
            startTicker(app);
        }
    }

    /**
     * 把某个 pid 归位到 ghost_keep。抓包进程调用时额外压低 oom_score_adj。
     */
    public static void adoptAsync(long pid, boolean lowOom) {
        if (pid <= 0) {
            return;
        }
        String script = ""
                + "KEEP=" + KEEP_DIR + "\n"
                + "mkdir -p \"$KEEP\" 2>/dev/null\n"
                + "echo 0 > \"$KEEP/cgroup.freeze\" 2>/dev/null\n"
                + "[ -d /proc/" + pid + " ] || exit 0\n"
                + "echo " + pid + " > \"$KEEP/cgroup.procs\" 2>/dev/null\n"
                + (lowOom ? "echo -1000 > /proc/" + pid + "/oom_score_adj 2>/dev/null\n" : "")
                + "echo GUARD_ADOPT_OK\n";
        new Thread(() -> {
            try {
                TmpShellProcess.execOnce(script);
            } catch (IOException e) {
                Log.w(TAG, "adopt failed pid=" + pid, e);
            }
        }, "root-adopt").start();
    }

    /**
     * 定期自查：cgroup 被系统挪回去就再挪回来；抓包进程没了就按上次配置重启。
     */
    public static void startTicker(Context context) {
        if (!WATCHDOG_ENABLED || tickerStarted) {
            return;
        }
        tickerStarted = true;
        Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(TICK_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                try {
                    tick(app);
                } catch (Exception e) {
                    Log.w(TAG, "guard tick failed", e);
                }
            }
        }, "root-guard-ticker");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * app 进程被杀后重新拉起：只在“用户点过启动”之后才做，避免无条件自启。
     */
    public static void resumeIfNeeded(Context context) {
        Context app = context.getApplicationContext();
        LaunchProfile profile = LaunchProfile.load(app);
        if (profile == null || !profile.active) {
            return;
        }
        TmpShellProcess shell = TmpShellProcess.get();
        if (shell.isAlive()) {
            return;
        }
        if (System.currentTimeMillis() - shell.lastStartAt() < 10_000L) {
            return;
        }
        Log.i(TAG, "resume " + profile.name);
        shell.startFrom(profile);
    }

    private static void tick(Context app) {
        String cgroup = readOwnCgroup();
        if (cgroup != null && !cgroup.contains(KEEP_DIR)) {
            adoptAsync(Process.myPid(), false);
        }
        LaunchProfile profile = LaunchProfile.load(app);
        if (profile == null || !profile.active) {
            return;
        }
        TmpShellProcess shell = TmpShellProcess.get();
        if (!shell.isAlive()) {
            resumeIfNeeded(app);
            return;
        }
        // 长驻进程 pid 变了（被重启过）时补一次归位
        long pid = shell.currentPid();
        if (pid > 0 && pid != shell.lastAdoptedPid()) {
            shell.markAdopted(pid);
            adoptAsync(pid, true);
        }
    }

    private static String readOwnCgroup() {
        try {
            byte[] bytes = Files.readAllBytes(Paths.get("/proc/self/cgroup"));
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private static String hardeningScript(String pkg, int uid, long self) {
        return ""
                + "KEEP=" + KEEP_DIR + "\n"
                + "PKG=" + quote(pkg) + "\n"
                + "mkdir -p \"$KEEP\" " + BIN_DIR + " 2>/dev/null\n"
                + "rmdir /sys/fs/cgroup/ghost_keep 2>/dev/null\n"
                + "[ -f " + WATCHDOG_LOG + " ] && [ $(wc -c < " + WATCHDOG_LOG + " 2>/dev/null || echo 0) -gt " + LOG_LIMIT + " ] && : > " + WATCHDOG_LOG + "\n"
                // 1. 进 Greeze 的“无限制”名单（合并，不覆盖已有内容）
                + "CUR=$(settings get system MILLET_NO_RESTRICT_APP 2>/dev/null)\n"
                + "[ \"$CUR\" = \"null\" ] && CUR=\"\"\n"
                + "case \",$CUR,\" in\n"
                + "  *\",$PKG,\"*) ;;\n"
                + "  *) if [ -z \"$CUR\" ]; then NEW=\"$PKG\"; else NEW=\"$CUR,$PKG\"; fi\n"
                + "     settings put system MILLET_NO_RESTRICT_APP \"$NEW\" ;;\n"
                + "esac\n"
                // 2. SSRU VIP，别被资源预算掐
                + "cmd ssru set-vip 0 \"$PKG\" true >/dev/null 2>&1\n"
                // 3. 后台/待机白名单
                + "appops set \"$PKG\" RUN_IN_BACKGROUND allow >/dev/null 2>&1\n"
                + "appops set \"$PKG\" RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1\n"

                + "dumpsys deviceidle whitelist +\"$PKG\" >/dev/null 2>&1\n"
                + "cmd deviceidle whitelist +\"$PKG\" >/dev/null 2>&1\n"
                + "am set-inactive \"$PKG\" false >/dev/null 2>&1\n"
                + "am set-standby-bucket \"$PKG\" active >/dev/null 2>&1\n"
                // 4. 自己和 app 挪进 keep cgroup，并压 oom
                + "echo 0 > \"$KEEP/cgroup.freeze\" 2>/dev/null\n"
                + "echo $$ > \"$KEEP/cgroup.procs\" 2>/dev/null\n"
                + "echo " + self + " > \"$KEEP/cgroup.procs\" 2>/dev/null\n"
                + "echo -900 > /proc/" + self + "/oom_score_adj 2>/dev/null\n"
                + "echo GUARD_HARDEN_OK\n";
    }

    private static String watchdogScript(String pkg, int uid) {
        String script = ""
                + "#!/system/bin/sh\n"
                + "# 由 RootGuard 生成，别手改\n"
                + "PKG=" + quote(pkg) + "\n"
                + "APP_UID=" + uid + "\n"
                + "NAME_FILE=" + WATCHDOG_NAME + "\n"
                + "KEEP=" + KEEP_DIR + "\n"
                + "mkdir -p " + BIN_DIR + " 2>/dev/null\n"
                + "echo $$ > " + WATCHDOG_PID + "\n"
                + "trap 'rm -f " + WATCHDOG_PID + "' EXIT\n"
                + "mkdir -p \"$KEEP\" 2>/dev/null\n"
                + "echo $$ > \"$KEEP/cgroup.procs\" 2>/dev/null\n"
                + "echo -1000 > /proc/$$/oom_score_adj 2>/dev/null\n"
                + "adopt() {\n"
                + "  [ -d \"/proc/$1\" ] || return 0\n"
                + "  case \"$(cat /proc/$1/cgroup 2>/dev/null)\" in\n"
                + "    *\"$KEEP\"*) echo 0 > \"$KEEP/cgroup.freeze\" 2>/dev/null ;;\n"
                + "    *) echo \"$1\" > \"$KEEP/cgroup.procs\" 2>/dev/null ;;\n"
                + "  esac\n"
                + "}\n"
                + "i=0\n"
                + "miss=0\n"
                + "while :; do\n"
                + "  i=$((i + 1))\n"
                + "  [ \"$(cat \"$KEEP/cgroup.freeze\" 2>/dev/null)\" = \"1\" ] && echo 0 > \"$KEEP/cgroup.freeze\" 2>/dev/null\n"
                + "  pids=$(pidof \"$PKG\" 2>/dev/null)\n"
                + "  if [ -z \"$pids\" ]; then\n"
                + "    miss=$((miss + 1))\n"
                + "  else\n"
                + "    miss=0\n"
                + "    for p in $pids; do\n"
                + "      adopt \"$p\"\n"
                + "      echo -900 > /proc/$p/oom_score_adj 2>/dev/null\n"
                + "      f=/sys/fs/cgroup/apps/uid_${APP_UID}/pid_${p}/cgroup.freeze\n"
                + "      if [ -r \"$f\" ] && [ \"$(cat \"$f\" 2>/dev/null)\" = \"1\" ]; then\n"
                + "        cmd greezer thpid \"$p\" \"$APP_UID\" >/dev/null 2>&1\n"
                + "      fi\n"
                + "    done\n"
                + "  fi\n"
                + "  name=$(cat \"$NAME_FILE\" 2>/dev/null)\n"
                + "  if [ -n \"$name\" ]; then\n"
                + "    for p in $(pidof \"$name\" 2>/dev/null); do\n"
                + "      adopt \"$p\"\n"
                + "      echo -1000 > /proc/$p/oom_score_adj 2>/dev/null\n"
                + "    done\n"
                + "  fi\n"
                + "  if [ $((i % 4)) -eq 0 ]; then\n"
                + "    am set-standby-bucket \"$PKG\" active >/dev/null 2>&1\n"
                + "  fi\n"
                + "  if [ \"$miss\" -ge 3 ]; then\n"
                + "    am start --user 0 -n \"$PKG/.bubble.BubbleTrampoline\" --activity-no-animation --activity-exclude-from-recents >/dev/null 2>&1\n"
                + "    miss=0\n"
                + "    sleep 10\n"
                + "  fi\n"
                + "  sleep 15\n"
                + "done\n";

        return ""
                + "cat > " + WATCHDOG + " <<'GHOST_GUARD_EOF'\n"
                + script
                + "GHOST_GUARD_EOF\n"
                + "chmod 700 " + WATCHDOG + "\n";
    }

    /**
     * 关掉 watchdog：连上一版（ghost_keep.sh）留下的实例一起收掉。
     */
    private static String watchdogStop() {
        return ""
                + "for p in $(pgrep -f \"^sh " + WATCHDOG + "\") $(pgrep -f \"^sh /data/local/tmp/ghost_keep.sh\"); do\n"
                + "  kill \"$p\" >/dev/null 2>&1\n"
                + "done\n"
                + "rm -f " + WATCHDOG_PID + "\n"
                + "echo GUARD_WATCHDOG_OFF\n";
    }

    /**
     * 脚本内容每次启动都可能变，所以直接杀掉旧 watchdog 再起一个，避免跑到旧逻辑。
     */
    private static String watchdogLaunch(String watchName) {
        return ""
                + "for p in $(pgrep -f \"^sh " + WATCHDOG + "\") $(pgrep -f \"^sh /data/local/tmp/ghost_keep.sh\"); do\n"
                + "  kill \"$p\" >/dev/null 2>&1\n"
                + "done\n"
                + "echo \"--- $(date) start watchdog \" >> " + WATCHDOG_LOG + "\n"
                + "setsid sh " + WATCHDOG + " >>" + WATCHDOG_LOG + " 2>&1 &\n"
                + "echo GUARD_WATCHDOG_OK\n";
    }

    private static boolean isSafePackage(String pkg) {
        return pkg != null && pkg.matches("[A-Za-z0-9_.]+");
    }

    private static String quote(String value) {
        if (value == null) {
            return "''";
        }
        return "'" + value.replace("'", "'\\''") + "'";
    }
}
