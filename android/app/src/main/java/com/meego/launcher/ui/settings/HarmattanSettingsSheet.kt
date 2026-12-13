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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meego.launcher.engine.IntentLauncher
import com.meego.launcher.engine.ShizukuBridge
import com.meego.launcher.engine.ShizukuStatus
import com.meego.launcher.service.MeeGoSystemOverlayService
import com.meego.launcher.ui.lock.MeeGoLockActivity
import com.meego.launcher.ui.theme.MeeGoColors
import com.meego.launcher.ui.theme.MeeGoTypography

/**
 * In-tree Box overlay (never spawns a Dialog window, preventing One UI status bar leaks).
 */
@Composable
fun HarmattanSettingsOverlay(
    notificationAccessEnabled: Boolean,
    accessibilityOverlayEnabled: Boolean,
    usageAccessGranted: Boolean,
    writeSettingsGranted: Boolean,
    lockScreenOnWakeEnabled: Boolean,
    onToggleLockScreenOnWake: (Boolean) -> Unit,
    onDisableAccessibilityNow: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shizukuStatus by ShizukuBridge.status.collectAsStateWithLifecycle()
    val overlayServiceRunning by MeeGoSystemOverlayService.isServiceActive.collectAsStateWithLifecycle()
    val a11yActive = accessibilityOverlayEnabled || overlayServiceRunning

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xCC000000))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 18.dp, vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MeeGoColors.CardDarkSurface)
                .border(1.dp, MeeGoColors.DividerHairline, RoundedCornerShape(16.dp))
                .clickable(enabled = false) {}
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText("Harmattan Settings", style = MeeGoTypography.SectionHeader)
                BasicText(
                    text = "Done",
                    style = MeeGoTypography.NotificationTitle.copy(color = MeeGoColors.NokiaMeeGoBlue),
                    modifier = Modifier
                        .clickable(onClick = onDismiss)
                        .padding(4.dp),
                )
            }

            BasicText("Banking-Safe Security", style = MeeGoTypography.SectionLabel)

            SettingActionRow(
                title = "Banking Safe Mode (Zero Accessibility)",
                subtitle = if (a11yActive) {
                    "Tap to immediately revoke AccessibilityService via disableSelf() for banking apps"
                } else {
                    "Active · Zero accessibility bindings, zero overlays over third-party apps"
                },
                badge = if (a11yActive) "Disable Now" else "Safe",
                active = !a11yActive,
                alert = a11yActive,
                onClick = {
                    if (a11yActive) {
                        onDisableAccessibilityNow()
                    }
                },
            )

            SettingActionRow(
                title = "Optional Global Status Bar (Disable for Banking Apps)",
                subtitle = if (a11yActive) {
                    "Enabled · Keep OFF if banking/e-wallet apps check AccessibilityService"
                } else {
                    "Disabled (Recommended) · Launcher renders its own status bar natively"
                },
                badge = if (a11yActive) "Enabled" else "Off",
                active = false,
                onClick = {
                    IntentLauncher.startActivitySafely(
                        context,
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                    )
                },
            )

            Spacer(modifier = Modifier.height(2.dp))
            BasicText("MeeGo Experience", style = MeeGoTypography.SectionLabel)

            SettingActionRow(
                title = "Preview N9 Lock / Glance Screen",
                subtitle = "Double-tap for Glance · Swipe edge to unlock · Pull up for shortcuts",
                badge = "Launch",
                active = true,
                onClick = {
                    onDismiss()
                    IntentLauncher.startActivitySafely(
                        context,
                        Intent(context, MeeGoLockActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                            putExtra(MeeGoLockActivity.EXTRA_IS_PREVIEW, true)
                        },
                    )
                },
            )

            SettingActionRow(
                title = "MeeGo Glance on Screen Wake",
                subtitle = if (a11yActive) {
                    "Pre-stages N9 Lock Screen across Home & third-party apps"
                } else {
                    "Active when locking from MeeGo Home (Banking-Safe Zero-A11y)"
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
                    IntentLauncher.startActivitySafely(
                        context,
                        Intent(Settings.ACTION_HOME_SETTINGS),
                    )
                },
            )

            SettingActionRow(
                title = "Notification & Media Feed",
                subtitle = "Powers Events pane, direct-reply & media card (Banking-Safe)",
                badge = if (notificationAccessEnabled) "Active" else "Enable",
                active = notificationAccessEnabled,
                onClick = {
                    IntentLauncher.startActivitySafely(
                        context,
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                    )
                },
            )

            SettingActionRow(
                title = "Usage Access (Open Apps)",
                subtitle = "Shows recent running apps in Pane 3 without Accessibility",
                badge = if (usageAccessGranted) "Active" else "Enable",
                active = usageAccessGranted,
                onClick = {
                    IntentLauncher.startActivitySafely(
                        context,
                        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
                    )
                },
            )

            SettingActionRow(
                title = "Brightness Control",
                subtitle = "Allows Status Menu slider to adjust screen brightness",
                badge = if (writeSettingsGranted) "Active" else "Allow",
                active = writeSettingsGranted,
                onClick = {
                    IntentLauncher.startActivitySafely(
                        context,
                        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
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
                    IntentLauncher.startActivitySafely(
                        context,
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        },
                    )
                },
            )

            SettingActionRow(
                title = "Shizuku Bridge (Optional · Knox-Safe)",
                subtitle = when (shizukuStatus) {
                    ShizukuStatus.AUTHORIZED -> "Silent Wi-Fi/Data/BT toggles & real am force-stop active"
                    ShizukuStatus.PERMISSION_REQUIRED -> "Shizuku detected · Tap to grant UID 2000 shell access"
                    ShizukuStatus.UNAVAILABLE -> "Install & start Shizuku for silent toggles & true app close"
                },
                badge = when (shizukuStatus) {
                    ShizukuStatus.AUTHORIZED -> "Active"
                    ShizukuStatus.PERMISSION_REQUIRED -> "Authorize"
                    ShizukuStatus.UNAVAILABLE -> "Inactive"
                },
                active = shizukuStatus == ShizukuStatus.AUTHORIZED,
                onClick = {
                    when (shizukuStatus) {
                        ShizukuStatus.PERMISSION_REQUIRED -> ShizukuBridge.requestPermission()
                        ShizukuStatus.UNAVAILABLE -> ShizukuBridge.refreshStatus()
                        ShizukuStatus.AUTHORIZED -> ShizukuBridge.refreshStatus()
                    }
                },
            )
        }
    }
}

@Composable
private fun SettingActionRow(
    title: String,
    subtitle: String,
    badge: String,
    active: Boolean,
    alert: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MeeGoColors.CardElevated)
            .border(
                1.dp,
                if (alert) MeeGoColors.AlertCrimson else MeeGoColors.DividerHairline,
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(title, style = MeeGoTypography.NotificationTitle)
            BasicText(subtitle, style = MeeGoTypography.CardBody.copy(fontSize = 11.sp))
        }
        Box(
            modifier = Modifier
                .padding(start = 8.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(
                    when {
                        alert -> MeeGoColors.AlertCrimson
                        active -> MeeGoColors.NokiaMeeGoBlue
                        else -> Color(0xFF262626)
                    },
                )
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
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_LOCK_ON_WAKE, enabled)
        }
    }
}
