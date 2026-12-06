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

    /**
     * Whether the background watcher must run.
     *
     * The watcher only needs to stay alive while bypass is actually on, so it
     * can turn it off again (limit hysteresis, leaving an app, unplug). When
     * bypass is off there is nothing to manage, so the service stops and does
     * not run in the background just because settings are armed.
     *
     * [bypassOn] == null means "evaluate the current node state right now" —
     * used right after a settings change so the watcher can turn bypass on if
     * a rule already applies, then stop again if nothing is active.
     */
    fun needsWatcher(prefs: Prefs, bypassOn: Boolean?): Boolean =
        when {
            bypassOn == true -> true                    // bypass active — keep managing it
            bypassOn == null -> prefs.limitEnabled ||   // evaluating after a settings change
                prefs.autoApps.isNotEmpty() ||
                prefs.autoOffOnUnplug
            else -> false                               // bypass off — stop the service
        }

    /** Applies the rules. Returns the new bypass state, or null if unknown. Needs root; call off the main thread. */
    fun evaluate(context: Context, level: Int, plugged: Boolean): Boolean? {
        val prefs = Prefs(context)
        var on = BypassController.isOn(prefs) ?: return null

        if (!plugged) {
            if (on && prefs.autoOffOnUnplug) {
                if (BypassController.set(prefs, false)) {
                    on = false
                    Log.add("Charger unplugged, normal charging restored")
                }
            }
            // If bypass stays on (auto-off disabled) it is still "owned" by the
            // rule that turned it on, so keep the flags. Otherwise forget them.
            if (!on) prefs.clearEngagement()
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
                prefs.appEngagedPkg = pkg
                Log.add("Opened $label, bypass on")
            }
        } else if (on && prefs.appEngaged) {
            val limitHolds = prefs.limitEnabled && level >= prefs.limitPercent
            if (limitHolds) {
                // The charge limit wants bypass anyway; hand it over.
                prefs.clearAppEngagement()
                prefs.limitEngaged = true
            } else if (BypassController.set(prefs, false)) {
                prefs.clearAppEngagement()
                on = false
                Log.add("Left the app, charging resumed")
            }
        }
        return on
    }
}
