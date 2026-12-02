package com.mmbox.xbrowser.api;

/**
 * 「设备与权限」三项必需条件的契约（实现在 {@code :drta}，契约在 api 包）。
 *
 * <p>为什么要有这层：
 * <ul>
 *   <li>{@code :shell} 的启动入口（{@link Launchers}）必须能判断「现在能不能起进程」，
 *       但判定用的东西全在业务侧——真机/Root 结论在 {@code DeviceEnvChecker}、权限页在
 *       {@code DevicePermissionActivity}，{@code :shell} 不能反依赖 {@code :drta}；</li>
 *   <li>反过来说，权限页与启动入口共用同一份判定，不能在两边各写一份
 *       {@code checkSelfPermission}，否则「页面显示已授权、启动仍被拦」这类不一致迟早出现。</li>
 * </ul>
 *
 * <p>实现由 {@code :drta} 在启动时装一次（{@code App#startup}），未安装时见
 * {@link DevicePermissions} 的降级约定。实现必须<b>实时</b>回答，不能缓存：Root 状态会随
 * 一次攻击跑完出现、随重启消失。
 *
 * @see DevicePermissions 调用入口
 */
public interface IDevicePermissions {

    /** 真机且已 Root（页面第 1 步「设备环境」）。 */
    boolean isDeviceReady();

    /**
     * 定位权限（页面第 2 步）：精定位、粗定位与后台定位（「始终允许」）都已授权。
     *
     * <p>后台定位必须算进来且不能和前台定位一起申请：Android 11+（targetSdk 30+）把
     * {@code ACCESS_BACKGROUND_LOCATION} 从前台对话框里摘掉了，只能在前台授权后再单独申请一次。
     * 实现负责把这一步拆开，调用方只读结论。
     */
    boolean isLocationGranted();

    /** 「安装未知来源应用」权限（页面第 3 步）。 */
    boolean isInstallGranted();

    /**
     * 打开「设备与权限」页面。调用方可能不是 Activity，实现自己用 Application 加
     * {@code FLAG_ACTIVITY_NEW_TASK} 起飞，不要求调用方持有 Context。
     *
     * @return 是否成功发起跳转（后台被系统拦掉也算失败）
     */
    boolean openPage(String platform);
}
