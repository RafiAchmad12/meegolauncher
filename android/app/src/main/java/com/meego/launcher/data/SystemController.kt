package com.meego.launcher.data

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Stable
import androidx.core.content.ContextCompat
import com.meego.launcher.domain.model.QuickSettingsState
import com.meego.launcher.domain.model.RingerModeState
import com.meego.launcher.domain.model.SystemStatusState
import com.meego.launcher.engine.IntentLauncher
import com.meego.launcher.engine.ShizukuBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Event-driven system telemetry & quick-settings controller.
 * Eliminates all background polling loops via ACTION_TIME_TICK, ACTION_BATTERY_CHANGED,
 * ConnectivityManager.NetworkCallback, AudioManager/Bluetooth broadcasts, and brightness ContentObserver.
 */
@Stable
class SystemController(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val wifiManager =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val _statusState = MutableStateFlow(buildInitialTimeState())
    val statusState: StateFlow<SystemStatusState> = _statusState.asStateFlow()

    @Volatile
    private var observing = false

    private val systemBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_TIME_TICK,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_DATE_CHANGED,
                -> updateTimeFields(incrementTick = intent.action == Intent.ACTION_TIME_TICK)

                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 100
                    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL
                    _statusState.update { it.copy(batteryPct = pct, isCharging = charging) }
                }

                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    val ringer = readRingerMode()
                    _statusState.update { it.copy(quickState = it.quickState.copy(ringer = ringer)) }
                }

                "android.media.VOLUME_CHANGED_ACTION" -> {
                    val vol = readMediaVolumePercent()
                    _statusState.update { it.copy(volumePercent = vol) }
                }

                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val btState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    val enabled = btState == BluetoothAdapter.STATE_ON
                    _statusState.update { it.copy(quickState = it.quickState.copy(bluetoothEnabled = enabled)) }
                }
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshNetworkAsync()
        override fun onLost(network: Network) = refreshNetworkAsync()
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val wifi = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val mobile = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            val ssid = if (wifi) readWifiSsid() else null
            _statusState.update {
                it.copy(
                    quickState = it.quickState.copy(
                        wifiEnabled = wifi,
                        wifiSsid = ssid,
                        mobileDataActive = mobile,
                    ),
                )
            }
        }
    }

    private val brightnessObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            val pct = readBrightnessPercent()
            _statusState.update { it.copy(quickState = it.quickState.copy(brightnessPercent = pct)) }
        }
    }

    fun startObserving() {
        if (observing) return
        observing = true

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                systemBroadcastReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        }
        runCatching {
            appContext.contentResolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                false,
                brightnessObserver,
            )
        }
        refreshSnapshotAsync()
    }

    fun stopObserving() {
        if (!observing) return
        observing = false
        runCatching { appContext.unregisterReceiver(systemBroadcastReceiver) }
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        runCatching { appContext.contentResolver.unregisterContentObserver(brightnessObserver) }
    }

    fun refreshSnapshotAsync() {
        scope.launch(Dispatchers.IO) {
            val now = Date()
            val (pct, charging) = readBatteryStatus()
            val qs = readCurrentState()
            val vol = readMediaVolumePercent()
            val clockFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
            val dayFmt = SimpleDateFormat("EEEE", Locale.getDefault())
            val fullDateFmt = SimpleDateFormat("d MMMM yyyy", Locale.getDefault())
            val lockDateFmt = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault())
            _statusState.update { current ->
                current.copy(
                    clockText = clockFmt.format(now),
                    dayHeaderText = dayFmt.format(now),
                    fullDateText = fullDateFmt.format(now),
                    lockDateText = lockDateFmt.format(now),
                    batteryPct = pct,
                    isCharging = charging,
                    quickState = qs,
                    volumePercent = vol,
                )
            }
        }
    }

    private fun refreshNetworkAsync() {
        scope.launch(Dispatchers.IO) {
            val activeNet = runCatching { connectivityManager?.activeNetwork }.getOrNull()
            val caps = runCatching { connectivityManager?.getNetworkCapabilities(activeNet) }.getOrNull()
            val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val mobile = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            val ssid = if (wifi) readWifiSsid() else null
            _statusState.update {
                it.copy(
                    quickState = it.quickState.copy(
                        wifiEnabled = wifi,
                        wifiSsid = ssid,
                        mobileDataActive = mobile,
                    ),
                )
            }
        }
    }

    private fun buildInitialTimeState(): SystemStatusState {
        val now = Date()
        return SystemStatusState(
            clockText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now),
            dayHeaderText = SimpleDateFormat("EEEE", Locale.getDefault()).format(now),
            fullDateText = SimpleDateFormat("d MMMM yyyy", Locale.getDefault()).format(now),
            lockDateText = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(now),
        )
    }

    private fun updateTimeFields(incrementTick: Boolean) {
        val now = Date()
        val clock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        val day = SimpleDateFormat("EEEE", Locale.getDefault()).format(now)
        val fullDate = SimpleDateFormat("d MMMM yyyy", Locale.getDefault()).format(now)
        val lockDate = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(now)
        _statusState.update {
            it.copy(
                clockText = clock,
                dayHeaderText = day,
                fullDateText = fullDate,
                lockDateText = lockDate,
                minuteTick = if (incrementTick) it.minuteTick + 1 else it.minuteTick,
            )
        }
    }

    private fun readRingerMode(): RingerModeState {
        val mode = runCatching { audioManager?.ringerMode }.getOrNull() ?: AudioManager.RINGER_MODE_NORMAL
        return when (mode) {
            AudioManager.RINGER_MODE_NORMAL -> RingerModeState.GENERAL
            AudioManager.RINGER_MODE_SILENT -> RingerModeState.SILENT
            else -> RingerModeState.BEEP
        }
    }

    private fun readBrightnessPercent(): Int {
        val sysBrightness = runCatching {
            Settings.System.getInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(180)
        return ((sysBrightness / 255f) * 100f).toInt().coerceIn(5, 100)
    }

    fun readCurrentState(): QuickSettingsState {
        val ringer = readRingerMode()
        val activeNet = runCatching { connectivityManager?.activeNetwork }.getOrNull()
        val caps = runCatching { connectivityManager?.getNetworkCapabilities(activeNet) }.getOrNull()
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val mobile = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val bt = runCatching { bluetoothManager?.adapter?.isEnabled == true }.getOrDefault(false)
        val brightnessPct = readBrightnessPercent()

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
        val batteryIntent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 100
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    private fun readWifiSsid(): String? {
        @Suppress("DEPRECATION")
        return runCatching { wifiManager?.connectionInfo?.ssid }.getOrNull()
            ?.removeSurrounding("\"")
            ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
    }

    fun readMediaVolumePercent(): Int {
        val am = audioManager ?: return 60
        return runCatching {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            ((cur.toFloat() / max.toFloat()) * 100f).toInt().coerceIn(0, 100)
        }.getOrDefault(60)
    }

    fun setMediaVolumePercent(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        _statusState.update { it.copy(volumePercent = clamped) }
        val am = audioManager ?: return
        runCatching {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = ((clamped / 100f) * max).toInt().coerceIn(0, max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
    }

    fun setRingerMode(target: RingerModeState): RingerModeState {
        val am = audioManager ?: return target
        val androidMode = when (target) {
            RingerModeState.GENERAL -> AudioManager.RINGER_MODE_NORMAL
            RingerModeState.SILENT -> AudioManager.RINGER_MODE_SILENT
            RingerModeState.BEEP -> AudioManager.RINGER_MODE_VIBRATE
        }
        val ok = runCatching {
            am.ringerMode = androidMode
            true
        }.getOrDefault(false)

        if (!ok && target == RingerModeState.SILENT) {
            runCatching { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE }
        }

        val actual = readRingerMode()
        _statusState.update { it.copy(quickState = it.quickState.copy(ringer = actual)) }
        return actual
    }

    fun setBrightnessPercent(percent: Int) {
        val clamped = percent.coerceIn(5, 100)
        if (!Settings.System.canWrite(appContext)) {
            IntentLauncher.startActivitySafely(
                appContext,
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = Uri.fromParts("package", appContext.packageName, null)
                },
            )
            return
        }
        _statusState.update { it.copy(quickState = it.quickState.copy(brightnessPercent = clamped)) }
        val value = ((clamped / 100f) * 255f).toInt().coerceIn(5, 255)
        runCatching {
            Settings.System.putInt(
                appContext.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
            Settings.System.putInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
        }
    }

    fun toggleWifiOrOpenPanel(currentlyEnabled: Boolean): Boolean {
        if (ShizukuBridge.setWifiEnabled(!currentlyEnabled)) return true
        IntentLauncher.startActivitySafely(appContext, Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
        return false
    }

    fun toggleMobileDataOrOpenSettings(currentlyEnabled: Boolean): Boolean {
        if (ShizukuBridge.setMobileDataEnabled(!currentlyEnabled)) return true
        IntentLauncher.startActivitySafely(appContext, Intent(Settings.ACTION_DATA_ROAMING_SETTINGS))
        return false
    }

    fun toggleBluetoothOrOpenSettings(currentlyEnabled: Boolean): Boolean {
        if (ShizukuBridge.setBluetoothEnabled(!currentlyEnabled)) return true
        IntentLauncher.startActivitySafely(appContext, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        return false
    }
}
