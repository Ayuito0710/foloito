package com.folioplus.fork.controlcenter

import android.content.Context
import android.hardware.display.DisplayManager
import android.provider.Settings
import com.folioplus.fork.core.ForkFeatureFlags
import com.folioplus.fork.root.RootPrivilegeStatus
import com.folioplus.fork.root.RootSystemBridge
import com.mccal.folio.AuditEvent
import com.mccal.folio.FolioCapability
import com.mccal.folio.PrivilegeTier
import com.mccal.folio.SafeMode
import com.mccal.folio.SystemBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class RefreshRateTarget(
    val minHz: Float,
    val peakHz: Float,
    val badgeLabel: String,
    val isCustomLocked: Boolean,
)

internal data class RefreshRateState(
    val supportedHz: List<Int>,
    val currentHz: Int,
    val peakHz: Float,
    val minHz: Float,
    val badgeLabel: String,
    val isCustomLocked: Boolean,
)

/**
 * Isolated helper for Rooted AOSP Control Center system tiles (#Track C):
 * - Refresh Rate cycling (`Auto`, `60Hz`, `90Hz`, `120Hz`)
 * - Screen Timeout cycling (`30s`, `1m`, `2m`, `5m`, `10m`, `Never`) via `WRITE_SETTINGS` or `SystemBridge` root
 * Strict command allowlists, `3000ms` timeout, `Dispatchers.IO`, and zero main-thread blocking.
 */
internal object RootPowerActions {
    private const val EXEC_TIMEOUT_MS = 3_000L

    val EXTENDED_TIMEOUT_STEPS_MS = listOf(
        30_000,
        60_000,
        120_000,
        300_000,
        600_000,
        Int.MAX_VALUE,
    )

    fun distinctSupportedHz(rawRates: List<Float>): List<Int> {
        val cleaned = rawRates
            .filter { it.isFinite() && it >= 30f }
            .map { it.roundToInt() }
            .distinct()
            .sorted()
        return if (cleaned.isEmpty()) listOf(60, 120) else cleaned
    }

    fun readRefreshRateState(context: Context): RefreshRateState {
        val dm = runCatching { context.getSystemService(DisplayManager::class.java) }.getOrNull()
        val display = runCatching { dm?.getDisplay(android.view.Display.DEFAULT_DISPLAY) }.getOrNull()
        val supported = runCatching {
            display?.supportedModes?.map { it.refreshRate }.orEmpty()
        }.getOrDefault(emptyList()).let(::distinctSupportedHz)
        val currentHz = runCatching { display?.mode?.refreshRate?.roundToInt() }.getOrNull()
            ?: supported.lastOrNull()
            ?: 60

        val cr = context.contentResolver
        val peak = runCatching { Settings.System.getFloat(cr, "peak_refresh_rate", 0f) }.getOrDefault(0f) // english-only
        val min = runCatching { Settings.System.getFloat(cr, "min_refresh_rate", 0f) }.getOrDefault(0f) // english-only
        val isLocked = min >= 55f && peak >= 55f && abs(min - peak) <= 2f
        val label = if (isLocked) {
            "${peak.roundToInt()}Hz" // english-only
        } else {
            "Auto" // english-only
        }
        return RefreshRateState(
            supportedHz = supported,
            currentHz = currentHz,
            peakHz = peak,
            minHz = min,
            badgeLabel = label,
            isCustomLocked = isLocked,
        )
    }

    /**
     * Builds deterministic candidate sequence: `[Auto, 60Hz, (90Hz), (120Hz), ...]` matching display modes,
     * advancing smoothly to the next step and wrapping back to Auto.
     */
    fun nextRefreshRateTarget(
        currentPeakHz: Float,
        currentMinHz: Float,
        supportedHz: List<Int>,
    ): RefreshRateTarget {
        val rates = distinctSupportedHz(supportedHz.map { it.toFloat() })
        val maxHz = (rates.maxOrNull() ?: 60).toFloat()
        val targets = buildList {
            add(RefreshRateTarget(minHz = 0f, peakHz = maxHz, badgeLabel = "Auto", isCustomLocked = false)) // english-only
            rates.forEach { hz ->
                add(RefreshRateTarget(minHz = hz.toFloat(), peakHz = hz.toFloat(), badgeLabel = "${hz}Hz", isCustomLocked = true)) // english-only
            }
        }
        val isLocked = currentMinHz >= 55f && currentPeakHz >= 55f && abs(currentMinHz - currentPeakHz) <= 2f
        if (!isLocked) {
            return targets.getOrElse(1) { targets.first() }
        }
        val lockedIdx = targets.indexOfFirst { t ->
            t.isCustomLocked && abs(t.peakHz - currentPeakHz) <= 2f
        }
        return if (lockedIdx < 0 || lockedIdx + 1 >= targets.size) {
            targets.first()
        } else {
            targets[lockedIdx + 1]
        }
    }

    fun buildRefreshRateCommand(target: RefreshRateTarget): String {
        val safeMin = target.minHz.takeIf { it.isFinite() && it >= 0f }?.roundToInt()?.coerceIn(0, 240) ?: 0
        val safePeak = target.peakHz.takeIf { it.isFinite() && it >= 30f }?.roundToInt()?.coerceIn(30, 240) ?: 60
        return "settings put system peak_refresh_rate ${safePeak}.0 && settings put system min_refresh_rate ${safeMin}.0" // english-only
    }

    fun nextExtendedTimeoutMs(currentMs: Int): Int {
        if (currentMs >= 3_600_000) return EXTENDED_TIMEOUT_STEPS_MS.first()
        return EXTENDED_TIMEOUT_STEPS_MS.firstOrNull { it > currentMs } ?: EXTENDED_TIMEOUT_STEPS_MS.first()
    }

    fun formatTimeoutChip(ms: Int): String = when {
        ms <= 0 -> ""
        ms >= 3_600_000 -> "∞" // english-only
        ms < 60_000 -> "${ms / 1000}s" // english-only
        else -> "${ms / 60_000}m" // english-only
    }

    fun buildScreenTimeoutCommand(ms: Int): String {
        val clamped = if (ms >= 3_600_000) Int.MAX_VALUE else ms.coerceIn(15_000, 3_600_000)
        return "settings put system screen_off_timeout $clamped" // english-only
    }

    fun canUseRootBridge(context: Context): Boolean =
        ForkFeatureFlags.ROOT_SYSTEM_BRIDGE &&
            !SafeMode.active &&
            !SystemBridge.isOff(context) &&
            RootSystemBridge.engine.canAttemptRoot(context)

    suspend fun applyRefreshRate(context: Context, target: RefreshRateTarget): Boolean {
        if (!canUseRootBridge(context)) return false
        return runRootCommandWithTimeout(context, buildRefreshRateCommand(target))
    }

    suspend fun applyScreenTimeout(context: Context, nextMs: Int): Boolean {
        // Fast native path if user already granted WRITE_SETTINGS
        val wroteNative = runCatching {
            if (Settings.System.canWrite(context)) {
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, nextMs)
            } else false
        }.getOrDefault(false)
        if (wroteNative) return true

        if (!canUseRootBridge(context)) return false
        return runRootCommandWithTimeout(context, buildScreenTimeoutCommand(nextMs))
    }

    private suspend fun runRootCommandWithTimeout(context: Context, command: String): Boolean {
        return withContext(Dispatchers.IO) {
            if (!RootSystemBridge.isRootReadyNow(context)) {
                val probed = RootSystemBridge.engine.probeSync(context)
                if (probed != RootPrivilegeStatus.GRANTED) {
                    SystemBridge.recordAudit(AuditEvent(FolioCapability.SYSTEM_ACTIONS, null, AuditEvent.Outcome.FELL_BACK))
                    return@withContext false
                }
            }
            val result = withTimeoutOrNull(EXEC_TIMEOUT_MS) {
                RootSystemBridge.engine.execute(context, command)
            }
            val ok = result?.success == true
            SystemBridge.recordAudit(
                AuditEvent(
                    FolioCapability.SYSTEM_ACTIONS,
                    PrivilegeTier.ROOT,
                    if (ok) AuditEvent.Outcome.RAN else AuditEvent.Outcome.FAILED_THEN_FELL_BACK,
                ),
            )
            ok
        }
    }
}
