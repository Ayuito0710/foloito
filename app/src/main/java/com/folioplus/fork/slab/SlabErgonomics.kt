package com.folioplus.fork.slab

import android.content.Context
import android.graphics.Rect
import androidx.annotation.StringRes
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.Modifier
import androidx.core.content.edit
import com.folioplus.fork.core.ForkFeatureFlags
import com.mccal.folio.ANDROID_MEDIUM_WIDTH_DP
import com.mccal.folio.DEFAULT_COLUMN_GAP
import com.mccal.folio.DockPlacement
import com.mccal.folio.LauncherModel
import com.mccal.folio.LauncherState
import com.mccal.folio.LayoutPreset
import com.mccal.folio.LayoutScreen
import com.mccal.folio.R
import com.mccal.folio.fitsRegularHomeLayout
import com.mccal.folio.presetFor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

/** Quick-switch layout modes exposed cleanly for slab phones without losing docked apps. */
internal enum class SlabLayoutMode(@StringRes val labelRes: Int) {
    SIDE_BAR(R.string.slab_mode_sidebar),
    CLASSIC_BOTTOM_DOCK(R.string.slab_mode_classic),
}

/** Configuration for Slab-Phone Side Bar proportions and edge gesture protection (#7). */
internal data class SlabErgonomicsConfig(
    val enabled: Boolean = true,
    val sideBarEdgeBufferDp: Float = DEFAULT_EDGE_BUFFER_DP,
    val protectBackGestureEdge: Boolean = true,
) {
    fun sanitized(): SlabErgonomicsConfig = copy(
        sideBarEdgeBufferDp = if (sideBarEdgeBufferDp.isFinite()) {
            sideBarEdgeBufferDp.coerceIn(0f, MAX_EDGE_BUFFER_DP)
        } else {
            DEFAULT_EDGE_BUFFER_DP
        },
    )

    companion object {
        const val DEFAULT_EDGE_BUFFER_DP: Float = 0f
        const val MAX_EDGE_BUFFER_DP: Float = 24f
        const val NARROW_SLAB_MAX_WIDTH_DP: Float = 385f
        const val STANDARD_SLAB_MAX_WIDTH_DP: Float = 435f
        const val NARROW_SLAB_RAIL_WIDTH_DP: Float = 58f
        const val STANDARD_SLAB_RAIL_WIDTH_DP: Float = 62f
        const val MIN_SLAB_ASPECT_RATIO: Float = 1.85f
        const val MAX_ANDROID_EDGE_EXCLUSION_DP: Float = 200f
    }
}

/** Pure JVM representation of a gesture exclusion rectangle in pixels. */
internal data class SlabExclusionBand(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val height: Int get() = bottom - top
    val width: Int get() = right - left

    fun toAndroidRect(): Rect = Rect(left, top, right, bottom)
}

/** Pure slab-phone ergonomic geometry, exclusion, and mode-switching helpers (#7). */
internal object SlabErgonomics {
    /**
     * Identifies a standard portrait slab phone (roughly 18.5:9 to 21:9, ~320dp–480dp wide)
     * distinct from unfolded foldables, tablets, and landscape layouts.
     */
    fun isTallSlabPhone(widthDp: Float, heightDp: Float, classScale: Float = 1f): Boolean {
        if (widthDp <= 0f || heightDp <= widthDp) return false
        if (fitsRegularHomeLayout(widthDp, heightDp, classScale)) return false
        return widthDp in 320f..480f && (heightDp / widthDp) >= SlabErgonomicsConfig.MIN_SLAB_ASPECT_RATIO
    }

    /**
     * Refines Side Bar width and column spacing gently on narrow/tall slab phones so labels aren't cramped,
     * only when the user kept Folio's stock defaults (`dockWidth == 68f`, `dockSize == 1f`).
     * User-customized widths or bottom-dock layouts are preserved unchanged.
     */
    fun tunedPreset(
        preset: LayoutPreset,
        windowWidthDp: Float,
        windowHeightDp: Float,
        classScale: Float,
        config: SlabErgonomicsConfig,
    ): LayoutPreset {
        if (!ForkFeatureFlags.SLAB_ERGONOMICS_POLISH || !config.enabled) return preset
        if (!isTallSlabPhone(windowWidthDp, windowHeightDp, classScale)) return preset
        if (preset.dockPlacement == DockPlacement.BOTTOM) return preset

        val defaultDockWidth = LayoutPreset().dockWidth
        val tunedRailWidth = when {
            preset.dockWidth != defaultDockWidth || preset.dockSize != 1f -> preset.dockWidth
            windowWidthDp < SlabErgonomicsConfig.NARROW_SLAB_MAX_WIDTH_DP -> SlabErgonomicsConfig.NARROW_SLAB_RAIL_WIDTH_DP
            windowWidthDp <= SlabErgonomicsConfig.STANDARD_SLAB_MAX_WIDTH_DP -> SlabErgonomicsConfig.STANDARD_SLAB_RAIL_WIDTH_DP
            else -> preset.dockWidth
        }
        val tunedColumnGap = if (
            windowWidthDp < SlabErgonomicsConfig.NARROW_SLAB_MAX_WIDTH_DP &&
            preset.columnGap == DEFAULT_COLUMN_GAP
        ) {
            14f
        } else {
            preset.columnGap
        }
        return preset.copy(dockWidth = tunedRailWidth, columnGap = tunedColumnGap)
    }

    /** Computes extra edge inset for the Side Bar on slab phones to prevent accidental system Back swipes. */
    fun effectiveEdgeGapDp(
        baseGapDp: Float,
        isSlabPhone: Boolean,
        horizontalDock: Boolean,
        config: SlabErgonomicsConfig,
    ): Float {
        val safe = config.sanitized()
        return if (ForkFeatureFlags.SLAB_ERGONOMICS_POLISH && safe.enabled && isSlabPhone && !horizontalDock) {
            baseGapDp + safe.sideBarEdgeBufferDp
        } else {
            baseGapDp
        }
    }

    /**
     * Optimizes Classic iOS Bottom Dock icon spacing on portrait slab widths (360dp–435dp) so 4–6 docked apps
     * stay neatly centered inside the capsule instead of scrolling prematurely over a tiny overflow.
     */
    fun classicBottomDockPitchDp(
        basePitchDp: Float,
        barRoomDp: Float,
        slotCount: Int,
        enablePolish: Boolean,
        minPitchDp: Float = 52f,
    ): Float {
        if (!ForkFeatureFlags.SLAB_ERGONOMICS_POLISH || !enablePolish) return basePitchDp
        if (slotCount !in 4..6 || barRoomDp <= 32f) return basePitchDp
        val needed = basePitchDp * slotCount + 16f
        if (needed <= barRoomDp) return basePitchDp
        val fitted = (barRoomDp - 16f) / slotCount
        return if (fitted >= minPitchDp) fitted else basePitchDp
    }

    /**
     * Calculates a strictly Android-compliant (<= 200dp vertical cap) edge exclusion rectangle centered on the
     * interactive Side Bar dock capsule so Side Bar drags and taps don't lose to OS Back gestures, while
     * leaving screen regions above and below the dock completely free for Back gestures.
     */
    fun computeSideBarExclusionBand(
        boxWidthPx: Int,
        boxHeightPx: Int,
        maxExclusionHeightPx: Int,
        leftHanded: Boolean,
        edgeBandWidthPx: Int,
    ): SlabExclusionBand {
        if (boxWidthPx <= 0 || boxHeightPx <= 0 || maxExclusionHeightPx <= 0 || edgeBandWidthPx <= 0) {
            return SlabExclusionBand(0, 0, 0, 0)
        }
        val cappedHeight = boxHeightPx.coerceIn(1, maxExclusionHeightPx)
        val top = ((boxHeightPx - cappedHeight) / 2).coerceAtLeast(0)
        val bottom = (top + cappedHeight).coerceAtMost(boxHeightPx)
        val bandW = edgeBandWidthPx.coerceIn(1, boxWidthPx)
        return if (leftHanded) {
            SlabExclusionBand(0, top, bandW, bottom)
        } else {
            SlabExclusionBand(boxWidthPx - bandW, top, boxWidthPx, bottom)
        }
    }

    /** Computes current high-level layout mode from saved [LauncherState] without dropping docked items. */
    fun currentLayoutMode(state: LauncherState, screen: LayoutScreen): SlabLayoutMode =
        if (state.presetFor(screen).dockPlacement == DockPlacement.BOTTOM && !state.verticalStatus) {
            SlabLayoutMode.CLASSIC_BOTTOM_DOCK
        } else {
            SlabLayoutMode.SIDE_BAR
        }

    /**
     * Switches cleanly between Side Bar mode and Classic iOS Bottom Dock + Top Dynamic Island mode
     * while preserving every pinned Home & Dock app, widget, and folder untouched.
     */
    fun switchLayoutMode(
        state: LauncherState,
        model: LauncherModel,
        screen: LayoutScreen,
        mode: SlabLayoutMode,
    ) {
        when (mode) {
            SlabLayoutMode.CLASSIC_BOTTOM_DOCK -> {
                model.setFullWidthHome(screen, true)
                if (!state.island) model.setIsland(true)
            }
            SlabLayoutMode.SIDE_BAR -> {
                model.setFullWidthHome(screen, false)
                val restoredPreset = model.state.value.presetFor(screen)
                if (restoredPreset.dockPlacement == DockPlacement.BOTTOM) {
                    model.setPreset(screen, restoredPreset.copy(dockPlacement = DockPlacement.SIDE))
                }
                if (!model.state.value.verticalStatus) {
                    model.setVerticalStatus(true)
                }
            }
        }
    }

    fun isSlabWidth(widthDp: Float, classScale: Float): Boolean =
        widthDp * classScale < ANDROID_MEDIUM_WIDTH_DP
}

/** Persistent SharedPreferences store for Step 1 Slab-Phone Ergonomics preferences. */
internal object SlabErgonomicsStore {
    private const val PREFS = "folio"
    private const val KEY_ENABLED = "fork_slab_polish"
    private const val KEY_EDGE_BUFFER_DP = "fork_slab_edge_buffer_dp"
    private const val KEY_BACK_PROTECT = "fork_slab_back_protect"

    val version = MutableStateFlow(0)

    fun load(context: Context): SlabErgonomicsConfig {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return SlabErgonomicsConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            sideBarEdgeBufferDp = prefs.getFloat(KEY_EDGE_BUFFER_DP, SlabErgonomicsConfig.DEFAULT_EDGE_BUFFER_DP),
            protectBackGestureEdge = prefs.getBoolean(KEY_BACK_PROTECT, true),
        ).sanitized()
    }

    fun save(context: Context, config: SlabErgonomicsConfig) {
        val safe = config.sanitized()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_ENABLED, safe.enabled)
            putFloat(KEY_EDGE_BUFFER_DP, safe.sideBarEdgeBufferDp)
            putBoolean(KEY_BACK_PROTECT, safe.protectBackGestureEdge)
        }
        version.value += 1
    }
}

/**
 * Applies Android's <=200dp Side Bar back-gesture exclusion band so edge swipes stay responsive
 * while protecting the Side Bar dock hitbox on slab phones.
 */
internal fun Modifier.slabSideBarGestureExclusion(
    enabled: Boolean,
    leftHanded: Boolean,
    maxExclusionHeightPx: Int,
    edgeBandWidthPx: Int,
): Modifier {
    if (!enabled || maxExclusionHeightPx <= 0 || edgeBandWidthPx <= 0) return this
    return systemGestureExclusion { coords ->
        val band = SlabErgonomics.computeSideBarExclusionBand(
            boxWidthPx = coords.size.width,
            boxHeightPx = coords.size.height,
            maxExclusionHeightPx = maxExclusionHeightPx,
            leftHanded = leftHanded,
            edgeBandWidthPx = edgeBandWidthPx,
        )
        androidx.compose.ui.geometry.Rect(
            band.left.toFloat(),
            band.top.toFloat(),
            band.right.toFloat(),
            band.bottom.toFloat(),
        )
    }
}
