package com.meego.launcher.service

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * One-tap Quick Settings Tile for Banking Safe Mode.
 * Invokes AccessibilityService.disableSelf() programmatically and tears down any optional
 * overlay window so banking and e-wallet RASP checks pass immediately without opening Settings.
 */
class BankingSafeTileService : TileService() {

    companion object {
        fun requestTileSync(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, BankingSafeTileService::class.java),
                )
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        MeeGoSystemOverlayService.enterBankingSafeMode(applicationContext)
        syncTileUi()
    }

    private fun syncTileUi() {
        val tile = qsTile ?: return
        val a11yRunning = MeeGoSystemOverlayService.isServiceActive.value
        tile.state = if (a11yRunning) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.label = "Banking Safe"
        tile.subtitle = if (a11yRunning) "Tap to disable A11y" else "Zero-A11y active"
        runCatching { tile.updateTile() }
    }
}
