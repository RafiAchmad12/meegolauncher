# MeeGo 1.2 Harmattan Launcher (Nokia N9)

A native Android launcher and optional system UI overlay inspired by **Nokia N9's MeeGo 1.2 Harmattan**, built with **Kotlin + Jetpack Compose** (`android/`) after prototyping the visual system in **React + TypeScript + Vite** (`web/`).

## Features

- **3-Pane Infinite Swipe Carousel:** Seamless circular swipe between **Events** (borderless notifications, inline replies, interactive actions, live scrubbable media bar), **Applications** (4-column superellipse `n=4.15` squircles on `#000000` AMOLED glass, live drag-and-drop reorder, IME-aware search), and **Open Applications** (`2×2` / `3×3` pinch-to-zoom switcher with long-press Close Mode).
- **Nokia N9 Bokeh Lock Screen & Glance:** Procedural cyan bokeh wallpaper, double-tap AMOLED Glance standby with burn-in shift, horizontal glass-sheet unlock, per-notification swipe-right direct launch, and swipe-up-and-hold 4-shortcut dock.
- **Harmattan Status Bar & Pull-Down Curtain:** Monochrome top status bar with an in-tree pull-down menu (`General | Silent | Beep`, Wi-Fi/Data/Bluetooth, Brightness & Volume sliders, and optional Knox-safe **Shizuku** integration).
- **Two-Way Banking Safe Mode:** Zero-Accessibility core mode works out of the box using `UsageStatsManager` + `NotificationListenerService`. Optional Accessibility overlay enables live app window snapshots (`Open Applications`) and global status bar, with a 1-tap **Banking Safe** Quick Settings tile / Status Menu toggle (`disableSelf()`) for financial apps.

## Repository Layout

- `android/` — Production Kotlin 2.x + Jetpack Compose launcher (`minSdk 29`, `targetSdk 36`, `0.1.0-harmattan`)
- `web/` — Phase 1 interactive React + TypeScript + Vite prototype
- `docs/` — Design system specifications and Samsung One UI optimization guides

## Build & Install (`android/`)

```bash
cd android
./gradlew lint testDebugUnitTest assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```
