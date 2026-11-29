package com.folioplus.fork.controlcenter

import com.mccal.folio.CcOptions
import com.mccal.folio.CcPage
import com.mccal.folio.CcPageSpec
import com.mccal.folio.CcSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlCenterPagerGestureTest {
    @Test
    fun `forward pager order places Controls first then Media then Connectivity`() {
        val optionsBoth = CcOptions(mediaPage = true, connectivityPage = true)
        val forward = ControlCenterPagerPolicy.buildPages(
            controlsPages = 2,
            options = optionsBoth,
            neededExtraPages = listOf(CcPage.CONNECTIVITY, CcPage.MEDIA),
            overhaulEnabled = true,
        )
        assertEquals(
            listOf(
                CcPageSpec(CcPage.CONTROLS, 0),
                CcPageSpec(CcPage.CONTROLS, 1),
                CcPageSpec(CcPage.MEDIA, 0),
                CcPageSpec(CcPage.CONNECTIVITY, 0),
            ),
            forward,
        )

        val mediaOff = ControlCenterPagerPolicy.buildPages(
            controlsPages = 1,
            options = CcOptions(mediaPage = false, connectivityPage = true),
            neededExtraPages = listOf(CcPage.MEDIA, CcPage.CONNECTIVITY),
            overhaulEnabled = true,
        )
        assertEquals(listOf(CcPageSpec(CcPage.CONTROLS, 0), CcPageSpec(CcPage.CONNECTIVITY, 0)), mediaOff)
    }

    @Test
    fun `downward dismiss policy never triggers on upward swipe and respects threshold or flick`() {
        val threshold = 180f
        val flick = 1200f

        // Upward swipes (negative dy or negative velocity) must switch pages, NEVER trigger downward dismiss
        assertFalse(ControlCenterPagerPolicy.shouldDismissOnDownwardPull(-320f, -2000f, threshold, flick))
        assertFalse(ControlCenterPagerPolicy.shouldDismissOnDownwardPull(0f, -1500f, threshold, flick))
        assertFalse(ControlCenterPagerPolicy.shouldDismissOnDownwardPull(-10f, 1500f, threshold, flick))

        // Gentle downward nudge under both thresholds stays open
        assertFalse(ControlCenterPagerPolicy.shouldDismissOnDownwardPull(90f, 400f, threshold, flick))

        // Deliberate downward drag or flick from top closes cleanly
        assertTrue(ControlCenterPagerPolicy.shouldDismissOnDownwardPull(195f, 100f, threshold, flick))
        assertTrue(ControlCenterPagerPolicy.shouldDismissOnDownwardPull(40f, 1400f, threshold, flick))

        // Upward header pull still uses Folio's upward dismiss contract
        assertTrue(ControlCenterPagerPolicy.shouldDismissOnUpwardPull(-220f, 0f, threshold, flick))
        assertFalse(ControlCenterPagerPolicy.shouldDismissOnUpwardPull(220f, 0f, threshold, flick))
    }

    @Test
    fun `fork wide modules define clean allowed sizes and filter out existing slots`() {
        assertEquals(listOf(2 to 1, 4 to 1), ForkCcModules.allowedSizes(ForkCcModules.TELEMETRY, cols = 4))
        assertEquals(listOf(2 to 2, 4 to 1, 2 to 1), ForkCcModules.allowedSizes(ForkCcModules.VOLUME_SLIDERS, cols = 4))

        val emptyMissing = ForkCcModules.missingExtraModules(emptyList())
        assertEquals(listOf(ForkCcModules.TELEMETRY, ForkCcModules.VOLUME_SLIDERS, ForkCcModules.MEDIA_OUTPUT, ForkCcModules.QUICK_APPS), emptyMissing)

        val partialMissing = ForkCcModules.missingExtraModules(
            listOf(
                CcSlot(id = ForkCcModules.TELEMETRY, col = 0, row = 0, w = 2, h = 1),
                CcSlot(id = ForkCcModules.QUICK_APPS, col = 0, row = 1, w = 2, h = 1),
            ),
        )
        assertEquals(listOf(ForkCcModules.VOLUME_SLIDERS, ForkCcModules.MEDIA_OUTPUT), partialMissing)
    }
}
