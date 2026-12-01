package com.kmxs.reader.input;

import android.content.Context;
import android.graphics.Point;
import android.graphics.Rect;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;
import android.view.WindowMetrics;

import com.kmxs.reader.ShellApp;
import com.kmxs.reader.shell.RootGuard;
import com.kmxs.reader.shell.ShellAssets;
import com.kmxs.reader.shell.TmpShellProcess;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 后台触摸注入（root，写真实触摸屏节点）。
 *
 * <p>为什么不用 {@code input tap} / Accessibility：
 * <ul>
 *   <li>{@code input} 是 InputManager 的注入通道，deviceId 是个虚拟设备，事件 flag 也不一样，
 *       稍微用心的 app 一比对就能看出是「程序发的」；而且每次都要起一个 java 进程，延迟 100ms 起。</li>
 *   <li>Accessibility 更明显：目标 app 直接能看到无障碍服务在跑。</li>
 * </ul>
 *
 * <p>这里走的是 {@code /dev/input/eventX}（手机本来那块触摸屏）：
 * <ul>
 *   <li>deviceId、descriptor、getVendorId/getProductId、source 全是原厂触摸屏；</li>
 *   <li>事件由内核 input 核心派发，InputReader 当成真手指处理，压力/接触面积都在设备量程内；</li>
 *   <li>常驻 root daemon 提前握着 fd，一次点击 1~3ms 落屏，不额外起进程；</li>
 *   <li>daemon 同时只读监听同一个节点，真手指按下时自动让路。</li>
 * </ul>
 *
 * <p>对外坐标是当前显示方向的逻辑像素（和 {@code View} 坐标一致），内部换算成 0..1 归一化值，
 * 旋转映射在 daemon 侧完成。
 *
 * <p>例外：MYT 机型（{@link ShellAssets#MYT}）没有可用的 su，改由本机 autoclick HTTP 服务注入，
 * 实现在 {@link AutoClickHttp}；本类的 tap/swipe 等对外 API 不变，按机型自动分流。
 */
public final class GhostInput {

    public static final String TAG = "ghost";

    /**
     * 注入回执，调试用。
     */
    public interface Listener {
        void onResult(String command, String response);
    }

    /**
     * abstract 命名空间，不在文件系统里留痕。
     */
    private static final String SOCKET_NAME = ".ginput";
    private static final long RESTART_GAP_MS = 1500L;
    private static final int CONNECT_RETRIES = 8;
    /** 期望的二进制版本；和 ghostinput.c 的 GHOST_VER、ShellAssets.ASSET_REVISION 同步 +1 */
    public static final String EXPECTED_VER = "12";

    private static final GhostInput INSTANCE = new GhostInput();

    private final Object socketLock = new Object();
    private final HandlerThread worker;
    private final Handler io;

    private volatile Link link;
    private volatile boolean tcpMode;
    private volatile int tcpPort;
    private volatile boolean starting;
    private volatile long lastStartAt;
    private volatile int rawXMin = -1;
    private volatile int rawXMax = -1;
    private volatile int rawYMin = -1;
    private volatile int rawYMax = -1;
    private volatile String lastInfo = "";
    private volatile String lastConnectError = "";
    private volatile Listener listener;
    private final Handler main = new Handler(android.os.Looper.getMainLooper());

    private GhostInput() {
        worker = new HandlerThread("ghost-input");
        worker.start();
        io = new Handler(worker.getLooper());
    }

    public static GhostInput get() {
        return INSTANCE;
    }

    /**
     * MYT 上没有可用的 su，改为走本机 autoclick HTTP 服务（见 {@link AutoClickHttp}）。
     * 服务探不通时自动退回 root daemon。
     */
    private static boolean httpMode() {
        return ShellAssets.MYT && !AutoClickHttp.get().unavailable();
    }

    /**
     * 预热：拷二进制 + 拉起 daemon。重复调用无害。
     */
    public void init(Context context) {
        if (httpMode()) {
            Context app = context.getApplicationContext();
            AutoClickHttp.get().init(app);
            // 服务探不通会退回 daemon，先把二进制备好，省得真回退了还要现等拷贝
            ShellAssets.ensure(app, new ShellAssets.Callback() {
                @Override
                public void onReady() {
                }

                @Override
                public void onError(Exception error) {
                    Log.w(TAG, "input assets failed", error);
                }
            });
            return;
        }
        initDaemon(context);
    }

    private void initDaemon(Context context) {
        if (daemonReady()) {
            return;
        }
        Context app = context.getApplicationContext();
        ShellAssets.ensure(app, new ShellAssets.Callback() {
            @Override
            public void onReady() {
                io.post(GhostInput.this::ensureConnected);
            }

            @Override
            public void onError(Exception error) {
                Log.w(TAG, "input assets failed", error);
            }
        });
    }

    public boolean isReady() {
        if (httpMode()) {
            return AutoClickHttp.get().isReady();
        }
        return daemonReady();
    }

    /**
     * 只问 daemon 通道：切模式时会和 {@link #isReady()} 的结论不一致，内部路径用它。
     */
    private boolean daemonReady() {
        Link current = link;
        return current != null && current.raw != null;
    }

    public String lastInfo() {
        return httpMode() ? AutoClickHttp.get().lastInfo() : lastInfo;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
        AutoClickHttp.get().setListener(listener);
    }

    // ------------------------------------------------------------------ 指令

    /**
     * 立即点击。
     */
    public void tap(float x, float y) {
        tapDelayed(x, y, 0L, 0);
    }

    /**
     * 延时点击。
     *
     * @param delayMs 延迟毫秒
     * @param holdMs  按住时长，0 表示由 daemon 随机 46~92ms
     */
    public void tapDelayed(float x, float y, long delayMs, int holdMs) {
        if (httpMode()) {
            AutoClickHttp.get().tapDelayed(x, y, delayMs, holdMs);
            return;
        }
        schedule(delayMs, () -> {
            prepareCalibration();
            execute(tapCommand(x, y, holdMs));
        });
    }

    /**
     * 立即滑动。
     */
    public void swipe(float x1, float y1, float x2, float y2, int durationMs) {
        swipeDelayed(x1, y1, x2, y2, durationMs, 0L);
    }

    public void swipeDelayed(float x1, float y1, float x2, float y2, int durationMs, long delayMs) {
        if (httpMode()) {
            AutoClickHttp.get().swipeDelayed(x1, y1, x2, y2, durationMs, delayMs);
            return;
        }
        schedule(delayMs, () -> {
            prepareCalibration();
            execute(swipeCommand(x1, y1, x2, y2, durationMs));
        });
    }

    /**
     * 清掉「真手指按着」的粘滞状态，并重新挂监控 fd。
     */
    public void reset() {
        if (httpMode()) {
            AutoClickHttp.get().reset();
            return;
        }
        io.post(() -> execute("RESET"));
    }

    /**
     * 主动探一次设备信息，写日志用（不参与注入路径）。
     */
    public void probe() {
        if (httpMode()) {
            AutoClickHttp.get().probe();
            return;
        }
        io.post(() -> {
            String info = execute("INFO");
            if (info != null) {
                lastInfo = info;
                Log.i(TAG, "input " + info);
            }
        });
    }

    public void shutdown() {
        if (httpMode()) {
            return;
        }
        io.post(() -> {
            closeSocket();
            try {
                TmpShellProcess.execOnce("chmod 644 " + ShellAssets.binPath(inputBinaryName())
                        + " 2>/dev/null; echo done");
            } catch (IOException ignored) {
            }
        });
    }

    // ---------------------------------------------------------------- 内部实现

    /**
     * 坐标要按设备量程折算，所以第一发注入前必须先把量程探回来，
     * 否则会拿屏幕像素当原始坐标发（落点会跑到左上角一小块）。
     */
    private void prepareCalibration() {
        if (rawXMax > rawXMin && rawYMax > rawYMin) {
            return;
        }
        if (!ensureConnected()) {
            return;
        }
        try {
            syncCalibration();
        } catch (IOException e) {
            Log.w(TAG, "calibration failed: " + e.getMessage());
        }
    }

    private void schedule(long delayMs, Runnable task) {
        if (delayMs <= 0) {
            io.post(task);
        } else {
            io.postDelayed(task, delayMs);
        }
    }

    private String tapCommand(float x, float y, int holdMs) {
        int[] point = rawPair(x, y);
        if (point == null) {
            return null;
        }
        return holdMs > 0
                ? "TAP " + point[0] + " " + point[1] + " " + holdMs
                : "TAP " + point[0] + " " + point[1];
    }

    private String swipeCommand(float x1, float y1, float x2, float y2, int durationMs) {
        int[] from = rawPair(x1, y1);
        int[] to = rawPair(x2, y2);
        if (from == null || to == null) {
            return null;
        }
        return "SWIPE " + from[0] + " " + from[1] + " " + to[0] + " " + to[1]
                + " " + clamp(durationMs, 80, 1500);
    }

    /**
     * 屏幕像素 -> 节点原始坐标。daemon 侧不做任何换算，所以这里按设备量程折算；
     * 量程还没探到就暂时按像素直发。
     */
    /**
     * 入参是屏幕像素；daemon 自己按 disp/unit 换算成驱动单位并夹量程。
     */
    private int[] rawPair(float x, float y) {
        int[] geo = geometry();
        int width = geo[0];
        int height = geo[1];
        if (width <= 0 || height <= 0) {
            return null;
        }
        return new int[]{clamp(Math.round(x), 0, width - 1), clamp(Math.round(y), 0, height - 1)};
    }


    private int[] geometry() {
        WindowManager wm = (WindowManager) ShellApp.context().getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) {
            return new int[]{0, 0, 0};
        }
        Display display = wm.getDefaultDisplay();
        Point size = new Point();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowMetrics metrics = wm.getCurrentWindowMetrics();
            Rect bounds = metrics.getBounds();
            size.set(bounds.width(), bounds.height());
        } else {
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            size.set(metrics.widthPixels, metrics.heightPixels);
        }
        return new int[]{size.x, size.y, display.getRotation()};
    }

    private String execute(String command) {
        if (command == null) {
            return null;
        }
        for (int attempt = 0; attempt < 3; attempt++) {
            if (!ensureConnected()) {
                return null;
            }
            try {
                wakeIfNeeded();
                syncCalibration();
                Log.w(TAG, "execute: " + command);
                String response = send(command);
                Log.w(TAG, "execute.response: " + response);
                if (response == null || response.startsWith("BUSY")) {
                    // 真手指按着（或上一个接触点没释放），稍等再试
                    sleep(110L + attempt * 90L);
                    continue;
                }
                if (command.startsWith("INFO")) {
                    parseRanges(response);
                    checkBinaryVersion(response);
                }
                if (response.startsWith("ERR")) {
                    Log.w(TAG, "input " + command + " -> " + response);
                }
                return response;
            } catch (IOException e) {
                Log.w(TAG, "input io failed: " + e.getMessage());
                closeSocket();
                sleep(120L + attempt * 120L);
            }
        }
        notifyResult(command, "GAVE_UP");
        return null;
    }

    private void notifyResult(String command, String response) {
        Listener current = listener;
        if (current == null) {
            return;
        }
        String text = response == null ? "NULL" : response.trim();
        main.post(() -> current.onResult(command, text));
    }

    private void wakeIfNeeded() {
        PowerManager pm = (PowerManager) ShellApp.context().getSystemService(Context.POWER_SERVICE);
        if (pm == null || pm.isInteractive()) {
            return;
        }
        try {
            // 只在亮屏这一步用 input；注入本身不走它
            TmpShellProcess.execOnce("input keyevent KEYCODE_WAKEUP 2>/dev/null; echo woke");
        } catch (IOException e) {
            Log.w(TAG, "wake failed", e);
        }
        sleep(420L);
    }

    /**
     * daemon 只收节点原始坐标，所以先把设备量程探回来（每台 daemon 一次）。
     * 量程拿不到就退回按显示像素直接发。
     */
    private void syncCalibration() throws IOException {
        if (rawXMax > rawXMin && rawYMax > rawYMin) {
            return;
        }
        String info = send("INFO");
        parseRanges(info);
    }

    private static final Pattern RANGES =
            Pattern.compile("x=\\[(-?\\d+),(-?\\d+)\\]\\s+y=\\[(-?\\d+),(-?\\d+)\\]");

    private void checkBinaryVersion(String info) {
        if (info == null || info.contains("ver=" + EXPECTED_VER)) {
            return;
        }
        Log.w(TAG, "ghostinput 二进制版本不符(" + EXPECTED_VER + ")，重装 APK 或 adb push 新 gi");
        lastInfo = "BINARY_OUTDATED(" + EXPECTED_VER + ") " + info;
    }

    private void parseRanges(String info) {
        if (info == null) {
            return;
        }
        Matcher matcher = RANGES.matcher(info);
        if (!matcher.find()) {
            return;
        }
        try {
            int xMin = Integer.parseInt(matcher.group(1));
            int xMax = Integer.parseInt(matcher.group(2));
            int yMin = Integer.parseInt(matcher.group(3));
            int yMax = Integer.parseInt(matcher.group(4));
            if (xMax > xMin && yMax > yMin) {
                rawXMin = xMin;
                rawXMax = xMax;
                rawYMin = yMin;
                rawYMax = yMax;
            }
        } catch (NumberFormatException ignored) {
        }
    }

    private boolean ensureConnected() {
        if (daemonReady()) {
            return true;
        }
        synchronized (socketLock) {
            if (daemonReady()) {
                return true;
            }
            closeSocketLocked();
            if (tcpMode) {
                return tcpModeLocked();
            }
            // 先在 unix 抽象命名空间上碰一下，daemon 常驻时不必重启
            for (int i = 0; i < 2; i++) {
                if (connectAbstractLocked()) {
                    return true;
                }
                sleep(60L);
            }
            startThrottled();
            for (int i = 0; i < CONNECT_RETRIES; i++) {
                if (connectAbstractLocked()) {
                    return true;
                }
                sleep(80L);
            }
            // 有些 ROM 的 SELinux 不让 untrusted_app 连 su 域的 socket，退到回环 TCP
            Log.w(TAG, "abstract socket unavailable (" + lastConnectError + "), fallback to loopback tcp");
            tcpMode = true;
            tcpPort = 38000 + (int) (SystemClock.elapsedRealtime() % 9000L);
            closeSocketLocked();
            // 已连着的 daemon 是 unix 模式，必须重启成 --tcp，不能吃节流窗口
            lastStartAt = 0L;
            return tcpModeLocked();
        }
    }

    private boolean tcpModeLocked() {
        startThrottled();
        for (int i = 0; i < CONNECT_RETRIES; i++) {
            if (connectTcpLocked()) {
                return true;
            }
            sleep(90L);
        }
        return false;
    }

    private void startThrottled() {
        if (starting || SystemClock.elapsedRealtime() - lastStartAt <= RESTART_GAP_MS) {
            return;
        }
        starting = true;
        lastStartAt = SystemClock.elapsedRealtime();
        try {
            startDaemon();
        } catch (Exception e) {
            Log.w(TAG, "daemon start failed", e);
        } finally {
            starting = false;
            // 刚起完，先把节流窗口往后推
            lastStartAt = SystemClock.elapsedRealtime();
        }
    }

    private boolean connectAbstractLocked() {
        LocalSocket candidate = new LocalSocket();
        try {
            candidate.connect(new LocalSocketAddress(SOCKET_NAME, LocalSocketAddress.Namespace.ABSTRACT));
            candidate.setSoTimeout(2000);
            link = new Link(candidate, candidate.getInputStream(), candidate.getOutputStream());
            rawXMin = rawXMax = rawYMin = rawYMax = -1;
            Log.i(TAG, "input daemon connected (unix)");
            return true;
        } catch (IOException e) {
            lastConnectError = String.valueOf(e.getMessage());
            closeQuietly(candidate);
            return false;
        }
    }

    private boolean connectTcpLocked() {
        Socket candidate = new Socket();
        try {
            // daemon 只绑 127.0.0.1；getLoopbackAddress() 可能给 ::1，会 ECONNREFUSED
            candidate.connect(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), tcpPort), 400);
            candidate.setSoTimeout(2000);
            candidate.setTcpNoDelay(true);
            link = new Link(candidate, candidate.getInputStream(), candidate.getOutputStream());
            rawXMin = rawXMax = rawYMin = rawYMax = -1;
            Log.i(TAG, "input daemon connected (tcp " + tcpPort + ")");
            return true;
        } catch (IOException e) {
            Log.i(TAG, "connectTcpLocked exception:" + e.getMessage());
            closeQuietly(candidate);
            return false;
        }
    }

    private void startDaemon() throws IOException {
        String bin = ShellAssets.binPath(inputBinaryName());
        String log = RootGuard.BIN_DIR + "/gi.log";
        String args = tcpMode ? " --tcp " + tcpPort : "";
        // pgrep 必须锚定在二进制路径开头：否则执行这段脚本的 su / sh 自己的 cmdline 里也含
        // "<bin> daemon"，会被一起 kill 掉，su 以 143(SIGTERM) 退出，daemon 根本起不来。
        String pattern = "^" + bin + " daemon";
        String script = ""
                + "cd " + RootGuard.BIN_DIR + "\n"
                + "chmod 755 '" + bin + "'\n"
                + "[ -f " + log + " ] && [ $(wc -c < " + log + " 2>/dev/null || echo 0) -gt 65536 ] && : > " + log + "\n"
                + "for p in $(pgrep -f '" + pattern + "'); do kill \"$p\" 2>/dev/null; done\n"
                + "(setsid '" + bin + "' daemon" + args + " >>" + log + " 2>&1 &)\n"
                + "p=\n"
                + "i=0\n"
                + "while [ $i -lt 30 ]; do\n"
                + "  p=$(pgrep -f '" + pattern + "' | head -1)\n"
                + "  [ -n \"$p\" ] && break\n"
                + "  i=$((i + 1)); sleep 0.05\n"
                + "done\n"
                + "if [ -n \"$p\" ]; then echo GI_START $p; else echo GI_START_FAIL; tail -n 5 " + log + " 2>/dev/null; fi\n";
        TmpShellProcess.ExecResult result = TmpShellProcess.execOnce(script);
        Log.i(TAG, "daemon start code=" + result.code + " tcp=" + tcpMode + " out=" + result.output.trim());
    }

    private String send(String command) throws IOException {
        Link current;
        synchronized (socketLock) {
            current = link;
            if (current == null) {
                throw new IOException("link closed");
            }
            current.out.write((command + "\n").getBytes(StandardCharsets.US_ASCII));
            current.out.flush();
        }
        return readLine();
    }

    private String readLine() throws IOException {
        Link current;
        synchronized (socketLock) {
            current = link;
        }
        if (current == null) {
            throw new IOException("link closed");
        }
        InputStream input = current.in;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(96);
        while (true) {
            int b = input.read();
            if (b < 0) {
                throw new IOException("link eof");
            }
            if (b == '\n') {
                break;
            }
            if (buffer.size() > 512) {
                break;
            }
            buffer.write(b);
        }
        return buffer.toString("US-ASCII");
    }

    private static boolean isStatus(String response) {
        return response == null
                || response.startsWith("OK")
                || response.startsWith("BUSY")
                || response.startsWith("ERR");
    }

    private void closeSocket() {
        synchronized (socketLock) {
            closeSocketLocked();
        }
    }

    private void closeSocketLocked() {
        Link current = link;
        link = null;
        if (current != null) {
            closeQuietly(current.raw);
        }
    }

    private static void closeQuietly(Closeable closeable) {
        try {
            closeable.close();
        } catch (IOException ignored) {
        }
    }

    /**
     * 传输层：unix 抽象 socket 或回环 TCP，两者行为一致。
     */
    private static final class Link {
        final Closeable raw;
        final InputStream in;
        final OutputStream out;

        Link(Closeable raw, InputStream in, OutputStream out) {
            this.raw = raw;
            this.in = in;
            this.out = out;
        }
    }

    private static String inputBinaryName() {
        String abi = Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "";
        if (abi.contains("x86_64")) {
            return ShellAssets.INPUT_X64;
        }
        if (abi.contains("arm64")) {
            return ShellAssets.INPUT_ARM64;
        }
        if (abi.contains("armeabi") || abi.contains("arm")) {
            return ShellAssets.INPUT_ARM;
        }
        return ShellAssets.INPUT_ARM64;
    }

    private static int clamp(int value, int lo, int hi) {
        return value < lo ? lo : (value > hi ? hi : value);
    }

    private static float clamp(float value, float lo, float hi) {
        return value < lo ? lo : (value > hi ? hi : value);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
