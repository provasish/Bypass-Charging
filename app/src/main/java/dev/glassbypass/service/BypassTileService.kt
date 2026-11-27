package dev.glassbypass.service

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.glassbypass.core.BypassController
import dev.glassbypass.core.Prefs
import dev.glassbypass.core.RootShell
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
            if (target) prefs.limitEngaged = false // a manual toggle wins over the limit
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
        tile.label = "Bypass"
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
