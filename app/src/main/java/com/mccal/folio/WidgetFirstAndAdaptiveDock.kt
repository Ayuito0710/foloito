package com.mccal.folio

import kotlin.math.floor
import kotlin.math.max

data class PageCanvasMetrics(
    val topInsetDp: Float,
    val bottomDockOffsetDp: Float,
    val sideBarEdgeBufferDp: Float,
    val allowAppIconsOnPage0: Boolean,
)

data class WidgetFirstMigrationSnapshot(
    val migratedItemIds: Set<String> = emptySet(),
    val insertedPage1: Boolean = false,
)

object WidgetFirstAndAdaptiveDock {

    fun resolveMetrics(
        screenHeightDp: Float,
        safeTopCutoutDp: Float,
        pageIndex: Int,
        widgetFirstPage1: Boolean,
        avoidTopDeadZone: Boolean,
        isBottomDock: Boolean,
        sideBarEdgeBufferDp: Float,
        bottomDockVerticalOffsetDp: Float,
    ): PageCanvasMetrics {
        // Dead zone stays scoped to Page 0 unless Widget-First is off.
        val applyDeadZoneHere = avoidTopDeadZone && (!widgetFirstPage1 || pageIndex == 0)
        val topInset = if (applyDeadZoneHere) {
            max(safeTopCutoutDp + 24f, screenHeightDp * 0.28f)
        } else {
            safeTopCutoutDp + 8f
        }
        return PageCanvasMetrics(
            topInsetDp = topInset,
            bottomDockOffsetDp = if (isBottomDock) bottomDockVerticalOffsetDp.coerceIn(0f, 48f) else 0f,
            sideBarEdgeBufferDp = if (!isBottomDock) sideBarEdgeBufferDp.coerceIn(0f, 24f) else 0f,
            allowAppIconsOnPage0 = !widgetFirstPage1,
        )
    }

    /** Fix #15: dead zone must never crush 8..10 Home rows into overlapping icons. */
    fun computeSafeEffectiveRows(
        configuredRows: Int,
        availableGridHeightDp: Float,
        iconSizeDp: Float,
        labelHeightDp: Float,
        minGapDp: Float = 6f,
    ): Int {
        val minSafePitch = (iconSizeDp + labelHeightDp + minGapDp).coerceAtLeast(36f)
        val maxFittable = floor(availableGridHeightDp / minSafePitch).toInt().coerceAtLeast(3)
        return configuredRows.coerceAtLeast(3).coerceAtMost(maxFittable)
    }

    /** Lossless ON migration: Page 0 apps move to Page 1, widgets stay. */
    fun <T> migratePage0AppsToPage1(
        items: List<T>,
        idOf: (T) -> String,
        pageOf: (T) -> Int,
        isWidget: (T) -> Boolean,
        withPage: (T, Int) -> T,
    ): Pair<List<T>, WidgetFirstMigrationSnapshot> {
        val page0AppIds = items.filter { pageOf(it) == 0 && !isWidget(it) }.map(idOf).toSet()
        if (page0AppIds.isEmpty()) {
            return items to WidgetFirstMigrationSnapshot()
        }
        val page1AlreadyOccupied = items.any { pageOf(it) == 1 }
        val updated = items.map { item ->
            val p = pageOf(item)
            when {
                p == 0 && !isWidget(item) -> withPage(item, 1)
                page1AlreadyOccupied && p >= 1 -> withPage(item, p + 1)
                else -> item
            }
        }
        return updated to WidgetFirstMigrationSnapshot(
            migratedItemIds = page0AppIds,
            insertedPage1 = page1AlreadyOccupied,
        )
    }

    /** Fix #15: lossless OFF restore with no orphaned blank pages after repeated toggles. */
    fun <T> restorePage0AppsFromSnapshot(
        items: List<T>,
        snapshot: WidgetFirstMigrationSnapshot,
        idOf: (T) -> String,
        pageOf: (T) -> Int,
        withPage: (T, Int) -> T,
    ): List<T> {
        if (snapshot.migratedItemIds.isEmpty()) return items
        val returned = items.map { item ->
            if (idOf(item) in snapshot.migratedItemIds && pageOf(item) == 1) {
                withPage(item, 0)
            } else {
                item
            }
        }
        if (!snapshot.insertedPage1) return returned
        val page1NowEmpty = returned.none { pageOf(it) == 1 }
        return if (page1NowEmpty) {
            returned.map { item ->
                val p = pageOf(item)
                if (p > 1) withPage(item, p - 1) else item
            }
        } else {
            returned
        }
    }
}
