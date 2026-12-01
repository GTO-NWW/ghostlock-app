package com.ghostlock.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A run's verdict lives in the root script's KernelSU log, because ksud
 * force-stops the app before the script finishes. These fixed vectors are the
 * exact lines `src/core/attack/ops.cpp` writes.
 */
class RunLogTailTest {
    @Test
    fun loadedMarkerIsAdopted() {
        val text = """
            [*] late-load kmi=android14-6.1 manager=com.sys.service
            [*] late-load exit=0
            [*] temp su uid=0; watching kernelsu.ko
            [+] KernelSU module loaded
            [*] kernelsu already loaded; restoring enforcing
        """.trimIndent()
        assertEquals(RunLogTail.Verdict.Loaded, RunLogTail.verdict(text))
    }

    @Test
    fun failedMarkerWinsWhenNoLoadFollowed() {
        val text = """
            [*] late-load exit=1
            [*] temp su uid=0; watching kernelsu.ko
            [!] KernelSU module not loaded
        """.trimIndent()
        assertEquals(RunLogTail.Verdict.Failed, RunLogTail.verdict(text))
    }

    @Test
    fun alreadyLoadedRunCountsAsLoaded() {
        val text = "[+] KernelSU already loaded\n"
        assertEquals(RunLogTail.Verdict.Loaded, RunLogTail.verdict(text))
    }

    @Test
    fun unfinishedTailHasNoVerdict() {
        val text = """
            [*] late-load kmi=android14-6.1 manager=com.sys.service
            [*] late-load exit=0
            [*] temp su uid=0; watching kernelsu.ko
        """.trimIndent()
        assertNull(RunLogTail.verdict(text))
    }

    @Test
    fun emptyLogHasNoVerdict() {
        assertNull(RunLogTail.verdict(""))
    }

    @Test
    fun laterLineOverridesEarlierOne() {
        val text = "[!] KernelSU module not loaded\n[+] KernelSU module loaded\n"
        assertEquals(RunLogTail.Verdict.Loaded, RunLogTail.verdict(text))
    }

    @Test
    fun descriptionsMatchTheVerdict() {
        assertEquals("kernel module loaded", RunLogTail.describe(RunLogTail.Verdict.Loaded))
        assertEquals("kernel module not loaded", RunLogTail.describe(RunLogTail.Verdict.Failed))
    }
}
