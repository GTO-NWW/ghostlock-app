package com.mmbox.xbrowser.util

import android.os.Build
import java.io.File

/**
 * 真机 / Root 环境检测，供「设备与权限」页面使用。
 *
 * Root 的权威答案属于 GhostLock 的运行状态：本次开机里跑完一轮攻击、模块装载之后才有 root，
 * 重启即失效（`com.ghostlock.app.RootStatus`）。`:drta` 与 `:ghostlock` 互不依赖，所以这里只留
 * 两个注入点，都由宿主 `:app` 在 `Application.onCreate` 里装上 ghostlock 的实现：
 * [installRootProbe] 回答「现在有没有 root」，[installRootSetup] 打开 GhostLock 的攻击/装载页
 * （「设备环境」这一步的「去授权」，见 [RootSetup]）。
 *
 * [RootProbe] 是**实时查询**而不是快照：GhostLock 的 root 状态会变（跑完一轮出现、重启消失），
 * 所以每次 [check] 都重新问一遍，页面在 onResume 与「重新检测」时重新 [check]。
 *
 * 未注入时（单模块调试、JVM 单测）退回本机探测：su 常见路径、`Build.TAGS` 里的
 * `test-keys`、`which su`。本地探测只说明「设备上有个 su」，不说明 GhostLock 的 root 起来了。
 */
object DeviceEnvChecker {

    data class Result(
        val isEmulator: Boolean,
        val hasRoot: Boolean
    ) {
        val isRealDevice: Boolean get() = !isEmulator
    }

    /**
     * 宿主可替换的 root 判定（`:app` → `:ghostlock`）。
     *
     * 一旦注入，它的答案就是最终答案（不再与本地 su 探测取并集），因为「有没有 root」
     * 必须以内核里的状态为准，而不是文件系统里有没有一个叫 `su` 的文件。实现必须每次调用
     * 都反映**当前**状态，不能缓存某次结果。
     */
    fun interface RootProbe {
        fun isRooted(): Boolean
    }

    @Volatile
    private var rootProbe: RootProbe? = null

    /** 由宿主（`:app`）调用；`null` 表示卸载注入（测试用）。 */
    fun installRootProbe(probe: RootProbe?) {
        rootProbe = probe
    }

    /**
     * 宿主可替换的「去授权」入口（`:app` → `:ghostlock` 的 `GhostlockMainActivity`）。
     *
     * 「设备环境」这一步不是系统权限，点它要打开的是 GhostLock 的攻击/装载页：KernelSU 模块只在
     * 那里跑完一轮之后才装载，[RootProbe] 也才可能回答 true。同一个原因（`:drta` 与 `:ghostlock`
     * 互不依赖）入口只能由宿主注入，`:drta` 不持有 GhostLock 的类，也不自己拼类名字符串。
     *
     * 实现自己用 Application 起飞（`FLAG_ACTIVITY_NEW_TASK`），调用方不必持有 Context；页面上
     * 不需要结果回调——退回来时 `onResume` 会重新 `check()`。
     */
    fun interface RootSetup {
        /** @return 是否真的发起了跳转（宿主缺类、后台被系统拦掉都算失败）。 */
        fun open(): Boolean
    }

    @Volatile
    private var rootSetup: RootSetup? = null

    /** 由宿主（`:app`）调用；`null` 表示卸载注入（测试用）。 */
    fun installRootSetup(setup: RootSetup?) {
        rootSetup = setup
    }

    /**
     * 未注入时返回 false（只在单模块调试 / 宿主忘了装时发生），调用方自己给提示，不要静默。
     * 实现抛异常同样按失败处理，页面不能因为桥坏掉就崩。
     */
    fun openRootSetup(): Boolean {
        val setup = rootSetup ?: return false
        return runCatching { setup.open() }.getOrDefault(false)
    }

    fun check(): Result {
        return Result(
            isEmulator = EmulatorUtils.isEmulator(),
            hasRoot = resolveHasRoot(),
        )
    }

    /**
     * 注入的 probe 优先；probe 自己抛异常时退回本地探测，让页面还能给出一个答案，
     * 而不是因为桥坏掉就永远停在「检测中」。
     */
    internal fun resolveHasRoot(): Boolean {
        val probe = rootProbe ?: return detectLocalRoot()
        return runCatching { probe.isRooted() }.getOrElse { detectLocalRoot() }
    }

    private val suPaths = listOf(
        "/system/app/Superuser.apk",
        "/sbin/su",
        "/system/bin/su",
        "/system/xbin/su",
        "/data/local/su",
        "/data/local/bin/su",
        "/data/local/xbin/su",
        "/system/sd/xbin/su",
        "/system/bin/failsafe/su",
        "/su/bin/su",
        "/system/xbin/daemonsu",
        "/system/etc/init.d/99SuperSUDaemon"
    )

    private fun detectLocalRoot(): Boolean {
        if (suPaths.any { path -> runCatching { File(path).exists() }.getOrDefault(false) }) {
            return true
        }
        val tags = Build.TAGS.orEmpty()
        if (tags.contains("test-keys")) {
            return true
        }
        return runCatching {
            val process = ProcessBuilder("which", "su").redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor() == 0 && output.isNotBlank()
        }.getOrDefault(false)
    }
}
