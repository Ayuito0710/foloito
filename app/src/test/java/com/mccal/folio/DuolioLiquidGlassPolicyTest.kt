package com.mccal.folio

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuolioLiquidGlassPolicyTest {

    @Test
    fun `allow-listed glass surfaces match floating chrome only`() {
        val allowed = DuolioGlassSurface.entries.toSet()
        assertEquals(11, allowed.size)
        assertTrue(DuolioGlassSurface.DOCK_CAPSULE in allowed)
        assertTrue(DuolioGlassSurface.OPEN_FOLDER_CARD in allowed)
        assertTrue(DuolioGlassSurface.OPEN_FOLDER_CARD.samplesFullScene)
        assertFalse(DuolioGlassSurface.DOCK_CAPSULE.samplesFullScene)
    }

    @Test
    fun `liquid refraction toggle controls shader displacement height and amount`() {
        val on = DuolioGlassWcagContrast.resolveRefractionPx(DuolioGlassSurface.DOCK_CAPSULE, true, 3f)
        val off = DuolioGlassWcagContrast.resolveRefractionPx(DuolioGlassSurface.DOCK_CAPSULE, false, 3f)

        assertTrue(on.first > 0f && on.second > 0f)
        assertEquals(0f, off.first, 0.0001f)
        assertEquals(0f, off.second, 0.0001f)
    }

    @Test
    fun `duolio liquid glass spring physics match canonical contract`() {
        assertEquals(350f, DuolioGlassMotion.STIFFNESS, 0.001f)
        assertEquals(0.75f, DuolioGlassMotion.DAMPING_RATIO, 0.001f)
        assertEquals(0.97f, DuolioGlassMotion.PRESS_SCALE, 0.001f)
        assertEquals(0.75f to 350f, FolioMotion.DuolioGlass)
    }

    @Test
    fun `open folders always keep crystal clear unblurred home background`() {
        assertTrue(FolderBackdrop.clearBackground)
        assertTrue(FolderBackdrop.scrimAlpha(solid = false) <= 0.12f)
        assertEquals(0f, FolderBackdrop.blurLevel(open = 1f, solid = false), 0.0001f)
        assertEquals(0f, FolderBackdrop.blurLevel(open = 0.5f, solid = true), 0.0001f)
    }

    @Test
    fun `overLight adaptive ink satisfies WCAG AA contrast ratio`() {
        val inkOnLight = DuolioGlassWcagContrast.adaptiveInk(overLight = true, darkGlass = false)
        assertEquals(FolioColors.DuolioDarkInk, inkOnLight)
        val contrast = DuolioGlassWcagContrast.contrastRatio(inkOnLight, Color(0xFFF2F2F2))
        assertTrue("Expected WCAG AA contrast >= 4.5, got $contrast", contrast >= 4.5f)
    }

    @Test
    fun `decodeLauncherState hydrates liquidRefractionEnabled and glassFinish cleanly`() {
        val decoded = decodeLauncherState(
            """{"liquidRefractionEnabled":false,"glassFinish":"FROSTED"}""",
            null,
        )
        assertFalse(decoded.liquidRefractionEnabled)
        assertEquals(DuolioGlassFinish.FROSTED, decoded.glassFinish)
    }
}
