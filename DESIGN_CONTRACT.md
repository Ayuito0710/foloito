# Folio+ Liquid Glass Design Contract

> Governing visual, Compose UI, and architectural rules for the **Folio+** fork (`com.folioplus.launcher`) of `McCal-Codes/folio`.
> Every new screen, overlay, card, tile, control, and preference row MUST look indistinguishable from native Folio iOS Liquid Glass UI.

---

## Section 1 — Verified Folio Glass Inventory

All new UI code MUST reuse existing primitives verified in the codebase rather than inventing parallel styles, raw hex colors, raw radii, or Material components.

| UI Need | Exact Repo File | Verified Symbol(s) to Reuse |
| :--- | :--- | :--- |
| Color palette, spacing, radii, typography, touch targets, motion springs, accent locals | `app/src/main/java/com/mccal/folio/FolioTokens.kt` | `FolioColors` (`Value`, `SecondaryBackground`, `SheetSurface`, `MenuSurface`, `SurfaceLowest`, `SurfaceCard`, `PopoverSurface`, `LabelVariant`, `Outline`, `OutlineVariant`, `TrackOff`, `SegmentThumb`, `SecondaryLabel`, `Blue*`, `Red*`, `Green*`, `Warning`), `FolioAccents`, `LocalAccent`, `FolioSpace`, `FolioRadius`, `FolioType`, `FolioTouch`, `FolioRow`, `FolioMotion`, `MotionSpeed.spring`, `FolioIsland` |
| Glass surface alphas, hairline border, sheet M3 bridge colors, safe top insets, scroll fades, Solid Glass | `app/src/main/java/com/mccal/folio/FolioGlass.kt` | `FolioGlass` (`scrim`, `module`, `card`, `raised`, `frostedTile`, `edge`, `secondary`), `FolderBackdrop`, `FolioSheetColors`, `GlassLook`, `LocalGlassLook`, `LocalSolidGlass`, `rememberSystemHighContrast`, `WindowInsets.Companion.folioSafeTop`, `Modifier.edgeFade`, `Modifier.horizontalEdgeFade`, `Modifier.fadingVerticalScroll` |
| Control Center glass looks (`Clear`, `Frosted`, `Solid`), specular hairline edge, arrival blur, modules & toggles | `app/src/main/java/com/mccal/folio/TopPanels.kt` | `CcLook` (`CLEAR`, `FROSTED`, `SOLID`), `LocalCcLook`, `CcLook.tile`, `CcLook.edge`, `ccSettleIn`, `Module`, `RoundToggle`, `SquareToggle`, `TallSlider`, `MediaVolumeBar`, `BatteryRing`, `RailReadouts`, `NotificationCard`, `StackedNotification` |
| Dynamic Clear glass luminance adaptation | `app/src/main/java/com/mccal/folio/ShadeLayout.kt` | `ccClearTone`, `CcGlassTone` |
| Static / one-shot frosted backdrop blur pipeline | `app/src/main/java/com/mccal/folio/FrostBlur.kt`, `FrostedBackdrop.kt`, `PanelBackdrop.kt` | `FrostBlur`, `FrostedBackdrop`, `PanelBackdropHolder` |
| Wallpaper-adaptive ink & contrast state | `app/src/main/java/com/mccal/folio/HomeInk.kt`, `Appearance.kt` | `LocalWallpaperTone`, `WallpaperTone`, `DuoPalette`, `LightDuoPalette`, `DarkDuoPalette`, `LocalDuoPalette`, `AppearanceMode` |
| Spotlight overlay, frosted search bar, cards & inline tools | `app/src/main/java/com/mccal/folio/Spotlight.kt`, `WebSearch.kt` | `SpotlightOverlay`, `SpotlightContent`, `SpotGlass`, `Section`, `TopHit`, `ResultRow`, `WebSearchChips`, `SuggestionStrip`, `AppGrid`, `SpotlightRoundAction`, `evaluateMath` / `MathParser`, `SpotlightSection`, `WebSearchTarget` |
| iOS-styled interactive controls, buttons, popups & haptics | `app/src/main/java/com/mccal/folio/IosControls.kt` | `IosSwitch`, `IosChip`, `IosSlider`, `IosSearchField`, `IosSegmented`, `IosActionRow`, `IosCheckRow`, `IosNavRow`, `IosMenuRow`, `FolioMenuPopup`, `FolioButton`, `FolioButtonStyle` (`FILLED`, `TONAL`, `PLAIN`), `FolioHaptic`, `LocalReduceMotion`, `Modifier.mirroredForRtl` |
| Grouped cards & Settings rows/banners | `app/src/main/java/com/mccal/folio/SettingsGroup.kt`, `LauncherSheetParts.kt`, `CustomizationSheet.kt` | `GroupedCard`, `CardNote`, `CardAction`, `CardPrimaryAction`, `SheetGroup`, `SheetGroupLabel`, `SettingsCard`, `SettingsSwitch`, `TweakRow`, `TweakBanner`, `SidebarAppRow`, `CustomizationSlider` |
| Sheets, full-screen pages & iOS alerts (shadowing M3 names) | `app/src/main/java/com/mccal/folio/FolioSheet.kt` | `ModalBottomSheet`, `AlertDialog`, `FolioDialog`, `FullScreenPage`, `FormSheet`, `PeekCapsule`, `FolioDialogWindow`, `dismissScrim`, `rememberEntrance`, `rememberReducedFade`, `rememberSettlingProgress` |
| Home layout geometry, Side Bar & Classic Bottom Dock | `app/src/main/java/com/mccal/folio/LayoutModel.kt`, `StatusRail.kt`, `LauncherScreen.kt` | `LayoutPreset`, `DockPlacement`, `HomeGeometry`, `HomeCellLayout`, `homeGeometry`, `StatusRail`, `StatusStyle`, `StatusGlyph`, `DuoTheme`, `LauncherScreen` |
| Dynamic Island & Camera cutout geometry | `app/src/main/java/com/mccal/folio/CutoutIsland.kt`, `CameraArea.kt` | `CutoutIsland`, `islandCamera`, `cameraRect`, `IslandPosition`, `IslandSize`, `IslandNudge`, `IslandGeometry`, `IslandFootprint`, `CameraArea`, `rememberHiddenCameraInsets` |
| Long-press app menu & dialogs | `app/src/main/java/com/mccal/folio/AppContextMenu.kt` | `AppContextMenu`, `MenuRow`, `MenuDivider`, `RenameAppAlert`, `IconBounds` |
| Icons, shapes (squircle), packs & per-app overrides | `app/src/main/java/com/mccal/folio/LiveIcons.kt`, `IconEditor.kt`, `IconPacks.kt`, `AppIconPictures.kt` | `AppIcon`, `LocalIconLook`, `IconStyle`, `IconShape` (`IconShape.SQUIRCLE.toShape()`), `AppIconOverride`, `AppIconEditor`, `IconPacks`, `AppIconPictures` |
| Feature metadata & gate-ready tweak library entries | `app/src/main/java/com/mccal/folio/FeatureScopes.kt` | `TweakFeature`, `TweakFeatures`, `FeatureScopes`, `FolioScreen`, `ScopeValue` |

---

## Section 2 — Strict Zero Material You Policy

1. **BANNED in all fork & modified code:**
   - `dynamicDarkColorScheme(...)`, `dynamicLightColorScheme(...)`, and any Monet / Wallpaper-extracted Material 3 dynamic palette tokens.
   - Stock Material 3 containers & navigation widgets: `ElevatedCard`, `FilledTonalButton`, `FloatingActionButton`, `NavigationBar`, `NavigationRail`, `AlertDialog` imported directly from `androidx.compose.material3` (`import androidx.compose.material3.AlertDialog`), `ModalBottomSheet` imported directly from `androidx.compose.material3`, and `AssistChip`.
   - Opaque pastel Material containers, default Android AlertDialogs, or standalone Activity windows launched for lightweight overlays that belong inline inside Spotlight, Control Center, Home, or a Folio sheet (`FolioSheet.kt`).
2. **Replacement Mapping:**
   - Buttons: use `FolioButton` (`FolioButtonStyle.FILLED`, `TONAL`, `PLAIN`) or `CardAction` / `IosActionRow`.
   - Cards & Settings groups: use `SheetGroup` + `SheetGroupLabel`, `SettingsCard`, `GroupedCard`, `FolioGlass.card` / `FolioGlass.module`, or `SpotGlass`.
   - Alerts & Sheets: use `com.mccal.folio.AlertDialog`, `com.mccal.folio.ModalBottomSheet`, `FolioDialog`, `FormSheet`, or `FullScreenPage` (all in `FolioSheet.kt`).
   - Switches, Chips, Sliders, Search fields, Segmented tabs: use `IosSwitch`, `IosChip`, `IosSlider`, `IosSearchField`, `IosSegmented`.
3. **Documented Existing Upstream M3 Technical Debt (Do Not Expand):**
   - `LauncherScreen.kt` (`DuoTheme`) wraps a static teal-slate `MaterialTheme(colorScheme = ...)` for legacy Material consumers; sheets override this with `MaterialTheme(colorScheme = FolioSheetColors)` (`FolioSheet.kt`).
   - A small set of existing upstream call sites still read `MaterialTheme.typography` / `MaterialTheme.colorScheme` (e.g., `SettingsGroup.kt`, `CustomizationSheet.kt`, `RoadmapPage.kt`, `StandByReadinessCard.kt`, `LayoutRestorePreview.kt`) or import `material3.AlertDialog` (`AppRemoval.kt`) / `AssistChip` (`AppLibrary.kt`). Fork code MUST NOT replicate those patterns and should use `FolioType` / `FolioColors` / Folio composables directly.

---

## Section 3 — Liquid Glass Visual Specification

1. **Surface Layering & Translucency (`FolioGlass` & `CcLook`):**
   - **Overlay scrims:** `FolioGlass.scrim` (`Color.Black` at `0.42f` alpha).
   - **Cards & Spotlight cards:** `FolioGlass.card` / `SpotGlass` (`FolioColors.SurfaceCard` at `0.82f` alpha); raised controls/pills use `FolioGlass.raised` (`Color.White` at `0.14f` alpha).
   - **Control Center / Shade (`CcLook`):**
     - `CLEAR`: background tint computed from backdrop brightness via `ccClearTone(...)` + specular border `Brush.linearGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.12f)))` at `1.dp`.
     - `FROSTED`: `FolioGlass.frostedTile` (`Color.Black` at `0.38f` alpha) + white hairline edge (`0.14f` alpha, `1.dp`).
     - `SOLID`: `FolioGlass.module` (`FolioColors.SecondaryBackground` at `0.76f` alpha) + `FolioGlass.edge` (`Color.White` at `0.08f` alpha, `1.dp`).
   - **Blur Discipline (DES-15):** Never run continuous per-frame Compose `Modifier.blur` inside scrolling or animating overlay trees. Use window blur (`FolioDialogWindow`), Home-layer `BlurEffect` behind open overlays (`MainActivity`), one-shot cached backdrop blur (`PanelBackdropHolder` + `FrostBlur`), `FrostedBackdrop`, or `ccSettleIn` arrival blur (~250 ms one-shot).
2. **Borders & Specular Hairlines:**
   - Standard subtle glass border: `FolioGlass.edge` (`BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))`), or outline tokens from `LocalGlassLook.current.outlineColor` on Side Bar / Dock (`1.dp`).
   - Specular Clear glass border: top-left-to-bottom-right linear gradient (`0.42f` → `0.12f` white at `1.dp`, `TopPanels.kt`).
3. **Geometry & Continuous Corners (`FolioRadius` & `LiveIcons`):**
   - Use only `FolioRadius` constants (`CONTROL = 10`, `ROW = 12`, `CARD = 14`, `GROUP = 16`, `FLOATING = 18`, `GROUPED_CARD = 20`, `NOTIFICATION = 22`, `PANEL = 24`, `SHEET_TOP = 28`, `RAIL = 30`, `SEGMENT = 9`, `SEGMENT_THUMB = 7`).
   - App icons and squircle tiles reuse `IconShape.SQUIRCLE.toShape()` (`LiveIcons.kt`).
4. **Legibility & Adaptive Contrast:**
   - Wallpaper-facing surfaces MUST react to `LocalWallpaperTone.current.prefersDarkText` and `LocalDuoPalette.current` (`Ink`, `Glass`).
   - Secondary labels inside sheets/cards use white/ink at Folio opacity steps or `FolioColors.SecondaryLabel` (see `FolioTokens.kt`), ensuring readable contrast on both bright and dark glass.
5. **Eco Glass / Accessibility Solid Mode:**
   - Respect `LocalSolidGlass.current`, `LocalReduceMotion.current`, `rememberSystemHighContrast()`, and `FolderBackdrop`. Step 4's Eco Glass mode will build cleanly on top of `LocalSolidGlass` / `LocalGlassLook` / `CcLook` without duplicating theme systems.
6. **iOS Spring Physics & Motion (`FolioMotion`):**
   - Reuse `FolioMotion` specs (`Settle`, `Quick`, `Glide`, `Firm`, `Appear`, `Control`, `Snap`, `Sheet`, `Menu`, `Bounce`) scaled through `MotionSpeed.spring(...)`, and honor `LocalReduceMotion.current` using crossfades instead of spatial translation/blur loops.

---

## Section 4 — UI Implementation Verification Rule

Every new or modified Composable in `Folio+` MUST satisfy all of the following before completion:

1. **Primitive & Token Compliance (`DesignTokensTest`):** Zero hardcoded `Color(0x...)`, raw ARGB integers, raw `RoundedCornerShape(N.dp)`, or raw `fontSize = N.sp` in non-token `.kt` files under `app/src/main/java`. Reuse `FolioColors`, `FolioSpace`, `FolioRadius`, `FolioType`, and existing composables.
2. **Resource & String Hygiene Tests:** All visible UI strings MUST live in `app/src/main/res/values/strings.xml` with translations synced to `values-b+ko/strings.xml` and `values-b+zh+Hans/strings.xml` (or marked `translatable="false"` where intentionally untranslated), passing `HardcodedTextTest`, `TranslatableTextTest`, `UntranslatedNoticeTest`, `StringTranslationParityTest`, and `StringEdgeSpacesTest`.
3. **Visual Parity & Dual-Wallpaper Previews:** Spacing, typography weights, and row heights (`FolioRow`, `FolioTouch.MIN = 48.dp`) must match adjacent Folio screens (`docs/standards/design.md`, `compose.md`). Every newly authored UI component MUST include Compose `@Preview` functions verified over **both bright and dark wallpaper/backdrop contexts**.

---

## Section 5 — Merge-Safe Architecture & Root/Xposed Safety Rule

1. **Merge Hygiene (`McCal-Codes/folio` Upstream Compatibility):**
   - Keep upstream Kotlin `namespace` (`com.mccal.folio`, `com.mccal.folio.market`, `com.mccal.folio.baselineprofile`) and existing upstream directory structure UNCHANGED.
   - Change only `applicationId` (`com.folioplus.launcher`), `${applicationId}` manifest placeholders, and app branding labels (`Folio+`).
   - Place all new fork logic in isolated packages under `app/src/main/java/com/folioplus/fork/...` (`core`, `cutout`, `spotlight`, `root`, `xposed`, etc.).
   - Keep modifications to upstream files (`MainActivity.kt`, `FeatureGate.kt`, `Supporter.kt`, `SoftwareUpdate.kt`, `CameraArea.kt`, `Spotlight.kt`, `TopPanels.kt`, `CustomizationSheet.kt`, etc.) as single-line or minimal surgical hooks annotated with `// [FOLIO+]`.
2. **Root & Xposed / LSPosed Grace Rule:**
   - Folio+ targets a standard slab phone (with Root & LSPosed), AND MUST still run safely without Root or LSPosed active.
   - Root/Xposed bridges MUST isolate privileged logic behind clean capability interfaces, fail closed/gracefully with clear non-destructive fallback behavior when `su` or LSPosed hooks are absent, and avoid background `su` polling unless user-initiated or explicitly opted in.
   - Any manifest permission change MUST keep `PERMISSIONS.md` in 1:1 sync (`tools/check-permissions.py`).
