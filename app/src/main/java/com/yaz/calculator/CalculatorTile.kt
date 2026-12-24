package com.yaz.calculator

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.service.quicksettings.PendingIntentActivityWrapper
import androidx.core.service.quicksettings.TileServiceCompat

/** The Quick Settings tile: one tap opens the calculator. It holds no state and runs nothing. */
class CalculatorTile : TileService() {

    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Android 14 takes a PendingIntent, older ones the Intent: androidx picks, the PendingIntent immutable.
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/core/core/src/main/java/androidx/core/service/quicksettings/TileServiceCompat.java#startActivityAndCollapse
        TileServiceCompat.startActivityAndCollapse(this, PendingIntentActivityWrapper(this, 0, open, 0, false))
    }
}
