package com.folioplus.fork.dock

import com.mccal.folio.MAX_DOCK_SLOTS
import com.mccal.folio.MIN_DOCK_SLOTS
import com.mccal.folio.STANDARD_DOCK_SLOTS
import com.mccal.folio.decodeLauncherState
import com.mccal.folio.dockMirrorJson
import com.mccal.folio.trimmedDock
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScrollableSideBarDockTest {

    @Test
    fun capacityAndGeometry_unlock16SlotsForSideBarWhileLockingCapsuleTo4() {
        assertEquals(
            MAX_SCROLLABLE_DOCK_SLOTS,
            SideBarScrollMath.effectiveDockCapacity(dockScrollable = true, horizontalDock = false, standardCapacity = 5),
        )
        assertEquals(
            5,
            SideBarScrollMath.effectiveDockCapacity(dockScrollable = true, horizontalDock = true, standardCapacity = 5),
        )
        assertEquals(
            5,
            SideBarScrollMath.effectiveDockCapacity(dockScrollable = false, horizontalDock = false, standardCapacity = 5),
        )

        // Vertical capsule stays locked at 4 slots height even with 16 apps inside.
        assertEquals(
            MIN_DOCK_SLOTS,
            SideBarScrollMath.geometrySlotCount(shownSlots = 16, dockScrollable = true, horizontalDock = false),
        )
        // Classic Bottom Dock Bar and disabled toggle stay true to shown slot count.
        assertEquals(
            6,
            SideBarScrollMath.geometrySlotCount(shownSlots = 6, dockScrollable = true, horizontalDock = true),
        )
        assertEquals(
            6,
            SideBarScrollMath.geometrySlotCount(shownSlots = 6, dockScrollable = false, horizontalDock = false),
        )
    }

    @Test
    fun trimmedDock_supports16WhenRequestedWhilePreserving9SlotDefault() {
        val sixteen = List(16) { "app.$it" }
        assertEquals(MAX_DOCK_SLOTS, trimmedDock(sixteen).size)
        assertEquals(16, trimmedDock(sixteen, MAX_SCROLLABLE_DOCK_SLOTS).size)
        val twenty = List(MAX_SCROLLABLE_DOCK_SLOTS) { "app.$it" }
        assertEquals(MAX_SCROLLABLE_DOCK_SLOTS, trimmedDock(twenty, MAX_SCROLLABLE_DOCK_SLOTS).size)
    }

    @Test
    fun touchIsolation_excludesBleedCorridorForBothHandednessModes() {
        val bleed = 28f
        val rail = 56f

        // Right-handed: bleed is [0 .. bleed), capsule is [bleed .. bleed + rail].
        assertFalse(SideBarScrollMath.isTouchInsideRailCapsule(10f, bleed, rail, leftHanded = false))
        assertTrue(SideBarScrollMath.isTouchInsideRailCapsule(36f, bleed, rail, leftHanded = false))

        // Left-handed: capsule is [0 .. rail], bleed is (rail .. rail + bleed].
        assertTrue(SideBarScrollMath.isTouchInsideRailCapsule(20f, bleed, rail, leftHanded = true))
        assertFalse(SideBarScrollMath.isTouchInsideRailCapsule(70f, bleed, rail, leftHanded = true))
    }

    @Test
    fun scrollCompensatedHarborline_tracksScrolledCoordinatesWithCosineBellAndNoDrift() {
        val rowH = 60f
        val topPad = 8f
        val maxMag = 0.38f
        val scroll = 240f // 4 rows down

        // Slot 6 content center = 6.5 * 60 + 8 = 398; viewport Y = 398 - 240 = 158.
        val peak = SideBarScrollMath.computeScrollCompensatedMagnifyScale(
            renderIndex = 6,
            viewportTouchY = 158f,
            scrollOffsetPx = scroll,
            topPadPx = topPad,
            rowHeightPx = rowH,
            magnifyAmount = maxMag,
        )
        assertEquals(1f + maxMag, peak, 0.001f)

        // Distance > 1.65 * 60 (= 99px) decays cleanly to 1.0f.
        val farAway = SideBarScrollMath.computeScrollCompensatedMagnifyScale(
            renderIndex = 2,
            viewportTouchY = 158f,
            scrollOffsetPx = scroll,
            topPadPx = topPad,
            rowHeightPx = rowH,
            magnifyAmount = maxMag,
        )
        assertEquals(1f, farAway, 0.001f)
        assertEquals(1f, SideBarScrollMath.computeScrollCompensatedMagnifyScale(0, Float.NaN, 0f, 8f, rowH, maxMag), 0.001f)
        assertEquals(6, SideBarScrollMath.slotAtScrollPosition(158f, scroll, topPad, rowH))
    }

    @Test
    fun edgeAutoScroll_triggersInTopAndBottom24DpBandsOnly() {
        val edge = 24f
        val height = 240f
        assertTrue(SideBarScrollMath.computeEdgeAutoScrollDeltaPx(4f, height, edge, 8f) < 0f)
        assertEquals(0f, SideBarScrollMath.computeEdgeAutoScrollDeltaPx(120f, height, edge, 8f), 0.001f)
        assertTrue(SideBarScrollMath.computeEdgeAutoScrollDeltaPx(232f, height, edge, 8f) > 0f)
    }

    @Test
    fun backupDockExtraAndLauncherState_roundTrip16SlotsCleanly() {
        val full16 = List(16) { idx -> if (idx == 14) null else "pkg.$idx" }
        val extraJson = SideBarScrollMath.encodeBackupDockExtra(full16)
        val root = JSONObject().put(DOCK_EXTRA_BACKUP_KEY, extraJson)
        val decodedExtra = SideBarScrollMath.decodeBackupDockExtra(root)

        assertEquals(7, decodedExtra.size)
        assertNull(decodedExtra[5]) // slot 14 = index 5 in dockExtra
        assertEquals("pkg.15", decodedExtra[6])

        val stateJson = JSONObject()
            .put("dockScrollable", true)
            .put("dock", JSONArray(full16.take(STANDARD_DOCK_SLOTS)))
            .toString()
        val mirrorJson = dockMirrorJson(full16)
        val decoded = decodeLauncherState(stateJson, null, mirrorJson)

        assertTrue(decoded.dockScrollable)
        assertEquals(16, decoded.dock.size)
        assertEquals("pkg.15", decoded.dock[15])
    }
}
