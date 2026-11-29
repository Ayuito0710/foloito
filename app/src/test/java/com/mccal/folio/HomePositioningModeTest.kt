package com.mccal.folio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePositioningModeTest {

    @Test
    fun `subgrid snaps in half-cell increments and splits into integer base plus offset`() {
        val (col, row) = HomePlacementMath.snapToSubgrid(
            rawCol = 1.48f,
            rawRow = 2.61f,
            spanX = 1,
            spanY = 1,
            columns = 4,
            rows = 8,
        )
        assertEquals(1.5f, col, 0.001f)
        assertEquals(2.5f, row, 0.001f)

        val (cell, off) = HomePlacementMath.splitSubgrid(col, row)
        assertEquals(1 to 2, cell)
        assertEquals(0.5f, off.dxCells, 0.001f)
        assertEquals(0.5f, off.dyCells, 0.001f)
    }

    @Test
    fun `freeform normalizes pixel coordinates with center magnet and restores accurately`() {
        val coord = HomePlacementMath.toFreeformCoord(
            page = 0,
            dropLeftPx = 152f, // center = (400 - 100) / 2 = 150, within magnet 10px
            dropTopPx = 220f,
            itemWidthPx = 100f,
            itemHeightPx = 100f,
            canvasWidthPx = 400f,
            canvasHeightPx = 800f,
            centerMagnetPx = 10f,
            zOrder = 42L,
        )
        assertEquals(0.5f, coord.xFraction, 0.001f)
        assertEquals(220f / 700f, coord.yFraction, 0.001f)
        assertEquals(42L, coord.zOrder)

        val (restoredX, restoredY) = HomePlacementMath.fromFreeformCoord(
            coord, itemWidthPx = 100f, itemHeightPx = 100f, canvasWidthPx = 400f, canvasHeightPx = 800f,
        )
        assertEquals(150f, restoredX, 0.5f)
        assertEquals(220f, restoredY, 0.5f)
    }

    @Test
    fun `json roundtrip preserves subgrid and freeform placement state`() {
        val sub = mapOf("app.one" to SubgridOffset(0.5f, 0f))
        val free = mapOf("app.two" to FreeformCoord(page = 1, xFraction = 0.25f, yFraction = 0.75f, zOrder = 99L))
        val subDecoded = HomePlacementMath.subgridFromJson(HomePlacementMath.subgridToJson(sub))
        val freeDecoded = HomePlacementMath.freeformFromJson(HomePlacementMath.freeformToJson(free))

        assertEquals(sub["app.one"], subDecoded["app.one"])
        assertEquals(free["app.two"], freeDecoded["app.two"])
        assertTrue(HomePlacementMode.SUBGRID == HomePlacementMode.parse("SUBGRID"))
        assertTrue(HomePlacementMode.FREEFORM == HomePlacementMode.parse("FREEFORM"))
    }
}
