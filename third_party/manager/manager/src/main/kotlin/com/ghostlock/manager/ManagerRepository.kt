package com.ghostlock.manager

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.system.Os
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.weishu.kernelsu.Natives
import java.io.File

/**
 * Reads and writes the KernelSU state the three screens show.
 *
 * Status/superuser data comes from the JNI bridge (the kernel identifies this
 * app by uid, see `--package-name` in the root script); module management shells
 * out to the vendored `libksud.so` because that is where the module format lives.
 */
class ManagerRepository(context: Context) {
    private val appContext = context.applicationContext
    private val shell = RootShell()
    private val ksudPath: String =
        File(appContext.applicationInfo.nativeLibraryDir, "libksud.so").absolutePath

    suspend fun status(): KsuStatus = withContext(Dispatchers.IO) {
        /* libkernelsu.so resolves `get_info` and the driver descriptor once per
         * process and then keeps whatever it got: a process that asks before the
         * module is loaded reports `version=-1`/`kernelUapi=0` until it dies, which
         * reads as "this app is not the manager" even though the kernel knows it
         * is. The root script writes the boot id it ran in after the load, so the
         * bridge is only asked once that marker matches this boot — the very first
         * launch after a reboot therefore shows "not loaded" without poisoning the
         * cache, and the same process reports correctly right after a run. */
        if (!moduleLoadedThisBoot()) {
            return@withContext KsuStatus(
                kernelRelease = runCatching { Os.uname().release }.getOrDefault(""),
                selinux = selinuxState(),
                moduleLoaded = false,
            )
        }
        /* The module list needs `su`; a device without it must still show the
         * JNI-side status instead of failing the whole screen. */
        val modules = runCatching { modules() }.getOrDefault(emptyList())
        val bridge = runCatching {
            KsuStatus(
                manager = Natives.isManager,
                version = Natives.version,
                kernelUapi = Natives.kernelUAPIVersion,
                managerUapi = Natives.managerUAPIVersion,
                safeMode = Natives.isSafeMode,
                lkmMode = Natives.isLkmMode,
                lateLoadMode = Natives.isLateLoadMode,
                prBuild = Natives.isPrBuild,
                suEnabled = runCatching { Natives.isSuEnabled() }.getOrDefault(true),
                umountEnabled = runCatching { Natives.isKernelUmountEnabled() }.getOrDefault(true),
                selinuxHideEnabled = runCatching { Natives.isSelinuxHideEnabled() }.getOrDefault(false),
                superuserCount = Natives.getSuperuserCount(),
                kernelRelease = Os.uname().release,
            )
        }
        bridge.fold(
            onSuccess = { it.copy(selinux = selinuxState(), moduleCount = modules.size) },
            onFailure = { error ->
                KsuStatus(
                    kernelRelease = runCatching { Os.uname().release }.getOrDefault(""),
                    selinux = selinuxState(),
                    error = error::class.simpleName + ": " + error.message,
                )
            },
        ).also(::logBridge)
    }

    /** True when the root script has loaded the module during this boot. */
    private fun moduleLoadedThisBoot(): Boolean {
        val bootId = runCatching { File("/proc/sys/kernel/random/boot_id").readText().trim() }
            .getOrNull().orEmpty()
        val marker = runCatching { File(appContext.filesDir, MODULE_MARKER).readText().trim() }
            .getOrNull().orEmpty()
        /* An unreadable boot id must not hide a working module. */
        return bootId.isEmpty() || (marker.isNotEmpty() && marker == bootId)
    }

    /**
     * The bridge can come back with zeros instead of throwing (every getter is a
     * plain JNI call to the kernel), so a broken supercall looks exactly like an
     * idle kernel. Logging the numbers plus the driver descriptors in
     * `/proc/self/fd` separates the two: no `[ksu_driver]` descriptor means the
     * `reboot(2)` install path never produced one, a present descriptor with
     * zeroed fields means the ioctl was refused.
     */
    private fun logBridge(status: KsuStatus) {
        val fds = runCatching {
            File("/proc/self/fd").listFiles()?.mapNotNull { entry ->
                runCatching { Os.readlink(entry.path) }.getOrNull()
            }?.filter { it.contains("ksu") || it.contains("driver") }
        }.getOrNull().orEmpty()
        Log.i(
            TAG,
            "bridge manager=${status.manager} version=${status.version} " +
                "kernelUapi=${status.kernelUapi} managerUapi=${status.managerUapi} " +
                "lkm=${status.lkmMode} lateLoad=${status.lateLoadMode} " +
                "suEnabled=${status.suEnabled} superusers=${status.superuserCount} " +
                "modules=${status.moduleCount} error=${status.error} ksuFds=$fds",
        )
    }

    /**
     * Every installed package with its `allowSu` flag. The kernel exposes the
     * allowlist only per key, so the list is rebuilt by asking for each package.
     *
     * Two traps decide whether this list is complete:
     *
     *  - **package visibility**: since Android 11 `getInstalledApplications` only
     *    returns packages the caller may see, so without `QUERY_ALL_PACKAGES`
     *    (declared in the host manifest) most of the device is missing;
     *  - **profiles that do not exist yet**: the kernel answers
     *    `KSU_IOCTL_GET_APP_PROFILE` with `-ENOENT` for a uid that was never
     *    granted or denied, and the JNI then returns the *default* profile
     *    (`allowSu = false`). Treating any failure as "skip this app" silently
     *    hides every app that has no allowlist entry — which, before the first
     *    grant, is all of them.
     */
    suspend fun superusers(includeSystem: Boolean): List<SuEntry> = withContext(Dispatchers.IO) {
        /* Same rule as status(): never ask the bridge before this boot loaded the
         * module, or the answer is cached as false for the rest of the process. */
        if (!moduleLoadedThisBoot() || !Natives.isManager) return@withContext emptyList()
        val pm = appContext.packageManager
        val apps = pm.getInstalledApplications(0)
            .ifEmpty { return@withContext emptyList() }
        val entries = ArrayList<SuEntry>(apps.size)
        for (app in apps) {
            if (!includeSystem && (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue
            val profile = runCatching { Natives.getAppProfile(app.packageName, app.uid) }.getOrNull()
                ?: defaultProfile(app.packageName, app.uid)
            val label = runCatching { app.loadLabel(pm).toString() }.getOrDefault(app.packageName)
            entries += SuEntry(app.packageName, label, app.uid, profile.allowSu)
        }
        Log.i(TAG, "superusers includeSystem=$includeSystem visible=${apps.size} shown=${entries.size}")
        entries.sortedWith(SuEntry.order)
    }

    /**
     * The profile the bridge reports for a uid without an allowlist entry: root
     * not granted, everything else on defaults (mirrors the `useDefaultProfile`
     * branch of the JNI, so a fallback entry writes the same values the kernel
     * would have produced).
     */
    private fun defaultProfile(packageName: String, uid: Int): Natives.Profile =
        Natives.Profile(name = packageName, currentUid = uid)

    /** @return null on success, otherwise the error text. */
    suspend fun setSuAllowed(entry: SuEntry, allowed: Boolean): String? = withContext(Dispatchers.IO) {
        runCatching {
            val profile = Natives.getAppProfile(entry.packageName, entry.uid)
                ?: defaultProfile(entry.packageName, entry.uid)
            val updated = profile.copy(
                name = entry.packageName,
                currentUid = entry.uid,
                allowSu = allowed,
            )
            if (Natives.setAppProfile(updated)) null else "setAppProfile returned false"
        }.getOrElse { it::class.simpleName + ": " + it.message }
    }

    // ---- per-app profiles -------------------------------------------------

    /**
     * The profile the kernel has for [packageName]/[uid], or `null` when this boot
     * has not loaded the module yet (the bridge caches its answer per process, so
     * asking early would freeze a `version=-1` for the rest of the process).
     */
    suspend fun appProfile(packageName: String, uid: Int): Natives.Profile? =
        withContext(Dispatchers.IO) {
            if (!moduleLoadedThisBoot() || !Natives.isManager) return@withContext null
            runCatching { Natives.getAppProfile(packageName, uid) }.getOrNull()
        }

    /** Applies [profile] (validated and normalised first); see [SaveResult]. */
    suspend fun saveAppProfile(profile: Natives.Profile): SaveResult = withContext(Dispatchers.IO) {
        AppProfileRules.check(profile)?.let { return@withContext SaveResult.Invalid(it) }
        val normalized = AppProfileRules.normalize(profile)
        runCatching {
            if (Natives.setAppProfile(normalized)) {
                SaveResult.Ok
            } else {
                SaveResult.Failed("setAppProfile returned false")
            }
        }.getOrElse { SaveResult.Failed(it::class.simpleName + ": " + it.message) }
    }

    /** `ksud profile list-templates`: ids, sorted, empty when the dir is missing. */
    suspend fun templates(): List<String> = withContext(Dispatchers.IO) {
        val result = shell.run("$ksudPath profile list-templates")
        if (!result.ok) return@withContext emptyList()
        result.output.lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .sorted()
            .toList()
    }

    /** Raw template JSON; `null` when the id does not exist. */
    suspend fun templateText(id: String): String? = withContext(Dispatchers.IO) {
        val result = shell.run("$ksudPath profile get-template ${quote(id)}")
        if (result.ok) result.output else null
    }

    /** Writes [text] verbatim (ksud does not validate it, so [ProfileTemplate] does). */
    suspend fun saveTemplateText(id: String, text: String): String? = withContext(Dispatchers.IO) {
        val result = shell.run("$ksudPath profile set-template ${quote(id)} ${quote(text)}")
        if (result.ok) null else result.output.trim().ifEmpty { "set-template failed (${result.code})" }
    }

    suspend fun deleteTemplate(id: String): String? = withContext(Dispatchers.IO) {
        val result = shell.run("$ksudPath profile delete-template ${quote(id)}")
        if (result.ok) null else result.output.trim().ifEmpty { "delete-template failed (${result.code})" }
    }

    /** The package's SELinux rules (`/data/adb/ksu/profile/selinux/<pkg>`), `""` if absent. */
    suspend fun sepolicy(packageName: String): String = withContext(Dispatchers.IO) {
        val result = shell.run("$ksudPath profile get-sepolicy ${quote(packageName)}")
        if (result.ok) result.output else ""
    }

    /** Writes and applies the package's SELinux rules; `null` on success. */
    suspend fun setSepolicy(packageName: String, rules: String): String? = withContext(Dispatchers.IO) {
        if (rules.isBlank()) return@withContext null
        val result = shell.run("$ksudPath profile set-sepolicy ${quote(packageName)} ${quote(rules)}")
        if (result.ok) null else result.output.trim().ifEmpty { "set-sepolicy failed (${result.code})" }
    }

    /**
     * What a `su` in this app actually becomes: `id` plus the effective capability
     * bitmask. The profile is applied when `su` escalates, so this is the honest
     * end-to-end check of a custom profile (uid/gid/groups/caps/domain), and it
     * keeps working when the profile drops the app below root (`id` still runs,
     * only file access under `/data/adb` needs uid 0).
     */
    suspend fun suIdentity(): String = withContext(Dispatchers.IO) {
        val result = shell.run(
            "id; echo ---; grep -E '^(CapEff|CapPrm):' /proc/self/status; " +
                "echo ---; cat /proc/self/attr/current",
        )
        result.output.lineSequence().filter(String::isNotBlank).joinToString("\n")
            .ifEmpty { "exit=${result.code}" }
    }

    /**
     * Single-quotes an argument for the `su -c` shell `RootShell` runs: templates
     * are JSON (quotes, newlines) and sepolicy rules contain `{ }`, so the value
     * has to survive verbatim.
     */
    private fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    suspend fun modules(): List<ModuleEntry> {
        val result = shell.run("$ksudPath module list")
        if (!result.ok) {
            if (result.output.isBlank()) return emptyList()
            throw IllegalStateException(result.output.trim())
        }
        return runCatching { ModuleEntry.parse(result.output) }.getOrDefault(emptyList())
    }

    /** Installs a module zip the user picked; returns null on success. */
    suspend fun installModule(uri: Uri): String? = withContext(Dispatchers.IO) {
        val zip = File(appContext.cacheDir, "module-install.zip")
        try {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                zip.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext "cannot read $uri"
            val result = shell.run("$ksudPath module install '${zip.absolutePath}'")
            if (result.ok) null else result.output.trim().ifEmpty { "install failed (${result.code})" }
        } catch (error: Exception) {
            error::class.simpleName + ": " + error.message
        } finally {
            zip.delete()
        }
    }

    suspend fun setModuleEnabled(id: String, enabled: Boolean): String? = withContext(Dispatchers.IO) {
        val command = if (enabled) "module enable" else "module disable"
        val result = shell.run("$ksudPath $command '$id'")
        if (result.ok) null else result.output.trim().ifEmpty { "$command failed (${result.code})" }
    }

    suspend fun uninstallModule(id: String): String? = withContext(Dispatchers.IO) {
        val result = shell.run("$ksudPath module uninstall '$id'")
        if (result.ok) null else result.output.trim().ifEmpty { "uninstall failed (${result.code})" }
    }

    suspend fun runModuleAction(id: String): String? = withContext(Dispatchers.IO) {
        val result = shell.run("$ksudPath module action '$id'")
        if (result.ok) null else result.output.trim().ifEmpty { "action failed (${result.code})" }
    }

    suspend fun setSuEnabled(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching { Natives.setSuEnabled(enabled) }.getOrDefault(false)
    }

    suspend fun setUmountEnabled(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching { Natives.setKernelUmountEnabled(enabled) }.getOrDefault(false)
    }

    suspend fun setSelinuxHideEnabled(enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching { Natives.setSelinuxHideEnabled(enabled) >= 0 }.getOrDefault(false)
    }

    @SuppressLint("DefaultLocale")
    private fun selinuxState(): String = runCatching {
        when (File("/sys/fs/selinux/enforce").readText().trim()) {
            "1" -> "Enforcing"
            "0" -> "Permissive"
            else -> "unknown"
        }
    }.getOrDefault("unknown")

    private companion object {
        const val TAG = "GhostLockManager"

        /** Written by the root script (`$HOME_DIR/ksu-module-boot`). */
        const val MODULE_MARKER = "ksu-module-boot"
    }
}
