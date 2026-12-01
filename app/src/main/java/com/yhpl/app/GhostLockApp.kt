package com.yhpl.app

import android.app.Application
import com.ghostlock.app.GhostlockApplication
import com.ghostlock.app.GhostlockHost
import com.ghostlock.app.domain.repository.GhostlockRepository
import com.mmbox.xbrowser.App

/**
 * The only Application in the merged APK, and the one place the two library runtimes are
 * installed — each separately:
 *
 * 1. `:ghostlock` — [GhostlockApplication], the repository composition root, published to
 *    GhostLock components through [GhostlockHost] (an Activity only ever sees a Context, so
 *    the host Application is how it reaches the repository).
 * 2. `:drta` — [App], the business/shell start-up (ShellInit, language, Bugly/Mixpanel,
 *    auth/consumer repositories, activity lifecycle callbacks).
 *
 * Neither library knows the other's start-up class: `com.mmbox.xbrowser.App` no longer
 * extends `GhostlockApplication`, and `:ghostlock` no longer casts `application` to a type
 * of its own. The manifest names this class; see app/src/main/AndroidManifest.xml.
 */
class GhostLockApp : Application(), GhostlockHost {

    /**
     * The `:ghostlock` runtime. Constructing it is what installs it: it only captures the
     * Application reference, the stores behind the repository are created on first use, so
     * utility processes (`:manager`, the Shizuku user service) pay nothing for it.
     */
    private val ghostlock = GhostlockApplication(this)

    override val ghostlockRepository: GhostlockRepository by lazy { ghostlock.createRepository() }

    override fun onCreate() {
        super.onCreate()
        /* `:drta` goes after `:ghostlock`: its start-up publishes the auth/bridge singletons
         * the rest of the app (and the manager surface) reads. */
        App.initialize(this)
    }
}
