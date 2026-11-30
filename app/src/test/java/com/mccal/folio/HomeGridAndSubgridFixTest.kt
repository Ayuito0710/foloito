package com.mccal.folio

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Locks the v0.25 Home grid and subgrid fixes: safe row pitch, dragged visual centers, multi-cell center
 * mapping, non-overlapping half-grid occupancy, a lossless settle to whole cells, the folder style rules and
 * the edit-mode Spotlight block.
 */
class HomeGridAndSubgridFixTest {

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "CHANGELOG.md").exists() }

    private fun source(path: String) = File(root, path).readText()

    @Test
    fun `row 0 and row 1 never overlap, with or without a top widget`() {
        val icon = 56f
        val label = 20f
        val gap = 8f
        val plain = NovaSubgridOccupancy.computeSafeTopRowPitchPx(
            hasWidgetInTopTwoRows = false, normalRowHeightPx = 40f, widgetHalfRowPitchPx = 30f,
            iconSizePx = icon, labelHeightPx = label, extraGapPx = gap,
        )
        val withWidget = NovaSubgridOccupancy.computeSafeTopRowPitchPx(
            hasWidgetInTopTwoRows = true, normalRowHeightPx = 40f, widgetHalfRowPitchPx = 30f,
            iconSizePx = icon, labelHeightPx = label, extraGapPx = gap,
        )
        val needed = icon + label + gap
        assertTrue("row pitch $plain must fit an icon and its label", plain >= needed)
        assertTrue("a widget half-row must still fit an icon and its label", withWidget >= needed)
    }

    @Test
    fun `dragged visual center subtracts the grab offset and adds the lift`() {
        val center = NovaSubgridOccupancy.resolveDraggedVisualCenter(
            pointerPosition = Offset(300f, 500f),
            grabOffsetFromItemCenter = Offset(20f, 30f),
            liftOffsetPx = Offset(0f, -12f),
        )
        assertEquals(280f, center.x, 0.001f)
        assertEquals(458f, center.y, 0.001f)
    }

    @Test
    fun `1x1 keeps its exact cell, while 2x2 and 4x2 center under the finger`() {
        val one = NovaSubgridOccupancy.centerToTopLeftGridCoords(3f, 4f, 1, 1)
        assertEquals(3f, one.first, 0.001f)
        assertEquals(4f, one.second, 0.001f)

        val twoByTwo = NovaSubgridOccupancy.centerToTopLeftGridCoords(3f, 4f, 2, 2)
        assertEquals(2.5f, twoByTwo.first, 0.001f)
        assertEquals(3.5f, twoByTwo.second, 0.001f)

        val fourByTwo = NovaSubgridOccupancy.centerToTopLeftGridCoords(3f, 4f, 4, 2)
        assertEquals(1.5f, fourByTwo.first, 0.001f)
        assertEquals(3.5f, fourByTwo.second, 0.001f)
    }

    @Test
    fun `half-grid occupancy never overlaps and whole cells still fit`() {
        val gridCols = 4
        val gridRows = 4
        val occupied = mutableListOf(
            HalfGridRect("a", hx = 0, hy = 0, hw = 2, hh = 2),
            HalfGridRect("b", hx = 1, hy = 0, hw = 2, hh = 2),
            HalfGridRect("c", hx = 0, hy = 1, hw = 2, hh = 2),
        )
        // The doubled half-grid rects above are 1x1 icons sitting at 0 and 0.5 in both axes.
        assertTrue(occupied[0].intersects(occupied[1]))
        assertFalse(occupied[1].intersects(HalfGridRect("d", hx = 3, hy = 0, hw = 2, hh = 2)))

        val placed = NovaSubgridOccupancy.findNearestValidPlacementFromCenter(
            itemId = "new", centerColF = 0.5f, centerRowF = 0.5f,
            colSpan = 1, rowSpan = 1, gridCols = gridCols, gridRows = gridRows,
            subgridEnabled = true, occupied = occupied,
        )
        assertTrue("a 1x1 must find a free slot", placed != null)
        assertTrue(NovaSubgridOccupancy.isPlacementFree(placed!!, occupied, gridCols, gridRows))
        assertTrue("a placed item never overlaps", occupied.none { it.intersects(placed) })
    }

    @Test
    fun `settling half-grid to whole cells loses no item`() {
        val items = listOf(
            HalfGridRect("icon-1", hx = 0, hy = 0, hw = 2, hh = 2),
            HalfGridRect("icon-2", hx = 1, hy = 0, hw = 2, hh = 2),
            HalfGridRect("icon-3", hx = 0, hy = 1, hw = 2, hh = 2),
            HalfGridRect("widget", hx = 2, hy = 2, hw = 4, hh = 4),
        )
        val (settled, overflow) = NovaSubgridOccupancy.settleHalfGridToWholeGrid(items, gridCols = 4, gridRows = 4)

        assertEquals("every item is settled or carried to the next page", items.size, settled.size + overflow.size)
        assertEquals("this page has room for all four", items.size, settled.size)
        assertEquals(items.map { it.id }.toSet(), settled.map { it.id }.toSet())
        for (item in settled) {
            assertEquals("${item.id} lands on a whole column", 0, item.hx % 2)
            assertEquals("${item.id} lands on a whole row", 0, item.hy % 2)
        }
        // No two settled items overlap.
        for (i in settled.indices) {
            for (j in i + 1 until settled.size) {
                assertFalse("${settled[i].id} overlaps ${settled[j].id}", settled[i].intersects(settled[j]))
            }
        }
    }

    @Test
    fun `folder style decides columns, scrim and the rail`() {
        assertEquals(3, FolderStyleRules.columns(FolderOpenStyle.GRID_3X3, fallback = 4))
        assertEquals(2, FolderStyleRules.columns(FolderOpenStyle.GRID_2X2, fallback = 4))
        assertEquals(4, FolderStyleRules.columns(FolderOpenStyle.DOCK_REPLACE, fallback = 4))

        assertEquals(1.0, FolderStyleRules.scrimAlpha(FolderOpenStyle.GRID_3X3).toDouble(), 0.0)
        assertEquals("Replace Dock opens without a dim", 0.0, FolderStyleRules.scrimAlpha(FolderOpenStyle.DOCK_REPLACE).toDouble(), 0.0)

        assertEquals(0f, FolderStyleRules.cardOffsetDp(FolderPopupAnchor.CENTER, 900f, 400f, 300f), 0.001f)
        assertNotEquals(0f, FolderStyleRules.cardOffsetDp(FolderPopupAnchor.NEAR_FOLDER, 900f, 400f, 300f), 0.001f)

        // Near folder stays inside the margin and clear of the Side Bar.
        val narrow = FolderStyleRules.cardOffsetDp(FolderPopupAnchor.NEAR_FOLDER, 20f, 400f, 300f, marginDp = 16f, railDp = 30f)
        val slack = (400f - 300f) / 2f - 16f - 30f
        assertTrue("clamped to $slack, was $narrow", kotlin.math.abs(narrow) <= slack + 0.001f)
        assertEquals("no room for a rail leaves no sideways travel", 0.0,
            FolderStyleRules.cardOffsetDp(FolderPopupAnchor.NEAR_FOLDER, 20f, 400f, 380f, railDp = 4f).toDouble(), 0.001)

        assertTrue(FolderStyleRules.keepsRail(keep = true, horizontalDock = false))
        assertFalse("a bottom Dock still hides for a folder", FolderStyleRules.keepsRail(keep = true, horizontalDock = true))
        assertFalse(FolderStyleRules.keepsRail(keep = false, horizontalDock = false))
    }

    @Test
    fun `folder style settings round-trip and default sanely`() {
        val state = LauncherState(
            folderOpenStyle = FolderOpenStyle.GRID_2X2,
            folderPopupAnchor = FolderPopupAnchor.NEAR_FOLDER,
            keepSideBarVisibleInFolder = false,
        )
        val decoded = decodeLauncherState(encodeLauncherState(state).toString(), null)
        assertEquals(FolderOpenStyle.GRID_2X2, decoded.folderOpenStyle)
        assertEquals(FolderPopupAnchor.NEAR_FOLDER, decoded.folderPopupAnchor)
        assertFalse(decoded.keepSideBarVisibleInFolder)

        val defaults = LauncherState()
        assertEquals(FolderOpenStyle.GRID_3X3, defaults.folderOpenStyle)
        assertEquals(FolderPopupAnchor.CENTER, defaults.folderPopupAnchor)
        assertTrue(defaults.keepSideBarVisibleInFolder)
        assertEquals(FolderOpenStyle.GRID_3X3, FolderOpenStyle.parse("nonsense"))
        assertEquals(FolderPopupAnchor.CENTER, FolderPopupAnchor.parse("nonsense"))
    }

    @Test
    fun `scrollable dock is always on`() {
        assertTrue("the dock scrolls for everyone", LauncherState().dockScrollable)
        assertEquals(DockPlacement.AUTOMATIC, LayoutPreset().dockPlacement)
    }

    @Test
    fun `edit mode blocks both Home swipes from opening Spotlight`() {
        val launcher = source("app/src/main/java/com/mccal/folio/LauncherScreen.kt")
        // Swipe down: the page gesture asks first, and edit mode answers no.
        assertTrue("canStartDownwardSwipe must refuse while editing",
            Regex("""if \(homeEdit\.active\) false""").containsMatchIn(launcher))
        // Swipe up: the pager's own gesture limits are off while editing, so no swipe can summon Spotlight.
        assertTrue("pageGestures.editing must include homeEdit.active",
            Regex("""pageGestures\.editing\s*=[^\n]*homeEdit\.active""").containsMatchIn(launcher))

        val gestures = source("app/src/main/java/com/mccal/folio/PageGestures.kt")
        assertTrue("an editing gesture cancels without paging", gestures.contains("limits.editing -> \"editing\""))
    }

    @Test
    fun `folder panel and settings read the new rules`() {
        val panel = source("app/src/main/java/com/mccal/folio/FolderPanel.kt")
        assertTrue(panel.contains("FolderStyleRules.columns(openStyle"))
        assertTrue(panel.contains("FolderStyleRules.scrimAlpha(openStyle"))
        assertTrue(panel.contains("FolderStyleRules.cardOffsetDp("))

        val launcher = source("app/src/main/java/com/mccal/folio/LauncherScreen.kt")
        assertTrue(launcher.contains("openStyle = state.folderOpenStyle"))
        assertTrue(launcher.contains("anchor = state.folderPopupAnchor"))
        assertTrue(launcher.contains("FolderStyleRules.keepsRail("))

        val sheet = source("app/src/main/java/com/mccal/folio/CustomizationSheet.kt")
        assertTrue(sheet.contains("model::setFolderOpenStyle"))
        assertTrue(sheet.contains("model::setFolderPopupAnchor"))
        assertTrue(sheet.contains("model::setKeepSideBarVisibleInFolder"))
        assertTrue(sheet.contains("testTag(\"dock-manager-preview\")"))
    }
}
