package com.mccal.folio

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

enum class PinchCrossing { NONE, IN, OUT }

data class PinchEvaluation(
    val cumulativeZoom: Float,
    val crossing: PinchCrossing,
)

/**
 * Pure-Kotlin pinch threshold logic so JVM tests cover the math directly.
 * Cumulative zoom only ever multiplies deltas; IN wins ties.
 */
fun evaluatePinchDelta(
    cumulativeZoom: Float,
    zoomDelta: Float,
    inThreshold: Float = 0.84f,
    outThreshold: Float = 1.16f,
): PinchEvaluation {
    val next = cumulativeZoom * zoomDelta
    val crossing = when {
        next <= inThreshold -> PinchCrossing.IN
        next >= outThreshold -> PinchCrossing.OUT
        else -> PinchCrossing.NONE
    }
    return PinchEvaluation(next, crossing)
}

/**
 * Fix #14: two-finger pinch observed in PointerEventPass.Initial.
 * pressed < 2 => nothing consumed, single-finger gestures untouched.
 * pressed >= 2 => consumed immediately so Home HorizontalPager cannot drift.
 */
fun Modifier.duolioTwoFingerPinch(
    enabled: Boolean,
    inThreshold: Float = 0.84f,
    outThreshold: Float = 1.16f,
    onPinchIn: () -> Unit = {},
    onPinchOut: () -> Unit = {},
): Modifier = if (!enabled) {
    this
} else {
    pointerInput(inThreshold, outThreshold) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var cumulativeZoom = 1f
            var triggered = false
            do {
                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                val pressed = event.changes.count { it.pressed }
                if (pressed >= 2) {
                    val zoomDelta = event.calculateZoom()
                    event.changes.forEach { if (it.pressed) it.consume() }
                    if (!triggered && zoomDelta != 1f) {
                        val evaluation = evaluatePinchDelta(cumulativeZoom, zoomDelta, inThreshold, outThreshold)
                        cumulativeZoom = evaluation.cumulativeZoom
                        when (evaluation.crossing) {
                            PinchCrossing.IN -> {
                                triggered = true
                                onPinchIn()
                            }
                            PinchCrossing.OUT -> {
                                triggered = true
                                onPinchOut()
                            }
                            PinchCrossing.NONE -> Unit
                        }
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}
