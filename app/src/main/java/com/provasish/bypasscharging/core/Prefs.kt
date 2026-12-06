// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.core

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** How the raw CURRENT_NOW value should be interpreted. */
enum class CurrentUnit { AUTO, MILLIAMPS, MICROAMPS }

data class Settings(
    val autoOffOnUnplug: Boolean = true,
    val limitEnabled: Boolean = false,
    val limitPercent: Int = 80,
    val dualCell: Boolean = false,
    val currentUnit: CurrentUnit = CurrentUnit.AUTO,
    val nodeOverride: String? = null,
    val autoApps: Set<String> = emptySet(),
)

class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var autoOffOnUnplug: Boolean
        get() = sp.getBoolean("auto_off_unplug", true)
        set(v) = sp.edit { putBoolean("auto_off_unplug", v) }

    var limitEnabled: Boolean
        get() = sp.getBoolean("limit_enabled", false)
        set(v) = sp.edit { putBoolean("limit_enabled", v) }

    var limitPercent: Int
        get() = sp.getInt("limit_percent", 80)
        set(v) = sp.edit { putInt("limit_percent", v.coerceIn(MIN_LIMIT, MAX_LIMIT)) }

    var dualCell: Boolean
        get() = sp.getBoolean("dual_cell", false)
        set(v) = sp.edit { putBoolean("dual_cell", v) }

    var currentUnit: CurrentUnit
        get() = CurrentUnit.entries.getOrNull(sp.getInt("current_unit", 0)) ?: CurrentUnit.AUTO
        set(v) = sp.edit { putInt("current_unit", v.ordinal) }

    /** Set once a reading too large to be milliamps has been seen. */
    var learnedMicroAmps: Boolean
        get() = sp.getBoolean("learned_ua", false)
        set(v) = sp.edit { putBoolean("learned_ua", v) }

    var nodeOverride: String?
        get() = sp.getString("node_override", null)
        set(v) = sp.edit { if (v == null) remove("node_override") else putString("node_override", v) }

    /** Packages that turn bypass on while they are open and the charger is in. */
    var autoApps: Set<String>
        get() = sp.getStringSet("auto_apps", null)?.toSet() ?: emptySet()
        set(v) = sp.edit { putStringSet("auto_apps", v.toSet()) }

    /** True while bypass is on because a selected app turned it on. */
    var appEngaged: Boolean
        get() = sp.getBoolean("app_engaged", false)
        set(v) = sp.edit { putBoolean("app_engaged", v) }

    /** Package that turned bypass on for the app rule, so removing it can undo it. */
    var appEngagedPkg: String?
        get() = sp.getString("app_engaged_pkg", null)
        set(v) = sp.edit { if (v == null) remove("app_engaged_pkg") else putString("app_engaged_pkg", v) }

    /** True while bypass is on because the charge limit turned it on. */
    var limitEngaged: Boolean
        get() = sp.getBoolean("limit_engaged", false)
        set(v) = sp.edit { putBoolean("limit_engaged", v) }

    /** Forgets the app rule as a reason for bypass without touching the node. */
    fun clearAppEngagement() = sp.edit {
        putBoolean("app_engaged", false)
        remove("app_engaged_pkg")
    }

    /** Forgets every automation reason for bypass, e.g. when it is turned off by hand. */
    fun clearEngagement() = sp.edit {
        putBoolean("limit_engaged", false)
        putBoolean("app_engaged", false)
        remove("app_engaged_pkg")
    }

    fun snapshot() = Settings(
        autoOffOnUnplug = autoOffOnUnplug,
        limitEnabled = limitEnabled,
        limitPercent = limitPercent,
        dualCell = dualCell,
        currentUnit = currentUnit,
        nodeOverride = nodeOverride,
        autoApps = autoApps,
    )

    companion object {
        const val MIN_LIMIT = 40
        const val MAX_LIMIT = 100
    }
}
