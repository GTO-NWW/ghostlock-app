package com.ghostlock.app.manager

import com.ghostlock.manager.AppProfileRules
import java.io.File
import java.nio.file.Files
import me.weishu.kernelsu.Natives
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The entry written for this app after a successful run: granted, root mode **custom** and
 * the parameters of the manager's template skeleton (`TemplatesScreen.skeleton()`).
 *
 * The values matter beyond cosmetics: they are what `su` in this app becomes, and the same
 * numbers exist in the management surface's custom-profile form, so the two must agree.
 */
class OwnRootGrantTest {
    private val directory: File = Files.createTempDirectory("own-root-grant").toFile()

    @After
    fun cleanUp() {
        OwnRootGrant.clearPending(directory)
        directory.deleteRecursively()
    }

    /** `skeleton()` -> [Natives.Profile], field by field (names translated through the tables). */
    @Test
    fun `profile mirrors the template skeleton`() {
        val profile = OwnRootGrant.profile("com.kmxs.reader", 10352)
        assertEquals("com.kmxs.reader", profile.name)
        assertEquals(10352, profile.currentUid)
        assertTrue(profile.allowSu)
        /* Custom, not Template: the kernel stores `rootTemplate` but never resolves it. */
        assertFalse(profile.rootUseDefault)
        assertNull(profile.rootTemplate)
        assertEquals(Natives.ROOT_UID, profile.uid)
        assertEquals(Natives.ROOT_GID, profile.gid)
        assertEquals(listOf(1000), profile.groups) // SYSTEM
        assertEquals(listOf(1, 2, 13, 17, 19, 20, 21, 23), profile.capabilities)
        assertEquals(Natives.KERNEL_SU_DOMAIN, profile.context)
        assertEquals(Natives.Namespace.INHERITED.ordinal, profile.namespace)
        assertEquals(AppProfileRules.FLAG_NO_NEW_PRIVS, profile.flags)
        /* Everything else keeps the bridge defaults; the SELinux rules file is untouched. */
        assertTrue(profile.nonRootUseDefault)
        assertTrue(profile.umountModules)
        assertEquals("", profile.rules)
    }

    /** The kernel must accept the entry, and the manager's normaliser must not change it. */
    @Test
    fun `profile survives the manager rules`() {
        val profile = OwnRootGrant.profile("com.kmxs.reader", 10352)
        assertNull(AppProfileRules.check(profile))
        assertEquals(profile, AppProfileRules.normalize(profile))
    }

    /** The marker is the cross-process hand-off (main process -> `:manager`). */
    @Test
    fun `pending marker is written and cleared`() {
        assertFalse(OwnRootGrant.isPending(directory))
        OwnRootGrant.markPending(directory, "com.kmxs.reader")
        assertTrue(OwnRootGrant.isPending(directory))
        assertEquals("com.kmxs.reader", File(directory, "root-grant-pending").readText())
        OwnRootGrant.clearPending(directory)
        assertFalse(OwnRootGrant.isPending(directory))
    }

    /** Re-marking (every successful run) stays a single pending flag. */
    @Test
    fun `re-marking keeps one marker`() {
        OwnRootGrant.markPending(directory, "com.kmxs.reader")
        OwnRootGrant.markPending(directory, "com.kmxs.reader")
        assertEquals(
            listOf("root-grant-pending"),
            directory.list()?.toList(),
        )
    }
}
