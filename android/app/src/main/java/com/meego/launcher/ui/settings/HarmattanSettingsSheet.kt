package com.meego.launcher.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.meego.launcher.ui.lock.MeeGoLockActivity
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTypography

@Composable
fun HarmattanSettingsDialog(
    notificationAccessEnabled: Boolean,
    accessibilityOverlayEnabled: Boolean,
    usageAccessGranted: Boolean,
    writeSettingsGranted: Boolean,
    lockScreenOnWakeEnabled: Boolean,
    onToggleLockScreenOnWake: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MeeGoColors.SurfaceCard)
                .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(18.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText("Harmattan Settings", style = MeeGoTypography.PaneTitle)
                BasicText(
                    text = "Done",
                    style = MeeGoTypography.AppLabel.copy(color = MeeGoColors.AccentBlue, fontSize = 13.sp),
                    modifier = Modifier
                        .clickable(onClick = onDismiss)
                        .padding(4.dp),
                )
            }

            BasicText("MeeGo Experience", style = MeeGoTypography.SectionLabel)

            SettingActionRow(
                title = "Preview N9 Lock / Glance Screen",
                subtitle = "Double-tap for Glance · Swipe any edge to unlock",
                badge = "Launch",
                active = true,
                onClick = {
                    onDismiss()
                    context.startActivity(
                        Intent(context, MeeGoLockActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                },
            )

            SettingActionRow(
                title = "MeeGo Glance on Screen Wake",
                subtitle = if (accessibilityOverlayEnabled) {
                    "Shows N9 Glance screen when screen turns on"
                } else {
                    "Requires Status Bar Overlay service enabled"
                },
                badge = if (lockScreenOnWakeEnabled) "ON" else "OFF",
                active = lockScreenOnWakeEnabled,
                onClick = { onToggleLockScreenOnWake(!lockScreenOnWakeEnabled) },
            )

            Spacer(modifier = Modifier.height(2.dp))
            BasicText("System Integrations (Galaxy A07)", style = MeeGoTypography.SectionLabel)

            SettingActionRow(
                title = "Set as Default Home Launcher",
                subtitle = "Replace One UI Home with MeeGo 3-pane workspace",
                badge = "Open",
                active = false,
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_HOME_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                },
            )

            SettingActionRow(
                title = "Notification & Media Feed",
                subtitle = "Powers Events pane, direct-reply & media card",
                badge = if (notificationAccessEnabled) "Active" else "Enable",
                active = notificationAccessEnabled,
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                },
            )

            SettingActionRow(
                title = "Status Bar & Curtain Overlay",
                subtitle = "0% idle CPU accessibility overlay",
                badge = if (accessibilityOverlayEnabled) "Active" else "Enable",
                active = accessibilityOverlayEnabled,
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                },
            )

            SettingActionRow(
                title = "Usage Access (Open Apps)",
                subtitle = "Shows recent running apps in Pane 2",
                badge = if (usageAccessGranted) "Active" else "Enable",
                active = usageAccessGranted,
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                },
            )

            SettingActionRow(
                title = "Brightness Control",
                subtitle = "Allows curtain slider to adjust screen brightness",
                badge = if (writeSettingsGranted) "Active" else "Allow",
                active = writeSettingsGranted,
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                },
            )

            SettingActionRow(
                title = "Battery: Set Unrestricted",
                subtitle = "Prevents One UI from sleeping MeeGo services",
                badge = "App Info",
                active = false,
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                },
            )

            Spacer(modifier = Modifier.height(2.dp))
            BasicText("One UI 8.5 Polish Checklist", style = MeeGoTypography.SectionLabel)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0A0A0A))
                    .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BasicText(
                    "1. Navigation bar → Swipe gestures → Gesture hint = OFF",
                    style = MeeGoTypography.CardBody,
                )
                BasicText(
                    "2. Good Lock / Fine Lock → QuickStar → Hide Clock, Battery & Network icons",
                    style = MeeGoTypography.CardBody,
                )
                BasicText(
                    "3. Optional: One Hand Operation+ → Side swipe = Home for N9 edge escape",
                    style = MeeGoTypography.CardBody,
                )
            }
        }
    }
}

@Composable
private fun SettingActionRow(
    title: String,
    subtitle: String,
    badge: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MeeGoColors.SurfaceCardElevated)
            .border(1.dp, MeeGoColors.BorderCard, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(title, style = MeeGoTypography.CardTitle.copy(fontSize = 13.sp))
            BasicText(subtitle, style = MeeGoTypography.CardBody.copy(fontSize = 11.sp))
        }
        Box(
            modifier = Modifier
                .padding(start = 8.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(if (active) MeeGoColors.AccentBlue else Color(0xFF242424))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            BasicText(badge, style = MeeGoTypography.AppLabel.copy(fontSize = 11.sp))
        }
    }
}

object MeeGoPreferences {
    private const val PREFS_NAME = "meego_launcher_prefs"
    private const val KEY_LOCK_ON_WAKE = "lock_on_wake"

    fun isLockOnWakeEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_LOCK_ON_WAKE, false)

    fun setLockOnWakeEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LOCK_ON_WAKE, enabled)
            .apply()
    }
}
