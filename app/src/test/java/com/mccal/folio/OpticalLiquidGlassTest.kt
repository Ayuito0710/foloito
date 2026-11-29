package com.mccal.folio

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.folioplus.fork.glass.GlassEffectKey
import com.folioplus.fork.glass.GlassSurfaceKind
import com.folioplus.fork.glass.LiquidGlassEngine
import com.folioplus.fork.glass.LiquidGlassTone
import com.folioplus.fork.glass.LiquidGlassToneRegistry
import com.folioplus.fork.glass.OpticalGlassCacheHolder
import com.folioplus.fork.glass.OpticalGlassConfig
import com.folioplus.fork.glass.resolveOpticalLiquidGlass
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpticalLiquidGlassTest {

    @Test
    fun resolveOpticalLiquidGlass_calibratesClearAndTintedOpticalLimits() {
        val clearDark = resolveOpticalLiquidGlass(
            tintAmount = 0f,
            outlineStrength = 1f,
            regionLuminance = 0.2f,
            surfaceKind = GlassSurfaceKind.HOME_WIDGET,
        )
        assertTrue("Clear glass blur should stay crystal clear (<= 2.5dp)", clearDark.blurDp <= 2.5f)
        assertTrue("Clear dark tint should stay whisper-thin (<= 0.06)", clearDark.tintAlpha <= 0.06f)
        assertEquals(1.0f, clearDark.refractScale, 1e-4f)
        assertEquals(GlassSurfaceKind.HOME_WIDGET.chromaMultiplier, clearDark.chromaStrength, 1e-4f)

        val clearWhite = resolveOpticalLiquidGlass(
            tintAmount = 0f,
            outlineStrength = 1f,
            regionLuminance = 1.0f,
            surfaceKind = GlassSurfaceKind.HOME_WIDGET,
        )
        assertTrue("Clear on pure white wallpaper keeps safe contrast floor", clearWhite.tintAlpha <= 0.14f)
        assertTrue("Pure white background gets more contrast than dark", clearWhite.tintAlpha > clearDark.tintAlpha)

        val midTinted = resolveOpticalLiquidGlass(
            tintAmount = 0.65f,
            outlineStrength = 1f,
            regionLuminance = 0.5f,
            surfaceKind = GlassSurfaceKind.HOME_WIDGET,
        )
        val fullTinted = resolveOpticalLiquidGlass(
            tintAmount = 1.0f,
            outlineStrength = 1f,
            regionLuminance = 0.5f,
            surfaceKind = GlassSurfaceKind.HOME_WIDGET,
        )
        assertTrue(midTinted.blurDp <= 11.5f)
        assertTrue(fullTinted.blurDp <= 11.5f)
        assertTrue(midTinted.tintAlpha <= 0.38f)
        assertTrue(fullTinted.tintAlpha <= 0.38f)
        assertTrue(midTinted.refractScale >= 0.70f)
        assertTrue(fullTinted.refractScale >= 0.70f)

        val overlayPanel = resolveOpticalLiquidGlass(
            tintAmount = 0.8f,
            outlineStrength = 1f,
            regionLuminance = 0.4f,
            surfaceKind = GlassSurfaceKind.OVERLAY_PANEL,
        )
        assertEquals(0f, GlassSurfaceKind.OVERLAY_PANEL.baseRefractDp, 1e-4f)
        assertEquals(0f, overlayPanel.refractDp, 1e-4f)
        assertEquals(0f, overlayPanel.chromaStrength, 1e-4f)
    }

    @Test
    fun mirrorCoordMath_staysWithinStrictInteriorBoundsAcrossCornersAndExtremeAspectRatios() {
        val sizes = listOf(
            140f to 920f, // Tall narrow Side Bar capsule
            980f to 110f, // Short wide Home search pill
            420f to 420f, // Square widget
        )
        for ((w, h) in sizes) {
            val probes = listOf(
                Offset(-35f, -25f),
                Offset(w + 35f, -20f),
                Offset(-20f, h + 40f),
                Offset(w + 45f, h + 50f),
                Offset(w * 0.5f, h * 0.5f),
            )
            for (probe in probes) {
                val mirrored = LiquidGlassEngine.mirrorCoordMath(probe.x, probe.y, w, h)
                assertTrue("x=${mirrored.x} out of safe bounds for $w", mirrored.x in 1.5f..(w - 1.5f))
                assertTrue("y=${mirrored.y} out of safe bounds for $h", mirrored.y in 1.5f..(h - 1.5f))
            }
        }
    }

    @Test
    fun sdRoundedBoxAndGradMath_matchSignedDistanceAndUnitOutwardNormal() {
        val halfW = 120f
        val halfH = 60f
        val radius = 24f

        val inside = LiquidGlassEngine.sdRoundedBoxMath(0f, 0f, halfW, halfH, radius)
        val topEdge = LiquidGlassEngine.sdRoundedBoxMath(0f, -halfH, halfW, halfH, radius)
        val outside = LiquidGlassEngine.sdRoundedBoxMath(halfW + 15f, 0f, halfW, halfH, radius)

        assertTrue("Center should be negative inside SDF", inside < -50f)
        assertEquals(0f, topEdge, 0.05f)
        assertEquals(15f, outside, 0.05f)

        val topNormal = LiquidGlassEngine.sdRoundedBoxGradMath(0f, -halfH, halfW, halfH, radius)
        assertEquals(1f, hypot(topNormal.x, topNormal.y), 1e-3f)
        assertTrue("Top edge normal points upward (negative Y)", topNormal.y < -0.95f)

        val rightNormal = LiquidGlassEngine.sdRoundedBoxGradMath(halfW, 0f, halfW, halfH, radius)
        assertEquals(1f, hypot(rightNormal.x, rightNormal.y), 1e-3f)
        assertTrue("Right edge normal points outward (+X)", rightNormal.x > 0.95f)
        assertTrue(abs(rightNormal.y) < 0.05f)
    }

    @Test
    fun opticalGlassCacheHolder_reusesEffectAcrossSubBucketChangesAndInvalidatesOnChange() {
        val holder = OpticalGlassCacheHolder(runtimeShader = null)
        val clearParams = resolveOpticalLiquidGlass(0f, 1f, 0.3f, GlassSurfaceKind.HOME_WIDGET)
        val tintedParams = resolveOpticalLiquidGlass(0.8f, 1f, 0.3f, GlassSurfaceKind.HOME_WIDGET)

        val keyA = GlassEffectKey(
            wBucket = (200.1f / 2f).roundToInt(),
            hBucket = (100.1f / 2f).roundToInt(),
            rBucket = 24,
            blurBucket = (clearParams.blurDp * 3f * 4f).roundToInt(),
            tintBucket = (clearParams.tintFactor * 200f).roundToInt(),
            outlineBucket = (clearParams.outlineAlpha * 100f).roundToInt(),
            lumBucket = (0.30f * 64f).roundToInt(),
            lightAngleBucket = (118f / 1.5f).roundToInt(),
        )
        val keyASubBucket = GlassEffectKey(
            wBucket = (200.4f / 2f).roundToInt(),
            hBucket = (100.3f / 2f).roundToInt(),
            rBucket = 24,
            blurBucket = (clearParams.blurDp * 3f * 4f).roundToInt(),
            tintBucket = (clearParams.tintFactor * 200f).roundToInt(),
            outlineBucket = (clearParams.outlineAlpha * 100f).roundToInt(),
            lumBucket = (0.30f * 64f).roundToInt(),
            lightAngleBucket = (118f / 1.5f).roundToInt(),
        )
        assertEquals(keyA, keyASubBucket)

        val first = holder.getOrBuildEffect(
            sizePx = Size(200.1f, 100.1f),
            cornerRadiusPx = 24f,
            density = 3f,
            params = clearParams,
            tintColor = Color.White,
            regionLuminance = 0.30f,
            lightAngleDeg = 118f,
            surfaceKind = GlassSurfaceKind.HOME_WIDGET,
        )
        val second = holder.getOrBuildEffect(
            sizePx = Size(200.4f, 100.3f),
            cornerRadiusPx = 24f,
            density = 3f,
            params = clearParams,
            tintColor = Color.White,
            regionLuminance = 0.30f,
            lightAngleDeg = 118f,
            surfaceKind = GlassSurfaceKind.HOME_WIDGET,
        )
        assertSame("Sub-bucket change must reuse identical RenderEffect", first, second)

        val third = holder.getOrBuildEffect(
            sizePx = Size(200.4f, 100.3f),
            cornerRadiusPx = 24f,
            density = 3f,
            params = tintedParams,
            tintColor = Color.White,
            regionLuminance = 0.30f,
            lightAngleDeg = 118f,
            surfaceKind = GlassSurfaceKind.HOME_WIDGET,
        )
        assertNotEquals("Slider bucket change must rebuild RenderEffect", first, third)
    }

    @Test
    fun fiveSliderOpticalConfig_distinctlyDrivesParamsAndCacheKeysAndFolderAndDarkTone() {
        val base = OpticalGlassConfig.Clear
        val baseParams = resolveOpticalLiquidGlass(base, 1f, 0.35f, GlassSurfaceKind.HOME_WIDGET)

        val blurUp = resolveOpticalLiquidGlass(base.copy(blur = 0.90f), 1f, 0.35f, GlassSurfaceKind.HOME_WIDGET)
        assertTrue("Real Blur slider must raise blurDp", blurUp.blurDp > baseParams.blurDp + 10f)

        val refractUp = resolveOpticalLiquidGlass(base.copy(refraction = 1.0f), 1f, 0.35f, GlassSurfaceKind.HOME_WIDGET)
        val refractOff = resolveOpticalLiquidGlass(base.copy(refraction = 0.0f), 1f, 0.35f, GlassSurfaceKind.HOME_WIDGET)
        assertTrue("Refraction slider must scale refractDp", refractUp.refractDp > refractOff.refractDp + 25f)
        assertEquals(0f, refractOff.domeMag, 1e-4f)

        val sharpUp = resolveOpticalLiquidGlass(base.copy(colorSharpness = 0.95f), 1f, 0.35f, GlassSurfaceKind.HOME_WIDGET)
        val sharpDown = resolveOpticalLiquidGlass(base.copy(colorSharpness = 0.10f), 1f, 0.35f, GlassSurfaceKind.HOME_WIDGET)
        assertTrue(sharpUp.colorSharpness > sharpDown.colorSharpness)

        val glossUp = resolveOpticalLiquidGlass(base.copy(specularGloss = 1.0f), 1f, 0.35f, GlassSurfaceKind.HOME_WIDGET)
        val glossOff = resolveOpticalLiquidGlass(base.copy(specularGloss = 0.0f), 1f, 0.35f, GlassSurfaceKind.HOME_WIDGET)
        assertTrue("Corner Gloss slider must adjust specularGain", glossUp.specularGain > glossOff.specularGain)

        val tinted = resolveOpticalLiquidGlass(OpticalGlassConfig.Tinted, 1f, 0.35f, GlassSurfaceKind.HOME_WIDGET)
        assertTrue("Tinted preset must carry stronger tintAlpha than Clear", tinted.tintAlpha > baseParams.tintAlpha)

        val folderIcon = resolveOpticalLiquidGlass(base, 1f, 0.4f, GlassSurfaceKind.FOLDER_ICON)
        val folderPanel = resolveOpticalLiquidGlass(base, 1f, 0.4f, GlassSurfaceKind.FOLDER_PANEL)
        assertTrue("Folder icon retains edge refraction", folderIcon.refractDp >= 20f)
        assertTrue("Folder panel retains frosted blur floor", folderPanel.blurDp >= 4f)

        val darkPalette = LiquidGlassToneRegistry.resolve(LiquidGlassTone.DARK)
        val lightPalette = LiquidGlassToneRegistry.resolve(LiquidGlassTone.LIGHT)
        assertEquals("Dark mode stub cleanly resolves valid palette", lightPalette, darkPalette)

        val keySharpLow = GlassEffectKey(100, 100, 24, 8, 16, 100, 20, 80, refractBucket = 75, sharpnessBucket = 20, specularBucket = 85)
        val keySharpHigh = keySharpLow.copy(sharpnessBucket = 90)
        assertNotEquals("Color sharpness bucket change must produce a distinct cache key", keySharpLow, keySharpHigh)
    }
}
