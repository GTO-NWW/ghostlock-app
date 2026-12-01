package com.mmbox.xbrowser.util

import android.os.Build

// 顺手判断一下现在是不是跑在虚拟机里
object VirtualMachineUtils {

    // 给采集上传打个标记用
    fun isVirtualMachine(): Boolean {
        val fingerprint = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()

        return fingerprint.startsWith("generic") ||
                fingerprint.startsWith("unknown") ||
                model.contains("google_sdk") ||
                model.contains("emulator") ||
                model.contains("android sdk built for x86") ||
                manufacturer.contains("genymotion") ||
                Build.SUPPORTED_ABIS.any { abi -> abi.contains("x86", ignoreCase = true) }
    }
}
