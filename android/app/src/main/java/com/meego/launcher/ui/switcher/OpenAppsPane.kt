package com.meego.launcher.ui.switcher

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meego.launcher.data.AppRepository
import com.meego.launcher.domain.model.OpenAppTask
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTypography

/**
 * Pane 2: Open Applications Switcher with 2-col / 3-col pinch toggle and upward flick-to-dismiss.
 */
@Composable
fun OpenAppsPane(
    tasks: List<OpenAppTask>,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    usageAccessGranted: Boolean,
    onFocusTask: (OpenAppTask) -> Unit,
    onDismissTask: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    val context = LocalContext.current
    var columns by remember { mutableIntStateOf(2) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.BackgroundPrimary)
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    if (zoom < 0.85f && columns != 3) columns = 3
                    if (zoom > 1.15f && columns != 2) columns = 2
                }
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column {
                BasicText("Open Applications", style = MeeGoTypography.PaneTitle)
                BasicText(
                    text = "Flick card up to close · ${tasks.size} recent",
                    style = MeeGoTypography.CardBody,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HeaderPill(if (columns == 2) "3-Col" else "2-Col") {
                    columns = if (columns == 2) 3 else 2
                }
                if (tasks.isNotEmpty()) {
                    HeaderPill("Clear", subtle = true, onClick = onClearAll)
                }
            }
        }

        if (!usageAccessGranted) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MeeGoColors.SurfaceCard)
                    .border(1.dp, MeeGoColors.AccentBlue, RoundedCornerShape(12.dp))
                    .clickable {
                        context.startActivity(
                            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    }
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = "Grant Usage Access for live recent apps",
                    style = MeeGoTypography.CardBody.copy(color = MeeGoColors.TextPrimary),
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = "Grant →",
                    style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.AccentBlue),
                )
            }
        }

        if (tasks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MeeGoColors.SurfaceCard)
                    .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(14.dp))
                    .padding(28.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = "No open applications. Swipe to Applications to launch an app.",
                    style = MeeGoTypography.CardBody,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(items = tasks, key = { _, it -> it.id }) { idx, task ->
                    OpenAppTaskCard(
                        task = task,
                        isMostRecent = idx == 0,
                        appRepository = appRepository,
                        iconEngine = iconEngine,
                        onFocus = { onFocusTask(task) },
                        onDismiss = { onDismissTask(task.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderPill(
    label: String,
    subtle: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(MeeGoColors.SurfaceCard)
            .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(99.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        BasicText(
            text = label,
            style = MeeGoTypography.AppLabel.copy(
                color = if (subtle) MeeGoColors.TextSecondary else MeeGoColors.TextPrimary,
            ),
        )
    }
}

@Composable
private fun OpenAppTaskCard(
    task: OpenAppTask,
    isMostRecent: Boolean,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    onFocus: () -> Unit,
    onDismiss: () -> Unit,
) {
    var dragY by remember(task.id) { mutableFloatStateOf(0f) }

    val matchingApp = remember(task.packageName) {
        appRepository.apps.value.firstOrNull { it.packageName == task.packageName }
    }
    val activityInfo = remember(matchingApp?.id) {
        matchingApp?.let { appRepository.getActivityInfo(it.id) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = dragY
                val scale = (1f + dragY / 900f).coerceIn(0.85f, 1f)
                scaleX = scale
                scaleY = scale
                alpha = (1f + dragY / 260f).coerceIn(0.2f, 1f)
            }
            .pointerInput(task.id) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragY < -110f) onDismiss() else dragY = 0f
                    },
                    onDragCancel = { dragY = 0f },
                    onVerticalDrag = { change, dragAmount ->
                        val next = (dragY + dragAmount).coerceAtMost(0f)
                        if (next < -8f) {
                            change.consume()
                            dragY = next
                        }
                    },
                )
            }
            .clip(RoundedCornerShape(14.dp))
            .background(MeeGoColors.SurfaceCard)
            .border(
                1.dp,
                if (isMostRecent) MeeGoColors.AccentBlue else MeeGoColors.BorderCard,
                RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onFocus)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SquircleAppIcon(
                    activityInfo = activityInfo,
                    versionCode = matchingApp?.versionCode ?: 1L,
                    iconEngine = iconEngine,
                    size = 24.dp,
                )
                Spacer(modifier = Modifier.width(6.dp))
                BasicText(
                    text = task.appName,
                    style = MeeGoTypography.AppLabel.copy(fontSize = 12.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF202020))
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("✕", style = MeeGoTypography.CardBody.copy(fontSize = 10.sp))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF080808))
                .border(1.dp, Color(0xFF1E1E1E), RoundedCornerShape(8.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BasicText(
                text = task.previewTitle,
                style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.AccentBlue, fontSize = 11.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = task.previewDetail,
                style = MeeGoTypography.CardBody.copy(fontSize = 10.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        BasicText(
            text = task.lastActiveLabel,
            style = MeeGoTypography.CardBody.copy(color = Color(0xFF6F6F6F), fontSize = 10.sp),
        )
    }
}
