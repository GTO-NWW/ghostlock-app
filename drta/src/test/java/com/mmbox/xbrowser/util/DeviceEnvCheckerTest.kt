package com.mmbox.xbrowser.util

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The root answer belongs to the injected probe (the host installs `:ghostlock`'s
 * KernelSU-based implementation); the local `su`-file heuristic of `:drta` must not be
 * mixed into it.
 */
class DeviceEnvCheckerTest {

    @After
    fun uninstallProbe() {
        DeviceEnvChecker.installRootProbe(null)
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
}
