---
name: meego-kotlin-port
description: >-
  Procedure for refactoring the validated React web prototype into the native
  Android Kotlin 2.x + Jetpack Compose launcher and system UI overlay. Use only
  after Phase 1 (React prototype) is approved.
---

# MeeGo Kotlin / Jetpack Compose Porting Guide

Refer to `docs/meego_harmattan_kotlin_launcher_development_specification.md` for full Android API details.

## Phase Mapping (React -> Kotlin)
- `State` / hooks in `web/src/` -> MVI `StateFlow` ViewModels in Kotlin.
- SVG/Canvas squircle mask -> `IconPackEngine` (`128x128` `ARGB_8888` `Bitmap` + `Canvas` `Path` superellipse `n=4.2` + `LruCache` + `cacheDir/squircles/`).
- 3-Pane Pager -> `MainActivity` (`CATEGORY_HOME`) + `HorizontalPager` + `WindowInsetsControllerCompat`.
- Events & Media -> `MeeGoNotificationListener` (`NotificationListenerService`) + `MediaSessionManager`.
- Status Bar & Curtain -> `MeeGoSystemOverlayService` (`AccessibilityService` with `TYPE_ACCESSIBILITY_OVERLAY`, `accessibilityEventTypes="0"`, `canRetrieveWindowContent="false"`).
- Optional Shizuku -> `dev.rikka.shizuku` for silent `svc wifi` / `svc data` toggles.
