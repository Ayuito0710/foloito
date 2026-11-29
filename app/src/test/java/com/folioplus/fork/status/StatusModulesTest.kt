package com.folioplus.fork.status

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mccal.folio.BackendStatus
import com.mccal.folio.CapabilityBroker
import com.mccal.folio.FolioCapability
import com.mccal.folio.PrivilegeTier
import com.mccal.folio.StatusStyle
import com.mccal.folio.SystemBridge
import com.mccal.folio.UnavailableReason
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StatusModulesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SystemBridge.setOff(context, false)
    }

    @Test
    fun statusStyle_defaultsAllSixModulesOffAndRoundTripsJson() {
        val defaults = StatusStyle.fromJson(JSONObject())
        assertFalse(defaults.showSot)
        assertFalse(defaults.showVpnDns)
        assertFalse(defaults.showTwsBattery)
        assertFalse(defaults.showRingerModule)
        assertFalse(defaults.showPrivacyDot)
        assertFalse(defaults.showUnreadCount)
        assertFalse(StatusModulesPolicy.hasAnyModuleEnabled(defaults))

        val enabled = StatusStyle(
            showSot = true,
            showVpnDns = true,
            showTwsBattery = true,
            showRingerModule = true,
            showPrivacyDot = true,
            showUnreadCount = true,
        )
        assertTrue(StatusModulesPolicy.hasAnyModuleEnabled(enabled))
        assertEquals(6, StatusModulesPolicy.enabledModuleCount(enabled))

        val roundTrip = StatusStyle.fromJson(enabled.toJson())
        assertTrue(roundTrip.showSot)
        assertTrue(roundTrip.showVpnDns)
        assertTrue(roundTrip.showTwsBattery)
        assertTrue(roundTrip.showRingerModule)
        assertTrue(roundTrip.showPrivacyDot)
        assertTrue(roundTrip.showUnreadCount)
    }

    @Test
    fun ringerCycle_cyclesFourModesAndGeneratesValidAospCommands() {
        assertEquals(RingerCycleMode.VIBRATE, StatusModulesPolicy.nextRingerMode(RingerCycleMode.NORMAL))
        assertEquals(RingerCycleMode.SILENT, StatusModulesPolicy.nextRingerMode(RingerCycleMode.VIBRATE))
        assertEquals(RingerCycleMode.DND, StatusModulesPolicy.nextRingerMode(RingerCycleMode.SILENT))
        assertEquals(RingerCycleMode.NORMAL, StatusModulesPolicy.nextRingerMode(RingerCycleMode.DND))

        RingerCycleMode.entries.forEach { mode ->
            val cmd = StatusModulesPolicy.rootCommandForRingerCycle(mode)
            assertTrue(cmd.isNotBlank())
            assertTrue(cmd.contains("zen_mode"))
        }
    }

    @Test
    fun sotAccumulator_tracksSessionsPersistsAndAutoResetsAtHighChargeUnplug() {
        val acc = SotAccumulator()
        acc.onScreenOn(1_000L)
        assertEquals(0, acc.currentTotalMinutes(30_000L))
        assertEquals(1, acc.currentTotalMinutes(61_000L))

        acc.onScreenOff(121_000L) // +120s = 2m
        assertEquals(2, acc.currentTotalMinutes(999_000L))

        SotPrefsStore.persist(context, acc)
        val restored = SotAccumulator()
        SotPrefsStore.loadInto(context, restored)
        assertEquals(2, restored.currentTotalMinutes(999_000L))

        // Unplug at 82% must NOT clear SoT.
        assertFalse(restored.onBatteryOrPowerEvent(82, isPlugged = false, wasUnpluggedEvent = true, elapsedNowMs = 1_000_000L))
        assertEquals(2, restored.currentTotalMinutes(1_000_000L))

        // Unplug at >= 95% resets SoT cleanly.
        assertTrue(restored.onBatteryOrPowerEvent(96, isPlugged = false, wasUnpluggedEvent = true, elapsedNowMs = 1_001_000L))
        assertEquals(0, restored.currentTotalMinutes(1_001_000L))
    }

    @Test
    fun policyGuardsAndFormatters_enforceSafeGapsPriorityAndCompactTabularStrings() {
        assertEquals(106f, StatusModulesPolicy.computeMaxCapsuleHeightDp(140f, 20f, 14f), 0.01f)
        assertEquals(StatusModulesPolicy.MIN_STATUS_HEIGHT_DP, StatusModulesPolicy.computeMaxCapsuleHeightDp(50f, 20f, 14f), 0.01f)
        assertEquals(StatusModulesPolicy.MIN_TRAY_HEIGHT_DP, StatusModulesPolicy.computeMaxTrayHeightDp(80f, 90f), 0.01f)

        val dots = StatusModulesPolicy.privacyDotPriority(
            setOf(PrivacySensorKind.GPS, PrivacySensorKind.MIC, PrivacySensorKind.CAMERA),
        )
        assertEquals(listOf(PrivacySensorKind.CAMERA, PrivacySensorKind.MIC), dots)

        assertEquals("<1m", StatusModulesPolicy.formatSotCompact(0, "<1m"))
        assertEquals("42m", StatusModulesPolicy.formatSotCompact(42, "<1m"))
        assertEquals("3h05", StatusModulesPolicy.formatSotCompact(185, "<1m"))

        assertEquals("—", StatusModulesPolicy.formatUnreadCount(12, hasAccess = false, overflowText = "99+", dashText = "—"))
        assertEquals("17", StatusModulesPolicy.formatUnreadCount(17, hasAccess = true, overflowText = "99+", dashText = "—"))
        assertEquals("99+", StatusModulesPolicy.formatUnreadCount(140, hasAccess = true, overflowText = "99+", dashText = "—"))
    }

    @Test
    fun systemBridgeBroker_revivesStatusModulesCapabilityAndObeysKillSwitchAndSafeMode() {
        val broker = SystemBridge.broker(context)
        val capState = broker.state(FolioCapability.SYSTEM_STATUS_MODULES)
        assertTrue(capState.available)
        assertEquals(PrivilegeTier.ROOT, capState.via)
        assertEquals(UnavailableReason.NONE, capState.reason)

        SystemBridge.setOff(context, true)
        val offState = broker.state(FolioCapability.SYSTEM_STATUS_MODULES)
        assertFalse(offState.available)
        assertEquals(UnavailableReason.DISABLED_BY_USER, offState.reason)
        assertEquals(BackendStatus.UNSUPPORTED, StatusModulesProvider(context).status())

        SystemBridge.setOff(context, false)
        assertTrue(broker.state(FolioCapability.SYSTEM_STATUS_MODULES).available)

        val safeBroker = CapabilityBroker(
            providers = { listOf(StatusModulesProvider(context)) },
            safeMode = { true },
        )
        assertEquals(UnavailableReason.SAFE_MODE, safeBroker.state(FolioCapability.SYSTEM_STATUS_MODULES).reason)
    }
}
