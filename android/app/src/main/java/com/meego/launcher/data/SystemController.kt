package com.meego.launcher.data

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.provider.Settings
import com.meego.launcher.domain.model.QuickSettingsState
import com.meego.launcher.domain.model.RingerModeState
import com.meego.launcher.engine.ShizukuBridge

class SystemController(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    fun readCurrentState(): QuickSettingsState {
        val ringer = when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> RingerModeState.GENERAL
            AudioManager.RINGER_MODE_SILENT -> RingerModeState.SILENT
            else -> RingerModeState.BEEP
        }

        val activeNet = connectivityManager.activeNetwork
        val caps = connectivityManager.getNetworkCapabilities(activeNet)
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val mobile = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val bt = runCatching { bluetoothManager?.adapter?.isEnabled == true }.getOrDefault(false)

        val sysBrightness = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(180)
        val brightnessPct = ((sysBrightness / 255f) * 100f).toInt().coerceIn(5, 100)

        return QuickSettingsState(
            ringer = ringer,
            wifiEnabled = wifi,
            wifiSsid = if (wifi) readWifiSsid() else null,
            mobileDataActive = mobile,
            bluetoothEnabled = bt,
            brightnessPercent = brightnessPct,
        )
    }

    fun readBatteryStatus(): Pair<Int, Boolean> {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 100
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    fun readBatteryPercent(): Int = readBatteryStatus().first

    private fun readWifiSsid(): String? {
        @Suppress("DEPRECATION")
        return runCatching { wifiManager?.connectionInfo?.ssid }.getOrNull()
            ?.removeSurrounding("\"")
            ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
    }

    fun readMediaVolumePercent(): Int {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((cur.toFloat() / max.toFloat()) * 100f).toInt().coerceIn(0, 100)
    }

    fun setMediaVolumePercent(percent: Int) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt().coerceIn(0, max)
        runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
    }

    fun setRingerMode(target: RingerModeState): RingerModeState {
        val androidMode = when (target) {
            RingerModeState.GENERAL -> AudioManager.RINGER_MODE_NORMAL
            RingerModeState.SILENT -> AudioManager.RINGER_MODE_SILENT
            RingerModeState.BEEP -> AudioManager.RINGER_MODE_VIBRATE
        }
        val ok = runCatching {
            audioManager.ringerMode = androidMode
            true
        }.getOrDefault(false)

        if (!ok && target == RingerModeState.SILENT) {
            // Fallback to vibrate if Android DND policy blocks RINGER_MODE_SILENT
            runCatching { audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE }
        }

        return when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> RingerModeState.GENERAL
            AudioManager.RINGER_MODE_SILENT -> RingerModeState.SILENT
            else -> RingerModeState.BEEP
        }
    }

    fun setBrightnessPercent(percent: Int) {
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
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

    fun toggleWifiOrOpenPanel(currentlyEnabled: Boolean): Boolean {
        if (ShizukuBridge.setWifiEnabled(!currentlyEnabled)) return true
        openWifiPanel()
        return false
    }

    fun toggleMobileDataOrOpenSettings(currentlyEnabled: Boolean): Boolean {
        if (ShizukuBridge.setMobileDataEnabled(!currentlyEnabled)) return true
        openMobileDataSettings()
        return false
    }

    fun toggleBluetoothOrOpenSettings(currentlyEnabled: Boolean): Boolean {
        if (ShizukuBridge.setBluetoothEnabled(!currentlyEnabled)) return true
        openBluetoothSettings()
        return false
    }

    fun openWifiPanel() {
        val intent = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openMobileDataSettings() {
        val intent = Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).apply {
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
