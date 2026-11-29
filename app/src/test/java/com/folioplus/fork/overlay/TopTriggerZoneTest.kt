package com.folioplus.fork.overlay

import android.content.Context
import com.mccal.folio.SettingKeys
import com.mccal.folio.ShadePanel
import com.mccal.folio.pullStripActiveForOverApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TopTriggerZoneTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(SettingKeys.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `config sanitizes out-of-range and non-finite inputs safely`() {
        val low = TopTriggerConfig(heightDp = 4f, splitFraction = -0.3f, sideInsetDp = -12f).sanitized()
        assertEquals(TopTriggerConfig.MIN_HEIGHT_DP, low.heightDp, 0.01f)
        assertEquals(0f, low.splitFraction, 0.01f)
        assertEquals(0f, low.sideInsetDp, 0.01f)

        val high = TopTriggerConfig(heightDp = 120f, splitFraction = 1.5f, sideInsetDp = 90f).sanitized()
        assertEquals(TopTriggerConfig.MAX_HEIGHT_DP, high.heightDp, 0.01f)
        assertEquals(1f, high.splitFraction, 0.01f)
        assertEquals(TopTriggerConfig.MAX_SIDE_INSET_DP, high.sideInsetDp, 0.01f)

        val nan = TopTriggerConfig(heightDp = Float.NaN, splitFraction = Float.POSITIVE_INFINITY, sideInsetDp = Float.NaN).sanitized()
        assertEquals(TopTriggerConfig.DEFAULT_HEIGHT_DP, nan.heightDp, 0.01f)
        assertEquals(TopTriggerConfig.DEFAULT_SPLIT_FRACTION, nan.splitFraction, 0.01f)
        assertEquals(TopTriggerConfig.DEFAULT_SIDE_INSET_DP, nan.sideInsetDp, 0.01f)
    }

    @Test
    fun `strip dimensions and centered split coordinate hit testing behave accurately`() {
        val cfg = TopTriggerConfig(heightDp = 40f, splitFraction = 0.30f, sideInsetDp = 20f)
        // density = 3f -> height 120px, inset 60px each side -> 1080 - 120 = 960px wide
        assertEquals(120, TopTriggerZone.stripHeightPx(cfg, 3f))
        assertEquals(960, TopTriggerZone.stripWidthPx(1080, cfg, 3f))

        // Screen width = 1080, 30% boundary = 324px. Strip starts at (1080 - 960)/2 = 60px.
        // downX = 200 -> screenX = 260 (< 324) -> NOTIFICATIONS
        assertEquals(ShadePanel.NOTIFICATIONS, TopTriggerZone.panelForPullX(200f, 960f, 1080f, cfg))
        // downX = 280 -> screenX = 340 (>= 324) -> QUICK_SETTINGS
        assertEquals(ShadePanel.QUICK_SETTINGS, TopTriggerZone.panelForPullX(280f, 960f, 1080f, cfg))

        val allCc = cfg.copy(splitFraction = 0f)
        assertEquals(ShadePanel.QUICK_SETTINGS, TopTriggerZone.panelForPullX(0f, 960f, 1080f, allCc))
        val allNotif = cfg.copy(splitFraction = 1f)
        assertEquals(ShadePanel.NOTIFICATIONS, TopTriggerZone.panelForPullX(959f, 960f, 1080f, allNotif))
        assertEquals(30, TopTriggerZone.leftPercent(0.30f))
        assertEquals(70, TopTriggerZone.rightPercent(0.30f))
    }

    @Test
    fun `trigger store persists config cleanly and increments version`() {
        val beforeVersion = TopTriggerStore.version.value
        val desired = TopTriggerConfig(
            heightDp = 44f,
            splitFraction = 0.65f,
            sideInsetDp = 12f,
            showPreviewGuide = true,
            forceHideStatusBar = true,
            applyOverAppsWithoutPanels = true,
        )
        TopTriggerStore.save(context, desired)

        val loaded = TopTriggerStore.load(context)
        assertEquals(desired, loaded)
        assertEquals(beforeVersion + 1, TopTriggerStore.version.value)
        assertTrue(TopTriggerStore.isTriggerKey(TopTriggerStore.KEY_HEIGHT_DP))
        assertTrue(TopTriggerStore.isTriggerKey(TopTriggerStore.KEY_OVER_APPS_NO_PANELS))
        assertFalse(TopTriggerStore.isTriggerKey("unrelated_key"))
    }

    @Test
    fun `unified root hit test enforces height corner insets and split extremes identically`() {
        val cfg = TopTriggerConfig(heightDp = 40f, splitFraction = 0.35f, sideInsetDp = 24f)
        // density = 3 -> heightPx = 120, insetPx = 72, widthPx = 1080, splitX = 378
        assertEquals(TopTriggerHit.CornerExcluded, TopTriggerZone.evaluateTopTrigger(20f, 30f, 1080f, 3f, cfg))
        assertEquals(TopTriggerHit.CornerExcluded, TopTriggerZone.evaluateTopTrigger(1060f, 30f, 1080f, 3f, cfg))
        assertEquals(TopTriggerHit.BelowStrip, TopTriggerZone.evaluateTopTrigger(540f, 125f, 1080f, 3f, cfg))
        assertEquals(TopTriggerHit.Panel(ShadePanel.NOTIFICATIONS), TopTriggerZone.evaluateTopTrigger(100f, 60f, 1080f, 3f, cfg))
        assertEquals(TopTriggerHit.Panel(ShadePanel.QUICK_SETTINGS), TopTriggerZone.evaluateTopTrigger(400f, 60f, 1080f, 3f, cfg))

        assertEquals(
            TopTriggerHit.Panel(ShadePanel.QUICK_SETTINGS),
            TopTriggerZone.evaluateTopTrigger(90f, 30f, 1080f, 3f, cfg.copy(splitFraction = 0f)),
        )
        assertEquals(
            TopTriggerHit.Panel(ShadePanel.NOTIFICATIONS),
            TopTriggerZone.evaluateTopTrigger(990f, 30f, 1080f, 3f, cfg.copy(splitFraction = 1f)),
        )
    }

    @Test
    fun `custom over apps pull strip activates when opted in without panels unless in front or full screen`() {
        assertFalse(
            pullStripActiveForOverApps(
                pullOn = true,
                overApps = false,
                panelsOn = false,
                customOverAppsWithoutPanels = false,
                safeMode = false,
                folioInFront = false,
                fullScreen = false,
            ),
        )
        assertTrue(
            pullStripActiveForOverApps(
                pullOn = true,
                overApps = false,
                panelsOn = false,
                customOverAppsWithoutPanels = true,
                safeMode = false,
                folioInFront = false,
                fullScreen = false,
            ),
        )
        assertFalse(
            pullStripActiveForOverApps(
                pullOn = true,
                overApps = false,
                panelsOn = false,
                customOverAppsWithoutPanels = true,
                safeMode = false,
                folioInFront = true,
                fullScreen = false,
            ),
        )
        assertFalse(
            pullStripActiveForOverApps(
                pullOn = true,
                overApps = false,
                panelsOn = false,
                customOverAppsWithoutPanels = true,
                safeMode = false,
                folioInFront = false,
                fullScreen = true,
            ),
        )
    }

    @Test
    fun `home status bar enforcer hides when verticalStatus or forceHide is enabled unless finishing or dialog open`() {
        assertFalse(HomeStatusBarEnforcer.shouldHideStatusBar(verticalStatus = false, forceHideAlways = false))
        assertTrue(HomeStatusBarEnforcer.shouldHideStatusBar(verticalStatus = true, forceHideAlways = false))
        assertTrue(HomeStatusBarEnforcer.shouldHideStatusBar(verticalStatus = false, forceHideAlways = true))
        assertFalse(HomeStatusBarEnforcer.shouldHideStatusBar(verticalStatus = true, forceHideAlways = true, isFinishingOrDestroyed = true))
        assertFalse(HomeStatusBarEnforcer.shouldHideStatusBar(verticalStatus = true, forceHideAlways = true, modalDialogOpen = true))
    }
}
