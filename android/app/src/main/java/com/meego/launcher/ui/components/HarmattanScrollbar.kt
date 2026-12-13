package com.meego.launcher.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Razor-thin 2.dp fading right-edge Harmattan scrollbar (matching Nokia N950/N9 walkthrough 00:52, 01:48).
 * Reads scroll metrics inside draw scope / derivedStateOf so grid items never recompose.
 */
@Composable
fun HarmattanGridScrollbar(
    state: LazyGridState,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    val isScrolling by remember { derivedStateOf { state.isScrollInProgress } }

    LaunchedEffect(isScrolling) {
        if (isScrolling) {
            visible = true
        } else {
            delay(650L)
            visible = false
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (visible) 0.72f else 0f,
        animationSpec = tween(durationMillis = if (visible) 100 else 320),
        label = "gridScrollbarAlpha",
    )

    if (alpha <= 0.01f) return

    Canvas(modifier = modifier) {
        val layoutInfo = state.layoutInfo
        val totalItems = layoutInfo.totalItemsCount
        val visibleItems = layoutInfo.visibleItemsInfo
        if (totalItems <= 0 || visibleItems.isEmpty()) return@Canvas

        val visibleCount = visibleItems.size
        if (visibleCount >= totalItems) return@Canvas

        val firstIndex = visibleItems.first().index.toFloat()
        val thumbFraction = (visibleCount.toFloat() / totalItems.toFloat()).coerceIn(0.08f, 0.75f)
        val scrollFraction = (firstIndex / (totalItems - visibleCount).coerceAtLeast(1).toFloat())
            .coerceIn(0f, 1f)

        val paddingV = 10.dp.toPx()
        val usableHeight = (size.height - paddingV * 2f).coerceAtLeast(20f)
        val thumbHeight = usableHeight * thumbFraction
        val thumbTop = paddingV + (usableHeight - thumbHeight) * scrollFraction
        val thumbWidth = 2.dp.toPx()

        drawRoundRect(
            color = Color.White.copy(alpha = alpha),
            topLeft = Offset(size.width - thumbWidth - 2.dp.toPx(), thumbTop),
            size = Size(thumbWidth, thumbHeight),
            cornerRadius = CornerRadius(thumbWidth, thumbWidth),
        )
    }
}

@Composable
fun HarmattanListScrollbar(
    state: LazyListState,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    val isScrolling by remember { derivedStateOf { state.isScrollInProgress } }

    LaunchedEffect(isScrolling) {
        if (isScrolling) {
            visible = true
        } else {
            delay(650L)
            visible = false
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (visible) 0.72f else 0f,
        animationSpec = tween(durationMillis = if (visible) 100 else 320),
        label = "listScrollbarAlpha",
    )

    if (alpha <= 0.01f) return

    Canvas(modifier = modifier) {
        val layoutInfo = state.layoutInfo
        val totalItems = layoutInfo.totalItemsCount
        val visibleItems = layoutInfo.visibleItemsInfo
        if (totalItems <= 0 || visibleItems.isEmpty()) return@Canvas

        val visibleCount = visibleItems.size
        if (visibleCount >= totalItems) return@Canvas

        val firstIndex = visibleItems.first().index.toFloat()
        val thumbFraction = (visibleCount.toFloat() / totalItems.toFloat()).coerceIn(0.10f, 0.75f)
        val scrollFraction = (firstIndex / (totalItems - visibleCount).coerceAtLeast(1).toFloat())
            .coerceIn(0f, 1f)

        val paddingV = 10.dp.toPx()
        val usableHeight = (size.height - paddingV * 2f).coerceAtLeast(20f)
        val thumbHeight = usableHeight * thumbFraction
        val thumbTop = paddingV + (usableHeight - thumbHeight) * scrollFraction
        val thumbWidth = 2.dp.toPx()

        drawRoundRect(
            color = Color.White.copy(alpha = alpha),
            topLeft = Offset(size.width - thumbWidth - 2.dp.toPx(), thumbTop),
            size = Size(thumbWidth, thumbHeight),
            cornerRadius = CornerRadius(thumbWidth, thumbWidth),
        )
    }
}
