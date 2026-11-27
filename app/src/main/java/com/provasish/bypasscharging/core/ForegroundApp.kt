// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.core

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process

/**
 * Works out which app is on screen from usage events. Needs the "usage
 * access" permission, which the app grants itself with root.
 */
object ForegroundApp {
    private var lastQuery = 0L
    private var lastPackage: String? = null

    /** Package of the most recently resumed activity, or null if unknown. */
    @Synchronized
    fun current(context: Context): String? {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        // First call looks back far enough to find the current app; later
        // calls only read what happened since the previous one.
        val begin = if (lastQuery == 0L) now - 6 * 60 * 60 * 1000L else lastQuery - 1000
        val events = usm.queryEvents(begin, now) ?: return lastPackage
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) lastPackage = e.packageName
        }
        lastQuery = now
        return lastPackage
    }

    @Synchronized
    fun reset() {
        lastQuery = 0L
        lastPackage = null
    }

    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        return ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        ) == AppOpsManager.MODE_ALLOWED
    }

    /** Grants usage access to this app via root. Returns true if it worked. */
    fun grantWithRoot(context: Context): Boolean {
        if (hasAccess(context)) return true
        RootShell.run("appops set ${RootShell.quote(context.packageName)} GET_USAGE_STATS allow")
        val ok = hasAccess(context)
        Log.add(if (ok) "Usage access granted" else "Couldn't grant usage access with root")
        return ok
    }
}
