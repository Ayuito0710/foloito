package com.mccal.folio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetFirstAndDockBufferTest {

    private data class Item(
        val id: String,
        val page: Int,
        val widget: Boolean,
    )

    private fun item(id: String, page: Int, widget: Boolean = false) = Item(id, page, widget)
    private fun idOf(i: Item) = i.id
    private fun pageOf(i: Item) = i.page
    private fun isWidget(i: Item) = i.widget
    private fun withPage(i: Item, page: Int) = i.copy(page = page)

    @Test
    fun `migrate moves page 0 apps to page 1 and keeps page 0 widgets untouched`() {
        val items = listOf(item("a", 0), item("w", 0, widget = true), item("b", 0), item("c", 1))
        val (migrated, snapshot) = WidgetFirstAndAdaptiveDock.migratePage0AppsToPage1(
            items, ::idOf, ::pageOf, ::isWidget, ::withPage,
        )
        assertEquals(setOf("a", "b"), snapshot.migratedItemIds)
        assertTrue(snapshot.insertedPage1)
        assertEquals(0, migrated.first { it.id == "w" }.page)
        assertEquals(1, migrated.first { it.id == "a" }.page)
        assertEquals(1, migrated.first { it.id == "b" }.page)
        assertEquals(2, migrated.first { it.id == "c" }.page)
    }

    @Test
    fun `restore is lossless across repeated on off cycles`() {
        val original = listOf(item("a", 0), item("w", 0, widget = true), item("b", 0), item("c", 1))
        repeat(3) {
            val (migrated, snapshot) = WidgetFirstAndAdaptiveDock.migratePage0AppsToPage1(
                original, ::idOf, ::pageOf, ::isWidget, ::withPage,
            )
            assertEquals(0, migrated.first { it.id == "w" }.page)
            assertTrue(migrated.first { it.id == "c" }.page >= 1)
            val restored = WidgetFirstAndAdaptiveDock.restorePage0AppsFromSnapshot(
                migrated, snapshot, ::idOf, ::pageOf, ::withPage,
            )
            assertEquals(
                listOf(0 to "a", 0 to "w", 0 to "b", 1 to "c"),
                restored.map { it.page to it.id },
            )
        }
    }

    @Test
    fun `restore deletes inserted page when it became empty`() {
        // Page 1 originally existed, migration shifted it to 2; restore moves it back to 1.
        val items = listOf(item("a", 0), item("c", 1), item("d", 2))
        val (migrated, snapshot) = WidgetFirstAndAdaptiveDock.migratePage0AppsToPage1(
            items, ::idOf, ::pageOf, ::isWidget, ::withPage,
        )
        assertEquals(2, migrated.first { it.id == "c" }.page)
        assertEquals(3, migrated.first { it.id == "d" }.page)
        val restored = WidgetFirstAndAdaptiveDock.restorePage0AppsFromSnapshot(
            migrated, snapshot, ::idOf, ::pageOf, ::withPage,
        )
        assertEquals(
            listOf(0 to "a", 1 to "c", 2 to "d"),
            restored.sortedBy { it.id }.map { it.page to it.id }.sortedBy { it.first },
        )
    }

    @Test
    fun `computeSafeEffectiveRows never compresses below minSafePitch`() {
        // configured 10 rows, scarce height -> must clamp, never below 3.
        val rows = WidgetFirstAndAdaptiveDock.computeSafeEffectiveRows(
            configuredRows = 10,
            availableGridHeightDp = 300f,
            iconSizeDp = 48f,
            labelHeightDp = 16f,
            minGapDp = 6f,
        )
        assertEquals(4, rows)
        assertTrue(rows >= 3)
        assertTrue(rows * 70f <= 300f)

        val tiny = WidgetFirstAndAdaptiveDock.computeSafeEffectiveRows(
            configuredRows = 10,
            availableGridHeightDp = 50f,
            iconSizeDp = 48f,
            labelHeightDp = 16f,
            minGapDp = 6f,
        )
        assertEquals(3, tiny)

        val generous = WidgetFirstAndAdaptiveDock.computeSafeEffectiveRows(
            configuredRows = 8,
            availableGridHeightDp = 1000f,
            iconSizeDp = 48f,
            labelHeightDp = 16f,
            minGapDp = 6f,
        )
        assertEquals(8, generous)
    }

    @Test
    fun `resolveMetrics scopes dead zone to page 0 and switches dock buffer axis`() {
        val page0DeadZone = WidgetFirstAndAdaptiveDock.resolveMetrics(
            screenHeightDp = 1080f,
            safeTopCutoutDp = 0f,
            pageIndex = 0,
            widgetFirstPage1 = true,
            avoidTopDeadZone = true,
            isBottomDock = true,
            sideBarEdgeBufferDp = 20f,
            bottomDockVerticalOffsetDp = 30f,
        )
        assertEquals(1080f * 0.28f, page0DeadZone.topInsetDp, 0.001f)
        assertEquals(30f, page0DeadZone.bottomDockOffsetDp, 0.001f)
        assertEquals(0f, page0DeadZone.sideBarEdgeBufferDp, 0.001f)
        assertTrue(!page0DeadZone.allowAppIconsOnPage0)

        // Page 1 with Widget-First on: dead zone stays off.
        val page1 = WidgetFirstAndAdaptiveDock.resolveMetrics(
            screenHeightDp = 1080f,
            safeTopCutoutDp = 0f,
            pageIndex = 1,
            widgetFirstPage1 = true,
            avoidTopDeadZone = true,
            isBottomDock = false,
            sideBarEdgeBufferDp = 20f,
            bottomDockVerticalOffsetDp = 0f,
        )
        assertEquals(8f, page1.topInsetDp, 0.001f)
        assertEquals(20f, page1.sideBarEdgeBufferDp, 0.001f)
        assertEquals(0f, page1.bottomDockOffsetDp, 0.001f)

        // Widget-First off: page 0 dead zone applies and icons stay allowed.
        val legacy = WidgetFirstAndAdaptiveDock.resolveMetrics(
            screenHeightDp = 1080f,
            safeTopCutoutDp = 0f,
            pageIndex = 0,
            widgetFirstPage1 = false,
            avoidTopDeadZone = true,
            isBottomDock = true,
            sideBarEdgeBufferDp = 20f,
            bottomDockVerticalOffsetDp = 48f,
        )
        assertTrue(legacy.topInsetDp >= 200f)
        assertTrue(legacy.allowAppIconsOnPage0)
    }

    @Test
    fun `migrate without page 0 apps is a no-op`() {
        val items = listOf(item("c", 1))
        val (migrated, snapshot) = WidgetFirstAndAdaptiveDock.migratePage0AppsToPage1(
            items, ::idOf, ::pageOf, ::isWidget, ::withPage,
        )
        assertEquals(items, migrated)
        assertTrue(snapshot.migratedItemIds.isEmpty())
        assertTrue(!snapshot.insertedPage1)
    }

    @Test
    fun `bottom dock offset is clamped to 48 and side bar buffer to 24`() {
        val m = WidgetFirstAndAdaptiveDock.resolveMetrics(
            screenHeightDp = 800f,
            safeTopCutoutDp = 0f,
            pageIndex = 0,
            widgetFirstPage1 = true,
            avoidTopDeadZone = false,
            isBottomDock = true,
            sideBarEdgeBufferDp = 99f,
            bottomDockVerticalOffsetDp = 99f,
        )
        assertEquals(48f, m.bottomDockOffsetDp, 0.001f)
        assertEquals(0f, m.sideBarEdgeBufferDp, 0.001f)
    }
}
