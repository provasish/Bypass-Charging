// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.core

import android.content.Context

/** A sysfs file that looks like an Oplus charging on/off switch. */
data class ControlNode(val path: String, val value: String) {
    val name: String get() = path.substringAfterLast('/')
}

/**
 * Finds and drives the Oplus charging-enable node.
 *
 * On Oplus kernels (OnePlus, Oppo, Realme) writing `0` to `mmi_charging_enable`
 * stops the battery from charging while the charger keeps powering the phone,
 * which is what "bypass charging" means. Writing `1` restores normal charging.
 */
object BypassController {
    private val KNOWN_PATHS = listOf(
        "/sys/devices/virtual/oplus_chg/battery/mmi_charging_enable",
        "/sys/class/oplus_chg/battery/mmi_charging_enable",
        "/sys/class/power_supply/battery/mmi_charging_enable",
        "/sys/devices/virtual/oplus_chg/battery/charging_enable",
        "/sys/devices/virtual/oplus_chg/battery/charge_enable",
        "/sys/devices/virtual/oplus_chg/battery/charging_enabled",
        "/sys/devices/virtual/oplus_chg/battery/charge_enabled",
        "/sys/class/power_supply/battery/battery_charging_enable",
        "/sys/class/power_supply/battery/battery_charging_enabled",
    )

    // Only names where 1 = charging allowed and 0 = charging stopped.
    private val NAMES = listOf(
        "mmi_charging_enable",
        "charging_enable",
        "charge_enable",
        "charging_enabled",
        "charge_enabled",
        "battery_charging_enable",
        "battery_charging_enabled",
    )

    private const val BYPASS_ON = "0"
    private const val BYPASS_OFF = "1"

    @Volatile private var cached: String? = null

    /**
     * Lists every candidate node holding `0` or `1`, known Oplus paths first,
     * de-duplicated by their real path (sysfs is full of symlinks).
     */
    fun scan(): List<ControlNode> {
        val known = KNOWN_PATHS.joinToString(" ") { RootShell.quote(it) }
        val nameExpr = NAMES.joinToString(" -o ") { "-name ${RootShell.quote(it)}" }
        val script = """
            emit() { v=${'$'}(cat "${'$'}1" 2>/dev/null); case "${'$'}v" in 0|1) echo "${'$'}(readlink -f "${'$'}1")|${'$'}1|${'$'}v";; esac; }
            for p in $known; do [ -f "${'$'}p" ] && emit "${'$'}p"; done
            for d in /sys/class/oplus_chg /sys/devices/virtual/oplus_chg /sys/class/power_supply; do
              [ -d "${'$'}d" ] && find -L "${'$'}d" -maxdepth 3 -type f \( $nameExpr \) 2>/dev/null | head -n 60 | while read -r f; do emit "${'$'}f"; done
            done
        """.trimIndent()

        val seen = HashSet<String>()
        val out = ArrayList<ControlNode>()
        // Walking sysfs with find is slower than one read; allow it more time.
        for (line in RootShell.run(script, 30_000L).out.lineSequence()) {
            val parts = line.trim().split('|')
            if (parts.size != 3) continue
            val (real, path, value) = parts
            if (seen.add(real.ifEmpty { path })) out += ControlNode(path, value)
        }
        return out
    }

    /** The node in use: the user's pick if still valid, else the first found. */
    fun resolve(prefs: Prefs, forceScan: Boolean = false): String? {
        val override = prefs.nodeOverride
        if (override != null && isBinary(override)) return override.also { cached = it }
        if (!forceScan) cached?.let { if (isBinary(it)) return it }
        return scan().firstOrNull()?.path.also { cached = it }
    }

    private fun isBinary(path: String): Boolean = RootShell.read(path).let { it == "0" || it == "1" }

    /** Bypass state, or null if root or the node is unavailable. */
    fun isOn(prefs: Prefs): Boolean? {
        val node = resolve(prefs) ?: return null
        return when (RootShell.read(node)) {
            BYPASS_ON -> true
            BYPASS_OFF -> false
            else -> null
        }
    }

    /** Writes the node and reads it back. Returns true only if it stuck. */
    fun set(prefs: Prefs, enabled: Boolean): Boolean {
        val node = resolve(prefs) ?: return false
        val want = if (enabled) BYPASS_ON else BYPASS_OFF
        RootShell.write(node, want)
        val ok = RootShell.read(node) == want
        Log.add(if (ok) "Bypass ${if (enabled) "ON" else "OFF"} via ${node.substringAfterLast('/')}" else "Write to $node did not stick")
        return ok
    }

    fun set(context: Context, enabled: Boolean): Boolean = set(Prefs(context), enabled)
}
