package com.mmbox.xbrowser.user.permission

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.api.IDevicePermissions
import com.mmbox.xbrowser.user.ui.DevicePermissionActivity
import com.mmbox.xbrowser.util.DeviceEnvChecker

/**
 * [IDevicePermissions] 的 `:drta` 实现，由 `App#startup` 装进
 * `com.mmbox.xbrowser.api.DevicePermissions`。
 *
 * 这里是三项必需条件的**唯一**判定处：「设备与权限」页刷新状态、`:shell` 启动入口的启动前
 * 门禁都读它，页面与门禁不会各写一份 `checkSelfPermission`（否则「页面已授权、启动仍被拦」
 * 这类不一致迟早出现）。悬浮窗权限暂时不参与判定（页面第 2 步已暂时注释）。
 *
 * 所有判定都是实时查询：Root 状态随一次攻击跑完出现、随重启消失，不能缓存。
 *
 * 定位拆成「前台」与「后台」两级，是因为 Android 11+（targetSdk 30+）不允许把
 * `ACCESS_BACKGROUND_LOCATION` 和前台定位放进同一次 `requestPermissions`：一次申请只会给出
 * 精/粗定位，后台定位要等前台授权之后再单独申请一次（系统用整页 UI 呈现）。当前一步该申请什么
 * 由 [nextLocationStep] 统一回答，调用方只负责按结果起飞，不再各自拼权限数组。
 */
object DevicePermissionGate : IDevicePermissions {

    /** 前台定位：一次系统对话框即可同时给出精定位与粗定位。 */
    val foregroundLocationPermissions = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    /** 后台定位（「始终允许」）：必须在前台定位授权之后单独申请。 */
    val backgroundLocationPermission = Manifest.permission.ACCESS_BACKGROUND_LOCATION

    /** 定位授权的下一步；[Granted] 表示前台与后台都已给全。 */
    enum class LocationStep { Foreground, Background, Granted }

    fun isForegroundLocationGranted(): Boolean = foregroundLocationPermissions.all(::isGranted)

    fun isBackgroundLocationGranted(): Boolean = isGranted(backgroundLocationPermission)

    /** 现在该申请哪一级定位，调用方用它决定弹哪个框。 */
    fun nextLocationStep(): LocationStep = when {
        !isForegroundLocationGranted() -> LocationStep.Foreground
        !isBackgroundLocationGranted() -> LocationStep.Background
        else -> LocationStep.Granted
    }

    /** 真机 + 已 Root。结论来自 [DeviceEnvChecker]（Root 由宿主注入的 GhostLock 状态给出）。 */
    override fun isDeviceReady(): Boolean {
        val result = DeviceEnvChecker.check()
        return result.isRealDevice && result.hasRoot
    }

    /** 启动门禁口径：前台（精+粗）与后台定位都已授权。 */
    override fun isLocationGranted(): Boolean =
        isForegroundLocationGranted() && isBackgroundLocationGranted()

    private fun isGranted(permission: String): Boolean {
        val context = App.instance().application() ?: return false
        return ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
    }

    /** minSdk 31，`canRequestPackageInstalls` 一直可用；保留版本判断以便未来放宽 floor。 */
    override fun isInstallGranted(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return true
        }
        val context = App.instance().application() ?: return false
        return context.packageManager.canRequestPackageInstalls()
    }

    override fun openPage(platform: String): Boolean {
        val context = App.instance().application() ?: return false
        val intent = Intent(
            context,
            DevicePermissionActivity::class.java
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.putExtra("platform", platform);
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
