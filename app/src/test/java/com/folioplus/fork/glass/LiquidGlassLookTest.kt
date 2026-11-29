package com.folioplus.fork.glass

import androidx.compose.ui.unit.dp
import com.mccal.folio.FolioColors
import com.mccal.folio.R
import com.mccal.folio.decodeLauncherState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiquidGlassLookTest {

    @Test
    fun resolve_monotonicFillAndEdgeLensingAcrossLevels() {
        val clearDark = LiquidGlassLook.resolve(0.0f, onLight = false, solid = false)
        val balancedDark = LiquidGlassLook.resolve(0.5f, onLight = false, solid = false)
        val denseDark = LiquidGlassLook.resolve(1.0f, onLight = false, solid = false)

        assertTrue(clearDark.baseFillAlpha < balancedDark.baseFillAlpha)
        assertTrue(balancedDark.baseFillAlpha < denseDark.baseFillAlpha)
        assertTrue(clearDark.lensingStrength > balancedDark.lensingStrength)
        assertTrue(balancedDark.lensingStrength > denseDark.lensingStrength)
        assertTrue(clearDark.maxDispPx > denseDark.maxDispPx)
        assertTrue(clearDark.peakSpecularAlpha > denseDark.peakSpecularAlpha)
    }

    @Test
    fun resolve_brightPastelBackdropIncreasesDarkOuterContrastRim() {
        val darkBackdrop = LiquidGlassLook.resolve(0.5f, onLight = false, solid = false)
        val pastelBackdrop = LiquidGlassLook.resolve(0.5f, onLight = true, solid = false)

        assertTrue(pastelBackdrop.darkOuterRimAlpha > darkBackdrop.darkOuterRimAlpha)
        assertTrue(pastelBackdrop.baseFillAlpha > darkBackdrop.baseFillAlpha)
    }

    @Test
    fun resolve_solidModeDisablesLensingAndRaisesSurfaceOpacity() {
        val solidLook = LiquidGlassLook.resolve(0.0f, onLight = false, solid = true, baseTintColor = FolioColors.BlueOnDark)

        assertTrue(solidLook.solid)
        assertTrue(solidLook.baseFillAlpha >= 0.90f)
        assertEquals(0f, solidLook.lensingStrength, 0.0001f)
        assertEquals(0f, solidLook.maxDispPx, 0.0001f)
        assertEquals(0f, solidLook.dispersionPx, 0.0001f)
    }

    @Test
    fun syncAndClamping_staySafeUnderExtremeOrInvalidInputs() {
        val frostClear = LiquidGlassLook.syncedFrostValue(0f)
        val frostBalanced = LiquidGlassLook.syncedFrostValue(0.5f)
        val frostDense = LiquidGlassLook.syncedFrostValue(1.0f)

        assertTrue(frostClear < frostBalanced)
        assertTrue(frostBalanced < frostDense)
        assertEquals(0.5f, LiquidGlassLook.levelFromFrost(frostBalanced), 0.02f)

        val nanLook = LiquidGlassLook.resolve(Float.NaN, onLight = false, solid = false)
        assertEquals(LiquidGlassLook.DEFAULT_LEVEL, nanLook.level, 0.0001f)
        assertEquals(18.dp, LiquidGlassLook.concentricRadiusDp(20.dp, 2.dp))
        assertEquals(0.dp, LiquidGlassLook.concentricRadiusDp(1.dp, 3.dp))
    }

    @Test
    fun readoutLabels_matchClearBalancedAndTintedAnchors() {
        assertEquals(R.string.liquid_glass_ultra_clear, LiquidGlassLook.readoutLabelRes(0.02f))
        assertEquals(R.string.liquid_glass_balanced, LiquidGlassLook.readoutLabelRes(0.50f))
        assertEquals(R.string.liquid_glass_tinted, LiquidGlassLook.readoutLabelRes(0.96f))
        assertEquals(null, LiquidGlassLook.readoutLabelRes(0.32f))
    }

    @Test
    fun launcherStateJson_decodesLiquidGlassLevelWithLegacyDefaultFallback() {
        val explicit = decodeLauncherState("""{"liquidGlassLevel":0.22}""", null)
        val legacy = decodeLauncherState("""{"widgetGlass":0.26}""", null)

        assertEquals(0.22f, explicit.liquidGlassLevel, 0.001f)
        assertEquals(LiquidGlassLook.DEFAULT_LEVEL, legacy.liquidGlassLevel, 0.001f)
    }
}
