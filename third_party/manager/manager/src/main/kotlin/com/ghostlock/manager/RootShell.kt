package com.ghostlock.manager

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Result of one `su -c` call; [output] is stdout and stderr merged. */
data class ShellResult(val code: Int, val output: String, val timedOut: Boolean = false) {
    val ok: Boolean get() = code == 0 && !timedOut
}

/**
 * Minimal root shell: the manager app is the KernelSU manager, so the kernel
 * grants it `su`; every command the three screens need is a single `ksud`
 * invocation. Commands are passed as one string because `su -c` runs a shell
 * anyway, and the arguments are package/module ids we have already validated.
 */
class RootShell(
    private val su: String = "su",
    private val timeoutMs: Long = 20_000,
) {
    suspend fun run(command: String): ShellResult = withContext(Dispatchers.IO) {
        val process = try {
            ProcessBuilder(su, "-c", command).redirectErrorStream(true).start()
        } catch (error: Exception) {
            return@withContext ShellResult(-1, "cannot start $su: ${error.message}")
        }
        process.outputStream.close()
        val text = StringBuilder()
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader().forEachLine { line -> text.appendLine(line) }
            }
        }.apply { isDaemon = true; start() }
        val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) process.destroyForcibly()
        reader.join(1000)
        ShellResult(if (finished) process.exitValue() else -1, text.toString(), !finished)
    }
}
