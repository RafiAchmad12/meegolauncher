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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
 * Pane 1: True Nokia N9 Applications Grid.
 * Zero web headers or buttons—just 4 columns of squircle icons + labels on pure #000000.
 * Includes built-in N9 "Search" and "Harmattan" squircles + mid-grid overscroll search.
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

    // Pull down anywhere inside the grid when at top to toggle Search (never touches One UI bar)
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
                    available.y > 32f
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
            // Minimal N9 inline search strip (hidden by default; shown on Search icon or grid pull)
            AnimatedVisibility(visible = searchVisible) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                BasicText(
                                    text = "Type to search apps...",
                                    style = MeeGoTypography.PaneTitle.copy(
                                        fontSize = 16.sp,
                                        color = Color(0xFF666666),
                                    ),
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MeeGoTypography.PaneTitle.copy(fontSize = 16.sp),
                                cursorBrush = SolidColor(MeeGoColors.AccentBlue),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        BasicText(
                            text = "✕",
                            style = MeeGoTypography.CardBody.copy(fontSize = 15.sp),
                            modifier = Modifier
                                .clickable {
                                    searchQuery = ""
                                    searchVisible = false
                                }
                                .padding(6.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MeeGoColors.AccentBlue),
                    )
                }
            }

            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(4),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(overscrollRevealConnection),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Iconic N9 built-in Search squircle (matches real Nokia N9 grid without web buttons)
                if (searchQuery.isEmpty()) {
                    item(key = "builtin_search", contentType = "builtin_tile") {
                        BuiltinSquircleTile(
                            label = "Search",
                            glyph = "⌕",
                            colors = listOf(Color(0xFF607D8B), Color(0xFF2E3D45)),
                            onClick = { searchVisible = !searchVisible },
                        )
                    }
                    item(key = "builtin_harmattan", contentType = "builtin_tile") {
                        BuiltinSquircleTile(
                            label = "Harmattan",
                            glyph = "N9",
                            colors = listOf(Color(0xFF0088E8), Color(0xFF004B87)),
                            onClick = onOpenSettings,
                        )
                    }
                }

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
                        .clip(RoundedCornerShape(14.dp))
                        .background(MeeGoColors.SurfaceCard)
                        .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(14.dp))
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
private fun BuiltinSquircleTile(
    label: String,
    glyph: String,
    colors: List<Color>,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(colors))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = glyph,
                style = MeeGoTypography.PaneTitle.copy(
                    fontSize = if (glyph.length > 1) 18.sp else 24.sp,
                    color = Color.White,
                ),
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        BasicText(
            text = label,
            style = MeeGoTypography.AppLabel.copy(textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
