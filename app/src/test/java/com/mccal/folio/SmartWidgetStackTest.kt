package com.mccal.folio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartWidgetStackTest {

    @Test
    fun `move swaps or shifts primary and stacked cards cleanly`() {
        val (primary1, extras1) = WidgetStacks.move(CLOCK_WIDGET, listOf(DATE_WIDGET, UP_NEXT_WIDGET), fromIndex = 0, toIndex = 2)!!
        assertEquals(DATE_WIDGET, primary1)
        assertEquals(listOf(UP_NEXT_WIDGET, CLOCK_WIDGET), extras1)

        val (primary2, extras2) = WidgetStacks.move(primary1, extras1, fromIndex = 2, toIndex = 0)!!
        assertEquals(CLOCK_WIDGET, primary2)
        assertEquals(listOf(DATE_WIDGET, UP_NEXT_WIDGET), extras2)
    }

    @Test
    fun `pruneOptions drops stale slot ids while retaining active slots`() {
        val map = mapOf(
            1 to SmartStackOptions(smartRotate = false, widgetSuggestions = true, swipeAxis = StackSwipeAxis.HORIZONTAL),
            99 to SmartStackOptions(smartRotate = true),
        )
        val pruned = WidgetStacks.pruneOptions(map, setOf(1))
        assertEquals(setOf(1), pruned.keys)
        assertEquals(StackSwipeAxis.HORIZONTAL, pruned[1]?.swipeAxis)
        assertTrue(pruned[1]?.widgetSuggestions == true)
    }

    @Test
    fun `decodeLauncherState parses widgetStackOptions with vertical and horizontal swipe axes`() {
        val decoded = decodeLauncherState(
            """
            {
              "widgetStackOptions": {
                "2": {
                  "smartRotate": false,
                  "widgetSuggestions": true,
                  "swipeAxis": "HORIZONTAL"
                }
              }
            }
            """.trimIndent(),
            null,
        )
        val opt = decoded.widgetStackOptions[2]!!
        assertFalse(opt.smartRotate)
        assertTrue(opt.widgetSuggestions)
        assertEquals(StackSwipeAxis.HORIZONTAL, opt.swipeAxis)
    }
}
