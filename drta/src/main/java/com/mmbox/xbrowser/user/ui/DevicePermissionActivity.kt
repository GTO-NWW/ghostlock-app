package com.mmbox.xbrowser.user.ui

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.RouterUtil
import com.mmbox.xbrowser.poker.PokerPlatform
import com.mmbox.xbrowser.user.permission.DevicePermissionGate
import com.mmbox.xbrowser.util.DeviceEnvChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 首页二级页面：设备与权限。
 * 真机 / Root 检测、定位、安装权限状态与开启动线（悬浮窗权限暂时不下发，见 [buildSteps]）。
 *
 * 三项判定都走 [DevicePermissionGate]：`:shell` 的启动入口（`Launchers`）启动前用的是同一份
 * 结论，页面显示与启动门禁不会不一致。
 */
class DevicePermissionActivity : AppCompatActivity() {

    private lateinit var llSteps: LinearLayout
    private lateinit var tvProgress: TextView
    private lateinit var btnOpenWePoker: Button
    private lateinit var platform: String

    private var envResult: DeviceEnvChecker.Result? = null
    private var envChecking = false

    private val stepViews = mutableListOf<StepViewHolder>()

    /**
     * 前台定位（精/粗）结果。Android 11+（targetSdk 30+）不接受把 `ACCESS_BACKGROUND_LOCATION`
     * 和前台定位放在同一次申请里，前台拿到之后再单独申请一次后台。
     */
    private val foregroundLocationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (DevicePermissionGate.nextLocationStep() ==
                DevicePermissionGate.LocationStep.Background
            ) {
                backgroundLocationLauncher.launch(DevicePermissionGate.backgroundLocationPermission)
            }
            refreshStatuses()
        }

    /** 后台定位（「始终允许」）结果；系统在 Android 11+ 用整页 UI 呈现。 */
    private val backgroundLocationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            refreshStatuses()
        }

    private class StepViewHolder(
        val badge: TextView,
        val title: TextView,
        val desc: TextView,
        val status: TextView,
        val action: Button
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_device_permission)

        llSteps = findViewById(R.id.llSteps)
        tvProgress = findViewById(R.id.tvProgress)
        btnOpenWePoker = findViewById(R.id.btnOpenWePoker)
        platform = intent.getStringExtra("platform") ?: ""

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnHelp).setOnClickListener { showHelpDialog() }

        if (platform.isEmpty()) {
            btnOpenWePoker.visibility = View.GONE
        }
        btnOpenWePoker.setOnClickListener {
            App.mixpanel(this).track(
                "game_entry_clicked",
                JSONObject(
                    mapOf(
                        "platform" to "android",
                        "game_platform" to PokerPlatform.WE,
                        "entry_point" to "device_permission"
                    )
                )
            )
            openWePoker()
        }

        buildSteps()
    }

    override fun onResume() {
        super.onResume()
        /* 环境检测放在 onResume：root 状态会在本页退到后台时变化（跑完一轮攻击才装载模块，
         * 重启后又失效），所以每次回到页面都重新问一遍，而不是重画上一次的 `envResult`；
         * 首次进入也由这里触发（onCreate 之后必然紧跟一次 onResume）。已在检测中则只重画。 */
        if (envChecking) refreshStatuses() else runEnvCheck()
    }

    // ---------------- 步骤 ----------------

    private fun buildSteps() {
        llSteps.removeAllViews()
        stepViews.clear()

        /* 悬浮窗权限暂时注释：AI 助手的悬浮球入口还没接，先用不上这个权限，不必拦用户。
         * 恢复时同时放开这里的两行、[onStepAction] 的 case 与 [refreshStatuses] 的悬浮窗段
         * （三处都用 `overlay` 关键字标注了），再把 [stepViews] 的下标改回 4 步顺序。 */
        val titles = listOf(
            R.string.device_step_env_title,
//            R.string.device_step_overlay_title, // overlay
            R.string.device_step_location_title,
            R.string.device_step_install_title
        )
        val descs = listOf(
            R.string.device_step_env_desc,
//            R.string.device_step_overlay_desc, // overlay
            R.string.device_step_location_desc,
            R.string.device_step_install_desc
        )

        titles.forEachIndexed { index, titleRes ->
            val itemView = LayoutInflater.from(this)
                .inflate(R.layout.item_drta_setup_step, llSteps, false)
            val holder = StepViewHolder(
                badge = itemView.findViewById(R.id.tvStepBadge),
                title = itemView.findViewById(R.id.tvStepTitle),
                desc = itemView.findViewById(R.id.tvStepDesc),
                status = itemView.findViewById(R.id.tvStepStatus),
                action = itemView.findViewById(R.id.btnStepAction)
            )
            holder.title.text = getString(titleRes)
            holder.desc.text = getString(descs[index])
            holder.badge.text = (index + 1).toString()
            holder.action.setOnClickListener { onStepAction(index) }
            llSteps.addView(itemView)
            stepViews.add(holder)
            if (index < titles.size - 1) {
                llSteps.addView(divider())
            }
        }
        refreshStatuses()
    }

    private fun divider(): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                1
            )
            setBackgroundColor(
                ContextCompat.getColor(
                    this@DevicePermissionActivity,
                    R.color.drta_line
                )
            )
        }
    }

    private fun onStepAction(index: Int) {
        when (index) {
            0 -> onEnvStepAction()
//            1 -> openOverlaySettings() // overlay
            1 -> requestLocationPermission()
            2 -> openInstallSettings()
        }
    }

    /**
     * 「设备环境」不是系统权限：未就绪时按钮是「去授权」，跳宿主注入的 GhostLock 攻击/装载页
     * （[DeviceEnvChecker.openRootSetup]），跑完一轮、模块装载之后 [DeviceEnvChecker.RootProbe]
     * 才会变 true；退回来时 [onResume] 自己重新检测，所以这里不等结果。
     * 已在检测中，或已经就绪（真机 + 已 Root）时，按钮只是「重新检测」。
     */
    private fun onEnvStepAction() {
        val env = envResult
        if (envChecking || env == null || (env.isRealDevice && env.hasRoot)) {
            runEnvCheck()
            return
        }
        if (!DeviceEnvChecker.openRootSetup()) {
            /* 宿主没装注入（单模块调试）或后台起飞被拦：给提示，不要点了没反应。 */
            Toast.makeText(this, R.string.open_settings_failed, Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------- 状态刷新 ----------------

    private fun refreshStatuses() {
        if (stepViews.size < 3) {
            return
        }
        val doneColor = ContextCompat.getColor(this, R.color.drta_green)
        val pendingColor = ContextCompat.getColor(this, R.color.drta_gold)

        // 1. 设备环境
        val env = envResult
        val envHolder = stepViews[0]
        when {
            envChecking -> {
                envHolder.status.text = getString(R.string.device_status_checking)
                envHolder.status.setTextColor(pendingColor)
            }

            env == null -> {
                envHolder.status.text = getString(R.string.device_status_checking)
                envHolder.status.setTextColor(pendingColor)
            }

            env.isEmulator -> {
                envHolder.status.text = getString(R.string.device_status_emulator)
                envHolder.status.setTextColor(pendingColor)
            }

            env.hasRoot -> {
                envHolder.status.text = getString(R.string.device_status_real_rooted)
                envHolder.status.setTextColor(doneColor)
            }

            else -> {
                envHolder.status.text = getString(R.string.device_status_real_unrooted)
                envHolder.status.setTextColor(pendingColor)
            }
        }
        /* 未就绪且有结论时按钮是「去授权」（打开 GhostLock 页），其余情况是「重新检测」。 */
        val envReady = env != null && !envChecking && env.isRealDevice && env.hasRoot
        envHolder.action.text = getString(
            if (env != null && !envChecking && !envReady) {
                R.string.device_action_grant
            } else {
                R.string.device_action_recheck
            }
        )
        setStepDone(envHolder, envReady)

        // 悬浮窗权限（暂时注释，见 buildSteps；恢复时插回定位之前）
//        val overlayGranted = Settings.canDrawOverlays(this) // overlay
//        val overlayHolder = stepViews[1] // overlay
//        overlayHolder.status.text = getString(
//            if (overlayGranted) R.string.device_status_enabled else R.string.device_status_disabled
//        )
//        overlayHolder.status.setTextColor(if (overlayGranted) doneColor else pendingColor)
//        overlayHolder.action.text = getString(
//            if (overlayGranted) R.string.device_action_recheck else R.string.device_action_enable
//        )
//        setStepDone(overlayHolder, overlayGranted)

        // 定位权限
        val locationGranted = DevicePermissionGate.isLocationGranted
        val locationHolder = stepViews[1]
        locationHolder.status.text = getString(
            if (locationGranted) R.string.device_status_granted else R.string.device_status_denied
        )
        locationHolder.status.setTextColor(if (locationGranted) doneColor else pendingColor)
        locationHolder.action.text = getString(
            if (locationGranted) R.string.device_action_recheck else R.string.device_action_grant
        )
        setStepDone(locationHolder, locationGranted)

        // 安装权限
        val installGranted = DevicePermissionGate.isInstallGranted
        val installHolder = stepViews[2]
        installHolder.status.text = getString(
            if (installGranted) R.string.device_status_allowed else R.string.device_status_not_allowed
        )
        installHolder.status.setTextColor(if (installGranted) doneColor else pendingColor)
        installHolder.action.text = getString(
            if (installGranted) R.string.device_action_recheck else R.string.device_action_enable
        )
        setStepDone(installHolder, installGranted)

        val doneCount = listOf(
            envReady,
//            overlayGranted, // overlay
            locationGranted,
            installGranted
        ).count { it }
        tvProgress.text = getString(R.string.device_progress_format, doneCount, stepViews.size)
        btnOpenWePoker.isEnabled = doneCount == stepViews.size
    }

    private fun setStepDone(holder: StepViewHolder, done: Boolean) {
        val context = this
        if (done) {
            holder.badge.text = "✓"
            holder.badge.setBackgroundResource(R.drawable.bg_drta_step_badge_done)
            holder.badge.setTextColor(ContextCompat.getColor(context, R.color.drta_green))
        } else {
            holder.badge.text = (stepViews.indexOf(holder) + 1).toString()
            holder.badge.setBackgroundResource(R.drawable.bg_drta_step_badge)
            holder.badge.setTextColor(ContextCompat.getColor(context, R.color.drta_gold))
        }
    }

    // ---------------- 各项检测 ----------------

    private fun runEnvCheck() {
        envChecking = true
        stepViews.getOrNull(0)?.status?.text = getString(R.string.device_status_checking)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { DeviceEnvChecker.check() }
            envResult = result
            envChecking = false
            refreshStatuses()
        }
    }

    /** 定位分两级：前台（精/粗）一次、后台（「始终允许」）再一次，缺哪级申请哪级。 */
    private fun requestLocationPermission() {
        when (DevicePermissionGate.nextLocationStep()) {
            DevicePermissionGate.LocationStep.Granted -> refreshStatuses()
            DevicePermissionGate.LocationStep.Foreground ->
                foregroundLocationLauncher.launch(
                    DevicePermissionGate.foregroundLocationPermissions
                )

            DevicePermissionGate.LocationStep.Background ->
                backgroundLocationLauncher.launch(DevicePermissionGate.backgroundLocationPermission)
        }
    }

    /* 悬浮窗权限暂时注释，随 buildSteps 一起恢复。 */
//    private fun openOverlaySettings() {
//        if (Settings.canDrawOverlays(this)) {
//            refreshStatuses()
//            return
//        }
//        runCatching {
//            startActivity(
//                Intent(
//                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
//                    Uri.parse("package:$packageName")
//                )
//            )
//        }.onFailure {
//            Toast.makeText(this, R.string.open_settings_failed, Toast.LENGTH_SHORT).show()
//        }
//    }

    private fun openInstallSettings() {
        if (DevicePermissionGate.isInstallGranted) {
            refreshStatuses()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                )
            }.onFailure {
                Toast.makeText(this, R.string.open_settings_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openWePoker() {
        if (!DevicePermissionGate.isLocationGranted) {
            requestLocationPermission()
            return
        }
        RouterUtil.startPokerH5(platform ?: "")
    }

    // ---------------- 帮助弹窗 ----------------

    private fun showHelpDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val content = layoutInflater.inflate(R.layout.dialog_device_help, null)
        dialog.setContentView(content)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (resources.displayMetrics.widthPixels * 0.86f).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            setGravity(Gravity.CENTER)
        }
        content.findViewById<TextView>(R.id.tvDialogBody).text =
            getString(R.string.device_help_body)
        content.findViewById<View>(R.id.btnDialogConfirm).setOnClickListener { dialog.dismiss() }
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.86f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
    }
}
