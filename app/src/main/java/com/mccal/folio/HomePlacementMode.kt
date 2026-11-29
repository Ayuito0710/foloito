package com.mccal.folio

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round
import org.json.JSONObject

enum class HomePlacementMode(@StringRes val label: Int, @StringRes val description: Int) {
    /** Default classic integer 4-column grid snapping (100% original behavior preserved!). */
    GRID(R.string.placement_mode_grid, R.string.placement_mode_grid_desc),

    /** Half-grid snapping: icons, folders & widgets snap in 0.5-cell increments (straddling grid lines!). */
    SUBGRID(R.string.placement_mode_subgrid, R.string.placement_mode_subgrid_desc),

    /** Pixel-free canvas: icons, folders & widgets drop anywhere per pixel with optional smart guides! */
    FREEFORM(R.string.placement_mode_freeform, R.string.placement_mode_freeform_desc);

    companion object {
        fun parse(raw: String?): HomePlacementMode = entries.firstOrNull { it.name == raw } ?: GRID
    }
}

/**
 * Half-cell offset applied on top of an item's integer grid cell in SUBGRID mode.
 * Values are quantized to {-0.5f, 0f, +0.5f} (or `{0f, 0.5f}` when decomposed from snapped coords).
 */
@Immutable
data class SubgridOffset(
    val dxCells: Float = 0f,
    val dyCells: Float = 0f,
) {
    val isZero: Boolean get() = abs(dxCells) < 0.01f && abs(dyCells) < 0.01f
}

/**
 * Normalized pixel-free position on a Home page canvas in FREEFORM mode.
 * [xFraction] and [yFraction] are in `[0f..1f]` representing the item's top-left within the
 * available page canvas (`maxX = canvasW - itemW`, `maxY = canvasH - itemH`).
 */
@Immutable
data class FreeformCoord(
    val page: Int,
    val xFraction: Float,
    val yFraction: Float,
    val zOrder: Long = 0L,
)

internal object HomePlacementMath {
    /**
     * Quantizes a raw continuous cell coordinate into 0.5-cell increments (SUBGRID mode),
     * clamped safely inside the page bounds so an item of span `(spanX, spanY)` never clips past edges.
     */
    fun snapToSubgrid(
        rawCol: Float,
        rawRow: Float,
        spanX: Int,
        spanY: Int,
        columns: Int,
        rows: Int,
    ): Pair<Float, Float> {
        val maxCol = (columns - spanX).coerceAtLeast(0).toFloat()
        val maxRow = (rows - spanY).coerceAtLeast(0).toFloat()
        val snappedCol = (round(rawCol * 2f) / 2f).coerceIn(0f, maxCol)
        val snappedRow = (round(rawRow * 2f) / 2f).coerceIn(0f, maxRow)
        return snappedCol to snappedRow
    }

    /**
     * Converts a snapped half-grid coordinate `(snappedCol, snappedRow)` into:
     *  - Integer anchor `(baseCol, baseRow)` for `HomeLayout` slot storage
     *  - Fractional `SubgridOffset(dx, dy)` in `{0f, 0.5f}`
     */
    fun splitSubgrid(snappedCol: Float, snappedRow: Float): Pair<Pair<Int, Int>, SubgridOffset> {
        val baseCol = floor(snappedCol).toInt()
        val baseRow = floor(snappedRow).toInt()
        val dx = (snappedCol - baseCol).let { if (abs(it - 0.5f) < 0.01f) 0.5f else 0f }
        val dy = (snappedRow - baseRow).let { if (abs(it - 0.5f) < 0.01f) 0.5f else 0f }
        return (baseCol to baseRow) to SubgridOffset(dx, dy)
    }

    /**
     * Computes normalized Freeform position `[0f..1f]` from pixel drop coordinate, with optional
     * subtle magnetic snap (within [centerMagnetPx]) to horizontal/vertical page centerlines (`0.5f`).
     */
    fun toFreeformCoord(
        page: Int,
        dropLeftPx: Float,
        dropTopPx: Float,
        itemWidthPx: Float,
        itemHeightPx: Float,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        centerMagnetPx: Float = 0f,
        zOrder: Long = System.currentTimeMillis(),
    ): FreeformCoord {
        val availW = (canvasWidthPx - itemWidthPx).coerceAtLeast(1f)
        val availH = (canvasHeightPx - itemHeightPx).coerceAtLeast(1f)
        var left = dropLeftPx.coerceIn(0f, availW)
        var top = dropTopPx.coerceIn(0f, availH)
        if (centerMagnetPx > 0f) {
            val midX = availW / 2f
            val midY = availH / 2f
            if (abs(left - midX) <= centerMagnetPx) left = midX
            if (abs(top - midY) <= centerMagnetPx) top = midY
        }
        return FreeformCoord(
            page = page,
            xFraction = (left / availW).coerceIn(0f, 1f),
            yFraction = (top / availH).coerceIn(0f, 1f),
            zOrder = zOrder,
        )
    }

    /** Converts a stored [FreeformCoord] back into exact pixel `(x, y)` on any canvas size. */
    fun fromFreeformCoord(
        coord: FreeformCoord,
        itemWidthPx: Float,
        itemHeightPx: Float,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
    ): Pair<Float, Float> {
        val availW = (canvasWidthPx - itemWidthPx).coerceAtLeast(0f)
        val availH = (canvasHeightPx - itemHeightPx).coerceAtLeast(0f)
        return (coord.xFraction.coerceIn(0f, 1f) * availW) to (coord.yFraction.coerceIn(0f, 1f) * availH)
    }

    fun subgridToJson(map: Map<String, SubgridOffset>): JSONObject = JSONObject().apply {
        map.forEach { (id, off) ->
            if (!off.isZero) {
                put(id, JSONObject().put("dx", off.dxCells.toDouble()).put("dy", off.dyCells.toDouble()))
            }
        }
    }

    fun subgridFromJson(obj: JSONObject?): Map<String, SubgridOffset> {
        if (obj == null) return emptyMap()
        return buildMap {
            obj.keys().forEach { id ->
                val item = obj.optJSONObject(id) ?: return@forEach
                val dx = item.optDouble("dx", 0.0).toFloat().coerceIn(-0.5f, 0.5f)
                val dy = item.optDouble("dy", 0.0).toFloat().coerceIn(-0.5f, 0.5f)
                val off = SubgridOffset(dx, dy)
                if (!off.isZero) put(id, off)
            }
        }
    }

    fun freeformToJson(map: Map<String, FreeformCoord>): JSONObject = JSONObject().apply {
        map.forEach { (id, c) ->
            put(
                id,
                JSONObject()
                    .put("p", c.page)
                    .put("x", c.xFraction.toDouble())
                    .put("y", c.yFraction.toDouble())
                    .put("z", c.zOrder),
            )
        }
    }

    fun freeformFromJson(obj: JSONObject?): Map<String, FreeformCoord> {
        if (obj == null) return emptyMap()
        return buildMap {
            obj.keys().forEach { id ->
                val item = obj.optJSONObject(id) ?: return@forEach
                val page = item.optInt("p", 0)
                val x = item.optDouble("x", 0.0).toFloat().coerceIn(0f, 1f)
                val y = item.optDouble("y", 0.0).toFloat().coerceIn(0f, 1f)
                val z = item.optLong("z", 0L)
                put(id, FreeformCoord(page, x, y, z))
            }
        }
    }
}
