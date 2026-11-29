# DUOLIO `v0.25` — ENGINEERING PRD & MASTER ARCHITECTURE FLOOR PLAN (REV 2 — SINGLE SOURCE OF TRUTH)

> **STRICT ARCHITECTURAL HANDOVER FOR LOCAL CODING AGENT (ANTIGRAVITY / GEMINI 4 HYDROGEN)**
> - **Revision Status:** **Rev 2 (Zero-Contradiction Single Source of Truth)** — All 18 audit fixes merged across Sections 0–13.
> - **Workspace Root (WSL2 Ubuntu 26.04):** `/home/eon/foloito`
> - **Target Release Artifact:** `app/build/outputs/apk/release/Duolio-v0.25-release.apk`
> - **Identity & Signing Invariants (NEVER MODIFY):**
>   - `applicationId = "com.duolio.launcher"` (standalone side-by-side install alongside upstream Folio)
>   - `namespace = "com.mccal.folio"` & Kotlin package **`package com.mccal.folio`** (ALL new `v0.25` Kotlin files MUST live strictly in `package com.mccal.folio` — ZERO invented subpackages!)
>   - `versionName = "0.25"`, `versionCode = 102025` (strict monotonic increment above `v0.24`'s `102024`)
>   - Out-of-repo persistent release keystore: `$HOME/.duolio-keys/duolio-release.jks` loaded via `source "$HOME/.duolio-keys/release-env.sh"`
>   - `debuggable = false` in release build; ZERO `"Folio"` user-facing strings anywhere (`en`, `ko`, `zh-Hans`).
> - **Target Hardware & Visual Baseline:** Standard non-foldable AOSP slab phone, Android 13–16 (SDK 33–36), 120Hz OLED, live Android System Wallpaper (`windowShowWallpaper = true`, including bright pastel anime wallpapers with `luminance > 0.75`), 3rd-party **Clear Liquid Glass** icon pack (**NEVER tinted AND NEVER clipped by default!**), flush right-edge Side Bar (`sideBarEdgeBufferDp = 0f`), zero Control Center / zero live Dynamic Island.

---

## 0. EXECUTIVE MANDATE, NON-NEGOTIABLE GUARDRAILS & 3-BATCH EXECUTION PLAN

### 0.1 Mandatory Pre-Flight: MCP `context7` Verification of `styropyr0/PrismalAGSL`
Before writing a single line of glass shader code in **Batch 1**, Antigravity **MUST** query MCP `context7` for library **`/styropyr0/prismalagsl`** (`https://github.com/styropyr0/PrismalAGSL`) to verify:
1. Exact Maven/Gradle coordinate, version, and Jetpack Compose API signatures for `PrismalGlassPipeline.Liquid` (SDK 33+), `rememberPrismalBackdrop()`, `Modifier.prismalBackdrop(...)`, `Modifier.drawPrismalGlass(...)`, `PrismalRoundedRectangle`, `PrismalCapsule`, and `PrismalGlass.supportsAgslEffects`.
2. **Shader–Squircle Synchronization Check (Fix #6):** Verify whether PrismalAGSL exposes a custom `Shape`, `cornerSmoothing`, or superellipse parameter directly in its AGSL SDF uniform set, or takes `cornerRadius: Dp` with shape-aligned clip bounds. Feed unified `(cornerRadius, cornerCurvature)` from `LocalCornerCurvature` into Compose `ContinuousSquircleShape`, `duolioGyroSpecularRim`, AND PrismalAGSL so the optical meniscus, clip boundary, and specular rim remain **100% locked together**.
3. **ZERO Legacy Fake Frosted-Glass Fog:** Do NOT keep `v0.24`'s bluish milky blur overlay. `Duolio v0.25` MUST render **PrismalAGSL's crystal-clear neutral center + bulging bubbling curved optical rim** (reference: `styropyr0/PrismalAGSL` README screenshots).

### 0.2 Hard 120Hz Performance, Safety & Zero-Contradiction Guardrails
1. **Strict Single Package (`package com.mccal.folio` — Fix #3):** Every new `v0.25` file (`DuolioPrismalGlass.kt`, `NovaSubgridOccupancy.kt`, `DuolioWidgetHostView.kt`, `WidgetFirstAndAdaptiveDock.kt`, `ContinuousSquircleShape.kt`, `GyroSpecularObserver.kt`, `LaunchpadOverlay.kt`, `QuickLookModal.kt`) MUST declare **`package com.mccal.folio`** (matching existing repository files and unit tests).
2. **120Hz Composition vs. Layout/Draw Phase Separation (Fix #7 — ANTI-LAG):**
   - **NEVER** pass live-mutating values (`GyroSpecularVector`, spring `Animatable.value`, `scrollProgress`, live slider drag state) directly through `staticCompositionLocalOf` or read them in Composable body scope!
   - Expose ONLY a **stable, non-changing lambda provider** (`staticCompositionLocalOf<() -> GyroSpecularVector>`) backed by a `MutableState` / atomic holder updated at sensor rate, and read ALL motion/gyro/shader values **strictly inside `Modifier.graphicsLayer { ... }`, `Modifier.offset { ... }`, `Modifier.drawWithCache { ... }`, or `Modifier.drawWithContent { ... }`** → guarantees **0 recompositions/frame** during tilts, scrolls, folder opens, and live slider drags!
3. **Zero-Nested-Refraction Rule (Fix #8):** Any child surface inside an active PrismalAGSL container (Dock icon slots, Spotlight Suggestions sub-card, Quick Look action buttons, Open Folder icon tiles/pills) **MUST NEVER invoke `drawPrismalGlass` / backdrop refraction**. Render nested children with a flat, ultra-clean subtle fill (`Color.White.copy(alpha = 0.08f..0.14f)` Light / `Color.White.copy(alpha = 0.06f..0.10f)` Dark) + hairline border only!
4. **Bright-Wallpaper Adaptive Contrast Safeguard (`luminance > 0.75f` — Fix #9):** Measure system wallpaper luminance permission-free via `WallpaperManager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)`. Whenever `wallpaperLuminance > 0.75f`, automatically inject a **subtle inner neutral dark scrim (`8%–15%` alpha `Color(0xFF0A0A0D)`)** behind clear glass content + **soft ambient glyph/label shadow (`2–4dp` blur, `12–15%` black)** so white Clear icons and labels never wash out over bright pastel/white wallpaper patches, even at `0%` Ultra Clear tint!
5. **Mandatory SDK-Gated Glass Tier Contract (Fix #10 — Zero `SDK < 33` Crash):**
   - `Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU` (API 33+): Full `PrismalAGSL` `Liquid` pipeline (`PrismalGlassPipeline.Liquid`).
   - `Build.VERSION.SDK_INT >= Build.VERSION_CODES.S` (API 31–32): Graceful fallback to `RenderEffect.createBlurEffect` + neutral tint + `duolioGyroSpecularRim`.
   - `Build.VERSION.SDK_INT < Build.VERSION_CODES.S` (API < 31): Clean semi-translucent neutral frosted scrim + `duolioGyroSpecularRim` (zero `NoClassDefFoundError` / `VerifyError`).
6. **Zero Permission Crashes on Android 13–16 (Fixes #12 & #13):**
   - **FORBID** unguarded `WallpaperManager.getDrawable()` / `getFastDrawable()` in `MiniHomePreview` (throws `SecurityException` on SDK 33+). Use live transparent pass-through (`windowShowWallpaper = true`) or permission-free `WallpaperManager.getWallpaperColors(FLAG_SYSTEM)` gradient.
   - **GUARD** `LauncherApps.getShortcuts(...)` in `QuickLookModal` with `if (launcherApps.hasShortcutHostPermission())` + `runCatching` so testing before setting Duolio as Default Home never crashes.
7. **Unclipped, Untinted 3rd-Party Icon Packs (Fix #17):** `Corner Curvature` shapes Widgets, Folders, Glass Capsules, Spotlight, Quick Look, and standard/adaptive system icons. **3rd-party Clear Liquid Glass icon packs remain 100% untinted AND unclipped by default** (optional opt-in toggle `clipIconPackShapes: Boolean = false`).
8. **Strict Fast-Build Policy (NO `--rerun-tasks`, NO Full Lint/Debug/Test Sweeps):**
   - Execute cleanly in **3 Sequential Batches** (Section 0.3) with targeted unit-test verification after each batch.
   - Run **Gate 1** (final combined targeted tests including `SettingsSearchCoverageTest` — Fix #18) and **Gate 2** (`bash tools/build-release.sh`) strictly ONCE at the end of Batch 3!

---

### 0.3 Mandatory 3-Batch Sequential Execution Roadmap (Fix #18)

To prevent context drift or half-finished stubs across 13 deliverables, Antigravity **MUST** execute in **3 self-contained sequential batches**, completing and verifying each batch before starting the next:

| Batch | Scope & Deliverables | Files Created / Modified (`package com.mccal.folio`) | Fast Checkpoint Gate (Targeted Only) |
| :--- | :--- | :--- | :--- |
| **BATCH 1**<br>Core Glass Engine, Preview & Settings Cleanup | • MCP `context7` `/styropyr0/prismalagsl` verification<br>• Canonical `DuolioLiquidGlassSettings` + `DuolioPrismalResolver` (SDK 33+ `Liquid` + API 31–32 & <31 fallbacks)<br>• 3 Decoupled Live Sliders (`Blur`, `Tint / Transparency`, `Liquid`) in Light & Dark Mode<br>• Zero-Nested-Refraction Rule + Bright-Wallpaper Adaptive Contrast (`luminance > 0.75f`)<br>• Frameless Current-Device `MiniHomePreview` (safe wallpaper pass-through / `WallpaperColors`, phone-frame & *Preview Frame* deleted)<br>• Settings Cleanup (delete `Fit more dock apps`, `Slab Phone Ergonomics`, `Layout Style`, `Slab Phone Proportions`, `Protect side from back gesture`) + Adaptive Horizontal Side Bar / Vertical Bottom Dock Buffer | `app/build.gradle.kts` (PrismalAGSL dep), `DuolioPrismalGlass.kt`, `FolioGlass.kt`, `WallpaperLuminance.kt`, `CustomizationSheet.kt`, `AppearanceSettings.kt`, `LauncherState` / `FolioFiles.kt`, `DuolioLiquidSlidersTest.kt`, `DuolioV025SettingsCleanupTest.kt`, `SettingsSearchCoverageTest.kt` | `source tools/dev-env.sh && ./gradlew :app:compileDebugKotlin :app:testDebugUnitTest --tests "com.mccal.folio.DuolioLiquidSlidersTest" --tests "com.mccal.folio.DuolioV025SettingsCleanupTest" --tests "com.mccal.folio.SettingsSearchCoverageTest"` |
| **BATCH 2**<br>Grid Engine, Subgrid & Duo Ergonomics | • Normal Grid Top-Row Overlap Root-Cause Fix (`HomeCellLayout.forPage`)<br>• Drag `visualCenter` + Multi-Cell Widget Center-to-TopLeft Anchor Fix<br>• Delete Freeform Pixel Mode completely; keep Normal Grid + Nova-Style Doubled Half-Grid `Subgrid` ON/OFF Toggle (`NovaSubgridOccupancy.kt`)<br>• `DuolioWidgetHostView` (`AppWidgetHostView` custom touch interceptor for Smart Widget Stacks & Home Pager)<br>• `Widget-First Page 1` (with lossless Restore snapshot) + `Avoid Top 1/3 Dead Zone` (scoped to Page 1 + row-safe clamp for 8–10 rows) | `NovaSubgridOccupancy.kt`, `HomeWorkspace.kt`, `HomeDrag.kt`, `LayoutModel.kt`, `DuolioWidgetHostView.kt`, `WidgetStacks.kt`, `HomeWidgets.kt`, `WidgetFirstAndAdaptiveDock.kt`, `HomeGridAndSubgridFixTest.kt`, `WidgetFirstAndDockBufferTest.kt` | `source tools/dev-env.sh && ./gradlew :app:compileDebugKotlin :app:testDebugUnitTest --tests "com.mccal.folio.HomeGridAndSubgridFixTest" --tests "com.mccal.folio.WidgetFirstAndDockBufferTest"` |
| **BATCH 3**<br>Polish, Power Features & Signed `v0.25` Release | • Mathematically valid symmetric `ContinuousSquircleShape.kt` + live `Corner Curvature` slider (synced with PrismalAGSL; 3P icon packs unclipped by default)<br>• Draw-Phase-Only `GyroSpecularObserver.kt` + `drawWithCache`/`drawOutline` `duolioGyroSpecularRim` (0 recompositions/sec)<br>• Interruptible Spring Physics Audit (`stiffness = 350f, dampingRatio = 0.75f`)<br>• `PointerEventPass.Initial` 2-Finger Pinch macOS `LaunchpadOverlay.kt` (removed from App Library)<br>• Permission-Safe Spotlight `QuickLookModal.kt` (active providers only)<br>• Full 3-Locale Strings (`en`, `ko`, `zh-Hans`) + Version Bump (`0.25` / `102025`) | `ContinuousSquircleShape.kt`, `GyroSpecularObserver.kt`, `LaunchpadOverlay.kt`, `QuickLookModal.kt`, `AppLibrary.kt`, `Spotlight.kt`, `FolderPanel.kt`, `AppIcons.kt`, `strings.xml` (×3), `app/build.gradle.kts`, `SquircleAndGyroSpecularTest.kt`, `LaunchpadPinchAndQuickLookTest.kt` | **Gate 1** (All 7 targeted tests incl. `SettingsSearchCoverageTest`)<br>→ **Gate 2** (`bash tools/build-release.sh` → `Duolio-v0.25-release.apk`) |

---

### 0.4 Complete 13-Deliverable Traceability Matrix

| # | User Requirement | Root Cause / Spec Pillar | Batch | Verification Test / Gate |
| :-: | :--- | :--- | :-: | :--- |
| 1 | True `PrismalAGSL` SDK 33+ `Liquid` pipeline (zero bluish fog, bubbling rim) | Pillar 1 (`DuolioPrismalGlass.kt` + MCP `context7` + SDK fallback + Zero-Nested-Refraction + Luminance > 0.75 contrast) | B1 | `DuolioLiquidSlidersTest` |
| 2 | 3 Independent Live Sliders (`Blur`, `Tint / Transparency`, `Liquid`) in Light & Dark Mode | Pillar 1 (Canonical `DuolioLiquidGlassSettings`, `0..24dp` blur, pure neutral white/obsidian tint, `0..0.08f` CA) | B1 | `DuolioLiquidSlidersTest` |
| 3 | Frameless live current-device Home Preview (delete phone frame & *Preview Frame*) | Pillar 2 (Transparent pass-through / `WallpaperColors` safe preview, real aspect ratio) | B1 | `DuolioV025SettingsCleanupTest` + `SettingsSearchCoverageTest` |
| 4 | Fix Normal Grid overlap + upward drag preview; Nova-style `Subgrid` ON/OFF; DELETE Freeform | Pillar 3 (`NovaSubgridOccupancy.kt`, `computeSafeTopRowPitchPx`, `visualCenter`, multi-cell center-to-topLeft fix) | B2 | `HomeGridAndSubgridFixTest` |
| 5 | Clean up Home & Dock settings (`Fit more dock apps`, `Slab Phone *`, `Protect side`) + Adaptive Dock Buffer | Pillar 4 (Horizontal `Side Bar edge buffer` ↔ Vertical `Bottom dock vertical offset`) | B1 | `DuolioV025SettingsCleanupTest` + `WidgetFirstAndDockBufferTest` |
| 6 | Page-1 "Widget-First" Duo Canvas + Avoid Top 1/3 Dead Zone + Widget Stack Touch Interceptor | Pillar 5 (`WidgetFirstAndAdaptiveDock.kt` with lossless Restore + row-safe clamp + `DuolioWidgetHostView`) | B2 | `WidgetFirstAndDockBufferTest` |
| 7 | Gyroscope Specular Rim Glow (lifecycle-aware, 0 recompositions/sec) | Pillar 6 (`GyroSpecularObserver.kt` + `LocalGyroSpecularProvider` lambda + `drawWithCache`/`drawOutline`) | B3 | `SquircleAndGyroSpecularTest` |
| 8 | Interruptible Spring Physics (`350f / 0.75f`) across Folders, Pages, Launchpad, Quick Look | Pillar 7 (`DuolioGlassMotion.liquidSpring()`, Draw/Layer-phase reads only) | B3 | Physical QA #10 |
| 9 | Mathematically valid Continuous Squircle + live `Corner Curvature` slider (3P icon pack unclipped) | Pillar 8 (`ContinuousSquircleShape.kt` symmetric $C^1$ tangent-continuous Bézier + PrismalAGSL sync) | B3 | `SquircleAndGyroSpecularTest` |
| 10 | Pinch-triggered full-screen macOS Launchpad (REMOVED from App Library) | Pillar 9 (`LaunchpadOverlay.kt` + `PointerEventPass.Initial` 2-finger pinch + App Library pure `Categories`) | B3 | `LaunchpadPinchAndQuickLookTest` |
| 11 | Spotlight Quick Look Pop-Up Preview (long-press any active result) | Pillar 10 (`QuickLookModal.kt`, `hasShortcutHostPermission()` guard, active providers only) | B3 | `LaunchpadPinchAndQuickLookTest` |
| 12 | Preserve Clear Open Folder backdrop, 100% `"Duolio"` branding, 3-locale parity, Smart Stacks | Pillar 11 (Zero regressions, full `en`/`ko`/`zh-Hans` strings) | B1–B3 | `SettingsSearchCoverageTest` |
| 13 | Signed `Duolio-v0.25-release.apk` (`0.25` / `102025`), strict 2-gate fast build | Pillar 11.3 (Gate 1 + Gate 2 only) | B3 | `apksigner verify` |

---

## 1. PILLAR 1 — TRUE `PrismalAGSL` SDK 33+ `Liquid` ENGINE, 3 DECOUPLED SLIDERS, ZERO-NESTED-REFRACTION & BRIGHT-WALLPAPER CONTRAST (BATCH 1)

### 1.1 Forensic Root-Cause Diagnosis of `v0.24` Glass
Inspecting `v0.24` screenshots (`clipboard_2026-11-29_10-54`, `clipboard_2026-11-29_10-54 (2)`) against the `styropyr0/PrismalAGSL` reference (`image_6f9c6c81.png`) exposed **four distinct defects**:
1. **Bluish Fog Cast:** A cool blue-slate tint (`#DCEAFF`-like bias) and heavy coupled blur (`18–22dp`) turned Light Mode widgets, Spotlight, and Side Bar into opaque milky blue fog instead of transparent liquid glass.
2. **Coupled Blur & Refraction:** Users could not lower Blur (`0–6dp`) while keeping strong Liquid edge refraction (`65–100%`).
3. **Nested Double-Refraction Glare:** Drawing glass cards inside glass containers (e.g., Spotlight's Suggestions card inside the Spotlight glass panel, or glass icon pills inside the glass Side Bar) stacked two refraction passes and created muddy double-rims.
4. **Bright Wallpaper Washout:** On bright pastel anime wallpaper regions (`luminance > 0.75`), clear white icons and light labels lost contrast.

### 1.2 Single Canonical `DuolioLiquidGlassSettings` & Parameter Mapping (Fix #1 — SINGLE SOURCE OF TRUTH)

> **CANONICAL CONTRACT:** Sections 1, 11, and 13 share this **EXACT** data class, defaults, ranges, and formulas. Zero deviations allowed anywhere!

```kotlin
package com.mccal.folio

enum class LiquidGlassToneMode {
    AUTO,
    LIGHT,
    DARK,
}

data class DuolioLiquidGlassSettings(
    val toneMode: LiquidGlassToneMode = LiquidGlassToneMode.AUTO,
    val blurAmount: Float = 0.25f,          // 0f..1f -> 0dp..24dp (default = 6.0dp crisp crystal)
    val tintAmount: Float = 0.28f,          // 0f (Ultra Clear iOS 27) .. 1f (Tinted Frosted)
    val liquidAmount: Float = 0.65f,        // 0f (flat clean blur) .. 1f (vivid bubbling Liquid rim)
    val gyroSpecularEnabled: Boolean = true,
)
```

Exact canonical mapping formulas (in `DuolioPrismalResolver.resolve(...)`):
- **Blur Radius (`0dp..24dp`, completely independent of `liquidAmount`):**
  - `blurDp = blurAmount.coerceIn(0f, 1f) * 24f` (at default `0.25f` → **`6.0dp`**, crisp transparent clarity matching PrismalAGSL!).
- **Pure Neutral Tint Color & Alpha (ZERO blue bias, works identically in Light AND Dark Mode!):**
  - **Light Mode:** Base tint is **pure neutral white** `Color.White` (`R=1f, G=1f, B=1f`).
    `baseAlpha = (0.04f + tintAmount * 0.38f) * surfaceEmphasis` → spans **`0.04f` (Ultra Clear) .. `0.42f` (Tinted)** at `surfaceEmphasis = 1f` (clamped max `0.55f`).
  - **Dark Mode:** Base tint is **pure neutral obsidian** `Color(0xFF0A0A0D)`.
    `baseAlpha = (0.12f + tintAmount * 0.50f) * surfaceEmphasis` → spans **`0.12f` (Ultra Clear Dark) .. `0.62f` (Tinted Dark)** at `surfaceEmphasis = 1f` (clamped max `0.72f`).
- **Independent Liquid Optical Lensing (works EVEN when `blurAmount == 0f`!):**
  - `effectiveLiquid = if (reduceMotion) 0f else liquidAmount.coerceIn(0f, 1f)`
  - `refractionStrength = if (effectiveLiquid <= 0.02f) 0f else effectiveLiquid.pow(0.85f) * 0.92f`
  - `chromaticAberration = if (effectiveLiquid <= 0.05f) 0f else (effectiveLiquid * 0.08f).coerceAtMost(0.08f)` (subtle authentic Apple glass dispersion — **strictly capped at `0.08f` to prevent rainbow mud!**)
  - `useLiquidPipeline = effectiveLiquid > 0.02f`

### 1.3 Mandatory SDK-Gated Glass Tier Contract (Fix #10 — Zero Crash on `SDK < 33`)

Every glass surface invokes `Modifier.duolioPrismalGlass(...)` which routes deterministically by Android API level:

```text
+================================================================================+
|  DUOLIO v0.25 — SDK-GATED GLASS TIER CONTRACT (`DuolioPrismalGlass.kt`)        |
+================================================================================+
|  Tier 1: API >= 33 (Android 13+ TIRAMISU) && PrismalGlass.supportsAgslEffects  |
|          -> Full `PrismalAGSL` `PrismalGlassPipeline.Liquid` (when             |
|             `useLiquidPipeline == true`) or crisp AGSL blur (when 0%)          |
|          -> Synced `(cornerRadius, cornerCurvature)` SDF parameters            |
|          -> Draw-phase-only `duolioGyroSpecularRim(shape, gyroProvider)`       |
|                                                                                |
|  Tier 2: API 31..32 (Android 12 / 12L — `Build.VERSION_CODES.S`)               |
|          -> `RenderEffect.createBlurEffect(blurPx, blurPx, CLAMP)` via         |
|             `Modifier.graphicsLayer` + pure neutral tint + `duolioGyroSpecularRim`
|                                                                                |
|  Tier 3: API < 31 (Legacy Fallback — Zero Crash Guard)                         |
|          -> Clean semi-translucent neutral frosted scrim (`tintColor` with     |
|             +0.12f legibility boost) + `duolioGyroSpecularRim`                 |
+================================================================================+
```

### 1.4 Zero-Nested-Refraction Rule (Fix #8)
- **Top-Level Prismal Glass Surfaces ONLY:** Dock / Side Bar capsule, Widgets & Smart Widget Stack frames, 1×1 & 2×2 Folder tiles, Open Folder floating card, Spotlight floating window, Quick Look floating card, Edit Mode floating pills, Launchpad search bar & page-dot pill.
- **Strictly Non-Refracting Child Surfaces (Nested Inside a Prismal Surface):**
  - Icon slots inside Dock / Side Bar
  - Suggestions sub-container & result rows inside Spotlight
  - `[Open]` / `[Copy]` / `[Share]` action buttons inside Quick Look
  - App tiles & header buttons inside Open Folder
  - **Rule:** NEVER apply `drawPrismalGlass` / `duolioPrismalGlass` to these nested children! Style them with a clean flat fill (`Color.White.copy(alpha = 0.10f)` Light / `Color.White.copy(alpha = 0.07f)` Dark) and a `0.75.dp` hairline border (`Color.White.copy(alpha = 0.18f)` Light / `0.12f` Dark).

### 1.5 Bright-Wallpaper Adaptive Contrast Safeguard (`luminance > 0.75f` — Fix #9)
- Create `WallpaperLuminance.kt` (`package com.mccal.folio`):
  - Queries `WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)` (**requires ZERO runtime permissions on SDK 27–36!**) and listens for live wallpaper changes via `WallpaperManager.OnColorsChangedListener` registered in `DisposableEffect`.
  - Computes weighted relative luminance `L = 0.55 * lum(primary) + 0.30 * lum(secondary) + 0.15 * lum(tertiary)` via `androidx.core.graphics.ColorUtils.calculateLuminance(...)`.
  - **Trigger (`L > 0.75f`):**
    1. Automatically blends an **inner neutral charcoal contrast scrim** (`alpha = ((L - 0.75f) / 0.25f).coerceIn(0f, 1f) * 0.07f + 0.08f`, i.e., **`8%–15%`** neutral `Color(0xFF0A0A0D)`) inside Light/Ultra-Clear glass panels so crisp white glyphs never fade into white wallpaper regions.
    2. Applies a **soft ambient text/glyph drop shadow** (`Shadow(color = Color.Black.copy(alpha = 0.14f), offset = Offset(0f, 1.5f), blurRadius = 6f)`) to icon labels, widget numerals, and clear-glass symbols whenever `L > 0.75f`!

### 1.6 Live 3-Slider Settings UI (`AppearanceSettings.kt` / `CustomizationSheet.kt`)
- Under *Settings › Wallpaper & Appearance › Liquid Glass*:
  1. **Tone Segmented Picker:** `Auto` | `Light` | `Dark`
  2. **Slider 1 — `Blur` (`0%..100%`, default `25%` = `6dp`):** Live `SettingsPeek` reveal!
  3. **Slider 2 — `Tint & transparency` (`0%` *Ultra Clear* .. `100%` *Tinted*, default `28%`):** Active and visible in **BOTH Light & Dark Mode**! Live `SettingsPeek` reveal!
  4. **Slider 3 — `Liquid refraction` (`0%..100%`, default `65%`):** Independently boosts optical edge bulging & rim lensing even when `Blur` is `0%–15%`! Live `SettingsPeek` reveal!
  5. **Toggle — `Gyroscope specular rim` (default `ON`)**
  6. **Slider 4 — `Corner curvature` (`0%..100%`, default `55%`):** Live `SettingsPeek` reveal!
- **Phase-Separation Rule:** While dragging any slider, pass live values into the backdrop/glass modifier via state read inside `drawWithContent` / `graphicsLayer` so the live Home preview updates at a locked **120fps with zero tree recomposition stutter**.

---

## 2. PILLAR 2 — FRAMELESS LIVE CURRENT-DEVICE HOME PREVIEW (BATCH 1 — FIX #12)

### 2.1 Delete Fake Phone-Frame Bezel & *General › Preview Frame*
- **DELETE** the synthetic phone bezel / Dynamic Island notch / hardware-frame chrome inside `MiniHomePreview` (`CustomizationSheet.kt`).
- **DELETE** the *General › Preview Frame* selector (`PreviewDeviceFrame` / device model picker) and strip its keys (`preview_device_frame`) from the Settings Search index so `SettingsSearchCoverageTest` stays 100% green!

### 2.2 Permission-Safe Live Current-Device Preview (NO `WallpaperManager.getDrawable()`!)
- **CRITICAL CRASH GUARD (Fix #12):** **NEVER** call `WallpaperManager.getDrawable()` or `getFastDrawable()` (throws `SecurityException` on Android 13–16 without legacy storage permissions!).
- **Implementation:**
  - Read real device display metrics from `LocalWindowInfo` / `BoxWithConstraints` to match the user's **exact current screen aspect ratio** (no hardcoded 9:19.5 frame!).
  - Render `MiniHomePreview` as a **borderless squircle viewport (`ContinuousSquircleShape`)** using **either**:
    1. **Live transparent pass-through** revealing the real system wallpaper rendered underneath via `windowShowWallpaper = true` (best fidelity — shows exact anime wallpaper + live PrismalAGSL `Liquid` glass sampling!), **OR**
    2. When rendered inside an opaque sheet backdrop, synthesize a **permission-free dynamic mesh gradient** from `WallpaperManager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)` (`primaryColor`, `secondaryColor`, `tertiaryColor`), paired with **`SettingsPeek`** live sheet translucency during slider drag so the user inspects the real Home Screen directly!

---

## 3. PILLAR 3 — NORMAL GRID OVERLAP & DRAG-PREVIEW FIX + NOVA-STYLE `SUBGRID` TOGGLE (DELETE FREEFORM!) (BATCH 2 — FIX #16)

### 3.1 Root-Cause Fix #1: Top-Row Icon Overlap (`Writer Journal` Overlapping `Phone`)
- **Confirmed Bug (`HomeWorkspace.kt:502-536`, `clipboard_2026-11-29_11-06`):** `HomeCellLayout.forPage` compressed rows `0..1` to half-height widget `topPitch` (~52dp) even on pages with **zero widgets in rows 0..1**, causing Row-0 apps to overlap Row-1 apps.
- **Fix:** Route `HomeCellLayout.forPage` through `NovaSubgridOccupancy.computeSafeTopRowPitchPx(...)`:
  - `minSafeAppPitch = iconSizePx + labelHeightPx + 6.dp.toPx()`
  - When `hasWidgetInTopTwoRows == false` → `topPitch = max(normalRowHeightPx, minSafeAppPitch)`.
  - Even when `hasWidgetInTopTwoRows == true` → `topPitch = max(widgetHalfRowPitchPx, minSafeAppPitch)` so icons can **NEVER** collide vertically!

### 3.2 Root-Cause Fix #2: Upward-Shifted Drag Drop Preview + Multi-Cell Widget Anchor Offset (Fix #16)
- **Confirmed Bug (`HomeDrag.kt:204-232`):**
  1. Hit-testing passed raw finger touch `drag.pointer` instead of the lifted icon's `visualCenter` (`pointer - grabOffsetFromIconCenter + liftOffset`), shifting the preview outline upward relative to the carried icon.
  2. Multi-cell widgets (`2×2`, `4×2`) passed their `visualCenter` straight into `targetColF / targetRowF`, treating center as top-left and shifting widget drop previews down-right by half the widget span!
- **Exact Fix (`NovaSubgridOccupancy.kt`):**
  1. Compute `visualCenter = pointerPosition - grabOffsetFromIconCenter + liftOffsetPx`.
  2. Convert `visualCenter` to continuous grid-center coordinates `(centerColF, centerRowF)`.
  3. **Multi-Cell Anchor Correction (Fix #16):**
     ```kotlin
     val topLeftColF = centerColF - (colSpan - 1) / 2f
     val topLeftRowF = centerRowF - (rowSpan - 1) / 2f
     ```
     - For `1×1` app icon (`colSpan = 1, rowSpan = 1`): `offset = 0f` (exact pixel-locked center!).
     - For `2×2` or `4×2` widget: centers the drop preview **symmetrically directly underneath the dragged widget**!
  4. Render the drop preview box using the exact same cell geometry + icon/widget bounds math as `AppTile` / `WidgetTile`.

### 3.3 DELETE Freeform Pixel Mode & Implement Nova-Style Doubled Half-Grid `Subgrid` ON/OFF Toggle
- **DELETE COMPLETELY:** Remove `HomePlacementMode.FREEFORM`, all pixel-X/pixel-Y freeform drag branches, `Freeform Canvas Mode` UI pickers, and its Settings Search index entries.
- **KEEP 1 DEFAULT MODE + 1 CLEAN TOGGLE:**
  - Default: **Normal Grid** (`subgridEnabled = false`) — rock-solid whole-integer `(col, row)` placement.
  - Toggle in *Settings › Home Screen & Dock*: **`Subgrid positioning`** (`subgridEnabled: Boolean = false`).
  - **Doubled Half-Grid Engine (`NovaSubgridOccupancy.kt`):**
    - Every cell `(col, row)` maps to doubled coordinates `(hx = col * 2, hy = row * 2)` with footprint `(hw = colSpan * 2, hh = rowSpan * 2)`.
    - When `subgridEnabled == true`: items snap in `step = 1` half-cell increments (`0.5` col / `0.5` row) while still occupying a full `2×2` (or `2*colSpan × 2*rowSpan`) half-cell footprint — making icon overlap **mathematically impossible**!
    - When `subgridEnabled` is toggled back **OFF**: `settleHalfGridToWholeGrid(...)` smoothly anchors every half-offset item to its nearest free whole cell (overflowing safely to the next page if full) with **ZERO lost apps**!

---

## 4. PILLAR 4 — HOME SCREEN & DOCK SETTINGS CLEANUP + CONTEXT-AWARE ADAPTIVE DOCK BUFFER (BATCH 1)

### 4.1 Exact Settings Deletions (`CustomizationSheet.kt`)
Remove these 5 legacy/conflicting controls and purge their keys from the Settings Search index (verified by `SettingsSearchCoverageTest` & `DuolioV025SettingsCleanupTest`):
1. **`Fit more dock apps`** (`dockCompact` at `CustomizationSheet.kt:3189-3190`, search index `:1577`) — legacy upstream Folio option that collided with Duolio's **`Scrollable Dock`**. Keep **`Scrollable Dock`** exclusively!
2. **`Slab Phone Ergonomics`** section header & toggle
3. **`Layout Style`** legacy slab picker
4. **`Slab Phone Proportions`** legacy slider/picker
5. **`Protect side from back gesture`** toggle (redundant with `Side Bar edge buffer` & Android's native exclusion rects)

### 4.2 Context-Aware Adaptive Dock Buffer (`WidgetFirstAndAdaptiveDock.kt`)
Keep **ONE** clean context-aware Dock Buffer slider in *Settings › Home Screen & Dock* that adapts automatically to the active Dock orientation:
- **When Vertical Side Bar Dock is active (`isBottomDock == false`):**
  - Label: **`Side Bar edge buffer`** (`0dp..24dp`, default **`0dp`** flush right-edge!).
  - Adjusts **horizontal** inset from the screen edge.
- **When Horizontal Bottom Dock is active (`isBottomDock == true`):**
  - Label automatically switches to: **`Bottom dock vertical offset`** (`0dp..48dp`, default **`8dp`**).
  - Subtitle: *"Raises or lowers the horizontal dock relative to the bottom edge."*
  - Persists independently as `bottomDockVerticalOffsetDp: Float = 8f` in `LauncherState` JSON so switching between Side Bar and Bottom Dock remembers each orientation's exact ergonomic tuning!

---

## 5. PILLAR 5 — PAGE-1 "WIDGET-FIRST" DUO CANVAS, TOP-1/3 DEAD-ZONE AVOIDANCE & `AppWidgetHost` TOUCH INTERCEPTOR (BATCH 2 — FIXES #11 & #15)

### 5.1 Page-1 "Widget-First" Canvas with Lossless Restore Snapshot (Fix #15)
Inspired by the iPhone Duo outer-screen workflow (`image_d9d2abd0.png`):
- Add toggle **`Widget-First Page 1`** (`widgetFirstPage1: Boolean = false`) in *Settings › Home Screen & Dock*.
- **When toggled ON:**
  - Keeps ALL widgets/widget stacks on Page 0 untouched.
  - Shifts every non-widget app icon & folder on Page 0 cleanly to Page 1 (inserting a fresh Page 1 if Page 1 already had items, shifting subsequent pages by `+1`).
  - **Persists Reversible Snapshot (`LauncherState` JSON):**
    - `widgetFirstMigratedItemIds: Set<String>` (exact IDs of items moved off Page 0)
    - `widgetFirstInsertedPage: Boolean` (whether a new Page 1 was inserted)
  - Dropping a non-widget app onto Page 0 while `widgetFirstPage1 == true` shows a subtle non-blocking toast (`"Page 1 is Widget-First. Drag apps to Page 2."`) and cleanly bounces it back or routes it to Page 1.
- **When toggled OFF (100% Lossless Restore — Fix #15):**
  - Pulls all still-existing items whose IDs are in `widgetFirstMigratedItemIds` back to free slots on Page 0 (`NovaSubgridOccupancy.findNearestValidPlacement`), removes the inserted Page 1 if it becomes empty, and clears the snapshot! Repeatedly toggling ON/OFF **NEVER** creates orphaned blank pages and **NEVER** loses a single icon!

### 5.2 Top-1/3 Dead-Zone Avoidance with Row-Safe Clamp (Fix #15)
- Add toggle **`Avoid top 1/3 dead zone`** (`avoidTopDeadZone: Boolean = false`) in *Settings › Home Screen & Dock*.
- **Safe Scoping & Anti-Squash Row Clamp:**
  - Computes `topDeadZoneDp = max(safeTopCutoutDp + 24f, screenHeightDp * 0.28f)` (clearing punch-hole & unreachable top third for comfortable one-handed thumb reach).
  - **Default Scope:** Applies cleanly to **Page 1 when `Widget-First Page 1` is ON** (dedicating the lower 2/3 of Page 1 to ergonomic widgets + dock!).
  - **Row-Safe Clamp on App-Grid Pages:** If `avoidTopDeadZone` is active on a page hosting an app grid (including **8–10 Home Rows**), `HomeCellLayout` MUST clamp:
    ```kotlin
    val minSafePitchDp = iconSizeDp + labelHeightDp + 6f
    val maxFittableRows = floor(availableGridHeightDp / minSafePitchDp).toInt().coerceAtLeast(3)
    val effectiveRows = minOf(configuredRows, maxFittableRows)
    ```
    guaranteeing that 8–10 Home Rows can **NEVER** compress into overlapping icons!

### 5.3 Mandatory `DuolioWidgetHostView` (`AppWidgetHostView`) Touch Interceptor (Fix #11)
Android widgets (`AppWidgetHostView` / `RemoteViews`) live inside Compose `AndroidView` and routinely swallow horizontal/vertical swipes needed by Home `HorizontalPager` and **Smart Widget Stacks**.
- Create **`DuolioWidgetHostView.kt`** (`package com.mccal.folio`) extending `AppWidgetHostView`:
  - Uses `ViewConfiguration.get(context).scaledTouchSlop`.
  - **Edit Mode (`isEditMode == true`):** `onInterceptTouchEvent` returns **`true`** immediately so dragging, resizing, or deleting widgets never conflicts with inner widget buttons/lists!
  - **Horizontal Home Paging:** When `abs(dx) > touchSlop && abs(dx) > abs(dy)` → calls `parent?.requestDisallowInterceptTouchEvent(false)` so Home's `HorizontalPager` smoothly wins horizontal page swipes even over scrollable Calendar/News/Notes widgets!
  - **Smart Widget Stack Vertical Switching:** When hosted inside a multi-widget `SmartWidgetStack` (`isInMultiWidgetStack == true`):
    - If `abs(dy) > touchSlop && abs(dy) > abs(dx)`: checks recursively whether any scrollable descendant view inside the widget can still scroll in the swipe direction (`canScrollDescendantVertically(this, direction)`).
    - If the widget has **no scrollable list** OR has hit its scroll boundary → releases touch to the parent `VerticalPager` (`parent?.requestDisallowInterceptTouchEvent(false)`), allowing buttery stack switching without deadlocking scrollable widgets!
    - Also reserves a subtle `24dp` top/edge grab zone on Smart Stacks so users can ALWAYS switch stacks effortlessly even mid-list!

---

## 6. PILLAR 6 — ZERO-RECOMPOSITION GYROSCOPE SPECULAR RIM GLOW (BATCH 3 — FIXES #2, #5 & #7)

### 6.1 Single Canonical Gyroscope Type & Math (`GyroSpecularObserver.kt` — Fix #2)
- **STRICT NAMING RULE:** Delete all references to `SpecularLightVector`. Use **ONLY** `GyroSpecularVector` and `GyroSpecularMath.tiltToSpecular(prev, rawRollRad, rawPitchRad, alpha)` across Sections 6, 11, and 13 (`package com.mccal.folio`):
  - `data class GyroSpecularVector(val tiltX: Float = 0f, val tiltY: Float = 0f, val angleDeg: Float = 315f, val intensity: Float = 0.35f)`
  - Hardware sensor: `Sensor.TYPE_ROTATION_VECTOR` (fallback `Sensor.TYPE_GRAVITY` / `Sensor.TYPE_ACCELEROMETER`) at `SensorManager.SENSOR_DELAY_UI` (~60ms period), lifecycle-bound to `ON_RESUME` (register) / `ON_PAUSE` (unregister immediately — **0% background battery drain!**).
  - Auto-disables whenever `gyroSpecularEnabled == false` OR `LocalReduceMotion.current == true`.

### 6.2 120Hz Zero-Recomposition Provider & `drawWithCache`/`drawOutline` Rim (Fixes #5 & #7)
- **NEVER** provide `GyroSpecularVector` directly via `staticCompositionLocalOf<GyroSpecularVector>`!
- Provide a **stable non-changing lambda provider**:
  ```kotlin
  val LocalGyroSpecularProvider = staticCompositionLocalOf<() -> GyroSpecularVector> {
      { GyroSpecularVector() }
  }
  ```
  backed by a single `val gyroState = remember { mutableStateOf(GyroSpecularVector()) }` updated by the sensor listener, exposing `{ gyroState.value }`. Because the lambda reference NEVER changes across frames, **`LauncherScreen` performs 0 recompositions/second while tilting!**
- **Squircle-Locked Rim Stroke (`duolioGyroSpecularRim` — Fix #5):**
  - Accepts **`shape: Shape`** (the exact `ContinuousSquircleShape` of the widget/folder/dock/card) + `specularProvider: () -> GyroSpecularVector`.
  - Uses **`Modifier.drawWithCache`** to compute and cache `val outline = shape.createOutline(size, layoutDirection, this)` ONLY when `size` or `shape` changes.
  - Inside `onDrawWithContent { ... }`, reads `val specular = specularProvider()` in the **Draw phase only** and strokes **`drawOutline(outline = outline, brush = brush, style = Stroke(width = 1.15.dp.toPx()))`** — guaranteeing pixel-perfect squircle alignment at every corner at a locked **120fps with 0 recompositions**!

---

## 7. PILLAR 7 — INTERRUPTIBLE SPRING PHYSICS STANDARDIZATION (BATCH 3 — FIX #7)

### 7.1 Unified Apple-Grade Spring Motion Spec (`DuolioGlassMotion`)
Standardize every glass expansion, dismissal, and page/modal transition on **`Animatable`** driven by a single unified interruptible spring specification (`package com.mccal.folio`):

```kotlin
package com.mccal.folio

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

object DuolioGlassMotion {
    /**
     * Standard interruptible Apple-grade liquid spring:
     * - stiffness = 350f, dampingRatio = 0.75f
     * - Rapid mid-flight reversals (tapping mid-open/close on Folders, Spotlight,
     *   Launchpad, or Quick Look) preserve velocity cleanly with zero snap or stutter.
     */
    fun <T> liquidSpring(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(
            dampingRatio = 0.75f,
            stiffness = 350f,
            visibilityThreshold = visibilityThreshold,
        )

    /** Snappier tactile spring for glass capsule press / rubber-squish feedback. */
    fun <T> tactileSpring(visibilityThreshold: T? = null): SpringSpec<T> =
        spring(
            dampingRatio = 0.70f,
            stiffness = 460f,
            visibilityThreshold = visibilityThreshold,
        )
}
```

### 7.2 Mandatory 120Hz Layout/Draw-Phase Spring Application (Fix #7)
- **Apply `DuolioGlassMotion.liquidSpring()` across:**
  1. **Folder Open / Close** (`FolderPanel.kt`, `LargeFolderTile.kt`)
  2. **Home Page Flips & Dock Reveal** (`HomeWorkspace.kt`)
  3. **App Launch / Return** (`LauncherScreen.kt`)
  4. **macOS Launchpad Full-Screen Overlay** (`LaunchpadOverlay.kt`)
  5. **Spotlight & Quick Look Floating Modals** (`Spotlight.kt`, `QuickLookModal.kt`)
  6. **Screen Rotation / Fold Layout Transitions**
- **120Hz Anti-Lag Rule:** Read `animatable.value` **strictly inside `Modifier.graphicsLayer { scaleX = ...; scaleY = ...; alpha = ...; translationY = ... }` or `Modifier.offset { ... }`** — NEVER inside Composable body scope — guaranteeing **0 recompositions/frame** throughout every spring trajectory!
- **Reduce Motion Guard:** When `LocalReduceMotion.current == true`, use `snap()` instead of spring overshoot.

---

## 8. PILLAR 8 — MATHEMATICALLY VALID CONTINUOUS SQUIRCLE GEOMETRY & LIVE `CORNER CURVATURE` SLIDER (BATCH 3 — FIXES #4, #6 & #17)

### 8.1 Fixing the Broken Bézier Kink (Fix #4 — True Symmetric $C^1$ Tangent-Continuous Squircle)
Previously, placing `P2 = (w - c2, c2)` off the right vertical edge `x = w` created a **3.6°–6.2° hard tangent kink** and pinwheel asymmetry at all 4 corners.

**Mathematically Verified Replacement (`ContinuousSquircleShape.kt`, `package com.mccal.folio`):**
For a rectangle of width $w$, height $h$, corner extent $p = \min(\text{baseRadius} \cdot (1 + 0.36 \cdot \text{curvature}), \min(w, h) / 2)$, and smoothing inset $k = p \cdot (0.44 - 0.24 \cdot \text{curvature})$ (where $\text{curvature} \in [0, 1]$):

- **Top-Right Corner (`(w - p, 0)` → `(w, p)`):**
  - $P_0 = (w - p,\; 0)$
  - $P_1 = (w - k,\; 0)$ — **lies strictly on top edge $y = 0$**, so entry tangent $P_1 - P_0 = (p - k,\; 0) \parallel (1, 0)$ (exact **$0.00^\circ$** tangent angle!)
  - $P_2 = (w,\; k)$ — **lies strictly on right edge $x = w$**, so exit tangent $P_3 - P_2 = (0,\; p - k) \parallel (0, 1)$ (exact **$0.00^\circ$** tangent angle!)
  - $P_3 = (w,\; p)$
- **Bottom-Right, Bottom-Left, Top-Left Corners:** Exact $90^\circ$ rotations / horizontal-vertical mirror reflections of the Top-Right control polygon!
  - **Bottom-Right:** $P_0=(w, h-p), P_1=(w, h-k), P_2=(w-k, h), P_3=(w-p, h)$
  - **Bottom-Left:** $P_0=(p, h), P_1=(k, h), P_2=(0, h-k), P_3=(0, h-p)$
  - **Top-Left:** $P_0=(0, p), P_1=(0, k), P_2=(k, 0), P_3=(p, 0)$
- **Mathematical Guarantees (verified in `SquircleAndGyroSpecularTest`):**
  1. **Zero tangent kink ($C^1$ continuous everywhere):** Entry & exit tangents match the straight edges to `1e-5` rad at all 8 transition points.
  2. **Exact 4-corner symmetry:** Reflecting the generated path across $x = w/2$ or $y = h/2$ produces identical point sets (zero pinwheel skew).
  3. **Apple Smoothness Curve:** At `curvature = 0f`, $k / p = 0.44 \approx 1 - 0.5523$ (matches a classic circular arc); as `curvature → 1f`, $p$ expands gracefully up to $+36\%$ along each straight edge while $k / p \to 0.20$, producing the iconic gradual Apple continuous squircle curvature transition!

### 8.2 PrismalAGSL SDF Synchronization & Unclipped 3rd-Party Icon Packs (Fixes #6 & #17)
1. **Live `Corner Curvature` Slider (`cornerCurvature: Float = 0.55f`):**
   - Persisted in `LauncherState` JSON (`"cornerCurvature"`), exposed in *Settings › Wallpaper & Appearance* directly beneath the Liquid Glass sliders with live `SettingsPeek` reveal.
   - Provided via `LocalCornerCurvature`.
2. **Shader–Shape–Rim Lock (Fix #6):**
   - Feed unified `(effectiveCornerRadius, cornerCurvature)` from `LocalCornerCurvature` simultaneously into:
     1. Compose **`ContinuousSquircleShape(baseRadius, cornerCurvature)`**
     2. **`duolioGyroSpecularRim(shape = squircleShape, ...)`** (using `drawWithCache` + `drawOutline`)
     3. **PrismalAGSL's `drawPrismalGlass` shape / radius / smoothing parameter** (per MCP `context7` `/styropyr0/prismalagsl` verification in Batch 1) — ensuring the AGSL optical meniscus, squircle clip boundary, and gyroscope rim stay **100% locked together** as the slider moves!
3. **3rd-Party Clear Icon Pack Protection (Fix #17):**
   - `Corner Curvature` shapes **Widgets, Smart Stacks, 1×1 & 2×2 Folders, Open Folder Cards, Dock/Side Bar Capsules, Spotlight, Quick Look, and standard/adaptive system icons**.
   - **3rd-Party Icon Packs remain 100% UNTINTED AND UNCLIPPED by default** so built-in transparent specular edges and drop shadows of Clear Liquid Glass icon packs are NEVER sliced off!
   - Optional opt-in setting **`Clip icon pack shapes`** (`clipIconPackShapes: Boolean = false`) available under *Settings › Icons & Appearance* for users who explicitly want to force-clip non-adaptive 3rd-party icons.

---

## 9. PILLAR 9 — PINCH-TRIGGERED FULL-SCREEN macOS LAUNCHPAD OVERLAY (REMOVED FROM APP LIBRARY!) (BATCH 3 — FIX #14)

### 9.1 Clean Architectural Separation: App Library vs. macOS Launchpad
1. **Clean Up App Library (`AppLibrary.kt` & `CustomizationSheet.kt`):**
   - **DELETE** `AppLibraryStyle` picker (`Categories | Launchpad`) from *Settings › Search & App Library* and remove `app_library_style` from the Settings Search index.
   - **App Library** (rightmost Home page) is now **100% pure iOS `Categories`** (keeping Custom Categories CRUD intact) — zero pager swipe conflicts!
2. **Dedicated Top-Level Full-Screen Overlay (`LaunchpadOverlay.kt`, `package com.mccal.folio`):**
   - Hosted at top-level `zIndex(45f)` inside `LauncherScreen`'s Prismal Backdrop Root — **completely outside** Home's `HorizontalPager` so left/right Launchpad paging is 100% conflict-free!
   - **Also** register **`Open Launchpad`** (`FolioAction.OPEN_LAUNCHPAD`) in *Settings › Gestures & Actions* alongside the `Pinch Home for Launchpad` toggle (`pinchToLaunchpad: Boolean = true`).

### 9.2 `PointerEventPass.Initial` Zero-Conflict 2-Finger Pinch Trigger (Fix #14)
- **Root-Cause Prevention:** Observing touch in `PointerEventPass.Main` allowed `HorizontalPager` to begin scrolling between finger-1 down and finger-2 down, leaving Home visibly drifted behind Launchpad.
- **Exact Fix (`LaunchpadPinchDetector.kt`):**
  - Inspect pointer events in **`PointerEventPass.Initial`**:
    - While `pressedCount < 2`: **DO NOT consume ANY event** → **0ms latency impact** on single-finger tap, icon drag, long-press, or Home paging!
    - The exact frame `pressedCount >= 2`: immediately **consume pointer changes in `Initial` pass** so `HorizontalPager` freezes in place with zero drift!
    - When cumulative 2-finger zoom drops below **`0.84f`** → fire `onPinchIn()` (summons Launchpad via `DuolioGlassMotion.liquidSpring()`, and cleanly calls `coroutineScope.launch { homePagerState.animateScrollToPage(homePagerState.currentPage) }` if sub-slop drift occurred before finger 2 landed).
    - Inside `LaunchpadOverlay`, 2-finger pinch-out (`> 1.16f`), Android system **Back** (`BackHandler`), tapping empty canvas, or tapping the Prismal close pill cleanly dismisses Launchpad with interruptible spring physics!
- **Launchpad UI Polish:**
  - Floating PrismalAGSL Liquid Glass search bar (`Search Launchpad…`), `4 × 6` (portrait) / `6 × 5` (landscape) app grid (preserving untouched 3rd-party Clear icon pack + long-press `AppContextMenu`), and floating PrismalAGSL interactive page-dot capsule at bottom (strictly respecting Zero-Nested-Refraction!).

---

## 10. PILLAR 10 — PERMISSION-SAFE SPOTLIGHT QUICK LOOK POP-UP PREVIEW (BATCH 3 — FIX #13)

### 10.1 Rich Floating Prismal Glass Quick Look Architecture (`QuickLookModal.kt`, `package com.mccal.folio`)
Long-pressing (`combinedClickable(onClick = ..., onLongClick = ...)` with `FolioHaptic.PickedUp`) any active Spotlight result or suggestion opens a floating **PrismalAGSL Liquid Glass** preview card (`ContinuousSquircleShape(28.dp)` + `duolioGyroSpecularRim` + `DuolioGlassMotion.liquidSpring()`) **without closing Spotlight or clearing the search query**!

### 10.2 Permission-Safe & Zero-Dead-Code Rules (Fix #13)
1. **Active Spotlight Provider Audit (ZERO Dead Code!):**
   - Before wiring `QuickLookItem` variants, inspect existing providers in `Spotlight.kt`.
   - Bind Quick Look **ONLY to active Spotlight result types actually produced by `Spotlight.kt`**:
     - `QuickLookItem.App` (always active)
     - `QuickLookItem.WebLink` (active for URLs / web search results)
     - `QuickLookItem.Contact` (active when Contacts provider is enabled/present)
     - `QuickLookItem.TextResult` (active for Math / Calculator / Clipboard / BYOK AI results)
     - `QuickLookItem.LocalFile` (**ONLY wire if `Spotlight.kt` already has an active MediaStore/local file provider** — otherwise omit this branch rather than shipping unreachable dead code!).
2. **`SecurityException` Crash Guard on `LauncherApps.getShortcuts` (Fix #13):**
   - Always check **`if (launcherApps.hasShortcutHostPermission())`** wrapped in `runCatching` on `Dispatchers.IO` before querying dynamic/static app shortcuts!
   - When Duolio is **not yet set as Default Home App** (e.g., first test install), gracefully display real `PackageInfo` (`versionName`, last updated timestamp, package name) + working **`Open`**, **`App Info`**, and **`Copy`** actions (zero crash!).
3. **Zero-Nested-Refraction Inside Quick Look:**
   - Outer Quick Look card uses top-level `duolioPrismalGlass` + `duolioGyroSpecularRim`.
   - Inner `[Open]`, `[Copy]`, `[Share]` action buttons and shortcut rows use flat translucent fills + hairline borders (NEVER nested `drawPrismalGlass`!).
4. **Dismissal:** Tapping scrim outside card, tapping `[✕]`, or pressing Android **Back** (`BackHandler`) dismisses ONLY Quick Look via `DuolioGlassMotion.liquidSpring()`, leaving Spotlight open underneath!

---

## 11. COMPLETE 3-LOCALE STRING DICTIONARY, 7 TARGETED UNIT TESTS, `v0.25` RELEASE PACKAGING & 15-POINT QA RUBRIC

### 11.1 Complete 3-Locale String Additions (`values`, `values-ko`, `values-b+zh+Hans` — 100% Parity!)

#### A. English (`app/src/main/res/values/strings.xml`)
```xml
<!-- Duolio v0.25: Prismal Liquid Glass Decoupled Sliders, Gyro Specular & Squircle -->
<string name="glass_blur_slider">Blur</string>
<string name="glass_tint_slider">Tint &amp; transparency</string>
<string name="glass_tint_ultra_clear">Ultra Clear</string>
<string name="glass_tint_tinted">Tinted</string>
<string name="glass_liquid_slider">Liquid refraction</string>
<string name="glass_liquid_sliders_note">Adjust Blur, Transparency, and Liquid lensing independently. Keep Blur low with high Liquid for crystal bubbling glass.</string>
<string name="gyro_specular_rim">Gyroscope specular rim</string>
<string name="gyro_specular_rim_note">Shifts subtle glass edge reflections smoothly as you tilt your phone.</string>
<string name="corner_curvature">Corner curvature</string>
<string name="corner_curvature_note">Smooth Apple-style continuous squircle curve for widgets, folders, glass panels, and system icons.</string>
<string name="clip_icon_pack_shapes">Clip icon pack shapes</string>
<string name="clip_icon_pack_shapes_note">Keep off to preserve built-in transparent rims of third-party icon packs.</string>
<string name="settings_keywords_liquid_sliders">blur tint transparency liquid refraction ultra clear gyro specular squircle corner curvature clip icon pack</string>

<!-- Duolio v0.25: Nova-Style Subgrid Toggle & Adaptive Dock Buffer -->
<string name="subgrid_positioning">Subgrid positioning</string>
<string name="subgrid_positioning_note">Allows icons and widgets to snap halfway between grid lines without overlap.</string>
<string name="side_bar_edge_buffer">Side Bar edge buffer</string>
<string name="bottom_dock_vertical_offset">Bottom dock vertical offset</string>
<string name="bottom_dock_vertical_offset_note">Raises or lowers the horizontal dock relative to the bottom edge.</string>
<string name="settings_keywords_subgrid">subgrid half grid nova positioning snap</string>

<!-- Duolio v0.25: Page-1 Widget-First Canvas & Top 1/3 Dead Zone -->
<string name="widget_first_page1">Widget-First Page 1</string>
<string name="widget_first_page1_note">Dedicates Page 1 cleanly to Widgets and Dock; swipe to Page 2 for your app grid.</string>
<string name="avoid_top_dead_zone">Avoid top 1/3 dead zone</string>
<string name="avoid_top_dead_zone_note">Keeps interactive widgets and controls in the comfortable lower reach zone, clear of the punch-hole.</string>
<string name="page1_widget_first_hint">Page 1 is Widget-First. Drag apps to Page 2.</string>
<string name="settings_keywords_widget_first">widget first duo outer page 1 dead zone reachability one hand</string>

<!-- Duolio v0.25: Pinch macOS Launchpad & Spotlight Quick Look -->
<string name="pinch_to_launchpad">Pinch Home for Launchpad</string>
<string name="pinch_to_launchpad_note">Pinch inward with two fingers on Home to open the full-screen glass Launchpad grid.</string>
<string name="action_open_launchpad">Open Launchpad</string>
<string name="quick_look_title">Quick Look</string>
<string name="quick_look_open">Open</string>
<string name="quick_look_copy">Copy</string>
<string name="quick_look_share">Share</string>
<string name="quick_look_app_info">App info</string>
<string name="quick_look_copied">Copied to clipboard</string>
<string name="quick_look_version">Version %1$s</string>
<string name="quick_look_shortcuts">Shortcuts</string>
<string name="quick_look_hint">Hold any result for Quick Look preview</string>
```

#### B. Korean (`app/src/main/res/values-ko/strings.xml`)
```xml
<!-- Duolio v0.25: Prismal Liquid Glass Decoupled Sliders, Gyro Specular & Squircle -->
<string name="glass_blur_slider">블러</string>
<string name="glass_tint_slider">틴트 및 투명도</string>
<string name="glass_tint_ultra_clear">초투명</string>
<string name="glass_tint_tinted">틴트</string>
<string name="glass_liquid_slider">리퀴드 굴절</string>
<string name="glass_liquid_sliders_note">블러, 투명도, 리퀴드 굴절을 독립적으로 조절합니다. 블러를 낮추고 리퀴드를 높이면 선명한 물방울 유리가 됩니다.</string>
<string name="gyro_specular_rim">자이로스코프 테두리 반사광</string>
<string name="gyro_specular_rim_note">휴대전화를 기울이면 유리 가장자리의 은은한 빛 반사가 함께 움직입니다.</string>
<string name="corner_curvature">모서리 곡률 (스쿼클)</string>
<string name="corner_curvature_note">위젯, 폴더, 유리 패널 및 기본 아이콘의 Apple 스타일 연속 스쿼클 곡률을 조절합니다.</string>
<string name="clip_icon_pack_shapes">아이콘 팩 모양 자르기</string>
<string name="clip_icon_pack_shapes_note">외부 투명 아이콘 팩의 테두리 효과를 유지하려면 꺼두세요.</string>
<string name="settings_keywords_liquid_sliders">블러 틴트 투명도 리퀴드 굴절 초투명 자이로 반사 스쿼클 모서리 곡률 아이콘 팩</string>

<!-- Duolio v0.25: Nova-Style Subgrid Toggle & Adaptive Dock Buffer -->
<string name="subgrid_positioning">서브그리드 배치</string>
<string name="subgrid_positioning_note">아이콘과 위젯이 겹치지 않고 격자선 절반 위치에 맞춰집니다.</string>
<string name="side_bar_edge_buffer">사이드 바 가장자리 여백</string>
<string name="bottom_dock_vertical_offset">하단 독 세로 위치</string>
<string name="bottom_dock_vertical_offset_note">화면 아래쪽에서 하단 독의 높낮이를 조절합니다.</string>
<string name="settings_keywords_subgrid">서브그리드 절반 격자 배치</string>

<!-- Duolio v0.25: Page-1 Widget-First Canvas & Top 1/3 Dead Zone -->
<string name="widget_first_page1">1페이지 위젯 우선 캔버스</string>
<string name="widget_first_page1_note">첫 페이지를 위젯과 독 전용으로 깔끔하게 비우고, 앱 그리드는 2페이지부터 표시합니다.</string>
<string name="avoid_top_dead_zone">상단 1/3 데드존 피하기</string>
<string name="avoid_top_dead_zone_note">펀치홀과 상단 영역을 피해 한 손으로 닿기 편한 하단 2/3 영역에 배치합니다.</string>
<string name="page1_widget_first_hint">1페이지는 위젯 전용입니다. 앱은 2페이지로 드래그하세요.</string>
<string name="settings_keywords_widget_first">위젯 우선 1페이지 데드존 한손 조작</string>

<!-- Duolio v0.25: Pinch macOS Launchpad & Spotlight Quick Look -->
<string name="pinch_to_launchpad">홈 화면 핀치로 Launchpad 열기</string>
<string name="pinch_to_launchpad_note">홈 화면에서 두 손가락을 오므려 전체 화면 Launchpad 그리드를 엽니다.</string>
<string name="action_open_launchpad">Launchpad 열기</string>
<string name="quick_look_title">훑어보기</string>
<string name="quick_look_open">열기</string>
<string name="quick_look_copy">복사</string>
<string name="quick_look_share">공유</string>
<string name="quick_look_app_info">앱 정보</string>
<string name="quick_look_copied">클립보드에 복사됨</string>
<string name="quick_look_version">버전 %1$s</string>
<string name="quick_look_shortcuts">단축어</string>
<string name="quick_look_hint">결과를 길게 눌러 훑어보기</string>
```

#### C. Simplified Chinese (`app/src/main/res/values-b+zh+Hans/strings.xml`)
```xml
<!-- Duolio v0.25: Prismal Liquid Glass Decoupled Sliders, Gyro Specular & Squircle -->
<string name="glass_blur_slider">模糊强度</string>
<string name="glass_tint_slider">色调与透明度</string>
<string name="glass_tint_ultra_clear">极清通透</string>
<string name="glass_tint_tinted">磨砂着色</string>
<string name="glass_liquid_slider">液态折射</string>
<string name="glass_liquid_sliders_note">独立调节模糊、透明度与液态折射。低模糊配高液态折射可呈现晶莹饱满的水珠边缘效果。</string>
<string name="gyro_specular_rim">陀螺仪边缘高光</string>
<string name="gyro_specular_rim_note">倾斜手机时，玻璃边缘的细腻反光会随之动态流动。</string>
<string name="corner_curvature">超椭圆圆角曲率</string>
<string name="corner_curvature_note">调节小组件、文件夹、玻璃面板与系统图标的 Apple 风格连续超椭圆曲率。</string>
<string name="clip_icon_pack_shapes">裁剪图标包形状</string>
<string name="clip_icon_pack_shapes_note">保持关闭以完整保留第三方透明图标包的自带边缘光泽。</string>
<string name="settings_keywords_liquid_sliders">模糊 色调 透明度 液态 折射 陀螺仪 高光 超椭圆 圆角 曲率 图标包</string>

<!-- Duolio v0.25: Nova-Style Subgrid Toggle & Adaptive Dock Buffer -->
<string name="subgrid_positioning">半格对齐</string>
<string name="subgrid_positioning_note">允许图标和小组件停留在网格线中间位置，且不会重叠。</string>
<string name="side_bar_edge_buffer">侧边栏边缘间距</string>
<string name="bottom_dock_vertical_offset">底部程序坞垂直高度</string>
<string name="bottom_dock_vertical_offset_note">上下调节底部水平程序坞距离屏幕底部的偏移高度。</string>
<string name="settings_keywords_subgrid">半格 对齐 网格</string>

<!-- Duolio v0.25: Page-1 Widget-First Canvas & Top 1/3 Dead Zone -->
<string name="widget_first_page1">首页纯小组件画布</string>
<string name="widget_first_page1_note">第 1 页仅展示清爽的小组件与程序坞，左滑至第 2 页查看应用网格。</string>
<string name="avoid_top_dead_zone">避开顶部 1/3 死区</string>
<string name="avoid_top_dead_zone_note">避开挖孔和难以单手触及的顶部区域，将交互元素置于舒适下半区。</string>
<string name="page1_widget_first_hint">第 1 页为纯小组件画布，请将应用拖至第 2 页。</string>
<string name="settings_keywords_widget_first">首页 小组件 画布 顶部 死区 单手</string>

<!-- Duolio v0.25: Pinch macOS Launchpad & Spotlight Quick Look -->
<string name="pinch_to_launchpad">双指捏合打开 Launchpad</string>
<string name="pinch_to_launchpad_note">在主屏幕双指捏合即可呼出全屏液态玻璃 Launchpad 网格。</string>
<string name="action_open_launchpad">打开 Launchpad</string>
<string name="quick_look_title">快速查看</string>
<string name="quick_look_open">打开</string>
<string name="quick_look_copy">复制</string>
<string name="quick_look_share">分享</string>
<string name="quick_look_app_info">应用信息</string>
<string name="quick_look_copied">已复制到剪贴板</string>
<string name="quick_look_version">版本 %1$s</string>
<string name="quick_look_shortcuts">快捷方式</string>
<string name="quick_look_hint">长按任意结果可快速预览</string>
```

---

### 11.2 Seven Fast Targeted Unit Test Suites (`package com.mccal.folio`, Fix #18)

All unit tests live in `app/src/test/java/com/mccal/folio/`:

1. **`DuolioLiquidSlidersTest.kt` (Batch 1 — Matches Canonical Fix #1, #9, #10):**
   - Verifies canonical defaults: `toneMode == AUTO`, `blurAmount == 0.25f` (`blurDp == 6f`), `tintAmount == 0.28f`, `liquidAmount == 0.65f`, `gyroSpecularEnabled == true`.
   - Verifies decoupling: `blurAmount = 0f, liquidAmount = 1f` yields `blurDp == 0f` while `refractionStrength == 0.92f` and `chromaticAberration == 0.08f` (strictly `<= 0.08f`, zero rainbow mud!).
   - Verifies `blurAmount = 1f` yields `blurDp == 24f`.
   - Verifies pure neutral tint (zero blue bias): Light `Color.White` (`alpha` spans `0.04f..0.42f`); Dark `Color(0xFF0A0A0D)` (`alpha` spans `0.12f..0.62f`) monotonically across `tintAmount in 0f..1f`.
   - Verifies `wallpaperLuminance = 0.85f` (`> 0.75f`) activates adaptive charcoal scrim (`0.08f..0.15f`) and ambient glyph shadow; `wallpaperLuminance = 0.40f` keeps adaptive scrim `0f`.
   - Verifies `resolveGlassTier(apiLevel)` returns `LIQUID_AGSL` for API 33+, `RENDER_EFFECT_BLUR` for API 31–32, and `TRANSLUCENT_SCRIM` for API 30!
   - Verifies `reduceMotion = true` forces `refractionStrength == 0f` and `chromaticAberration == 0f`.
2. **`DuolioV025SettingsCleanupTest.kt` (Batch 1):**
   - Verifies `LauncherState` JSON round-trips `toneMode`, `blurAmount`, `tintAmount`, `liquidAmount`, `gyroSpecularEnabled`, `subgridEnabled`, `bottomDockVerticalOffsetDp`, `widgetFirstPage1`, `widgetFirstMigratedItemIds`, `widgetFirstInsertedPage`, `avoidTopDeadZone`, `cornerCurvature`, `clipIconPackShapes`, and `pinchToLaunchpad`.
   - Verifies deleted keys (`fit_more_dock_apps`, `preview_device_frame`, `app_library_style`, `home_placement_mode` Freeform) are completely absent from Settings Search!
3. **`SettingsSearchCoverageTest.kt` (Batch 1 + Gate 1 — Fix #18):**
   - Existing repo coverage test updated cleanly so 100% of remaining & new `v0.25` Settings items resolve in Settings Search with zero dead/orphaned keys!
4. **`HomeGridAndSubgridFixTest.kt` (Batch 2 — Matches Fix #16):**
   - Verifies `computeSafeTopRowPitchPx`: when rows 0–1 have no widgets, `topPitch >= normalRowHeightPx` and `>= iconSize + labelHeight + extraGap` (zero Row-0/Row-1 overlap!).
   - Verifies `resolveDraggedVisualCenter`: identical cell hit regardless of where on the tile the finger grabbed.
   - Verifies **Multi-Cell Widget Anchor Math (Fix #16):**
     - `1×1` icon at `centerColF = 2.0f, centerRowF = 3.0f` resolves `topLeftColF = 2.0f, topLeftRowF = 3.0f`.
     - `2×2` widget at `centerColF = 1.5f, centerRowF = 1.5f` resolves `topLeftColF = 1.0f, topLeftRowF = 1.0f` (NOT `(2, 2)`!).
     - `4×2` widget at `centerColF = 1.5f, centerRowF = 0.5f` resolves `topLeftColF = 0.0f, topLeftRowF = 0.0f`!
   - Verifies Nova-style doubled half-grid occupancy: valid `0.5` placements succeed, overlapping `2×2` half-cell footprints are rejected, and `settleHalfGridToWholeGrid` rounds cleanly back to whole cells with zero lost apps!
5. **`WidgetFirstAndDockBufferTest.kt` (Batch 2 — Matches Fix #15):**
   - Verifies `migratePage0AppsToPage1` moves Page 0 apps to Page 1 while keeping Page 0 widgets untouched and capturing `WidgetFirstMigrationSnapshot`.
   - Verifies **`restorePage0AppsFromSnapshot` (Fix #15):** toggling OFF returns all migrated apps to Page 0, deletes the inserted page when empty, and repeated ON→OFF→ON→OFF cycles leave **exact original page count & zero lost apps**!
   - Verifies `computeSafeEffectiveRows` clamps `configuredRows = 10` safely when `avoidTopDeadZone == true` on a normal grid page so rows NEVER compress below `minSafePitchDp`!
   - Verifies adaptive Dock buffer: horizontal `sideBarEdgeBufferDp` when `isBottomDock == false`, vertical `bottomDockVerticalOffsetDp` when `isBottomDock == true`!
6. **`SquircleAndGyroSpecularTest.kt` (Batch 3 — Matches Fixes #2 & #4):**
   - Verifies `ContinuousSquircleShape` produces a closed non-empty `Outline.Generic` across `curvature in 0f..1f`, never throws on `Size.Zero` or tiny `2×2 px` boxes.
   - Verifies **mathematical $C^1$ tangent continuity & 4-corner symmetry (Fix #4):** Top-Right entry control point $P_1.y == 0f$, exit control point $P_2.x == width$, and all 4 corners are exact reflections of each other (`bounds` symmetric about `(w/2, h/2)`).
   - Verifies canonical `GyroSpecularMath.tiltToSpecular(prev, rawRollRad, rawPitchRad, alpha)` smoothly low-pass filters into `[-1f..1f]` and wraps `angleDeg` into `[0f..360f)`.
7. **`LaunchpadPinchAndQuickLookTest.kt` (Batch 3 — Matches Fixes #13 & #14):**
   - Verifies pinch-in (`< 0.84f`) opens Launchpad, pinch-out (`> 1.16f`) dismisses Launchpad, and single-finger events (`pressedCount == 1`) NEVER trigger pinch.
   - Verifies `QuickLookHelper.safeDisplayHost`, `truncatePreviewText` (`<= 600` chars), and graceful empty shortcuts list when `hasShortcutHostPermission == false`.

---

### 11.3 Version `v0.25` Signed Release Packaging (`Duolio-v0.25-release.apk`, Fix #18)

1. **Bump `app/build.gradle.kts` (End of Batch 3):**
   - `val folioVersion = "0.25"` (`versionName = "0.25"`)
   - `versionCode = 102025` (monotonic increment above `102024`)
2. **Execute ONLY Gate 1 and Gate 2 at the end of Batch 3 (NO `--rerun-tasks`, NO full lint/debug/test sweeps!):**
   - **Gate 1 (All 7 Targeted Unit Tests — includes `SettingsSearchCoverageTest`!):**
     ```bash
     source tools/dev-env.sh && ./gradlew :app:compileDebugKotlin :app:testDebugUnitTest \
       --tests "com.mccal.folio.DuolioLiquidSlidersTest" \
       --tests "com.mccal.folio.DuolioV025SettingsCleanupTest" \
       --tests "com.mccal.folio.SettingsSearchCoverageTest" \
       --tests "com.mccal.folio.HomeGridAndSubgridFixTest" \
       --tests "com.mccal.folio.WidgetFirstAndDockBufferTest" \
       --tests "com.mccal.folio.SquircleAndGyroSpecularTest" \
       --tests "com.mccal.folio.LaunchpadPinchAndQuickLookTest"
     ```
   - **Gate 2 (Signed Release APK):**
     ```bash
     source tools/dev-env.sh && source "$HOME/.duolio-keys/release-env.sh" && bash tools/build-release.sh
     ```
   - Verify `app/build/outputs/apk/release/Duolio-v0.25-release.apk`: `applicationId = com.duolio.launcher`, `versionName = 0.25`, `versionCode = 102025`, `debuggable = false`, `apksigner verify` PASS with `$HOME/.duolio-keys/duolio-release.jks`.

---

### 11.4 15-Point Physical Device QA Acceptance Rubric

1. **Genuine PrismalAGSL SDK 33+ `Liquid` Look (Zero Bluish Fog & Zero Nested Glare):** Light & Dark glass match `styropyr0/PrismalAGSL` (`image_6f9c6c81.png`) — crystal neutral center + bulging curved optical rim, zero nested double-refraction glare, and crisp readability even over bright white wallpaper areas (`luminance > 0.75`).
2. **3 Independent Live Sliders (Light & Dark, 120fps):** Sliding `Blur` (`0..24dp`), `Tint & transparency` (`Ultra Clear → Tinted`), and `Liquid refraction` visibly updates Dock, Side Bar, Widgets, Open Folder, Spotlight, Quick Look, & Preview with zero recomposition stutter; low Blur + high Liquid delivers clear bubbling glass!
3. **Frameless Permission-Safe Current-Device Preview:** Fake phone bezel & *General › Preview Frame* are gone; preview matches actual phone aspect ratio with zero `WallpaperManager.getDrawable()` crashes.
4. **Normal Grid Rock-Solid (1×1 Icons & Multi-Cell Widgets):** Row-0/Row-1 icons (`Writer Journal` & `Phone`) NEVER overlap; drag drop-preview sits pixel-for-pixel underneath BOTH `1×1` icons AND `2×2`/`4×2` widgets!
5. **Nova-Style `Subgrid` Toggle (Freeform Deleted):** Normal Grid is default; toggling `Subgrid positioning` ON snaps in `0.5`-cell increments with zero overlap; toggling OFF restores cleanly with zero lost apps; Freeform mode is completely gone!
6. **Home Screen & Dock Decluttered + Adaptive Dock Buffer:** `Fit more dock apps`, `Slab Phone Ergonomics`, `Layout Style`, `Slab Phone Proportions`, & `Protect side from back gesture` are gone; `Scrollable Dock` works smoothly; Dock Buffer switches cleanly between Horizontal `Side Bar edge buffer` and Vertical `Bottom dock vertical offset`!
7. **Page-1 "Widget-First" Canvas + Lossless Restore + Row-Safe Top 1/3 Dead Zone:** Toggling `Widget-First Page 1` ON cleanly moves Page 0 apps to Page 1; toggling OFF restores them with zero orphaned blank pages; `Avoid top 1/3 dead zone` never crushes 8–10 Home Rows!
8. **Touch-Safe Smart Widget Stacks (`DuolioWidgetHostView`):** Scrollable widgets (Calendar/Notes/News) NEVER hijack Home horizontal swipes, Edit Mode drags, or Smart Stack switching!
9. **Zero-Recomposition Gyroscope Specular Rim Glow:** Tilting smoothly glides a razor-thin squircle-locked specular rim via `drawWithCache`/`drawOutline` (0 recompositions/sec, stops immediately on screen-off/background/Reduce Motion).
10. **Interruptible 120fps Spring Physics:** Mid-flight tap reversals on Folders, Spotlight, Launchpad, & Quick Look smoothly redirect velocity with zero snap or jitter.
11. **True Symmetric Continuous Squircle + Curvature Slider (3P Icon Packs Protected):** Widgets, Folders, Glass Capsules, Spotlight, & Quick Look share smooth kink-free squircles synced with PrismalAGSL; 3rd-party Clear Liquid Glass icon packs remain 100% untinted & unclipped by default!
12. **Zero-Drift Pinch macOS Launchpad (Removed From App Library):** App Library is strictly clean iOS `Categories` (with Custom Categories CRUD); 2-finger pinch-in (`PointerEventPass.Initial`) freezes Home cleanly and swoops open conflict-free full-screen Launchpad; pinch-out / Back exits cleanly.
13. **Permission-Safe Spotlight Quick Look Pop-Up:** Long-pressing any active Spotlight result opens a floating Prismal glass card (`Open`, `Copy`, `Share`) without closing Spotlight and without crashing when Duolio is not yet Default Home App!
14. **Clear-Backdrop Liquid Folder Preserved:** Opening any folder keeps Home & wallpaper behind it sharp & unblurred while the squircle Prismal Liquid Glass card refracts it cleanly.
15. **Fast Build & `v0.25` Signed Release Verified:** `Duolio-v0.25-release.apk` (`versionName = 0.25`, `versionCode = 102025`), 100% `Duolio` branding, 3-locale parity, built cleanly across Batch 1 → Batch 2 → Batch 3 + Gate 1 & Gate 2!

---

## 12. MANDATORY COMPLETION REPORT & HARD STOP

After **Batch 1 → Batch 2 → Batch 3**, **Gate 1**, and **Gate 2** all exit `0`, output a concise **Bahasa Indonesia** report covering:
1. **Batch 1 (`PrismalAGSL` SDK 33+ `Liquid` + 3 Sliders + Preview + Settings Cleanup):** Confirmation of zero blue bias, 0–24dp blur, `<= 0.08f` CA, Zero-Nested-Refraction, Bright-Wallpaper Adaptive Contrast (`> 0.75`), SDK < 33 fallback, frameless safe preview, deleted legacy settings, and adaptive Side Bar / Bottom Dock Buffer.
2. **Batch 2 (Normal Grid Fix + Nova `Subgrid` + `DuolioWidgetHostView` + Widget-First Page 1):** Confirmation of Row-0/1 non-overlap fix, `visualCenter` + multi-cell widget anchor fix, Freeform deletion, lossless Widget-First restore, row-safe Top 1/3 Dead Zone clamp, and Smart Stack touch interceptor.
3. **Batch 3 (Symmetric Squircle + 0-Recomposition Gyro Rim + Pinch Launchpad + Permission-Safe Quick Look):** Confirmation of symmetric $C^1$ squircle synced with PrismalAGSL (unclipped 3P icon packs), draw-phase-only `drawOutline` gyro rim, `Initial`-pass 2-finger pinch Launchpad (removed from App Library), and `hasShortcutHostPermission()`-safe Quick Look.
4. **Fast Release Build (`Duolio-v0.25-release.apk`):** Exact APK path, size in MB, `versionName = 0.25`, `versionCode = 102025`, `apksigner verify` PASS, and confirmation that all 7 Gate 1 unit tests (including `SettingsSearchCoverageTest`) passed.
5. **HARD STOP** — wait for the user to install **`Duolio-v0.25-release.apk`** and share hands-on feedback!

---

## 13. COPY-PASTE-READY KOTLIN REFERENCE BLUEPRINTS (REV 2 — 100% SYNCHRONIZED, STRICTLY `package com.mccal.folio`)

> **SINGLE-SOURCE-OF-TRUTH GUARANTEE:** Every type, field name, default constant, signature, and package name below is **100% identical** to Sections 0–11. Zero conflicting types, zero invented subpackages, zero Composition-phase animation/gyro reads!

### 13.1 Blueprint A — Normal Grid Fix, Multi-Cell Widget Anchor & Nova Doubled Half-Grid (`NovaSubgridOccupancy.kt`)

```kotlin
package com.mccal.folio

import androidx.compose.ui.geometry.Offset
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Exact Nova-Launcher-style half-grid placement engine (`package com.mccal.folio`).
 * - Whole-grid cell (col, row) with span (colSpan, rowSpan) maps to:
 *     hx = col * 2, hy = row * 2, hw = colSpan * 2, hh = rowSpan * 2
 * - `subgridEnabled == true`: step = 1 (0.5-cell increments) with full 2*colSpan x 2*rowSpan occupancy -> ZERO overlap!
 * - `subgridEnabled == false`: step = 2 (strictly whole-integer cells).
 */
data class HalfGridRect(
    val id: String,
    val hx: Int,
    val hy: Int,
    val hw: Int,
    val hh: Int,
) {
    fun intersects(other: HalfGridRect): Boolean =
        hx < other.hx + other.hw &&
            hx + hw > other.hx &&
            hy < other.hy + other.hh &&
            hy + hh > other.hy
}

object NovaSubgridOccupancy {

    /**
     * Prevents Row-0 / Row-1 icon overlap (`clipboard_2026-11-29_11-06`).
     */
    fun computeSafeTopRowPitchPx(
        hasWidgetInTopTwoRows: Boolean,
        normalRowHeightPx: Float,
        widgetHalfRowPitchPx: Float,
        iconSizePx: Float,
        labelHeightPx: Float,
        extraGapPx: Float,
    ): Float {
        val minSafeAppPitch = iconSizePx + labelHeightPx + extraGapPx
        return if (!hasWidgetInTopTwoRows) {
            max(normalRowHeightPx, minSafeAppPitch)
        } else {
            max(widgetHalfRowPitchPx, minSafeAppPitch)
        }
    }

    /**
     * Resolves the visual center of the lifted dragged icon/widget rather than raw finger Y,
     * fixing upward-shifted drop previews.
     */
    fun resolveDraggedVisualCenter(
        pointerPosition: Offset,
        grabOffsetFromItemCenter: Offset,
        liftOffsetPx: Offset = Offset.Zero,
    ): Offset = pointerPosition - grabOffsetFromItemCenter + liftOffsetPx

    /**
     * Fix #16: Converts dragged visual center `(centerColF, centerRowF)` into top-left grid coordinates
     * so multi-cell widgets (2x2, 4x2) center their drop preview directly underneath the carried widget,
     * while 1x1 icons keep exact zero offset.
     */
    fun centerToTopLeftGridCoords(
        centerColF: Float,
        centerRowF: Float,
        colSpan: Int,
        rowSpan: Int,
    ): Pair<Float, Float> {
        val safeColSpan = colSpan.coerceAtLeast(1)
        val safeRowSpan = rowSpan.coerceAtLeast(1)
        val topLeftColF = centerColF - (safeColSpan - 1) / 2f
        val topLeftRowF = centerRowF - (safeRowSpan - 1) / 2f
        return topLeftColF to topLeftRowF
    }

    fun isPlacementFree(
        candidate: HalfGridRect,
        occupied: List<HalfGridRect>,
        gridCols: Int,
        gridRows: Int,
    ): Boolean {
        val maxHalfCols = gridCols * 2
        val maxHalfRows = gridRows * 2
        if (candidate.hx < 0 || candidate.hy < 0) return false
        if (candidate.hx + candidate.hw > maxHalfCols) return false
        if (candidate.hy + candidate.hh > maxHalfRows) return false
        return occupied.none { existing -> existing.id != candidate.id && existing.intersects(candidate) }
    }

    /**
     * Accepts continuous visual-center coordinates `(centerColF, centerRowF)` for ANY 1x1 icon or
     * multi-cell widget, converts to top-left anchor automatically, and snaps to the nearest valid
     * non-overlapping slot (whole cells when `subgridEnabled == false`, half-cells when `true`).
     */
    fun findNearestValidPlacementFromCenter(
        itemId: String,
        centerColF: Float,
        centerRowF: Float,
        colSpan: Int,
        rowSpan: Int,
        gridCols: Int,
        gridRows: Int,
        subgridEnabled: Boolean,
        occupied: List<HalfGridRect>,
    ): HalfGridRect? {
        val (topLeftColF, topLeftRowF) = centerToTopLeftGridCoords(
            centerColF = centerColF,
            centerRowF = centerRowF,
            colSpan = colSpan,
            rowSpan = rowSpan,
        )
        return findNearestValidPlacement(
            itemId = itemId,
            topLeftColF = topLeftColF,
            topLeftRowF = topLeftRowF,
            colSpan = colSpan,
            rowSpan = rowSpan,
            gridCols = gridCols,
            gridRows = gridRows,
            subgridEnabled = subgridEnabled,
            occupied = occupied,
        )
    }

    fun findNearestValidPlacement(
        itemId: String,
        topLeftColF: Float,
        topLeftRowF: Float,
        colSpan: Int,
        rowSpan: Int,
        gridCols: Int,
        gridRows: Int,
        subgridEnabled: Boolean,
        occupied: List<HalfGridRect>,
    ): HalfGridRect? {
        val step = if (subgridEnabled) 1 else 2
        val hw = colSpan.coerceAtLeast(1) * 2
        val hh = rowSpan.coerceAtLeast(1) * 2
        val maxHx = (gridCols * 2 - hw).coerceAtLeast(0)
        val maxHy = (gridRows * 2 - hh).coerceAtLeast(0)

        val desiredHx = (topLeftColF * 2f).roundToInt()
            .let { if (subgridEnabled) it else (it / 2) * 2 }
            .coerceIn(0, maxHx)
        val desiredHy = (topLeftRowF * 2f).roundToInt()
            .let { if (subgridEnabled) it else (it / 2) * 2 }
            .coerceIn(0, maxHy)

        val direct = HalfGridRect(itemId, desiredHx, desiredHy, hw, hh)
        if (isPlacementFree(direct, occupied, gridCols, gridRows)) return direct

        var best: HalfGridRect? = null
        var bestDistSq = Int.MAX_VALUE
        var hy = 0
        while (hy <= maxHy) {
            var hx = 0
            while (hx <= maxHx) {
                val cand = HalfGridRect(itemId, hx, hy, hw, hh)
                if (isPlacementFree(cand, occupied, gridCols, gridRows)) {
                    val dx = hx - desiredHx
                    val dy = hy - desiredHy
                    val distSq = dx * dx + dy * dy
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq
                        best = cand
                    }
                }
                hx += step
            }
            hy += step
        }
        return best
    }

    /**
     * Lossless reflow when `Subgrid positioning` is toggled OFF.
     * Returns `(settledOnPage, overflowForNextPage)` with ZERO lost icons.
     */
    fun settleHalfGridToWholeGrid(
        items: List<HalfGridRect>,
        gridCols: Int,
        gridRows: Int,
    ): Pair<List<HalfGridRect>, List<HalfGridRect>> {
        val settled = mutableListOf<HalfGridRect>()
        val overflow = mutableListOf<HalfGridRect>()
        val ordered = items.sortedWith(
            compareBy<HalfGridRect> { (it.hx % 2 != 0) || (it.hy % 2 != 0) }
                .thenBy { it.hy }
                .thenBy { it.hx }
        )
        for (item in ordered) {
            val placed = findNearestValidPlacement(
                itemId = item.id,
                topLeftColF = item.hx / 2f,
                topLeftRowF = item.hy / 2f,
                colSpan = (item.hw / 2).coerceAtLeast(1),
                rowSpan = (item.hh / 2).coerceAtLeast(1),
                gridCols = gridCols,
                gridRows = gridRows,
                subgridEnabled = false,
                occupied = settled,
            )
            if (placed != null) settled += placed else overflow += item
        }
        return settled to overflow
    }
}
```

---

### 13.2 Blueprint B — Canonical `DuolioPrismalGlass.kt`, SDK Tier Guard, Bright-Wallpaper Contrast, Zero-Nested Helper & Draw-Phase `duolioGyroSpecularRim`

```kotlin
package com.mccal.folio

import android.os.Build
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * Fix #10: Mandatory SDK-Gated Glass Tier Contract (zero RuntimeShader crashes on API < 33).
 */
enum class DuolioGlassTier {
    LIQUID_AGSL,        // API >= 33 (TIRAMISU) && PrismalGlass.supportsAgslEffects
    RENDER_EFFECT_BLUR, // API 31..32 (S..S_V2)
    TRANSLUCENT_SCRIM,  // API < 31
}

data class ResolvedPrismalParams(
    val tier: DuolioGlassTier,
    val blurDp: Float,                 // 0f..24f (default 6.0f)
    val tintColor: Color,              // Pure neutral White (Light) or Obsidian (Dark) — ZERO blue bias!
    val brightWallpaperScrim: Color,   // Fix #9: Auto 8%-15% charcoal scrim when wallpaperLuminance > 0.75f
    val ambientTextShadow: Shadow?,    // Fix #9: Soft 2-4dp ambient drop shadow over bright wallpapers
    val refractionStrength: Float,     // 0f..0.92f
    val chromaticAberration: Float,    // 0f..0.08f (strict cap prevents rainbow mud!)
    val rimLightStrength: Float,
    val useLiquidPipeline: Boolean,
)

object DuolioPrismalResolver {

    fun resolveGlassTier(
        apiLevel: Int = Build.VERSION.SDK_INT,
        supportsAgslEffects: Boolean = true,
    ): DuolioGlassTier = when {
        apiLevel >= Build.VERSION_CODES.TIRAMISU && supportsAgslEffects -> DuolioGlassTier.LIQUID_AGSL
        apiLevel >= Build.VERSION_CODES.S -> DuolioGlassTier.RENDER_EFFECT_BLUR
        else -> DuolioGlassTier.TRANSLUCENT_SCRIM
    }

    /**
     * Single canonical resolver used across Dock, Side Bar, Widgets, Folders, Spotlight, Quick Look, & Launchpad.
     */
    fun resolve(
        settings: DuolioLiquidGlassSettings,
        darkTheme: Boolean,
        reduceMotion: Boolean,
        wallpaperLuminance: Float = 0.5f,
        surfaceEmphasis: Float = 1f, // 1.0f Dock/SideBar/Widgets, 1.12f Spotlight/QuickLook
        apiLevel: Int = Build.VERSION.SDK_INT,
        supportsAgslEffects: Boolean = true,
    ): ResolvedPrismalParams {
        val tier = resolveGlassTier(apiLevel = apiLevel, supportsAgslEffects = supportsAgslEffects)
        val b = settings.blurAmount.coerceIn(0f, 1f)
        val t = settings.tintAmount.coerceIn(0f, 1f)
        val l = if (reduceMotion || tier != DuolioGlassTier.LIQUID_AGSL) 0f else settings.liquidAmount.coerceIn(0f, 1f)

        val blurDp = b * 24f

        val baseTintAlpha = if (darkTheme) {
            ((0.12f + t * 0.50f) * surfaceEmphasis).coerceIn(0.12f, 0.72f)
        } else {
            ((0.04f + t * 0.38f) * surfaceEmphasis).coerceIn(0.04f, 0.55f)
        }
        val effectiveAlpha = if (tier == DuolioGlassTier.TRANSLUCENT_SCRIM) {
            (baseTintAlpha + 0.12f).coerceAtMost(0.78f)
        } else {
            baseTintAlpha
        }
        val tintColor = if (darkTheme) {
            Color(0xFF0A0A0D).copy(alpha = effectiveAlpha)
        } else {
            Color.White.copy(alpha = effectiveAlpha)
        }

        // Fix #9: Bright-Wallpaper Adaptive Contrast Safeguard (luminance > 0.75f)
        val brightMode = wallpaperLuminance > 0.75f
        val brightScrimAlpha = if (brightMode) {
            val excess = ((wallpaperLuminance - 0.75f) / 0.25f).coerceIn(0f, 1f)
            0.08f + excess * 0.07f // 8%..15% subtle neutral charcoal scrim
        } else {
            0f
        }
        val brightScrim = if (brightScrimAlpha > 0f) {
            Color(0xFF0A0A0D).copy(alpha = brightScrimAlpha)
        } else {
            Color.Transparent
        }
        val ambientShadow = if (brightMode) {
            Shadow(
                color = Color.Black.copy(alpha = 0.14f),
                offset = Offset(0f, 1.5f),
                blurRadius = 6f,
            )
        } else {
            null
        }

        val refraction = if (l <= 0.02f) 0f else l.pow(0.85f) * 0.92f
        val chromatic = if (l <= 0.05f) 0f else (l * 0.08f).coerceAtMost(0.08f)

        return ResolvedPrismalParams(
            tier = tier,
            blurDp = blurDp,
            tintColor = tintColor,
            brightWallpaperScrim = brightScrim,
            ambientTextShadow = ambientShadow,
            refractionStrength = refraction,
            chromaticAberration = chromatic,
            rimLightStrength = 0.22f + l * 0.50f,
            useLiquidPipeline = tier == DuolioGlassTier.LIQUID_AGSL && l > 0.02f,
        )
    }

    /**
     * Fix #8: Zero-Nested-Refraction helper for child surfaces inside an active Prismal glass container
     * (Dock icon slots, Spotlight Suggestions card, Quick Look action buttons, Open Folder pills).
     */
    fun nestedChildFillAndBorder(darkTheme: Boolean): Pair<Color, Color> =
        if (darkTheme) {
            Color.White.copy(alpha = 0.07f) to Color.White.copy(alpha = 0.12f)
        } else {
            Color.White.copy(alpha = 0.10f) to Color.White.copy(alpha = 0.18f)
        }
}

/**
 * Fix #2 & #7: Single canonical gyroscope vector + stable non-recomp lambda provider.
 * NEVER read `GyroSpecularVector` inside a Composable body — read `provider()` ONLY inside
 * `drawWithContent` / `graphicsLayer`!
 */
data class GyroSpecularVector(
    val tiltX: Float = 0f,     // -1f..1f
    val tiltY: Float = 0f,     // -1f..1f
    val angleDeg: Float = 315f, // 0f..360f
    val intensity: Float = 0.35f,
)

val LocalGyroSpecularProvider = staticCompositionLocalOf<() -> GyroSpecularVector> {
    { GyroSpecularVector() }
}

object GyroSpecularMath {
    fun tiltToSpecular(
        prev: GyroSpecularVector,
        rawRollRad: Float,
        rawPitchRad: Float,
        alpha: Float = 0.16f,
    ): GyroSpecularVector {
        val targetX = (rawRollRad / 0.65f).coerceIn(-1f, 1f)
        val targetY = (rawPitchRad / 0.65f).coerceIn(-1f, 1f)
        val sx = prev.tiltX + (targetX - prev.tiltX) * alpha
        val sy = prev.tiltY + (targetY - prev.tiltY) * alpha
        val mag = hypot(sx.toDouble(), sy.toDouble()).toFloat().coerceIn(0f, 1f)
        val rawDeg = Math.toDegrees(atan2(sy.toDouble(), sx.toDouble())).toFloat()
        val wrappedDeg = ((rawDeg % 360f) + 360f) % 360f
        return GyroSpecularVector(
            tiltX = sx,
            tiltY = sy,
            angleDeg = if (mag < 0.03f) prev.angleDeg else wrappedDeg,
            intensity = (0.26f + mag * 0.44f).coerceIn(0.24f, 0.72f),
        )
    }
}

/**
 * Fixes #5 & #7: Squircle-locked gyroscope specular rim using `drawWithCache` + `drawOutline`.
 * - Caches `Outline` ONLY when `size` or `shape` changes (zero per-frame Path allocations!).
 * - Reads `specularProvider()` strictly in the Draw phase (0 recompositions/sec at 120Hz!).
 */
fun Modifier.duolioGyroSpecularRim(
    shape: Shape,
    specularProvider: () -> GyroSpecularVector,
    enabled: Boolean,
    darkTheme: Boolean,
): Modifier = if (!enabled) {
    this
} else {
    drawWithCache {
        val cachedOutline = shape.createOutline(size, layoutDirection, this)
        val strokeWidthPx = 1.15.dp.toPx()
        val radius = maxOf(size.width, size.height) * 0.62f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        onDrawWithContent {
            drawContent()
            val specular = specularProvider()
            val rad = specular.angleDeg * (PI.toFloat() / 180f)
            val dx = cos(rad) * radius
            val dy = sin(rad) * radius
            val peakAlpha = (if (darkTheme) 0.44f else 0.62f) * specular.intensity
            val subtleAlpha = peakAlpha * 0.22f
            val brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to Color.White.copy(alpha = peakAlpha),
                    0.28f to Color.White.copy(alpha = subtleAlpha),
                    0.72f to Color.Transparent,
                    1.00f to Color.White.copy(alpha = subtleAlpha * 0.85f),
                ),
                start = Offset(cx - dx, cy - dy),
                end = Offset(cx + dx, cy + dy),
            )
            drawOutline(
                outline = cachedOutline,
                brush = brush,
                style = Stroke(width = strokeWidthPx),
            )
        }
    }
}
```

---

### 13.3 Blueprint C — Mathematically Valid Symmetric `ContinuousSquircleShape.kt` (Fix #4 & #17)

```kotlin
package com.mccal.folio

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Fix #4: Mathematically valid symmetric C1 tangent-continuous squircle shape (`package com.mccal.folio`).
 *
 * At every corner:
 * - Entry control point P1 lies STRICTLY on the entry edge -> entry tangent = exact 0.00 deg!
 * - Exit control point P2 lies STRICTLY on the exit edge  -> exit tangent = exact 0.00 deg!
 * - All 4 corners are exact horizontal/vertical reflections -> ZERO pinwheel skew!
 */
data class ContinuousSquircleShape(
    val cornerRadius: Dp,
    val curvature: Float = 0.55f, // 0f (classic circular arc) .. 1f (deep Apple continuous squircle)
) : Shape {

    internal data class CornerParams(val extentP: Float, val handleInsetK: Float)

    internal fun computeCornerParams(size: Size, density: Density): CornerParams {
        val minSide = minOf(size.width, size.height)
        val c = curvature.coerceIn(0f, 1f)
        val baseR = with(density) { cornerRadius.toPx() }.coerceAtLeast(0f)
        val extentP = (baseR * (1f + 0.36f * c)).coerceAtMost(minSide * 0.5f)
        // At c = 0f: k/p = 0.44 (~classic circular Bezier 1 - 0.5523).
        // At c = 1f: k/p = 0.20 (smooth gradual Apple squircle shoulder).
        val handleInsetK = extentP * (0.44f - 0.24f * c)
        return CornerParams(extentP = extentP, handleInsetK = handleInsetK)
    }

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Generic(Path())
        }
        val w = size.width
        val h = size.height
        val (p, k) = computeCornerParams(size, density)
        val path = Path().apply {
            // Top edge -> Top-Right corner: P0=(w-p, 0), P1=(w-k, 0) [on y=0], P2=(w, k) [on x=w], P3=(w, p)
            moveTo(p, 0f)
            lineTo(w - p, 0f)
            cubicTo(w - k, 0f, w, k, w, p)

            // Right edge -> Bottom-Right corner: P1=(w, h-k) [on x=w], P2=(w-k, h) [on y=h]
            lineTo(w, h - p)
            cubicTo(w, h - k, w - k, h, w - p, h)

            // Bottom edge -> Bottom-Left corner: P1=(k, h) [on y=h], P2=(0, h-k) [on x=0]
            lineTo(p, h)
            cubicTo(k, h, 0f, h - k, 0f, h - p)

            // Left edge -> Top-Left corner: P1=(0, k) [on x=0], P2=(k, 0) [on y=0]
            lineTo(0f, p)
            cubicTo(0f, k, k, 0f, p, 0f)
            close()
        }
        return Outline.Generic(path)
    }
}

object DuolioSquircle {
    fun surfaceShape(baseRadiusDp: Float, curvature: Float): ContinuousSquircleShape =
        ContinuousSquircleShape(cornerRadius = baseRadiusDp.dp, curvature = curvature.coerceIn(0f, 1f))

    /**
     * Fix #17: Returns null when `isThirdPartyIconPack && !clipIconPackShapes` so 3rd-party Clear
     * Liquid Glass icon packs remain 100% unclipped & untinted by default!
     */
    fun iconClipShapeOrNull(
        iconSizeDp: Float,
        curvature: Float,
        isThirdPartyIconPack: Boolean,
        clipIconPackShapes: Boolean,
    ): ContinuousSquircleShape? {
        if (isThirdPartyIconPack && !clipIconPackShapes) return null
        val t = curvature.coerceIn(0f, 1f)
        val radiusDp = iconSizeDp * (0.20f + t * 0.14f)
        return ContinuousSquircleShape(cornerRadius = radiusDp.dp, curvature = t)
    }
}
```

---

### 13.4 Blueprint D — `AppWidgetHostView` Custom Touch Interceptor (`DuolioWidgetHostView.kt`, Fix #11)

```kotlin
package com.mccal.folio

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.abs

/**
 * Fix #11: Prevents legacy Android RemoteViews widgets (Calendar, Gmail, News, Notes) from
 * hijacking Home HorizontalPager swipes, Edit Mode drags, or Smart Widget Stack vertical paging.
 */
class DuolioWidgetHostView(context: Context) : AppWidgetHostView(context) {

    var isEditMode: Boolean = false
    var isInMultiWidgetStack: Boolean = false

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (isEditMode) return true // Edit mode always wins for clean drag/resize/delete

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                val absDx = abs(dx)
                val absDy = abs(dy)

                // Horizontal swipe -> always release to Home HorizontalPager
                if (absDx > touchSlop && absDx > absDy) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return false
                }

                // Vertical swipe inside Smart Widget Stack -> yield to Stack pager if child cannot scroll further
                if (isInMultiWidgetStack && absDy > touchSlop && absDy > absDx) {
                    val scrollDir = if (dy > 0f) -1 else 1
                    val childCanScroll = canDescendantScrollVertically(this, scrollDir)
                    parent?.requestDisallowInterceptTouchEvent(childCanScroll)
                    return false
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    private fun canDescendantScrollVertically(view: View, direction: Int): Boolean {
        if (view !== this && view.canScrollVertically(direction)) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (canDescendantScrollVertically(view.getChildAt(i), direction)) return true
            }
        }
        return false
    }
}
```

---

### 13.5 Blueprint E — Page-1 Widget-First Lossless Migration/Restore, Row-Safe Dead-Zone Clamp & Adaptive Dock Buffer (`WidgetFirstAndAdaptiveDock.kt`, Fix #15)

```kotlin
package com.mccal.folio

import kotlin.math.floor
import kotlin.math.max

data class PageCanvasMetrics(
    val topInsetDp: Float,
    val bottomDockOffsetDp: Float,
    val sideBarEdgeBufferDp: Float,
    val allowAppIconsOnPage0: Boolean,
)

data class WidgetFirstMigrationSnapshot(
    val migratedItemIds: Set<String> = emptySet(),
    val insertedPage1: Boolean = false,
)

object WidgetFirstAndAdaptiveDock {

    fun resolveMetrics(
        screenHeightDp: Float,
        safeTopCutoutDp: Float,
        pageIndex: Int,
        widgetFirstPage1: Boolean,
        avoidTopDeadZone: Boolean,
        isBottomDock: Boolean,
        sideBarEdgeBufferDp: Float,
        bottomDockVerticalOffsetDp: Float,
    ): PageCanvasMetrics {
        // Default ergonomic scope: Top 1/3 dead-zone applies cleanly to Page 1 when Widget-First is ON
        // (or any page where user explicitly enables it, paired with computeSafeEffectiveRows below).
        val applyDeadZoneHere = avoidTopDeadZone && (!widgetFirstPage1 || pageIndex == 0)
        val topInset = if (applyDeadZoneHere) {
            max(safeTopCutoutDp + 24f, screenHeightDp * 0.28f)
        } else {
            safeTopCutoutDp + 8f
        }
        return PageCanvasMetrics(
            topInsetDp = topInset,
            bottomDockOffsetDp = if (isBottomDock) bottomDockVerticalOffsetDp.coerceIn(0f, 48f) else 0f,
            sideBarEdgeBufferDp = if (!isBottomDock) sideBarEdgeBufferDp.coerceIn(0f, 24f) else 0f,
            allowAppIconsOnPage0 = !widgetFirstPage1,
        )
    }

    /**
     * Fix #15: Prevents `Avoid top 1/3 dead zone` from crushing 8..10 Home Rows into overlapping icons!
     */
    fun computeSafeEffectiveRows(
        configuredRows: Int,
        availableGridHeightDp: Float,
        iconSizeDp: Float,
        labelHeightDp: Float,
        minGapDp: Float = 6f,
    ): Int {
        val minSafePitch = (iconSizeDp + labelHeightDp + minGapDp).coerceAtLeast(36f)
        val maxFittable = floor(availableGridHeightDp / minSafePitch).toInt().coerceAtLeast(3)
        return configuredRows.coerceAtLeast(3).coerceAtMost(maxFittable)
    }

    /**
     * Lossless ON migration: shifts Page 0 apps to Page 1 and captures reversible snapshot.
     */
    fun <T> migratePage0AppsToPage1(
        items: List<T>,
        idOf: (T) -> String,
        pageOf: (T) -> Int,
        isWidget: (T) -> Boolean,
        withPage: (T, Int) -> T,
    ): Pair<List<T>, WidgetFirstMigrationSnapshot> {
        val page0AppIds = items.filter { pageOf(it) == 0 && !isWidget(it) }.map(idOf).toSet()
        if (page0AppIds.isEmpty()) {
            return items to WidgetFirstMigrationSnapshot()
        }
        val page1AlreadyOccupied = items.any { pageOf(it) == 1 }
        val updated = items.map { item ->
            val p = pageOf(item)
            when {
                p == 0 && !isWidget(item) -> withPage(item, 1)
                page1AlreadyOccupied && p >= 1 -> withPage(item, p + 1)
                else -> item
            }
        }
        return updated to WidgetFirstMigrationSnapshot(
            migratedItemIds = page0AppIds,
            insertedPage1 = page1AlreadyOccupied,
        )
    }

    /**
     * Fix #15: Lossless OFF restore — returns migrated apps cleanly to Page 0 and collapses
     * the inserted Page 1 if empty so repeated ON/OFF toggling NEVER creates orphaned blank pages!
     */
    fun <T> restorePage0AppsFromSnapshot(
        items: List<T>,
        snapshot: WidgetFirstMigrationSnapshot,
        idOf: (T) -> String,
        pageOf: (T) -> Int,
        withPage: (T, Int) -> T,
    ): List<T> {
        if (snapshot.migratedItemIds.isEmpty()) return items
        val returned = items.map { item ->
            if (idOf(item) in snapshot.migratedItemIds && pageOf(item) == 1) {
                withPage(item, 0)
            } else {
                item
            }
        }
        if (!snapshot.insertedPage1) return returned
        val page1NowEmpty = returned.none { pageOf(it) == 1 }
        return if (page1NowEmpty) {
            returned.map { item ->
                val p = pageOf(item)
                if (p > 1) withPage(item, p - 1) else item
            }
        } else {
            returned
        }
    }
}
```

---

### 13.6 Blueprint F — `PointerEventPass.Initial` Zero-Drift 2-Finger Pinch Detector (`LaunchpadPinchDetector.kt`, Fix #14)

```kotlin
package com.mccal.folio

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Fix #14: Observes multi-touch in `PointerEventPass.Initial`:
 * - While `pressedCount < 2`: NEVER consumes any event (0ms impact on single-finger scroll/tap/drag).
 * - The exact frame `pressedCount >= 2`: consumes deltas in `Initial` pass so Home `HorizontalPager`
 *   freezes immediately with ZERO page drift behind the macOS Launchpad overlay!
 */
fun Modifier.duolioTwoFingerPinch(
    enabled: Boolean,
    inThreshold: Float = 0.84f,
    outThreshold: Float = 1.16f,
    onPinchIn: () -> Unit = {},
    onPinchOut: () -> Unit = {},
): Modifier = if (!enabled) {
    this
} else {
    pointerInput(inThreshold, outThreshold) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var cumulativeZoom = 1f
            var triggered = false
            do {
                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                val pressed = event.changes.count { it.pressed }
                if (pressed >= 2) {
                    val zoomDelta = event.calculateZoom()
                    event.changes.forEach { if (it.pressed) it.consume() }
                    if (!triggered && zoomDelta != 1f) {
                        cumulativeZoom *= zoomDelta
                        when {
                            cumulativeZoom <= inThreshold -> {
                                triggered = true
                                onPinchIn()
                            }
                            cumulativeZoom >= outThreshold -> {
                                triggered = true
                                onPinchOut()
                            }
                        }
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}
```

---

### 13.7 Blueprint G — Permission-Safe Spotlight Quick Look Helper (`QuickLookHelper.kt`, Fix #13)

```kotlin
package com.mccal.folio

import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Fix #13: Bind Quick Look ONLY to active providers actually present in `Spotlight.kt`.
 * Include `LocalFile` ONLY if `Spotlight.kt` has an active file/media provider.
 */
sealed interface QuickLookItem {
    val title: String

    data class App(
        override val title: String,
        val packageName: String,
        val versionName: String?,
        val shortcuts: List<QuickLookShortcut> = emptyList(),
    ) : QuickLookItem

    data class WebLink(
        override val title: String,
        val url: String,
    ) : QuickLookItem

    data class Contact(
        override val title: String,
        val phone: String?,
        val email: String?,
        val lookupUri: Uri?,
    ) : QuickLookItem

    data class TextResult(
        override val title: String,
        val body: String,
    ) : QuickLookItem
}

data class QuickLookShortcut(
    val id: String,
    val label: String,
)

object QuickLookHelper {

    fun safeDisplayHost(rawUrl: String): Pair<String, Boolean> {
        val parsed = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull()
        val host = parsed?.host?.takeIf { it.isNotBlank() } ?: rawUrl.trim().take(48)
        val isHttps = parsed?.scheme.equals("https", ignoreCase = true)
        return host to isHttps
    }

    fun truncatePreviewText(raw: String, maxChars: Int = 600): String {
        val cleaned = raw.trim()
        return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars - 1) + "…"
    }

    /**
     * Fix #13: Permission-safe Android App Shortcuts loader.
     * NEVER crashes with SecurityException when Duolio is not yet set as the Default Home App!
     */
    suspend fun loadAppShortcutsSafely(
        context: Context,
        packageName: String,
        maxCount: Int = 4,
    ): List<QuickLookShortcut> = withContext(Dispatchers.IO) {
        runCatching {
            val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return@runCatching emptyList()
            if (!launcherApps.hasShortcutHostPermission()) return@runCatching emptyList()
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                )
            }
            launcherApps.getShortcuts(query, Process.myUserHandle())
                .orEmpty()
                .take(maxCount)
                .map { info ->
                    QuickLookShortcut(
                        id = info.id,
                        label = (info.shortLabel ?: info.longLabel ?: info.id).toString(),
                    )
                }
        }.getOrDefault(emptyList())
    }

    suspend fun loadDownsampledThumbnail(
        context: Context,
        uri: Uri,
        maxSidePx: Int = 720,
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            if (longest <= 0) return@runCatching null
            var sample = 1
            while (longest / (sample * 2) >= maxSidePx) sample *= 2
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        }.getOrNull()
    }
}
```
