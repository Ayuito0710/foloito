package com.mccal.folio

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SquircleAndGyroSpecularTest {

    private val width = 200f
    private val height = 120f

    private fun reflectX(point: SquirclePoint) = SquirclePoint(width - point.x, point.y)
    private fun reflectY(point: SquirclePoint) = SquirclePoint(point.x, height - point.y)

    private fun assertPoint(expected: SquirclePoint, actual: SquirclePoint) {
        assertEquals(expected.x, actual.x, 1e-5f)
        assertEquals(expected.y, actual.y, 1e-5f)
    }

    @Test
    fun `top right control points lie exactly on entry and exit edges`() {
        for (curvature in listOf(0f, 0.25f, 0.55f, 1f)) {
            val params = SquircleGeometry.cornerParams(40f, curvature, width, height)
            val c = SquircleGeometry.controlPoints(width, height, params, SquircleCorner.TOP_RIGHT)
            assertEquals(0f, c.p0.y, 0f)
            assertEquals(0f, c.p1.y, 0f) // P1 strictly on top edge => 0 deg tangent
            assertEquals(width, c.p2.x, 0f) // P2 strictly on right edge => 0 deg tangent
            assertEquals(width, c.p3.x, 0f)
            assertTrue(c.p1.x < width)
            assertTrue(c.p2.y > 0f)
        }
    }

    @Test
    fun `all four corners are exact horizontal and vertical reflections`() {
        val params = SquircleGeometry.cornerParams(40f, 0.55f, width, height)
        val tr = SquircleGeometry.controlPoints(width, height, params, SquircleCorner.TOP_RIGHT)
        val br = SquircleGeometry.controlPoints(width, height, params, SquircleCorner.BOTTOM_RIGHT)
        val bl = SquircleGeometry.controlPoints(width, height, params, SquircleCorner.BOTTOM_LEFT)
        val tl = SquircleGeometry.controlPoints(width, height, params, SquircleCorner.TOP_LEFT)

        assertPoint(reflectY(tr.p0), br.p3)
        assertPoint(reflectY(tr.p1), br.p2)
        assertPoint(reflectY(tr.p2), br.p1)
        assertPoint(reflectY(tr.p3), br.p0)

        assertPoint(reflectX(tr.p0), tl.p3)
        assertPoint(reflectX(tr.p1), tl.p2)
        assertPoint(reflectX(tr.p2), tl.p1)
        assertPoint(reflectX(tr.p3), tl.p0)

        assertPoint(reflectX(reflectY(tr.p0)), bl.p0)
        assertPoint(reflectX(reflectY(tr.p1)), bl.p1)
        assertPoint(reflectX(reflectY(tr.p2)), bl.p2)
        assertPoint(reflectX(reflectY(tr.p3)), bl.p3)
    }

    @Test
    fun `curvature endpoints keep canonical handle ratios`() {
        val flat = SquircleGeometry.cornerParams(40f, 0f, width, height)
        assertEquals(40f, flat.extentP, 1e-5f)
        assertEquals(0.44f, flat.handleInsetK / flat.extentP, 1e-5f)

        val apple = SquircleGeometry.cornerParams(40f, 1f, width, height)
        assertEquals(40f * 1.36f, apple.extentP, 1e-5f)
        assertEquals(0.20f, apple.handleInsetK / apple.extentP, 1e-5f)

        val clampedHigh = SquircleGeometry.cornerParams(40f, 4f, width, height)
        assertEquals(apple, clampedHigh)
        val clampedLow = SquircleGeometry.cornerParams(40f, -4f, width, height)
        assertEquals(flat, clampedLow)
    }

    @Test
    fun `zero and tiny sizes stay safe`() {
        val zero = SquircleGeometry.cornerParams(40f, 0.55f, 0f, 0f)
        assertEquals(0f, zero.extentP, 0f)
        assertEquals(0f, zero.handleInsetK, 0f)

        val tiny = SquircleGeometry.cornerParams(40f, 0.55f, 2f, 2f)
        assertEquals(1f, tiny.extentP, 1e-5f)
        assertEquals(0.44f - 0.24f * 0.55f, tiny.handleInsetK / tiny.extentP, 1e-5f)

        // Shape construction alone never invokes android.graphics.Path on JVM.
        assertNotNull(ContinuousSquircleShape(0.dp, 0.55f))
        assertEquals(4, SquircleGeometry.allCorners(width, height, tiny).size)
    }

    @Test
    fun `third party icon packs stay unclipped by default`() {
        assertNull(DuolioSquircle.iconClipShapeOrNull(48f, 0.55f, true, false))
        assertNotNull(DuolioSquircle.iconClipShapeOrNull(48f, 0.55f, true, true))
        assertNotNull(DuolioSquircle.iconClipShapeOrNull(48f, 0.55f, false, false))
        assertEquals(1f, DuolioSquircle.surfaceShape(28f, 4f).curvature, 1e-5f)
        assertEquals(0f, DuolioSquircle.surfaceShape(28f, -4f).curvature, 1e-5f)
    }

    @Test
    fun `tiltToSpecular low-pass filters into range and wraps angle`() {
        val initial = GyroSpecularVector()
        val first = GyroSpecularMath.tiltToSpecular(initial, 10f, -10f, 0.16f)
        assertTrue(first.tiltX in -1f..1f)
        assertTrue(first.tiltY in -1f..1f)
        assertTrue(first.angleDeg in 0f..360f)
        assertTrue(first.tiltX > initial.tiltX)

        val settled = GyroSpecularMath.tiltToSpecular(first, 10f, -10f, 1f)
        assertEquals(1f, settled.tiltX, 1e-5f)
        assertEquals(-1f, settled.tiltY, 1e-5f)
        assertEquals(315f, settled.angleDeg, 1e-3f)

        val wrapped = GyroSpecularMath.tiltToSpecular(initial, -10f, -10f, 1f)
        assertTrue(wrapped.angleDeg in 0f..360f)
        assertEquals(225f, wrapped.angleDeg, 1e-3f)

        val still = GyroSpecularMath.tiltToSpecular(GyroSpecularVector(0.001f, 0f, 123f), 0f, 0f, 1f)
        assertEquals(123f, still.angleDeg, 1e-3f)
        assertTrue(still.intensity in 0.24f..0.72f)
    }
}
