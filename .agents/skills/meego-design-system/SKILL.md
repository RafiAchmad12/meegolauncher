---
name: meego-design-system
description: >-
  Nokia N9 MeeGo 1.2 Harmattan visual design tokens, typography hierarchy,
  superellipse squircle math (n=4.2), and AMOLED contrast rules. Use when
  designing or implementing any UI component in React or Kotlin.
---

# MeeGo 1.2 Harmattan Design System

Use these exact tokens across both the React prototype (`web/`) and the Kotlin/Compose app (`android/`).

## Color Palette
- `BackgroundPrimary`: `#000000` (True pitch-black AMOLED canvas)
- `SurfaceCard`: `#121212` with `1px` / `1dp` border `#262626`
- `SurfaceOverlay`: `rgba(10, 10, 10, 0.90)` (`#E60A0A0A`)
- `AccentBlue`: `#0072C6` (Nokia MeeGo Cyan-Blue)
- `TextPrimary`: `#FFFFFF`
- `TextSecondary`: `#9E9E9E`

## Typography
- Font stack: `'Nokia Pure Text', 'Roboto', 'Inter', system-ui, sans-serif`
- **Strict Weight Contrast:**
  - Large clock & pane headers: `font-weight: 300` (`FontWeight.Light`)
  - App labels, notification titles, active controls: `font-weight: 500` (`FontWeight.Medium`)

## The N9 Squircle (`n ≈ 4.2`)
All app icons must be clipped to the continuous superellipse:
$$|x/a|^{4.2} + |y/b|^{4.2} = 1$$
- Include a subtle top-edge specular inner highlight: `1px` vertical linear gradient from `#33FFFFFF` (top) to `#00FFFFFF` (bottom/middle).
- Scale foreground artwork inside the squircle by `1.15x` to eliminate padding rings.
