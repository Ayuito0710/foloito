package com.mccal.folio

import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Verifies scrollable dock expansion up to 20 apps without app deletion, overwrite, or backup loss. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScrollableDockCapacityTest {
    private val icon: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    private fun appId(i: Int) = "com.example.app$i/com.example.app$i.Main"
    private fun appEntry(i: Int) = AppEntry(appId(i), "App $i", icon)

    private fun emptyLayout(dockSize: Int = MIN_DOCK_SLOTS) = HomeLayout(
        slots = List(HOME_CELLS) { null },
        dock = List(dockSize) { null },
    )

    @Test
    fun `scrollable dock unlocks 20 slots while non scrollable keeps 9 cap`() {
        assertEquals(MAX_DOCK_SLOTS, dockCapacity(960f, 52f, 1f, scrollable = false))
        assertTrue(dockCapacity(640f, 66f, 1f, scrollable = false) <= MAX_DOCK_SLOTS)
        assertEquals(SCROLLABLE_DOCK_MAX_SLOTS, dockCapacity(640f, 66f, 1f, scrollable = true))
        assertEquals(SCROLLABLE_DOCK_MAX_SLOTS, dockCapacity(960f, 52f, 1f, scrollable = true))
    }

    @Test
    fun `dropping 16 to 20 apps sequentially keeps every app and refuses 21st cleanly`() {
        var layout = emptyLayout()
        for (i in 0 until 20) {
            val id = appId(i)
            assertTrue("expected dock capacity for app #$i", canPlaceInDock(layout, id, SCROLLABLE_DOCK_MAX_SLOTS))
            layout = dropApp(layout, id, DropTarget.Dock(i), dockCapacity = SCROLLABLE_DOCK_MAX_SLOTS)
        }

        val placed = layout.dock.filterNotNull()
        assertEquals(20, placed.size)
        assertEquals((0 until 20).map(::appId), placed)

        // 21st app cannot overwrite any existing dock slot
        val twentyFirst = appId(20)
        assertFalse(canPlaceInDock(layout, twentyFirst, SCROLLABLE_DOCK_MAX_SLOTS))
        val afterRefusal = dropApp(layout, twentyFirst, DropTarget.Dock(19), dockCapacity = SCROLLABLE_DOCK_MAX_SLOTS)
        assertEquals((0 until 20).map(::appId), afterRefusal.dock.filterNotNull())
    }

    @Test
    fun `trimmedDock honors explicit maxSlots and restoreDisplacedAppsToHome rescues overflow apps`() {
        val twentyIds = (0 until 20).map(::appId)
        assertEquals(20, trimmedDock(twentyIds, SCROLLABLE_DOCK_MAX_SLOTS).size)
        assertEquals(MAX_DOCK_SLOTS, trimmedDock(twentyIds, MAX_DOCK_SLOTS).size)

        // Fill page 0 almost completely, leaving 1 free slot on page 0 so overflow creates page 1
        val fullPage0 = List(HOME_CELLS) { idx -> if (idx < HOME_CELLS - 1) "com.home.a$idx/com.home.a$idx.Main" else null }
        val normalCap = 6
        val displaced = twentyIds.drop(normalCap)
        val trimmed = trimmedDock(twentyIds, normalCap)
        val restored = restoreDisplacedAppsToHome(
            layout = HomeLayout(slots = fullPage0, dock = trimmed),
            displacedIds = displaced,
        )

        assertEquals(normalCap, restored.dock.count { it != null })
        for (id in displaced) {
            assertTrue("missing displaced app $id on Home", id in restored.slots)
        }
        assertTrue(
            "expected multi-page allocation when page 0 had only 1 free cell",
            homePageCount(restored.slots.size) >= 2 && restored.slots.size > HOME_CELLS,
        )
    }

    @Test
    fun `dock mirror state history and layout backup preserve 16 and 20 dock apps`() {
        val dock16 = (0 until 16).map(::appId)
        val mirror = dockMirrorJson(dock16)
        val rawState = JSONObject()
            .put("dock", JSONArray(dock16.take(STANDARD_DOCK_SLOTS)))
            .put("dockScrollable", true)
            .toString()
        val decodedState = decodeLauncherState(rawState, legacyRaw = null, dockMirror = mirror)
        assertEquals(dock16, decodedState.dock)

        val dock20 = (0 until 20).map(::appId)
        val encodedHistory = LayoutHistory.encodeLayout(HomeLayout(slots = List(HOME_CELLS) { null }, dock = dock20))
        val decodedHistory = LayoutHistory.decodeLayout(encodedHistory)
        assertEquals(dock20, decodedHistory.dock)

        val entries = (0 until 20).map(::appEntry)
        val state20 = LauncherState(
            apps = entries,
            homeSlots = List(HOME_CELLS) { null },
            dock = dock20,
            dockScrollable = true,
            widgetPlacements = emptyList(),
            loading = false,
        )
        val backupRaw = encodeLayoutBackup(state20, emptyList(), "this-phone")
        val profiles = listOf(AppProfile(0L, "Personal", isPersonal = true, isWork = false, quiet = false, unlocked = true, available = true))
        val preview = decodeLayoutBackup(backupRaw, entries, profiles, "this-phone")
        assertEquals(dock20, preview.layout.dock)
        assertEquals(20, preview.appCount)
    }
}
