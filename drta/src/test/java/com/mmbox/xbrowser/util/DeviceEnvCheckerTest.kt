package com.mmbox.xbrowser.util

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The root answer belongs to the injected probe (the host installs `:ghostlock`'s
 * KernelSU-based implementation); the local `su`-file heuristic of `:drta` must not be
 * mixed into it. The「去授权」entry is the second half of the same bridge: when nothing is
 * installed (or it throws) the page must be told "not launched", never crash.
 */
class DeviceEnvCheckerTest {

    @After
    fun uninstallProbe() {
        DeviceEnvChecker.installRootProbe(null)
        DeviceEnvChecker.installRootSetup(null)
    }

    /** A probe that says "rooted" wins over a machine that has no `su` at all. */
    @Test
    fun `injected probe is asked`() {
        DeviceEnvChecker.installRootProbe { true }
        assertTrue(DeviceEnvChecker.resolveHasRoot())
    }

    /**
     * Replace, not union: even where the local heuristic would find a `su`
     * (a dev machine's `/usr/bin/su`), the probe's answer is the final one.
     */
    @Test
    fun `injected probe replaces local detection`() {
        DeviceEnvChecker.installRootProbe { false }
        assertFalse(DeviceEnvChecker.resolveHasRoot())
    }

    /** The last installation is the one that counts (`:app` installs once). */
    @Test
    fun `last installation wins`() {
        DeviceEnvChecker.installRootProbe { false }
        DeviceEnvChecker.installRootProbe { true }
        assertTrue(DeviceEnvChecker.resolveHasRoot())
    }

    /** A broken bridge degrades to the local heuristic instead of failing the page. */
    @Test
    fun `throwing probe falls back`() {
        DeviceEnvChecker.installRootProbe { error("bridge unavailable") }
        DeviceEnvChecker.resolveHasRoot()
    }

    /** 「去授权」goes through the injected setup entry, and its answer is reported as-is. */
    @Test
    fun `injected setup is asked`() {
        DeviceEnvChecker.installRootSetup { true }
        assertTrue(DeviceEnvChecker.openRootSetup())
    }

    /** Nothing installed (single-module debugging) → not launched, caller shows a toast. */
    @Test
    fun `missing setup reports not launched`() {
        assertFalse(DeviceEnvChecker.openRootSetup())
    }

    /** A failing launch (missing class, blocked start) is a `false`, not an exception. */
    @Test
    fun `throwing setup reports not launched`() {
        DeviceEnvChecker.installRootSetup { error("no such activity") }
        assertFalse(DeviceEnvChecker.openRootSetup())
    }
}
