# MeeGo 1.2 Harmattan (Nokia N9) — Complete UI/UX Design Bible for AI Agents

> **Purpose of this Document:** AI coding agents often hallucinate generic "dark mode Material Design" or "iOS" layouts when asked to build a MeeGo theme. MeeGo 1.2 Harmattan (shipped exclusively on the Nokia N9 and N950 in 2011) has a radically distinct, hardware-coupled visual language called **"Swipe"**. Use this specification as the strict visual and behavioral source of truth.

---

## 1. Core Design Philosophy ("Hardware Meets Software")
* **Zero-Button Spatial Continuity:** The Nokia N9 had zero front navigation keys (no Back, Home, or Recents buttons) and a curved glass display blending seamlessly into a unibody polycarbonate bezel. Every UI element is designed to feel like it floats directly on pitch-black glass with no hard edges.
* **Two-Axis Navigation Model:**
  * **Horizontal Axis (`Left <-> Right`):** Changes *Context* (switches between the three system home views, or swipes an active app away to the home screen).
  * **Vertical Axis (`Up <-> Down`):** Navigates *Content* within the current view (scrolls lists, scrolls the app grid, or pulls down the Status Menu).
* **Infinite Carousel Loop:** Unlike modern Android launchers that stop at the left and right edges, MeeGo's three home panes (`Events`, `Applications`, `Open Applications`) form a **continuous circular loop**—swiping right past `Open Applications` wraps smoothly back into `Events`.

---

## 2. Color System & Surface Hierarchy
MeeGo 1.2 Harmattan was built specifically for an AMOLED screen (`854x480` on the N9) where black pixels turn off completely to blend into the black glass bezel.

### 2.1 System Canvas & Surfaces
| Token Name | Hex Code | Usage & Visual Role |
| :--- | :--- | :--- |
| `CanvasPureBlack` | `#000000` | Primary background for all three Home views (`Events`, `Applications`, `Open Applications`), Status Bar, and Lock Screen. **Never use dark gray (`#121212`) as the main wallpaper.** |
| `CardDarkSurface` | `#141414` | Notification cards in `Events`, modal dialogs, and app switcher card frames. |
| `CardElevated` | `#1F1F1F` | Pressed/active states of cards, context menus, and bottom toolbars inside apps. |
| `StatusMenuCurtain` | `#F2080808` | 95% opaque near-black overlay for the pull-down Status Menu curtain. |
| `DividerHairline` | `#262626` | `1.dp` horizontal separators between notification items and settings rows. |

### 2.2 Brand & Accent Colors
| Token Name | Hex Code | Usage & Visual Role |
| :--- | :--- | :--- |
| `NokiaMeeGoBlue` | `#0072C6` | Primary interactive accent: active toggle switches, slider progress tracks, text selection handles, and focus highlights. |
| `MeeGoCyanGlow` | `#1A9FFF` | Subtle highlight gradient edge on active buttons and incoming call indicators. |
| `NotificationBadgeGreen` | `#4EA81E` | Presence indicator ("Available" dot in Status Menu) and active call bar. |
| `AlertCrimson` | `#D92B2B` | Destructive actions ("Delete", "Uninstall"), missed call accents, and low-battery warnings (`<15%`). |

### 2.3 Typography Colors
| Token Name | Hex Code | Usage & Visual Role |
| :--- | :--- | :--- |
| `InkPrimary` | `#FFFFFF` | App labels, notification titles, primary clock digits, active tab text. |
| `InkSecondary` | `#999999` | Notification body snippets, timestamps, subtitles, inactive icon tints. |
| `InkMuted` | `#595959` | Placeholder search hints, disabled controls, empty-state captions (e.g., *"No open applications"*). |

---

## 3. Typography System (`Nokia Pure Text`)
MeeGo 1.2 Harmattan was the debut OS for Dalton Maag's **Nokia Pure** typeface—a clean, wide-aperture humanist sans-serif designed for instant glanceability on mobile screens.

### 3.1 Font Family & Fallback Strategy
* **Primary Font:** `Nokia Pure Text` (Weights: `Light (300)`, `Regular (400)`, `Bold (700)`).
* **Fallback Stack (if font files are not bundled):** `Roboto` or `Noto Sans` with slight positive letter spacing (`+0.015.em`) to mimic Nokia Pure's wide horizontal rhythm.

### 3.2 Type Scale & Hierarchy
| Element Role | Weight | Size (`sp`) | Color | Notes |
| :--- | :--- | :--- | :--- | :--- |
| **Lock / Events Clock** | `Light (300)` | `56.sp` – `64.sp` | `#FFFFFF` | Ultra-clean thin numerals (`HH:mm`), tight line-height, no drop shadow. |
| **View Header Title** | `Light (300)` | `26.sp` | `#FFFFFF` | Used at top of `Events` ("Events") or in-app header bars. |
| **Notification Title** | `Bold (700)` | `15.sp` | `#FFFFFF` | Sender name or app title; single line with ellipsis (`TextOverflow.Ellipsis`). |
| **Notification Body** | `Regular (400)` | `14.sp` | `#999999` | Max 2 lines in feed; clean left alignment next to `40.dp` app squircle. |
| **App Grid Icon Label** | `Regular (400)` | `12.sp` | `#FFFFFF` | Centered below icon; max 1 line (`maxLines = 1`, `softWrap = false`) to preserve vertical rhythm. |
| **Status Bar Clock** | `Bold (700)` | `13.sp` | `#FFFFFF` | Crisp, high-contrast status bar readout. |

---

## 4. Iconography & The N9 Squircle Geometry
The iconic look of MeeGo Harmattan comes from **icon uniformity**. Unlike classic Android's chaotic freeform silhouettes, every single app icon on the N9 sits inside an identical continuous superellipse (**Squircle**) with rich internal shading.

### 4.1 Mathematical Geometry (Lamé Curve / Superellipse)
Do **NOT** use a standard `RoundedCornerShape(16.dp)`. A rounded rectangle has flat straight edges that suddenly snap into circular arcs—that looks like modern Samsung One UI, **not** MeeGo.
* **Formula:**
  $$\left|\frac{x}{a}\right|^n + \left|\frac{y}{b}\right|^n = 1 \quad \text{where } n = 4.0 \text{ to } 4.2$$
* **Visual Effect:** The curve starts gently near the center of each side and flows continuously through the corners with zero straight segments, mirroring the physical silhouette of the Nokia N9 chassis.

### 4.2 Icon Layering & Lighting (Subtle Tactile Depth)
MeeGo icons are **not** flat Material symbols, nor are they heavy glossy iOS 6 bubbles. They use **micro-tactile shading**:
1. **Base Gradient:** Subtle vertical linear gradient (`10%` lighter at top, `10%` darker at bottom) on solid backgrounds.
2. **Top Rim Specular Highlight:** A `1.px` inner stroke along the top curve (`#40FFFFFF` fading to `#00FFFFFF` halfway down) that makes the icon catch light like smooth matte polycarbonate.
3. **Foreground Symbol:** Centered glyph occupying `~62%` of the squircle width, cast with a soft downward inner/drop shadow (`offsetY = 1.dp`, `blur = 2.dp`, `#4D000000`).
4. **System Monochrome Icons (Status Bar & Toolbars):** Pure flat `#FFFFFF` or `#999999` vector strokes (`2.dp` stroke weight, rounded caps).

### 4.3 Grid Proportions (Nokia N9 Floating Ratio)
* **Columns:** Strictly **4 columns** in portrait (`6 columns` in landscape).
* **Icon Size:** `64.dp x 64.dp` on modern `360dp–412dp` wide screens.
* **Spacing:** Generous breathing room (`horizontalArrangement = Arrangement.SpaceEvenly`, `verticalArrangement = Arrangement.spacedBy(18.dp)`). The icons must look like floating pebbles on black glass, never packed tightly together.
* **No Folders:** Original MeeGo 1.2 Harmattan had **no folders** in the Applications grid—just a single, uninterrupted vertical scrolling sheet of squircles.

---

## 5. Screen-by-Screen UX Breakdown

### 5.1 Top Status Bar (`Height: 28.dp`)
* **Appearance:** Solid `#000000` background.
* **Layout (Left to Right):**
  * **Left Cluster:** Cellular signal bars (5 crisp vertical bars), Network type badge (`3G` / `4G` / `5G` or Wi-Fi arcs), active call/GPS/Bluetooth small monochrome glyphs.
  * **Right Cluster:** Unread notification indicator dot (if unread items exist in `Events`), Battery icon (horizontal pill outline with solid fill inside; turns green while charging), Digital Clock (`HH:mm`).
* **Interaction:** Tapping or dragging downward anywhere on the Status Bar pulls down the **Status Menu Curtain**.

### 5.2 Pull-Down Status Menu Curtain
When pulled down from the top edge over any screen or foreground app:
1. **Top Row — Quick Profile & Connectivity:**
   * **Availability / Profile Selector:** Pill button showing current state (`Ringing`, `Silent`, `Beep`) with instant toggle.
   * **Connectivity Row:** Clean horizontal toggle tiles for `Wi-Fi` (shows connected SSID), `Mobile Data`, and `Bluetooth`—highlighted with `#0072C6` when active.
2. **Middle Row — Volume & Brightness Sliders:**
   * Horizontal slider tracks with circular thumb handles (`#0072C6` active track, `#333333` inactive track).
3. **Bottom Section — Mini Events Preview:**
   * Compact list of recent unread notifications; tapping any item opens that app or jumps to the `Events` view.

### 5.3 The Three Home Views (Circular Swipe Loop)

#### View 1: `Events` (Left Pane)
* **Role:** Combines Android's notification shade, missed calls, and live widgets into one calm, pitch-black dashboard.
* **Layout (Top to Bottom):**
  1. **Header Area:** Large thin digital clock (`56.sp`), current day & date (`Sunday, 13 Dec`), and optional minimal weather line (`28°C Partly Cloudy`).
  2. **Media Controller Card (Conditional):** Appears automatically when music/media is playing. Displays `48.dp` album art squircle, track title, artist, and crisp monochrome `Previous`, `Play/Pause`, `Next` buttons.
  3. **Chronological Notification Feed:** Each notification is a clean `#141414` rounded-squircle card (`cornerRadius = 14.dp`) containing:
     * Left: `40.dp` app squircle icon.
     * Center: Bold sender/app title + 2-line preview text.
     * Right: Relative timestamp (`2m`, `14:20`).
  4. **Clear All Button:** Minimal `#1F1F1F` pill button at the bottom of the feed labeled `"Clear"`.
* **Gestures:** Swipe card horizontally to dismiss; tap card to launch target app.

#### View 2: `Applications` (Center / Default Pane)
* **Role:** The primary app launcher.
* **Layout:**
  * Full-bleed `#000000` vertical scrolling 4-column grid of `64.dp` squircle icons + `12.sp` single-line labels.
  * **Hidden Pull-Down Search:** Pulling down past the top scroll limit (`overscroll`) reveals a sleek dark search input bar (`"Search applications"`) with live instant filtering and auto-focused keyboard.
  * **Edit / Rearrange Mode:** Long-pressing any icon enters wobble/rearrange mode where icons can be dragged to reorder and a small red `X` badge appears on uninstallable user apps.

#### View 3: `Open Applications` (Right Pane — Multitasking Switcher)
* **Role:** Visual live task switcher (identical in spirit to webOS cards, arranged in a grid).
* **Layout:**
  * Displays running/recent apps as live preview cards (`aspectRatio = 9f / 16f` or `3f / 4f`) with the app's small squircle icon and title centered directly beneath each card.
  * **Pinch-to-Zoom Density Toggle:**
    * **Pinch Out (2-Column Mode):** Large, readable live app thumbnails (`2x2` visible at once).
    * **Pinch In (3-Column Mode):** Compact overview grid (`3x3` visible at once) for heavy multitaskers.
  * **Closing Apps:**
    * Each card displays a subtle top-right close button (`X` inside a dark circle) when tapped/held, **OR** the user can flick any card upward (`velocityY < -1200.dp/s`) to dismiss it smoothly.
    * Bottom `"Close all"` pill button clears all recent tasks.

### 5.4 The Signature "Swipe" Gesture (Exiting Foreground Apps)
* **Visual Signature:** When the user starts dragging inward from any outer screen edge while inside a full-screen app, the entire app window shrinks slightly (`scale = 0.94f`), gains rounded squircle corners (`24.dp`), and slides across the `#000000` background—revealing the underlying Home view (`Applications` or `Open Applications`) beneath it.
* **Threshold:** Releasing past `30%` of screen width or exceeding a horizontal flick velocity completes the transition and minimizes the app into `Open Applications`.

### 5.5 Lock Screen & AMOLED "Glance" Standby
* **Standby / Glance Screen:** On `#000000` pitch black, displays a dim white (`#B3FFFFFF`) minimal digital clock and small monochrome icons for missed calls/messages—shifting position by a few pixels every minute to prevent AMOLED burn-in.
* **Active Lock Screen:**
  * Wakes to show bright `#FFFFFF` large `Light` clock (`64.sp`), full date, and up to 3 compact notification preview rows.
  * **Unlock Gesture:** Swipe horizontally or vertically anywhere on the screen (`dragDistance > 120.dp`); the lock layer slides cleanly off-screen with a decelerating cubic curve (`FastOutSlowInEasing`), directly revealing the last active Home view.

---

## 6. Motion, Animation & Haptic Rules
* **Curve Philosophy:** MeeGo animations are **snappy, weighted, and frictionless**—never bouncy or cartoonish.
  * Use `CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)` (fast departure, smooth velvet deceleration) for page swipes and curtain drops.
  * Avoid high-bounce springs (`dampingRatio < 0.85f` feels wrong for Nokia N9; keep `dampingRatio = 0.92f`, `stiffness = Spring.StiffnessMediumLow`).
* **Haptic Micro-Feedback:**
  * Trigger `HapticFeedbackConstants.CLOCK_TICK` when crossing the edge-swipe threshold, snapping into rearrange mode, or toggling switches in the Status Menu.