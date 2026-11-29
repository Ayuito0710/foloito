package com.folioplus.fork.root

import android.content.Context
import android.media.AudioManager
import com.folioplus.fork.controlcenter.RootPowerConfirmGuard
import com.mccal.folio.AuditEvent
import com.mccal.folio.BackendStatus
import com.mccal.folio.FolioCapability
import com.mccal.folio.PrivilegeTier
import com.mccal.folio.SystemBridge
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RootBridgeCommandTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(SystemBridge.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        SystemBridge.setOff(context, false)
    }

    @Test
    fun `command builder formats root toggles and sanitizes private dns hostnames`() {
        assertEquals("svc wifi enable", RootCommandBuilder.wifiCommand(true))
        assertEquals("svc wifi disable", RootCommandBuilder.wifiCommand(false))
        assertEquals("svc data enable", RootCommandBuilder.mobileDataCommand(true))
        assertEquals("svc nfc enable", RootCommandBuilder.nfcCommand(true))
        assertEquals("cmd uimode night yes", RootCommandBuilder.darkModeCommand(true))
        assertEquals("cmd power set-mode 1", RootCommandBuilder.batterySaverCommand(true))
        assertTrue(RootCommandBuilder.soundModeCommand(AudioManager.RINGER_MODE_VIBRATE).contains("VIBRATE"))
        assertTrue(RootCommandBuilder.wirelessAdbCommand(true).contains("adb_wifi_enabled 1"))
        assertTrue(RootCommandBuilder.lteOnlyCommand(true).contains("11"))
        assertTrue(RootCommandBuilder.lteOnlyCommand(false).contains("26"))
        assertEquals("svc power reboot recovery", RootCommandBuilder.powerCommand(RootPowerAction.RECOVERY))

        assertEquals(PrivateDnsState.OPPORTUNISTIC, RootCommandBuilder.nextPrivateDnsState(PrivateDnsState.OFF))
        assertEquals(PrivateDnsState.HOSTNAME, RootCommandBuilder.nextPrivateDnsState(PrivateDnsState.OPPORTUNISTIC))
        assertEquals(PrivateDnsState.OFF, RootCommandBuilder.nextPrivateDnsState(PrivateDnsState.HOSTNAME))

        assertEquals("dns.cloudflare.com", RootCommandBuilder.sanitizeHostname("  dns.cloudflare.com  "))
        assertEquals(RootCommandBuilder.DEFAULT_PRIVATE_DNS_HOST, RootCommandBuilder.sanitizeHostname("bad host; rm -rf /"))
        assertEquals(RootCommandBuilder.DEFAULT_PRIVATE_DNS_HOST, RootCommandBuilder.sanitizeHostname(""))
        assertEquals(
            "settings put global private_dns_specifier one.one.one.one && settings put global private_dns_mode hostname",
            RootCommandBuilder.privateDnsCommand(PrivateDnsState.HOSTNAME, "one.one.one.one"),
        )
        assertFalse(RootCommandBuilder.screenshotCommand("/sdcard/Pictures/it's.png").contains("'s"))
    }

    @Test
    fun `persistent shell session reuses su process and recovers automatically when session dies`() {
        var openedCount = 0
        var activeSession: FakeSuSession? = null
        val engine = RootBridgeEngine {
            openedCount += 1
            FakeSuSession().also { activeSession = it }
        }

        val first = engine.execRawSync("svc wifi enable")
        val second = engine.execRawSync("svc nfc enable")
        assertTrue(first.success && second.success)
        assertEquals("Reuses persistent session across consecutive commands", 1, openedCount)

        // Simulate shell process death before third command; engine reopens cleanly once.
        activeSession?.alive = false
        val third = engine.execRawSync("cmd uimode night yes")
        assertTrue(third.success)
        assertEquals(2, openedCount)
    }

    @Test
    fun `engine handles refused su, missing binary, and unexpected exit during exec`() {
        val refusedEngine = RootBridgeEngine {
            FakeSuSession(fixedResult = RootExecResult(false, 1, "", "Permission denied"))
        }
        assertEquals(RootPrivilegeStatus.DENIED, refusedEngine.probeSync(context))
        assertFalse(refusedEngine.canAttemptRoot(context, safeMode = false))

        val missingSuEngine = RootBridgeEngine { throw IOException("su not found") }
        val res = missingSuEngine.execRawSync("id")
        assertFalse(res.success)
        assertEquals(RootPrivilegeStatus.UNAVAILABLE, missingSuEngine.probeSync(context))

        var openCount = 0
        val crashThenRecoverEngine = RootBridgeEngine {
            openCount += 1
            if (openCount == 1) {
                object : SuShellSession {
                    override var isAlive = true
                    override fun exec(command: String, timeoutMs: Long): RootExecResult {
                        isAlive = false
                        return RootExecResult(false, 137, "", "broken pipe")
                    }
                    override fun close() { isAlive = false }
                }
            } else {
                FakeSuSession(fixedResult = RootExecResult(true, 0, "uid=0(root)", ""))
            }
        }
        assertEquals(RootPrivilegeStatus.GRANTED, crashThenRecoverEngine.probeSync(context))
        assertEquals(2, openCount)
    }

    @Test
    fun `execute honors SystemBridge off and SafeMode and records audit trail`() = runBlocking {
        val engine = RootBridgeEngine {
            FakeSuSession(fixedResult = RootExecResult(true, 0, "uid=0(root)", ""))
        }
        assertEquals(RootPrivilegeStatus.GRANTED, engine.probeSync(context))

        // 1. System Bridge off -> falls back immediately without invoking su
        SystemBridge.setOff(context, true)
        val offRes = engine.execute(context, "svc wifi disable")
        assertFalse(offRes.success)
        assertEquals(AuditEvent.Outcome.FELL_BACK, SystemBridge.recentCalls().first().outcome)

        // 2. System Bridge on -> executes cleanly via PrivilegeTier.ROOT and audits RAN
        SystemBridge.setOff(context, false)
        val okRes = engine.execute(context, "svc wifi enable")
        assertTrue(okRes.success)
        val latest = SystemBridge.recentCalls().first()
        assertEquals(PrivilegeTier.ROOT, latest.via)
        assertEquals(AuditEvent.Outcome.RAN, latest.outcome)
        assertEquals(FolioCapability.SYSTEM_ACTIONS, latest.capability)

        // 3. Broker integration removes SYSTEM_ACTIONS & SYSTEM_QUICK_SETTINGS_LAYOUT from not-available-yet
        val provider = RootSystemBridgeProvider(context)
        assertEquals(BackendStatus.AVAILABLE, provider.status())
        assertTrue(FolioCapability.SYSTEM_ACTIONS in provider.capabilities)
        assertTrue(FolioCapability.SYSTEM_QUICK_SETTINGS_LAYOUT in provider.capabilities)
    }

    @Test
    fun `power confirm guard executes lock screen immediately and requires 2 taps for destructive actions`() {
        val (pendingLock, runLock) = RootPowerConfirmGuard.onActionTapped(null, RootPowerAction.LOCK_SCREEN)
        assertNull(pendingLock)
        assertTrue(runLock)

        val (pendingReboot1, runReboot1) = RootPowerConfirmGuard.onActionTapped(null, RootPowerAction.REBOOT)
        assertEquals(RootPowerAction.REBOOT, pendingReboot1)
        assertFalse(runReboot1)

        // Tapping a different destructive action switches confirmation target rather than executing immediately
        val (pendingSysUi, runSysUi) = RootPowerConfirmGuard.onActionTapped(pendingReboot1, RootPowerAction.RESTART_SYSTEM_UI)
        assertEquals(RootPowerAction.RESTART_SYSTEM_UI, pendingSysUi)
        assertFalse(runSysUi)

        // Second tap on same pending action confirms execution and clears state
        val (cleared, runSysUi2) = RootPowerConfirmGuard.onActionTapped(pendingSysUi, RootPowerAction.RESTART_SYSTEM_UI)
        assertNull(cleared)
        assertTrue(runSysUi2)
    }

    private class FakeSuSession(
        var alive: Boolean = true,
        private val fixedResult: RootExecResult = RootExecResult(true, 0, "", ""),
    ) : SuShellSession {
        override val isAlive: Boolean get() = alive
        override fun exec(command: String, timeoutMs: Long): RootExecResult = fixedResult
        override fun close() {
            alive = false
        }
    }
}
