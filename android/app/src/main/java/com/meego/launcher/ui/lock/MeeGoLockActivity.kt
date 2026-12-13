package com.meego.launcher.ui.lock

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.meego.launcher.data.AppRepository
import com.meego.launcher.data.SystemController
import com.meego.launcher.domain.model.MeeGoAppItem
import com.meego.launcher.domain.model.MeeGoNotificationItem
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.service.MeeGoNotificationListener
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.components.SquircleShape
import com.meego.launcher.ui.home.MainActivity
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoMotion
import com.meego.launcher.ui.theme.MeeGoTheme
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Authentic Nokia N950 / N9 MeeGo 1.2 Harmattan Bokeh Lock Screen & AMOLED Glance (Walkthrough 00:40–01:25).
 * - Active Lock Screen: Dark cyan Harmattan bokeh wallpaper + 60.sp Light tnum clock + date.
 * - Direct Swipe-from-Notification Bar: Swipe sideways from bottom bar to unlock straight into that app.
 * - Swipe-Up-and-Hold (~25%): Peels up bottom of lock sheet to reveal 4 quick-launch squircles underneath.
 * - Double-Tap: Toggles Standby AMOLED Glance (#000000 + dim #B3FFFFFF clock + minute burn-in pixel shift).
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
        controller.hide(WindowInsetsCompat.Type.systemBars())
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
                HarmattanBokehLockScreen(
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
                    onUnlockToNotification = { notif ->
                        unlockAndRun {
                            val opened = runCatching {
                                notif.contentIntent?.send()
                                notif.contentIntent != null
                            }.getOrDefault(false)
                            if (!opened) {
                                startActivity(
                                    Intent(this, MainActivity::class.java).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                        putExtra("open_pane", 0)
                                    },
                                )
                            }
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
                    override fun onDismissSucceeded() = action()
                    override fun onDismissCancelled() = Unit
                },
            )
        } else {
            action()
        }
    }
}

@Composable
private fun HarmattanBokehLockScreen(
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    systemController: SystemController,
    onUnlockToHome: (Int) -> Unit,
    onUnlockToNotification: (MeeGoNotificationItem) -> Unit,
    onLaunchShortcut: (MeeGoAppItem) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val unlockThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }
    val peekShelfHeightPx = remember(density) { with(density) { 108.dp.toPx() } }
    val peekMinDragPx = remember(density) { with(density) { 44.dp.toPx() } }
    val fullUpUnlockPx = remember(density) { with(density) { 175.dp.toPx() } }

    var glanceOnly by remember { mutableStateOf(false) }
    var shortcutsRevealed by remember { mutableStateOf(false) }
    val sheetX = remember { Animatable(0f) }
    val sheetY = remember { Animatable(0f) }

    var now by remember { mutableStateOf(Date()) }
    var batteryPct by remember { mutableIntStateOf(100) }
    var minuteTick by remember { mutableIntStateOf(0) }

    val apps by appRepository.apps.collectAsState()
    val allNotifications by MeeGoNotificationListener.notifications.collectAsState()
    val unreadNotifs = remember(allNotifications) { allNotifications.filter { !it.isOngoing } }

    val clockFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            batteryPct = systemController.readBatteryPercent()
            minuteTick++
            delay(60_000L)
        }
    }

    val burnInOffsetX = if (glanceOnly) ((minuteTick % 5) - 2) * 3 else 0
    val burnInOffsetY = if (glanceOnly) (((minuteTick / 5) % 5) - 2) * 3 else 0

    // Resolve 4 iconic N9 shortcuts (Phone, Camera, Browser, Messages) for the hidden bottom shelf
    val shortcuts = remember(apps) {
        val keywords = listOf(
            listOf("dialer", "phone", "contacts"),
            listOf("camera"),
            listOf("browser", "chrome", "firefox", "internet"),
            listOf("messaging", "messages", "whatsapp", "telegram"),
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.CanvasPureBlack),
    ) {
        // Underlying Bottom Shelf: 4 N9 Quick-Launch Squircles revealed on swipe-up-and-hold (01:12–01:21)
        if (!glanceOnly && shortcuts.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(104.dp)
                    .background(MeeGoColors.CanvasPureBlack)
                    .padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                shortcuts.forEach { app ->
                    val info = remember(app.id) { appRepository.getActivityInfo(app.id) }
                    Box(
                        modifier = Modifier
                            .clip(SquircleShape)
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onLaunchShortcut(app)
                            }
                            .padding(4.dp),
                    ) {
                        SquircleAppIcon(
                            activityInfo = info,
                            versionCode = app.versionCode,
                            iconEngine = iconEngine,
                            precomputedKey = app.iconCacheKey,
                            size = 54.dp,
                        )
                    }
                }
            }
        }

        // Rigid Lock Screen Glass Sheet (peels sideways to unlock, or peels up 25% to reveal shortcuts)
        val sheetAlpha = (1f - (abs(sheetX.value) / (unlockThresholdPx * 3f))).coerceIn(0.3f, 1f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = sheetX.value
                    translationY = sheetY.value
                    alpha = sheetAlpha
                }
                .pointerInput(glanceOnly, shortcutsRevealed) {
                    detectTapGestures(
                        onTap = {
                            if (shortcutsRevealed) {
                                shortcutsRevealed = false
                                scope.launch { sheetY.animateTo(0f, MeeGoMotion.harmattanSpring()) }
                            }
                        },
                        onDoubleTap = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            shortcutsRevealed = false
                            scope.launch { sheetY.animateTo(0f, MeeGoMotion.harmattanSpring()) }
                            glanceOnly = !glanceOnly
                        },
                    )
                }
                .pointerInput(glanceOnly, unlockThresholdPx) {
                    detectDragGestures(
                        onDragEnd = {
                            val dx = sheetX.value
                            val dy = sheetY.value
                            scope.launch {
                                when {
                                    // Horizontal peel unlock (00:50–00:53)
                                    abs(dx) > unlockThresholdPx -> {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        sheetX.animateTo(
                                            if (dx >= 0) 950f else -950f,
                                            tween(200, easing = FastOutSlowInEasing),
                                        )
                                        onUnlockToHome(1)
                                    }

                                    // Full upward swipe unlock
                                    dy < -fullUpUnlockPx -> {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        sheetY.animateTo(
                                            -1600f,
                                            tween(200, easing = FastOutSlowInEasing),
                                        )
                                        onUnlockToHome(1)
                                    }

                                    // Swipe-up-and-hold (~25%) reveals 4 shortcut icons underneath (01:12–01:18)
                                    !glanceOnly && dy < -peekMinDragPx -> {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        shortcutsRevealed = true
                                        launch { sheetX.animateTo(0f, MeeGoMotion.harmattanSpring()) }
                                        sheetY.animateTo(-peekShelfHeightPx, MeeGoMotion.harmattanSpring())
                                    }

                                    else -> {
                                        shortcutsRevealed = false
                                        launch { sheetX.animateTo(0f, MeeGoMotion.harmattanSpring()) }
                                        sheetY.animateTo(0f, MeeGoMotion.harmattanSpring())
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                launch { sheetX.animateTo(0f, MeeGoMotion.harmattanSpring()) }
                                sheetY.animateTo(
                                    if (shortcutsRevealed) -peekShelfHeightPx else 0f,
                                    MeeGoMotion.harmattanSpring(),
                                )
                            }
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            scope.launch {
                                if (abs(amount.x) > abs(amount.y) && !shortcutsRevealed && abs(sheetY.value) < 20f) {
                                    sheetX.snapTo(sheetX.value + amount.x)
                                } else {
                                    val nextY = (sheetY.value + amount.y).coerceAtMost(0f)
                                    sheetY.snapTo(nextY)
                                }
                            }
                        },
                    )
                },
        ) {
            // Background: Atmospheric N9 Cyan Bokeh Wallpaper vs. Pitch-Black AMOLED Glance
            if (glanceOnly) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MeeGoColors.CanvasPureBlack),
                )
            } else {
                HarmattanBokehBackground(modifier = Modifier.fillMaxSize())
            }

            // Top Clock + Date + Glance Status
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .offset { IntOffset(burnInOffsetX, burnInOffsetY) }
                    .padding(start = 26.dp, end = 26.dp, top = 46.dp),
            ) {
                BasicText(
                    text = clockFormat.format(now),
                    style = MeeGoTypography.ClockGlance.copy(
                        color = if (glanceOnly) Color(0xB3FFFFFF) else MeeGoColors.InkPrimary,
                    ),
                )
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(
                    text = dateFormat.format(now),
                    style = MeeGoTypography.SectionHeader.copy(
                        fontSize = 18.sp,
                        color = if (glanceOnly) MeeGoColors.InkMuted else Color(0xD9FFFFFF),
                    ),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (unreadNotifs.isNotEmpty()) MeeGoColors.MeeGoCyanGlow else Color(0x66FFFFFF),
                            ),
                    )
                    BasicText(
                        text = "$batteryPct% · ${unreadNotifs.size} events",
                        style = MeeGoTypography.CardBody.copy(
                            color = if (glanceOnly) MeeGoColors.InkMuted else Color(0xB3FFFFFF),
                        ),
                    )
                }
            }

            // Bottom Translucent Notification Bar: Swipe sideways FROM this bar to jump straight into the app (01:00–01:05)
            AnimatedVisibility(
                visible = !glanceOnly,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                val primaryNotif = unreadNotifs.firstOrNull()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    if (primaryNotif != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color(0x33FFFFFF)),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xCC070B10))
                                .pointerInput(primaryNotif.key) {
                                    detectHorizontalDragGestures(
                                        onDragEnd = {
                                            if (abs(sheetX.value) > unlockThresholdPx * 0.7f) {
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                scope.launch {
                                                    sheetX.animateTo(
                                                        if (sheetX.value >= 0) 950f else -950f,
                                                        tween(180, easing = FastOutSlowInEasing),
                                                    )
                                                    onUnlockToNotification(primaryNotif)
                                                }
                                            } else {
                                                scope.launch { sheetX.animateTo(0f, MeeGoMotion.harmattanSpring()) }
                                            }
                                        },
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            scope.launch { sheetX.snapTo(sheetX.value + dragAmount) }
                                        },
                                    )
                                }
                                .clickable {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onUnlockToNotification(primaryNotif)
                                }
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val iconBmp = primaryNotif.avatarBitmap ?: primaryNotif.appIconBitmap
                            if (iconBmp != null) {
                                Image(
                                    bitmap = iconBmp.asImageBitmap(),
                                    contentDescription = primaryNotif.appName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(SquircleShape),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                val headline = if (unreadNotifs.size > 1) {
                                    "${unreadNotifs.size} notifications · ${primaryNotif.title}"
                                } else {
                                    primaryNotif.title
                                }
                                BasicText(
                                    text = headline,
                                    style = MeeGoTypography.NotificationTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                BasicText(
                                    text = primaryNotif.body.ifBlank { "Swipe to open ${primaryNotif.appName}" },
                                    style = MeeGoTypography.CardBody.copy(color = Color(0xCCFFFFFF)),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicText(
                                text = primaryNotif.timeLabel,
                                style = MeeGoTypography.CardBody.copy(color = Color(0x99FFFFFF)),
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = "Swipe to unlock · Pull up for shortcuts",
                                style = MeeGoTypography.CardBody.copy(color = Color(0x88FFFFFF)),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Procedural Nokia N950/N9 Harmattan dark-cyan bokeh wallpaper (Walkthrough 00:41, 01:11).
 */
@Composable
private fun HarmattanBokehBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF001424),
                    Color(0xFF003862),
                    Color(0xFF00538A),
                    Color(0xFF021626),
                ),
            ),
        )
        val w = size.width
        val h = size.height
        val orbs = listOf(
            Triple(Offset(w * 0.22f, h * 0.28f), w * 0.24f, Color(0x331A9FFF)),
            Triple(Offset(w * 0.78f, h * 0.22f), w * 0.30f, Color(0x286BD1FF)),
            Triple(Offset(w * 0.55f, h * 0.48f), w * 0.38f, Color(0x260072C6)),
            Triple(Offset(w * 0.16f, h * 0.62f), w * 0.22f, Color(0x38FFFFFF)),
            Triple(Offset(w * 0.84f, h * 0.58f), w * 0.18f, Color(0x2E8CE0FF)),
            Triple(Offset(w * 0.42f, h * 0.74f), w * 0.28f, Color(0x220072C6)),
            Triple(Offset(w * 0.66f, h * 0.36f), w * 0.11f, Color(0x40FFFFFF)),
            Triple(Offset(w * 0.30f, h * 0.45f), w * 0.08f, Color(0x33FFFFFF)),
        )
        orbs.forEach { (center, radius, color) ->
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color, Color.Transparent),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
    }
}
