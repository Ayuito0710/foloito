package com.folioplus.fork.controlcenter

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Live hardware telemetry snapshot rendered only while Control Center is actively open (#Task 2.5). */
internal data class HardwareTelemetrySample(
    val batteryTempC: Float? = null,
    val charging: Boolean = false,
    val batteryWatts: Float? = null,
    val batteryCurrentMa: Int? = null,
    val usedRamBytes: Long = 0L,
    val totalRamBytes: Long = 0L,
    val cpuUsagePercent: Int? = null,
    val downloadBytesPerSec: Long = 0L,
    val uploadBytesPerSec: Long = 0L,
)

/** Pure, zero-allocating-risk formatters & delta calculators covered by unit tests. */
internal object HardwareTelemetryFormatter {
    fun formatTemp(tempC: Float?): String {
        if (tempC == null || !tempC.isFinite()) return "--°C"
        return String.format(Locale.US, "%.1f°C", tempC.coerceIn(-40f, 150f))
    }

    fun formatPower(charging: Boolean, watts: Float?, currentMa: Int?): String {
        if (watts != null && watts.isFinite() && watts >= 0.4f) {
            val sign = if (charging) "+" else "-"
            return String.format(Locale.US, "%s%.1f W", sign, watts.coerceAtMost(300f))
        }
        if (currentMa != null && currentMa != 0) {
            val prefix = if (charging) "+" else "-"
            return "$prefix${abs(currentMa)} mA"
        }
        return "-- W"
    }

    fun formatBytesCompact(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val gb = safe / (1024.0 * 1024.0 * 1024.0)
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.1fG", gb)
            safe >= 1024L * 1024L -> "${safe / (1024L * 1024L)}M"
            safe >= 1024L -> "${safe / 1024L}K"
            else -> "${safe}B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        val safe = bytesPerSec.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.1fM/s", safe / (1024.0 * 1024.0))
            safe >= 1024L -> "${safe / 1024L}K/s"
            else -> "${safe}B/s"
        }
    }

    fun computeRateBytesPerSec(previousBytes: Long, currentBytes: Long, elapsedMs: Long): Long {
        if (elapsedMs <= 0L || previousBytes < 0L || currentBytes < 0L) return 0L
        val delta = currentBytes - previousBytes
        if (delta <= 0L) return 0L
        return (delta * 1000L) / elapsedMs
    }

    fun computeCpuPercent(prevTotal: Long, prevIdle: Long, curTotal: Long, curIdle: Long): Int? {
        val totalDelta = curTotal - prevTotal
        val idleDelta = curIdle - prevIdle
        if (totalDelta <= 0L || idleDelta < 0L) return null
        val busy = (totalDelta - idleDelta).coerceIn(0L, totalDelta)
        return ((busy * 100.0) / totalDelta).roundToInt().coerceIn(0, 100)
    }

    fun parseProcStatTotals(line: String?): Pair<Long, Long>? {
        val trimmed = line?.trim()?.takeIf { it.startsWith("cpu ") } ?: return null
        val parts = trimmed.split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
        if (parts.size < 4) return null
        val total = parts.sum()
        val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
        return total to idle
    }
}

/** On-demand telemetry reader. Holds no background timers outside Control Center composition. */
internal object HardwareTelemetryReader {
    data class CpuCursor(val total: Long, val idle: Long)
    data class NetCursor(val rx: Long, val tx: Long, val timestampMs: Long)

    fun readSnapshot(
        context: Context,
        prevCpu: CpuCursor?,
        prevNet: NetCursor?,
        nowMs: Long = android.os.SystemClock.elapsedRealtime(),
    ): Triple<HardwareTelemetrySample, CpuCursor?, NetCursor> {
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val tempRaw = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val tempC = tempRaw?.takeIf { it != Int.MIN_VALUE }?.let { it / 10f }
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING
        val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1

        val bm = runCatching { context.getSystemService(BatteryManager::class.java) }.getOrNull()
        val rawCurrent = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        }.getOrNull()?.takeIf { it != Int.MIN_VALUE }
        // Android HAL reports µA on most devices (occasional OEM reports mA); normalize values > 10_000 µA -> mA.
        val currentMa = rawCurrent?.let { if (abs(it) > 25_000) it / 1000 else it }
        val watts = if (currentMa != null && voltageMv > 0) {
            (abs(currentMa) * (voltageMv / 1000f)) / 1000f
        } else null

        val am = runCatching { context.getSystemService(android.app.ActivityManager::class.java) }.getOrNull()
        val memInfo = android.app.ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val totalRam = memInfo.totalMem.coerceAtLeast(0L)
        val usedRam = (totalRam - memInfo.availMem).coerceAtLeast(0L)

        var nextCpu = prevCpu
        var cpuPct: Int? = null
        val stat = runCatching { File("/proc/stat").bufferedReader().use { it.readLine() } }.getOrNull()
        val parsedCpu = HardwareTelemetryFormatter.parseProcStatTotals(stat)
        if (parsedCpu != null) {
            val (curTotal, curIdle) = parsedCpu
            if (prevCpu != null) {
                cpuPct = HardwareTelemetryFormatter.computeCpuPercent(prevCpu.total, prevCpu.idle, curTotal, curIdle)
            }
            nextCpu = CpuCursor(curTotal, curIdle)
        } else {
            cpuPct = readScaledCpuFallback()
        }

        val rx = TrafficStats.getTotalRxBytes().takeIf { it != TrafficStats.UNSUPPORTED.toLong() } ?: -1L
        val tx = TrafficStats.getTotalTxBytes().takeIf { it != TrafficStats.UNSUPPORTED.toLong() } ?: -1L
        val dlRate = if (prevNet != null) HardwareTelemetryFormatter.computeRateBytesPerSec(prevNet.rx, rx, nowMs - prevNet.timestampMs) else 0L
        val ulRate = if (prevNet != null) HardwareTelemetryFormatter.computeRateBytesPerSec(prevNet.tx, tx, nowMs - prevNet.timestampMs) else 0L
        val nextNet = NetCursor(rx, tx, nowMs)

        return Triple(
            HardwareTelemetrySample(
                batteryTempC = tempC,
                charging = charging,
                batteryWatts = watts,
                batteryCurrentMa = currentMa,
                usedRamBytes = usedRam,
                totalRamBytes = totalRam,
                cpuUsagePercent = cpuPct,
                downloadBytesPerSec = dlRate,
                uploadBytesPerSec = ulRate,
            ),
            nextCpu,
            nextNet,
        )
    }

    /** SELinux on newer AOSP kernels hides /proc/stat from apps; estimate busy load from online scaling freq ratio. */
    private fun readScaledCpuFallback(): Int? = runCatching {
        val cur = File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq").readText().trim().toLongOrNull() ?: return null
        val max = File("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq").readText().trim().toLongOrNull() ?: return null
        if (max <= 0L) null else ((cur * 100.0) / max).roundToInt().coerceIn(0, 100)
    }.getOrNull()
}

/** Collects hardware telemetry strictly while active on screen (canceled immediately when dismissed). */
@Composable
internal fun rememberHardwareTelemetry(active: Boolean = true): HardwareTelemetrySample {
    val context = LocalContext.current
    var sample by remember { mutableStateOf(HardwareTelemetrySample()) }
    LaunchedEffect(active, context) {
        if (!active) return@LaunchedEffect
        var cpuCursor: HardwareTelemetryReader.CpuCursor? = null
        var netCursor: HardwareTelemetryReader.NetCursor? = null
        while (isActive) {
            val (nextSample, nextCpu, nextNet) = withContext(Dispatchers.IO) {
                HardwareTelemetryReader.readSnapshot(context, cpuCursor, netCursor)
            }
            cpuCursor = nextCpu
            netCursor = nextNet
            sample = nextSample
            delay(1_250L)
        }
    }
    return sample
}
