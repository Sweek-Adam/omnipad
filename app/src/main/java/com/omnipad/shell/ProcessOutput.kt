package com.omnipad.shell

import java.util.concurrent.TimeUnit

/**
 * Standard output of [command], or null when it fails to start, exits with an error, prints nothing or is still
 * running after [timeoutMs]. Reading the output blocks until the process closes it, so a watchdog destroys a
 * hanging process (which ends the read) rather than a wait after the read.
 */
fun processOutput(command: List<String>, timeoutMs: Long): ByteArray? {
    val p = runCatching { ProcessBuilder(command).start() }.getOrNull() ?: return null
    val timedOut = java.util.concurrent.atomic.AtomicBoolean(false)
    val watchdog = Thread({
        try {
            if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) { timedOut.set(true); p.destroyForcibly() }
        } catch (_: InterruptedException) {
        }
    }, "process-watchdog").apply { isDaemon = true; start() }
    return try {
        p.outputStream.close()
        val bytes = p.inputStream.use { it.readBytes() }
        p.waitFor()
        bytes.takeIf { !timedOut.get() && p.exitValue() == 0 && it.isNotEmpty() }
    } catch (_: Exception) {
        p.destroyForcibly()
        null
    } finally {
        watchdog.interrupt()
    }
}
