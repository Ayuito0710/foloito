package com.mccal.folio

import androidx.compose.foundation.gestures.Orientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassSquishTest {
    @Test
    fun zeroOverscrollReturnsIdentityScale() {
        val (sxV, syV) = LiquidGlassSquishMath.overscrollScales(0f, Orientation.Vertical)
        val (sxH, syH) = LiquidGlassSquishMath.overscrollScales(0f, Orientation.Horizontal)
        assertEquals(1f, sxV, 0.0001f)
        assertEquals(1f, syV, 0.0001f)
        assertEquals(1f, sxH, 0.0001f)
        assertEquals(1f, syH, 0.0001f)
    }

    @Test
    fun overscrollConservesVolumeAlongStretchAxis() {
        val (sxV, syV) = LiquidGlassSquishMath.overscrollScales(180f, Orientation.Vertical)
        assertTrue("vertical sy=$syV should elongate", syV > 1.02f)
        assertTrue("vertical sx=$sxV should narrow slightly", sxV < 1.0f)
        assertTrue("volume sx*sy=${sxV * syV} stays bounded", sxV * syV in 0.96f..1.06f)

        val (sxH, syH) = LiquidGlassSquishMath.overscrollScales(-240f, Orientation.Horizontal)
        assertTrue("horizontal sx=$sxH should widen", sxH > 1.02f)
        assertTrue("horizontal sy=$syH should compress", syH < 1.0f)
        assertTrue("volume sx*sy=${sxH * syH} stays bounded", sxH * syH in 0.96f..1.06f)
    }

    @Test
    fun pressScalesDeformHorizontallyOrVerticallyByAspectRatio() {
        val (sxWide, syWide) = LiquidGlassSquishMath.pressScales(1f, widthPx = 220f, heightPx = 56f)
        assertTrue(sxWide > 1.0f && syWide < 1.0f)

        val (sxTall, syTall) = LiquidGlassSquishMath.pressScales(1f, widthPx = 72f, heightPx = 320f)
        assertTrue(syTall > 1.0f && sxTall < 1.0f)
    }

    @Test
    fun step7SpringSpecsRemainValidAndBouncy() {
        val specs = listOf(
            FolioMotion.SquishPress,
            FolioMotion.SquishRebound,
            FolioMotion.ScrollStretchRebound,
            FolioMotion.QuickSwitcherSpring,
            FolioMotion.LaunchpadSwoop,
        )
        for ((damping, stiffness) in specs) {
            assertTrue("damping=$damping should be < 1f for responsive spring", damping in 0.35f..0.95f)
            assertTrue("stiffness=$stiffness must be positive", stiffness >= 120f)
        }
    }
}
