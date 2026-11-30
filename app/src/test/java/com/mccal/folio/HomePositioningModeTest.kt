package com.mccal.folio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePositioningModeTest {

    private fun snap(col: Float, row: Float) = HomePlacementMath.snapToSubgrid(col, row, 1, 1, 4, 4)

    @Test
    fun `subgrid snaps to half cell increments`() {
        assertEquals(2.0f to 3.0f, snap(2.03f, 3.06f))
        assertEquals(2.5f to 3.5f, snap(2.48f, 3.52f))
        assertEquals(2.5f to 3.0f, snap(2.49f, 3.99f))
    }

    @Test
    fun `subgrid clamps inside the page`() {
        assertEquals(3.0f to 3.0f, snap(9.0f, 9.0f))
        assertEquals(0f to 0f, snap(-1f, -1f))
    }

    @Test
    fun `splitSubgrid separates the anchor from a half-cell offset`() {
        val (cell, off) = HomePlacementMath.splitSubgrid(1.5f, 2.0f)
        assertEquals(1 to 2, cell)
        assertEquals(0.5f, off.dxCells, 0.001f)
        assertEquals(0f, off.dyCells, 0.001f)
    }

    @Test
    fun `json roundtrip preserves subgrid placement state`() {
        val sub = mapOf("app.one" to SubgridOffset(0.5f, -0.5f), "app.two" to SubgridOffset(0f, 0f))
        val decoded = HomePlacementMath.subgridFromJson(HomePlacementMath.subgridToJson(sub))
        assertEquals(mapOf("app.one" to SubgridOffset(0.5f, -0.5f)), decoded)
    }

    @Test
    fun `unknown placement mode falls back to grid`() {
        assertEquals(HomePlacementMode.GRID, HomePlacementMode.parse("FREEFORM"))
        assertEquals(HomePlacementMode.GRID, HomePlacementMode.parse("garbage"))
        assertEquals(HomePlacementMode.SUBGRID, HomePlacementMode.parse("SUBGRID"))
    }
}
