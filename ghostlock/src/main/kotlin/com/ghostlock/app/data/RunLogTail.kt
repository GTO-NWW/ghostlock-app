package com.ghostlock.app.data

/**
 * Reads back the verdict lines the root script appends after the app is gone.
 *
 * ksud restarts the manager with `am force-stop <pkg>` + `am start -n
 * <pkg>/me.weishu.kernelsu.ui.MainActivity` right after `late-load`, and the
 * manager is this app, so the process that started the run dies before the
 * script reaches its final poll (the script itself is uid 0 and survives).
 * The per-run KernelSU log is therefore the only place the outcome still
 * exists; [AndroidGhostlockRepository.adoptFinishedRunLogs] copies it into the
 * debug folder on the next launch.
 */
internal object RunLogTail {
    /* Markers written by the root script; keep in sync with
     * src/core/attack/ops.cpp. */
    const val Loaded = "[+] KernelSU module loaded"
    const val AlreadyLoaded = "[+] KernelSU already loaded"
    const val Failed = "[!] KernelSU module not loaded"
    /* Last line the script writes, i.e. the only proof the tail is complete. */
    const val Done = "[*] script tail done"

    enum class Verdict { Loaded, Failed }

    /**
     * The last verdict in `text`, or null when the script has not reached its
     * final poll yet (run still in progress, or the file predates the markers).
     */
    fun verdict(text: String): Verdict? {
        var verdict: Verdict? = null
        for (line in text.lineSequence()) {
            if (line.contains(Failed)) verdict = Verdict.Failed
            else if (line.contains(Loaded) || line.contains(AlreadyLoaded)) {
                verdict = Verdict.Loaded
            }
        }
        return verdict
    }

    fun describe(verdict: Verdict): String = when (verdict) {
        Verdict.Loaded -> "kernel module loaded"
        Verdict.Failed -> "kernel module not loaded"
    }
}
