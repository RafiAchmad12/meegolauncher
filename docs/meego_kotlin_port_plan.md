# MeeGo 1.2 Harmattan — Kotlin & Jetpack Compose Port Plan (Samsung Galaxy A07 / One UI)

> **Status:** Planning Document (Phase 2 Blueprint)  
> **Prerequisite:** Phase 1 React prototype in `web/` reviewed and approved.  
> **Target Device:** Samsung Galaxy A07 (Android 14–16, One UI 7–9, non-rooted, Knox-safe).

---

## 1. Original MeeGo 1.2 Harmattan (Nokia N9) UX Breakdown

To make the Android port feel genuinely like the Nokia N9 rather than a generic dark icon pack, every layer of the app must honor Harmattan’s **Swipe UI** and **Z-Plane** architecture:

### 1.1 The Z-Plane Spatial Model
1. **Background Plane (3-Pane Home Carousel):**
   - **Pane 0 — Events View:** Unified chronological feed (notifications, missed calls, messages, calendar, media playback, weather) + Light-weight (`300`) digital clock.
   - **Pane 1 — Applications View (Default):** Continuous 4-column vertical scrolling squircle grid with zero pagination dots or nested folders. Pulling down from the top reveals the instant fuzzy search pill.
   - **Pane 2 — Open Applications Switcher:** Live-feeling task cards with pinch-to-toggle `2-column` vs. `3-column` overview and upward flick-to-dismiss.
2. **Foreground Plane (Active App / Lock & Glance):**
   - Apps launch with a crisp zoom-in from their squircle origin.
   - **Universal Edge Escape:** Swiping inward from screen edges returns smoothly to the Home Carousel (on Android, we combine `MainActivity` edge swipes with One UI’s **One Hand Operation+** or optional thin edge-overlay strips).
3. **Top Overlay Plane (Status Bar & Pull-Down Status Menu):**
   - Persistent pitch-black `#000000` status bar strip across the display cutout.
   - Pulling down anywhere on the status bar slides down the translucent `#E60A0A0A` curtain with instant profile/connectivity toggles, brightness control, and unread notification mirror.
4. **Glance / Lock Screen UX (Phase 4 Optional):**
   - Double-tap-to-wake / AMOLED Always-On Glance aesthetic with pure `#000000` canvas, minimal clock, and subtle notification glyphs (swiping directly from a notification glyph unlocks straight into that app; swiping up & holding reveals 4 quick shortcuts: Phone, Messages, Web, Camera).

### 1.2 Visual & Motion Invariants
- **Colors:** `#000000` AMOLED true black, `#121212` card surface + `1.dp` `#262626` border, `#E60A0A0A` 90% translucent curtain, `#0072C6` Nokia MeeGo Cyan-Blue accent.
- **Typography:** Clean humanist sans-serif (`Nokia Pure Text` bundled font or `Roboto` fallback), strict weight contrast (`FontWeight.Light` for clocks/headers, `FontWeight.Medium` for app labels and notification titles).
- **Squircle Geometry:** Superellipse $|x/a|^{4.2} + |y/b|^{4.2} = 1$ with `1.15x` foreground scaling and `1.dp` top-edge specular inner highlight (`#33FFFFFF` → `#00FFFFFF`).
- **Motion Physics:** `SpringSpec(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)` for pager snaps and curtain drops; velocity-driven (`VelocityTracker`) dismissal for notification cards and open-app cards.

---

## 2. React Prototype (`web/`) → Kotlin MVI Mapping

| Phase 1 React (`web/src/`) | Phase 2 Kotlin / Android (`android/app/src/main/`) | Architecture Role |
| :--- | :--- | :--- |
| `types/meego.ts` | `domain/model/*.kt` (`@Immutable` data classes) | Unidirectional `StateFlow` UI models |
| `theme/tokens.ts` & `styles/meego.css` | `ui/theme/MeeGoTheme.kt` (Material3 stripped) | `#000000` AMOLED tokens & typography |
| `components/SquircleIcon.tsx` | `engine/IconPackEngine.kt` + `ui/components/SquircleIcon.kt` | Off-thread `128x128` `ARGB_8888` bitmap masking + `LruCache` + disk cache |
| `App.tsx` (3-pane pager) | `ui/home/MainActivity.kt` + `MeeGoHomeScreen.kt` | `CATEGORY_HOME` + `HorizontalPager` + edge-to-edge insets |
| `components/EventsPane.tsx` | `ui/events/EventsPane.kt` + `service/MeeGoNotificationListener.kt` | `NotificationListenerService` + `MediaSessionManager` + `RemoteInput` |
| `components/ApplicationsPane.tsx` | `ui/apps/ApplicationsPane.kt` + `data/AppRepository.kt` | `LauncherApps` + `LauncherApps.Callback` + `LazyVerticalGrid` |
| `components/OpenAppsPane.tsx` | `ui/switcher/OpenAppsPane.kt` + `data/RecentTasksRepository.kt` | `UsageStatsManager` recent tasks + pinch grid + flick dismiss |
| `components/StatusBar.tsx` & `PullDownCurtain.tsx` | `service/MeeGoSystemOverlayService.kt` + `ui/overlay/CurtainOverlay.kt` | `AccessibilityService` (`TYPE_ACCESSIBILITY_OVERLAY`) |

---

## 3. Android 14–16 & Samsung One UI 7–9 Optimization Strategy

### 3.1 Compose & ART Runtime Performance
1. **Baseline Profiles (`Macrobenchmark`):**
   - Jetpack Compose is unbundled from the OS; without a Baseline Profile, ART JIT-compiles Compose primitives on first launch, causing stutter on mid-range hardware.
   - Add a `:benchmark` module to record Critical User Journeys (CUJs): cold launcher start, `HorizontalPager` flings across all 3 panes, `ApplicationsPane` fast scroll, and `PullDownCurtain` expansion. Bundle the generated `baseline-prof.txt` in `:app`.
2. **R8 Full Mode + Compose Strong Skipping:**
   - Enable `isMinifyEnabled = true` and `isShrinkResources = true` for release builds.
   - Annotate all UI models (`MeeGoAppItem`, `MeeGoNotificationItem`, `MediaPlaybackState`, `OpenAppTask`, `QuickSettingsState`) with `@Immutable` so Compose skips unchanged subtrees during high-frequency pager drags.
3. **Zero-Recomposition Gesture Transforms:**
   - Apply drag offsets (`swipeRight` on notifications, `flickUp` on open app cards, `translationY` on the curtain) inside `Modifier.graphicsLayer { translationX = ...; alpha = ... }` rather than `Modifier.offset(...)` so layout passes are never re-triggered during 60/120Hz drags.
4. **Edge-to-Edge Compliance (Android 15+ / API 35+):**
   - Use `WindowCompat.setDecorFitsSystemWindows(window, false)` and `WindowInsetsControllerCompat` (`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`) inside `MainActivity`, and consume `WindowInsets` cleanly in Compose so rotation or One UI cutout changes never clip content.

### 3.2 Zero-CPU System Overlay (`MeeGoSystemOverlayService`)
- **Overlay Type:** `WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY` (avoids needing `SYSTEM_ALERT_WINDOW` draw-over-other-apps nag banners and stays stable above One UI system bars).
- **Mandatory `res/xml/accessibility_service_config.xml`:**
  ```xml
  <accessibility-service
      xmlns:android="http://schemas.android.com/apk/res/android"
      android:accessibilityEventTypes="0"
      android:accessibilityFeedbackType="feedbackGeneric"
      android:canRetrieveWindowContent="false"
      android:notificationTimeout="100" />
  ```
  - Subscribing to `0` events and disabling `canRetrieveWindowContent` guarantees **0% idle CPU** and zero touch-dispatch lag across other apps.
- **Window Sizing:** Keep the resting overlay window strictly constrained to `height = statusBarHeight` (non-focusable, `FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN`). Only expand the window bounds to full screen when the user drags down to open the Quick-Settings Curtain, and collapse back immediately on close.

### 3.3 Off-Thread App Discovery & Icon Caching (`IconPackEngine`)
- Query `LauncherApps.getActivityList(null, userHandle)` on `Dispatchers.IO` and subscribe to `LauncherApps.Callback` for incremental package add/remove/change updates (never poll).
- Render squircle bitmaps on `Dispatchers.Default`:
  - Fixed `128x128` `ARGB_8888` `Bitmap`
  - Precomputed `Path` for $|x/a|^{4.2} + |y/b|^{4.2} = 1$
  - `1.15x` scale on `AdaptiveIconDrawable.foreground`
  - Top-edge `1.dp` specular gradient stroke (`#33FFFFFF` → `#00FFFFFF`)
- Two-tier cache: `LruCache<String, ImageBitmap>` in memory + PNG/WebP cache in `context.cacheDir/squircles/` keyed by `packageName + versionCode`.

### 3.4 Safe Privilege & Fallback Matrix (Non-Root, Knox-Safe)
| Feature | Native Android API (No Root / No Shizuku) | Enhanced with Shizuku (`dev.rikka.shizuku`, UID 2000) |
| :--- | :--- | :--- |
| **Torch / Flashlight** | `CameraManager.setTorchMode` (Instant) | Same |
| **Ringer / Silent** | `AudioManager.setRingerMode` (Instant) | Same |
| **Brightness Slider** | `Settings.System.SCREEN_BRIGHTNESS` (`WRITE_SETTINGS`) | Same |
| **Wi-Fi / Mobile Data** | Opens `Settings.Panel.ACTION_INTERNET_CONNECTIVITY` | Silent `svc wifi enable/disable` & `svc data enable/disable` |
| **Bluetooth Toggle** | Opens Bluetooth settings / `BluetoothAdapter` prompt | Silent `svc bluetooth enable/disable` |
| **Open Apps Switcher** | `UsageStatsManager` recent tasks + launch intent | Optional `am force-stop <pkg>` on upward flick |

---

## 4. Samsung Galaxy A07 / One UI Safe Device Configuration

To eliminate visual collisions and background service kills on One UI 7–9 without root or tripping Knox:

1. **Hide One UI Navigation Gesture Hint:**
   `Settings → Display → Navigation bar → Swipe gestures → More options → Gesture hint = OFF`
2. **Hide Stock Status Bar Icons (Good Lock / Fine Lock):**
   Install **Good Lock** (or **Fine Lock** if Good Lock is region-locked) + **QuickStar** → `Visibility of Indicator Icons` → Disable Clock, Battery, and Network icons. One UI renders a clean blank top strip underneath `MeeGoSystemOverlayService`.
3. **Optional In-App Edge Swipe Synergy (One Hand Operation+):**
   Use Samsung’s **One Hand Operation+** to map a short inward swipe from the left/right screen edge to **Home** (`MainActivity`) or **Recent Apps**, replicating the N9’s universal edge-swipe escape from inside any third-party app with hardware-accelerated latency.
4. **Exempt from One UI Battery Killer:**
   - `Settings → Apps → MeeGo Launcher → Battery → Unrestricted`
   - `Settings → Device care → Background usage limits → Never auto sleeping apps → Add MeeGo Launcher`
   - This prevents One UI from silently terminating `MeeGoNotificationListener` or `MeeGoSystemOverlayService`.

---

## 5. Phased Kotlin Implementation Roadmap

1. **Phase 2A — Project Setup, Theme & `IconPackEngine`:**
   - Single-module Gradle project (`Kotlin 2.x`, Compose BOM, Coroutines) + `:benchmark` Baseline Profile module.
   - Implement `MeeGoTheme.kt`, `SquirclePath.kt`, and `IconPackEngine.kt` with `LruCache` + disk cache.
2. **Phase 2B — `MainActivity` & 3-Pane `HorizontalPager`:**
   - Edge-to-edge `CATEGORY_HOME` activity, `AppRepository` (`LauncherApps`), `ApplicationsPane` (4-col grid, pull-down search pill, long-press menu), and `OpenAppsPane` (`UsageStatsManager`, 2/3-col pinch toggle, upward flick).
3. **Phase 2C — `MeeGoNotificationListener` & Events Pane:**
   - `NotificationListenerService` + `MediaSessionManager` + `RemoteInput` inline reply + swipe-right-to-dismiss cards.
4. **Phase 2D — `MeeGoSystemOverlayService` & Curtain:**
   - Zero-event `AccessibilityService` status bar strip + `TYPE_ACCESSIBILITY_OVERLAY` pull-down curtain with toggles, brightness slider, and unread notification mirror.
5. **Phase 2E — Optional Shizuku Bridge & Glance Lock Overlay:**
   - `Shizuku` binder check for silent `svc` toggles + optional AMOLED double-tap Glance overlay.
