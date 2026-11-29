package com.mccal.folio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LargeFolderLayoutTest {
    @Test
    fun buildLargeFolderSlotsAppliesThreePlusOneRule() {
        val four = buildLargeFolderSlots(listOf("a", "b", "c", "d"))
        assertEquals(4, four.size)
        assertTrue(four.all { it is LargeFolderSlot.DirectApp })

        val seven = buildLargeFolderSlots(listOf("a", "b", "c", "d", "e", "f", "g", "h"))
        assertEquals(4, seven.size)
        assertEquals(LargeFolderSlot.DirectApp("a"), seven[0])
        assertEquals(LargeFolderSlot.DirectApp("b"), seven[1])
        assertEquals(LargeFolderSlot.DirectApp("c"), seven[2])
        assertEquals(LargeFolderSlot.MiniCluster(listOf("d", "e", "f", "g")), seven[3])
    }

    @Test
    fun expandFromRightAndBottomEdgeMovesInwardAndPreservesAllApps() {
        val folderId = newFolderId()
        val pageRows = visibleHomeRows(MAX_APP_ROWS)
        val slots = MutableList<String?>(HOME_CELLS) { null }
        val bottomRightCorner = (pageRows - 1) * GRID_COLUMNS + (GRID_COLUMNS - 1)
        slots[bottomRightCorner] = folderId
        slots[bottomRightCorner - 1] = "app.neighbor"
        slots[bottomRightCorner - GRID_COLUMNS] = "app.above"

        val folder = FolderEntry(folderId, "Social", listOf("app.1", "app.2", "app.3", "app.4", "app.5"), large = false)
        val layout = HomeLayout(slots = slots, dock = emptyList(), folders = listOf(folder))

        val expanded = expandFolderMakingRoom(layout, folderId, MAX_APP_ROWS)
        assertNotNull(expanded)
        val result = expanded!!
        assertTrue(result.folder(folderId)?.large == true)
        val anchor = result.indexOfShortcut(folderId)!!
        val anchorCol = homeCellLocal(anchor) % GRID_COLUMNS
        val anchorRow = homeCellLocal(anchor) / GRID_COLUMNS
        assertTrue(anchorCol <= GRID_COLUMNS - 2)
        assertTrue(anchorRow <= pageRows - 2)

        assertNotNull(result.indexOfShortcut("app.neighbor"))
        assertNotNull(result.indexOfShortcut("app.above"))
        val satellites = largeFolderSatelliteCells(anchor)
        assertFalse(result.indexOfShortcut("app.neighbor")!! in satellites)
        assertFalse(result.indexOfShortcut("app.above")!! in satellites)

        val shrunk = shrinkFolderTo1x1(result, folderId)
        assertFalse(shrunk.folder(folderId)?.large == true)
        assertEquals(anchor, shrunk.indexOfShortcut(folderId))
        assertTrue(largeFolderCoveredCells(shrunk).isEmpty())
    }

    @Test
    fun expandReturnsNullWhenPageBlockedByWidgets() {
        val folderId = newFolderId()
        val slots = MutableList<String?>(HOME_CELLS) { null }
        slots[0] = folderId
        val fullPageWidget = WidgetPlacement(slot = 1, id = 10, page = 0, column = 1, row = 0, spanX = 3, spanY = GRID_ROWS)
        val folder = FolderEntry(folderId, "Work", listOf("app.1", "app.2"), large = false)
        val layout = HomeLayout(slots = slots, dock = emptyList(), widgetPlacements = listOf(fullPageWidget), folders = listOf(folder))

        assertNull(expandFolderMakingRoom(layout, folderId, MAX_APP_ROWS))
    }

    @Test
    fun dropAppDoesNotLandInsideLargeFolderSatelliteCell() {
        val folderId = newFolderId()
        val slots = MutableList<String?>(HOME_CELLS) { null }
        slots[0] = folderId
        slots[10] = "app.mover"
        val folder = FolderEntry(folderId, "Media", listOf("app.1", "app.2"), large = true)
        val layout = HomeLayout(slots = slots, dock = emptyList(), folders = listOf(folder))

        // Cell 1 is the top-right satellite of the 2x2 folder anchored at cell 0.
        val moved = dropApp(layout, "app.mover", DropTarget.Home(1), MAX_APP_ROWS)
        assertEquals(folderId, moved.slotAt(0))
        assertFalse("app.mover" == moved.slotAt(1))
        assertNotNull(moved.indexOfShortcut("app.mover"))
    }
}
