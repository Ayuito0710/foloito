package com.mccal.folio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Deterministic phases of an app icon touch/hold gesture on Home or Dock (#Step 5 §3.1). */
enum class HoldGesturePhase {
    IDLE,
    ANTICIPATION,
    MENU_OPEN,
    DRAG_EDIT,
}

internal enum class AnticipationMoveOutcome {
    CONTINUE,
    YIELD_TO_SWIPE,
    FAST_DRAG,
}

/**
 * Pure, unit-tested gesture timing, slop, and scale constants governing the 3-path
 * Home hold / Context Menu / Edit-Drag state machine.
 */
internal object HoldGestureTransitions {
    const val ANTICIPATION_SCALE = 0.90f
    const val MENU_ICON_SCALE = 1.08f
    const val DRAG_ICON_SCALE = 1.14f

    const val FAST_DRAG_MIN_HOLD_MS = 160L
    const val DEFAULT_MENU_HOLD_MS = 340L
    const val TAP_SUPPRESS_AFTER_RELEASE_MS = 120L

    const val ANTICIPATION_SLOP_DP = 12f
    const val MENU_DRAG_OUT_SLOP_DP = 14f
    const val EDIT_IMMEDIATE_SLOP_DP = 8f

    fun decideAnticipationMove(elapsedMs: Long, movedDp: Float): AnticipationMoveOutcome {
        if (movedDp <= ANTICIPATION_SLOP_DP) return AnticipationMoveOutcome.CONTINUE
        return if (elapsedMs >= FAST_DRAG_MIN_HOLD_MS) {
            AnticipationMoveOutcome.FAST_DRAG
        } else {
            AnticipationMoveOutcome.YIELD_TO_SWIPE
        }
    }

    fun shouldDragOutOfMenu(movedDp: Float): Boolean = movedDp > MENU_DRAG_OUT_SLOP_DP

    fun resolveMenuHoldTimeoutMs(viewConfigLongPressMs: Long): Long =
        if (viewConfigLongPressMs == 400L) DEFAULT_MENU_HOLD_MS else viewConfigLongPressMs.coerceIn(180L, DEFAULT_MENU_HOLD_MS)
}

/**
 * Per-Home hold gesture coordinator read ONLY inside the active icon's `graphicsLayer {}`
 * so Phase 0 press-down anticipation never triggers sibling recompositions.
 */
@Stable
internal class HomeHoldGestureController {
    var activeAppId by mutableStateOf<String?>(null)
        private set
    var phase by mutableStateOf(HoldGesturePhase.IDLE)
        private set
    val anticipationScale = Animatable(1f)
    private var scaleJob: Job? = null
    private var lastSuppressedAppId: String? = null
    private var lastMenuReleaseUptimeMs: Long = Long.MIN_VALUE

    fun beginAnticipation(scope: CoroutineScope, appId: String?, reduceMotion: Boolean) {
        if (appId == null) return
        scaleJob?.cancel()
        activeAppId = appId
        phase = HoldGesturePhase.ANTICIPATION
        scaleJob = scope.launch {
            anticipationScale.snapTo(1f)
            if (reduceMotion) {
                anticipationScale.snapTo(HoldGestureTransitions.ANTICIPATION_SCALE)
            } else {
                anticipationScale.animateTo(
                    HoldGestureTransitions.ANTICIPATION_SCALE,
                    FolioMotion.spring(FolioMotion.HoldAnticipate),
                )
            }
        }
    }

    fun cancelAnticipation(scope: CoroutineScope, reduceMotion: Boolean) {
        val hadActive = phase == HoldGesturePhase.ANTICIPATION
        phase = HoldGesturePhase.IDLE
        if (!hadActive) {
            activeAppId = null
            return
        }
        scaleJob?.cancel()
        scaleJob = scope.launch {
            if (reduceMotion) {
                anticipationScale.snapTo(1f)
            } else {
                anticipationScale.animateTo(1f, FolioMotion.spring(FolioMotion.Quick))
            }
            if (phase == HoldGesturePhase.IDLE) {
                activeAppId = null
            }
        }
    }

    fun enterMenuOpen() {
        scaleJob?.cancel()
        phase = HoldGesturePhase.MENU_OPEN
    }

    fun markMenuReleased(appId: String?, uptimeMs: Long) {
        if (appId != null) {
            lastSuppressedAppId = appId
            lastMenuReleaseUptimeMs = uptimeMs
        }
        phase = HoldGesturePhase.MENU_OPEN
    }

    fun isSuppressingTap(appId: String?, nowUptimeMs: Long): Boolean {
        if (appId == null) return false
        if (phase == HoldGesturePhase.MENU_OPEN || phase == HoldGesturePhase.DRAG_EDIT) return true
        val elapsed = nowUptimeMs - lastMenuReleaseUptimeMs
        return appId == lastSuppressedAppId && elapsed in 0L..HoldGestureTransitions.TAP_SUPPRESS_AFTER_RELEASE_MS
    }

    fun enterDragEdit(scope: CoroutineScope) {
        scaleJob?.cancel()
        phase = HoldGesturePhase.DRAG_EDIT
        activeAppId = null
        scope.launch { anticipationScale.snapTo(1f) }
    }

    fun settleMenuClosed() {
        if (phase == HoldGesturePhase.MENU_OPEN) {
            phase = HoldGesturePhase.IDLE
            activeAppId = null
        }
    }

    /** Called strictly inside Draw/RenderNode `graphicsLayer {}` of an icon tile. */
    fun scaleFor(id: String?): Float =
        if (id != null && id == activeAppId && phase == HoldGesturePhase.ANTICIPATION) {
            anticipationScale.value
        } else {
            1f
        }
}

internal val LocalHoldGesture = staticCompositionLocalOf<HomeHoldGestureController?> { null }
