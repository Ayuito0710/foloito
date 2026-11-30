package com.mccal.folio

import androidx.compose.ui.geometry.Offset
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Exact Nova-Launcher-style half-grid placement engine (`package com.mccal.folio`).
 * - Whole-grid cell (col, row) with span (colSpan, rowSpan) maps to:
 *     hx = col * 2, hy = row * 2, hw = colSpan * 2, hh = rowSpan * 2
 * - `subgridEnabled == true`: step = 1 (0.5-cell increments) with full 2*colSpan x 2*rowSpan occupancy -> ZERO overlap!
 * - `subgridEnabled == false`: step = 2 (strictly whole-integer cells).
 */
data class HalfGridRect(
    val id: String,
    val hx: Int,
    val hy: Int,
    val hw: Int,
    val hh: Int,
) {
    fun intersects(other: HalfGridRect): Boolean =
        hx < other.hx + other.hw &&
            hx + hw > other.hx &&
            hy < other.hy + other.hh &&
            hy + hh > other.hy
}

object NovaSubgridOccupancy {

    /**
     * Prevents Row-0 / Row-1 icon overlap (`clipboard_2026-11-29_11-06`).
     */
    fun computeSafeTopRowPitchPx(
        hasWidgetInTopTwoRows: Boolean,
        normalRowHeightPx: Float,
        widgetHalfRowPitchPx: Float,
        iconSizePx: Float,
        labelHeightPx: Float,
        extraGapPx: Float,
    ): Float {
        val minSafeAppPitch = iconSizePx + labelHeightPx + extraGapPx
        return if (!hasWidgetInTopTwoRows) {
            max(normalRowHeightPx, minSafeAppPitch)
        } else {
            max(widgetHalfRowPitchPx, minSafeAppPitch)
        }
    }

    /**
     * Resolves the visual center of the lifted dragged icon/widget rather than raw finger Y,
     * fixing upward-shifted drop previews.
     */
    fun resolveDraggedVisualCenter(
        pointerPosition: Offset,
        grabOffsetFromItemCenter: Offset,
        liftOffsetPx: Offset = Offset.Zero,
    ): Offset = pointerPosition - grabOffsetFromItemCenter + liftOffsetPx

    /**
     * Fix #16: Converts dragged visual center `(centerColF, centerRowF)` into top-left grid coordinates
     * so multi-cell widgets (2x2, 4x2) center their drop preview directly underneath the carried widget,
     * while 1x1 icons keep exact zero offset.
     */
    fun centerToTopLeftGridCoords(
        centerColF: Float,
        centerRowF: Float,
        colSpan: Int,
        rowSpan: Int,
    ): Pair<Float, Float> {
        val safeColSpan = colSpan.coerceAtLeast(1)
        val safeRowSpan = rowSpan.coerceAtLeast(1)
        val topLeftColF = centerColF - (safeColSpan - 1) / 2f
        val topLeftRowF = centerRowF - (safeRowSpan - 1) / 2f
        return topLeftColF to topLeftRowF
    }

    fun isPlacementFree(
        candidate: HalfGridRect,
        occupied: List<HalfGridRect>,
        gridCols: Int,
        gridRows: Int,
    ): Boolean {
        val maxHalfCols = gridCols * 2
        val maxHalfRows = gridRows * 2
        if (candidate.hx < 0 || candidate.hy < 0) return false
        if (candidate.hx + candidate.hw > maxHalfCols) return false
        if (candidate.hy + candidate.hh > maxHalfRows) return false
        return occupied.none { existing -> existing.id != candidate.id && existing.intersects(candidate) }
    }

    /**
     * Accepts continuous visual-center coordinates `(centerColF, centerRowF)` for ANY 1x1 icon or
     * multi-cell widget, converts to top-left anchor automatically, and snaps to the nearest valid
     * non-overlapping slot (whole cells when `subgridEnabled == false`, half-cells when `true`).
     */
    fun findNearestValidPlacementFromCenter(
        itemId: String,
        centerColF: Float,
        centerRowF: Float,
        colSpan: Int,
        rowSpan: Int,
        gridCols: Int,
        gridRows: Int,
        subgridEnabled: Boolean,
        occupied: List<HalfGridRect>,
    ): HalfGridRect? {
        val (topLeftColF, topLeftRowF) = centerToTopLeftGridCoords(
            centerColF = centerColF,
            centerRowF = centerRowF,
            colSpan = colSpan,
            rowSpan = rowSpan,
        )
        return findNearestValidPlacement(
            itemId = itemId,
            topLeftColF = topLeftColF,
            topLeftRowF = topLeftRowF,
            colSpan = colSpan,
            rowSpan = rowSpan,
            gridCols = gridCols,
            gridRows = gridRows,
            subgridEnabled = subgridEnabled,
            occupied = occupied,
        )
    }

    fun findNearestValidPlacement(
        itemId: String,
        topLeftColF: Float,
        topLeftRowF: Float,
        colSpan: Int,
        rowSpan: Int,
        gridCols: Int,
        gridRows: Int,
        subgridEnabled: Boolean,
        occupied: List<HalfGridRect>,
    ): HalfGridRect? {
        val step = if (subgridEnabled) 1 else 2
        val hw = colSpan.coerceAtLeast(1) * 2
        val hh = rowSpan.coerceAtLeast(1) * 2
        val maxHx = (gridCols * 2 - hw).coerceAtLeast(0)
        val maxHy = (gridRows * 2 - hh).coerceAtLeast(0)

        val desiredHx = (topLeftColF * 2f).roundToInt()
            .let { if (subgridEnabled) it else (it / 2) * 2 }
            .coerceIn(0, maxHx)
        val desiredHy = (topLeftRowF * 2f).roundToInt()
            .let { if (subgridEnabled) it else (it / 2) * 2 }
            .coerceIn(0, maxHy)

        val direct = HalfGridRect(itemId, desiredHx, desiredHy, hw, hh)
        if (isPlacementFree(direct, occupied, gridCols, gridRows)) return direct

        var best: HalfGridRect? = null
        var bestDistSq = Int.MAX_VALUE
        var hy = 0
        while (hy <= maxHy) {
            var hx = 0
            while (hx <= maxHx) {
                val cand = HalfGridRect(itemId, hx, hy, hw, hh)
                if (isPlacementFree(cand, occupied, gridCols, gridRows)) {
                    val dx = hx - desiredHx
                    val dy = hy - desiredHy
                    val distSq = dx * dx + dy * dy
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq
                        best = cand
                    }
                }
                hx += step
            }
            hy += step
        }
        return best
    }

    /**
     * Lossless reflow when `Subgrid positioning` is toggled OFF.
     * Returns `(settledOnPage, overflowForNextPage)` with ZERO lost icons.
     */
    fun settleHalfGridToWholeGrid(
        items: List<HalfGridRect>,
        gridCols: Int,
        gridRows: Int,
    ): Pair<List<HalfGridRect>, List<HalfGridRect>> {
        val settled = mutableListOf<HalfGridRect>()
        val overflow = mutableListOf<HalfGridRect>()
        val ordered = items.sortedWith(
            compareBy<HalfGridRect> { (it.hx % 2 != 0) || (it.hy % 2 != 0) }
                .thenBy { it.hy }
                .thenBy { it.hx }
        )
        for (item in ordered) {
            val placed = findNearestValidPlacement(
                itemId = item.id,
                topLeftColF = item.hx / 2f,
                topLeftRowF = item.hy / 2f,
                colSpan = (item.hw / 2).coerceAtLeast(1),
                rowSpan = (item.hh / 2).coerceAtLeast(1),
                gridCols = gridCols,
                gridRows = gridRows,
                subgridEnabled = false,
                occupied = settled,
            )
            if (placed != null) settled += placed else overflow += item
        }
        return settled to overflow
    }
}
