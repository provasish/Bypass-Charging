// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.provasish.bypasscharging.core.BypassController
import com.provasish.bypasscharging.core.Prefs

/**
 * Restarts the watcher after a reboot or an app update when there is anything
 * to watch (charge limit, app rules or auto-off on unplug).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val boot = intent.action == Intent.ACTION_BOOT_COMPLETED
        val updated = intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!boot && !updated) return

        val prefs = Prefs(context)
        // A reboot resets the kernel node to normal charging, so no rule owns
        // bypass any more. An app update leaves the node as it was.
        if (boot) prefs.clearEngagement()
        if (!prefs.limitEnabled && prefs.autoApps.isEmpty() && !prefs.autoOffOnUnplug) return

        val pending = goAsync()
        Thread {
            try {
                // At boot nothing is bypassed. After an update, read the node so
                // a manual bypass is not forgotten; this is off the main thread.
                val on = if (boot) null else BypassController.isOn(prefs)
                BypassService.sync(context, on)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
