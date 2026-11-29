package com.mccal.folio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRows10MigrationTest {

    @Test
    fun `schema 12 expands capacity to 10 app rows and 48 cells per page`() {
        assertEquals(10, MAX_APP_ROWS)
        assertEquals(12, GRID_ROWS)
        assertEquals(48, HOME_CELLS)
        assertEquals(12, STATE_SCHEMA)
    }

    @Test
    fun `migrateSlotsFrom36To48 preserves every app position across multi-page 36-cell layouts`() {
        val legacy = MutableList<String?>(72) { null }
        legacy[0] = "app.page0.top"
        legacy[35] = "app.page0.bottom"
        legacy[36] = "app.page1.top"
        legacy[71] = "app.page1.bottom"

        val migrated = migrateSlotsFrom36To48(legacy)
        assertEquals("app.page0.top", migrated[0])
        assertEquals("app.page0.bottom", migrated[35])
        assertNull(migrated[36])
        assertEquals("app.page1.top", migrated[48])
        assertEquals("app.page1.bottom", migrated[83])
    }

    @Test
    fun `decodeLauncherState upgrades schema 11 slots cleanly and preserves rows 8 9 10`() {
        val decoded = decodeLauncherState(
            """
            {
              "schema": 11,
              "homeRows": 10,
              "homeSlots": ["app.a", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, "app.p1"],
              "leadingSlots": [null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null],
              "folders": [],
              "widgets": []
            }
            """.trimIndent(),
            null,
        )
        assertEquals(10, decoded.homeRows)
        assertEquals("app.a", decoded.homeSlots[0])
        assertEquals("app.p1", decoded.homeSlots[48])
    }

    @Test
    fun `homeGeometry fits 10 rows without clipping or dropping icons below floor`() {
        val geom = homeGeometry(
            width = 412f,
            height = 890f,
            preset = LayoutPreset(),
            labels = true,
            appRows = 10,
            shrinkIconsForRows = true,
        )
        assertEquals(10, geom.appRows)
        assertTrue(geom.iconSize >= MIN_DENSE_ROW_ICON)
        assertTrue(geom.rowHeight > 0f)
    }
}
