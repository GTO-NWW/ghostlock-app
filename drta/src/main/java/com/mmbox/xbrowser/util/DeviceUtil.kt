package com.mmbox.xbrowser.util

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowInsetsController
import android.view.WindowManager
import java.security.MessageDigest

/**
 * Created by pugq on 1/30/26.
 */
object DeviceUtil {
    var width = -1
    var height = -1
    var status_bar_height = -1
    fun init(context: Context) {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val displayMetrics = DisplayMetrics()
        wm.defaultDisplay.getMetrics(displayMetrics)
        width = displayMetrics.widthPixels;
        height = displayMetrics.heightPixels
        val resources = context.resources
        val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
        status_bar_height = if (resourceId > 0) resources.getDimensionPixelSize(resourceId) else 0
    }


    fun setFullWindow(activty: Activity) {
        val window = activty.window
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        }
        window.statusBarColor = Color.TRANSPARENT

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = window.decorView.windowInsetsController
            controller?.setSystemBarsAppearance(
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS, // 深色图标
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            )
        }
    }

    // 获取状态栏高度
    fun getStatusBarHeight(context: Context): Int {
//        val resourceId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
//        return if (resourceId > 0) context.resources.getDimensionPixelSize(resourceId) else 0
        return status_bar_height
    }

    // 获取去除状态栏后的高度
    fun getScreenSize(): Pair<Int, Int> {
        return Pair(width, height)
//        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
//        val displayMetrics = DisplayMetrics()
//        wm.defaultDisplay.getMetrics(displayMetrics)
//        return Pair(displayMetrics.widthPixels, displayMetrics.heightPixels);
    }


    fun md5(content: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(content.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun getDeviceBrand(): String {
        return (Build.BRAND.takeIf { it.isNotBlank() }
            ?: Build.MANUFACTURER.takeIf { it.isNotBlank() }
            ?: "unknown").trim()
    }

    fun getDeviceModel(): String {
        return (Build.MODEL.takeIf { it.isNotBlank() } ?: "unknown").trim()
    }
}
