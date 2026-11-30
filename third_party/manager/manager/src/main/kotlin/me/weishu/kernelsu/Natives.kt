package me.weishu.kernelsu

/**
 * Adapted from KernelSU v3.3.1 `manager/app/src/main/java/me/weishu/kernelsu/Natives.kt`
 * (GPL-3.0). Two things must stay verbatim because the vendored `libkernelsu.so`
 * binds them by name:
 *
 *  - the class (`Java_me_weishu_kernelsu_Natives_<name>` exports), and
 *  - [Profile]'s field names and types (`GetFieldID` on `name`, `currentUid`,
 *    `allowSu`, `rootUseDefault`, `rootTemplate`, `uid`, `gid`, `groups`,
 *    `capabilities`, `context`, `namespace`, `flags`, `nonRootUseDefault`,
 *    `umountModules`).
 */
object Natives {
    const val ROOT_UID = 0
    const val ROOT_GID = 0
    const val KERNEL_SU_DOMAIN = "u:r:ksu:s0"
    const val FLAG_KSU_NO_NEW_PRIVS = 1L

    init {
        System.loadLibrary("kernelsu")
    }

    val version: Int
        external get

    val isSafeMode: Boolean
        external get

    val isLkmMode: Boolean
        external get

    val isLkmBundled: Boolean
        external get

    val isLateLoadMode: Boolean
        external get

    val isManager: Boolean
        external get

    val isPrBuild: Boolean
        external get

    val kernelUAPIVersion: Int
        external get

    val managerUAPIVersion: Int
        external get

    external fun uidShouldUmount(uid: Int): Boolean

    /**
     * Kernel profile for [key] (a package name, or `$` for the default one).
     *
     * Nullable because the JNI returns `nullptr` when the key is longer than
     * `KSU_MAX_PACKAGE_NAME`; a uid without an allowlist entry does *not* come
     * back null — the JNI answers with the default profile (`allowSu = false`).
     * Nullability is a Kotlin-side contract only, the JNI symbol does not care.
     */
    external fun getAppProfile(key: String?, uid: Int): Profile?

    external fun setAppProfile(profile: Profile?): Boolean

    external fun isSuEnabled(): Boolean

    external fun setSuEnabled(enabled: Boolean): Boolean

    external fun isKernelUmountEnabled(): Boolean

    external fun setKernelUmountEnabled(enabled: Boolean): Boolean

    external fun isSelinuxHideEnabled(): Boolean

    external fun setSelinuxHideEnabled(enabled: Boolean): Int

    external fun getUserName(uid: Int): String?

    external fun getSuperuserCount(): Int

    fun isFullFeatured(): Boolean = isManager && kernelUAPIVersion == managerUAPIVersion

    /**
     * `libkernelsu.so` **allocates this object itself**: `GetMethodID("<init>",
     * "()V")` + `NewObject` + `Set<T>Field`, so the class needs a real no-arg
     * constructor — [Profile]'s primary constructor cannot be one (`name` has no
     * default), hence the explicit `constructor() : this("")` below (missing it
     * makes `GetMethodID` return null and the JNI abort on the first profile that
     * grants root). The two list fields are filled through `List.add` from C, so
     * they must stay **mutable**: `emptyList()` throws `UnsupportedOperationException`
     * there. Both details are verbatim from upstream v3.3.1.
     */
    data class Profile(
        /** Package name, or `$` for the non-root default profile. */
        val name: String,
        /** uid the profile was read for; the kernel drops it when the package moves. */
        val currentUid: Int = 0,
        val allowSu: Boolean = false,
        val rootUseDefault: Boolean = true,
        val rootTemplate: String? = null,
        val uid: Int = ROOT_UID,
        val gid: Int = ROOT_GID,
        val groups: List<Int> = mutableListOf(),
        val capabilities: List<Int> = mutableListOf(),
        val context: String = KERNEL_SU_DOMAIN,
        val namespace: Int = Namespace.INHERITED.ordinal,
        val nonRootUseDefault: Boolean = true,
        val umountModules: Boolean = true,
        /** Stored by ksud, not read by the kernel profile call. */
        val rules: String = "",
        val flags: Long = FLAG_KSU_NO_NEW_PRIVS,
    ) {
        /** The `()V` constructor the JNI looks up (`constructor() : this("")` upstream). */
        constructor() : this("")
    }

    /**
     * Bits of [Profile.flags]. Only bit 0 exists (`FLAG_KSU_NO_NEW_PRIVS`); the
     * kernel ignores the rest and the JNI passes the raw `Long` through.
     */
    enum class ProfileFlag {
        NO_NEW_PRIVS,
    }

    enum class Namespace {
        INHERITED,
        GLOBAL,
        INDIVIDUAL,
    }
}
