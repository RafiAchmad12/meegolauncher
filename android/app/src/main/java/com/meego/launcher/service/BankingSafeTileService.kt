package com.meego.launcher.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Two-way Quick Settings Tile for Banking Safe Mode <-> Full MeeGo Mode:
 * - When Accessibility is active: taps immediately call AccessibilityService.disableSelf()
 *   and clear snapshots so banking/payment apps pass RASP checks instantaneously.
 * - When Banking Safe Mode is active: taps open Accessibility Settings to re-enable Full MeeGo Mode.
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

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        if (MeeGoSystemOverlayService.isServiceActive.value) {
            MeeGoSystemOverlayService.enterBankingSafeMode(applicationContext)
            syncTileUi()
        } else {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE,
                )
                runCatching { startActivityAndCollapse(pi) }
            } else {
                @Suppress("DEPRECATION")
                runCatching { startActivityAndCollapse(intent) }
            }
        }
    }

    private fun syncTileUi() {
        val tile = qsTile ?: return
        val a11yRunning = MeeGoSystemOverlayService.isServiceActive.value
        tile.state = if (a11yRunning) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.label = "Banking Safe"
        tile.subtitle = if (a11yRunning) "Tap for Safe Mode" else "Safe · Tap for MeeGo"
        runCatching { tile.updateTile() }
    }
}
