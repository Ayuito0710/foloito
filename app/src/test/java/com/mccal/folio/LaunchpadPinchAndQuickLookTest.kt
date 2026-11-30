package com.mccal.folio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchpadPinchAndQuickLookTest {

    @Test
    fun `pinch in threshold triggers on cumulative zoom below 0_84`() {
        val first = evaluatePinchDelta(1f, 0.90f)
        assertEquals(PinchCrossing.NONE, first.crossing)
        assertEquals(0.90f, first.cumulativeZoom, 1e-5f)

        val second = evaluatePinchDelta(first.cumulativeZoom, 0.90f)
        assertEquals(PinchCrossing.IN, second.crossing)
        assertTrue(second.cumulativeZoom <= 0.84f)
    }

    @Test
    fun `pinch out threshold triggers on cumulative zoom above 1_16`() {
        val first = evaluatePinchDelta(1f, 1.10f)
        assertEquals(PinchCrossing.NONE, first.crossing)
        val second = evaluatePinchDelta(first.cumulativeZoom, 1.10f)
        assertEquals(PinchCrossing.OUT, second.crossing)
        assertTrue(second.cumulativeZoom >= 1.16f)
    }

    @Test
    fun `single finger zoom delta of one never crosses a threshold`() {
        val first = evaluatePinchDelta(1f, 1f)
        assertEquals(PinchCrossing.NONE, first.crossing)
        assertEquals(1f, first.cumulativeZoom, 0f)
        val second = evaluatePinchDelta(first.cumulativeZoom, 1f)
        assertEquals(PinchCrossing.NONE, second.crossing)
    }

    @Test
    fun `safeDisplayHost parses https http and malformed urls`() {
        val https = QuickLookHelper.safeDisplayHost("  https://Example.COM/path?q=1 ")
        assertEquals("Example.COM", https.first)
        assertTrue(https.second)

        val http = QuickLookHelper.safeDisplayHost("http://news.example.org/story")
        assertEquals("news.example.org", http.first)
        assertTrue(!http.second)

        val malformed = QuickLookHelper.safeDisplayHost("://[bad host")
        assertTrue(malformed.first.isNotBlank())
        assertTrue(malformed.first.length <= 48)
        assertTrue(!malformed.second)

        val plain = QuickLookHelper.safeDisplayHost("example.com")
        assertEquals("example.com", plain.first)
        assertTrue(!plain.second)
    }

    @Test
    fun `truncatePreviewText caps at 600 characters`() {
        val short = QuickLookHelper.truncatePreviewText("  short body  ")
        assertEquals("short body", short)

        val long = "x".repeat(10_000)
        val clipped = QuickLookHelper.truncatePreviewText(long)
        assertEquals(600, clipped.length)
        assertTrue(clipped.endsWith("\u2026"))

        val exact = "y".repeat(600)
        assertEquals(exact, QuickLookHelper.truncatePreviewText(exact))
    }
}
