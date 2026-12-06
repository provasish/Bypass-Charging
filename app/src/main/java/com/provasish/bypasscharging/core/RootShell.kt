// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.core

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * One long-lived `su` process shared by the whole app.
 *
 * Spawning `su` for every read (as polling every second would) is slow and
 * floods the root manager's log, so commands are written to a single shell and
 * their output is read back up to a unique end marker.
 *
 * Reads happen on a small daemon thread so a command that never answers (or a
 * root prompt waiting for the user) can be abandoned instead of freezing every
 * caller forever. A timed-out shell is killed and started again next time.
 */
object RootShell {
    private const val COMMAND_TIMEOUT_MS = 15_000L
    // The first command may open the root manager's grant dialog.
    private const val FIRST_COMMAND_TIMEOUT_MS = 60_000L
    private const val EOF = "\u0000__GB_EOF__"

    private var process: Process? = null
    private var writer: OutputStreamWriter? = null
    private var lines: LinkedBlockingQueue<String>? = null

    @Volatile
    private var firstCommand = true

    /** Result of one command: combined stdout/stderr and the exit code. */
    data class Result(val out: String, val code: Int) {
        val ok: Boolean get() = code == 0
    }

    /** A system command that hangs must not hold the lock or the caller forever. */
    private fun ensureShell(): Boolean {
        val p = process
        if (p != null && p.isAlive && lines != null) return true
        close()
        return try {
            val started = ProcessBuilder("su").redirectErrorStream(true).start()
            val queue = LinkedBlockingQueue<String>()
            process = started
            writer = OutputStreamWriter(started.outputStream)
            lines = queue
            Thread({
                try {
                    BufferedReader(InputStreamReader(started.inputStream)).use { r ->
                        while (true) queue.put(r.readLine() ?: break)
                    }
                } catch (_: Exception) {
                    // The shell was closed or killed; EOF below wakes the caller.
                } finally {
                    queue.put(EOF)
                }
            }, "root-shell").apply {
                isDaemon = true
                start()
            }
            true
        } catch (_: Exception) {
            close()
            false
        }
    }

    /**
     * Runs [command] as root. Returns code -1 if root is unavailable or the
     * command did not finish within [timeoutMs] (0 picks a sensible default).
     */
    @Synchronized
    fun run(command: String, timeoutMs: Long = 0L): Result {
        if (!ensureShell()) return Result("", -1)
        val marker = "__GB_END_" + UUID.randomUUID().toString().replace("-", "")
        val timeout = when {
            timeoutMs > 0 -> timeoutMs
            firstCommand -> FIRST_COMMAND_TIMEOUT_MS
            else -> COMMAND_TIMEOUT_MS
        }
        return try {
            val w = writer!!
            // The bare `echo` guarantees the marker starts on its own line even
            // when the command's output has no trailing newline (common in sysfs).
            w.write("( $command ) 2>&1; __gb_rc=\$?; echo; echo \"$marker \$__gb_rc\"\n")
            w.flush()

            val out = StringBuilder()
            val q = lines!!
            val deadline = System.nanoTime() + timeout * 1_000_000L
            var code = -1
            while (true) {
                val remaining = (deadline - System.nanoTime()) / 1_000_000L
                if (remaining <= 0) {
                    Log.add("Root command timed out")
                    close()
                    firstCommand = true
                    return Result(out.toString().trim(), -1)
                }
                val line = q.poll(remaining, TimeUnit.MILLISECONDS) ?: continue
                if (line == EOF) {
                    // The shell died, e.g. root was denied in the root manager.
                    close()
                    firstCommand = true
                    break
                }
                if (line.startsWith(marker)) {
                    code = line.substringAfter(' ').trim().toIntOrNull() ?: -1
                    firstCommand = false
                    break
                }
                if (out.isNotEmpty()) out.append('\n')
                out.append(line)
            }
            Result(out.toString().trim(), code)
        } catch (_: Exception) {
            close()
            firstCommand = true
            Result("", -1)
        }
    }

    fun isRooted(): Boolean = run("id -u").let { it.ok && it.out.trim() == "0" }

    fun read(path: String): String? {
        val r = run("cat ${quote(path)}")
        return if (r.ok) r.out.trim() else null
    }

    fun write(path: String, value: String): Boolean =
        run("printf '%s' ${quote(value)} > ${quote(path)}").ok

    fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    @Synchronized
    fun close() {
        try { writer?.write("exit\n"); writer?.flush() } catch (_: Exception) {}
        try { process?.destroy() } catch (_: Exception) {}
        process = null
        writer = null
        lines = null
    }
}
