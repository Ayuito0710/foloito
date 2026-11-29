package com.folioplus.fork.controlcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HardwareTelemetryFormatterTest {
    @Test
    fun `temperature and battery wattage formatting handles normal and edge values`() {
        assertEquals("--°C", HardwareTelemetryFormatter.formatTemp(null))
        assertEquals("--°C", HardwareTelemetryFormatter.formatTemp(Float.NaN))
        assertEquals("34.3°C", HardwareTelemetryFormatter.formatTemp(34.26f))
        assertEquals("150.0°C", HardwareTelemetryFormatter.formatTemp(220f))

        assertEquals("+18.5 W", HardwareTelemetryFormatter.formatPower(charging = true, watts = 18.5f, currentMa = 3200))
        assertEquals("-4.2 W", HardwareTelemetryFormatter.formatPower(charging = false, watts = 4.2f, currentMa = 900))
        assertEquals("+850 mA", HardwareTelemetryFormatter.formatPower(charging = true, watts = null, currentMa = -850))
        assertEquals("-620 mA", HardwareTelemetryFormatter.formatPower(charging = false, watts = 0.1f, currentMa = 620))
        assertEquals("-- W", HardwareTelemetryFormatter.formatPower(charging = false, watts = null, currentMa = 0))
    }

    @Test
    fun `byte size and network rate formatting handles zero negative and scale transitions`() {
        assertEquals("0B", HardwareTelemetryFormatter.formatBytesCompact(-100L))
        assertEquals("512B", HardwareTelemetryFormatter.formatBytesCompact(512L))
        assertEquals("2K", HardwareTelemetryFormatter.formatBytesCompact(2048L))
        assertEquals("12M", HardwareTelemetryFormatter.formatBytesCompact(12L * 1024L * 1024L))
        assertEquals("6.5G", HardwareTelemetryFormatter.formatBytesCompact((6.5 * 1024.0 * 1024.0 * 1024.0).toLong()))

        assertEquals("0B/s", HardwareTelemetryFormatter.formatSpeed(0L))
        assertEquals("450K/s", HardwareTelemetryFormatter.formatSpeed(450L * 1024L))
        assertEquals("12.5M/s", HardwareTelemetryFormatter.formatSpeed((12.5 * 1024.0 * 1024.0).toLong()))

        assertEquals(0L, HardwareTelemetryFormatter.computeRateBytesPerSec(1000L, 2000L, elapsedMs = 0L))
        assertEquals(0L, HardwareTelemetryFormatter.computeRateBytesPerSec(5000L, 4000L, elapsedMs = 1000L))
        assertEquals(2048L, HardwareTelemetryFormatter.computeRateBytesPerSec(1000L, 5096L, elapsedMs = 2000L))
    }

    @Test
    fun `proc stat parser and cpu utilization delta reject malformed input and compute percent accurately`() {
        assertNull(HardwareTelemetryFormatter.parseProcStatTotals(null))
        assertNull(HardwareTelemetryFormatter.parseProcStatTotals("cpu0 10 20 30 40"))
        assertNull(HardwareTelemetryFormatter.parseProcStatTotals("cpu 10 20"))

        val t1 = HardwareTelemetryFormatter.parseProcStatTotals("cpu  1000 100 300 8000 200 0 0 0 0 0")
        assertEquals(9600L to 8200L, t1)

        // Delta: total +1000, idle +750 -> busy 250 -> 25%
        assertEquals(25, HardwareTelemetryFormatter.computeCpuPercent(9600L, 8200L, 10600L, 8950L))
        assertNull(HardwareTelemetryFormatter.computeCpuPercent(1000L, 500L, 1000L, 500L))
    }
}
