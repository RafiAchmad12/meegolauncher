# Project Specification: MeeGo 1.2 Harmattan Launcher (Android / Kotlin)

## 1. Project Overview
* **Objective:** Build an ultra-lightweight, 60Hz/120Hz native Android launcher and system UI overlay replicating **MeeGo 1.2 Harmattan (Nokia N9)**.
* **Target Hardware & OS:** Samsung Galaxy A07 (One UI 7/8/9, Android 14/15/16), non-rooted, Knox-safe.
* **Tech Stack:**
  * **Language:** Kotlin 2.x
  * **UI Framework:** Jetpack Compose (Material3 disabled/stripped; custom AMOLED theme) + `WindowManager` View/Compose overlays.
  * **Architecture:** Clean Architecture + MVI / Unidirectional Data Flow (`StateFlow`).
  * **Concurrency:** Kotlin Coroutines (`Dispatchers.Default` for icon bitmap processing, `Dispatchers.Main.immediate` for gesture physics).
  * **Optional Privilege Bridge:** Shizuku API (`dev.rikka.shizuku`) for UID 2000 shell toggles (Wi-Fi, Mobile Data, Bluetooth).

---

## 2. Visual Design System (Nokia N9 Aesthetic)
* **Color Palette:**
  * `BackgroundPrimary`: `#000000` (True pitch-black AMOLED canvas)
  * `SurfaceCard`: `#121212` with `1.dp` border `#262626`
  * `SurfaceOverlay`: `#E60A0A0A` (90% opacity dark translucent curtain)
  * `AccentBlue`: `#0072C6` (Nokia MeeGo Cyan-Blue for active toggles, sliders, and selection highlights)
  * `TextPrimary`: `#FFFFFF`
  * `TextSecondary`: `#9E9E9E`
* **Typography:**
  * Clean humanist sans-serif (`Nokia Pure Text` fallback to `Roboto` / custom bundled font).
  * Strict weight contrast: `FontWeight.Light` for large clock/headers, `FontWeight.Medium` for app labels and notification titles.
* **Iconography (The N9 Squircle):**
  * All standard Android adaptive and legacy icons MUST be masked into a continuous superellipse (squircle) path (`|x/a|^n + |y/b|^n = 1`, where `n ≈ 4.2`) with a subtle top-edge specular inner highlight (`1px` gradient `#33FFFFFF` to `#00FFFFFF`).

---

## 3. Core Architecture & Module Breakdown

### Module A: Home Workspace (`MainActivity` — `CATEGORY_HOME`)
1. **Window & Insets Configuration:**
   * Full edge-to-edge layout (`WindowCompat.setDecorFitsSystemWindows(window, false)`).
   * Hide stock One UI status and navigation bars inside the launcher via `WindowInsetsControllerCompat` with `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`.
2. **Three-Pane Continuous `HorizontalPager`:**
   * **Pane 0 — Events View (Left):**
     * Top header: Large minimal digital clock, date, and weather summary.
     * Unified chronological feed combining active Android notifications (`NotificationListenerService`) and media playback controls (`MediaSessionManager`).
     * Swipe-right on individual notification cards to dismiss; tap to launch `PendingIntent`.
   * **Pane 1 — Applications Grid (Center / Default Home):**
     * 4-column vertical scrolling grid (`LazyVerticalGrid`) with zero pagination dots—continuous smooth scroll just like the N9.
     * Top search pill (hidden until pulled down slightly from top of grid) for instant fuzzy app filtering.
     * Long-press app icon triggers a minimal N9 context menu (`App Info`, `Uninstall`, `Pin to Top`).
   * **Pane 2 — Open Applications Switcher (Right):**
     * Displays active/recent app tasks as live cards.
     * Toggleable 2-column compact grid vs. 3-column overview via pinch gesture.
     * Upward flick gesture (`VelocityTracker`) kills/dismisses the card from the list.
3. **N9 Edge-Swipe Physics:**
   * Horizontal edge swipes anywhere on the screen transition smoothly between `Events <-> Applications <-> Open Applications`.
   * Bottom-edge upward swipe from within any view returns directly to `Applications` (Pane 1) or toggles `Open Applications` (Pane 2).

### Module B: Icon Masking & Caching Engine (`IconPackEngine`)
* **Requirements:**
  * Extract `LauncherActivityInfo` icons via `LauncherApps`.
  * Render icons onto a fixed `128x128` ARGB_8888 `Bitmap` using a custom `Canvas` `Path` implementing the Nokia N9 squircle formula.
  * Scale foreground layer of `AdaptiveIconDrawable` by `1.15x` inside the squircle mask to eliminate unsightly white padding rings.
  * Cache processed `ImageBitmap` assets in an in-memory `LruCache` backed by disk serialization (`context.cacheDir/squircles/`) for instant cold-boot rendering.

### Module C: Live Notification & Media Engine (`MeeGoNotificationListener`)
* **Implementation:** Extends `NotificationListenerService`.
* **State Exposure:** Exposes `StateFlow<List<MeeGoNotificationItem>>` and `StateFlow<MediaPlaybackState?>`.
* **Features:**
  * Groups notifications by package name while preserving individual expandable messages.
  * Supports inline direct-reply (`RemoteInput`) directly inside the Events pane and pull-down curtain.
  * Hooks into `MediaSessionManager.addOnActiveSessionsChangedListener` to render album art, track metadata, and play/pause/skip controls.

### Module D: Global Status Bar & Pull-Down Curtain (`MeeGoSystemOverlayService`)
* **Implementation:** Lightweight `AccessibilityService` using `WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY`.
* **Performance Constraint (CRITICAL):**
  * In `res/xml/accessibility_service_config.xml`, set `android:accessibilityEventTypes="0"`, `android:canRetrieveWindowContent="false"`, and `android:notificationTimeout="100"`. The service must consume `0%` CPU during normal app scrolling.
* **Status Bar Strip (`height = statusBarHeight`):**
  * Renders pure `#000000` bar across the top cutout containing:
    * Left: Signal strength, Wi-Fi/5G indicator, active notification dot.
    * Center/Right: Minimal clock (`HH:mm`), battery percentage + N9 battery pill icon.
  * **Gesture Detection:** Detects downward drag (`onTouchEvent`) anywhere on the top status bar strip to expand the **MeeGo Quick-Settings Curtain**.
* **MeeGo Pull-Down Curtain:**
  * Slides down smoothly over any foreground app (`SpringSpec` animation).
  * **Top Row (4 Quick Toggles):** Ringer/Silent (`AudioManager`), Wi-Fi, Bluetooth, Flashlight (`CameraManager.setTorchMode`).
  * **Brightness Slider:** Direct `Settings.System.SCREEN_BRIGHTNESS` control (requires `WRITE_SETTINGS`).
  * **Bottom Section:** Compact mirror of unread notifications from `MeeGoNotificationListener`.

---

## 4. Required AndroidManifest Permissions & Declarations
```xml
<!-- Launcher & App Discovery -->
<uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" />
<uses-permission android:name="android.permission.REQUEST_DELETE_PACKAGES" />

<!-- Status Bar & Quick Toggles -->
<uses-permission android:name="android.permission.WRITE_SETTINGS" />
<uses-permission android:name="android.permission.CAMERA" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />
<uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />

<!-- Optional Shizuku Privilege Bridge -->
<uses-permission android:name="moe.shizuku.manager.permission.API_V23" />
```

### Key Service & Activity Registrations
1. `MainActivity`:
   * `launchMode="singleTask"`, `stateNotNeeded="true"`, `clearTaskOnLaunch="true"`.
   * Intent filters: `android.intent.action.MAIN` + `android.intent.category.HOME` + `android.intent.category.DEFAULT`.
2. `MeeGoNotificationListener`:
   * Permission: `android.permission.BIND_NOTIFICATION_LISTENER_SERVICE`.
3. `MeeGoSystemOverlayService`:
   * Permission: `android.permission.BIND_ACCESSIBILITY_SERVICE`.

---

## 5. Phased Implementation Plan for AI Agents

* **Phase 1 — Core Launcher & Squircle Pipeline:**
  * Set up single-module Gradle project with Jetpack Compose, Coroutines, and Coil/custom Bitmap loader.
  * Build `IconPackEngine` with superellipse `Path` masking and disk/memory caching.
  * Build `MainActivity` with the 3-pane `HorizontalPager` (`Events`, `Applications`, `Open Applications`) on a `#000000` canvas.
* **Phase 2 — Notification & Media Integration:**
  * Implement `MeeGoNotificationListener` and wire live notifications + `MediaSessionManager` controls into the `Events` pane.
  * Add swipe-to-dismiss and `PendingIntent` launch actions.
* **Phase 3 — Global Status Bar & Pull-Down Curtain:**
  * Implement `MeeGoSystemOverlayService` (`TYPE_ACCESSIBILITY_OVERLAY`) with zero-event XML config.
  * Build the custom N9 status bar strip and pull-down quick-settings shade with brightness slider, audio profile toggle, and torch control.
* **Phase 4 — Shizuku Bridge & Lock Screen (Optional):**
  * Add `Shizuku` binder check to execute `svc wifi enable/disable` and `svc data enable/disable` silently without opening Android system dialogs.
  * Add custom AMOLED Glance/Lock screen overlay with double-tap-to-wake style clock and swipe-up unlock.

---

## 6. Device Configuration Checklist (Samsung Galaxy A07)
To prevent One UI visual collisions without root:
1. **Navigation Bar:** `Settings -> Display -> Navigation bar -> Swipe gestures -> More options -> Gesture hint = OFF`.
2. **One UI Status Bar Icons:** Install **Fine Lock** + **QuickStar** -> `Visibility of Indicator Icons` -> Turn OFF Clock, Battery, and Network icons so One UI renders a blank top strip underneath `MeeGoSystemOverlayService`.
3. **Battery Optimization:** `Settings -> Apps -> MeeGo Launcher -> Battery -> Unrestricted` to prevent One UI from terminating the `NotificationListenerService` or `AccessibilityService`.