# Folio+ Fork Roadmap (`com.folioplus.launcher`)

Fork of [`McCal-Codes/folio`](https://github.com/McCal-Codes/folio) (`v0.7.0` base) tailored for a **rooted AOSP slab phone** (Magisk / KernelSU / APatch + LSPosed), preserving **both** Folio's signature Side Bar and Classic iOS Bottom Dock + Dynamic Island under strict iOS Liquid Glass (`DESIGN_CONTRACT.md`).

---

## Updated Master Plan (Steps 0–5)

### Step 0 — Deep Audit, Liquid Glass Design Contract & Fork Foundation (`DONE`)
- Codebase & Liquid Glass audit
- Governance docs (`DESIGN_CONTRACT.md`, `.antigravity/rules.md`, `FORK_ROADMAP.md`)
- Side-by-side `applicationId = "com.folioplus.launcher"` (`Folio+`), intact upstream `namespace = "com.mccal.folio"`
- Isolated `com.folioplus.fork.*` scaffolding + clean supporter un-gating & decoupled upstream self-updater

### Step 1 — Slab-Phone Ergonomics (`DONE`)
- **#7 Slab-Phone Side Bar & Classic Layout Polish:** Optimized Side Bar proportions, back-gesture edge exclusion (`<= 200dp`), Classic Bottom Dock pitch tuning, Quick Side Bar ↔ Classic iOS Dock switcher, and Spotlight IME/navigation-bar avoidance (`SlabErgonomics.kt`, `Spotlight.kt:299`).
- *(Note: The earlier `CutoutCalibrator` from Step 1 was cleanly removed in Step 2 so upstream `v0.7.0` `Adjust Island` / `Advanced Island` operates collision-free, with `sideBarEdgeBufferDp` defaulting to `0f` flush against the screen edge.)*

### Step 2 — Cutout Cleanup, Control Center Overhaul, Root System Bridge & Custom Top Pull Zone (`DONE`)
- Removed colliding `CutoutCalibrator` hooks/files/strings cleanly and restored flush `sideBarEdgeBufferDp = 0f` default.
- Hardened `HomeStatusBarEnforcer` (`onResume`, `onWindowFocusChanged`, window insets) + toggleable Home force-hide status bar for Side Bar and Classic Dock.
- **Custom Top Pull-Down Trigger Zone:** Configurable trigger height (`16–56dp`), Left/Right Notif↔Control Center split (`0–100%`), horizontal corner safe inset (`0–48dp`), and live translucent Liquid Glass boundary guide preview inside Notifications & Control Center Settings.
- **Control Center Multi-Page Swipe Fix:** Disambiguated vertical swipe paging across forward-ordered categories (`Controls/Favorites`, `Media & Sound`, `Connectivity`) vs deliberate top-header/Page-0-top dismiss + right-edge category rail taps.
- **Root `System Bridge` (`Tap = Instant Toggle`, `Hold = Android Settings`) + Liquid Glass Root Power Sheet (`⏻`):** Persistent interactive `su` shell engine (Magisk/KernelSU/APatch) with audit logging into `System Bridge → Recent calls`, graceful no-root fallback, activation of `System actions` & `Quick Settings layout`, custom Private DNS hostname input, and 2-tap confirmation on destructive power actions.
- **Expanded `+ Add a Control` Gallery:** 1x1 tiles (`NFC`, `Dark Mode`, `Private DNS`, `Wireless ADB`, `5G / LTE-Only`, `Caffeine`, Root `Screenshot`, `Screen Record`, `AI Ask`) and resizable wide widgets (`Hardware Telemetry`, `iOS 27 Separate Volume Sliders` for Media/Ring/Alarm, `Media Output Switcher`, `Quick App Shortcuts`) + dedicated Media page sliders.

### Step 3 — Side Bar Scroll, Right-Edge Status Capsule & iOS 27 Glass Slider (`DONE`)
- **Pillar 1 (iOS 27 Liquid Glass Optical Engine):** Implemented `LiquidGlassLook` & `Modifier.liquidGlassSurface` (`LiquidGlassEngine.kt`) combining 5 optical layers (API 33+ AGSL SDF edge-band Snell refraction + chromatic dispersion shader via cached wallpaper bitmap, zero-alloc live-wallpaper/API 31–32 fallback shader, top-down skylight glaze, `0.85dp` dark outer contrast rim for bright/pastel wallpaper separation, asymmetric `120°` Screen inner specular bevel, and reduce-motion-aware touch illumination glow) across floating containers (`StatusRail`, Side Bar Dock, Classic Bottom Dock Bar, Home widgets `GlassCard`/`MusicWidgetCard`/empty `PhotoWidgetCard`, `HomeSearchPill`, Spotlight search & cards, and `MiniHomePreview`) plus `LiquidGlassInteractivePreviewCard` & continuous `Liquid Glass` slider in `Settings › Wallpaper & Appearance › Glass`.
- **Pillar 2 (Flush-Edge Side Bar Dock Continuous Scroll 16+ Apps + Live Harborline):** Added `SideBarScrollMath.kt` + `HarborTouchTracker`, unlocking up to 16 vertical Side Bar apps (`dockScrollable` + Edit-Mode `+` append + top/bottom `24.dp` drag auto-scroll + `dockExtra`/`dockMirror` backup parity) while locking the physical 4-slot capsule height (`MIN_DOCK_SLOTS`) via split-layer anti-clipping bleed viewport, pure `graphicsLayer` scroll-compensated Harborline Cosine Bell magnification (0 per-frame recomposition + `RequestFastFrames`), and `Side Bar › Scrollable dock (16+ apps)` setting while leaving Classic Bottom Dock Bar & Home geometry golden baselines untouched.
- **Pillar 3 (Dual-Zone Vertical Status Capsule & `System Bridge: Status bar modules`):** Added `StatusModules.kt`, `StatusModulesRepository.kt`, and `StatusRailModulesUi.kt` introducing Crown Privacy Dot (`Camera > Mic > GPS`), Zone A pinned core (suppressing duplicate silent bell when Ringer module is active), adaptive divider, and Zone B scrollable 2-col micro-tile tray with dynamic `>= 14dp` dock anti-collision height guard (`computeMaxCapsuleHeightDp`), lifecycle-gated zero-background-drain telemetry (`SoT` with unplug `>=95%` auto-reset, `VPN / Private DNS`, `TWS Battery`, interactive tap-to-cycle `Ringer Normal/Vibrate/Silent/DND`, `Privacy Dot`, `Unread Counter`), Settings toggles & SoT reset action, and active `StatusModulesProvider` (`FolioCapability.SYSTEM_STATUS_MODULES`) in `SystemBridge`.

### Step 4 — Spotlight BYOK Upgrade, 20-Slot Scrollable Side Bar Dock & Tactile/Optical Polish (`DONE`)
- **Track 1 — Spotlight BYOK Drop Bugfix & AI UX Upgrade:** Added `aiSessionActive` guard on Spotlight's 450ms IME-dismiss watcher & auto-raise keyboard effect, flipped `isThinking = true` before `keyboard?.hide()`, implemented two-stage `OverlayBackHandler` (AI session -> Spotlight search -> close), added in-session multi-turn `ByokTurn` history (`MAX_HISTORY_TURNS = 6`) + inline follow-up bar, and added zero-dependency `ByokMarkdownParser` / `ByokMarkdownContent` (bold, inline code, bullet lists, copyable fenced code blocks).
- **Track 2 — Scrollable Side Bar Dock True 16–20 App Capacity & Zero-App-Loss Safety:** Preserved `MAX_DOCK_SLOTS = 9` for non-scrollable baselines while introducing `SCROLLABLE_DOCK_MAX_SLOTS = 20` (`dockCapacity(..., scrollable)`), fixed `HomeEditing.dropApp` (`trimmedDock(dock, dockCapacity)` eliminating 10th-app deletion), added `restoreDisplacedAppsToHome` on Scrollable toggle-off, verified `dockMirrorJson` / `LayoutHistory` / `LayoutBackup` parity up to 20 apps, styled trailing append target, upgraded drag edge auto-scroll (`36.dp`, `320.dp/s`), and refined `10.dp` `edgeFade`.
- **Track 3 — Visual, Tactile & Liquid Glass Polish:** Updated icon press squeeze (`1.0f -> 0.88f`) with playful release spring (`FolioMotion.Bounce`) across Home/Folder/Dock icons, added lifecycle-gated Gyroscope Liquid Glass Specular Tilt (`98°..142°`, `alpha = 0.12f`, `ROTATION_VECTOR` / `GRAVITY` fallback, Settings toggle *Wallpaper & Appearance › Glass › Dynamic glass light tilt*, Reduce Motion & draw-phase safe), upgraded open Glass Folder surface to `LiquidGlassSurface(OVERLAY_FROSTED_GLASS)`, and added GPU spatial depth zoom (`1.00f -> 1.045f` on Spotlight/Folder) + overscaled `±18.dp` multi-page wallpaper parallax.

### Step 5 — Complete iOS 27 Optical Liquid Glass, 120Hz Motion, Telemetry Removal & Standalone `Duolio v1.0.0` Release (`DONE`)
- **Pillar 1 — Complete Apple iOS 27 Optical Liquid Glass (`Clear → Tinted`):** Full 3-zone Snell's Law AGSL shader (`2dp` crystal Clear core → `11.5dp` max cap, `12–16dp` curved meniscus corner refraction with live System Wallpaper transparency guard, mirror-safe zero-scanline sampling, meniscus-only RGB chroma, Beer-Lambert depth absorption, env-tinted Schlick Fresnel rim, dual opposing diagonal gyro specular arcs, bright-pastel luminance contrast guard + optical ambient text shadow, quantized `OpticalGlassCacheHolder` cache, `Clear` | `Tinted` quick selector + `Glass Tint & Depth` continuous slider).
- **Pillar 2 — 120Hz Home Gesture & Motion Architecture:** Deterministic 3-path hold/menu/drag state machine (`HomeHoldGestureState.kt`: `0.92f` anticipation squeeze on active icon only, quick swipe yield `<160ms`, `160–379ms` fast-drag bypass straight to `1.12f` drag, `>=380ms` hold opening in-window `AppContextMenu`, `>14dp` `75ms` seamless menu→drag handoff with no Settings toggle); eliminated 1.2–1.6s lingering blur on menu dismiss (`Dialog` + `LauncherSheets` removed, unified `<=135ms` `MenuBlur`); and zero-recomposition `SettingsPeekController` (`120Hz` `drawBehind`/`graphicsLayer` capsule, frozen `MiniHomePreview`, `180ms` IO-offloaded `persistSoon()`).
- **Pillar 3 — Zero-Telemetry & 120Hz Compose / R8 Hardening:** Stripped 30s `Diagnostics.checkpoint` loop, pause/resume checkpoints, startup crash dialogs/cards on release, startup `MarketRefreshJob`, and upstream `SoftwareUpdate.supported`; enabled `android.enableR8.fullMode=true`, `-assumenosideeffects` `Log.{v,d,i,isLoggable}`, updated Compose stability rules, and added `app/src/main/baseline-prof.txt`.
- **Pillar 4 — Standalone `Duolio` Identity & Signed Production APK (`Duolio-v1.0.0-release.apk`):** Isolated `applicationId = "com.duolio.launcher"` (`1.0.0`, `versionCode = 100000`) for clean side-by-side install alongside upstream `com.mccal.folio`, dedicated out-of-repo PKCS12 RSA-4096 keystore (`~/.duolio-keys/duolio-release.jks`), `duolio://` schemes + `${applicationId}` authorities/affinities, localized `Duolio` branding (`en`/`ko`/`zh-Hans`), and secret-free `tools/build-release.sh` with 5 automated forensic verification checks.

---

## Optional Backlog — `OUT OF SCOPE UNTIL CORE PLAN COMPLETE`

> Strictly parked. Do NOT design abstractions, settings entries, dependencies, or UI hooks for these until Steps 0–5 are completed and verified:
- Force Freeform / DPI
- QuickSwitch
- Local File / Clipboard Search
- Reachability
- Hybrid Dock
- Zenith Directional Stacks
- AI Depth Clock
- HomePlus Grid Editor
- Edge Radial Scrubber
- Micro-Widgets

---

## Progress Checklist

| Step | Scope | Status | Verification Gate |
| :--- | :--- | :--- | :--- |
| **Step 0** | Deep Audit, Design Contract & Fork Foundation | `DONE` | Build + Unit Tests + Report + Hard Stop |
| **Step 1** | Slab-Phone Ergonomics (#7) (`CutoutCalibrator` retired in Step 2) | `DONE` | Build + Unit Tests + Previews + Report + Hard Stop |
| **Step 2** | Cutout Cleanup, Top Pull Zone, Control Center Overhaul, Root Bridge & Expanded Gallery | `DONE` | Build + Unit Tests + Lint + Previews + Report + Hard Stop |
| **Step 3** | Side Bar Scroll, Right-Edge Status Capsule & iOS 27 Glass Slider | `DONE` | Build + Unit Tests + Lint + Previews + Report + Hard Stop |
| **Step 4** | Spotlight BYOK Upgrade, 20-Slot Scrollable Dock & Tactile/Glass Polish | `DONE` | Build + Unit Tests + Lint + Previews + Report + Hard Stop |
| **Step 5** | iOS 27 Liquid Glass, 120Hz Motion, Telemetry Strip & `Duolio v1.0.0` Signed Release | `DONE` | Full CI + Compose Reports + Forensic Release Gate + Report + Hard Stop |

---

## Mandatory Report & Hard Stop Gatekeeping Protocol

1. Execute **strictly one step at a time**.
2. During iteration run `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest`; before finishing a step run full verification (`:app:testDebugUnitTest :market:testDebugUnitTest :app:lintDebug :market:lintDebug :app:assembleDebug` + repo hygiene checks).
3. Deliver a structured completion report in **Bahasa Indonesia** summarizing changes, created/modified files, build/test results, and readiness notes.
4. **HARD STOP** at the end of every step and explicitly wait for user review and go-ahead before beginning the next step.
