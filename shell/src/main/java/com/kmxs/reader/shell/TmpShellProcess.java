package com.kmxs.reader.shell;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.kmxs.reader.ShellApp;
import com.kmxs.reader.log.GhostLogParser;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 以提权进程启动 {@code /data/local/tmp} 下已拷贝的 shell 二进制，并保持其存活。
 */
public final class TmpShellProcess {

    public static final String TAG = "myTag";
    public static final String DEFAULT_DIR = "/data/local/tmp";
    public static final String DEFAULT_NAME = "shell";

    private static final TmpShellProcess INSTANCE = new TmpShellProcess();

    private final Object lock = new Object();
    private final ExecutorService ioPool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tmp-shell-io");
        t.setDaemon(true);
        return t;
    });
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicReference<Process> running = new AtomicReference<>();
    private volatile long lastStartAt;
    private volatile long adoptedPid = -1;

    private volatile PrivilegeConfig privilege = PrivilegeConfig.su();
    private volatile String workDir = DEFAULT_DIR;
    private volatile String binaryName = DEFAULT_NAME;
    private volatile String[] extraShellArgs = new String[0];
    private volatile Map<String, String> extraEnv = Collections.emptyMap();
    private volatile String logFile;
    private volatile Listener listener;

    private TmpShellProcess() {
    }

    public static TmpShellProcess get() {
        return INSTANCE;
    }

    public TmpShellProcess setPrivilege(PrivilegeConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("privilege config is null");
        }
        this.privilege = config;
        return this;
    }

    public TmpShellProcess setBinary(String dir, String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("shell name is empty");
        }
        // dir 允许为空：此时把 name 当作 PATH 命令（如 cp），直接以裸命令名执行。
        this.workDir = dir == null ? "" : dir;
        this.binaryName = name;
        return this;
    }

    public TmpShellProcess setExtraShellArgs(String... args) {
        this.extraShellArgs = args == null ? new String[0] : args.clone();
        return this;
    }

    /**
     * 覆盖附加环境变量。{@code null} 或空 map 表示不附加。
     * 会同时写入 {@link ProcessBuilder} 环境，并在 payload 里以 {@code KEY=value exec ...} 传给目标进程。
     */
    public TmpShellProcess setEnv(Map<String, String> env) {
        if (env == null || env.isEmpty()) {
            this.extraEnv = Collections.emptyMap();
            return this;
        }
        LinkedHashMap<String, String> copy = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : env.entrySet()) {
            putEnvEntry(copy, entry.getKey(), entry.getValue());
        }
        this.extraEnv = Collections.unmodifiableMap(copy);
        return this;
    }

    public TmpShellProcess putEnv(String key, String value) {
        LinkedHashMap<String, String> copy = new LinkedHashMap<>(extraEnv);
        if (value == null) {
            copy.remove(key);
        } else {
            putEnvEntry(copy, key, value);
        }
        this.extraEnv = copy.isEmpty()
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(copy);
        return this;
    }

    private static void putEnvEntry(Map<String, String> target, String key, String value) {
        if (!isValidEnvName(key)) {
            throw new IllegalArgumentException("invalid env key: " + key);
        }
        if (value == null || value.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("invalid env value for " + key);
        }
        target.put(key, value);
    }

    private static boolean isValidEnvName(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        char first = key.charAt(0);
        if (first != '_' && !Character.isLetter(first)) {
            return false;
        }
        for (int i = 1; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c != '_' && !Character.isLetterOrDigit(c)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 把进程输出再追加一份到文件（root 侧 {@code 2>&1 | tee -a}），app 侧照旧能读到同一份输出。
     * {@code null} 或空串表示取消。
     */
    public TmpShellProcess setLogFile(String path) {
        this.logFile = path == null || path.trim().isEmpty() ? null : path.trim();
        return this;
    }

    public String logFile() {
        return logFile;
    }

    public TmpShellProcess setListener(Listener listener) {
        this.listener = listener;
        return this;
    }

    public String shellPath() {
        String dir = workDir == null ? "" : workDir.trim();
        if (dir.isEmpty()) {
            return binaryName;
        }
        return workDir.endsWith("/") ? workDir + binaryName : workDir + "/" + binaryName;
    }

    public boolean isAlive() {
        Process process = running.get();
        return process != null && process.isAlive();
    }

    public long currentPid() {
        Process process = running.get();
        if (process == null || !process.isAlive()) {
            return -1;
        }
        return getPid(process);
    }

    public long lastStartAt() {
        return lastStartAt;
    }

    public long lastAdoptedPid() {
        return adoptedPid;
    }

    public void markAdopted(long pid) {
        adoptedPid = pid;
    }

    /**
     * 按保存的配置重启长驻进程（进程被系统杀掉后的自愈路径）。
     */
    public void startFrom(LaunchProfile profile) {
        if (profile == null) {
            return;
        }
        profile.applyTo(this);
        startAsync();
    }

    public void startAsync() {
        ioPool.execute(() -> {
            try {
                start();
            } catch (Exception e) {
                Log.e(TAG, "start failed", e);
                dispatchError(e);
            }
        });
    }

    public void startInit() {
        ioPool.execute(() -> {
            try {
                ShellApp.instance().getBridgeClient().startInit();
//                BrideClient.instance().setup();
            } catch (Exception e) {
                Log.e(TAG, "BrideClient start failed", e);
                dispatchError(e);
            }
            try {
                killExist();
            } catch (Exception e) {
                Log.e(TAG, "start failed", e);
                dispatchError(e);
            }

//            try {
//                AuthRepository authRepository = ShellApp.instance().getAuthRepository();
//                if (authRepository != null) {
//                    authRepository.trySilentLoginIfNeeded(loggedIn ->
//                            Log.i(TAG, "token refresh loggedIn=" + loggedIn));
//                }
//            } catch (Exception e) {
//                Log.e(TAG, "token refresh failed", e);
//                dispatchError(e);
//            }

            try {
                allowRunInBackground();
            } catch (Exception e) {
                Log.e(TAG, "allow background failed", e);
                dispatchError(e);
            }
        });
    }

    /**
     * 后台保活加固：白名单 + cgroup 反冻结 + watchdog。单独起一次 su，不碰长驻 shell。
     */
    private void allowRunInBackground() throws IOException {
        Context shellApp = ShellApp.context();
        if (shellApp == null) {
            return;
        }
        String pkg = shellApp.getPackageName();
        if (pkg == null || !pkg.matches("[A-Za-z0-9_.]+")) {
            throw new IOException("invalid package: " + pkg);
        }
        RootGuard.installAsync(shellApp);
        RootGuard.startTicker(shellApp);
        RootGuard.resumeIfNeeded(shellApp);
    }


    public void killExist() throws IOException {
        synchronized (lock) {
            killExistingByName();
        }
    }

    public void start() throws IOException {
        synchronized (lock) {
            killExistingByName();
            Process current = running.get();
            long pid = getPid(current);
            if (current != null && current.isAlive()) {
                Log.i(TAG, "already running pid=" + pid);
                return;
            }

            String path = shellPath();
            chmodExecutable(path);
            String cmd = buildLaunchPayload(path);
            Process process = spawn(cmd, true);
            running.set(process);
            pumpOutput(process);
            watchExit(process);
            pid = getPid(process);
            lastStartAt = System.currentTimeMillis();
            adoptedPid = pid;
            Log.i(TAG, "started " + path + " via " + privilege + " pid=" + pid);
            dispatchStarted(pid);
            // 立刻把抓包进程从 apps cgroup 挪走并压低 oom，别等 watchdog
            RootGuard.adoptAsync(pid, true);
        }
    }

    public static long getPid(Process process) {
        if (process == null) return -1;
        try {
            Field field = process.getClass().getDeclaredField("pid");
            field.setAccessible(true);
            return field.getInt(process);
        } catch (Throwable e) {
            // 有 root 时反射失败概率更低，但仍建议兜底
            try {
                String str = process.toString();
                Matcher m = Pattern.compile("pid=(\\d+)").matcher(str);
                if (m.find()) {
                    return Long.parseLong(m.group(1));
                }
            } catch (Throwable ignored) {
            }
            return -1;
        }
    }

    public void stop() {
        synchronized (lock) {
            Process process = running.getAndSet(null);
            if (process == null) {
                return;
            }
            destroyProcess(process);
            Log.i(TAG, "stopped");
        }
    }

    /**
     * 一次性 root 命令。不占用、不杀掉 {@link #running} 里的长驻进程。
     */
    public static ExecResult execOnce(String payload) throws IOException {
        if (payload == null || payload.trim().isEmpty()) {
            throw new IllegalArgumentException("payload is empty");
        }
        PrivilegeConfig config = PrivilegeConfig.su();
        ProcessBuilder builder = new ProcessBuilder(config.argvFor(payload));
        builder.redirectErrorStream(true);
        Process process = builder.start();
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (output.length() < 64 * 1024) {
                    output.append(line).append('\n');
                }
            }
        }
        try {
            if (!process.waitFor(20, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("su timed out");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IOException("su interrupted", e);
        }
        return new ExecResult(process.exitValue(), output.toString());
    }

    public static final class ExecResult {
        public final int code;
        public final String output;

        public ExecResult(int code, String output) {
            this.code = code;
            this.output = output == null ? "" : output;
        }
    }

    private void killExistingByName() {
        String name = binaryName;
        if (name == null || name.isEmpty()) {
            return;
        }
        try {
            Process kill = spawn("kill -9 $(pidof " + quote(name) + ")", false);
            try {
                drainQuietly(kill);
                int code = kill.waitFor();
                Log.i(TAG, "kill -9 pidof " + name + " exited " + code);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                destroyProcess(kill);
                Log.w(TAG, "kill existing interrupted");
            }
        } catch (IOException e) {
            Log.w(TAG, "kill existing failed", e);
        }
    }

    private void chmodExecutable(String path) throws IOException {
        Process chmod = spawn("chmod 755 " + quote(path), false);
        try {
            drainQuietly(chmod);
            int code = chmod.waitFor();
            if (code != 0) {
                Log.w(TAG, "chmod exited " + code);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            destroyProcess(chmod);
            throw new IOException("chmod interrupted", e);
        }
    }

    private String buildLaunchPayload(String path) {
        StringBuilder sb = new StringBuilder();
        Map<String, String> env = extraEnv;
        if (env != null) {
            for (Map.Entry<String, String> entry : env.entrySet()) {
                // key 必须是未加引号的合法变量名，shell 才会识别为赋值前缀；value 可加引号。
                sb.append(entry.getKey()).append('=').append(quote(entry.getValue())).append(' ');
            }
        }
        sb.append("exec ").append(quote(path));
        String[] args = extraShellArgs;
        if (args != null) {
            for (String arg : args) {
                sb.append(' ').append(quote(arg));
            }
        }
        String log = logFile;
        if (log != null) {
            // 追加写文件，同时把 tee 的 stdout 留给我们自己的管道
            sb.append(" 2>&1 | tee -a ").append(quote(log));
        }
        return sb.toString();
    }

    private Process spawn(String payload, boolean keepStdin) throws IOException {
        PrivilegeConfig config = privilege;
        List<String> argv = config.argvFor(payload);
        ProcessBuilder builder = new ProcessBuilder(argv);

//        if (!TextUtils.isEmpty(directory)) {
//            builder.directory(new File(directory));
//        }

        builder.redirectErrorStream(true);
        Map<String, String> env = extraEnv;
        if (env != null && !env.isEmpty()) {
            builder.environment().putAll(env);
        }
        Process process = builder.start();
        if (config.launchMode() == PrivilegeConfig.LaunchMode.STDIN) {
            OutputStream os = process.getOutputStream();
            os.write((payload + "\n").getBytes(StandardCharsets.UTF_8));
            os.flush();
            if (!keepStdin) {
                os.close();
            }
        }
        return process;
    }

    private static void drainQuietly(Process process) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            while (reader.readLine() != null) {
                // discard
            }
        } catch (IOException ignored) {
        }
    }

    private void pumpOutput(Process process) {
        ioPool.execute(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8), 8192)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    Log.d(TAG, line);
                    String converted = GhostLogParser.convert(line);
                    dispatchOutput(converted != null ? converted : line);
                }
            } catch (IOException e) {
                if (process.isAlive()) {
                    Log.w(TAG, "read stdout failed", e);
                }
            }
        });
    }

    private void watchExit(Process process) {
        ioPool.execute(() -> {
            try {
                int code = process.waitFor();
                running.compareAndSet(process, null);
                Log.i(TAG, "exited code=" + code);
                dispatchExited(code);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private static void destroyProcess(Process process) {
        process.destroy();
        try {
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }

    private static String quote(String value) {
        if (value == null) {
            return "''";
        }
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private void dispatchStarted(long pid) {
        Listener l = listener;
        if (l != null) {
            mainHandler.post(() -> l.onStarted(pid));
        }
    }

    private void dispatchOutput(String line) {
        Listener l = listener;
        if (l != null) {
            mainHandler.post(() -> l.onOutput(line));
        }
    }

    private void dispatchExited(int code) {
        Listener l = listener;
        if (l != null) {
            mainHandler.post(() -> l.onExited(code));
        }
    }

    private void dispatchError(Exception e) {
        Listener l = listener;
        if (l != null) {
            mainHandler.post(() -> l.onError(e));
        }
    }

    public interface Listener {
        default void onStarted(long pid) {
        }

        default void onOutput(String line) {
        }

        default void onExited(int code) {
        }

        default void onError(Exception error) {
        }
    }
}
