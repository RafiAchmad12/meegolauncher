package com.meego.launcher.ui.lock

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.meego.launcher.data.AppRepository
import com.meego.launcher.data.SystemController
import com.meego.launcher.domain.model.MeeGoAppItem
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.service.MeeGoNotificationListener
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.home.MainActivity
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTheme
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot

/**
 * Nokia N9 MeeGo 1.2 Harmattan Glance & Swipe Lock Screen.
 * - Double-tap anywhere to switch between dimmed Glance and Active Lock Screen.
 * - Swipe from any edge to unlock.
 * - Tap notifications or bottom 4 quick-launch squircles to jump straight into apps.
 */
class MeeGoLockActivity : ComponentActivity() {

    private lateinit var appRepository: AppRepository
    private lateinit var iconEngine: IconPackEngine
    private lateinit var systemController: SystemController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.navigationBars())
        controller.isAppearanceLightStatusBars = false

        appRepository = AppRepository(applicationContext, lifecycleScope)
        iconEngine = IconPackEngine(applicationContext)
        systemController = SystemController(applicationContext)

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = Unit
            },
        )

        setContent {
            MeeGoTheme {
                MeeGoLockScreen(
                    appRepository = appRepository,
                    iconEngine = iconEngine,
                    systemController = systemController,
                    onUnlockToHome = { targetPane ->
                        unlockAndRun {
                            startActivity(
                                Intent(this, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    putExtra("open_pane", targetPane)
                                },
                            )
                            finish()
                        }
                    },
                    onLaunchShortcut = { app ->
                        unlockAndRun {
                            appRepository.launchApp(app)
                            finish()
                        }
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        appRepository.dispose()
    }

    private fun unlockAndRun(action: () -> Unit) {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km != null && km.isKeyguardLocked) {
            km.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        action()
                    }

                    override fun onDismissCancelled() {
                        // Keep lock screen visible if user cancelled biometric/PIN
                    }
                },
            )
        } else {
            action()
        }
    }
}

@Composable
private fun MeeGoLockScreen(
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    systemController: SystemController,
    onUnlockToHome: (Int) -> Unit,
    onLaunchShortcut: (MeeGoAppItem) -> Unit,
) {
    var glanceOnly by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var now by remember { mutableStateOf(Date()) }
    var batteryPct by remember { mutableIntStateOf(100) }

    val apps by appRepository.apps.collectAsState()
    val notifications by MeeGoNotificationListener.notifications.collectAsState()

    val clockFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEEE, d MMM", Locale.getDefault()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            batteryPct = systemController.readBatteryPercent()
            delay(15_000L)
        }
    }

    // Resolve up to 4 iconic N9 quick-launch apps (Phone, Messages, Browser, Camera)
    val shortcuts = remember(apps) {
        val keywords = listOf(
            listOf("dialer", "phone", "contacts"),
            listOf("messaging", "messages", "whatsapp", "telegram"),
            listOf("browser", "chrome", "firefox", "internet"),
            listOf("camera"),
        )
        val picked = mutableListOf<MeeGoAppItem>()
        for (group in keywords) {
            val match = apps.firstOrNull { app ->
                val l = app.label.lowercase()
                val p = app.packageName.lowercase()
                group.any { k -> l.contains(k) || p.contains(k) } && picked.none { it.id == app.id }
            }
            if (match != null) picked.add(match)
        }
        if (picked.size < 4) {
            for (fallback in apps) {
                if (picked.size >= 4) break
                if (picked.none { it.id == fallback.id }) picked.add(fallback)
            }
        }
        picked
    }

    val distance = hypot(dragX.toDouble(), dragY.toDouble()).toFloat()
    val unlockAlpha = (1f - (distance / 420f)).coerceIn(0.25f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.BackgroundPrimary)
            .graphicsLayer {
                translationX = dragX
                translationY = dragY
                alpha = unlockAlpha
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { glanceOnly = !glanceOnly },
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        if (hypot(dragX.toDouble(), dragY.toDouble()) > 170.0) {
                            onUnlockToHome(1)
                        } else {
                            dragX = 0f
                            dragY = 0f
                        }
                    },
                    onDragCancel = {
                        dragX = 0f
                        dragY = 0f
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragX += amount.x
                        dragY += amount.y
                    },
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 28.dp),
    ) {
        // Top Clock + Date + Glance Battery
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 28.dp),
        ) {
            BasicText(
                text = clockFormat.format(now),
                style = MeeGoTypography.ClockGlance.copy(
                    color = if (glanceOnly) Color(0xFFBDBDBD) else MeeGoColors.TextPrimary,
                ),
            )
            Spacer(modifier = Modifier.height(6.dp))
            BasicText(
                text = dateFormat.format(now),
                style = MeeGoTypography.PaneTitle.copy(
                    fontSize = 18.sp,
                    color = if (glanceOnly) Color(0xFF757575) else MeeGoColors.TextSecondary,
                ),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            if (notifications.isNotEmpty()) MeeGoColors.AccentBlue else Color(0xFF333333),
                        ),
                )
                BasicText(
                    text = "Battery $batteryPct% · ${notifications.size} events",
                    style = MeeGoTypography.CardBody,
                )
            }
        }

        // Active Lock Screen: Live Notification Pills + 4 Squircle Shortcuts Dock
        AnimatedVisibility(
            visible = !glanceOnly,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (notifications.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        notifications.take(2).forEach { notif ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MeeGoColors.SurfaceCard)
                                    .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(14.dp))
                                    .clickable { onUnlockToHome(0) }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    BasicText(
                                        text = notif.title,
                                        style = MeeGoTypography.CardTitle.copy(fontSize = 13.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    BasicText(
                                        text = notif.body,
                                        style = MeeGoTypography.CardBody,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                BasicText(notif.timeLabel, style = MeeGoTypography.CardBody)
                            }
                        }
                    }
                }

                // 4 Quick-Launch Shortcuts Dock
                if (shortcuts.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF0E0E0E))
                            .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(18.dp))
                            .padding(vertical = 12.dp, horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        shortcuts.forEach { app ->
                            val info = remember(app.id) { appRepository.getActivityInfo(app.id) }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onLaunchShortcut(app) }
                                    .padding(4.dp),
                            ) {
                                SquircleAppIcon(
                                    activityInfo = info,
                                    versionCode = app.versionCode,
                                    iconEngine = iconEngine,
                                    size = 44.dp,
                                )
                            }
                        }
                    }
                }

                BasicText(
                    text = "Swipe any edge to unlock · Double-tap for Glance",
                    style = MeeGoTypography.CardBody.copy(color = Color(0xFF555555)),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}
