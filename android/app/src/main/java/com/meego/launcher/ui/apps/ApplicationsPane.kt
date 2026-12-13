package com.meego.launcher.ui.apps

import android.content.res.Configuration
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meego.launcher.data.AppRepository
import com.meego.launcher.domain.model.MeeGoAppItem
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.ui.components.HarmattanGridScrollbar
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.components.SquircleShape
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlin.math.roundToInt

/**
 * View 2: Applications Grid (Center / Default Pane) — Milestone 1 Core Performance & Tactile Upgrade:
 * - Zero idle infinite animation (wobble only allocates when rearrangeMode == true)
 * - Tactile 0.91f press-scale via graphicsLayer + spatial makeClipRevealAnimation bounds
 * - Razor-thin 2.dp fading right-edge Harmattan scrollbar
 * - Pre-warmed IconPackEngine cache keys for zero-stutter 60/120Hz scrolling
 */
@Composable
fun ApplicationsPane(
    apps: List<MeeGoAppItem>,
    unreadCounts: Map<String, Int>,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    onLaunchApp: (MeeGoAppItem, View?, Rect?) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val columns = if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 6 else 4

    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var rearrangeMode by remember { mutableStateOf(false) }
    var selectedToSwapId by remember { mutableStateOf<String?>(null) }

    val gridState = rememberLazyGridState()
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(searchVisible) {
        if (searchVisible) {
            searchFocusRequester.requestFocus()
        }
    }

    val overscrollRevealConnection = remember(gridState) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput &&
                    gridState.firstVisibleItemIndex == 0 &&
                    gridState.firstVisibleItemScrollOffset == 0 &&
                    available.y > 30f
                ) {
                    searchVisible = true
                }
                return Offset.Zero
            }
        }
    }

    val filteredApps = remember(apps, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            apps
        } else {
            apps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.CanvasPureBlack)
            .imePadding(),
    ) {
        AnimatedVisibility(visible = rearrangeMode) {
            val selectedApp = apps.firstOrNull { it.id == selectedToSwapId }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MeeGoColors.CardDarkSurface)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = if (selectedApp != null) {
                        "Tap destination to swap ${selectedApp.label}"
                    } else {
                        "Tap icon to move · × to uninstall"
                    },
                    style = MeeGoTypography.CardBody,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selectedApp != null) {
                        EditPill(if (selectedApp.pinned) "Unpin" else "Pin") {
                            appRepository.togglePin(selectedApp.id)
                            selectedToSwapId = null
                        }
                        EditPill("Info") {
                            appRepository.openAppInfo(selectedApp.packageName)
                        }
                    }
                    EditPill("Done", primary = true) {
                        rearrangeMode = false
                        selectedToSwapId = null
                    }
                }
            }
        }

        AnimatedVisibility(visible = searchVisible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MeeGoColors.CardDarkSurface)
                    .border(1.dp, MeeGoColors.NokiaMeeGoBlue, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        BasicText(
                            text = "Search applications",
                            style = MeeGoTypography.NotificationBody.copy(color = MeeGoColors.InkMuted),
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = MeeGoTypography.NotificationBody.copy(color = MeeGoColors.InkPrimary),
                        cursorBrush = SolidColor(MeeGoColors.NokiaMeeGoBlue),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                filteredApps.firstOrNull()?.let { first ->
                                    searchQuery = ""
                                    searchVisible = false
                                    onLaunchApp(first, view, null)
                                }
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester),
                    )
                }
                BasicText(
                    text = "✕",
                    style = MeeGoTypography.CardBody.copy(fontSize = 14.sp),
                    modifier = Modifier
                        .clickable {
                            searchQuery = ""
                            searchVisible = false
                        }
                        .padding(4.dp),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(columns),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(overscrollRevealConnection),
                contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp, start = 12.dp, end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (searchQuery.isEmpty() && !rearrangeMode) {
                    item(key = "builtin_search", contentType = "builtin_tile") {
                        BuiltinN9SquircleTile(
                            label = "Search",
                            glyph = "⌕",
                            topColor = Color(0xFF262A30),
                            bottomColor = Color(0xFF121417),
                            onClick = { searchVisible = !searchVisible },
                        )
                    }
                    item(key = "builtin_harmattan", contentType = "builtin_tile") {
                        BuiltinN9SquircleTile(
                            label = "Settings",
                            glyph = "⚙",
                            topColor = Color(0xFF1A9FFF),
                            bottomColor = Color(0xFF005B9E),
                            onClick = onOpenSettings,
                        )
                    }
                }

                items(
                    items = filteredApps,
                    key = { it.id },
                    contentType = { "app_tile" },
                ) { app ->
                    AppGridTile(
                        app = app,
                        unreadCount = unreadCounts[app.packageName] ?: 0,
                        rearrangeMode = rearrangeMode,
                        isSwapSelected = rearrangeMode && selectedToSwapId == app.id,
                        appRepository = appRepository,
                        iconEngine = iconEngine,
                        onLaunch = { sourceBounds ->
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onLaunchApp(app, view, sourceBounds)
                        },
                        onEnterRearrange = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            rearrangeMode = true
                            selectedToSwapId = app.id
                        },
                        onSwapTap = {
                            val fromId = selectedToSwapId
                            if (fromId == null) {
                                selectedToSwapId = app.id
                            } else if (fromId == app.id) {
                                selectedToSwapId = null
                            } else {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                appRepository.swapAppsOrder(fromId, app.id)
                                selectedToSwapId = null
                            }
                        },
                        onUninstall = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            appRepository.uninstallApp(app.packageName)
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            // Razor-thin 2.dp fading right-edge Harmattan scrollbar
            HarmattanGridScrollbar(
                state = gridState,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppGridTile(
    app: MeeGoAppItem,
    unreadCount: Int,
    rearrangeMode: Boolean,
    isSwapSelected: Boolean,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    onLaunch: (Rect?) -> Unit,
    onEnterRearrange: () -> Unit,
    onSwapTap: () -> Unit,
    onUninstall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activityInfo = remember(app.id) { appRepository.getActivityInfo(app.id) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !rearrangeMode) 0.91f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "iconPressScale",
    )
    var iconBounds by remember { mutableStateOf<Rect?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (rearrangeMode) {
                    Modifier.harmattanWobble(isSelected = isSwapSelected)
                } else {
                    Modifier.graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                },
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    if (rearrangeMode) onSwapTap() else onLaunch(iconBounds)
                },
                onLongClick = onEnterRearrange,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.onGloballyPositioned { coords ->
                val b = coords.boundsInWindow()
                iconBounds = Rect(
                    b.left.roundToInt(),
                    b.top.roundToInt(),
                    b.right.roundToInt(),
                    b.bottom.roundToInt(),
                )
            },
        ) {
            SquircleAppIcon(
                activityInfo = activityInfo,
                versionCode = app.versionCode,
                iconEngine = iconEngine,
                precomputedKey = app.iconCacheKey,
                size = 64.dp,
            )
            if (unreadCount > 0 && !rearrangeMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(99.dp))
                        .background(MeeGoColors.NokiaMeeGoBlue)
                        .border(1.dp, MeeGoColors.CanvasPureBlack, RoundedCornerShape(99.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                        style = MeeGoTypography.BadgeDigit,
                    )
                }
            } else if (app.pinned && !rearrangeMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MeeGoColors.NokiaMeeGoBlue)
                        .border(1.dp, MeeGoColors.CanvasPureBlack, CircleShape),
                )
            }
            if (rearrangeMode && !app.isSystemApp) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MeeGoColors.AlertCrimson)
                        .border(1.dp, MeeGoColors.CanvasPureBlack, CircleShape)
                        .clickable(onClick = onUninstall),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "✕",
                        style = MeeGoTypography.AppLabel.copy(fontSize = 10.sp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        BasicText(
            text = app.label,
            style = MeeGoTypography.AppLabel.copy(textAlign = TextAlign.Center),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Isolated wobble modifier so infinite animation ONLY allocates while rearrangeMode is true.
 */
private fun Modifier.harmattanWobble(isSelected: Boolean): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "wobble")
    val angle by transition.animateFloat(
        initialValue = -1.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(140, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "wobbleAngle",
    )
    graphicsLayer {
        rotationZ = angle
        val s = if (isSelected) 1.08f else 0.96f
        scaleX = s
        scaleY = s
    }
}

@Composable
private fun EditPill(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (primary) MeeGoColors.NokiaMeeGoBlue else MeeGoColors.CardElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        BasicText(label, style = MeeGoTypography.AppLabel.copy(fontSize = 11.sp))
    }
}

@Composable
private fun BuiltinN9SquircleTile(
    label: String,
    glyph: String,
    topColor: Color,
    bottomColor: Color,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.91f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "builtinPressScale",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(SquircleShape)
                .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
                .border(1.dp, Color(0x29FFFFFF), SquircleShape),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = glyph,
                style = MeeGoTypography.SectionHeader.copy(
                    fontSize = 24.sp,
                    color = MeeGoColors.InkPrimary,
                ),
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        BasicText(
            text = label,
            style = MeeGoTypography.AppLabel.copy(textAlign = TextAlign.Center),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
