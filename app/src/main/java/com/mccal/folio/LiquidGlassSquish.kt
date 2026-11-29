package com.mccal.folio

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlinx.coroutines.launch

/**
 * Pure hydrostatic elastic liquid-droplet deformation math (#Step 7 Pillar 2).
 * Conserves apparent droplet volume (`scaleX * scaleY ~= 1f`) on press and overscroll.
 */
internal object LiquidGlassSquishMath {
    fun overscrollScales(
        overscrollPx: Float,
        orientation: Orientation,
        maxStretch: Float = 0.085f,
        resistancePx: Float = 220f,
    ): Pair<Float, Float> {
        val norm = tanh((abs(overscrollPx) / resistancePx).toDouble()).toFloat()
        val primary = 1f + maxStretch * norm
        val cross = (1f / sqrt(primary.toDouble())).toFloat()
        return if (orientation == Orientation.Vertical) cross to primary else primary to cross
    }

    fun pressScales(progress: Float, widthPx: Float, heightPx: Float): Pair<Float, Float> {
        val p = progress.coerceIn(0f, 1.3f)
        val horizontal = widthPx >= heightPx
        val sx = if (horizontal) 1f + 0.048f * p else 1f - 0.052f * p
        val sy = if (horizontal) 1f - 0.062f * p else 1f + 0.038f * p
        return sx to sy
    }
}

@Stable
internal class LiquidGlassSquishState {
    internal val overscrollPx = Animatable(0f)
    internal val pressProgress = Animatable(0f)
    internal var widthPx by mutableFloatStateOf(1f)
    internal var heightPx by mutableFloatStateOf(1f)
}

internal fun Modifier.liquidGlassSquish(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    intensity: Float = 1.0f,
    onScaleUpdate: ((Float, Float) -> Unit)? = null,
): Modifier = composed {
    if (!enabled || LocalReduceMotion.current) return@composed this
    val pressed by interactionSource.collectIsPressedAsState()
    val progress = remember { Animatable(0f) }
    LaunchedEffect(pressed) {
        if (pressed) {
            progress.animateTo(1f, FolioMotion.spring(FolioMotion.SquishPress))
        } else {
            progress.animateTo(0f, FolioMotion.spring(FolioMotion.SquishRebound))
        }
    }
    this.graphicsLayer {
        val (sx, sy) = LiquidGlassSquishMath.pressScales(progress.value * intensity, size.width, size.height)
        scaleX = sx
        scaleY = sy
        onScaleUpdate?.invoke(sx, sy)
    }
}

internal fun Modifier.liquidGlassScrollStretch(
    orientation: Orientation,
    maxStretch: Float = 0.085f,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled || LocalReduceMotion.current) return@composed this
    val scope = rememberCoroutineScope()
    val overscroll = remember { Animatable(0f) }
    val connection = remember(orientation) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val delta = if (orientation == Orientation.Vertical) available.y else available.x
                if (abs(delta) > 0.5f) {
                    val next = (overscroll.value + delta * 0.55f).coerceIn(-360f, 360f)
                    scope.launch { overscroll.snapTo(next) }
                    return if (orientation == Orientation.Vertical) Offset(0f, delta) else Offset(delta, 0f)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (abs(overscroll.value) > 0.5f) {
                    scope.launch {
                        overscroll.animateTo(0f, FolioMotion.spring(FolioMotion.ScrollStretchRebound))
                    }
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (abs(overscroll.value) > 0.5f) {
                    scope.launch {
                        overscroll.animateTo(0f, FolioMotion.spring(FolioMotion.ScrollStretchRebound))
                    }
                }
                return Velocity.Zero
            }
        }
    }
    this
        .nestedScroll(connection)
        .graphicsLayer {
            val v = overscroll.value
            if (abs(v) > 0.25f) {
                val (sx, sy) = LiquidGlassSquishMath.overscrollScales(v, orientation, maxStretch)
                scaleX = sx
                scaleY = sy
                transformOrigin = when {
                    orientation == Orientation.Vertical && v > 0f -> TransformOrigin(0.5f, 0f)
                    orientation == Orientation.Vertical -> TransformOrigin(0.5f, 1f)
                    v > 0f -> TransformOrigin(0f, 0.5f)
                    else -> TransformOrigin(1f, 0.5f)
                }
            }
        }
}
