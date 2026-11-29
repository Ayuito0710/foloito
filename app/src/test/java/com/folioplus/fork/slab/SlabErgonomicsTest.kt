package com.folioplus.fork.slab

import com.mccal.folio.DockPlacement
import com.mccal.folio.LauncherState
import com.mccal.folio.LayoutPreset
import com.mccal.folio.LayoutScreen
import com.mccal.folio.homeGeometry
import com.mccal.folio.presetFor
import com.mccal.folio.withFullWidthHome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlabErgonomicsTest {
    private val defaultConfig = SlabErgonomicsConfig()

    @Test fun `identifies portrait 19_5-9 to 21-9 slab phones cleanly without matching tablets or landscape`() {
        assertTrue(SlabErgonomics.isTallSlabPhone(360f, 800f))
        assertTrue(SlabErgonomics.isTallSlabPhone(393f, 851f))
        assertTrue(SlabErgonomics.isTallSlabPhone(412f, 915f))
        assertTrue(SlabErgonomics.isTallSlabPhone(430f, 932f))

        assertFalse("Landscape slab is not tall portrait", SlabErgonomics.isTallSlabPhone(915f, 412f))
        assertFalse("Unfolded/tablet regular layout excluded", SlabErgonomics.isTallSlabPhone(680f, 840f))
        assertFalse("Cover flip too short ratio", SlabErgonomics.isTallSlabPhone(360f, 460f))
    }

    @Test fun `slab Side Bar proportions gently slim default rail on narrow slabs and keep custom widths`() {
        assertEquals(0f, SlabErgonomicsConfig.DEFAULT_EDGE_BUFFER_DP, 0.01f)
        assertEquals(0f, SlabErgonomicsConfig().sideBarEdgeBufferDp, 0.01f)
        val narrow = SlabErgonomics.tunedPreset(LayoutPreset(), 360f, 800f, 1f, defaultConfig)
        assertEquals(SlabErgonomicsConfig.NARROW_SLAB_RAIL_WIDTH_DP, narrow.dockWidth, 0.01f)
        assertEquals(14f, narrow.columnGap, 0.01f)

        val standard = SlabErgonomics.tunedPreset(LayoutPreset(), 412f, 915f, 1f, defaultConfig)
        assertEquals(SlabErgonomicsConfig.STANDARD_SLAB_RAIL_WIDTH_DP, standard.dockWidth, 0.01f)

        val customWidth = LayoutPreset(dockWidth = 78f, dockSize = 1.2f)
        assertEquals(customWidth, SlabErgonomics.tunedPreset(customWidth, 412f, 915f, 1f, defaultConfig))

        val bottomDock = LayoutPreset(dockPlacement = DockPlacement.BOTTOM)
        assertEquals(bottomDock, SlabErgonomics.tunedPreset(bottomDock, 412f, 915f, 1f, defaultConfig))
    }

    @Test fun `slab Side Bar and Classic Bottom Dock geometry lay out cleanly on 360dp to 430dp widths`() {
        for (width in listOf(360f, 393f, 412f, 430f)) {
            val height = width * 2.15f
            val sidePreset = SlabErgonomics.tunedPreset(LayoutPreset(dockPlacement = DockPlacement.SIDE, pageTop = true), width, height, 1f, defaultConfig)
            val sideGeo = homeGeometry(width, height, sidePreset, labels = true, dockSlots = 6, statusRail = true)
            assertFalse("Side Bar keeps vertical dock at $width", sideGeo.horizontalDock)
            assertTrue("Home cells stay >= 58dp at $width", sideGeo.cellWidth >= 58f)
            assertTrue("Dock row >= 48dp at $width", sideGeo.dockRowHeight >= 48f)

            val classicPreset = SlabErgonomics.tunedPreset(LayoutPreset(dockPlacement = DockPlacement.BOTTOM, pageTop = true), width, height, 1f, defaultConfig)
            val classicGeo = homeGeometry(width, height, classicPreset, labels = true, dockSlots = 6, statusRail = false)
            assertTrue("Classic uses horizontal Bottom Dock at $width", classicGeo.horizontalDock)
            assertTrue("Classic grid widens cleanly at $width", classicGeo.gridWidth > sideGeo.gridWidth)
        }
    }

    @Test fun `gesture exclusion band respects Android 200dp vertical cap on active edge`() {
        val maxCapPx = 600 // e.g. 200dp at 3x density
        val rightEdgeBand = SlabErgonomics.computeSideBarExclusionBand(
            boxWidthPx = 200,
            boxHeightPx = 1200,
            maxExclusionHeightPx = maxCapPx,
            leftHanded = false,
            edgeBandWidthPx = 180,
        )
        assertEquals(maxCapPx, rightEdgeBand.height)
        assertEquals(20, rightEdgeBand.left)
        assertEquals(200, rightEdgeBand.right)
        assertEquals(300, rightEdgeBand.top)
        assertEquals(900, rightEdgeBand.bottom)

        val leftEdgeBand = SlabErgonomics.computeSideBarExclusionBand(
            boxWidthPx = 200,
            boxHeightPx = 400,
            maxExclusionHeightPx = maxCapPx,
            leftHanded = true,
            edgeBandWidthPx = 180,
        )
        assertEquals(0, leftEdgeBand.left)
        assertEquals(180, leftEdgeBand.right)
        assertEquals(400, leftEdgeBand.height)
    }

    @Test fun `classic bottom dock pitch fits 5 to 6 apps cleanly without clipping below minimum pitch`() {
        val adjusted = SlabErgonomics.classicBottomDockPitchDp(
            basePitchDp = 70f,
            barRoomDp = 380f, // e.g. 412dp screen minus 32dp side margins
            slotCount = 6,
            enablePolish = true,
        )
        // 6 * adjusted + 16 <= 380 -> adjusted = 60.67dp
        assertTrue(adjusted in 58f..62f)

        val untouched = SlabErgonomics.classicBottomDockPitchDp(
            basePitchDp = 70f,
            barRoomDp = 380f,
            slotCount = 4,
            enablePolish = true,
        )
        assertEquals(70f, untouched, 0.01f)
    }

    @Test fun `switching between Side Bar and Classic Bottom Dock preserves docked and home apps`() {
        val dockIds = listOf("app.one", "app.two", "app.three", "app.four", "app.five")
        val homeSlots = List(16) { idx -> if (idx < 4) "home.$idx" else null }
        val initial = LauncherState(
            dock = dockIds,
            homeSlots = homeSlots,
            verticalStatus = true,
        )
        val classic = initial.withFullWidthHome(LayoutScreen.COVER, true)
        assertEquals(DockPlacement.BOTTOM, classic.presetFor(LayoutScreen.COVER).dockPlacement)
        assertFalse(classic.verticalStatus)
        assertEquals(dockIds, classic.dock)
        assertEquals(homeSlots, classic.homeSlots)

        val restoredSideBar = classic.withFullWidthHome(LayoutScreen.COVER, false)
        assertTrue(restoredSideBar.verticalStatus)
        assertEquals(dockIds, restoredSideBar.dock)
        assertEquals(homeSlots, restoredSideBar.homeSlots)
    }
}
