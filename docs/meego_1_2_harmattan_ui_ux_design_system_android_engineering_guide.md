# MeeGo 1.2 Harmattan (Nokia N9) — Complete UI/UX & Kotlin Engineering Bible

> **Purpose of this Document:** AI coding agents often hallucinate generic "dark mode Material Design" or "iOS" layouts when asked to build a MeeGo theme. This document combines official **Nokia N9 UX Guidelines**, reverse-engineered constants from the **Nokia N9 PR1.3 firmware (`DFL61_HARMATTAN_40.2012.21-3`)** (`meegotouchhome.css`, the `Blanco` theme's `constants.ini`, and `libmeegotouchcore`), and modern **Kotlin / Jetpack Compose** engineering patterns to bring 100% of the Harmattan experience onto modern Android without root.

---

## 1. Verified Reference Archives & Open-Source Implementations

Your AI agents and you can inspect these verified resources for exact firmware assets, CSS constants, and Kotlin/Android patterns:

1. **Official Harmattan Developer Library Mirror (Katastrophos):**  
   `https://katastrophos.net/harmattan-dev/html/guide/html/Developer_Library_Harmattan_overview.html`  
   *Contains the complete Nokia N9 UX Guidelines, Qt Quick Components specs, Status Bar / Header Bar / Bottom Toolbar rules, and gesture documentation.*
2. **Project-AmiiGo (Open-Source Kotlin Harmattan Launcher for Android):**  
   `https://github.com/Ezorith/Project-AmiiGo`  
   *Reverse-engineered directly from the N9 PR1.3 firmware image (`meegotouchhome.css`, `Blanco` `constants.ini`, `libmeegotouchcore.so` easing tables, and `MPhysics2DPanning` kinetic scrolling).*
3. **Human Interface Guidelines Archive (Nokia N9 UX Guidelines 2011):**  
   `https://gist.github.com/csilverman/5920fba3db1fa630f1a6edcbb104ba52`
4. **In-Depth N9 UI/UX & Typography Breakdown (Riccardo Mori):**  
   `https://morrick.me/archives/8742`

---

## 2. Firmware Coordinate System & Scaling Math (`meegotouchhome.css`)

* **Original N9 Display:** `3.9"` ClearBlack AMOLED, **`480 × 854 px`** (`251 PPI`).
* **Firmware Measurement Unit:** MeeGo stylesheets (`meegotouchhome.css`) defined every margin, tile size, and font size in **millimeters (`mm`) at exactly `10 px = 1 mm`** on the `480 px`-wide N9 screen.
* **Modern Android Scaling Formula (Kotlin):**
  To preserve exact N9 proportions on modern screens (such as a `720 × 1600` or `1080 × 2400` phone):
  $$\text{scaleFactor} = \frac{\text{screenWidthPx}}{480f}$$
  Multiply N9 base pixel values by `scaleFactor` (or map `10 N9-px ≈ 7.5.dp` on a `360.dp`-wide viewport) so icon grids, card gutters, and header heights keep their exact Nokia N9 spatial density.

---

## 3. Core Design Philosophy ("Swipe" Two-Axis Model)

* **Zero-Button Spatial Continuity:** The Nokia N9 had zero front navigation keys (no Back, Home, or Recents buttons) and curved 2.5D glass blending directly into a black bezel.
* **Two-Axis Navigation Model:**
  * **Horizontal Axis (`Left <-> Right`):** Changes *Context* — switches across the three Home views or swipes an active foreground app away into `Open Applications`.
  * **Vertical Axis (`Up <-> Down`):** Navigates *Content* within the current view — scrolls lists, scrolls the app grid, or pulls down the Status Menu curtain.
* **Infinite Circular Carousel:** Unlike stock Android launchers that bounce at page 0 and page 2, Harmattan's three Home views form an **endless circular loop**:
  `Events (Today) ↔ Applications ↔ Open Applications (Recents) ↔ Events (Today)`
  * **Kotlin Implementation:** Use a high-count `rememberPagerState(initialPage = Int.MAX_VALUE / 2)` in Jetpack Compose `HorizontalPager` and map `val realPage = Math.floorMod(page - initialPage + 1, 3)` (`0 = Events`, `1 = Applications`, `2 = Open Applications`).

---

## 4. Color System (`Blanco` Theme `constants.ini`)

MeeGo 1.2 Harmattan shipped with the **`Blanco`** system theme (`COLOR_*` constants).

### 4.1 System Canvas & Surfaces

| Firmware / Design Token | Hex Code | Usage & Visual Role |
| :--- | :--- | :--- |
| `COLOR_BACKGROUND` (`CanvasPureBlack`) | `#000000` | Pitch-black canvas for all three Home views, Status Bar, and Lock/Glance screen. |
| `CardDarkSurface` | `#121212` | Notification/feed cards in `Events` and base `Open Applications` card containers. |
| `CardElevated` | `#1C1C1C` | Pressed states, modal dialogs, and `Clear` / `Close all` pill buttons (`#1E1E1E` idle, `#2E2E2E` pressed). |
| `StatusMenuCurtain` | `#F20A0A0A` | 95% opaque dark translucent overlay for the pull-down Status Menu. |
| `DividerHairline` | `#262626` | `1.dp` hairline borders around notification cards (`12.dp` radius) and menu separators. |

### 4.2 Brand & Interactive Accents

| Firmware / Design Token | Hex Code | Usage & Visual Role |
| :--- | :--- | :--- |
| `COLOR_SELECT` (`NokiaMeeGoBlue`) | `#0072C6` | Primary interactive highlight: active toggle switches, slider progress tracks, active page indicator pill, and focused card borders. |
| `MeeGoCyanGlow` | `#1A9FFF` | Subtle gradient top highlight on active Nokia Blue buttons and incoming call indicators. |
| `PresenceAvailableGreen` | `#4EA81E` | Availability status dot in the Status Menu and active voice call banner. |
| `AlertCrimson` | `#D92B2B` | Destructive actions (`Uninstall`, `Delete`), close badges, and low-battery warnings (`< 15%`). |

### 4.3 Typography & Monochrome Icon Colors

| Firmware / Design Token | Hex Code | Usage & Visual Role |
| :--- | :--- | :--- |
| `COLOR_FOREGROUND` (`InkPrimary`) | `#FFFFFF` | Primary text, app labels, notification titles, active status bar glyphs. |
| `COLOR_SECONDARY_FOREGROUND` | `#999999` | Notification body text, timestamps (`13:57`), and inactive status indicators. |
| `COLOR_INVERTED_FOREGROUND` | `#595959` | Search placeholder text, disabled controls, empty-state captions (`"No open applications"`). |

---

## 5. Typography System (`Nokia Pure` & Tabular Numerals)

Harmattan debuted Dalton Maag's **Nokia Pure** family (`Nokia Pure Text` + tabular numeral cut for clocks/timers).

* **Font Stack in Kotlin:**
  * If bundling `NokiaPureText-Light.ttf`, `NokiaPureText-Regular.ttf`, and `NokiaPureText-Bold.ttf` from the Nokia N9 UX Guidelines Toolkit / firmware `/usr/share/fonts/nokia/`, load them via `FontFamily(...)`.
  * **Legal Open-Source Drop-In:** Bundle **`Ubuntu`** (`Ubuntu-Light.ttf`, `Ubuntu-Regular.ttf`, `Ubuntu-Bold.ttf`) from Google Fonts—Dalton Maag designed Ubuntu alongside *Nokia Pure*, sharing the exact same humanist curves and wide apertures.

| UI Element | Weight | Size (`sp`) | Color | Tracking / Notes |
| :--- | :--- | :--- | :--- | :--- |
| **Lock / Glance Clock** | `Light (300)` | `60.sp` | `#FFFFFF` | Use `fontFeatureSettings = "tnum"` (tabular figures) so minutes never jitter. |
| **Events Date Header** | `Light (300)` | `22.sp` | `#FFFFFF` | Format: `"Today, 13 Dec"` (do **not** duplicate the digital clock below the status bar). |
| **Notification Title** | `Bold (700)` | `14.sp` | `#FFFFFF` | Single line, `TextOverflow.Ellipsis`. |
| **Notification Body** | `Regular (400)` | `13.sp` | `#999999` | Max 2 lines; left-aligned next to `40.dp` squircle icon. |
| **App Grid Label** | `Regular (400)` | `12.sp` | `#E6E6E6` | Centered below `64.dp` icon; `maxLines = 1`, `softWrap = false`. |
| **Status Bar Clock** | `Bold (700)` | `13.sp` | `#FFFFFF` | Tabular numerals (`"tnum"`), right-aligned. |

---

## 6. Iconography & Superellipse Geometry (Anti-"White Squircle" Pipeline)

### 6.1 Exact Nokia N9 Superellipse (Lamé Curve)
Never use `RoundedCornerShape(16.dp)`. Harmattan icons follow a continuous superellipse with zero flat edge segments:
$$\left|\frac{x}{a}\right|^n + \left|\frac{y}{b}\right|^n = 1 \quad (n = 4.15)$$

### 6.2 Kotlin `IconPackEngine` Lighting & White-Background Fix
Modern Android adaptive icons ship with `#FFFFFF` backgrounds that create a harsh white checkerboard on `#000000`. In your Kotlin bitmap generator:
1. **Luminance Check:** Sample the adaptive icon's background layer (or outer perimeter). If `ColorUtils.calculateLuminance(bgColor) > 0.85`, **discard the white background**.
2. **Dark Glass Plate Synthesis:** Fill the superellipse path with a subtle vertical gradient from `#262A30` (top) to `#121417` (bottom).
3. **Foreground Scaling & Drop Shadow:** Draw the foreground glyph centered at **`62%` scale** with a soft downward shadow (`offsetY = 1.5.dp`, `blur = 2.dp`, `#59000000`).
4. **Top-Edge Specular Rim:** Stroke a `1.px` inner highlight along the top curve (`Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent))`) so every icon looks embedded in curved glass.
5. **Notification Badges:** Unread counts render as a `#0072C6` (or `#D92B2B`) pill badge anchored to the top-right corner of the squircle with `11.sp` bold white tabular digits.

---

## 7. Motion Physics & Easing Curves (`libmeegotouchcore` & `MPhysics2DPanning`)

Harmattan's signature feel comes from two mathematical behaviors decoded from `libmeegotouchcore.so`:

1. **`overshotbezier` Curve (Transitions & Curtain):**
   * Fast initial acceleration, a tiny tactile micro-overshoot (`~1.5%`), and velvet deceleration without rubbery bouncing.
   * **Jetpack Compose Approximation:**
     `val MeeGoOvershootEasing = CubicBezierEasing(0.18f, 0.89f, 0.32f, 1.03f)`
     `val MeeGoDecelerateEasing = CubicBezierEasing(0.20f, 0.00f, 0.00f, 1.00f)`
2. **`MPhysics2DPanning` (Kinetic Grid & Feed Scrolling):**
   * High momentum retention with a gentle, damped edge-spring bounce when pulling past the top or bottom of `Applications` or `Events`.
   * **Pull-Down Search Trigger:** Pulling `Applications` downward past `y = 0` by `> 48.dp` snaps open the top search bar (`#141414` pill with `#0072C6` focus stroke) and raises the IME keyboard with `Modifier.imePadding()`.
3. **"Close All" Staggered Cascade (`meegotouchhome.css`):**
   * Tapping `"Close all"` in `Open Applications` dismisses cards sequentially with a **`20 ms` stagger per tile** (`delayMillis = index * 20`), sliding each card upward (`alpha -> 0f`, `translationY -> -80.dp`) over `220 ms`.

---

## 8. Screen-by-Screen Architecture & Android Permissions Map

### 8.1 Global Status Bar (`Height: 28.dp`) & Pull-Down Status Menu
* **Zero Window Leak Rule:** Render the pull-down Status Menu as an in-tree `AnimatedVisibility` `Box` overlay inside the root `Activity` composable (`zIndex = 10f`) rather than a `Dialog` or `ModalBottomSheet` so One UI's native status bar never bleeds through.
* **Status Bar Layout:** Strictly monochrome (`#FFFFFF` active, `#8C8C8C` idle). Left: 5-bar cellular signal, network type (`4G`/`5G`/Wi-Fi), active call/DND/Bluetooth glyph. Right: unread event dot, horizontal pill battery icon, tabular clock (`14:12`).
* **Status Menu Controls (Compact `~35%` screen height):**
  1. **Profile Segmented Pill:** `General` | `Silent` | `Beep` (`AudioManager.ringerMode`).
  2. **Connectivity Toggles:** `Wi-Fi` (displays SSID), `Mobile Data`, `Bluetooth` (uses Shizuku `svc wifi`/`svc data` if authorized, else opens panel).
  3. **Sliders:** `Volume` and `Brightness` (`Settings.System.SCREEN_BRIGHTNESS`) with `#0072C6` progress tracks.

### 8.2 Pane 0: `Events` (Today Feed)
* **Header:** `Today, [Day] [Month]` (`22.sp` Light) + optional compact weather row (`28°C`, monochrome weather icon) + collapsible single-line ongoing system strip (`Charging`, `USB`, `DND`).
* **Media Player Card:** Automatically appears above notifications when `MediaSessionManager` detects active playback (`48.dp` album art squircle, track title, artist, monochrome `Prev` / `Play-Pause` / `Next`).
* **Notification Cards:** `12.dp` corner radius, `#121212` fill, `1.dp` `#262626` border, `SwipeToDismissBox` horizontal flick-to-dismiss, inline `RemoteInput` quick-reply support, and bottom `"Clear"` pill button.

### 8.3 Pane 1: `Applications` (Default Home)
* **Layout:** 4-column `LazyVerticalGrid` (`64.dp` squircle icons, `contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp)`), no folders, continuous vertical scroll.
* **Rearrange Mode:** Long-press enters jiggle/rearrange mode with drag-and-drop persistence (Room/DataStore) and red `X` uninstall badges on user apps.
* **System Gesture Exclusion:** Apply `ViewCompat.setSystemGestureExclusionRects()` along the left and right edges so Android's back-swipe gesture never steals horizontal carousel swipes.

### 8.4 Pane 2: `Open Applications` (Live Multitasking Switcher)
* **Grid Density:** Pinch-to-zoom toggles between **2-column** (`2×2` large cards) and **3-column** (`3×3` compact overview).
* **Live Window Previews (No Root):**
  * **Path A (Standalone `AccessibilityService`):** Enable `android:canTakeScreenshot="true"` in `accessibility_service_config.xml` and call `takeScreenshot()` right before `GLOBAL_ACTION_HOME`. Downscale to `360×640` in an `LruCache<String, ImageBitmap>(15)`.
  * **Path B (Shizuku `shell` UID 2000):** Query `IActivityTaskManager.getTaskSnapshot(taskId, true)` for full system Recents synchronization.
  * **Secure App Fallback (`FLAG_SECURE`):** When banking/DRM apps block screenshots, render a dark `Palette`-tinted card with the app's centered squircle icon, live unread message snippet (from `NotificationListenerService`), and active timestamp (`"Active 2m ago"`).
* **Dismissal:** Flick any card upward (`AnchoredDraggable`) or tap its top-right `X` circle; tap `"Close all"` at the bottom for the `20 ms` staggered exit animation.