package com.ghostlock.app

import com.ghostlock.app.domain.repository.GhostlockRepository

/**
 * The one contract the host APK's Application implements.
 *
 * GhostLock is no longer an Application, so an Activity cannot cast its Context to the
 * composition root any more. The host owns the single [GhostlockApplication] instance and
 * exposes the repository here; components (`ui.MainActivity`, and anything added later)
 * reach it with `application as GhostlockHost`, so the contract is checked at compile time
 * on the host side and there is no process-wide mutable global in the library.
 */
interface GhostlockHost {
    /** Repository bound to the host Application; one instance per process. */
    val ghostlockRepository: GhostlockRepository
}
