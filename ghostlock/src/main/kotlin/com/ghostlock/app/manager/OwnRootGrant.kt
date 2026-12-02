package com.ghostlock.app.manager

import android.content.Context
import android.util.Log
import com.ghostlock.manager.AppProfileRules
import com.ghostlock.manager.ManagerRepository
import com.ghostlock.manager.SaveResult
import com.ghostlock.manager.profile.Capabilities
import com.ghostlock.manager.profile.Groups
import java.io.File
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.weishu.kernelsu.Natives

/**
 * The app's own superuser entry in KernelSU: granted, root mode **custom**, with the
 * parameters of the manager's template skeleton (`TemplatesScreen.skeleton()`).
 *
 * After a run loads the module this app *is* the manager (`ksu_debug_manager_appid`), so
 * its `su` should not stay on the default "no entry" profile: the business side (and any
 * `su` the app spawns) gets uid/gid 0 + the capabilities below instead of a prompt or a
 * denial. Custom, not template, for the same reason the manager's UI offers both: the
 * kernel stores `rootTemplate` but never resolves it, so the values written here are what
 * `su` actually becomes — a template would look configured and change nothing.
 *
 * Two facts shape the control flow:
 *
 * 1. **The writer must be a process created after the load.** `libkernelsu.so` receives the
 *    `[ksu_driver]` descriptor when the process is created, so the main process (the one
 *    that ran the attack) can never write after the fact — only the `:manager` process can
 *    (see `docs/development/manager-module.md` §4c). [applyIfPending] therefore runs in that
 *    process ([RootGrantService], plus a retry when the surface opens).
 * 2. **Cross-process hand-off is a file, not `SharedPreferences`** (which is not
 *    multi-process safe): the success path writes [markPending] from the main process, the
 *    `:manager` process reads and clears it. A failed write keeps the marker, so the next
 *    `:manager` process retries instead of silently dropping the grant.
 *
 * Every successful run re-marks the entry, i.e. the profile is **overwritten** with these
 * values each time — a manual edit in the management surface does not survive the next run.
 */
object OwnRootGrant {
    private const val TAG = "GhostLockRootGrant"
    private const val PendingFileName = "root-grant-pending"

    /* `TemplatesScreen.skeleton()`'s groups/capabilities, as KernelSU enum constant names
     * (`Groups`/`Capabilities` are the same tables the manager module uses, so the two
     * stay in sync through the shared module rather than through duplicated numbers). */
    private val SkeletonGroups = listOf("SYSTEM")
    private val SkeletonCapabilities = listOf(
        "CAP_DAC_OVERRIDE",
        "CAP_DAC_READ_SEARCH",
        "CAP_NET_RAW",
        "CAP_SYS_RAWIO",
        "CAP_SYS_PTRACE",
        "CAP_SYS_PACCT",
        "CAP_SYS_ADMIN",
        "CAP_SYS_NICE",
    )

    /**
     * The profile to write for [packageName] (the host `applicationId`, i.e. what the
     * kernel keys the entry by) with [uid] (its runtime uid). `nonRootUseDefault` and
     * `umountModules` keep the bridge defaults; the package's SELinux rules file is not
     * touched (`skeleton`'s empty `rules` means "add nothing", not "clear").
     */
    fun profile(packageName: String, uid: Int): Natives.Profile = Natives.Profile(
        name = packageName,
        currentUid = uid,
        allowSu = true,
        rootUseDefault = false,
        rootTemplate = null,
        uid = Natives.ROOT_UID,
        gid = Natives.ROOT_GID,
        groups = SkeletonGroups.mapNotNull { key -> Groups.find(key)?.gid },
        capabilities = SkeletonCapabilities
            .mapNotNull { key -> Capabilities.find(key)?.bit }
            .sorted(),
        context = Natives.KERNEL_SU_DOMAIN,
        namespace = Natives.Namespace.INHERITED.ordinal,
        flags = AppProfileRules.FLAG_NO_NEW_PRIVS,
    )

    /** True while a grant is waiting for a post-load process. */
    fun isPending(directory: File): Boolean = pendingFile(directory).isFile

    /**
     * Records "the next `:manager` process must write the grant". The file holds the
     * package name only so `cat` on the device says who asked for it; presence is the flag.
     */
    fun markPending(directory: File, packageName: String) {
        runCatching { pendingFile(directory).writeText(packageName) }
            .onFailure { Log.w(TAG, "cannot write $PendingFileName: $it") }
    }

    internal fun clearPending(directory: File) {
        runCatching { pendingFile(directory).delete() }
    }

    private fun pendingFile(directory: File) = File(directory, PendingFileName)

    /* The service and the surface's retry can overlap inside `:manager`; both would write
     * the same values, but serialising keeps the marker verdict unambiguous. */
    private val applyLock = Mutex()

    /**
     * Writes the pending grant, or does nothing when there is none. Returns whether the
     * entry is in place (true also when nothing was pending).
     *
     * Only valid in a process created after the module was loaded; a pre-load process
     * reports `setAppProfile returned false` and keeps the marker for the next one.
     */
    suspend fun applyIfPending(context: Context): Boolean = applyLock.withLock {
        if (!isPending(context.filesDir)) return@withLock true
        val profile = profile(context.packageName, context.applicationInfo.uid)
        val result = runCatching { ManagerRepository(context).saveAppProfile(profile) }
            .getOrElse { SaveResult.Failed(it::class.simpleName + ": " + it.message) }
        when (result) {
            SaveResult.Ok -> {
                clearPending(context.filesDir)
                Log.i(
                    TAG,
                    "own grant applied: pkg=${profile.name} uid=${profile.currentUid} " +
                        "groups=${profile.groups} caps=${profile.capabilities} " +
                        "domain=${profile.context}",
                )
                true
            }

            is SaveResult.Invalid -> {
                Log.w(TAG, "own grant rejected (${result.problem}); keeping $PendingFileName")
                false
            }

            is SaveResult.Failed -> {
                Log.w(TAG, "own grant failed (${result.message}); keeping $PendingFileName")
                false
            }
        }
    }
}
