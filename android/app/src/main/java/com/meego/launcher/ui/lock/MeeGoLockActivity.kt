package com.meego.launcher.ui.lock

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.meego.launcher.MeeGoApplication
import com.meego.launcher.data.AppRepository
import com.meego.launcher.data.SystemController
import com.meego.launcher.domain.model.MeeGoAppItem
import com.meego.launcher.domain.model.MeeGoNotificationItem
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.engine.IntentLauncher
import com.meego.launcher.service.MeeGoNotificationListener
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.components.SquircleShape
import com.meego.launcher.ui.home.MainActivity
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoMotion
import com.meego.launcher.ui.theme.MeeGoTheme
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Authentic Nokia N950 / N9 MeeGo 1.2 Harmattan Bokeh Lock Screen & AMOLED Glance.
 * - Pre-staged silently on ACTION_SCREEN_OFF (showWhenLocked=true, turnScreenOn=false, zero window animation)
 *   so Frame 0 on screen wake is MeeGo instead of flashing One UI Lock Screen.
 * - Per-notification swipe-right directly unlocks & launches that notification's app (BAL-allowed PendingIntent).
 * - Swipe-up-and-hold (~25%) reveals 4 quick-launch squircles underneath (Phone, Camera, Browser, Messages).
 * - Double-tap toggles pitch-black AMOLED Glance with minute burn-in pixel shift.
 */
class MeeGoLockActivity : ComponentActivity() {

    companion object {
        const val EXTRA_IS_PREVIEW = "is_preview"
        private val _isForeground = MutableStateFlow(false)
        val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()
    }

    private lateinit var appRepository: AppRepository
    private lateinit var iconEngine: IconPackEngine
    private lateinit var systemController: SystemController

    private var resetGeneration by mutableIntStateOf(0)
    private var isPreview: Boolean = false

    private val userPresentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT && !isPreview) {
                finishNoAnim()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disableWindowAnimations()

        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(false)
        }
        hideSystemBars()

        isPreview = intent?.getBooleanExtra(EXTRA_IS_PREVIEW, false) == true
        val app = MeeGoApplication.instance
        appRepository = app.appRepository
        iconEngine = app.iconEngine
        systemController = app.systemController

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = Unit
            },
        )

        runCatching {
            ContextCompat.registerReceiver(
                this,
                userPresentReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }

        setContent {
            MeeGoTheme {
                HarmattanBokehLockScreen(
                    resetGeneration = resetGeneration,
                    appRepository = appRepository,
                    iconEngine = iconEngine,
                    systemController = systemController,
                    onUnlockToHome = { targetPane ->
                        unlockAndRun {
                            startActivity(
                                Intent(this, MainActivity::class.java).apply {
                                    addFlags(
                                        Intent.FLAG_ACTIVITY_NEW_TASK or
                                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                            Intent.FLAG_ACTIVITY_NO_ANIMATION,
                                    )
                                    putExtra("open_pane", targetPane)
                                },
                            )
                            finishNoAnim()
                        }
                    },
                    onUnlockToNotification = { notif ->
                        unlockAndRun {
                            if (!notif.isOngoing) {
                                MeeGoNotificationListener.dismissNotification(notif.key)
                            }
                            val opened = IntentLauncher.sendNotificationIntent(this, notif.contentIntent)
                            if (!opened) {
                                appRepository.launchPackage(notif.packageName)
                            }
                            finishNoAnim()
                        }
                    },
                    onLaunchShortcut = { appItem ->
                        unlockAndRun {
                            appRepository.launchApp(appItem)
                            finishNoAnim()
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        isPreview = intent.getBooleanExtra(EXTRA_IS_PREVIEW, false)
        resetGeneration++
    }

    override fun onResume() {
        super.onResume()
        _isForeground.value = true
        hideSystemBars()
        resetGeneration++
    }

    override fun onPause() {
        _isForeground.value = false
        super.onPause()
    }

    override fun onDestroy() {
        _isForeground.value = false
        runCatching { unregisterReceiver(userPresentReceiver) }
        super.onDestroy()
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }

    private fun disableWindowAnimations() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun finishNoAnim() {
        finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun unlockAndRun(action: () -> Unit) {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km != null && km.isKeyguardLocked) {
            km.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() = action()
                    override fun onDismissCancelled() {
                        resetGeneration++
                    }
                },
            )
        } else {
            action()
        }
    }
}

@Composable
private fun HarmattanBokehLockScreen(
    resetGeneration: Int,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    systemController: SystemController,
    onUnlockToHome: (Int) -> Unit,
    onUnlockToNotification: (MeeGoNotificationItem) -> Unit,
    onLaunchShortcut: (MeeGoAppItem) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val screenWidthPx = remember(context) { context.resources.displayMetrics.widthPixels.toFloat() }
    val screenHeightPx = remember(context) { context.resources.displayMetrics.heightPixels.toFloat() }
    val sheetExitXPx = remember(screenWidthPx) { screenWidthPx * 1.15f }
    val sheetExitYPx = remember(screenHeightPx) { -(screenHeightPx * 1.1f) }
    val unlockThresholdPx = remember(density) { with(density) { 112.dp.toPx() } }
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
    val visibleNotifs = remember(allNotifications) {
        allNotifications.filter { !it.isOngoing }.take(3)
    }

    val clockFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()) }

    // Always reset gestures & sheet offsets on display wake / onResume so it is never stuck
    LaunchedEffect(resetGeneration) {
        shortcutsRevealed = false
        glanceOnly = false
        sheetX.snapTo(0f)
        sheetY.snapTo(0f)
        now = Date()
        batteryPct = withContext(Dispatchers.IO) { systemController.readBatteryPercent() }
    }

    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            batteryPct = withContext(Dispatchers.IO) { systemController.readBatteryPercent() }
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
        // Underlying Bottom Shelf: 4 N9 Quick-Launch Squircles revealed on swipe-up-and-hold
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

        // Rigid Lock Screen Glass Sheet: reads sheetX/sheetY strictly inside graphicsLayer (0 recompositions/frame!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val tx = sheetX.value
                    translationX = tx
                    translationY = sheetY.value
                    alpha = (1f - (abs(tx) / (unlockThresholdPx * 3.2f))).coerceIn(0.35f, 1f)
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
                                    // Horizontal glass-sheet unlock
                                    abs(dx) > unlockThresholdPx -> {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        sheetX.animateTo(
                                            if (dx >= 0) sheetExitXPx else -sheetExitXPx,
                                            tween(170, easing = FastOutSlowInEasing),
                                        )
                                        onUnlockToHome(1)
                                    }

                                    // Full upward swipe unlock
                                    dy < -fullUpUnlockPx -> {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        sheetY.animateTo(
                                            sheetExitYPx,
                                            tween(170, easing = FastOutSlowInEasing),
                                        )
                                        onUnlockToHome(1)
                                    }

                                    // Swipe-up-and-hold (~25%) reveals 4 shortcut icons underneath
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
            // Cached Atmospheric N9 Cyan Bokeh Wallpaper vs. Pitch-Black AMOLED Glance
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
                                if (visibleNotifs.isNotEmpty()) MeeGoColors.MeeGoCyanGlow else Color(0x66FFFFFF),
                            ),
                    )
                    BasicText(
                        text = "$batteryPct% · ${allNotifications.count { !it.isOngoing }} events",
                        style = MeeGoTypography.CardBody.copy(
                            color = if (glanceOnly) MeeGoColors.InkMuted else Color(0xB3FFFFFF),
                        ),
                    )
                }
            }

            // Stacked Translucent Lock Screen Notification Rows:
            // Swipe any individual notification RIGHT to unlock directly into that app!
            AnimatedVisibility(
                visible = !glanceOnly,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    if (visibleNotifs.isNotEmpty()) {
                        visibleNotifs.forEach { notif ->
                            SwipeableLockNotificationRow(
                                notif = notif,
                                resetGeneration = resetGeneration,
                                onSwipeRightOpen = { onUnlockToNotification(notif) },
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
 * Individual Nokia N9 lock-screen notification banner:
 * - Dragging RIGHT slides the banner 1:1 across a Nokia Blue reveal rail.
 * - Releasing past 96dp (or quick rightward flick) unlocks straight into that notification's app.
 * - Pocket-safe: plain taps do not accidentally unlock.
 */
@Composable
private fun SwipeableLockNotificationRow(
    notif: MeeGoNotificationItem,
    resetGeneration: Int,
    onSwipeRightOpen: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val rowExitXPx = remember(context) { context.resources.displayMetrics.widthPixels * 1.15f }
    val openThresholdPx = remember(density) { with(density) { 96.dp.toPx() } }
    val flickVelocityPx = remember(density) { with(density) { 550.dp.toPx() } }

    val rowDragX = remember(notif.key) { Animatable(0f) }
    val velocityTracker = remember(notif.key) { VelocityTracker() }

    LaunchedEffect(resetGeneration) {
        rowDragX.snapTo(0f)
    }

    val rawIcon = notif.avatarBitmap ?: notif.appIconBitmap
    val iconImage = remember(rawIcon) { rawIcon?.asImageBitmap() }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0x2EFFFFFF)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MeeGoColors.NokiaMeeGoBlue.copy(alpha = 0.28f)),
        ) {
            // Subtle hint revealed as the user swipes the notification right
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(
                    text = "Open ${notif.appName} →",
                    style = MeeGoTypography.NotificationTitle.copy(color = MeeGoColors.InkPrimary),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationX = rowDragX.value
                    }
                    .background(Color(0xD9070B10))
                    .pointerInput(notif.key, openThresholdPx) {
                        detectHorizontalDragGestures(
                            onDragStart = { velocityTracker.resetTracking() },
                            onDragEnd = {
                                val vx = velocityTracker.calculateVelocity().x
                                val curX = rowDragX.value
                                scope.launch {
                                    if (curX >= openThresholdPx || (curX >= openThresholdPx * 0.35f && vx > flickVelocityPx)) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        rowDragX.animateTo(
                                            rowExitXPx,
                                            tween(150, easing = FastOutSlowInEasing),
                                        )
                                        onSwipeRightOpen()
                                    } else {
                                        rowDragX.animateTo(0f, MeeGoMotion.harmattanSpring())
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch { rowDragX.animateTo(0f, MeeGoMotion.harmattanSpring()) }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                val next = (rowDragX.value + dragAmount).coerceAtLeast(0f)
                                if (next > 0f || rowDragX.value > 0f) {
                                    change.consume()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    scope.launch { rowDragX.snapTo(next) }
                                }
                            },
                        )
                    }
                    .padding(horizontal = 20.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (iconImage != null) {
                    Image(
                        bitmap = iconImage,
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
                        style = MeeGoTypography.NotificationTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        text = notif.body.ifBlank { "Swipe right to open ${notif.appName}" },
                        style = MeeGoTypography.CardBody.copy(color = Color(0xCCFFFFFF)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicText(
                    text = "${notif.timeLabel}  ›",
                    style = MeeGoTypography.CardBody.copy(color = Color(0xAAFFFFFF)),
                )
            }
        }
    }
}

/**
 * Cached Nokia N950/N9 Harmattan dark-cyan bokeh wallpaper.
 * Uses drawWithCache so all gradient shaders are allocated ONCE per screen size (zero per-frame allocs).
 */
@Composable
private fun HarmattanBokehBackground(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val baseBrush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF001424),
                    Color(0xFF003862),
                    Color(0xFF00538A),
                    Color(0xFF021626),
                ),
            )
            val orbSpecs = listOf(
                Triple(Offset(w * 0.22f, h * 0.28f), w * 0.24f, Color(0x331A9FFF)),
                Triple(Offset(w * 0.78f, h * 0.22f), w * 0.30f, Color(0x286BD1FF)),
                Triple(Offset(w * 0.55f, h * 0.48f), w * 0.38f, Color(0x260072C6)),
                Triple(Offset(w * 0.16f, h * 0.62f), w * 0.22f, Color(0x38FFFFFF)),
                Triple(Offset(w * 0.84f, h * 0.58f), w * 0.18f, Color(0x2E8CE0FF)),
                Triple(Offset(w * 0.42f, h * 0.74f), w * 0.28f, Color(0x220072C6)),
                Triple(Offset(w * 0.66f, h * 0.36f), w * 0.11f, Color(0x40FFFFFF)),
                Triple(Offset(w * 0.30f, h * 0.45f), w * 0.08f, Color(0x33FFFFFF)),
            ).map { (center, radius, color) ->
                Triple(
                    center,
                    radius,
                    Brush.radialGradient(
                        colors = listOf(color, Color.Transparent),
                        center = center,
                        radius = radius,
                    ),
                )
            }
            onDrawBehind {
                drawRect(brush = baseBrush)
                for ((center, radius, brush) in orbSpecs) {
                    drawCircle(brush = brush, radius = radius, center = center)
                }
            }
        },
    )
}
