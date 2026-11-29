package com.mccal.folio

import androidx.compose.ui.geometry.Offset
import com.folioplus.fork.glass.GlassTiltMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies gyroscope Liquid Glass tilt clamping, smoothing, and fallback invariants. */
class GlassTiltMathTest {
    @Test
    fun `tilt angles remain clamped within 120 plus or minus 22 degrees and survive non finite inputs`() {
        assertEquals(98f, GlassTiltMath.MIN_ANGLE_DEG, 0.001f)
        assertEquals(142f, GlassTiltMath.MAX_ANGLE_DEG, 0.001f)

        val extremeLeft = GlassTiltMath.angleFromGravity(-50f, -50f, 0f)
        val extremeRight = GlassTiltMath.angleFromGravity(50f, 50f, 0f)
        val neutral = GlassTiltMath.angleFromGravity(0f, 0f, 9.81f)

        assertTrue(extremeLeft in GlassTiltMath.MIN_ANGLE_DEG..GlassTiltMath.MAX_ANGLE_DEG)
        assertTrue(extremeRight in GlassTiltMath.MIN_ANGLE_DEG..GlassTiltMath.MAX_ANGLE_DEG)
        assertEquals(GlassTiltMath.DEFAULT_ANGLE_DEG, neutral, 0.01f)
        assertTrue(extremeLeft < neutral && neutral < extremeRight)

        assertEquals(GlassTiltMath.DEFAULT_ANGLE_DEG, GlassTiltMath.angleFromGravity(Float.NaN, 0f, 9.8f), 0.01f)
        assertEquals(GlassTiltMath.DEFAULT_ANGLE_DEG, GlassTiltMath.angleFromRotationVector(Float.POSITIVE_INFINITY, 0f, 0f, 1f), 0.01f)
        assertEquals(GlassTiltMath.DEFAULT_ANGLE_DEG, GlassTiltMath.angleFromRotationVector(0f, 0f, 0f, 0f), 0.01f)

        val tiltedQuat = GlassTiltMath.angleFromRotationVector(0f, 0.25f, 0f, null)
        assertTrue(tiltedQuat in GlassTiltMath.MIN_ANGLE_DEG..GlassTiltMath.MAX_ANGLE_DEG)
    }

    @Test
    fun `low pass step converges monotonically without overshooting or propagating NaN`() {
        var current = GlassTiltMath.DEFAULT_ANGLE_DEG
        val target = GlassTiltMath.MAX_ANGLE_DEG
        repeat(10) {
            val next = GlassTiltMath.lowPassStep(current, target)
            assertTrue(next > current)
            assertTrue(next <= target)
            current = next
        }
        assertEquals(GlassTiltMath.DEFAULT_ANGLE_DEG, GlassTiltMath.lowPassStep(Float.NaN, Float.NaN), 0.01f)
    }

    @Test
    fun `effective angle falls back cleanly to static 120 when disabled or reduce motion is on`() {
        assertEquals(135f, GlassTiltMath.effectiveAngleDeg(135f, settingEnabled = true, reduceMotion = false), 0.001f)
        assertEquals(120f, GlassTiltMath.effectiveAngleDeg(135f, settingEnabled = false, reduceMotion = false), 0.001f)
        assertEquals(120f, GlassTiltMath.effectiveAngleDeg(135f, settingEnabled = true, reduceMotion = true), 0.001f)
        assertEquals(120f, GlassTiltMath.effectiveAngleDeg(Float.NaN, settingEnabled = true, reduceMotion = false), 0.001f)
        assertEquals(GlassTiltMath.MAX_ANGLE_DEG, GlassTiltMath.effectiveAngleDeg(190f, settingEnabled = true, reduceMotion = false), 0.001f)
    }

    @Test
    fun `specular gradient endpoints match corner diagonal at 120 and rotate around center`() {
        val baseline = GlassTiltMath.specularGradientEndpoints(200f, 100f, 120f)
        assertEquals(Offset.Zero, baseline.first)
        assertEquals(Offset(200f, 100f), baseline.second)

        val rotated = GlassTiltMath.specularGradientEndpoints(200f, 100f, 142f)
        assertTrue(rotated.first != Offset.Zero)
        assertEquals(200f, rotated.first.x + rotated.second.x, 0.05f)
        assertEquals(100f, rotated.first.y + rotated.second.y, 0.05f)

        val zeroBox = GlassTiltMath.specularGradientEndpoints(0f, 100f, 130f)
        assertEquals(Offset.Zero to Offset.Zero, zeroBox)
    }
}
