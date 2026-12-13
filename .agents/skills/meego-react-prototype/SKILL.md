---
name: meego-react-prototype
description: >-
  Workflow for building, running, and verifying the interactive MeeGo 1.2
  Harmattan React + Vite web prototype in web/ before porting to Kotlin.
---

# MeeGo React Web Prototype Workflow

## Directory & Stack
- Location: `web/`
- Stack: React 19 + TypeScript + Vite + CSS (zero heavy UI libraries; custom AMOLED theme matching `meego-design-system`).

## Required Interactive Features
1. **Phone Frame & AMOLED Canvas (`#000000`):**
   - Responsive mobile viewport (e.g., `390x844` centered frame on desktop, full-bleed on mobile) with optional device bezel toggle.
2. **Global Status Bar & Pull-Down Curtain:**
   - Top status bar strip (`#000000`): signal, Wi-Fi/5G, unread notification dot, `HH:mm` clock, battery percentage + N9 battery pill.
   - Drag/click down on the status bar to slide down the `#E60A0A0A` Quick-Settings Curtain with 4 toggles (Ringer/Silent, Wi-Fi, Bluetooth, Flashlight), brightness slider (adjusts screen overlay brightness), and compact unread notifications.
3. **Three-Pane Continuous Horizontal Pager:**
   - **Pane 0 — Events (Left):** Large Light-weight clock, date, weather summary, active media playback card (play/pause/skip), and chronological notification cards with swipe-right-to-dismiss and inline quick-reply.
   - **Pane 1 — Applications (Center / Default):** 4-column continuous vertical grid of N9 squircle icons, pull-down-to-reveal search pill with instant fuzzy filtering, and long-press/right-click context menu (`App Info`, `Uninstall`, `Pin to Top`).
   - **Pane 2 — Open Applications Switcher (Right):** Live app cards, toggleable 2-column vs. 3-column overview (button/pinch simulation), and upward flick/drag to close/kill cards.
4. **Edge-Swipe & Bottom-Edge Navigation:**
   - Smooth horizontal drag/swipe between `Events <-> Applications <-> Open Applications`.
   - Bottom-edge upward swipe indicator to return to `Applications` or toggle `Open Applications`.

## Verification
1. Run `npm run build` in `web/` and verify zero TypeScript or bundler errors.
2. Start `npm run dev` and inspect the rendered UI in a browser.
