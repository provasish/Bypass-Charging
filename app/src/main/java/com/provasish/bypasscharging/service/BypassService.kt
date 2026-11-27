// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.provasish.bypasscharging.MainActivity
import com.provasish.bypasscharging.R
import com.provasish.bypasscharging.core.Automation
import com.provasish.bypasscharging.core.BypassController
import com.provasish.bypasscharging.core.ForegroundApp
import com.provasish.bypasscharging.core.Prefs
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Foreground service that watches the charger and battery level.
 *
 * Android stopped delivering POWER_DISCONNECTED to manifest receivers in 8.0,
 * so "turn bypass off when unplugged" and the charge limit only work reliably
 * from a running service with a dynamically registered receiver.
 *
 * While the charger is in and the screen is on, it also checks every two
 * seconds which app is in front, for the per-app bypass rule.
 */
class BypassService : Service() {
    private val worker = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var lastLevel = Int.MIN_VALUE
    @Volatile private var lastPlugged: Boolean? = null
    @Volatile private var bypassOn: Boolean? = null
    private var lastForeground: String? = null
    private var appPoll: ScheduledFuture<*>? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1).let { l ->
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).takeIf { it > 0 } ?: 100
                if (l >= 0) l * 100 / scale else -1
            }
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            if (plugged != lastPlugged) {
                // Treat whatever is on screen at plug-in as freshly opened.
                worker.execute { lastForeground = null }
            }
            // BATTERY_CHANGED fires on every voltage/temperature tick; only
            // act when something the rules care about changed.
            if (level == lastLevel && plugged == lastPlugged) return
            lastLevel = level
            lastPlugged = plugged
            worker.execute { tick(level, plugged) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        val notification = buildNotification(null, -1, null)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        appPoll = worker.scheduleWithFixedDelay({ pollForeground() }, 2, 2, TimeUnit.SECONDS)
    }

    /** Per-app rule: runs on the worker thread every two seconds. */
    private fun pollForeground() {
        try {
            if (lastPlugged != true) return
            val prefs = Prefs(this)
            if (prefs.autoApps.isEmpty()) return
            if (!getSystemService(PowerManager::class.java).isInteractive) return
            val pkg = ForegroundApp.current(this) ?: return
            // Opening this app to check on things shouldn't count as leaving.
            if (pkg == packageName || pkg == lastForeground) return
            lastForeground = pkg
            val on = Automation.onForegroundChanged(this, pkg, lastLevel) ?: return
            if (on != bypassOn) {
                bypassOn = on
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, buildNotification(on, lastLevel, prefs))
            }
        } catch (_: Exception) {
            // Never let one bad poll kill the scheduler.
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Re-check immediately, e.g. after the user toggled from the app.
        lastLevel = Int.MIN_VALUE
        lastPlugged = null
        registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let {
            receiver.onReceive(this, it)
        }
        return START_STICKY
    }

    private fun tick(level: Int, plugged: Boolean) {
        val on = Automation.evaluate(this, level, plugged)
        bypassOn = on
        val prefs = Prefs(this)
        if (!Automation.needsWatcher(prefs, on)) {
            stopSelf()
            return
        }
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(on, level, prefs))
    }

    private fun buildNotification(on: Boolean?, level: Int, prefs: Prefs?): Notification {
        val title = when (on) {
            true -> "Bypass charging on"
            false -> "Bypass charging off"
            null -> "Watching charger"
        }
        val parts = buildList {
            if (level >= 0) add("$level%")
            if (prefs?.limitEnabled == true) add("Limit ${prefs.limitPercent}%")
            prefs?.autoApps?.size?.takeIf { it > 0 }?.let { add(if (it == 1) "1 app" else "$it apps") }
            if (prefs?.autoOffOnUnplug == true) add("Auto-off on unplug")
        }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(title)
            .setContentText(parts.joinToString(" · "))
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        appPoll?.cancel(false)
        worker.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "watcher"
        private const val NOTIFICATION_ID = 7

        private fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL_ID, "Charging watcher", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while bypass automation is active"
                setShowBadge(false)
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        /**
         * Starts or stops the watcher to match the settings. Needs root to read
         * the bypass state, so call off the main thread.
         */
        fun sync(context: Context, bypassOn: Boolean? = BypassController.isOn(Prefs(context))) {
            val app = context.applicationContext
            val intent = Intent(app, BypassService::class.java)
            if (Automation.needsWatcher(Prefs(app), bypassOn)) {
                try {
                    ContextCompat.startForegroundService(app, intent)
                } catch (_: Exception) {
                    // Android 12+ can refuse a start from the background (e.g. a
                    // tile tap). The app starts it the next time it is opened.
                }
            } else {
                app.stopService(intent)
            }
        }
    }
}
