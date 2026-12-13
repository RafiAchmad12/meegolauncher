package com.meego.launcher.ui.home

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.meego.launcher.MeeGoApplication
import com.meego.launcher.data.AppRepository
import com.meego.launcher.data.SystemController
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.engine.IntentLauncher
import com.meego.launcher.engine.ShizukuBridge
import com.meego.launcher.service.MeeGoNotificationListener
import com.meego.launcher.service.MeeGoSystemOverlayService
import com.meego.launcher.ui.settings.MeeGoPreferences
import com.meego.launcher.ui.theme.MeeGoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    companion object {
        private val _isForeground = MutableStateFlow(false)
        val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

        @Volatile
        private var lastPausedElapsedMs: Long = 0L

        fun wasRecentlyForeground(windowMs: Long = 2500L): Boolean =
            _isForeground.value || (lastPausedElapsedMs > 0L && (SystemClock.elapsedRealtime() - lastPausedElapsedMs) <= windowMs)
    }

    private lateinit var appRepository: AppRepository
    private lateinit var iconEngine: IconPackEngine
    private lateinit var systemController: SystemController

    private var requestedPane by mutableIntStateOf(1)
    private var homeIntentGeneration by mutableIntStateOf(0)
    private var notificationAccessEnabled by mutableStateOf(false)
    private var accessibilityOverlayEnabled by mutableStateOf(false)
    private var usageAccessGranted by mutableStateOf(false)
    private var writeSettingsGranted by mutableStateOf(false)
    private var lockOnWakeEnabled by mutableStateOf(false)

    private val gestureExclusionLayoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
        applyCarouselGestureExclusion(v)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK),
        )
        window.decorView.filterTouchesWhenObscured = true
        hideSystemBars()
        window.decorView.addOnLayoutChangeListener(gestureExclusionLayoutListener)
        window.decorView.post { applyCarouselGestureExclusion(window.decorView) }

        val app = MeeGoApplication.instance
        appRepository = app.appRepository
        iconEngine = app.iconEngine
        systemController = app.systemController
        requestedPane = intent?.getIntExtra("open_pane", 1) ?: 1

        setContent {
            MeeGoTheme {
                MeeGoHomeScreen(
                    initialPane = requestedPane,
                    homeIntentGeneration = homeIntentGeneration,
                    appRepository = appRepository,
                    iconEngine = iconEngine,
                    systemController = systemController,
                    notificationAccessEnabled = notificationAccessEnabled,
                    accessibilityOverlayEnabled = accessibilityOverlayEnabled,
                    usageAccessGranted = usageAccessGranted,
                    writeSettingsGranted = writeSettingsGranted,
                    lockScreenOnWakeEnabled = lockOnWakeEnabled,
                    onToggleLockScreenOnWake = { enabled ->
                        MeeGoPreferences.setLockOnWakeEnabled(this, enabled)
                        lockOnWakeEnabled = enabled
                    },
                    onToggleBankingSafeMode = {
                        if (accessibilityOverlayEnabled || MeeGoSystemOverlayService.isServiceActive.value) {
                            MeeGoSystemOverlayService.enterBankingSafeMode(this)
                            accessibilityOverlayEnabled = false
                            refreshSystemIntegrationFlagsAsync()
                        } else {
                            IntentLauncher.startActivitySafely(
                                this,
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                            )
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedPane = intent.getIntExtra("open_pane", 1)
        homeIntentGeneration++
    }

    override fun onResume() {
        super.onResume()
        _isForeground.value = true
        hideSystemBars()
        refreshSystemIntegrationFlagsAsync()
        systemController.refreshSnapshotAsync()
        appRepository.refreshOpenTasks()
    }

    override fun onPause() {
        lastPausedElapsedMs = SystemClock.elapsedRealtime()
        _isForeground.value = false
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        window.decorView.removeOnLayoutChangeListener(gestureExclusionLayoutListener)
        super.onDestroy()
    }

    /**
     * Keep One UI system bars hidden across all launcher states; MainActivity renders its own
     * pinned MeeGo Status Bar and in-tree Status Menu natively inside the Compose hierarchy.
     */
    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }

    /**
     * Exclude a 200dp middle vertical band on left and right edges so One UI's edge-back gesture
     * never hijacks 3-pane carousel swipes, while keeping the bottom edge clear for One UI Home swipe.
     */
    private fun applyCarouselGestureExclusion(decor: View) {
        val w = decor.width
        val h = decor.height
        if (w <= 0 || h <= 0) return
        val density = resources.displayMetrics.density
        val edgeWidth = (36 * density).toInt()
        val bandHeight = (200 * density).toInt().coerceAtMost(h)
        val top = ((h - bandHeight) / 2).coerceAtLeast(0)
        val bottom = (top + bandHeight).coerceAtMost(h)
        ViewCompat.setSystemGestureExclusionRects(
            decor,
            listOf(
                Rect(0, top, edgeWidth, bottom),
                Rect(w - edgeWidth, top, w, bottom),
            ),
        )
    }

    private fun refreshSystemIntegrationFlagsAsync() {
        lifecycleScope.launch(Dispatchers.IO) {
            val enabledNotifs = runCatching {
                Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            }.getOrNull().orEmpty()
            val notifComponent = ComponentName(this@MainActivity, MeeGoNotificationListener::class.java).flattenToString()
            val notifOk = enabledNotifs.contains(notifComponent)

            val enabledA11y = runCatching {
                Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            }.getOrNull().orEmpty()
            val a11yComponent = ComponentName(this@MainActivity, MeeGoSystemOverlayService::class.java).flattenToString()
            val a11yOk = enabledA11y.contains(a11yComponent) || MeeGoSystemOverlayService.isServiceActive.value

            val usageOk = runCatching {
                val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
                @Suppress("DEPRECATION")
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    packageName,
                ) == AppOpsManager.MODE_ALLOWED
            }.getOrDefault(false)

            val writeOk = runCatching { Settings.System.canWrite(this@MainActivity) }.getOrDefault(false)
            val lockWake = MeeGoPreferences.isLockOnWakeEnabled(this@MainActivity)
            ShizukuBridge.refreshStatus()

            withContext(Dispatchers.Main.immediate) {
                notificationAccessEnabled = notifOk
                accessibilityOverlayEnabled = a11yOk
                usageAccessGranted = usageOk
                writeSettingsGranted = writeOk
                lockOnWakeEnabled = lockWake
            }
        }
    }
}
