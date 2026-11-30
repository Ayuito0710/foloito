package com.mccal.folio

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Live Corner Curvature slider value: 0f circular arc .. 1f deep Apple squircle. */
val LocalCornerCurvature = staticCompositionLocalOf { 0.55f }

data class SquircleCornerParams(val extentP: Float, val handleInsetK: Float)

data class SquirclePoint(val x: Float, val y: Float)

data class SquircleCubic(
    val p0: SquirclePoint,
    val p1: SquirclePoint,
    val p2: SquirclePoint,
    val p3: SquirclePoint,
)

enum class SquircleCorner { TOP_RIGHT, BOTTOM_RIGHT, BOTTOM_LEFT, TOP_LEFT }

/**
 * Pure-Kotlin geometry. No android.graphics.Path here so JVM tests verify exact
 * symmetry and tangent control points without Robolectric.
 */
object SquircleGeometry {

    fun cornerParams(
        baseRadiusPx: Float,
        curvature: Float,
        width: Float,
        height: Float,
    ): SquircleCornerParams {
        val minSide = minOf(width, height).coerceAtLeast(0f)
        val c = curvature.coerceIn(0f, 1f)
        val extentP = (baseRadiusPx.coerceAtLeast(0f) * (1f + 0.36f * c))
            .coerceAtMost(minSide * 0.5f)
        val handleInsetK = extentP * (0.44f - 0.24f * c)
        return SquircleCornerParams(extentP, handleInsetK)
    }

    /** P1 on entry edge, P2 on exit edge: exact 0.00 deg tangent at every join. */
    fun controlPoints(
        width: Float,
        height: Float,
        params: SquircleCornerParams,
        corner: SquircleCorner,
    ): SquircleCubic {
        val p = params.extentP
        val k = params.handleInsetK
        val w = width
        val h = height
        return when (corner) {
            SquircleCorner.TOP_RIGHT -> SquircleCubic(
                SquirclePoint(w - p, 0f), SquirclePoint(w - k, 0f),
                SquirclePoint(w, k), SquirclePoint(w, p),
            )
            SquircleCorner.BOTTOM_RIGHT -> SquircleCubic(
                SquirclePoint(w, h - p), SquirclePoint(w, h - k),
                SquirclePoint(w - k, h), SquirclePoint(w - p, h),
            )
            SquircleCorner.BOTTOM_LEFT -> SquircleCubic(
                SquirclePoint(p, h), SquirclePoint(k, h),
                SquirclePoint(0f, h - k), SquirclePoint(0f, h - p),
            )
            SquircleCorner.TOP_LEFT -> SquircleCubic(
                SquirclePoint(0f, p), SquirclePoint(0f, k),
                SquirclePoint(k, 0f), SquirclePoint(p, 0f),
            )
        }
    }

    fun allCorners(
        width: Float,
        height: Float,
        params: SquircleCornerParams,
    ): List<SquircleCubic> = SquircleCorner.entries.map { controlPoints(width, height, params, it) }
}

/**
 * Fix #4: symmetric C1 tangent-continuous squircle. All four corners are exact
 * reflections; no pinwheel skew, no tangent kink.
 */
data class ContinuousSquircleShape(
    val cornerRadius: Dp,
    val curvature: Float = 0.55f,
) : Shape {

    internal fun computeCornerParams(size: Size, density: Density): SquircleCornerParams =
        SquircleGeometry.cornerParams(
            baseRadiusPx = with(density) { cornerRadius.toPx() },
            curvature = curvature,
            width = size.width,
            height = size.height,
        )

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Generic(Path())
        }
        val w = size.width
        val h = size.height
        val params = computeCornerParams(size, density)
        val path = Path().apply {
            moveTo(params.extentP, 0f)
            lineTo(w - params.extentP, 0f)
            val tr = SquircleGeometry.controlPoints(w, h, params, SquircleCorner.TOP_RIGHT)
            cubicTo(tr.p1.x, tr.p1.y, tr.p2.x, tr.p2.y, tr.p3.x, tr.p3.y)

            lineTo(w, h - params.extentP)
            val br = SquircleGeometry.controlPoints(w, h, params, SquircleCorner.BOTTOM_RIGHT)
            cubicTo(br.p1.x, br.p1.y, br.p2.x, br.p2.y, br.p3.x, br.p3.y)

            lineTo(params.extentP, h)
            val bl = SquircleGeometry.controlPoints(w, h, params, SquircleCorner.BOTTOM_LEFT)
            cubicTo(bl.p1.x, bl.p1.y, bl.p2.x, bl.p2.y, bl.p3.x, bl.p3.y)

            lineTo(0f, params.extentP)
            val tl = SquircleGeometry.controlPoints(w, h, params, SquircleCorner.TOP_LEFT)
            cubicTo(tl.p1.x, tl.p1.y, tl.p2.x, tl.p2.y, tl.p3.x, tl.p3.y)
            close()
        }
        return Outline.Generic(path)
    }
}

object DuolioSquircle {
    fun surfaceShape(baseRadiusDp: Float, curvature: Float): ContinuousSquircleShape =
        ContinuousSquircleShape(
            cornerRadius = baseRadiusDp.dp,
            curvature = curvature.coerceIn(0f, 1f),
        )

    /** Fix #17: 3rd-party Clear icon packs stay unclipped unless explicitly opted in. */
    fun iconClipShapeOrNull(
        iconSizeDp: Float,
        curvature: Float,
        isThirdPartyIconPack: Boolean,
        clipIconPackShapes: Boolean,
    ): ContinuousSquircleShape? {
        if (isThirdPartyIconPack && !clipIconPackShapes) return null
        val t = curvature.coerceIn(0f, 1f)
        val radiusDp = iconSizeDp * (0.20f + t * 0.14f)
        return ContinuousSquircleShape(cornerRadius = radiusDp.dp, curvature = t)
    }
}
