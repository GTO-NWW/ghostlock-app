package com.kmxs.reader.input;

import android.content.Context;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;
import android.view.WindowMetrics;

import com.kmxs.reader.ShellApp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MYT 机型的触摸注入：本机自带的 autoclick HTTP 服务。
 *
 * <p>MYT 上没有可用的 {@code su}，{@link GhostInput} 的 root daemon 走不通，
 * 换成设备自带的 {@code http://127.0.0.1:9082/autoclick}：
 * <ul>
 *   <li>{@code action=tap} 直接点击；按住时长要走 {@code touchdown} + {@code touchup}；</li>
 *   <li>滑动 = {@code touchdown} + 若干 {@code touchmove} + {@code touchup}；</li>
 *   <li>{@code id} 是触点编号（1-10，支持多指），一段手势内复用同一个 id。</li>
 * </ul>
 *
 * <p>对外 API 和 {@link GhostInput} 保持一致（同样用屏幕像素、同样支持延时），
 * 由 {@link GhostInput} 按 {@code ShellAssets.MYT} 分流，调用方无感。
 */
public final class AutoClickHttp {

    private static final String TAG = GhostInput.TAG;
    private static final String HOST = "http://127.0.0.1:9082";
    private static final String PATH = "/autoclick";

    /**
     * 单次请求的建连/读超时，本机服务正常时都是个位数毫秒。
     */
    private static final int TIMEOUT_MS = 800;
    /** 按住时长上限，和 daemon 侧的量级对齐。 */
    private static final int MAX_HOLD_MS = 2000;
    private static final int MAX_DURATION_MS = 1500;
    /** 滑动插值步长（毫秒）和步数上限。 */
    private static final int STEP_MS = 16;
    private static final int MAX_STEPS = 60;
    /** 服务端支持的多指编号范围。 */
    private static final int MAX_ID = 10;

    private static final int REACH_UNKNOWN = 0;
    private static final int REACH_OK = 1;
    private static final int REACH_DOWN = -1;

    private static final AutoClickHttp INSTANCE = new AutoClickHttp();

    private final HandlerThread worker;
    private final Handler io;
    private final Handler main = new Handler(android.os.Looper.getMainLooper());
    private final AtomicInteger idSeq = new AtomicInteger(1);

    private volatile boolean started;
    private volatile int reachable = REACH_UNKNOWN;
    private volatile String lastInfo = "";
    private volatile GhostInput.Listener listener;

    private AutoClickHttp() {
        worker = new HandlerThread("autoclick-http");
        worker.start();
        io = new Handler(worker.getLooper());
    }

    public static AutoClickHttp get() {
        return INSTANCE;
    }

    public void init(Context context) {
        if (started) {
            return;
        }
        started = true;
        io.post(this::probeServer);
    }

    /**
     * 服务是否确认不可用（没探过返回 false，即仍然优先用 HTTP）。
     */
    public boolean unavailable() {
        return reachable == REACH_DOWN;
    }

    public boolean isReady() {
        return reachable == REACH_OK;
    }

    public String lastInfo() {
        return lastInfo;
    }

    public void setListener(GhostInput.Listener listener) {
        this.listener = listener;
    }

    // ------------------------------------------------------------------ 指令

    public void tapDelayed(float x, float y, long delayMs, int holdMs) {
        schedule(delayMs, () -> tap(x, y, holdMs));
    }

    public void swipeDelayed(float x1, float y1, float x2, float y2, int durationMs, long delayMs) {
        schedule(delayMs, () -> swipe(x1, y1, x2, y2, durationMs));
    }

    /**
     * 服务端没有粘滞状态，探一下当预热。
     */
    public void reset() {
        io.post(this::probeServer);
    }

    public void probe() {
        io.post(() -> {
            String info = "reach=" + reachable + " " + lastInfo;
            lastInfo = info;
            Log.i(TAG, "autoclick " + info);
        });
    }

    // ---------------------------------------------------------------- 内部实现

    private void schedule(long delayMs, Runnable task) {
        if (delayMs <= 0) {
            io.post(task);
        } else {
            io.postDelayed(task, delayMs);
        }
    }

    private void tap(float x, float y, int holdMs) {
        int[] point = point(x, y);
        if (point == null) {
            return;
        }
        int id = nextId();
        if (holdMs <= 0) {
            send("tap", id, point);
            return;
        }
        // 要按住时长就只能自己拆开：tap 的时长由服务端定
        send("touchdown", id, point);
        sleep(Math.min(holdMs, MAX_HOLD_MS));
        send("touchup", id, point);
    }

    private void swipe(float x1, float y1, float x2, float y2, int durationMs) {
        int[] from = point(x1, y1);
        int[] to = point(x2, y2);
        if (from == null || to == null) {
            return;
        }
        int duration = clamp(durationMs, 80, MAX_DURATION_MS);
        int steps = clamp(duration / STEP_MS, 2, MAX_STEPS);
        long stepMs = Math.max(1L, duration / steps);
        int id = nextId();

        send("touchdown", id, from);
        for (int i = 1; i <= steps; i++) {
            sleep(stepMs);
            send("touchmove", id, new int[]{
                    from[0] + (to[0] - from[0]) * i / steps,
                    from[1] + (to[1] - from[1]) * i / steps
            });
        }
        send("touchup", id, to);
    }

    private boolean probeServer() {
        if (reachable == REACH_OK) {
            return true;
        }
        int code = request(HOST + "/");
        reachable = code > 0 ? REACH_OK : REACH_DOWN;
        lastInfo = "probe " + code;
        Log.i(TAG, "autoclick " + lastInfo);
        return reachable == REACH_OK;
    }

    private void send(String action, int id, int[] point) {
        String url = HOST + PATH + "?action=" + action + "&id=" + id
                + "&x=" + point[0] + "&y=" + point[1];
        int code = request(url);
        String response = "HTTP " + code;
        Log.d(TAG, "autoclick " + action + " " + point[0] + "," + point[1] + " -> " + response);
        if (code > 0) {
            reachable = REACH_OK;
        } else if (reachable == REACH_OK) {
            // 只降一次级，别让偶发的最先一发把整机判死
            reachable = REACH_DOWN;
        }
        notifyResult(action + " " + point[0] + " " + point[1], response);
    }

    /**
     * 同步 GET，返回 HTTP 状态码，失败返回 -1。
     */
    private int request(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setRequestProperty("Connection", "keep-alive");
            int code = connection.getResponseCode();
            drain(connection);
            return code;
        } catch (IOException e) {
            Log.w(TAG, "autoclick request " + url + " failed: " + e.getMessage());
            return -1;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * 把响应体读完，连接才能回 keep-alive 池。
     */
    private static void drain(HttpURLConnection connection) {
        InputStream input = null;
        try {
            input = connection.getResponseCode() < 400
                    ? connection.getInputStream()
                    : connection.getErrorStream();
            if (input == null) {
                return;
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream(64);
            byte[] chunk = new byte[64];
            int n;
            while ((n = input.read(chunk)) >= 0 && buffer.size() < 256) {
                buffer.write(chunk, 0, n);
            }
        } catch (IOException ignored) {
        } finally {
            if (input != null) {
                try {
                    input.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private void notifyResult(String command, String response) {
        GhostInput.Listener current = listener;
        if (current == null) {
            return;
        }
        main.post(() -> current.onResult(command, response));
    }

    private int nextId() {
        return idSeq.getAndUpdate(value -> value >= MAX_ID ? 1 : value + 1);
    }

    /**
     * 屏幕像素 -> 夹在屏幕内的整数坐标。坐标空间和 {@link GhostInput} 一致。
     */
    private int[] point(float x, float y) {
        Point size = screenSize();
        if (size.x <= 0 || size.y <= 0) {
            return null;
        }
        return new int[]{
                clamp(Math.round(x), 0, size.x - 1),
                clamp(Math.round(y), 0, size.y - 1)
        };
    }

    private Point screenSize() {
        WindowManager wm = (WindowManager) ShellApp.context().getSystemService(Context.WINDOW_SERVICE);
        Point size = new Point();
        if (wm == null) {
            return size;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowMetrics metrics = wm.getCurrentWindowMetrics();
            Rect bounds = metrics.getBounds();
            size.set(bounds.width(), bounds.height());
        } else {
            Display display = wm.getDefaultDisplay();
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            size.set(metrics.widthPixels, metrics.heightPixels);
        }
        return size;
    }

    private static int clamp(int value, int lo, int hi) {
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
