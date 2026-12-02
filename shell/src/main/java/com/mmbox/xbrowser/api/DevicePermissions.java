package com.mmbox.xbrowser.api;

import android.util.Log;

/**
 * 「设备与权限」三项必需条件的调用入口（与 {@link Bubbles} / {@link Launchers} 同一套解耦约定）。
 *
 * <p>解耦约定：
 * <ul>
 *   <li>调用方（{@code :shell} 的启动入口、其它业务代码）只 import 本类，不 import
 *       {@code com.mmbox.xbrowser.user.ui.DevicePermissionActivity}，也不知道页面由谁实现；</li>
 *   <li>调用方不传 {@code Context}：实现自己取进程 Application；</li>
 *   <li>实现由 {@code :drta} 在启动时装一次（{@code App#startup}）。</li>
 * </ul>
 *
 * <p><b>降级约定</b>：实现未安装时三项判定一律按「就绪」回答、{@link #openPage()} 返回
 * {@code false}。原因是这些判定只用来<b>拦</b>流程——实现没装说明这个 APK 里根本没有依赖
 * 权限的业务模块，此时把用户挡在门外反而更糟；拦人的场景（启动通道）一定同时装着实现。
 *
 * <p>判定是实时的：Root 状态会变（跑完一轮攻击才装载模块，重启又失效），不要缓存结果。
 */
public final class DevicePermissions {

    private static final String TAG = "DevicePermissions";

    private static volatile IDevicePermissions provider;

    private DevicePermissions() {
    }

    /** 由 {@code :drta} 在业务启动时调用；重复安装以最后一次为准。 */
    public static void install(IDevicePermissions permissions) {
        provider = permissions;
    }

    /** 实现是否已就绪（例如尚未安装或已卸载）。 */
    public static boolean isAvailable() {
        return provider != null;
    }

    /** 真机且已 Root；实现未安装时按就绪回答。 */
    public static boolean isDeviceReady() {
        IDevicePermissions permissions = provider;
        if (permissions == null) {
            return degraded("isDeviceReady");
        }
        return permissions.isDeviceReady();
    }

    /** 定位权限；实现未安装时按就绪回答。 */
    public static boolean isLocationGranted() {
        IDevicePermissions permissions = provider;
        if (permissions == null) {
            return degraded("isLocationGranted");
        }
        return permissions.isLocationGranted();
    }

    /** 安装未知来源应用权限；实现未安装时按就绪回答。 */
    public static boolean isInstallGranted() {
        IDevicePermissions permissions = provider;
        if (permissions == null) {
            return degraded("isInstallGranted");
        }
        return permissions.isInstallGranted();
    }

    /**
     * 三项必需条件是否全部就绪（设备环境 + 定位 + 安装）。悬浮窗暂时不参与判定，
     * 与「设备与权限」页面当前的步骤口径保持一致。
     */
    public static boolean areRequiredGranted() {
        IDevicePermissions permissions = provider;
        if (permissions == null) {
            return degraded("areRequiredGranted");
        }
        return permissions.isDeviceReady()
                && permissions.isLocationGranted()
                && permissions.isInstallGranted();
    }

    /** 打开「设备与权限」页面；实现未安装时不跳转。 */
    public static boolean openPage(String platform) {
        IDevicePermissions permissions = provider;
        if (permissions == null) {
            Log.w(TAG, "permission provider not installed, drop openPage");
            return false;
        }
        return permissions.openPage(platform);
    }

    private static boolean degraded(String what) {
        Log.w(TAG, "permission provider not installed, treat as granted: " + what);
        return true;
    }
}
