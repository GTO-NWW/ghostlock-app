package com.ghostlock.app

import com.ghostlock.manager.KsuBootMarker
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [RootStatus] answers "did this boot load the module", read from the marker the root
 * script writes — so the value follows the state changes instead of freezing a snapshot
 * from a bridge that resolves its driver descriptor once per process.
 */
class RootStatusTest {

    private val dir: File = Files.createTempDirectory("root-status").toFile()

    @After
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun marker(content: String) {
        File(dir, KsuBootMarker.FILE_NAME).writeText(content + "\n")
    }

    @Test
    fun `marker of this boot reads as rooted`() {
        marker("boot-1")
        assertTrue(RootStatus.isRooted(dir, "boot-1"))
    }

    /** A reboot changes the boot id; the previous boot's marker must not count. */
    @Test
    fun `marker of an earlier boot is stale`() {
        marker("boot-1")
        assertFalse(RootStatus.isRooted(dir, "boot-2"))
    }

    @Test
    fun `no marker reads as not rooted`() {
        assertFalse(RootStatus.isRooted(dir, "boot-1"))
    }

    /** An unreadable boot id (host JVM) must not hide a loaded module. */
    @Test
    fun `unreadable boot id degrades to marker presence`() {
        marker("boot-1")
        assertTrue(RootStatus.isRooted(dir, ""))
        File(dir, KsuBootMarker.FILE_NAME).delete()
        assertFalse(RootStatus.isRooted(dir, ""))
    }

    /**
     * The point of reading the marker on every call: a run that happens later in the
     * same process flips the answer without any re-installation or process restart.
     */
    @Test
    fun `state change is visible on the next call`() {
        assertFalse(RootStatus.isRooted(dir, "boot-1"))
        marker("boot-1")
        assertTrue(RootStatus.isRooted(dir, "boot-1"))
    }
}
