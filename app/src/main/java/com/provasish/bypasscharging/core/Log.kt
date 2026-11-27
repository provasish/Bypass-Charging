// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small in-memory event log shown in the Device section. */
object Log {
    private const val MAX = 200
    private val lines = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Synchronized
    fun add(message: String) {
        lines.addLast("${fmt.format(Date())}  $message")
        while (lines.size > MAX) lines.removeFirst()
    }

    @Synchronized
    fun recent(count: Int = 40): List<String> = lines.toList().takeLast(count).reversed()
}
