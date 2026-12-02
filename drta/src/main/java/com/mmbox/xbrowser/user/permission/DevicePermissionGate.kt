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
 */
object DevicePermissionGate : IDevicePermissions {

    private val locationPermissions = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )

    /** 真机 + 已 Root。结论来自 [DeviceEnvChecker]（Root 由宿主注入的 GhostLock 状态给出）。 */
    override fun isDeviceReady(): Boolean {
        val result = DeviceEnvChecker.check()
        return result.isRealDevice && result.hasRoot
    }

    override fun isLocationGranted(): Boolean {
        val context = App.instance().application() ?: return false
        return locationPermissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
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
        val intent = Intent(context, DevicePermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.putExtra("platform", platform);
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
