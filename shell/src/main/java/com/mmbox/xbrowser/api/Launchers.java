package com.mmbox.xbrowser.api;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 会话启动 API 的调用入口：<b>异步 + 结果回调</b>。
 *
 * <p>解耦约定（与 {@link Bubbles} 同一套）：
 * <ul>
 *   <li>业务模块（{@code :drta}）只 import 本类，不 import {@code com.kmxs.reader.shell.*}
 *       的实现类，二进制落盘名 / 参数 / 日志路径 / 提权方式改动不影响业务侧；</li>
 *   <li>调用方不传 {@code Context}，实现方自己取进程 Application；</li>
 *   <li>实现由 {@code :shell} 在启动时装一次（{@code ShellApp#onCreate}），未安装时
 *       直接回报失败，不抛异常。</li>
 * </ul>
 *
 * <p>线程约定：
 * <ul>
 *   <li>{@link #startWpk} / {@link #startAa} 可以从任意线程调用（含主线程），立刻返回；
 *       真正的拷贝 / 提权 / spawn 在内部工作线程完成；</li>
 *   <li>{@link ILauncher.Callback} 一定在主线程回调，且每次调用最多回调一次；
 *       超时（{@value #START_TIMEOUT_MS} ms 没拿到 spawn 结果）按失败回报。</li>
 * </ul>
 *
 * <p><b>启动前门禁</b>：两条通道在 spawn 之前都先问一遍 {@link DevicePermissions}——真机已 Root、
 * 定位、安装未知来源，三项缺一项就只跳「设备与权限」页面并按失败回报，不再起进程
 * （缺定位拿不到地区、缺安装装不了更新、没 Root 起不来壳层，起了也是白耗一次拷贝 + 提权）。
 */
public final class Launchers {

    private static final String TAG = "Launchers";

    /** 启动结果等待上限：这么久还没等到 spawn 结果就按失败回报（实现方与调用方共用）。 */
    public static final long START_TIMEOUT_MS = 10_000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "launcher-api");
        thread.setDaemon(true);
        return thread;
    });

    private static volatile ILauncher provider;

    private Launchers() {
    }

    /** 由 {@code :shell} 在 Application 启动时调用；重复安装以最后一次为准。 */
    public static void install(ILauncher launcher) {
        provider = launcher;
    }

    /** 实现是否已就绪（例如尚未安装或已卸载）。 */
    public static boolean isAvailable() {
        return provider != null;
    }

    /** 异步启动 WPK 通道，不关心结果。 */
    public static void startWpk() {
        startWpk(null);
    }

    /** 异步启动 WPK 通道；{@code callback} 可为 {@code null}。 */
    public static void startWpk(ILauncher.Callback callback) {
        start("startWpk", (launcher, cb) -> launcher.startWpk(cb), callback);
    }

    /** 异步启动 AA 通道，不关心结果。 */
    public static void startAa() {
        startAa(null);
    }

    /** 异步启动 AA 通道；{@code callback} 可为 {@code null}。 */
    public static void startAa(ILauncher.Callback callback) {
        start("startAa", (launcher, cb) -> launcher.startAa(cb), callback);
    }

    /**
     * 只做气泡授权（不启动进程）。内部同样是异步的，没有结果回调：授权成功由实现方发气泡，
     * 失败只看日志。
     */
    public static void grantBubble() {
        ILauncher launcher = provider;
        if (launcher == null) {
            Log.w(TAG, "launcher not installed, drop grantBubble");
            return;
        }
        WORKER.execute(() -> {
            try {
                launcher.grantBubble();
            } catch (RuntimeException e) {
                Log.e(TAG, "grantBubble failed", e);
            }
        });
    }

    // ---------------- internals ----------------

    private interface Starter {
        void start(ILauncher launcher, ILauncher.Callback callback);
    }

    private static void start(String what, Starter starter, ILauncher.Callback callback) {
        ILauncher.Callback mainThread = callback == null ? null
                : (success, message) -> MAIN.post(() -> callback.onResult(success, message));
        ILauncher launcher = provider;
        if (launcher == null) {
            Log.w(TAG, "launcher not installed, drop " + what);
            if (mainThread != null) {
                mainThread.onResult(false, "壳层未初始化");
            }
            return;
        }
        WORKER.execute(() -> {
            /* 门禁放在工作线程：判定要读文件系统 / 进程表（Root 探测），不该压主线程。
             * 跳页面回主线程飞，回调由 mainThread 包装器统一转主线程。 */
            if (!DevicePermissions.areRequiredGranted()) {
                Log.w(TAG, "device permissions not ready, open page instead of " + what);
                MAIN.post(DevicePermissions::openPage);
                if (mainThread != null) {
                    mainThread.onResult(false, "请先完成设备与权限检查");
                }
                return;
            }
            try {
                starter.start(launcher, mainThread);
            } catch (RuntimeException e) {
                Log.e(TAG, what + " failed", e);
                if (mainThread != null) {
                    mainThread.onResult(false, "启动异常: " + e.getMessage());
                }
            }
        });
    }
}
