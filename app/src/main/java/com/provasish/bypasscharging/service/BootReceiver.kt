package com.provasish.bypasscharging.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.provasish.bypasscharging.core.Prefs

/** Restarts the watcher after a reboot when the charge limit is enabled. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = Prefs(context)
        prefs.limitEngaged = false
        if (!prefs.limitEnabled) return
        val pending = goAsync()
        Thread {
            try {
                BypassService.sync(context)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
