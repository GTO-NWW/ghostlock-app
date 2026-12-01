package com.mmbox.xbrowser.util

import android.os.Build
import java.io.File

/**
 * 真机 / Root 环境检测，供「设备与权限」页面使用。
 */
object DeviceEnvChecker {

    data class Result(
        val isEmulator: Boolean,
        val hasRoot: Boolean
    ) {
        val isRealDevice: Boolean get() = !isEmulator
    }

    private val suPaths = listOf(
        "/system/app/Superuser.apk",
        "/sbin/su",
        "/system/bin/su",
        "/system/xbin/su",
        "/data/local/su",
        "/data/local/bin/su",
        "/data/local/xbin/su",
        "/system/sd/xbin/su",
        "/system/bin/failsafe/su",
        "/su/bin/su",
        "/system/xbin/daemonsu",
        "/system/etc/init.d/99SuperSUDaemon"
    )

    fun check(): Result {
        return Result(
            isEmulator = EmulatorUtils.isEmulator(),
            hasRoot = hasRoot()
        )
    }

    private fun hasRoot(): Boolean {
        if (suPaths.any { path -> runCatching { File(path).exists() }.getOrDefault(false) }) {
            return true
        }
        val tags = Build.TAGS.orEmpty()
        if (tags.contains("test-keys")) {
            return true
        }
        return runCatching {
            val process = ProcessBuilder("which", "su").redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor() == 0 && output.isNotBlank()
        }.getOrDefault(false)
    }
}
