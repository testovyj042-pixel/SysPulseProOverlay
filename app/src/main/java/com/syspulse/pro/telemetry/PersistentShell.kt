package com.syspulse.pro.telemetry

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import kotlin.concurrent.thread

/**
 * A single long-lived shell process (su or Shizuku `sh`).
 *
 * Scripts are written to stdin followed by a unique end marker; output is read
 * until that marker appears. Every call is guarded by a timeout. If a call times
 * out or the stream breaks, the process is destroyed so the provider can reconnect
 * instead of blocking forever.
 */
class PersistentShell private constructor(private val process: Process) {

    private val lock = Mutex()
    private val writer = BufferedWriter(OutputStreamWriter(process.outputStream))
    private val reader = BufferedReader(InputStreamReader(process.inputStream))
    private var counter = 0L

    @Volatile
    var alive: Boolean = true
        private set

    init {
        // Merge stderr into stdout inside the shell so nothing blocks on a full stderr pipe.
        writer.write("exec 2>&1\n")
        writer.flush()
    }

    /**
     * Runs [script] and returns its output lines, or null on timeout, EOF or error.
     * A null result closes the shell.
     */
    suspend fun run(script: String, timeoutMs: Long = 3_000L): List<String>? = lock.withLock {
        if (!alive) return@withLock null
        val marker = "__SP_END_${++counter}__"
        val done = CompletableDeferred<List<String>?>()

        thread(isDaemon = true, name = "syspulse-shell-io") {
            val output: List<String>? = try {
                writer.write(script)
                writer.write("\necho $marker\n")
                writer.flush()
                val lines = ArrayList<String>()
                var found = false
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line == marker) {
                        found = true
                        break
                    }
                    lines += line
                }
                if (found) lines else null
            } catch (e: IOException) {
                null
            }
            done.complete(output)
        }

        val result = withTimeoutOrNull(timeoutMs) { done.await() }
        if (result == null) close()
        result
    }

    /** Kills the underlying process. Safe to call multiple times. */
    fun close() {
        if (!alive) return
        alive = false
        runCatching { writer.close() }
        process.destroy()
    }

    companion object {
        /** Opens `su`. The first call may block while the root manager shows its prompt. */
        suspend fun openRoot(): PersistentShell? = withContext(Dispatchers.IO) {
            runCatching {
                val process = ProcessBuilder("su").redirectErrorStream(true).start()
                PersistentShell(process)
            }.getOrNull()
        }

        /** Wraps an already-started process (used for Shizuku remote shells). */
        fun wrap(process: Process): PersistentShell = PersistentShell(process)
    }
}
