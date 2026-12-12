package com.droid.dolphy

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.droid.dolphy.nfc.uid.UidCardPickerActivity
import com.droid.dolphy.nfc.uid.UidCardStore
import com.droid.dolphy.nfc.uid.UidEmulationCoordinator
import com.droid.dolphy.nfc.uid.hexToBytes
import java.util.concurrent.Executors


class UidEmulatorTileService : TileService() {
    private val store by lazy { UidCardStore(this) }
    private val emulator by lazy { UidEmulationCoordinator(this) }
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val cards = store.loadCards()
        if (cards.isEmpty()) {
            openActivity(MainActivity::class.java)
            return
        }

        val activeId = store.loadActiveCardId()?.takeIf { id -> cards.any { it.id == id } }

        if (activeId != null) {
            executor.execute {
                try {
                    emulator.deactivate()
                    store.saveActiveCardId(null)
                    mainHandler.post { updateTile() }
                } catch (_: Throwable) {
                    mainHandler.post { openActivity(UidCardPickerActivity::class.java) }
                }
            }
            return
        }

        val defaultId = store.loadDefaultCardId()
        val targetCard = cards.find { it.id == defaultId }
            ?: if (cards.size == 1) cards.first() else null

        if (targetCard != null) {
            executor.execute {
                try {
                    emulator.activate(targetCard.uid.hexToBytes())
                    store.saveActiveCardId(targetCard.id)
                    mainHandler.post { updateTile() }
                } catch (_: Throwable) {
                    mainHandler.post { openActivity(UidCardPickerActivity::class.java) }
                }
            }
        } else {
            openActivity(UidCardPickerActivity::class.java)
        }
    }

    private fun openActivity(cls: Class<*>) {
        val intent = Intent(this, cls).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        startActivityAndCollapse(pendingIntent)
    }

    private fun updateTile() {
        val cards = store.loadCards()
        val activeId = store.loadActiveCardId()?.takeIf { id -> cards.any { it.id == id } }
        val activeCard = cards.find { it.id == activeId }
        val defaultId = store.loadDefaultCardId()
        val defaultCard = cards.find { it.id == defaultId }
            ?: if (cards.size == 1) cards.firstOrNull() else null

        qsTile?.apply {
            state = if (activeCard != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = getString(R.string.uidemu_title)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = activeCard?.name
                    ?: defaultCard?.name
                    ?: getString(R.string.uidemu_no_active_card)
            }
            icon = Icon.createWithResource(this@UidEmulatorTileService, R.drawable.ic_nfc_contactless)
            updateTile()
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        fun requestTileUpdate(context: Context) {
            requestListeningState(
                context,
                ComponentName(context, UidEmulatorTileService::class.java),
            )
        }
    }
}
