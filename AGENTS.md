# MeeGo 1.2 Harmattan Launcher — Workspace Rules

## Project Strategy (Two-Phase Development)
1. **Phase 1 — React Web Prototype (`web/`):**
   - Build and validate the complete **MeeGo 1.2 Harmattan (Nokia N9)** visual theme, squircle iconography, 3-pane continuous pager, gesture physics, notification/media feed, and pull-down quick-settings curtain in React + TypeScript + Vite.
   - Do **not** implement Android/Kotlin code until the React prototype is reviewed and approved.
2. **Phase 2 — Kotlin / Jetpack Compose Port (`android/`):**
   - Refactor the validated React state models, tokens, and interaction physics into Kotlin 2.x + Jetpack Compose + `WindowManager` overlays targeting Samsung Galaxy A07 (Android 14–16, One UI 7–9), following `docs/meego_harmattan_kotlin_launcher_development_specification.md`.

## Design System Invariants (Nokia N9 Aesthetic)
- **AMOLED True Black:** Primary canvas `#000000`.
- **Card Surface:** `#121212` with `1px`/`1dp` border `#262626`.
- **Translucent Curtain:** `#E60A0A0A` (90% opacity dark overlay).
- **Accent:** `#0072C6` (Nokia MeeGo Cyan-Blue) for active toggles, sliders, and selection highlights.
- **Typography:** Clean humanist sans-serif (`Nokia Pure Text` fallback to `Roboto` / system sans). Strict weight contrast: `300` (Light) for large clocks/headers, `500` (Medium) for app labels and notification titles.
- **N9 Squircle:** Superellipse `|x/a|^4.2 + |y/b|^4.2 = 1` with `1px` top-edge specular inner highlight (`#33FFFFFF` to `#00FFFFFF`).

## Workspace Customizations
- **Skills** (`.agents/skills/`):
  - `meego-design-system`: Visual tokens, squircle geometry, and typography rules.
  - `meego-react-prototype`: Building, running, and verifying the React web prototype.
  - `meego-kotlin-port`: Porting the validated prototype to Kotlin/Compose & Android services.
- **Subagent Roles:**
  - `meego-ui-prototyper`: Implements React components, squircle SVG/Canvas masks, and gesture physics.
  - `meego-qa-verifier`: Runs builds, typechecks, and verifies visual/interaction fidelity against the spec.
  - `meego-kotlin-porter`: Ports validated components to Kotlin/Compose (Phase 2).

## Git Auto-Commit & Conventional Commits
- Automatically create logical git commits after completing each distinct milestone, feature, bugfix, or documentation update (never bundle unrelated changes together).
- Always use **Conventional Commits** (`<type>(<optional-scope>): <imperative summary>`):
  - `feat:` New feature or UI module (e.g., `feat(android): implement IconPackEngine squircle cache`)
  - `fix:` Bug fix (e.g., `fix(overlay): prevent curtain touch passthrough`)
  - `docs:` Documentation & plans (e.g., `docs: add Kotlin port plan for Galaxy A07`)
  - `refactor:` Code restructuring without changing behavior
  - `perf:` Performance, Baseline Profile, or Compose optimization
  - `build:` Gradle, dependencies, SDK, or CI config
  - `chore:` Tooling, `.gitignore`, workspace rules, or skills
- Never commit `node_modules/`, `dist/`, `build/`, `.gradle/`, or `local.properties`.

