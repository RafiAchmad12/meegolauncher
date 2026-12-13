package com.meego.launcher.ui.apps

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.meego.launcher.data.AppRepository
import com.meego.launcher.domain.model.MeeGoAppItem
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.ui.components.SquircleAppIcon
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTypography

/**
 * Pane 1: Continuous 4-column scrolling squircle grid (zero pagination dots).
 * Search is triggered via the header pill or mid-grid overscroll, avoiding One UI top-bar clashes.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ApplicationsPane(
    apps: List<MeeGoAppItem>,
    appRepository: AppRepository,
    iconEngine: IconPackEngine,
    onLaunchApp: (MeeGoAppItem) -> Unit,
    onOpenSettings: () -> Unit,
) {
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var contextMenuApp by remember { mutableStateOf<MeeGoAppItem?>(null) }

    val gridState = rememberLazyGridState()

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
                    available.y > 28f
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MeeGoColors.BackgroundPrimary),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Crisp N9 Header Row cleanly below the Status Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText("Applications", style = MeeGoTypography.PaneTitle)

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(
                                if (searchVisible) MeeGoColors.AccentBlue else MeeGoColors.SurfaceCard,
                            )
                            .border(
                                1.dp,
                                if (searchVisible) MeeGoColors.AccentBlue else MeeGoColors.BorderCard,
                                RoundedCornerShape(99.dp),
                            )
                            .clickable {
                                if (searchVisible) {
                                    searchQuery = ""
                                    searchVisible = false
                                } else {
                                    searchVisible = true
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        BasicText(
                            text = if (searchVisible) "Close" else "⌕ Search",
                            style = MeeGoTypography.AppLabel,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(MeeGoColors.SurfaceCard)
                            .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(99.dp))
                            .clickable(onClick = onOpenSettings)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        BasicText("⚙", style = MeeGoTypography.AppLabel)
                    }
                }
            }

            // Expandable Search Pill
            AnimatedVisibility(visible = searchVisible) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(MeeGoColors.SurfaceCard)
                        .border(1.dp, MeeGoColors.AccentBlue, RoundedCornerShape(99.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicText("⌕", style = MeeGoTypography.CardBody.copy(fontSize = 15.sp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            BasicText("Search applications...", style = MeeGoTypography.CardBody)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MeeGoTypography.CardTitle.copy(fontSize = 13.sp),
                            cursorBrush = SolidColor(MeeGoColors.AccentBlue),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        BasicText(
                            text = "✕",
                            style = MeeGoTypography.CardBody,
                            modifier = Modifier
                                .clickable { searchQuery = "" }
                                .padding(horizontal = 4.dp),
                        )
                    }
                }
            }

            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(4),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(overscrollRevealConnection),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(
                    items = filteredApps,
                    key = { it.id },
                    contentType = { "app_tile" },
                ) { app ->
                    val activityInfo = remember(app.id) { appRepository.getActivityInfo(app.id) }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { onLaunchApp(app) },
                                onLongClick = { contextMenuApp = app },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            SquircleAppIcon(
                                activityInfo = activityInfo,
                                versionCode = app.versionCode,
                                iconEngine = iconEngine,
                                size = 58.dp,
                            )
                            if (app.pinned) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MeeGoColors.AccentBlue)
                                        .border(1.dp, MeeGoColors.BackgroundPrimary, CircleShape),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        BasicText(
                            text = app.label,
                            style = MeeGoTypography.AppLabel.copy(textAlign = TextAlign.Center),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Minimal N9 Long-Press Context Menu
        val selected = contextMenuApp
        if (selected != null) {
            Dialog(onDismissRequest = { contextMenuApp = null }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MeeGoColors.SurfaceCard)
                        .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicText(selected.label, style = MeeGoTypography.CardTitle)
                    BasicText(selected.packageName, style = MeeGoTypography.CardBody)
                    Spacer(modifier = Modifier.height(2.dp))

                    ContextMenuAction(
                        label = if (selected.pinned) "Unpin from Top" else "Pin to Top",
                        onClick = {
                            appRepository.togglePin(selected.id)
                            contextMenuApp = null
                        },
                    )
                    ContextMenuAction(
                        label = "App Info",
                        onClick = {
                            appRepository.openAppInfo(selected.packageName)
                            contextMenuApp = null
                        },
                    )
                    ContextMenuAction(
                        label = "Uninstall",
                        danger = true,
                        onClick = {
                            appRepository.uninstallApp(selected.packageName)
                            contextMenuApp = null
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ContextMenuAction(
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MeeGoColors.SurfaceCardElevated)
            .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        BasicText(
            text = label,
            style = MeeGoTypography.CardTitle.copy(
                fontSize = 13.sp,
                color = if (danger) MeeGoColors.DangerRed else MeeGoColors.TextPrimary,
            ),
        )
    }
}
