# MeeGo 1.2 Harmattan Walkthrough Analysis, Android 16 / One UI 8.5 Feasibility & 10/10 UX Upgrade Blueprint

> **Source Analyzed:** `docs/references/YTSave.to_YouTube_Media_46SL2W_5F9g_MeeGo-Harmattan-and-Swipe-UI-Walkthrough_001_360p.mp4` (Real Nokia N950 / MeeGo 1.2 Harmattan hardware walkthrough, 05:11)  
> **Target Device:** Samsung Galaxy A07 (`SM_A075F`, `720 × 1600`, `300 dpi`, Android 16 / API 36, One UI 8.5, non-rooted, Knox-safe)  
> **Status:** Pre-Implementation Research & Audit Report (No Kotlin code modified yet)

---

## 1. Frame-by-Frame Extraction from the Real MeeGo Harmattan Video

Studying the real hardware walkthrough (`00:00–05:11`) reveals **why MeeGo felt magical and tactile** — and why static dark-mode Compose layouts feel like a 3/10 imitation without its choreography:

### 1.1 Lock Screen & Wake Mechanics (`00:40–01:25`)
* **Double-Tap Wake (`00:40`):** Wakes cleanly from pitch-black AMOLED into an atmospheric dark cyan/blue bokeh wallpaper (not a lifeless empty black screen) with a crisp Light-weight clock (`7:09 PM`) and date (`Sunday, September 11`) anchored at the top.
* **Rigid Glass-Sheet Unlock (`00:50–00:53`):** Sliding horizontally peels the entire lock screen off as a rigid sheet **directly revealing the live Applications grid already rendered underneath**, tracking the finger 1:1.
* **Direct Swipe-from-Notification (`01:00–01:05`):** A translucent dark bar at the bottom (`2 new messages`) lets you swipe sideways **starting on that notification bar** to unlock straight into the Messages app.
* **Swipe-Up-and-Hold Shortcuts Curtain (`01:11–01:21`):** Dragging the lock screen upward ~25% and pausing reveals 4 quick-launch squircles (`Phone`, `Camera`, `Web`, `Messages`) sitting beneath the lock sheet; tapping/releasing launches Camera immediately.

### 1.2 The Signature "Swipe" App Exit (`01:25–01:45`, `02:18`, `03:48`)
* **Sideways Bezel Swipe (`01:34–01:39`):** Swiping left/right from the outer bezel inside any active app slides the live app window off horizontally 1:1, revealing the Home carousel beneath and minimizing the app into `Open Applications`.
* **Top-to-Bottom Swipe to Close (`01:39–01:41`):** Swiping downward from the top edge shrinks and drops the app off the bottom, closing it completely rather than backgrounding it.

### 1.3 Applications Grid & True Drag-and-Drop Rearrange (`01:46–03:26`)
* **Pure Floating Squircles (`00:52`, `01:48`):** Zero headers, zero bottom page dots, zero web-style buttons. Only 4 columns of shaded squircles + crisp 1-line labels floating on pure `#000000` glass.
* **Razor-Thin Right-Edge Scrollbar (`00:52`, `01:48`, `02:27`):** A `~2dp` translucent white vertical scrollbar appears along the far right edge strictly while scrolling and fades cleanly when idle.
* **Real Drag-and-Drop Edit Mode (`03:06–03:25`):**
  * Long-pressing an icon slightly dims the background grid, lifts the held icon under the finger, shows red `✕` badges in the top-right of removable apps, and places a single clean **`Done`** control at the **bottom** (no bulky top toolbar).
  * Dragging the held icon physically moves it across the grid while neighboring icons **smoothly reflow in real time** around it.

### 1.4 Open Applications Multitasking Switcher (`03:56–04:12`, `04:39–04:44`)
* **Tight Edge-to-Edge Live Window Grid (`03:57–04:02`):** Live app windows sit cleanly in a `2×2` grid with minimal `~6–8dp` gutters — **zero redundant icon+label footers underneath every card** and **zero permanent `✕` circles cluttering every preview**.
* **Continuous Pinch-to-Zoom Morph (`04:03–04:10`):** Pinching smoothly transitions the grid from `2×2` (4 large live windows) to `3×3` (9 compact windows) while preserving effortless vertical scrolling through all open apps.
* **Dedicated Close Mode:** Closing is intentional (long-press to reveal `✕` badges + `"Close all"`, or top-down swipe from inside an app), eliminating accidental dismissals while scrolling.

### 1.5 Events View (`04:12–04:30`)
* **Borderless Editorial Feed on `#000000`:** Top header shows large Light day (`Sunday`) + muted full date (`September 11, 2011`) on the left.
* **No Chunky Grey Boxes:** Notifications and feed items sit directly on pitch-black `#000000` with left `40dp` icon/avatar, bold sender/title, crisp multi-line copy, and inline square/landscape photo attachments (`04:15–04:28`), separated by generous clean spacing and subtle hairlines.

---

## 2. Brutal Audit: Why Our Current Build Feels 3/10

Inspecting our current Kotlin codebase against the real walkthrough exposed **6 concrete root causes** of the 3/10 feel:

| # | Root Cause in Current Code | Exact Location | Why It Destroys the Feel |
| :--- | :--- | :--- | :--- |
| **1** | **Unconditional 60–120fps Recomposition Bug in Applications** | `ApplicationsPane.kt` (`rememberInfiniteTransition` + `wobbleAngle` evaluated unconditionally even when `rearrangeMode == false`) | Forces `ApplicationsPane` to recompose on **every single frame**, causing visible scroll lag/jank on the Galaxy A07! |
| **2** | **Dead, Zero-Motion App Launches & Taps** | `AppRepository.kt` (`startMainActivity(component, user, null, null)`) + `ApplicationsPane.kt` | Passing `null` source bounds/options causes generic Android hard-cut launches instead of zooming out from the squircle icon; icons also lack press-scale (`0.92f`) tactile depression on touch. |
| **3** | **Clunky "Tap-to-Swap" Edit Mode Instead of True Drag-and-Drop** | `ApplicationsPane.kt` (`selectedToSwapId` + top edit banner) | Feels like an admin form instead of MeeGo's fluid live drag-and-drop with `Modifier.animateItem()` reflow and bottom `"Done"`. |
| **4** | **Static Boxed Cards & Visual Clutter** | `EventsPane.kt` (grey `#121212` boxes on every item), `OpenAppsPane.kt` (permanent `✕` circles + icon/label footers under every card), `MeeGoHomeScreen.kt` (bottom indicator dots) | Looks like a generic Android dark app rather than pure borderless N9 floating glass. |
| **5** | **No Real-Time Exit-App "Swipe" Feel** | `MeeGoSystemOverlayService.kt` | Exiting third-party apps relies on One UI's stock gesture bar, missing Harmattan's signature horizontal bezel-swipe-to-minimize animation. |
| **6** | **Plain Black Lock Screen Missing N9 Interactions** | `MeeGoLockActivity.kt` | Missing bokeh lock wallpaper, swipe-up-and-hold 4-shortcut reveal, and swipe-directly-from-notification bar to jump into that app. |

---

## 3. Android 16 & Samsung One UI 8.5 Feasibility Matrix (Non-Root, Knox-Safe)

Before writing code, here is the honest technical truth of what **works 100% natively**, what requires **smart engineering workarounds**, and what **Android 16 / One UI 8.5 strictly restricts** without root:

### 3.1 Positives — What We CAN Deliver at 95–100% True MeeGo Fidelity
1. **Butter-Smooth 60/120Hz Home Carousel & Grid:**
   * Removing the unconditional `wobbleAngle` animation bug, pre-warming `IconPackEngine` memory cache, using `Modifier.animateItem()` + `graphicsLayer` transforms, and bundling a **Baseline Profile** + R8 release build will make the 3-pane carousel and Applications grid rock-solid smooth on Galaxy A07.
2. **Spatial App Launch Zoom (`ActivityOptions.makeClipRevealAnimation`):**
   * Android natively supports `ActivityOptions.makeClipRevealAnimation(view, x, y, w, h)` / `makeScaleUpAnimation` passed directly into `LauncherApps.startMainActivity(component, user, sourceBounds, optsBundle)`! Apps will visibly bloom right out of the tapped squircle.
3. **True Drag-and-Drop Applications Rearrange + Thin Right Scrollbar:**
   * 100% feasible in Jetpack Compose (`LazyVerticalGrid` pointer drag + `Modifier.animateItem()` + lifted floating dragged icon overlay + bottom `"Done"` button + custom `2.dp` fading right-edge scrollbar).
4. **Edge-to-Edge Live Snapshot Open Applications (`2×2` ↔ `3×3` Animated Pinch + Long-Press Close Mode):**
   * `AccessibilityService.takeScreenshot()` (Android 11+) already works on your Galaxy A07 (`Fine Lock`, `Instagram`, `WhatsApp` captured live!) and now scales at exact `720×1600` (`9:20`) proportions. Removing permanent footers/`✕` clutter and using long-press Close Mode + smooth `animateItem()` pinch morph makes Pane 2 feel genuinely like the N9!
5. **Authentic Borderless Events Feed & ~35% Status Menu:**
   * Borderless `#000000` feed with real app icons, sender avatars, inline photos (`EXTRA_PICTURE`), `RemoteInput` direct-reply, collapsible system strip, and zero-leak in-tree `#F20A0A0A` Status Menu (`overshotbezier` curve).
6. **Signature In-App Side-Edge "Swipe" Overlay (Non-Root Breakthrough!):**
   * Using thin, non-intrusive edge trigger zones in `MeeGoSystemOverlayService` (only `~16dp` wide along left/right bezels while inside third-party apps), dragging inward captures the live screen (`takeScreenshot()`), overlays that live frame as a shrinking/sliding glass sheet tracking your finger 1:1 across `#000000`, and triggers `GLOBAL_ACTION_HOME` cleanly at release — recreating the **signature N9 horizontal app-exit swipe** on non-rooted Android!
7. **Authentic N9 Lock Screen & Glance (`MeeGoLockActivity`):**
   * Atmospheric dark cyan bokeh lock wallpaper, swipe-directly-from-notification bar to open that app, swipe-up-and-hold 25% to reveal 4 quick shortcuts underneath, rigid glass-sheet slide-off unlock, and burn-in-shifting AMOLED Glance standby.

### 3.2 Caveats & Hard Android 16 / One UI 8.5 Restrictions (Honest Trade-Offs)
| Platform Restriction | Why It Exists on Android 16 / One UI 8.5 | Practical Mitigation (Non-Root, Knox-Safe) |
| :--- | :--- | :--- |
| **Stock Home Gesture Hand-Off Delay** | Android's `GestureNavContract` / `RemoteAnimation` is locked to One UI Home (`com.sec.android.app.launcher`). True system-level integration requires root (`QuickSwitch`). | Turn One UI Gesture Hint **OFF** and use our **Side-Edge Swipe Overlay** (or Samsung *One Hand Operation+*) to return Home cleanly with zero bottom-bar confusion. |
| **Secure Keyguard (PIN / Biometrics)** | Third-party apps cannot bypass or replace Android's secure lock screen. | `MeeGoLockActivity` renders over the lock screen (`showWhenLocked`) and invokes `requestDismissKeyguard()` cleanly upon unlock. If device lock is set to "Swipe" or Extend Unlock, unlock is 1-step seamless; with PIN/Biometrics, Android prompts for unlock right after the N9 swipe. |
| **Protected Apps (`FLAG_SECURE`) in Snapshots** | Banking/DRM apps block `AccessibilityService.takeScreenshot()` (`ERROR_TAKE_SCREENSHOT_SECURE_WINDOW`). | Automatic graceful fallback to Palette-tinted dark glass card + squircle icon + live notification snippet. |
| **True Process Force-Stop & Silent Wi-Fi/Data Toggles** | Android forbids non-system apps from force-stopping foreground/recent tasks (`killBackgroundProcesses` only clears cached empty processes) and blocks silent Wi-Fi/Data toggles. | Add optional **Shizuku (`dev.rikka.shizuku`, UID 2000)** bridge: silently runs `svc wifi`, `svc data`, `svc bluetooth`, and `am force-stop <pkg>` with zero root and Knox intact; falls back cleanly to system panels when Shizuku isn't running. |
| **One UI Background Sleep & Accessibility Overhead** | One UI kills background services aggressively; heavy accessibility event masks add frame jank. | Keep `canRetrieveWindowContent="false"`, `typeWindowStateChanged` only, set Battery → **Unrestricted** + **Never auto sleeping apps**, and compile a release **Baseline Profile**. |

---

## 4. Proposed Upgrade Roadmap (From 3/10 → 9.5/10 True Harmattan)

Once you approve this analysis, we will execute the overhaul in 4 focused, testable milestones (with Git auto-commits and live Galaxy A07 verification after each):

1. **Milestone 1 — Performance & Tactile Core (Fix the Lag First):**
   * Fix the `wobbleAngle` 60fps recomposition bug in `ApplicationsPane.kt` (isolate infinite animation strictly inside `if (rearrangeMode)`).
   * Pre-warm `IconPackEngine` on startup; eliminate per-frame allocations.
   * Add tactile icon press-scale (`0.92f` + subtle spring) and `ActivityOptions.makeClipRevealAnimation` spatial app launches from exact squircle bounds.
   * Add the razor-thin `2.dp` fading right-edge scrollbar (`ApplicationsPane` & `EventsPane`).
   * Remove bottom carousel indicator dots for pure full-bleed N9 black glass.
2. **Milestone 2 — True Drag-and-Drop Applications & Borderless Editorial Events:**
   * Replace tap-to-swap in `ApplicationsPane` with real live finger drag-and-drop (`animateItem()` neighbor reflow, background dim, red `✕` badges, bottom `"Done"` button).
   * Redesign `EventsPane` to the real N9 borderless `#000000` feed from `04:12–04:29` (large Light day + muted full date, no chunky grey boxes, crisp hairlines, inline photo previews, smooth swipe-to-dismiss).
3. **Milestone 3 — True Edge-to-Edge Open Applications & N9 In-App Side-Edge Swipe:**
   * Strip redundant footers and permanent `✕` clutter from `OpenAppsPane` so `2×2` / `3×3` live `9:20` snapshots fill the screen edge-to-edge (`6.dp` gutters, animated `animateItem()` pinch morph, long-press Close Mode with red `✕` + `"Close all"` 20ms cascade).
   * Add optional **N9 Side-Edge Swipe Overlay** in `MeeGoSystemOverlayService` (slide active app horizontally off-screen -> Home, or swipe down from top edge -> close) toggleable in Harmattan Settings.
4. **Milestone 4 — Authentic N9 Bokeh Lock Screen & Optional Shizuku Bridge:**
   * Upgrade `MeeGoLockActivity` with dark cyan Harmattan bokeh wallpaper, translucent bottom notification bar (swipe sideways directly from notification to launch that app!), swipe-up-and-hold 25% shortcut dock reveal (`Phone`, `Camera`, `Web`, `Messages`), and rigid glass-sheet unlock.
   * Wire optional Shizuku bridge (`svc wifi`/`svc data`/`am force-stop`) + Baseline Profile release build benchmark.
