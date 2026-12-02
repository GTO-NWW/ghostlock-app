package com.ghostlock.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.ghostlock.app.manager.OwnRootGrant
import com.ghostlock.manager.ManagerRepository
import com.ghostlock.manager.ManagerStrings
import com.ghostlock.manager.SuEntry
import com.ghostlock.manager.ui.AppProfileScreen
import com.ghostlock.manager.ui.ManagerScreen
import com.ghostlock.manager.ui.ProfileTarget
import com.ghostlock.manager.ui.TemplatesScreen
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * The KernelSU management surface in its own process (`:manager`).
 *
 * `libkernelsu.so` resolves `get_info` and its driver descriptor (the
 * `[ksu_driver]` entry in `/proc/self/fd`) **once per process** — the descriptor
 * is handed out at process creation — so a process that existed before the module
 * was loaded can never talk to the kernel afterwards, no matter how often it
 * retries. Running the surface in a separate process makes that a non-issue: the
 * process starts when the screen is opened (usually after a run), and
 * `MainActivity` kills it after every run so a peek before the run cannot leave a
 * stale one behind.
 *
 * The activity is also the composition root for the module's screens: it owns the
 * route (list / app profile / templates) so the management module stays a set of
 * stateless-with-respect-to-navigation composables.
 */
class ManagerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // targetSdk 37 forces edge-to-edge; the screens pad themselves with the
        // system bars, and this keeps the bar icons readable in both themes.
        enableEdgeToEdge()
        setContent { ManagerRoute(onFinish = ::finish) }
    }
}

/** Where the surface currently is; kept across configuration changes. */
private sealed interface Route {
    data object List : Route

    data class Profile(val packageName: String, val label: String, val uid: Int) : Route

    data object Templates : Route
}

private val routeSaver = listSaver<Route, String>(
    save = { route ->
        when (route) {
            Route.List -> listOf("list")
            Route.Templates -> listOf("templates")
            is Route.Profile -> listOf("profile", route.packageName, route.label, route.uid.toString())
        }
    },
    restore = { saved ->
        when (saved.firstOrNull()) {
            "templates" -> Route.Templates
            "profile" -> Route.Profile(
                packageName = saved[1],
                label = saved.getOrElse(2) { saved[1] },
                uid = saved.getOrNull(3)?.toIntOrNull() ?: 0,
            )

            else -> Route.List
        }
    },
)

@Composable
private fun ManagerRoute(onFinish: () -> Unit) {
    val context = LocalContext.current
    /* An own grant left pending by a run is written here as well: the success path starts
     * RootGrantService in this process, but the kill it needs is asynchronous, so the write
     * may have been lost. Applying it before the list is composed keeps the superuser screen
     * from showing the pre-grant state. No-op when nothing is pending. */
    var grantsSettled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        OwnRootGrant.applyIfPending(context.applicationContext)
        grantsSettled = true
    }
    MiuixTheme(
        colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(),
    ) {
        if (!grantsSettled) return@MiuixTheme
        val repository = remember(context) { ManagerRepository(context) }
        val strings = ManagerStrings.forLanguage(
            LocalConfiguration.current.locales[0]?.language ?: "en",
        )
        var route by rememberSaveable(stateSaver = routeSaver) {
            mutableStateOf<Route>(Route.List)
        }
        val openProfile: (SuEntry) -> Unit = { entry ->
            route = Route.Profile(entry.packageName, entry.label, entry.uid)
        }

        when (val current = route) {
            Route.List -> ManagerScreen(
                repository = repository,
                strings = strings,
                onBack = onFinish,
                onOpenProfile = openProfile,
                onOpenTemplates = { route = Route.Templates },
            )

            Route.Templates -> TemplatesScreen(
                repository = repository,
                strings = strings,
                onBack = { route = Route.List },
            )

            is Route.Profile -> AppProfileScreen(
                repository = repository,
                strings = strings,
                target = ProfileTarget(current.packageName, current.label, current.uid),
                onBack = { route = Route.List },
                onOpenTemplates = { route = Route.Templates },
            )
        }
    }
}
