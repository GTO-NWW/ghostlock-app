package com.ghostlock.manager

import com.ghostlock.manager.profile.Capabilities
import com.ghostlock.manager.profile.Groups
import me.weishu.kernelsu.Natives
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The template JSON shape is shared with the official manager, so pin it down. */
class ProfileTemplateTest {
    private val officialJson = """
        {
          "id": "su-shell",
          "name": "Shell",
          "description": "uid 2000 with sdcard rw",
          "author": "test",
          "namespace": "GLOBAL",
          "uid": 2000,
          "gid": 2000,
          "groups": ["SYSTEM", "SDCARD_RW", "not_a_group"],
          "capabilities": ["CAP_NET_RAW", "CAP_SYS_ADMIN"],
          "context": "u:r:shell:s0",
          "rules": ["allow untrusted_app ksu_file:dir { open read }"],
          "flags": ["NO_NEW_PRIVS"]
        }
    """.trimIndent()

    @Test
    fun parsesTheOfficialShapeAndIgnoresUnknownNames() {
        val template = ProfileTemplate.fromJson(officialJson)!!
        assertEquals("su-shell", template.id)
        assertEquals("Shell", template.name)
        assertEquals(2000, template.uid)
        assertEquals(2000, template.gid)
        assertEquals(
            listOf(Groups.find("SYSTEM")!!.gid, Groups.find("SDCARD_RW")!!.gid),
            template.groups,
        )
        assertEquals(
            listOf(Capabilities.find("CAP_NET_RAW")!!.bit, Capabilities.find("CAP_SYS_ADMIN")!!.bit),
            template.capabilities,
        )
        assertEquals("u:r:shell:s0", template.context)
        assertEquals(Natives.Namespace.GLOBAL.ordinal, template.namespace)
        assertEquals(1, template.rules.size)
        assertEquals(listOf(ProfileTemplate.FLAG_NO_NEW_PRIVS), template.flags)
    }

    @Test
    fun roundTripsThroughJson() {
        val original = ProfileTemplate(
            id = "tight",
            name = "Tight",
            /* Upstream writes the id when the description is blank, so a round trip
             * only preserves a real description. */
            description = "tight root",
            uid = 2000,
            gid = 2000,
            groups = listOf(1000, 1015),
            capabilities = listOf(13),
            context = "u:r:shell:s0",
            namespace = Natives.Namespace.INDIVIDUAL.ordinal,
            rules = listOf("allow a b:c { d e }"),
        )
        val again = ProfileTemplate.fromJson(original.toJson())!!
        assertEquals(original, again)
    }

    @Test
    fun missingFieldsFallBackToTheKernelDefaults() {
        val template = ProfileTemplate.fromJson("""{"id":"bare"}""")!!
        assertEquals(Natives.ROOT_UID, template.uid)
        assertEquals(Natives.ROOT_GID, template.gid)
        assertEquals(AppProfileRules.DEFAULT_DOMAIN, template.context)
        assertEquals(Natives.Namespace.INHERITED.ordinal, template.namespace)
        assertEquals(emptyList<Int>(), template.groups)
        assertEquals(emptyList<Int>(), template.capabilities)
    }

    @Test
    fun badDocumentsAreRejectedInsteadOfThrowing() {
        assertNull(ProfileTemplate.fromJson("not json"))
        assertNull(ProfileTemplate.fromJson("""{"name":"no id"}"""))
    }

    @Test
    fun localeBlocksOverrideThePlainName() {
        val json = """{"id":"x","name":"Plain","locales":{"zh":{"name":"中文"}}}"""
        assertEquals("中文", ProfileTemplate.fromJson(json, "zh")!!.name)
        assertEquals("Plain", ProfileTemplate.fromJson(json, "en")!!.name)
    }

    @Test
    fun expansionWritesEveryKernelFieldAndKeepsTheGrant() {
        val template = ProfileTemplate.fromJson(officialJson)!!
        val expanded = template.toProfile(
            Natives.Profile(name = "com.example.app", currentUid = 10345, allowSu = true),
        )
        assertTrue(expanded.allowSu)
        /* The kernel only stores template_name, so the values must be expanded here. */
        assertEquals("su-shell", expanded.rootTemplate)
        assertEquals(false, expanded.rootUseDefault)
        assertEquals(2000, expanded.uid)
        assertEquals(2000, expanded.gid)
        assertEquals(template.groups, expanded.groups)
        assertEquals(template.capabilities, expanded.capabilities)
        assertEquals("u:r:shell:s0", expanded.context)
        assertEquals(Natives.Namespace.GLOBAL.ordinal, expanded.namespace)
    }
}
