package com.ghostlock.manager

/** One snapshot of the kernel/module state, read from the JNI bridge. */
data class KsuStatus(
    val manager: Boolean = false,
    val version: Int = 0,
    val kernelUapi: Int = 0,
    val managerUapi: Int = 0,
    val safeMode: Boolean = false,
    val lkmMode: Boolean = false,
    val lateLoadMode: Boolean = false,
    val prBuild: Boolean = false,
    val suEnabled: Boolean = true,
    val umountEnabled: Boolean = true,
    val selinuxHideEnabled: Boolean = false,
    val superuserCount: Int = 0,
    /** `Enforcing` / `Permissive` / `unknown`, read from /sys/fs/selinux/enforce. */
    val selinux: String = "unknown",
    val kernelRelease: String = "",
    /** Null until the module list has been read. */
    val moduleCount: Int? = null,
    /** Set when the bridge could not be reached at all (module not loaded). */
    val error: String? = null,
    /**
     * False when this boot has not loaded the module yet. The JNI bridge caches
     * `get_info` (and the driver descriptor) for the lifetime of the process, so
     * asking it before the load would pin zeros until the app restarts; the
     * repository therefore keeps it unasked and says so.
     */
    val moduleLoaded: Boolean = true,
) {
    val uapiMatches: Boolean get() = kernelUapi == managerUapi && kernelUapi != 0
}
