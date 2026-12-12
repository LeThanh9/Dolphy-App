package com.droid.dolphy

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch


class KitchenSinkTileService : TileService() {

    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { coroutineScope ->
            coroutineScope.launch {
                BleSpamRuntime.kitchenSinkActive.collect { updateTile() }
            }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        BleSpamRuntime.init(applicationContext)
        BleSpamRuntime.toggleKitchenSink()
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val active = BleSpamRuntime.kitchenSinkActive.value
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Kitchen Sink"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) "Спам идёт" else "Выключен"
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_kitchen_sink_tile)
        tile.updateTile()
    }

    companion object {
        fun refresh(context: Context) {
            requestListeningState(context, ComponentName(context, KitchenSinkTileService::class.java))
        }
    }
}
