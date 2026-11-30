package com.mccal.folio

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DuolioLiquidSlidersTest {

    @Test
    fun `canonical defaults match PRD v025 spec`() {
        val defaults = DuolioLiquidGlassSettings()
        assertEquals(LiquidGlassToneMode.AUTO, defaults.toneMode)
        assertEquals(0.25f, defaults.blurAmount, 0.0001f)
        assertEquals(0.28f, defaults.tintAmount, 0.0001f)
        assertEquals(0.65f, defaults.liquidAmount, 0.0001f)
        assertTrue(defaults.gyroSpecularEnabled)

        val resolved = DuolioPrismalResolver.resolve(
            settings = defaults,
            darkTheme = false,
            reduceMotion = false,
            apiLevel = 34,
            supportsAgslEffects = true,
        )
        assertEquals(6.0f, resolved.blurDp, 0.001f)
        assertEquals(DuolioGlassTier.LIQUID_AGSL, resolved.tier)
        assertTrue(resolved.useLiquidPipeline)
    }

    @Test
    fun `blur and liquid refraction are completely decoupled`() {
        val crispBubbling = DuolioLiquidGlassSettings(
            blurAmount = 0f,
            tintAmount = 0f,
            liquidAmount = 1f,
        )
        val resolved = DuolioPrismalResolver.resolve(
            settings = crispBubbling,
            darkTheme = false,
            reduceMotion = false,
            apiLevel = 34,
            supportsAgslEffects = true,
        )
        assertEquals(0f, resolved.blurDp, 0.0001f)
        assertEquals(1.84f, resolved.refractionStrength, 0.001f)
        assertEquals(0.08f, resolved.chromaticAberration, 0.001f)
        assertTrue(resolved.chromaticAberration <= 0.08f)
        assertTrue(resolved.useLiquidPipeline)

        // The slider is linear: half is half of the full 2x rim.
        val half = DuolioPrismalResolver.resolve(
            settings = DuolioLiquidGlassSettings(liquidAmount = 0.5f),
            darkTheme = false,
            reduceMotion = false,
            apiLevel = 34,
            supportsAgslEffects = true,
        )
        assertEquals(0.92f, half.refractionStrength, 0.001f)

        val maxBlur = DuolioPrismalResolver.resolve(
            settings = DuolioLiquidGlassSettings(blurAmount = 1f, liquidAmount = 0f),
            darkTheme = false,
            reduceMotion = false,
            apiLevel = 34,
            supportsAgslEffects = true,
        )
        assertEquals(24f, maxBlur.blurDp, 0.001f)
        assertEquals(0f, maxBlur.refractionStrength, 0.0001f)
        assertEquals(0f, maxBlur.chromaticAberration, 0.0001f)
        assertFalse(maxBlur.useLiquidPipeline)
    }

    @Test
    fun `light and dark tint colors are pure neutral without blue bias and monotonic`() {
        val lightClear = DuolioPrismalResolver.resolve(
            settings = DuolioLiquidGlassSettings(tintAmount = 0f),
            darkTheme = false,
            reduceMotion = false,
            apiLevel = 34,
        )
        val lightMid = DuolioPrismalResolver.resolve(
            settings = DuolioLiquidGlassSettings(tintAmount = 0.5f),
            darkTheme = false,
            reduceMotion = false,
            apiLevel = 34,
        )
        val lightTinted = DuolioPrismalResolver.resolve(
            settings = DuolioLiquidGlassSettings(tintAmount = 1f),
            darkTheme = false,
            reduceMotion = false,
            apiLevel = 34,
        )
        assertEquals(1f, lightClear.tintColor.red, 0.001f)
        assertEquals(1f, lightClear.tintColor.green, 0.001f)
        assertEquals(1f, lightClear.tintColor.blue, 0.001f)
        assertEquals(0.04f, lightClear.tintColor.alpha, 0.001f)
        assertEquals(0.42f, lightTinted.tintColor.alpha, 0.001f)
        assertTrue(lightClear.tintColor.alpha < lightMid.tintColor.alpha)
        assertTrue(lightMid.tintColor.alpha < lightTinted.tintColor.alpha)

        val darkClear = DuolioPrismalResolver.resolve(
            settings = DuolioLiquidGlassSettings(tintAmount = 0f),
            darkTheme = true,
            reduceMotion = false,
            apiLevel = 34,
        )
        val darkMid = DuolioPrismalResolver.resolve(
            settings = DuolioLiquidGlassSettings(tintAmount = 0.5f),
            darkTheme = true,
            reduceMotion = false,
            apiLevel = 34,
        )
        val darkTinted = DuolioPrismalResolver.resolve(
            settings = DuolioLiquidGlassSettings(tintAmount = 1f),
            darkTheme = true,
            reduceMotion = false,
            apiLevel = 34,
        )
        val expectedDark = Color(0xFF0A0A0D)
        assertEquals(expectedDark.red, darkClear.tintColor.red, 0.005f)
        assertEquals(expectedDark.green, darkClear.tintColor.green, 0.005f)
        assertEquals(expectedDark.blue, darkClear.tintColor.blue, 0.005f)
        assertEquals(0.12f, darkClear.tintColor.alpha, 0.005f)
        assertEquals(0.62f, darkTinted.tintColor.alpha, 0.005f)
        assertTrue(darkClear.tintColor.alpha < darkMid.tintColor.alpha)
        assertTrue(darkMid.tintColor.alpha < darkTinted.tintColor.alpha)
    }

    @Test
    fun `bright wallpaper above 0_75 luminance engages adaptive scrim and ambient shadow`() {
        val bright = DuolioPrismalResolver.resolve(
            settings = DuolioLiquidGlassSettings(tintAmount = 0f),
            darkTheme = false,
            reduceMotion = false,
            wallpaperLuminance = 0.85f,
            apiLevel = 34,
        )
        assertTrue(bright.brightWallpaperScrim.alpha in 0.08f..0.15f)
        assertNotNull(bright.ambientTextShadow)

        val normal = DuolioPrismalResolver.resolve(
            settings = DuolioLiquidGlassSettings(tintAmount = 0f),
            darkTheme = false,
            reduceMotion = false,
            wallpaperLuminance = 0.40f,
            apiLevel = 34,
        )
        assertEquals(0f, normal.brightWallpaperScrim.alpha, 0.0001f)
        assertNull(normal.ambientTextShadow)
    }

    @Test
    fun `sdk tier routing and reduceMotion guard behave safely`() {
        assertEquals(DuolioGlassTier.LIQUID_AGSL, DuolioPrismalResolver.resolveGlassTier(apiLevel = 33, supportsAgslEffects = true))
        assertEquals(DuolioGlassTier.LIQUID_AGSL, DuolioPrismalResolver.resolveGlassTier(apiLevel = 35, supportsAgslEffects = true))
        assertEquals(DuolioGlassTier.RENDER_EFFECT_BLUR, DuolioPrismalResolver.resolveGlassTier(apiLevel = 33, supportsAgslEffects = false))
        assertEquals(DuolioGlassTier.RENDER_EFFECT_BLUR, DuolioPrismalResolver.resolveGlassTier(apiLevel = 32, supportsAgslEffects = false))
        assertEquals(DuolioGlassTier.RENDER_EFFECT_BLUR, DuolioPrismalResolver.resolveGlassTier(apiLevel = 31, supportsAgslEffects = true))
        assertEquals(DuolioGlassTier.TRANSLUCENT_SCRIM, DuolioPrismalResolver.resolveGlassTier(apiLevel = 30, supportsAgslEffects = false))

        val reduced = DuolioPrismalResolver.resolve(
            settings = DuolioLiquidGlassSettings(liquidAmount = 1f),
            darkTheme = false,
            reduceMotion = true,
            apiLevel = 34,
            supportsAgslEffects = true,
        )
        assertEquals(0f, reduced.refractionStrength, 0.0001f)
        assertEquals(0f, reduced.chromaticAberration, 0.0001f)
        assertFalse(reduced.useLiquidPipeline)
    }
}
