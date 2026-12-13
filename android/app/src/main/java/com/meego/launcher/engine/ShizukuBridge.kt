package com.meego.launcher.engine

import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

enum class ShizukuStatus {
    UNAVAILABLE,
    PERMISSION_REQUIRED,
    AUTHORIZED,
}

/**
 * Optional Knox-safe UID 2000 Shizuku bridge for silent Wi-Fi / Mobile Data / Bluetooth
 * toggles and real `am force-stop` task closing. Gracefully falls back when Shizuku is absent.
 */
object ShizukuBridge {
    private const val REQUEST_CODE = 1090

    private val _status = MutableStateFlow(ShizukuStatus.UNAVAILABLE)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile
    private var initialized = false

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        _status.value = ShizukuStatus.UNAVAILABLE
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE) {
                _status.value = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    ShizukuStatus.AUTHORIZED
                } else {
                    ShizukuStatus.PERMISSION_REQUIRED
                }
            }
        }

    fun init() {
        if (initialized) {
            refreshStatus()
            return
        }
        initialized = true
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refreshStatus()
    }

    fun refreshStatus(): ShizukuStatus {
        val next = runCatching {
            when {
                !Shizuku.pingBinder() -> ShizukuStatus.UNAVAILABLE
                Shizuku.isPreV11() -> ShizukuStatus.UNAVAILABLE
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuStatus.AUTHORIZED
                else -> ShizukuStatus.PERMISSION_REQUIRED
            }
        }.getOrDefault(ShizukuStatus.UNAVAILABLE)
        _status.value = next
        return next
    }

    fun isAuthorized(): Boolean = refreshStatus() == ShizukuStatus.AUTHORIZED

    fun requestPermission() {
        runCatching {
            if (Shizuku.pingBinder() && !Shizuku.isPreV11()) {
                Shizuku.requestPermission(REQUEST_CODE)
            }
        }
    }

    private val newProcessMethod by lazy {
        runCatching {
            Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    fun execShell(vararg command: String): Boolean {
        if (!isAuthorized()) return false
        val method = newProcessMethod ?: return false
        return runCatching {
            val process = method.invoke(null, command, null, null) as? Process ?: return false
            val exitCode = process.waitFor()
            process.destroy()
            exitCode == 0
        }.getOrDefault(false)
    }

    fun setWifiEnabled(enable: Boolean): Boolean =
        execShell("svc", "wifi", if (enable) "enable" else "disable")

    fun setMobileDataEnabled(enable: Boolean): Boolean =
        execShell("svc", "data", if (enable) "enable" else "disable")

    fun setBluetoothEnabled(enable: Boolean): Boolean =
        execShell("svc", "bluetooth", if (enable) "enable" else "disable")

    fun forceStopPackage(packageName: String): Boolean =
        execShell("am", "force-stop", packageName)
}
