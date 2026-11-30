package com.ghostlock.manager

import me.weishu.kernelsu.Natives
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Limits copied from `kernel/include/uapi/app_profile.h`; keep this test honest. */
class AppProfileRulesTest {
    private fun granted(
        groups: List<Int> = emptyList(),
        capabilities: List<Int> = emptyList(),
        context: String = AppProfileRules.DEFAULT_DOMAIN,
        namespace: Int = Natives.Namespace.INHERITED.ordinal,
        flags: Long = AppProfileRules.FLAG_NO_NEW_PRIVS,
        uid: Int = 0,
        gid: Int = 0,
    ) = Natives.Profile(
        name = "com.example.app",
        currentUid = 10345,
        allowSu = true,
        rootUseDefault = false,
        uid = uid,
        gid = gid,
        groups = groups,
        capabilities = capabilities,
        context = context,
        namespace = namespace,
        flags = flags,
    )

    @Test
    fun acceptsTheKernelLimits() {
        assertNull(AppProfileRules.check(granted(groups = (0 until 32).toList())))
        assertNull(AppProfileRules.check(granted(capabilities = listOf(0, 21, 63))))
        assertNull(AppProfileRules.check(granted(context = "u:r:su:s0")))
        assertNull(AppProfileRules.check(granted(namespace = Natives.Namespace.GLOBAL.ordinal)))
    }

    @Test
    fun rejectsWhatTheKernelWouldRejectSilently() {
        assertEquals(
            AppProfileRules.Problem.GROUPS_TOO_MANY,
            AppProfileRules.check(granted(groups = (0 until 33).toList())),
        )
        assertEquals(
            AppProfileRules.Problem.DOMAIN_BLANK,
            AppProfileRules.check(granted(context = "   ")),
        )
        assertEquals(
            AppProfileRules.Problem.CAPABILITY_OUT_OF_RANGE,
            AppProfileRules.check(granted(capabilities = listOf(64))),
        )
        assertEquals(
            AppProfileRules.Problem.NAMESPACE_OUT_OF_RANGE,
            AppProfileRules.check(granted(namespace = 7)),
        )
    }

    @Test
    fun domainLengthIsCountedInUtf8Bytes() {
        /* 63 bytes fit, 64 do not: the buffer is 64 bytes and the kernel needs a NUL. */
        assertNull(AppProfileRules.check(granted(context = "a".repeat(63))))
        assertEquals(
            AppProfileRules.Problem.DOMAIN_TOO_LONG,
            AppProfileRules.check(granted(context = "a".repeat(64))),
        )
    }

    @Test
    fun unGrantedAppLosesTheRootFieldsLikeTheKernelDoes() {
        val normalized = AppProfileRules.normalize(
            granted(groups = listOf(1000), capabilities = listOf(21), context = "u:r:su:s0").copy(allowSu = false),
        )
        assertTrue(normalized.rootUseDefault)
        assertNull(normalized.rootTemplate)
        assertEquals(Natives.ROOT_UID, normalized.uid)
        assertEquals(emptyList<Int>(), normalized.groups)
        assertEquals(emptyList<Int>(), normalized.capabilities)
        assertEquals(AppProfileRules.DEFAULT_DOMAIN, normalized.context)
        assertEquals(Natives.Namespace.INHERITED.ordinal, normalized.namespace)
    }

    @Test
    fun normalizeClampsInsteadOfFailingOnBoundaries() {
        val normalized = AppProfileRules.normalize(
            granted(
                groups = (0 until 40).toList(),
                capabilities = listOf(1, 1, 64, 70, 3),
                context = "   ",
                namespace = 9,
                flags = 0xFF,
            ),
        )
        assertEquals(AppProfileRules.MAX_GROUPS, normalized.groups.size)
        assertEquals(listOf(1, 3), normalized.capabilities)
        assertEquals(AppProfileRules.DEFAULT_DOMAIN, normalized.context)
        assertEquals(Natives.Namespace.INDIVIDUAL.ordinal, normalized.namespace)
        assertEquals(AppProfileRules.FLAG_NO_NEW_PRIVS, normalized.flags)
    }

    @Test
    fun systemUidsBelowShellCanNeverEscape() {
        assertTrue(AppProfileRules.canEverEscape(1000))
        assertTrue(AppProfileRules.canEverEscape(2000))
        assertTrue(AppProfileRules.canEverEscape(10345))
        assertTrue(!AppProfileRules.canEverEscape(1001))
        assertTrue(!AppProfileRules.canEverEscape(1999))
    }
}
