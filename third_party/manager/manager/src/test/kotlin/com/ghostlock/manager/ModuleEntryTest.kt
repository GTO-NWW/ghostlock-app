package com.ghostlock.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** `ksud module list` output shape, taken from userspace/ksud/src/module.rs. */
class ModuleEntryTest {
    @Test
    fun parsesTheModuleListJson() {
        val json = """
            [
              {
                "id": "meta-hybrid_mount",
                "name": "meta-hybrid_mount",
                "version": "2.3.1",
                "versionCode": "231",
                "author": "example",
                "description": "mount hybrid",
                "enabled": "true",
                "update": "false",
                "remove": "false",
                "web": "false",
                "action": "true",
                "mount": "true"
              },
              {
                "id": "broken",
                "name": "Broken",
                "version": "",
                "author": "",
                "description": "",
                "enabled": "false",
                "update": "true",
                "remove": "false",
                "action": "false"
              }
            ]
        """.trimIndent()

        val modules = ModuleEntry.parse(json)

        /* Sorted by display name, so Broken comes first. */
        assertEquals(listOf("broken", "meta-hybrid_mount"), modules.map { it.id })
        val mount = modules.last()
        assertEquals("2.3.1", mount.version)
        assertTrue(mount.enabled)
        assertTrue(mount.hasAction)
        assertFalse(mount.update)
        val broken = modules.first()
        assertFalse(broken.enabled)
        assertTrue(broken.update)
    }

    @Test
    fun skipsEntriesWithoutAnId() {
        val modules = ModuleEntry.parse("""[{"name":"no id"},{"id":"ok"}]""")
        assertEquals(listOf("ok"), modules.map { it.id })
        /* name falls back to the id when module.prop has none. */
        assertEquals("ok", modules.single().name)
    }

    @Test
    fun emptyListIsParsedAsEmpty() {
        assertTrue(ModuleEntry.parse("[]").isEmpty())
    }
}
