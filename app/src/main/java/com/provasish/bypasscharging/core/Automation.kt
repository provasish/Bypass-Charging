package com.provasish.bypasscharging.core

import android.content.Context

/**
 * Rules applied whenever the charger or battery level changes:
 *  - unplugged  -> restore normal charging (so the next plug-in charges)
 *  - charge limit reached while plugged -> bypass on
 *  - dropped a few % below the limit -> bypass off again (only if the limit
 *    turned it on, so a manual bypass is never undone)
 */
object Automation {
    private const val HYSTERESIS = 3

    /** Whether the background watcher must run for the current settings. */
    fun needsWatcher(prefs: Prefs, bypassOn: Boolean?): Boolean =
        prefs.limitEnabled || (prefs.autoOffOnUnplug && bypassOn == true)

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
            } else if (on && prefs.limitEngaged && level <= limit - HYSTERESIS) {
                if (BypassController.set(prefs, false)) {
                    on = false
                    prefs.limitEngaged = false
                    Log.add("Dropped to $level%, charging resumed")
                }
            }
        }
        return on
    }
}
