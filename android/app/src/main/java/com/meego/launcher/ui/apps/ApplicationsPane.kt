package com.meego.launcher.ui.apps

import android.content.res.Configuration
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.meego.launcher.data.AppRepository
import com.meego.launcher.domain.model.MeeGoAppItem
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.ui.components.HarmattanGridScrollbar
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.components.SquircleShape
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoMotion
import com.meego.launcher.ui.theme.MeeGoTypography
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * View 2: Applications Grid (Center / Default Pane) — Milestone 2:
 * - True live finger drag-and-drop reorder matching Nokia N950 walkthrough (03:06–03:25)
 * - Smooth neighbor reflow via Modifier.animateItem(), red X badges, and clean bottom "Done"
 * - Zero idle infinite animation, 0.91f press-scale, spatial clip-reveal launch, 2dp right scrollbar
 */
@Composable
fun ApplicationsPane(
    isActivePane: Boolean,
    apps: ImmutableList<MeeGoAppItem>,
    unreadCounts: ImmutableMap<String, Int>,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    onLaunchApp: (MeeGoAppItem, View?, Rect?) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val columns = if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 6 else 4

    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var imeWasVisibleDuringSearch by remember { mutableStateOf(false) }
    var rearrangeMode by remember { mutableStateOf(false) }
    var draggingAppId by remember { mutableStateOf<String?>(null) }
    var dragTranslation by remember { mutableStateOf(Offset.Zero) }
    var pointerInGrid by remember { mutableStateOf(Offset.Zero) }

    val gridState = rememberLazyGridState()
    val searchFocusRequester = remember { FocusRequester() }
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    LaunchedEffect(searchVisible) {
        if (searchVisible) {
            imeWasVisibleDuringSearch = false
            searchFocusRequester.requestFocus()
        } else {
            imeWasVisibleDuringSearch = false
            focusManager.clearFocus(force = true)
        }
    }

    // Exit Rearrange Mode & Search cleanly on Back press
    BackHandler(enabled = isActivePane && (searchVisible || rearrangeMode)) {
        if (searchVisible) {
            searchQuery = ""
            searchVisible = false
            focusManager.clearFocus(force = true)
        } else if (rearrangeMode) {
            draggingAppId = null
            dragTranslation = Offset.Zero
            rearrangeMode = false
        }
    }

    // Exit Rearrange Mode & Search cleanly whenever the user swipes away to another Home pane
    LaunchedEffect(isActivePane) {
        if (!isActivePane) {
            rearrangeMode = false
            draggingAppId = null
            dragTranslation = Offset.Zero
            if (searchVisible) {
                searchVisible = false
                searchQuery = ""
                focusManager.clearFocus(force = true)
            }
        }
    }

    // Automatically unfocus and collapse the Search bar when the user dismisses the keyboard
    LaunchedEffect(searchVisible, isImeVisible) {
        if (!searchVisible) return@LaunchedEffect
        if (isImeVisible) {
            imeWasVisibleDuringSearch = true
        } else if (imeWasVisibleDuringSearch) {
            imeWasVisibleDuringSearch = false
            focusManager.clearFocus(force = true)
            searchQuery = ""
            searchVisible = false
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
                    !rearrangeMode &&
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

    val appIdSet = remember(filteredApps) { filteredApps.mapTo(HashSet()) { it.id } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.CanvasPureBlack)
            .imePadding(),
    ) {
        AnimatedVisibility(visible = searchVisible && !rearrangeMode) {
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
                    .nestedScroll(overscrollRevealConnection)
                    // True live drag-and-drop on long-press (works both to enter rearrange mode & keep moving icons)
                    .pointerInput(appIdSet, searchQuery) {
                        if (searchQuery.isNotEmpty()) return@pointerInput
                        detectDragGesturesAfterLongPress(
                            onDragStart = { startOffset ->
                                val hit = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                    startOffset.x >= item.offset.x &&
                                        startOffset.x <= item.offset.x + item.size.width &&
                                        startOffset.y >= item.offset.y &&
                                        startOffset.y <= item.offset.y + item.size.height
                                }
                                val key = hit?.key as? String
                                if (key != null && appIdSet.contains(key)) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    searchVisible = false
                                    rearrangeMode = true
                                    draggingAppId = key
                                    dragTranslation = Offset.Zero
                                    pointerInGrid = startOffset
                                }
                            },
                            onDragEnd = {
                                draggingAppId = null
                                dragTranslation = Offset.Zero
                            },
                            onDragCancel = {
                                draggingAppId = null
                                dragTranslation = Offset.Zero
                            },
                            onDrag = { change, dragAmount ->
                                val activeId = draggingAppId ?: return@detectDragGesturesAfterLongPress
                                change.consume()
                                pointerInGrid += dragAmount
                                dragTranslation += dragAmount

                                val viewportH = gridState.layoutInfo.viewportSize.height.toFloat()
                                val edgeZone = 84f
                                if (pointerInGrid.y < edgeZone) {
                                    scope.launch { gridState.scrollBy(-18f) }
                                } else if (pointerInGrid.y > viewportH - edgeZone) {
                                    scope.launch { gridState.scrollBy(18f) }
                                }

                                val visible = gridState.layoutInfo.visibleItemsInfo
                                val currentItem = visible.firstOrNull { it.key == activeId }
                                val targetItem = visible.firstOrNull { item ->
                                    val targetKey = item.key as? String ?: return@firstOrNull false
                                    targetKey != activeId &&
                                        appIdSet.contains(targetKey) &&
                                        pointerInGrid.x >= item.offset.x &&
                                        pointerInGrid.x <= item.offset.x + item.size.width &&
                                        pointerInGrid.y >= item.offset.y &&
                                        pointerInGrid.y <= item.offset.y + item.size.height
                                }
                                if (currentItem != null && targetItem != null) {
                                    val targetKey = targetItem.key as String
                                    val dx = (targetItem.offset.x - currentItem.offset.x).toFloat()
                                    val dy = (targetItem.offset.y - currentItem.offset.y).toFloat()
                                    appRepository.moveApp(activeId, targetKey)
                                    // Compensate slot shift so dragged icon stays glued under finger
                                    dragTranslation = Offset(
                                        dragTranslation.x - dx,
                                        dragTranslation.y - dy,
                                    )
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            },
                        )
                    },
                contentPadding = PaddingValues(
                    top = 12.dp,
                    bottom = if (rearrangeMode) 76.dp else 28.dp,
                    start = 12.dp,
                    end = 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (searchQuery.isEmpty() && !rearrangeMode) {
                    item(key = "builtin_search", contentType = "builtin_tile") {
                        BuiltinN9SquircleTile(
                            label = "Search",
                            topColor = Color(0xFF262A30),
                            bottomColor = Color(0xFF121417),
                            onClick = { searchVisible = !searchVisible },
                        ) {
                            SearchGlassVector(modifier = Modifier.size(26.dp))
                        }
                    }
                    item(key = "builtin_harmattan", contentType = "builtin_tile") {
                        BuiltinN9SquircleTile(
                            label = "Settings",
                            topColor = Color(0xFF1A9FFF),
                            bottomColor = Color(0xFF005B9E),
                            onClick = onOpenSettings,
                        ) {
                            SettingsGearVector(modifier = Modifier.size(26.dp))
                        }
                    }
                }

                items(
                    items = filteredApps,
                    key = { it.id },
                    contentType = { "app_tile" },
                ) { app ->
                    val isDraggingThis = draggingAppId == app.id
                    val isAnyDragging = draggingAppId != null

                    AppGridTile(
                        app = app,
                        unreadCount = unreadCounts[app.packageName] ?: 0,
                        rearrangeMode = rearrangeMode,
                        isDraggingThis = isDraggingThis,
                        isDimmed = rearrangeMode && isAnyDragging && !isDraggingThis,
                        dragTranslation = if (isDraggingThis) dragTranslation else Offset.Zero,
                        appRepository = appRepository,
                        iconEngine = iconEngine,
                        onLaunch = { sourceBounds ->
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onLaunchApp(app, view, sourceBounds)
                        },
                        onUninstall = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            appRepository.uninstallApp(app.packageName)
                        },
                        modifier = Modifier
                            .zIndex(if (isDraggingThis) 20f else 0f)
                            .then(
                                if (isDraggingThis) Modifier else Modifier.animateItem(),
                            ),
                    )
                }
            }

            // Razor-thin 2.dp fading right-edge Harmattan scrollbar
            HarmattanGridScrollbar(
                state = gridState,
                modifier = Modifier.fillMaxSize(),
            )

            // Clean Nokia N9 bottom "Done" control during rearrange mode (03:07–03:25)
            androidx.compose.animation.AnimatedVisibility(
                visible = rearrangeMode,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(MeeGoColors.CardElevated)
                        .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(99.dp))
                        .clickable {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            draggingAppId = null
                            dragTranslation = Offset.Zero
                            rearrangeMode = false
                        }
                        .padding(horizontal = 28.dp, vertical = 9.dp),
                ) {
                    BasicText(
                        text = "Done",
                        style = MeeGoTypography.NotificationTitle.copy(color = MeeGoColors.InkPrimary),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppGridTile(
    app: MeeGoAppItem,
    unreadCount: Int,
    rearrangeMode: Boolean,
    isDraggingThis: Boolean,
    isDimmed: Boolean,
    dragTranslation: Offset,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    onLaunch: (Rect?) -> Unit,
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
    val dimAlpha by animateFloatAsState(
        targetValue = if (isDimmed) 0.55f else 1f,
        animationSpec = tween(160, easing = MeeGoMotion.MeeGoDecelerateEasing),
        label = "rearrangeDimAlpha",
    )
    val coordsRef = remember { CoordinatesRef() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                when {
                    isDraggingThis -> Modifier.graphicsLayer {
                        translationX = dragTranslation.x
                        translationY = dragTranslation.y
                        scaleX = 1.12f
                        scaleY = 1.12f
                    }

                    rearrangeMode -> Modifier.harmattanWobble(alphaValue = dimAlpha)

                    else -> Modifier.graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !rearrangeMode,
                onClick = {
                    val b = coordsRef.coords?.takeIf { it.isAttached }?.boundsInWindow()
                    val rect = b?.let {
                        Rect(
                            it.left.roundToInt(),
                            it.top.roundToInt(),
                            it.right.roundToInt(),
                            it.bottom.roundToInt(),
                        )
                    }
                    onLaunch(rect)
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.onGloballyPositioned { coordsRef.coords = it },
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
            if (rearrangeMode && !app.isSystemApp && !isDraggingThis) {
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

private class CoordinatesRef(var coords: LayoutCoordinates? = null)

/**
 * Isolated wobble modifier so infinite animation ONLY allocates while rearrangeMode is true.
 */
private fun Modifier.harmattanWobble(alphaValue: Float): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "wobble")
    val angle by transition.animateFloat(
        initialValue = -1.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(145, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "wobbleAngle",
    )
    graphicsLayer {
        rotationZ = angle
        scaleX = 0.96f
        scaleY = 0.96f
        alpha = alphaValue
    }
}

@Composable
private fun BuiltinN9SquircleTile(
    label: String,
    topColor: Color,
    bottomColor: Color,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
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
            icon()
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

@Composable
private fun SearchGlassVector(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        val radius = size.minDimension * 0.31f
        val center = Offset(size.width * 0.43f, size.height * 0.43f)
        drawCircle(color = MeeGoColors.InkPrimary, radius = radius, center = center, style = stroke)
        drawLine(
            color = MeeGoColors.InkPrimary,
            start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f),
            end = Offset(size.width * 0.86f, size.height * 0.86f),
            strokeWidth = 2.8.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun SettingsGearVector(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outerR = size.minDimension * 0.44f
        val ringR = size.minDimension * 0.28f
        val toothStroke = 2.8.dp.toPx()
        for (i in 0 until 8) {
            val rad = (i * 45.0) * PI / 180.0
            val sx = cx + (ringR * cos(rad)).toFloat()
            val sy = cy + (ringR * sin(rad)).toFloat()
            val ex = cx + (outerR * cos(rad)).toFloat()
            val ey = cy + (outerR * sin(rad)).toFloat()
            drawLine(
                color = MeeGoColors.InkPrimary,
                start = Offset(sx, sy),
                end = Offset(ex, ey),
                strokeWidth = toothStroke,
                cap = StrokeCap.Round,
            )
        }
        drawCircle(
            color = MeeGoColors.InkPrimary,
            radius = ringR,
            center = Offset(cx, cy),
            style = Stroke(width = 3.0.dp.toPx()),
        )
    }
}
