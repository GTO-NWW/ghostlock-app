package com.yhpl.app

import android.app.Application
import android.content.Intent
import com.ghostlock.app.GhostlockApplication
import com.ghostlock.app.GhostlockHost
import com.ghostlock.app.RootStatus
import com.ghostlock.app.domain.repository.GhostlockRepository
import com.ghostlock.app.ui.GhostlockMainActivity
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.util.DeviceEnvChecker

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
 *
 * It is also where the two cross-library **calls** are wired: `:drta`'s device environment
 * step needs both a root answer from `:ghostlock` (KernelSU) and a way to reach GhostLock's
 * run/load surface, and neither library may depend on the other. `:drta` therefore exposes
 * two injectable bridges and this Application installs `:ghostlock` into them:
 *
 * - [DeviceEnvChecker.installRootProbe] → [RootStatus.isRooted]. A live query, not a
 *   captured boolean: root appears when a run loads the module and disappears after a
 *   reboot, so `:drta` re-asks on every check (page resume / re-check action).
 * - [DeviceEnvChecker.installRootSetup] → [GhostlockMainActivity]. The「去授权」action of the
 *   same step: the step is not a system permission, tapping it opens the surface where the
 *   module actually gets loaded. No result is awaited — the page re-checks on resume.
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
        /* Root state for `:drta`'s「设备与权限」step page. The lambda is the bridge, so every
         * check reads the *current* state (`:ghostlock` compares the module marker with the
         * boot id): installed before the business start-up, and it stays valid when the
         * state changes later in this process — no re-installation needed. */
        DeviceEnvChecker.installRootProbe { RootStatus.isRooted(this) }
        /* The「去授权」action of the same step. Started from the Application (the bridge owns
         * no Activity), so NEW_TASK is required; the GhostLock surface is exported and lives
         * in the same APK, so an explicit Intent always resolves. A missing class is reported
         * as `false` and `:drta` shows a toast instead of failing silently. */
        DeviceEnvChecker.installRootSetup {
            runCatching {
                startActivity(
                    Intent(this, GhostlockMainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.isSuccess
        }
        /* `:drta` goes after `:ghostlock`: its start-up publishes the auth/bridge singletons
         * the rest of the app (and the manager surface) reads. */
        App.initialize(this)
    }
}
