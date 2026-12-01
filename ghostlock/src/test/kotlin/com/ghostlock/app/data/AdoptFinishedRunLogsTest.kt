package com.ghostlock.app.data

import android.app.Application
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The manager restart (`am force-stop` + `am start`) kills the run's process, so
 * the root script's verdict is adopted on the next launch and the orphan is
 * dropped. A log without a verdict belongs to a run that is still going.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AdoptFinishedRunLogsTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val repository = AndroidGhostlockRepository(context)

    /* Mirrors `AndroidGhostlockRepository.ksuLogName`; the adoption scan uses the
     * same prefix, so a rename on one side alone fails this test. */
    private fun runLog(stamp: Long) = File(context.filesDir, "sys-ksu-$stamp.log")

    @Test
    fun finishedRunIsAdoptedOnceAndTheRunningOneIsKept() = runBlocking {
        val finished = runLog(1000L)
        finished.writeText("[*] late-load exit=0\n[+] KernelSU module loaded\n")
        val running = runLog(2000L)
        running.writeText("[*] late-load kmi=android14-6.1\n")

        val lines = mutableListOf<String>()
        assertEquals(1, repository.adoptFinishedRunLogs { lines += it })
        assertFalse(finished.exists())
        assertTrue(running.exists())
        assertEquals(1, lines.count { it.contains("kernel module loaded") })

        assertEquals(0, repository.adoptFinishedRunLogs { lines += it })
    }

    @Test
    fun concurrentAdoptionArchivesOnce() = runBlocking {
        /* initialize() and onResume() fire together on a cold start: without the
         * lock both would archive the same run (two handoff logs). */
        val orphan = runLog(5000L).apply { writeText("[+] KernelSU module loaded\n") }
        val adopted = coroutineScope {
            val a = async { repository.adoptFinishedRunLogs { } }
            val b = async { repository.adoptFinishedRunLogs { } }
            a.await() + b.await()
        }
        assertEquals(1, adopted)
        assertFalse(orphan.exists())
    }

    @Test
    fun staleVerdictlessLogIsAdoptedAnyway() = runBlocking {
        /* A root script killed before writing its verdict must not leave the log
         * behind forever: once it is old enough the tail is kept as-is. */
        val orphan = runLog(3000L)
        orphan.writeText("[*] root script start uid=0 euid=0\n")
        orphan.setLastModified(System.currentTimeMillis() - 11L * 60L * 1000L)

        val lines = mutableListOf<String>()
        assertEquals(1, repository.adoptFinishedRunLogs { lines += it })
        assertFalse(orphan.exists())
        assertTrue(lines.any { it.contains("no verdict") })
    }

    @Test
    fun freshVerdictlessLogIsKept() = runBlocking {
        val orphan = runLog(4000L)
        orphan.writeText("[*] root script start uid=0 euid=0\n")

        assertEquals(0, repository.adoptFinishedRunLogs { })
        assertTrue(orphan.exists())
    }

    @Test
    fun fallbackKernelDumpIsAdoptedAndRemoved() = runBlocking {
        /* The root script falls back here when /storage is not writable; the
         * kernel-log attachment must survive the manager restart. */
        val dump = File(context.filesDir, "sys-dump").apply { mkdirs() }
        File(dump, "kernel-info.txt").writeText("== uname -a ==\n")
        File(dump, "pstore").mkdirs()
        File(dump, "pstore/console-ramoops-0").writeText("panic\n")

        repository.adoptFinishedRunLogs { }

        assertFalse(dump.exists())
    }

    @Test
    fun unmarkedFilesAreIgnored() = runBlocking {
        File(context.filesDir, "unrelated.log").writeText("[+] KernelSU module loaded\n")

        assertEquals(0, repository.adoptFinishedRunLogs { })
        assertTrue(File(context.filesDir, "unrelated.log").exists())
    }
}
