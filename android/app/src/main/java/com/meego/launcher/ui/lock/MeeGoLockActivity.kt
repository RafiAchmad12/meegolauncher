package com.meego.launcher.ui.lock

import android.app.KeyguardManager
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
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import kotlin.math.hypot

/**
 * Nokia N9 MeeGo 1.2 Harmattan Glance & Swipe Lock Screen (Section 5.5).
 * - Standby Glance mode shifts clock/indicators every minute to prevent AMOLED burn-in.
 * - Double-tap switches between Standby Glance and Active Lock Screen.
 * - Swipe > 120.dp anywhere on screen with FastOutSlowInEasing slide to unlock.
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
private fun MeeGoLockScreen(
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    systemController: SystemController,
    onUnlockToHome: (Int) -> Unit,
    onLaunchShortcut: (MeeGoAppItem) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val unlockThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }

    var glanceOnly by remember { mutableStateOf(false) }
    val dragX = remember { Animatable(0f) }
    val dragY = remember { Animatable(0f) }
    var now by remember { mutableStateOf(Date()) }
    var batteryPct by remember { mutableIntStateOf(100) }
    var minuteTick by remember { mutableIntStateOf(0) }

    val apps by appRepository.apps.collectAsState()
    val notifications by MeeGoNotificationListener.notifications.collectAsState()

    val clockFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEEE, d MMM", Locale.getDefault()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            batteryPct = systemController.readBatteryPercent()
            minuteTick++
            delay(60_000L)
        }
    }

    // Subtle burn-in prevention pixel shift every minute in Glance mode
    val burnInOffsetX = if (glanceOnly) ((minuteTick % 5) - 2) * 3 else 0
    val burnInOffsetY = if (glanceOnly) (((minuteTick / 5) % 5) - 2) * 3 else 0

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

    val distance = hypot(dragX.value.toDouble(), dragY.value.toDouble()).toFloat()
    val unlockAlpha = (1f - (distance / (unlockThresholdPx * 2.5f))).coerceIn(0.2f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.CanvasPureBlack)
            .graphicsLayer {
                translationX = dragX.value
                translationY = dragY.value
                alpha = unlockAlpha
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        glanceOnly = !glanceOnly
                    },
                )
            }
            .pointerInput(unlockThresholdPx) {
                detectDragGestures(
                    onDragEnd = {
                        val dist = hypot(dragX.value.toDouble(), dragY.value.toDouble())
                        scope.launch {
                            if (dist > unlockThresholdPx) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                val targetX = if (kotlin.math.abs(dragX.value) > kotlin.math.abs(dragY.value)) {
                                    if (dragX.value >= 0) 900f else -900f
                                } else {
                                    0f
                                }
                                val targetY = if (targetX == 0f) {
                                    if (dragY.value >= 0) 1400f else -1400f
                                } else {
                                    0f
                                }
                                launch {
                                    dragX.animateTo(
                                        targetX,
                                        tween(200, easing = FastOutSlowInEasing),
                                    )
                                }
                                dragY.animateTo(
                                    targetY,
                                    tween(200, easing = FastOutSlowInEasing),
                                )
                                onUnlockToHome(1)
                            } else {
                                launch { dragX.animateTo(0f, MeeGoMotion.harmattanSpring()) }
                                dragY.animateTo(0f, MeeGoMotion.harmattanSpring())
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            launch { dragX.animateTo(0f, MeeGoMotion.harmattanSpring()) }
                            dragY.animateTo(0f, MeeGoMotion.harmattanSpring())
                        }
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        scope.launch {
                            dragX.snapTo(dragX.value + amount.x)
                            dragY.snapTo(dragY.value + amount.y)
                        }
                    },
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 28.dp),
    ) {
        // Top Clock + Date + Glance Indicators (with burn-in pixel shift)
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset { IntOffset(burnInOffsetX, burnInOffsetY) }
                .padding(top = 28.dp),
        ) {
            BasicText(
                text = clockFormat.format(now),
                style = MeeGoTypography.ClockGlance.copy(
                    color = if (glanceOnly) Color(0xB3FFFFFF) else MeeGoColors.InkPrimary,
                ),
            )
            Spacer(modifier = Modifier.height(6.dp))
            BasicText(
                text = dateFormat.format(now),
                style = MeeGoTypography.ViewHeaderTitle.copy(
                    fontSize = 18.sp,
                    color = if (glanceOnly) MeeGoColors.InkMuted else MeeGoColors.InkSecondary,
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
                            if (notifications.isNotEmpty()) MeeGoColors.NokiaMeeGoBlue else Color(0xFF333333),
                        ),
                )
                BasicText(
                    text = "$batteryPct% · ${notifications.size} events",
                    style = MeeGoTypography.CardBody,
                )
            }
        }

        // Active Lock Screen: Up to 3 Compact Notification Rows + 4 Quick-Launch Squircles
        AnimatedVisibility(
            visible = !glanceOnly,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (notifications.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        notifications.take(3).forEach { notif ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MeeGoColors.CardDarkSurface)
                                    .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(14.dp))
                                    .clickable { onUnlockToHome(0) }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val iconBmp = notif.avatarBitmap ?: notif.appIconBitmap
                                if (iconBmp != null) {
                                    Image(
                                        bitmap = iconBmp.asImageBitmap(),
                                        contentDescription = notif.appName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(SquircleShape),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    BasicText(
                                        text = notif.title,
                                        style = MeeGoTypography.NotificationTitle.copy(fontSize = 14.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    BasicText(
                                        text = notif.body,
                                        style = MeeGoTypography.NotificationBody.copy(fontSize = 12.5.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicText(notif.timeLabel, style = MeeGoTypography.CardBody)
                            }
                        }
                    }
                }

                if (shortcuts.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MeeGoColors.CardDarkSurface)
                            .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(18.dp))
                            .padding(vertical = 12.dp, horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        shortcuts.forEach { app ->
                            val info = remember(app.id) { appRepository.getActivityInfo(app.id) }
                            Box(
                                modifier = Modifier
                                    .clip(SquircleShape)
                                    .clickable { onLaunchShortcut(app) }
                                    .padding(4.dp),
                            ) {
                                SquircleAppIcon(
                                    activityInfo = info,
                                    versionCode = app.versionCode,
                                    iconEngine = iconEngine,
                                    size = 46.dp,
                                )
                            }
                        }
                    }
                }

                BasicText(
                    text = "Swipe anywhere to unlock · Double-tap for Glance",
                    style = MeeGoTypography.CardBody.copy(color = MeeGoColors.InkMuted),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}
