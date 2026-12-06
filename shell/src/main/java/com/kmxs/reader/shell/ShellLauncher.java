package com.kmxs.reader.shell;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import com.alibaba.fastjson.JSONArray;
import com.kmxs.reader.ShellApp;
import com.kmxs.reader.bubble.BubbleGrants;
import com.kmxs.reader.log.GhostLogDispatcher;
import com.kmxs.reader.log.GhostLogSink;
import com.mmbox.xbrowser.api.Bubbles;
import com.mmbox.xbrowser.api.IBridgeClient;
import com.mmbox.xbrowser.api.ILauncher;
import com.mmbox.xbrowser.api.Launchers;
import com.mmbox.xbrowser.api.PokerPlatform;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * {@link ILauncher} 的壳层实现：把原先 {@code ShellMainActivity#onStartWPK} /
 * {@code #onStartAA} 里的流程搬出来，去掉对 Activity 的依赖，并补上「启动结果」。
 *
 * <p>搬出来的四件事：
 * <ul>
 *   <li>{@code Context} 一律取 {@link ShellApp#context()}，不再由界面传入；</li>
 *   <li>日志走 {@link ShellApp#getAppLog()}（dispatcher），界面只是它的一个 {@code extraLog}
 *       订阅者——界面不在时日志照旧进文件，界面在时照旧显示在日志区；</li>
 *   <li>生命周期判断从 {@code isFinishing()} 改成「进程还在，本类就是单例」；</li>
 *   <li>耗时部分（资源拷贝、profile 落盘、{@code su} 预处理、{@code stop}）在自己的
 *       {@code shell-launch} 线程上跑，{@link ILauncher.Callback} 由进程真实事件
 *       （{@code onStarted} / {@code onError}）或超时触发，且只回报一次。</li>
 * </ul>
 */
public final class ShellLauncher implements ILauncher {

    private static final String AA_BIN_NAME = "android-unitywebrequest-capture";
    private static final String AA_LOG_PATH = "/sdcard/Download/log13.txt";
    //    private static final String AA_API_URL = "http://192.168.9.101:9002/shadow/getInstanceIdToken/fire";
    private static final String AA_API_URL = "ws://192.168.9.101:9002/pilot/8888888";

    private static final String AA_SCAN_PKG = "com.plusaa.amula";

    /**
     * 平台标识由 :drta 的 PokerPlatform 定义，这里是壳侧的一份字符串拷贝（不反向依赖）。
     */
    private static final String PLATFORM_WPK = "we_poker_android";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "shell-launch");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * 由主线程（气泡按钮）与 {@code shell-launch} 线程（启动流程）共同读写。
     */
    private volatile boolean bubbleStarting;
    private volatile boolean bubbleCancel;

    // ---------------- ILauncher ----------------

    private void startWpk(Callback callback) {
        ResultSink sink = new ResultSink("WPK", callback);
        WORKER.execute(() -> {
            Context app = ShellApp.context();
            if (app == null) {
                sink.fail("壳层未初始化");
                return;
            }
            if (!ShellAssets.isInstalled(app)) {
                log("shell", "[shell] copying assets/shell");
            }
            ShellAssets.ensure(app, new ShellAssets.Callback() {
                @Override
                public void onReady() {
                    WORKER.execute(() -> startPoker(app, sink));
                }

                @Override
                public void onError(Exception error) {
                    sink.fail("资源拷贝失败: " + messageOf(error, "copy failed"));
                }
            });
        });
    }

    private void startAa(Callback callback) {
        ResultSink sink = new ResultSink("AA", callback);
        WORKER.execute(() -> {
            Context app = ShellApp.context();
            if (app == null) {
                sink.fail("壳层未初始化");
                return;
            }
            if (!ShellAssets.isInstalled(app)) {
                log("aa", "[aa] copying assets/shell");
            }
            ShellAssets.ensure(app, new ShellAssets.Callback() {
                @Override
                public void onReady() {
                    WORKER.execute(() -> startAa(app, sink));
                }

                @Override
                public void onError(Exception error) {
                    sink.fail("资源拷贝失败: " + messageOf(error, "copy failed"));
                }
            });
        });
    }

    @Override
    public void start(String platform, Callback callback) {
        if (platform.equals(PokerPlatform.WE)) {
            startWpk(callback);
            return;
        }

        if (platform.equals(PokerPlatform.AA)) {
            startAa(callback);
            return;
        }
    }

//    private BubbleTickThread bubbleTickThred;
//
//    private void startBubble() {
//        if (bubbleTickThred != null) {
//            bubbleTickThred.stopTick();
//        }
//        bubbleTickThred = new BubbleTickThread("bubble");
//        bubbleTickThred.start();
//    }

    @Override
    public void grantBubble() {
        if (bubbleStarting) {
            bubbleCancel = true;
            log("bubble", "[bubble] cancelled");
            return;
        }
        Context app = ShellApp.context();
        if (app == null) {
            log("bubble", "[bubble] shell context is null, drop");
            return;
        }
        bubbleCancel = false;
        bubbleStarting = true;
        log("bubble", "[bubble] granting root permissions");
        BubbleGrants.grantAsync(app, result -> {
            bubbleStarting = false;
            if (bubbleCancel) {
                bubbleCancel = false;
                log("bubble", "[bubble] cancelled");
                return;
            }
            log("bubble", "[bubble] grant code=" + result.code);
            if (!TextUtils.isEmpty(result.output)) {
                log("bubble", result.output.trim());
            }
            Bubbles.show("app", "启动成功");
            log("app", "启动成功");
//            startBubble();
        });
    }

    // ---------------- WPK ----------------

    private void startPoker(Context app, ResultSink sink) {
        IBridgeClient bridgeClient = ShellApp.instance().getBridgeClient();
        if (bridgeClient == null) {
            sink.fail("壳层未注入 IBridgeClient");
            return;
        }
        try {
            bridgeClient.resetPlatform(PLATFORM_WPK);

            grantBubble();

            TmpShellProcess shell = TmpShellProcess.get();
            Map<String, String> env = new HashMap<>();
            env.put("PATH", "/system/bin:/system/xbin");
            env.put("INSTANCE_ID", "fire");
            shell.setEnv(env);
            shell.setBinary(RootGuard.BIN_DIR, ShellAssets.BIN_NAME);
            shell.setExtraShellArgs("--wait", "0", RootGuard.BIN_DIR + "/" + ShellAssets.CONF_NAME);
            RootGuard.rememberProfile(app, LaunchProfile.of(RootGuard.BIN_DIR, ShellAssets.BIN_NAME,
                    new String[]{"--wait", "0", RootGuard.BIN_DIR + "/" + ShellAssets.CONF_NAME}, env));

            shell.setPrivilege(PrivilegeConfig.su())
                    .setListener(new TmpShellProcess.Listener() {
                        @Override
                        public void onStarted(long pid) {
                            log("ghost", "[started] pid=" + pid + " path=" + shell.shellPath());
                            sink.success("WPK 已启动 pid=" + pid);
                        }

                        @Override
                        public void onOutput(String line) {
                            log("ghost", line);
                            dispatchLog(line);
                        }

                        @Override
                        public void onExited(int code) {
                            log("ghost", "[exited] code=" + code);
                        }

                        @Override
                        public void onError(Exception error) {
                            String message = messageOf(error, "unknown");
                            log("ghost", "[error] " + message);
                            sink.fail("WPK 启动失败: " + message);
                        }
                    });

            if (shell.isAlive()) {
                log("ghost", "[already running] " + shell.shellPath());
                sink.success("WPK 已在运行");
                return;
            }
            log("ghost", "[starting] " + shell.shellPath());
            shell.startAsync();
        } catch (RuntimeException e) {
            sink.fail("WPK 启动异常: " + messageOf(e, "unknown"));
        }
    }

    // ---------------- AA ----------------

    private void startAa(Context app, ResultSink sink) {
        IBridgeClient bridgeClient = ShellApp.instance().getBridgeClient();
        if (bridgeClient == null) {
            sink.fail("壳层未注入 IBridgeClient");
            return;
        }
        try {
            bridgeClient.resetPlatform("aa_poker");
            grantBubble();

            final String binPath = ShellAssets.binPath(AA_BIN_NAME);
            String[] args = new String[]{"uwr", "--api-url", AA_API_URL, "--scan-pkg", AA_SCAN_PKG};
            Map<String, String> env = new HashMap<>();
            env.put("PATH", "/system/bin:/system/xbin");
            env.put("INSTANCE_ID", "fire");

            TmpShellProcess shell = TmpShellProcess.get();
            // 先收掉自己手里的这份，避免 start() 里 “already running” 短路
            shell.stop();
            shell.setBinary(RootGuard.BIN_DIR, AA_BIN_NAME);
            shell.setExtraShellArgs(args);
            shell.setEnv(env);
            // 输出追加到日志文件，同时照旧回传给 app
            shell.setLogFile(AA_LOG_PATH);
            LaunchProfile profile = LaunchProfile.of(RootGuard.BIN_DIR, AA_BIN_NAME, args, env);
            profile.logFile = AA_LOG_PATH;
            RootGuard.rememberProfile(app, profile);

            shell.setPrivilege(PrivilegeConfig.su())
                    .setListener(new TmpShellProcess.Listener() {
                        @Override
                        public void onStarted(long pid) {
                            log("aa", "[aa] started pid=" + pid + " log=" + AA_LOG_PATH);
                            sink.success("AA 已启动 pid=" + pid);
                        }

                        @Override
                        public void onOutput(String line) {
                            log("aa", line);
                            dispatchLog(line);
                        }

                        @Override
                        public void onExited(int code) {
                            log("aa", "[aa] exited code=" + code);
                        }

                        @Override
                        public void onError(Exception error) {
                            String message = messageOf(error, "unknown");
                            log("aa", "[aa] error " + message);
                            sink.fail("AA 启动失败: " + message);
                        }
                    });

            log("aa", "[aa] starting " + binPath);
            // pkill -9 -f 比 pidof 覆盖更全（含带完整路径启动的旧实例）；
            // 用 [a] 括号技巧，避免 pkill 把执行这条命令的 sh/su 自己也匹配上。
            try {
                TmpShellProcess.ExecResult prep = TmpShellProcess.execOnce(
                        "mkdir -p /sdcard/Download\n"
                                + "rm -f " + AA_LOG_PATH + "\n"
                                + "pkill -9 -f \"[a]ndroid-unitywebrequest-capture\"\n"
                                + "echo AA_PREP_OK\n");
                String output = prep.output.trim();
                log("aa", "[aa] prep code=" + prep.code + (output.isEmpty() ? "" : " " + output));
            } catch (IOException e) {
                // 预处理失败不阻断启动（与搬出前的行为一致），最终结果仍看 spawn
                log("aa", "[aa] prep failed " + e.getMessage());
            }
            shell.startAsync();
        } catch (RuntimeException e) {
            sink.fail("AA 启动异常: " + messageOf(e, "unknown"));
        }
    }

    // ---------------- helpers ----------------

    /**
     * 抓包输出里带 H5 消息时转给业务侧（:drta 通过 {@code IBridgeClient} 注入）。
     */
    private static void dispatchLog(String line) {
        JSONArray nextArray = GhostLogSink.apply(line);
        if (nextArray == null) {
            return;
        }
        log("ghost", nextArray.toString());
        IBridgeClient bridgeClient = ShellApp.instance().getBridgeClient();
        if (bridgeClient == null) {
            return;
        }
        int size = nextArray.size();
        for (int i = 0; i < size; i++) {
            bridgeClient.onReceiveH5Message(nextArray.getJSONObject(i));
        }
    }

    private static void log(String tag, String message) {
        GhostLogDispatcher dispatcher = ShellApp.instance().getAppLog();
        if (dispatcher != null) {
            dispatcher.message(tag, message);
        }
    }

    private static String messageOf(Exception error, String fallback) {
        if (error == null || error.getMessage() == null) {
            return fallback;
        }
        return error.getMessage();
    }

    /**
     * 一次启动调用的结果管道：只回报一次（spawn 结果 / 失败 / 超时先到者生效），
     * 失败时额外发一条气泡，让界面不在前台也能看见。
     */
    private static final class ResultSink {

        private final String channel;
        private final Callback callback;
        private final AtomicBoolean done = new AtomicBoolean();
        private final Runnable timeout;

        ResultSink(String channel, Callback callback) {
            this.channel = channel;
            this.callback = callback;
            this.timeout = () -> finish(false, channel + " 启动超时");
            MAIN.postDelayed(timeout, Launchers.START_TIMEOUT_MS);
        }

        void success(String message) {
            finish(true, message);
        }

        void fail(String message) {
            finish(false, message);
        }

        private void finish(boolean success, String message) {
            if (!done.compareAndSet(false, true)) {
                return;
            }
            MAIN.removeCallbacks(timeout);
            log("app", "[" + channel + "] " + message);
            if (!success) {
                Bubbles.show("", channel + " 启动失败: " + message);
            }
            if (callback != null) {
                callback.onResult(success, message);
            }
        }
    }
}
