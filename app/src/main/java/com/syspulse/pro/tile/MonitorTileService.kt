package com.syspulse.pro.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.syspulse.pro.R
import com.syspulse.pro.service.OverlayService
import com.syspulse.pro.ui.MainActivity

/** Quick Settings tile that toggles the floating monitor without leaving the current game. */
class MonitorTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refresh(OverlayService.running.value)
    }

    override fun onClickTile() {
        super.onClickTile()
        if (!Settings.canDrawOverlays(this)) {
            openAppForPermission()
            return
        }
        val wantRunning = !OverlayService.running.value
        if (wantRunning) OverlayService.start(this) else OverlayService.stop(this)
        // Optimistic update so the tile reacts immediately; onStartListening corrects it later.
        refresh(wantRunning)
    }

    private fun refresh(active: Boolean) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_label)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    private fun openAppForPermission() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            val pending = PendingIntent.getActivity(
                this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
