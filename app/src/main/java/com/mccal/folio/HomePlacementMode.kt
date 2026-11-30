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
    SUBGRID(R.string.placement_mode_subgrid, R.string.placement_mode_subgrid_desc);

    companion object {
        fun parse(raw: String?): HomePlacementMode = entries.firstOrNull { it.name == raw } ?: GRID
    }
}

/**
 * Half-cell offset applied on top of an item's integer grid cell in SUBGRID mode.
 */
@Immutable
data class SubgridOffset(
    val dxCells: Float = 0f,
    val dyCells: Float = 0f,
) {
    val isZero: Boolean get() = abs(dxCells) < 0.01f && abs(dyCells) < 0.01f
}

internal object HomePlacementMath {

    /** Quantizes a raw continuous cell coordinate into 0.5-cell increments, clamped inside the page. */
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

    /** Splits a snapped half-grid coordinate into an integer slot anchor and a 0/0.5-cell offset. */
    fun splitSubgrid(snappedCol: Float, snappedRow: Float): Pair<Pair<Int, Int>, SubgridOffset> {
        val baseCol = floor(snappedCol).toInt()
        val baseRow = floor(snappedRow).toInt()
        val dx = (snappedCol - baseCol).let { if (abs(it - 0.5f) < 0.01f) 0.5f else 0f }
        val dy = (snappedRow - baseRow).let { if (abs(it - 0.5f) < 0.01f) 0.5f else 0f }
        return (baseCol to baseRow) to SubgridOffset(dx, dy)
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
}
