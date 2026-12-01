package com.omnipad.shell

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Screen recording with /system/bin/screenrecord (3 min per file at most): parts are chained while recording, in
 * [RECORDINGS_DIR]. Stopped with SIGINT so screenrecord finishes the MP4 (SIGTERM would leave it unreadable).
 * [onStarted] / [onStopped] (all parts written) / [onFailed] run on the recorder thread.
 */
class ScreenRecorder(
    private val onStarted: () -> Unit,
    private val onStopped: (List<String>) -> Unit,
    private val onFailed: (String) -> Unit,
) {
    @Volatile private var wanted = false
    @Volatile private var pid = -1
    @Volatile private var thread: Thread? = null

    val recording get() = thread != null

    /** Starts, or stops a running recording (never holding the lock while it waits for the file). */
    fun toggle() = if (recording) stop() else start()

    @Synchronized
    fun start() {
        if (thread != null) return
        wanted = true
        thread = Thread(::run, "screen-recorder").apply { isDaemon = true; start() }
    }

    /** Asks the running part to finish its file, and waits up to 5 s for it. */
    fun stop() {
        val t = synchronized(this) { thread } ?: return
        wanted = false
        interrupt()
        t.join(5000)
    }

    private fun interrupt() {
        val p = pid
        if (p > 0) runCatching { ProcessBuilder("kill", "-INT", p.toString()).start().waitFor(2, TimeUnit.SECONDS) }
    }

    private fun run() {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.ROOT).format(java.util.Date())
        val parts = ArrayList<String>()
        try {
            File(RECORDINGS_DIR).mkdirs()
            var part = 1
            while (wanted) {
                val path = recordingFile(stamp, part++)
                // "echo $$; exec": the shell prints its pid, which screenrecord then takes over (for the SIGINT).
                val p = ProcessBuilder("sh", "-c", "echo \$\$; exec screenrecord --time-limit $PART_SECONDS '$path'")
                    .redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader()
                pid = out.readLine()?.trim()?.toIntOrNull() ?: -1
                if (parts.isEmpty()) onStarted()
                if (!wanted) interrupt() // stopped while this part was starting
                val tail = StringBuilder()
                out.forEachLine { if (tail.length < 500) tail.append(it).append(' ') }
                val code = p.waitFor()
                pid = -1
                if (File(path).length() > 0) parts += path
                if (code != 0 && wanted) { onFailed(tail.toString().trim().ifEmpty { "exit $code" }); break }
            }
        } catch (e: Exception) {
            onFailed(e.message.toString())
        } finally {
            pid = -1
            synchronized(this) { thread = null }
            wanted = false
            onStopped(parts)
        }
    }

    private companion object {
        const val PART_SECONDS = 180
    }
}
