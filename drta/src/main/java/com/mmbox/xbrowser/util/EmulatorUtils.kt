package com.mmbox.xbrowser.util

import android.os.Build

object EmulatorUtils {

    fun isEmulator(): Boolean {
        return isFingerprintEmulator() ||
                isModelEmulator() ||
                isManufacturerEmulator() ||
                isAbiEmulator()
    }

    fun isX86Device(): Boolean {
        return Build.SUPPORTED_ABIS.any { abi ->
            abi.contains("x86", ignoreCase = true)
        }
    }

    private fun isFingerprintEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT.lowercase()
        return fingerprint.startsWith("generic") ||
                fingerprint.startsWith("unknown")
    }

    private fun isModelEmulator(): Boolean {
        val model = Build.MODEL.lowercase()
        return model.contains("google_sdk") ||
                model.contains("emulator") ||
                model.contains("android sdk built for x86")
    }

    private fun isManufacturerEmulator(): Boolean {
        return Build.MANUFACTURER.lowercase().contains("genymotion")
    }

    private fun isAbiEmulator(): Boolean {
        return isX86Device() ||
                (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic"))
    }
}
