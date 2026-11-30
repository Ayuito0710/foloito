# DUOLIO — SURGICAL FIX PRD (OPENCODE + DEEPSEEK v4.1 FLASH)

> **HARD RULES — OBEY STRICTLY**
> 1. **Package:** Strictly `package com.mccal.folio`.
> 2. **PARALLEL PROTECTION — NEVER READ, EDIT, OR DELETE Session B's 11 files:**
>    `DuolioWidgetHostView.kt`, `WidgetFirstAndAdaptiveDock.kt`, `ContinuousSquircleShape.kt`, `GyroSpecularObserver.kt`, `LaunchpadPinchDetector.kt`, `QuickLookHelper.kt`, `LaunchpadOverlay.kt`, `QuickLookModal.kt`, `WidgetFirstAndDockBufferTest.kt`, `SquircleAndGyroSpecularTest.kt`, `LaunchpadPinchAndQuickLookTest.kt`.
> 3. **NO Waste:** NEVER run `ctx_execute` Python file-reading loops, NEVER run repo-wide scans, NEVER build APKs (`assembleFast`, `assembleDebug`, `build-release.sh`). Read ONLY the targeted lines in the files listed below. Output a concise English summary.

---

## BUG 1 — CUMULATIVE VERTICAL ROW DRIFT + DRAG PREVIEW MISMATCH + 0.5 SUBGRID LEAK

### Exact Root Cause (Verified Anchors)
1. **`LayoutModel.kt:258-281` (`HomeCellLayout`):** `pitch(row)` returns `topPitch = (widgetHeight + 18f) / 2f` for `row < 2` even when `widgetsOnTop == false` (no widgets in rows 0–1 on a portrait page where `splitRow == null`). Any icon/subgrid path using `row * rowHeight` while `home-cell` uses `cells.y(row)` aligns at Row 0 (`0f`) and drifts cumulatively by `2 * (topPitch - rowHeight)` (~1 full row) by Row 2–3.
2. **`HomeWorkspace.kt:502-575` (`SharedHomeGrid`):** `home-cell-$globalIndex` (`L503`) uses `cellHeight = cells.spanHeight(row, 1)` + `y = rowTop(row).dp`, whereas `home-app-$id` (`L549`) and `home-folder-${folder.id}` (`L573`) use `.height(rowHeight.dp)`. Any fractional subgrid offset applied without gating on `subgridEnabled` makes `0.5` subgrid stay permanently active.
3. **`HomeDrag.kt:70-71, 215-234` + `LauncherScreen.kt` drag overlay:** `destination(pointer, pages)` hit-tests raw finger `pointer`, while the lifted floating icon overlay draws offset from `pointer`, causing the white drop-preview cell to highlight Row 3 while the icon floats near Row 2.

### Exact Replacements
1. **`LayoutModel.kt` (`HomeCellLayout`, lines ~258-281):** Force uniform `rowHeight` when no widgets sit in rows `0..1`, and floor `topPitch` so icons never overlap or drift:
```kotlin
// BEFORE (LayoutModel.kt:261, 274):
fun pitch(row: Int) = if (row < 2 && (splitRow == null || widgetsOnTop)) topPitch else rowHeight
val topPitch = (geometry.widgetHeight + 18f) / 2f

// AFTER:
fun pitch(row: Int) = if (row < 2 && widgetsOnTop) topPitch else rowHeight
val minAppPitch = geometry.iconSize + 24f
val topPitch = maxOf((geometry.widgetHeight + 18f) / 2f, minAppPitch)
```

2. **`HomeWorkspace.kt` (`SharedHomeGrid`, lines ~484-578):** Single helper for EVERY cell, app, folder, and subgrid offset — zero fractional leakage when `subgridEnabled == false`:
```kotlin
fun slotOffsetPx(localIndex: Int, subOffsetX: Float, subOffsetY: Float): IntOffset {
    val col = localIndex % GRID_COLUMNS
    val row = localIndex / GRID_COLUMNS
    val fx = if (subgridEnabled) subOffsetX.coerceIn(-0.5f, 0.5f) else 0f
    val fy = if (subgridEnabled) subOffsetY.coerceIn(-0.5f, 0.5f) else 0f
    val xDp = cells.x(col, row) + fx * cells.cellWidth
    val yDp = rowTop(row) + fy * cells.pitch(row)
    return with(density) { IntOffset(xDp.dp.toPx().roundToInt(), yDp.dp.toPx().roundToInt()) }
}
```
- Use `cells.spanHeight(row, 1).dp` for **ALL THREE**: `home-cell-$globalIndex` (`L504`), `home-app-$id` (`L549`), and `home-folder-${folder.id}` (`L573`).
- Compute `home-app-$id` (`L536`) and `home-folder-${folder.id}` (`L565`) exclusively via `slotOffsetPx(localIndex, appSubX, appSubY)` so `subgridEnabled == false` produces exact `(col, row)` integer alignment matching `home-cell-$globalIndex` pixel-for-pixel from Row 0 to bottom row.
- In `LauncherModel.kt` / drop commit: when `!state.subgridEnabled`, clear/write `0f` for fractional subgrid offsets on drop and when toggling `subgridEnabled` from `true` → `false`.

3. **`HomeDrag.kt` (`HomeDragState`, lines ~27-32, 70-71, 215-234) & `LauncherScreen.kt` Drag Overlay:**
```kotlin
// In HomeDragState (HomeDrag.kt):
var grabOffset by mutableStateOf(Offset.Zero) // pointer - source.bounds.center at pickup
val hitCenter get() = pointer - grabOffset

// On drag start (HomeDrag.kt:215-218):
drag.source = region
drag.grabOffset = point - region.bounds.center
drag.pointer = point
drag.origin = point

// On destination & dropTarget (HomeDrag.kt:70-71):
fun dropTarget(cancelled: Boolean, pages: Set<Int>): DropTarget? =
    if (moved && !cancelled) destination(hitCenter, pages)?.target else null
```
- Pass `drag.hitCenter` (NOT raw `drag.pointer`) to `drag.destination(drag.hitCenter, eligibleDragPages)` for the live drop-preview `target`, AND center the floating dragged icon overlay in `LauncherScreen.kt` directly at `drag.hitCenter` (remove any extra vertical `-40.dp` lift offset from the overlay or apply the exact same offset to `hitCenter`).

---

## BUG 2 — `DOCK_REPLACE` STUCK + `2x2` PAGINATION + `NEAR_FOLDER` + EDIT-MODE SPOTLIGHT

### Exact Replacements
1. **Exit `activeDockFolderId` reliably (`LauncherScreen.kt` + `HomeWorkspace.kt`):**
   - In `LauncherScreen.kt` (next to `overlays` / dock state):
     ```kotlin
     BackHandler(enabled = activeDockFolderId != null) { activeDockFolderId = null }
     LaunchedEffect(pager.currentPage, sheet, spotlightOpen, state.folderOpenStyle) {
         if (activeDockFolderId != null) activeDockFolderId = null
     }
     ```
   - In `onFolder(id)` callback (`LauncherScreen.kt`): when `state.folderOpenStyle == FolderOpenStyle.DOCK_REPLACE`, toggle `activeDockFolderId = if (activeDockFolderId == id) null else id`.
   - In `HomeWorkspace.kt:325` (`HomePagePane` tap) and `:508` (`home-cell` click): if `activeDockFolderId != null`, dismiss it (`onDismissDockFolder()`) on tap anywhere outside the Dock!
   - Inside the Dock container (`LauncherScreen.kt:1299`, right above `DockAppColumn`): when `activeDockFolderId != null`, render a compact 1-tap dismiss pill (`Icons.Rounded.Close` + folder name/label, `height = 28.dp`, `clickable { activeDockFolderId = null }`, `testTag("dock-folder-close")`) so the real Dock is always 1 tap away.

2. **`2x2` Strict 4-Apps/Page Pagination (`FolderPanel.kt`, lines ~131-140, 318-340):**
   - When `folderLook.columns == 2` (2×2 mode): force a compact square island (`val square = minOf(autoFolderW, 256f); folderW = square; folderH = square`) and replace `LazyVerticalGrid` (`L334`) with a 4-item chunked `HorizontalPager`:
     ```kotlin
     val pages = remember(order) { order.chunked(4).ifEmpty { listOf(emptyList()) } }
     val folderPager = rememberPagerState(pageCount = { pages.size })
     HorizontalPager(state = folderPager, modifier = Modifier.fillMaxWidth().weight(1f)) { p ->
         val slice = pages[p]
         Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
             for (r in 0..1) {
                 Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                     for (c in 0..1) {
                         val appId = slice.getOrNull(r * 2 + c)
                         Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                             if (appId != null) apps[appId]?.let { app -> /* existing FolderChild(...) */ }
                         }
                     }
                 }
             }
         }
     }
     // Show compact page indicator dots underneath when pages.size > 1
     ```

3. **`Near folder` Anchored Clamped Placement (`FolderPanel.kt:171-231` & `LauncherScreen.kt:2402`):**
   - `FolderTile` registers its bounds in `IconBounds` (`boundsInRoot()` / `boundsInWindow()`). In `FolderPanel.kt`, pass `nearFolder: Boolean` (`state.folderPosition == FolderPosition.NEAR_FOLDER`).
   - Inside `BoxWithConstraints` (`L177`), replace hardcoded `Alignment.Center` when `nearFolder && tile != null`:
     ```kotlin
     val nearOffset = remember(nearFolder, tile, maxWidth, maxHeight, folderW, folderH, density) {
         if (!nearFolder || tile == null) null else {
             val maxWpx = maxWidth.value * density
             val maxHpx = maxHeight.value * density
             val cardWpx = folderW * density
             val cardHpx = (folderH + 56f) * density
             val pad = 12f * density
             val x = (tile.exactCenterX() - cardWpx / 2f).coerceIn(pad, (maxWpx - cardWpx - pad).coerceAtLeast(pad))
             val y = (tile.exactCenterY() - cardHpx / 2f).coerceIn(pad, (maxHpx - cardHpx - pad).coerceAtLeast(pad))
             IntOffset(x.roundToInt(), y.roundToInt())
         }
     }
     ```
   - Set `BoxWithConstraints(..., contentAlignment = if (nearOffset != null) Alignment.TopStart else Alignment.Center)` and apply `.then(if (nearOffset != null) Modifier.offset { nearOffset } else Modifier.offset(x = animatedDisplacementDp))` on the folder `Column` (`L215`).

4. **Block Spotlight Mid-Edit / Mid-Drag (`LauncherScreen.kt:1023-1072`):**
   - In `canStartDownwardSwipe` (`L1041`) add as line 1:
     `if (homeEdit.active || drag.active || widgetSession != null || resize.active) return@onePageGestures false`
   - In `onDownwardSwipe` (`L1065`) guard `"SPOTLIGHT"` with:
     `if (homeEdit.active || drag.active || widgetSession != null || resize.active) return@onePageGestures`
   - Keep *Settings › Folders* hiding `Folder pop-out position` and `Keep Side Bar visible in folders` when `DOCK_REPLACE` is selected (`CustomizationSheet.kt` — preserve untouched).

---

## BUG 3 — FROZEN `BLUR` & `LIQUID REFRACTION` SLIDERS + UNIFY ALL HOME GLASS TO SPOTLIGHT'S `PrismalAGSL` PIPELINE (2× AGGRESSIVE)

### Exact Root Cause
1. **Divergent Glass Paths:** `LauncherScreen.kt:1297` (Side Bar & Bottom Dock), Status Pill, `HomeWidgets.kt`, and `FolderPanel.kt` (separate `Dialog` window `L148` cut off from `MainActivity`'s `prismalBackdrop`!) either render flat `Glass.copy(alpha = ...)` or miss the shared `PrismalBackdrop` scope that `Spotlight.kt` uses.
2. **Stale Cache / Missing `blur` / `liquid` Wiring:** `DuolioPrismalGlass.kt` caches or omits `(blurAmount, tintAmount, liquidAmount)` from `drawPrismalGlass` / `remember` keys, freezing sliders visually.

### Exact Replacements
1. **Unify `DuolioPrismalGlass.kt` (2× Aggressive Liquid Curve + Live `0..24.dp` Blur):**
```kotlin
// In DuolioPrismalResolver.resolve(...):
val b = settings.blurAmount.coerceIn(0f, 1f)
val t = settings.tintAmount.coerceIn(0f, 1f)
val l = if (reduceMotion || tier != DuolioGlassTier.LIQUID_AGSL) 0f else settings.liquidAmount.coerceIn(0f, 1f)

val blurDp = b * 24f // 0% = 0.dp crystal clear .. 100% = 24.dp thick frost
// 2x aggressive Liquid curve: 0% -> 0f, 50% -> 0.92f (matches old 100% Spotlight), 100% -> 1.84f (2x bold)
val refractionStrength = if (l <= 0.01f) 0f else l * 1.84f
// Keep chromatic aberration crisp without rainbow mud:
val chromaticAberration = if (l <= 0.05f) 0f else (l * 0.12f).coerceAtMost(0.12f)
```
- In `Modifier.duolioPrismalGlass(...)` (shared by **Spotlight, Dock/Side Bar, Status Pill, Widgets, and Open Folder**):
  - Read `LocalDuolioLiquidGlassSettings.current` live (NEVER freeze inside unkeyed `remember { ... }`).
  - Pass `blur = params.blurDp.dp`, `refractionStrength = params.refractionStrength`, `chromaticAberration = params.chromaticAberration`, `tintColor = params.tintColor`, and `pipeline = if (params.useLiquidPipeline) PrismalGlassPipeline.Liquid else ...` directly into Spotlight's exact `drawPrismalGlass(backdrop = ..., ...)` call!
  - **Fix `FolderPanel.kt` backdrop visibility:** Render Open Folder as a top-level inline overlay inside `LauncherScreen`'s `prismalBackdrop` root (using `BackHandler` + `zIndex(40f)`, just like `SpotlightOverlay`), NOT an isolated `Dialog` window — so `FolderPanel` refracts the live sharp Home & wallpaper behind it identically to Spotlight!
  - Replace legacy `.background(Glass.copy(...))` on Side Bar Dock & Bottom Dock (`LauncherScreen.kt:1297`), Status Pill, and built-in/wrapped Widgets (`HomeWidgets.kt`) with `Modifier.duolioPrismalGlass(...)` reading the shared `LocalPrismalBackdrop.current`.
  - Keep Zero-Nested-Refraction intact: child icon tiles / rows inside Dock, Folder, and Spotlight use flat translucent fills only (no nested `duolioPrismalGlass`).

2. **Update `DuolioLiquidSlidersTest.kt` Assertions for New 2× Curve:**
```kotlin
// Assert:
// - liquidAmount = 0.0f -> refractionStrength == 0f, chromaticAberration == 0f
// - liquidAmount = 0.5f -> refractionStrength == 0.92f (±0.001f) [equals old 100% Spotlight]
// - liquidAmount = 1.0f -> refractionStrength == 1.84f (±0.001f) [2x aggressive], chromaticAberration == 0.12f (<= 0.12f)
// - blurAmount = 0.0f -> blurDp == 0f; blurAmount = 0.25f -> blurDp == 6f; blurAmount = 1.0f -> blurDp == 24f
// - blurAmount = 0.0f + liquidAmount = 1.0f -> blurDp == 0f AND refractionStrength == 1.84f (fully decoupled)
```

---

## FINAL VERIFICATION (RUN ONLY THIS ONE COMMAND — NO APK BUILDS)

```bash
source tools/dev-env.sh && ./gradlew :app:compileDebugKotlin :app:testDebugUnitTest \
  --tests "com.mccal.folio.DuolioLiquidSlidersTest" \
  --tests "com.mccal.folio.HomeGridAndSubgridFixTest" \
  --tests "com.mccal.folio.DuolioV025SettingsCleanupTest" \
  --tests "com.mccal.folio.SettingsSearchCoverageTest"
```
