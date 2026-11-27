// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.core

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID

/**
 * One long-lived `su` process shared by the whole app.
 *
 * Spawning `su` for every read (as polling every second would) is slow and
 * floods the root manager's log, so commands are written to a single shell and
 * their output is read back up to a unique end marker.
 */
object RootShell {
    private var process: Process? = null
    private var writer: OutputStreamWriter? = null
    private var reader: BufferedReader? = null

    /** Result of one command: combined stdout/stderr and the exit code. */
    data class Result(val out: String, val code: Int) {
        val ok: Boolean get() = code == 0
    }

    @Synchronized
    private fun ensureShell(): Boolean {
        val p = process
        if (p != null && p.isAlive) return true
        close()
        return try {
            val started = ProcessBuilder("su").redirectErrorStream(true).start()
            process = started
            writer = OutputStreamWriter(started.outputStream)
            reader = BufferedReader(InputStreamReader(started.inputStream))
            true
        } catch (_: Exception) {
            close()
            false
        }
    }

    /** Runs [command] as root. Returns code -1 if root is unavailable. */
    @Synchronized
    fun run(command: String): Result {
        if (!ensureShell()) return Result("", -1)
        val marker = "__GB_END_" + UUID.randomUUID().toString().replace("-", "")
        return try {
            val w = writer!!
            // The bare `echo` guarantees the marker starts on its own line even
            // when the command's output has no trailing newline (common in sysfs).
            w.write("( $command ) 2>&1; __gb_rc=\$?; echo; echo \"$marker \$__gb_rc\"\n")
            w.flush()

            val out = StringBuilder()
            val r = reader!!
            var code = -1
            while (true) {
                val line = r.readLine()
                if (line == null) {
                    // The shell died, e.g. root was denied in the root manager.
                    close()
                    break
                }
                if (line.startsWith(marker)) {
                    code = line.substringAfter(' ').trim().toIntOrNull() ?: -1
                    break
                }
                if (out.isNotEmpty()) out.append('\n')
                out.append(line)
            }
            Result(out.toString().trim(), code)
        } catch (_: Exception) {
            close()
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
        reader = null
    }
}
