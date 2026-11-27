// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.core

import android.content.Context

/**
 * Rules applied whenever the charger or battery level changes:
 *  - unplugged  -> restore normal charging (so the next plug-in charges)
 *  - charge limit reached while plugged -> bypass on
 *  - dropped a few % below the limit -> bypass off again (only if the limit
 *    turned it on, so a manual bypass is never undone)
 *  - a selected app comes to the front while plugged -> bypass on; leaving
 *    it for another app -> bypass off (only if the app rule turned it on)
 */
object Automation {
    private const val HYSTERESIS = 3

    /** Whether the background watcher must run for the current settings. */
    fun needsWatcher(prefs: Prefs, bypassOn: Boolean?): Boolean =
        prefs.limitEnabled || prefs.autoApps.isNotEmpty() || (prefs.autoOffOnUnplug && bypassOn == true)

    /** Applies the rules. Returns the new bypass state, or null if unknown. Needs root; call off the main thread. */
    fun evaluate(context: Context, level: Int, plugged: Boolean): Boolean? {
        val prefs = Prefs(context)
        var on = BypassController.isOn(prefs) ?: return null

        if (!plugged) {
            if (on && prefs.autoOffOnUnplug) {
                if (BypassController.set(prefs, false)) on = false
                Log.add("Charger unplugged, normal charging restored")
            }
            prefs.limitEngaged = false
            prefs.appEngaged = false
            return on
        }

        if (prefs.limitEnabled && level >= 0) {
            val limit = prefs.limitPercent
            if (!on && level >= limit) {
                if (BypassController.set(prefs, true)) {
                    on = true
                    prefs.limitEngaged = true
                    Log.add("Reached $level%, bypass on (limit $limit%)")
                }
            } else if (on && prefs.limitEngaged && !prefs.appEngaged && level <= limit - HYSTERESIS) {
                if (BypassController.set(prefs, false)) {
                    on = false
                    prefs.limitEngaged = false
                    Log.add("Dropped to $level%, charging resumed")
                }
            }
        }
        return on
    }

    /**
     * Called when the app on screen changes while the charger is connected.
     * Returns the new bypass state, or null if unknown. Needs root.
     */
    fun onForegroundChanged(context: Context, pkg: String, level: Int): Boolean? {
        val prefs = Prefs(context)
        var on = BypassController.isOn(prefs) ?: return null
        val label = pkg.substringAfterLast('.')
        if (pkg in prefs.autoApps) {
            if (!on && BypassController.set(prefs, true)) {
                on = true
                prefs.appEngaged = true
                Log.add("Opened $label, bypass on")
            }
        } else if (on && prefs.appEngaged) {
            prefs.appEngaged = false
            val limitHolds = prefs.limitEnabled && level >= prefs.limitPercent
            if (limitHolds) {
                // The charge limit wants bypass anyway; hand it over.
                prefs.limitEngaged = true
            } else if (BypassController.set(prefs, false)) {
                on = false
                Log.add("Left the app, charging resumed")
            }
        }
        return on
    }
}
