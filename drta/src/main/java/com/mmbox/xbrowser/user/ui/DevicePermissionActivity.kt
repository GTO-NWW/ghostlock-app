package com.mmbox.xbrowser.user.ui

import android.Manifest
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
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
import com.mmbox.xbrowser.util.DeviceEnvChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 首页二级页面：设备与权限。
 * 真机 / Root 检测、悬浮窗、定位、安装权限状态与开启动线。
 */
class DevicePermissionActivity : AppCompatActivity() {

    private lateinit var llSteps: LinearLayout
    private lateinit var tvProgress: TextView
    private lateinit var btnOpenWePoker: Button

    private var envResult: DeviceEnvChecker.Result? = null
    private var envChecking = false

    private val stepViews = mutableListOf<StepViewHolder>()

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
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

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnHelp).setOnClickListener { showHelpDialog() }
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

        val titles = listOf(
            R.string.device_step_env_title,
            R.string.device_step_overlay_title,
            R.string.device_step_location_title,
            R.string.device_step_install_title
        )
        val descs = listOf(
            R.string.device_step_env_desc,
            R.string.device_step_overlay_desc,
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
            setBackgroundColor(ContextCompat.getColor(this@DevicePermissionActivity, R.color.drta_line))
        }
    }

    private fun onStepAction(index: Int) {
        when (index) {
            0 -> runEnvCheck()
            1 -> openOverlaySettings()
            2 -> requestLocationPermission()
            3 -> openInstallSettings()
        }
    }

    // ---------------- 状态刷新 ----------------

    private fun refreshStatuses() {
        if (stepViews.size < 4) {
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
        envHolder.action.text = getString(R.string.device_action_recheck)
        setStepDone(envHolder, env != null && env.isRealDevice && env.hasRoot)

        // 2. 悬浮窗权限
        val overlayGranted = Settings.canDrawOverlays(this)
        val overlayHolder = stepViews[1]
        overlayHolder.status.text = getString(
            if (overlayGranted) R.string.device_status_enabled else R.string.device_status_disabled
        )
        overlayHolder.status.setTextColor(if (overlayGranted) doneColor else pendingColor)
        overlayHolder.action.text = getString(
            if (overlayGranted) R.string.device_action_recheck else R.string.device_action_enable
        )
        setStepDone(overlayHolder, overlayGranted)

        // 3. 定位权限
        val locationGranted = isLocationGranted()
        val locationHolder = stepViews[2]
        locationHolder.status.text = getString(
            if (locationGranted) R.string.device_status_granted else R.string.device_status_denied
        )
        locationHolder.status.setTextColor(if (locationGranted) doneColor else pendingColor)
        locationHolder.action.text = getString(
            if (locationGranted) R.string.device_action_recheck else R.string.device_action_grant
        )
        setStepDone(locationHolder, locationGranted)

        // 4. 安装权限
        val installGranted = canInstallPackages()
        val installHolder = stepViews[3]
        installHolder.status.text = getString(
            if (installGranted) R.string.device_status_allowed else R.string.device_status_not_allowed
        )
        installHolder.status.setTextColor(if (installGranted) doneColor else pendingColor)
        installHolder.action.text = getString(
            if (installGranted) R.string.device_action_recheck else R.string.device_action_enable
        )
        setStepDone(installHolder, installGranted)

        val doneCount = listOf(
            env != null && env.isRealDevice && env.hasRoot,
            overlayGranted,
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

    private fun isLocationGranted(): Boolean {
        val permissions = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        return permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestLocationPermission() {
        if (isLocationGranted()) {
            refreshStatuses()
            return
        }
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    private fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    private fun openOverlaySettings() {
        if (Settings.canDrawOverlays(this)) {
            refreshStatuses()
            return
        }
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }.onFailure {
            Toast.makeText(this, R.string.open_settings_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openInstallSettings() {
        if (canInstallPackages()) {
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
        if (!isLocationGranted()) {
            requestLocationPermission()
            return
        }
        RouterUtil.startPokerH5(PokerPlatform.WE)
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
        content.findViewById<TextView>(R.id.tvDialogBody).text = getString(R.string.device_help_body)
        content.findViewById<View>(R.id.btnDialogConfirm).setOnClickListener { dialog.dismiss() }
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.86f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
    }
}
