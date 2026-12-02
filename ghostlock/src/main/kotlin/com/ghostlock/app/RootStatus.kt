package com.ghostlock.app

import android.content.Context
import com.ghostlock.manager.KsuBootMarker
import java.io.File

/**
 * Root availability as GhostLock knows it, for hosts that only need one boolean.
 *
 * The answer is "this boot has loaded the KernelSU module" — the same marker
 * ([KsuBootMarker]) the management surface gates its bridge calls on, written by the
 * root script right after a successful load. It is read from `filesDir` on every call,
 * so the value tracks the state changes instead of freezing a snapshot:
 *
 *  - a run loads the module → the next [isRooted] answers true, in every process of the
 *    app, even one that started before the load;
 *  - a reboot changes the boot id → the marker stops matching → false again.
 *
 * `Natives.isSuEnabled()` (what the management screen shows as "Su 兼容") is *not* the
 * gate here: `libkernelsu.so` resolves its driver descriptor once per process, so a
 * process created before the load answers `false` for the rest of its life even though
 * root works (`docs/development/manager-module.md` §4c). Callers must re-ask on every
 * use (the `:drta` page does, on resume and on its re-check action); never cache it.
 *
 * The decision is two small file reads, so asking again is cheap; it still belongs off
 * the main thread when a page refreshes.
 */
object RootStatus {
    /** True when KernelSU was loaded in this boot, i.e. GhostLock's root is available. */
    fun isRooted(context: Context): Boolean = KsuBootMarker.loadedThisBoot(context)

    /** Test seam: the same decision against an explicit marker directory and boot id. */
    internal fun isRooted(filesDir: File, bootId: String): Boolean =
        KsuBootMarker.loadedThisBoot(filesDir, bootId)
}
