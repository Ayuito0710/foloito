package com.mccal.folio

import com.folioplus.fork.glass.GlassSurfaceKind
import com.folioplus.fork.glass.LiquidGlassToneMode
import com.folioplus.fork.glass.LiquidGlassToneRegistry
import com.folioplus.fork.glass.LiquidGlassResolvedTone
import com.folioplus.fork.glass.OpticalGlassConfig
import com.folioplus.fork.glass.OpticalLiquidGlassShader
import com.folioplus.fork.glass.resolveOpticalLiquidGlass
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpticalLiquidGlassV2Test {
    @Test
    fun mirrorCoordMath_staysWithinSafeInteriorUnderExtremeRefraction() {
        val w = 360f
        val h = 120f
        val samples = listOf(-250f, -72f, -1.5f, 0f, 1.5f, 180f, 360f, 432f, 999f)
        for (px in samples) {
            for (py in samples) {
                val folded = OpticalLiquidGlassShader.mirrorCoordMath(px, py, w, h)
                assertTrue("x=${folded.x} out of bounds", folded.x >= 1.5f && folded.x <= w - 1.5f)
                assertTrue("y=${folded.y} out of bounds", folded.y >= 1.5f && folded.y <= h - 1.5f)
            }
        }
    }

    @Test
    fun signedDistanceAndGradient_areFiniteAndUnitLength() {
        val halfW = 140f
        val halfH = 44f
        val r = 24f
        val probes = listOf(0f to 0f, 130f to 0f, 0f to 40f, 120f to 26f, -135f to -40f)
        for ((x, y) in probes) {
            val d = OpticalLiquidGlassShader.sdRoundedBoxMath(x, y, halfW, halfH, r)
            val grad = OpticalLiquidGlassShader.sdRoundedBoxGradMath(x, y, halfW, halfH, r)
            assertTrue(d.isFinite())
            assertTrue(grad.x.isFinite() && grad.y.isFinite())
            val norm = hypot(grad.x, grad.y)
            assertEquals(1f, norm, 0.02f)
        }
    }

    @Test
    fun balancedDefaultScalesSmoothlyToExtremeRefraction() {
        val balanced = resolveOpticalLiquidGlass(
            config = OpticalGlassConfig.Clear,
            outlineStrength = 1.0f,
            regionLuminance = 0.4f,
            surfaceKind = GlassSurfaceKind.LARGE_FOLDER,
        )
        val extreme = resolveOpticalLiquidGlass(
            config = OpticalGlassConfig.Extreme.copy(refraction = 1.0f),
            outlineStrength = 1.0f,
            regionLuminance = 0.4f,
            surfaceKind = GlassSurfaceKind.LARGE_FOLDER,
        )
        assertEquals(0.55f, OpticalGlassConfig.Clear.refraction, 0.001f)
        assertEquals(0.14f, OpticalGlassConfig.Clear.blur, 0.001f)
        assertTrue("balanced refract=${balanced.refractDp}", balanced.refractDp in 30f..40f)
        assertEquals(72f, extreme.refractDp, 0.05f)
        assertTrue(extreme.wrapFoldStrength > balanced.wrapFoldStrength)
    }

    @Test
    fun darkModeRegistryAndInterpolationAreSmoothAndDeterministic() {
        assertFalse(LiquidGlassToneRegistry.isDarkActive(LiquidGlassToneMode.LIGHT, systemDark = true))
        assertTrue(LiquidGlassToneRegistry.isDarkActive(LiquidGlassToneMode.DARK, systemDark = false))
        assertFalse(LiquidGlassToneRegistry.isDarkActive(LiquidGlassToneMode.AUTO, systemDark = false))
        assertTrue(LiquidGlassToneRegistry.isDarkActive(LiquidGlassToneMode.AUTO, systemDark = true))

        val mid = LiquidGlassResolvedTone.interpolate(0.5f)
        assertEquals(0.5f, mid.darkModeMix, 0.001f)
        assertTrue(mid.minTintAlpha > LiquidGlassResolvedTone.Light.minTintAlpha)
        assertTrue(mid.minTintAlpha < LiquidGlassResolvedTone.Dark.minTintAlpha)
        assertTrue(mid.contactShadowAlpha > LiquidGlassResolvedTone.Light.contactShadowAlpha)
    }

    @Test
    fun preBlurredBackdropFlagsMatchOverlayVsHomeSurfaces() {
        assertTrue(GlassSurfaceKind.FOLDER_PANEL.requiresPreBlurredBackdrop)
        assertTrue(GlassSurfaceKind.SPOTLIGHT_WINDOW.requiresPreBlurredBackdrop)
        assertTrue(GlassSurfaceKind.SWITCHER_DRAWER.requiresPreBlurredBackdrop)
        assertTrue(GlassSurfaceKind.CONTEXT_MENU.requiresPreBlurredBackdrop)
        assertFalse(GlassSurfaceKind.HOME_PILL.requiresPreBlurredBackdrop)
        assertFalse(GlassSurfaceKind.SIDE_BAR_CAPSULE.requiresPreBlurredBackdrop)
    }
}
