package com.folioplus.fork.status

import android.content.Context
import android.media.AudioManager
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import com.folioplus.fork.core.ForkFeatureFlags
import com.folioplus.fork.root.RootCommandBuilder
import com.folioplus.fork.root.RootSystemBridge
import com.mccal.folio.AuditEvent
import com.mccal.folio.BackendStatus
import com.mccal.folio.CapabilityProvider
import com.mccal.folio.FolioCapability
import com.mccal.folio.PrivilegeTier
import com.mccal.folio.SafeMode
import com.mccal.folio.StatusStyle
import com.mccal.folio.SystemBridge
import java.util.Locale

/** Interactive ringer + DND state machine cycled by tapping the Ringer cell (#Step 3 Pillar 3). */
@Immutable
internal enum class RingerCycleMode {
    NORMAL,
    VIBRATE,
    SILENT,
    DND,
}

/** Active hardware privacy sensors displayed in the Privacy Dot Crown & Status cell. */
@Immutable
internal enum class PrivacySensorKind {
    CAMERA,
    MIC,
    GPS,
}

/** Immutable snapshot of all 6 Status Capsule expansion modules, paused whenever Home is off-screen. */
@Immutable
internal data class StatusModulesSnapshot(
    val sotMinutes: Int = 0,
    val vpnActive: Boolean = false,
    val privateDnsActive: Boolean = false,
    val twsBatteryPercent: Int? = null,
    val twsConnected: Boolean = false,
    val ringerMode: RingerCycleMode = RingerCycleMode.NORMAL,
    val activePrivacySensors: Set<PrivacySensorKind> = emptySet(),
    val unreadCount: Int = 0,
    val notificationAccessGranted: Boolean = false,
)

/** Pure rules & formatters for Dual-Zone Status Capsule + Anti-Collision Height Guard. */
internal object StatusModulesPolicy {
    const val SAFE_RAIL_GAP_DP = 14f
    const val MIN_STATUS_HEIGHT_DP = 72f
    const val MIN_TRAY_HEIGHT_DP = 36f
    const val DIVIDER_PAD_DP = 10f

    fun hasAnyModuleEnabled(style: StatusStyle): Boolean =
        ForkFeatureFlags.SIDEBAR_CONTINUOUS_SCROLL_AND_CAPSULE &&
            (style.showSot ||
                style.showVpnDns ||
                style.showTwsBattery ||
                style.showRingerModule ||
                style.showPrivacyDot ||
                style.showUnreadCount)

    fun enabledModuleCount(style: StatusStyle): Int {
        if (!ForkFeatureFlags.SIDEBAR_CONTINUOUS_SCROLL_AND_CAPSULE) return 0
        var c = 0
        if (style.showSot) c++
        if (style.showVpnDns) c++
        if (style.showTwsBattery) c++
        if (style.showRingerModule) c++
        if (style.showPrivacyDot) c++
        if (style.showUnreadCount) c++
        return c
    }

    /** Cycles Normal -> Vibrate -> Silent -> DND -> Normal cleanly. */
    fun nextRingerMode(current: RingerCycleMode): RingerCycleMode = when (current) {
        RingerCycleMode.NORMAL -> RingerCycleMode.VIBRATE
        RingerCycleMode.VIBRATE -> RingerCycleMode.SILENT
        RingerCycleMode.SILENT -> RingerCycleMode.DND
        RingerCycleMode.DND -> RingerCycleMode.NORMAL
    }

    /** Formats root shell command for setting both Android audio ringer mode and DND zen mode. */
    fun rootCommandForRingerCycle(target: RingerCycleMode): String = when (target) {
        RingerCycleMode.NORMAL ->
            "cmd notification set_dnd off 2>/dev/null; settings put global zen_mode 0; ${RootCommandBuilder.soundModeCommand(AudioManager.RINGER_MODE_NORMAL)}" // english-only
        RingerCycleMode.VIBRATE ->
            "cmd notification set_dnd off 2>/dev/null; settings put global zen_mode 0; ${RootCommandBuilder.soundModeCommand(AudioManager.RINGER_MODE_VIBRATE)}" // english-only
        RingerCycleMode.SILENT ->
            "cmd notification set_dnd off 2>/dev/null; settings put global zen_mode 0; ${RootCommandBuilder.soundModeCommand(AudioManager.RINGER_MODE_SILENT)}" // english-only
        RingerCycleMode.DND ->
            "cmd notification set_dnd priority 2>/dev/null || settings put global zen_mode 1" // english-only
    }

    fun formatSotCompact(totalMinutes: Int, underMinuteText: String): String {
        val safe = totalMinutes.coerceAtLeast(0)
        return when {
            safe == 0 -> underMinuteText
            safe < 60 -> "${safe}m"
            else -> String.format(Locale.US, "%dh%02d", safe / 60, safe % 60)
        }
    }

    fun formatUnreadCount(count: Int, hasAccess: Boolean, overflowText: String, dashText: String): String {
        if (!hasAccess) return dashText
        val safe = count.coerceAtLeast(0)
        return if (safe > 99) overflowText else safe.toString()
    }

    /** Calculates max height budget for the entire Status Capsule to keep >= 14dp gap above the Dock. */
    fun computeMaxCapsuleHeightDp(
        dockTopShownDp: Float,
        statusTopShownDp: Float,
        safeGapDp: Float = SAFE_RAIL_GAP_DP,
    ): Float {
        if (!dockTopShownDp.isFinite() || !statusTopShownDp.isFinite()) return 320f
        return (dockTopShownDp - statusTopShownDp - safeGapDp).coerceAtLeast(MIN_STATUS_HEIGHT_DP)
    }

    /** Calculates Zone B tray scroll ceiling after Zone A's measured height + divider. */
    fun computeMaxTrayHeightDp(
        maxCapsuleHeightDp: Float,
        zoneAHeightDp: Float,
        dividerPadDp: Float = DIVIDER_PAD_DP,
    ): Float {
        val safeMax = if (maxCapsuleHeightDp.isFinite() && maxCapsuleHeightDp > 0f) maxCapsuleHeightDp else 320f
        val safeZoneA = if (zoneAHeightDp.isFinite()) zoneAHeightDp.coerceAtLeast(0f) else 0f
        return (safeMax - safeZoneA - dividerPadDp).coerceAtLeast(MIN_TRAY_HEIGHT_DP)
    }

    /** Orders active privacy sensors by priority (`Camera > Mic > GPS`), returning at most 2 dots. */
    fun privacyDotPriority(sensors: Set<PrivacySensorKind>): List<PrivacySensorKind> {
        if (sensors.isEmpty()) return emptyList()
        return buildList(2) {
            if (PrivacySensorKind.CAMERA in sensors) add(PrivacySensorKind.CAMERA)
            if (PrivacySensorKind.MIC in sensors) add(PrivacySensorKind.MIC)
            if (size < 2 && PrivacySensorKind.GPS in sensors) add(PrivacySensorKind.GPS)
        }
    }
}

/** Persistent, zero-polling Screen-On Time state accumulator with charger unplug >=95% / 100% reset rule. */
internal class SotAccumulator {
    var accumulatedMs: Long = 0L
        private set
    var sessionStartElapsedMs: Long = -1L
        private set
    var isScreenOn: Boolean = false
        private set
    var lastBatteryPercent: Int = -1
        private set

    fun restore(accumulatedMs: Long, sessionStartElapsedMs: Long, isScreenOn: Boolean, lastBatteryPercent: Int) {
        this.accumulatedMs = accumulatedMs.coerceAtLeast(0L)
        this.sessionStartElapsedMs = sessionStartElapsedMs
        this.isScreenOn = isScreenOn
        this.lastBatteryPercent = lastBatteryPercent
    }

    fun onScreenOn(elapsedNowMs: Long) {
        if (!isScreenOn) {
            isScreenOn = true
            sessionStartElapsedMs = elapsedNowMs.coerceAtLeast(0L)
        }
    }

    fun onScreenOff(elapsedNowMs: Long) {
        if (isScreenOn) {
            if (sessionStartElapsedMs >= 0L && elapsedNowMs >= sessionStartElapsedMs) {
                accumulatedMs += (elapsedNowMs - sessionStartElapsedMs)
            }
            isScreenOn = false
            sessionStartElapsedMs = -1L
        }
    }

    /** Resets counter cleanly when full (100% while plugged) or charger unplugged at >= 95%. */
    fun onBatteryOrPowerEvent(levelPercent: Int?, isPlugged: Boolean, wasUnpluggedEvent: Boolean, elapsedNowMs: Long): Boolean {
        val level = levelPercent ?: lastBatteryPercent
        if (levelPercent != null) lastBatteryPercent = levelPercent
        val shouldReset = (level >= 100 && isPlugged) || (wasUnpluggedEvent && level >= 95)
        if (shouldReset) {
            reset(elapsedNowMs)
        }
        return shouldReset
    }

    fun reset(elapsedNowMs: Long) {
        accumulatedMs = 0L
        sessionStartElapsedMs = if (isScreenOn) elapsedNowMs.coerceAtLeast(0L) else -1L
    }

    fun totalElapsedMs(elapsedNowMs: Long): Long {
        val live = if (isScreenOn && sessionStartElapsedMs >= 0L && elapsedNowMs >= sessionStartElapsedMs) {
            elapsedNowMs - sessionStartElapsedMs
        } else {
            0L
        }
        return (accumulatedMs + live).coerceAtLeast(0L)
    }

    fun currentTotalMinutes(elapsedNowMs: Long): Int = (totalElapsedMs(elapsedNowMs) / 60_000L).toInt()
}

internal object SotPrefsStore {
    private const val PREFS = "fork_status_sot"
    private const val KEY_ACCUMULATED_MS = "accumulated_ms"
    private const val KEY_SESSION_START = "session_start"
    private const val KEY_SCREEN_ON = "screen_on"
    private const val KEY_LAST_BATTERY = "last_battery"

    fun loadInto(context: Context, tracker: SotAccumulator) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        tracker.restore(
            accumulatedMs = p.getLong(KEY_ACCUMULATED_MS, 0L),
            sessionStartElapsedMs = p.getLong(KEY_SESSION_START, -1L),
            isScreenOn = p.getBoolean(KEY_SCREEN_ON, false),
            lastBatteryPercent = p.getInt(KEY_LAST_BATTERY, -1),
        )
    }

    fun persist(context: Context, tracker: SotAccumulator) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putLong(KEY_ACCUMULATED_MS, tracker.accumulatedMs)
            putLong(KEY_SESSION_START, tracker.sessionStartElapsedMs)
            putBoolean(KEY_SCREEN_ON, tracker.isScreenOn)
            putInt(KEY_LAST_BATTERY, tracker.lastBatteryPercent)
        }
    }
}

/**
 * Capability provider reviving the final `System Bridge` capability row (`FolioCapability.SYSTEM_STATUS_MODULES`).
 * Moves `Status bar modules` out of "Not available yet", respects user kill switch & Safe Mode, and records sanitized audits.
 */
internal class StatusModulesProvider(
    private val context: Context,
) : CapabilityProvider {
    override val tier: PrivilegeTier = PrivilegeTier.ROOT
    override val capabilities: Set<FolioCapability> = setOf(FolioCapability.SYSTEM_STATUS_MODULES)

    override fun status(): BackendStatus {
        if (!ForkFeatureFlags.SIDEBAR_CONTINUOUS_SCROLL_AND_CAPSULE) return BackendStatus.UNSUPPORTED
        if (SafeMode.active || SystemBridge.isOff(context)) return BackendStatus.UNSUPPORTED
        // Operational via Root System Bridge or standard on-device telemetry providers (Net/Audio/Camera/Listener).
        return BackendStatus.AVAILABLE
    }

    companion object {
        fun recordStatusBridgeAudit(via: PrivilegeTier?, outcome: AuditEvent.Outcome) {
            SystemBridge.recordAudit(AuditEvent(FolioCapability.SYSTEM_STATUS_MODULES, via, outcome))
        }

        fun resolveCurrentTier(context: Context): PrivilegeTier? =
            if (RootSystemBridge.isRootReadyNow(context)) PrivilegeTier.ROOT else PrivilegeTier.STANDARD
    }
}
