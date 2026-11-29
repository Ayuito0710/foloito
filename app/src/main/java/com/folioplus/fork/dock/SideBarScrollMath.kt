package com.folioplus.fork.dock

import com.mccal.folio.MAX_DOCK_SLOTS
import com.mccal.folio.MIN_DOCK_SLOTS
import com.mccal.folio.SCROLLABLE_DOCK_MAX_SLOTS
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/** Scrollable vertical Side Bar dock capacity while keeping physical capsule locked to 4 slots (#Step 3/4 Track 2). */
internal const val MAX_SCROLLABLE_DOCK_SLOTS = SCROLLABLE_DOCK_MAX_SLOTS
internal const val SAFE_MAX_SCROLLABLE_DOCK_SLOTS = SCROLLABLE_DOCK_MAX_SLOTS
internal const val DOCK_EXTRA_BACKUP_KEY = "dockExtra"

/**
 * Pure JVM geometry, Harborline cosine-bell wave magnification, touch-hit isolation, and backup helpers
 * for the Flush-Edge Continuous-Scroll Side Bar Dock (#Step 3 Pillar 2 / #Step 4 Track 2).
 */
internal object SideBarScrollMath {
    const val HARBOR_WAVE_RADIUS_SLOTS = 1.65f
    const val AUTO_SCROLL_EDGE_DP = 36f
    const val CAPSULE_EDGE_FADE_DP = 10f
    const val DRAG_AUTO_SCROLL_DP_PER_SEC = 320f

    /** Computes leftward/rightward transparent bleed corridor width so Harborline magnification never clips. */
    fun computeBleedWidthDp(dockIconDp: Float, maxMagnifyAmount: Float): Float {
        val safeIcon = if (dockIconDp.isFinite() && dockIconDp > 0f) dockIconDp else 44f
        val safeMag = if (maxMagnifyAmount.isFinite() && maxMagnifyAmount > 0f) maxMagnifyAmount else 0.38f
        return (safeIcon * safeMag + 12f).coerceAtLeast(24f)
    }

    /**
     * Resolves logical dock slot capacity for drops & AppPicker.
     * Baseline behavior (`dockScrollable == false` or bottom bar) stays bit-for-bit aligned with upstream [standardCapacity].
     */
    fun effectiveDockCapacity(
        dockScrollable: Boolean,
        horizontalDock: Boolean,
        standardCapacity: Int,
        overhaulEnabled: Boolean = true,
    ): Int = if (overhaulEnabled && dockScrollable && !horizontalDock) {
        MAX_SCROLLABLE_DOCK_SLOTS
    } else {
        standardCapacity
    }

    /**
     * Locks physical Home Side Bar capsule height to 4 slots when continuous vertical scroll is active,
     * leaving baseline geometry untouched when off or in Classic Bottom Dock mode.
     */
    fun geometrySlotCount(
        shownSlots: Int,
        dockScrollable: Boolean,
        horizontalDock: Boolean,
        overhaulEnabled: Boolean = true,
    ): Int = if (overhaulEnabled && dockScrollable && !horizontalDock) {
        minOf(shownSlots.coerceAtLeast(MIN_DOCK_SLOTS), MIN_DOCK_SLOTS)
    } else {
        shownSlots
    }

    /**
     * Isolates touch hit-testing to the stationary glass capsule column rather than the transparent bleed corridor.
     */
    fun isTouchInsideRailCapsule(
        touchX: Float,
        bleedWidthPx: Float,
        railWidthPx: Float,
        leftHanded: Boolean,
    ): Boolean {
        if (!touchX.isFinite() || bleedWidthPx <= 0f || railWidthPx <= 0f) return true
        return if (leftHanded) {
            touchX <= railWidthPx
        } else {
            touchX >= bleedWidthPx
        }
    }

    /**
     * Scroll-compensated Harborline Cosine Bell magnification factor (`1.0f..1.0f + magnifyAmount`).
     * Compensates pointer Y inside the viewport by live vertical scroll offset so zero drift occurs while scrolling.
     */
    fun computeScrollCompensatedMagnifyScale(
        renderIndex: Int,
        viewportTouchY: Float,
        scrollOffsetPx: Float,
        topPadPx: Float,
        rowHeightPx: Float,
        magnifyAmount: Float,
    ): Float {
        if (viewportTouchY.isNaN() || !viewportTouchY.isFinite() || rowHeightPx <= 0f || magnifyAmount <= 0f) {
            return 1f
        }
        val safeScroll = if (scrollOffsetPx.isFinite()) scrollOffsetPx.coerceAtLeast(0f) else 0f
        val itemCenterContentY = (renderIndex + 0.5f) * rowHeightPx + topPadPx
        val fingerContentY = viewportTouchY + safeScroll
        val distance = abs(itemCenterContentY - fingerContentY)
        val waveRadius = rowHeightPx * HARBOR_WAVE_RADIUS_SLOTS
        val normalized = (distance / waveRadius).coerceIn(0f, 1f)
        val bell = 0.5f * (1f + cos(PI.toFloat() * normalized))
        return 1f + magnifyAmount * bell
    }

    /** Computes active slot index at the current scroll-compensated finger coordinate for scrub haptic feedback. */
    fun slotAtScrollPosition(
        viewportTouchY: Float,
        scrollOffsetPx: Float,
        topPadPx: Float,
        rowHeightPx: Float,
    ): Int {
        if (!viewportTouchY.isFinite() || rowHeightPx <= 0f) return -1
        val safeScroll = if (scrollOffsetPx.isFinite()) scrollOffsetPx.coerceAtLeast(0f) else 0f
        return ((viewportTouchY + safeScroll - topPadPx) / rowHeightPx).toInt()
    }

    /** Computes signed auto-scroll step in pixels when a drag hovers within [edgeZonePx] of top/bottom viewport edges. */
    fun computeEdgeAutoScrollDeltaPx(
        pointerYInViewport: Float,
        viewportHeightPx: Float,
        edgeZonePx: Float,
        maxStepPx: Float,
    ): Float {
        if (!pointerYInViewport.isFinite() || viewportHeightPx <= 0f || edgeZonePx <= 0f) return 0f
        return when {
            pointerYInViewport < edgeZonePx -> {
                val factor = ((edgeZonePx - pointerYInViewport) / edgeZonePx).coerceIn(0f, 1f)
                -maxStepPx * factor
            }
            pointerYInViewport > viewportHeightPx - edgeZonePx -> {
                val factor = ((pointerYInViewport - (viewportHeightPx - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                maxStepPx * factor
            }
            else -> 0f
        }
    }

    /** Splits dock slots beyond [MAX_DOCK_SLOTS] into [DOCK_EXTRA_BACKUP_KEY] while preserving legacy 4..9 schema. */
    fun encodeBackupDockExtra(dock: List<String?>): JSONArray? {
        if (dock.size <= MAX_DOCK_SLOTS) return null
        return JSONArray().apply {
            dock.drop(MAX_DOCK_SLOTS).take(SAFE_MAX_SCROLLABLE_DOCK_SLOTS - MAX_DOCK_SLOTS).forEach {
                put(it ?: JSONObject.NULL)
            }
        }
    }

    fun decodeBackupDockExtra(root: JSONObject): List<String?> {
        val arr = root.optJSONArray(DOCK_EXTRA_BACKUP_KEY) ?: return emptyList()
        val maxExtra = SAFE_MAX_SCROLLABLE_DOCK_SLOTS - MAX_DOCK_SLOTS
        return List(minOf(arr.length(), maxExtra)) { idx ->
            if (arr.isNull(idx)) null else arr.optString(idx).takeIf { it.isNotBlank() }
        }
    }
}

/**
 * Shared live-touch state linking [LauncherScreen]'s bleed-viewport pointer observer to
 * [DockAppColumn]'s zero-recomposition `graphicsLayer` magnification so crossing slots or
 * sliding while scrolled tracks cleanly without consuming clicks or vertical scroll gestures.
 */
@androidx.compose.runtime.Stable
internal class HarborTouchTracker {
    val viewportTouchY = androidx.compose.runtime.mutableFloatStateOf(Float.NaN)
    val active = androidx.compose.runtime.mutableStateOf(false)
}
