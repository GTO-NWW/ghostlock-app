package com.ghostlock.manager

import android.content.Context
import java.io.File

/**
 * "This boot has loaded the KernelSU module", read from the marker the root script
 * writes after the load (`docs/development/manager-module.md` §4c).
 *
 * It lives in the manager module, not in `:ghostlock`, because the license boundary
 * only forbids the manager from referencing `com.ghostlock.app.*`: `:ghostlock` may
 * reference this module, so the marker file name has exactly one owner and both the
 * management surface and the host-facing root probe read it the same way.
 *
 * Why the marker and not `Natives.isSuEnabled()`: `libkernelsu.so` resolves its driver
 * descriptor once per process, so a process created before the load answers `false`
 * for the rest of its life even though root works. The marker is a plain file in the
 * app's `filesDir` (readable from every process) carrying the `boot_id` it was written
 * in — so the answer *follows the state changes*: it turns true right after a run and
 * false again after a reboot. Callers must therefore re-ask instead of caching it.
 */
object KsuBootMarker {
    /** Written by the root script (`$HOME_DIR/ksu-module-boot`). */
    const val FILE_NAME = "ksu-module-boot"

    /** True when the module was loaded during the boot this process currently runs in. */
    fun loadedThisBoot(context: Context): Boolean =
        loadedThisBoot(context.filesDir, currentBootId())

    /**
     * @param bootId the current `/proc/sys/kernel/random/boot_id`; an unreadable one
     *   (host-JVM tests) degrades to "a marker exists" instead of hiding a working
     *   module.
     */
    fun loadedThisBoot(filesDir: File, bootId: String): Boolean {
        val marker = runCatching { File(filesDir, FILE_NAME).readText().trim() }
            .getOrNull().orEmpty()
        if (bootId.isEmpty()) return marker.isNotEmpty()
        return marker.isNotEmpty() && marker == bootId
    }

    /** Current boot id, or `""` when it cannot be read. */
    fun currentBootId(): String =
        runCatching { File("/proc/sys/kernel/random/boot_id").readText().trim() }
            .getOrDefault("")
}
