// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.core

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.abs

enum class ChargeState { CHARGING, FULL, NOT_CHARGING, DISCHARGING, UNKNOWN }

data class Telemetry(
    val level: Int,
    val state: ChargeState,
    val plugged: Boolean,
    val source: String,
    /** Battery current in mA: positive flows into the battery, negative out of it. */
    val currentMa: Double,
    val voltageV: Double,
    val tempC: Double,
) {
    /** Battery-side power in watts (always positive; direction is in [currentMa]). */
    val powerW: Double get() = abs(currentMa) / 1000.0 * voltageV
}

data class BatteryInfo(
    val designMah: Int?,
    val fullMah: Int?,
    val cycles: Int?,
) {
    val healthPercent: Int?
        get() = if (designMah != null && fullMah != null && designMah > 0)
            (fullMah * 100 / designMah).coerceIn(0, 100) else null
}

object TelemetryReader {
    private const val SYS_CURRENT = "/sys/class/power_supply/battery/current_now"

    fun read(context: Context, prefs: Prefs, allowRoot: Boolean): Telemetry {
        val intent: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.let {
            val l = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val s = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).takeIf { sc -> sc > 0 } ?: 100
            if (l >= 0) l * 100 / s else -1
        } ?: -1

        val state = when (intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> ChargeState.CHARGING
            BatteryManager.BATTERY_STATUS_FULL -> ChargeState.FULL
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> ChargeState.NOT_CHARGING
            BatteryManager.BATTERY_STATUS_DISCHARGING -> ChargeState.DISCHARGING
            else -> ChargeState.UNKNOWN
        }

        val pluggedType = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val source = when (pluggedType) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            0 -> "Battery"
            else -> "Dock"
        }

        var voltage = (intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0).toDouble()
        voltage = when {
            voltage > 100 -> voltage / 1000.0 // mV (the documented unit)
            else -> voltage                   // some kernels report volts
        }
        if (prefs.dualCell) voltage *= 2

        val tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0

        val magnitudeMa = abs(readCurrentMa(context, prefs, allowRoot))
        // Vendors disagree on the sign of CURRENT_NOW, so the direction comes
        // from the charge status instead of the raw number.
        val currentMa = if (state == ChargeState.CHARGING) magnitudeMa else -magnitudeMa

        return Telemetry(level, state, pluggedType != 0, source, currentMa, voltage, tempC)
    }

    private fun readCurrentMa(context: Context, prefs: Prefs, allowRoot: Boolean): Double {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        var raw = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        if (raw == Long.MIN_VALUE && allowRoot) {
            raw = RootShell.read(SYS_CURRENT)?.toLongOrNull() ?: Long.MIN_VALUE
        }
        if (raw == Long.MIN_VALUE) return 0.0

        // Oplus kernels often report mA where Android documents µA. Anything
        // above 25 000 can't be mA on a phone, so the first such reading
        // switches this device to µA for good.
        if (abs(raw) > 25_000 && !prefs.learnedMicroAmps) prefs.learnedMicroAmps = true
        val micro = when (prefs.currentUnit) {
            CurrentUnit.MICROAMPS -> true
            CurrentUnit.MILLIAMPS -> false
            CurrentUnit.AUTO -> prefs.learnedMicroAmps
        }
        return if (micro) raw / 1000.0 else raw.toDouble()
    }

    /** Slow-changing battery facts from Oplus/standard nodes (root). */
    fun readBatteryInfo(): BatteryInfo {
        fun int(vararg paths: String): Int? {
            for (p in paths) RootShell.read(p)?.trim()?.toIntOrNull()?.let { if (it > 0) return it }
            return null
        }
        var design = int(
            "/sys/class/oplus_chg/battery/design_capacity",
            "/sys/class/power_supply/battery/charge_full_design",
        )
        var full = int(
            "/sys/class/oplus_chg/battery/battery_fcc",
            "/sys/class/power_supply/battery/charge_full",
        )
        // charge_full* are in µAh on most kernels.
        if (design != null && design > 100_000) design /= 1000
        if (full != null && full > 100_000) full /= 1000
        val cycles = int(
            "/sys/class/oplus_chg/battery/battery_cc",
            "/sys/class/power_supply/battery/cycle_count",
        )
        return BatteryInfo(design, full, cycles)
    }
}
