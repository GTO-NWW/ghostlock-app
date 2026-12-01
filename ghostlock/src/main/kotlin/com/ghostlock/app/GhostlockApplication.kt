package com.ghostlock.app

import android.app.Application
import com.ghostlock.app.data.AndroidGhostlockRepository
import com.ghostlock.app.domain.repository.GhostlockRepository

/**
 * Application composition root. It is the only place that binds data implementations to domain ports.
 *
 * It is deliberately **not** an [Application]: the merged APK has exactly one, the host's
 * `com.yhpl.app.GhostLockApp`, which installs this runtime in `onCreate` and publishes the
 * repository through [GhostlockHost]. That is what keeps `:ghostlock` free of `:drta`'s
 * `App` (and vice versa) while components still get a typed handle instead of a cast.
 */
class GhostlockApplication(private val application: Application) {
    fun createRepository(): GhostlockRepository = AndroidGhostlockRepository(application)
}
