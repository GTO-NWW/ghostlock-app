package com.ghostlock.app.data

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/**
 * Our own `kernelsu.ko` builds (CONFIG_KSU_DEBUG, see `third_party/kernelsu/ko`).
 *
 * The module that ships inside `libksud.so` drops the manager-appid parameter and
 * pins the manager to the KernelSU package name, so an app with its own package
 * can never be the manager. Our build keeps the parameter, which the root script
 * writes with this app's uid; `ksud insmod` loads it by path.
 */
internal object KernelModules {
    const val AssetDirectory = "ksu_ko"

    /** `6.1.138-android14-11-g…` → `android14-6.1` (the KMI naming ksud uses). */
    fun kmiFor(release: String): String? {
        val version = Regex("^\\d+\\.\\d+").find(release) ?: return null
        val android = Regex("android(\\d+)").find(release) ?: return null
        return "android${android.groupValues[1]}-${version.value}"
    }

    /**
     * Makes sure the module for [release] sits in the app's private directory and
     * returns that directory (the root script resolves `<dir>/<kmi>_kernelsu.ko`).
     */
    fun prepare(context: Context, workDir: File, release: String): File {
        val dir = File(workDir, "ko")
        val kmi = kmiFor(release)
        if (kmi == null) return dir
        val target = File(dir, "${kmi}_kernelsu.ko")
        if (target.isFile && target.length() > 0L) return dir
        runCatching {
            dir.mkdirs()
            context.assets.open("$AssetDirectory/${kmi}_kernelsu.ko").use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
        }.onFailure {
            android.util.Log.w("GhostLock", "kernel module unpack failed for $kmi", it)
            target.delete()
        }
        return dir
    }
}
