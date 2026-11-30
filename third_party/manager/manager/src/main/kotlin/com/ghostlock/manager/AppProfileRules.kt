package com.ghostlock.manager

import me.weishu.kernelsu.Natives

/**
 * The kernel's own limits and its defaulting rules, in one place.
 *
 * Every constant here mirrors `kernel/include/uapi/app_profile.h` and
 * `kernel/policy/allowlist.c` from the vendored KernelSU v3.3.1 sources; the
 * bridge (`libkernelsu.so`) does *not* sanitise anything before the ioctl, it
 * only returns `false` when a limit is exceeded, so the surface has to enforce
 * them or a save silently does nothing.
 */
object AppProfileRules {
    /** `KSU_MAX_GROUPS`: `groups_count` above it makes `setAppProfile` return false. */
    const val MAX_GROUPS = 32

    /**
     * `KSU_SELINUX_DOMAIN` is a 64 byte C string, and `profile_valid()` rejects
     * an empty domain (`-EINVAL`) when `allow_su` is set. Count UTF-8 bytes, not
     * Kotlin chars: the kernel measures with `strnlen()`.
     */
    const val MAX_DOMAIN_BYTES = 63

    /** `capabilities` is a `u64` bitmask (`kernel_cap_t`), so bits 0..63. */
    const val MAX_CAPABILITY_BIT = 63

    /** The domain `ksud` itself uses for root shells. */
    const val DEFAULT_DOMAIN = "u:r:ksu:s0"

    /** Only bit 0 is defined (`FLAG_KSU_NO_NEW_PRIVS`); the kernel ignores the rest. */
    const val FLAG_NO_NEW_PRIVS = 1L

    enum class Problem {
        GROUPS_TOO_MANY,
        DOMAIN_BLANK,
        DOMAIN_TOO_LONG,
        CAPABILITY_OUT_OF_RANGE,
        NAMESPACE_OUT_OF_RANGE,
        /** `allow_su` is off: custom root fields would be dropped by the kernel. */
        NOT_GRANTED,
    }

    /**
     * Mirror of `forbid_system_uid()`: uids below 2000 (except 1000) can never
     * escape to root, so granting them looks configured but does nothing.
     */
    fun canEverEscape(uid: Int): Boolean = uid >= 2000 || uid == 1000

    /**
     * The value the kernel would accept: groups capped, capability bits filtered,
     * namespace clamped, unknown flags dropped, and the root fields cleared when
     * the app is not granted (the kernel memsets them in that case, see
     * `allowlist.c:179-181`, so keeping them would only lie to the UI).
     */
    fun normalize(profile: Natives.Profile): Natives.Profile {
        val flags = profile.flags and FLAG_NO_NEW_PRIVS
        if (!profile.allowSu) {
            return profile.copy(
                rootUseDefault = true,
                rootTemplate = null,
                uid = Natives.ROOT_UID,
                gid = Natives.ROOT_GID,
                groups = emptyList(),
                capabilities = emptyList(),
                context = DEFAULT_DOMAIN,
                namespace = Natives.Namespace.INHERITED.ordinal,
                flags = flags,
            )
        }
        return profile.copy(
            uid = profile.uid.coerceAtLeast(0),
            gid = profile.gid.coerceAtLeast(0),
            groups = profile.groups.filter { it >= 0 }.distinct().take(MAX_GROUPS),
            capabilities = profile.capabilities
                .filter { it in 0..MAX_CAPABILITY_BIT }
                .distinct()
                .sorted(),
            context = profile.context.ifBlank { DEFAULT_DOMAIN },
            namespace = profile.namespace.coerceIn(
                Natives.Namespace.INHERITED.ordinal,
                Natives.Namespace.INDIVIDUAL.ordinal,
            ),
            flags = flags,
        )
    }

    /**
     * Checks the *raw* values (before [normalize]) so the UI can tell the user
     * which field is wrong instead of saving something different from what was
     * typed. `null` means the kernel will accept it.
     */
    fun check(profile: Natives.Profile): Problem? {
        if (profile.groups.size > MAX_GROUPS) return Problem.GROUPS_TOO_MANY
        if (profile.capabilities.any { it !in 0..MAX_CAPABILITY_BIT }) return Problem.CAPABILITY_OUT_OF_RANGE
        if (profile.namespace !in Natives.Namespace.INHERITED.ordinal..
            Natives.Namespace.INDIVIDUAL.ordinal
        ) {
            return Problem.NAMESPACE_OUT_OF_RANGE
        }
        if (profile.allowSu) {
            val domain = profile.context.trim()
            if (domain.isEmpty()) return Problem.DOMAIN_BLANK
            if (domain.toByteArray(Charsets.UTF_8).size > MAX_DOMAIN_BYTES) return Problem.DOMAIN_TOO_LONG
        }
        return null
    }
}
