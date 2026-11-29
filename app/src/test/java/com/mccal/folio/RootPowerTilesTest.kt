package com.mccal.folio

import android.content.Context
import com.folioplus.fork.controlcenter.RootPowerActions
import com.folioplus.fork.root.RootPrivilegeStatus
import com.folioplus.fork.root.RootSystemBridge
import kotlinx.coroutines.runBlocking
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
class RootPowerTilesTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(SystemBridge.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        SystemBridge.setOff(context, false)
        RootSystemBridge.engine.setStatusForTest(RootPrivilegeStatus.UNCHECKED)
    }

    @Test
    fun `refresh rate cycles cleanly through Auto 60 90 120 and wraps`() {
        val supported = listOf(60, 90, 120)

        // Auto -> 60Hz
        val step1 = RootPowerActions.nextRefreshRateTarget(currentPeakHz = 120f, currentMinHz = 0f, supportedHz = supported)
        assertTrue(step1.isCustomLocked)
        assertEquals("60Hz", step1.badgeLabel)
        assertEquals(60f, step1.minHz, 0.1f)
        assertEquals(60f, step1.peakHz, 0.1f)

        // 60Hz -> 90Hz
        val step2 = RootPowerActions.nextRefreshRateTarget(currentPeakHz = 60f, currentMinHz = 60f, supportedHz = supported)
        assertEquals("90Hz", step2.badgeLabel)

        // 90Hz -> 120Hz
        val step3 = RootPowerActions.nextRefreshRateTarget(currentPeakHz = 90f, currentMinHz = 90f, supportedHz = supported)
        assertEquals("120Hz", step3.badgeLabel)

        // 120Hz -> Auto
        val wrap = RootPowerActions.nextRefreshRateTarget(currentPeakHz = 120f, currentMinHz = 120f, supportedHz = supported)
        assertFalse(wrap.isCustomLocked)
        assertEquals("Auto", wrap.badgeLabel)
        assertEquals(0f, wrap.minHz, 0.1f)
        assertEquals(120f, wrap.peakHz, 0.1f)

        assertEquals(
            "settings put system peak_refresh_rate 90.0 && settings put system min_refresh_rate 90.0",
            RootPowerActions.buildRefreshRateCommand(step2),
        )
    }

    @Test
    fun `extended screen timeout cycles 30s through Never and formats chips accurately`() {
        val steps = listOf(30_000, 60_000, 120_000, 300_000, 600_000, Int.MAX_VALUE)
        assertEquals(30_000, RootPowerActions.nextExtendedTimeoutMs(15_000))
        assertEquals(60_000, RootPowerActions.nextExtendedTimeoutMs(steps[0]))
        assertEquals(120_000, RootPowerActions.nextExtendedTimeoutMs(steps[1]))
        assertEquals(300_000, RootPowerActions.nextExtendedTimeoutMs(steps[2]))
        assertEquals(600_000, RootPowerActions.nextExtendedTimeoutMs(steps[3]))
        assertEquals(Int.MAX_VALUE, RootPowerActions.nextExtendedTimeoutMs(steps[4]))
        assertEquals(30_000, RootPowerActions.nextExtendedTimeoutMs(steps[5]))

        assertEquals("30s", RootPowerActions.formatTimeoutChip(30_000))
        assertEquals("1m", RootPowerActions.formatTimeoutChip(60_000))
        assertEquals("10m", RootPowerActions.formatTimeoutChip(600_000))
        assertEquals("∞", RootPowerActions.formatTimeoutChip(Int.MAX_VALUE))
        assertEquals("settings put system screen_off_timeout ${Int.MAX_VALUE}", RootPowerActions.buildScreenTimeoutCommand(Int.MAX_VALUE))
    }

    @Test
    fun `system bridge off or safe mode blocks root power commands without throwing`() = runBlocking {
        SystemBridge.setOff(context, true)
        assertFalse(RootPowerActions.canUseRootBridge(context))
        val target = RootPowerActions.nextRefreshRateTarget(120f, 0f, listOf(60, 120))
        assertFalse(RootPowerActions.applyRefreshRate(context, target))

        SystemBridge.setOff(context, false)
        assertFalse(RootSystemBridge.engine.canAttemptRoot(context, safeMode = true))
    }
}
