package com.meego.launcher.data

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.provider.Settings
import com.meego.launcher.domain.model.QuickSettingsState
import com.meego.launcher.domain.model.RingerModeState

class SystemController(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private var torchEnabled = false

    fun readCurrentState(): QuickSettingsState {
        val ringer = if (audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            RingerModeState.RING
        } else {
            RingerModeState.SILENT
        }

        val activeNet = connectivityManager.activeNetwork
        val caps = connectivityManager.getNetworkCapabilities(activeNet)
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val bt = runCatching { bluetoothManager?.adapter?.isEnabled == true }.getOrDefault(false)

        val sysBrightness = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(180)
        val brightnessPct = ((sysBrightness / 255f) * 100f).toInt().coerceIn(10, 100)

        return QuickSettingsState(
            ringer = ringer,
            wifiEnabled = wifi,
            bluetoothEnabled = bt,
            flashlightEnabled = torchEnabled,
            brightnessPercent = brightnessPct,
        )
    }

    fun readBatteryPercent(): Int {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 100
    }

    fun toggleRinger(): RingerModeState {
        val next = if (audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            runCatching { audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE }
            RingerModeState.SILENT
        } else {
            runCatching { audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL }
            RingerModeState.RING
        }
        return next
    }

    fun toggleTorch(): Boolean {
        val backFlashId = runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull() ?: return false

        val next = !torchEnabled
        val ok = runCatching {
            cameraManager.setTorchMode(backFlashId, next)
            true
        }.getOrDefault(false)

        if (ok) torchEnabled = next
        return torchEnabled
    }

    fun setBrightnessPercent(percent: Int) {
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = android.net.Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            return
        }
        val value = ((percent.coerceIn(5, 100) / 100f) * 255f).toInt().coerceIn(5, 255)
        runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
        }
    }

    fun openWifiPanel() {
        val intent = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openBluetoothSettings() {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
