// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.service

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.provasish.bypasscharging.R
import com.provasish.bypasscharging.core.BypassController
import com.provasish.bypasscharging.core.Prefs
import com.provasish.bypasscharging.core.RootShell
import java.util.concurrent.Executors

/** Quick Settings tile that toggles bypass charging. */
class BypassTileService : TileService() {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        super.onStartListening()
        worker.execute {
            val on = if (RootShell.isRooted()) BypassController.isOn(Prefs(this)) else null
            main.post { render(on) }
        }
    }

    override fun onClick() {
        super.onClick()
        val tile = qsTile ?: return
        if (tile.state == Tile.STATE_UNAVAILABLE) return
        val target = tile.state != Tile.STATE_ACTIVE
        render(target) // optimistic; corrected below if the write fails
        worker.execute {
            val prefs = Prefs(this)
            val ok = BypassController.set(prefs, target)
            // A manual toggle wins over the charge limit and app rules.
            prefs.limitEngaged = false
            prefs.appEngaged = false
            val actual = if (ok) target else BypassController.isOn(prefs)
            BypassService.sync(this, actual)
            main.post { render(actual) }
        }
    }

    private fun render(on: Boolean?) {
        val tile = qsTile ?: return
        tile.state = when (on) {
            null -> Tile.STATE_UNAVAILABLE
            true -> Tile.STATE_ACTIVE
            false -> Tile.STATE_INACTIVE
        }
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = when (on) {
                null -> "Unavailable"
                true -> "On"
                false -> "Off"
            }
        }
        if (Build.VERSION.SDK_INT >= 30) {
            tile.stateDescription = if (on == true) "On" else "Off"
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
