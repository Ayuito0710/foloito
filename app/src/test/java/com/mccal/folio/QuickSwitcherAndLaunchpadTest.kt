package com.mccal.folio

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickSwitcherAndLaunchpadTest {
    @Test
    fun dumpsysParserExtractsRealOrderedPackagesWithoutSystemUiOrDuplicates() {
        val sample = """
          * Recent #0: Task{1234 #10 type=standard A=10123:com.whatsapp U=0 visible=true}
              realActivity=com.whatsapp/.HomeActivity
          * Recent #1: Task{1235 #11 type=standard A=1000:com.android.systemui U=0}
              realActivity=com.android.systemui/.recents.RecentsActivity
          * Recent #2: Task{1236 #12 type=standard A=10201:org.mozilla.firefox U=0}
              realActivity=org.mozilla.firefox/.App
          * Recent #3: Task{1237 #13 type=standard A=10123:com.whatsapp U=0}
              realActivity=com.whatsapp/.Conversation
        """.trimIndent()
        assertEquals(
            listOf("com.whatsapp", "org.mozilla.firefox"),
            QuickSwitcherRepository.parseDumpsysRecentPackages(sample),
        )
    }

    @Test
    fun relativeAgeFormatsHumanReadableBuckets() {
        val now = 1_700_000_000_000L
        assertEquals(QuickSwitcherRepository.RelativeAge.Recent, QuickSwitcherRepository.formatRelativeAge(0L, now))
        assertEquals(QuickSwitcherRepository.RelativeAge.JustNow, QuickSwitcherRepository.formatRelativeAge(now - 15_000L, now))
        assertEquals(QuickSwitcherRepository.RelativeAge.Minutes(12), QuickSwitcherRepository.formatRelativeAge(now - 12 * 60_000L, now))
        assertEquals(QuickSwitcherRepository.RelativeAge.Hours(3), QuickSwitcherRepository.formatRelativeAge(now - 3 * 3600_000L, now))
        assertEquals(QuickSwitcherRepository.RelativeAge.Recent, QuickSwitcherRepository.formatRelativeAge(now - 2 * 86_400_000L, now))
    }

    @Test
    fun launchpadPaginationSplitsPortraitAndExpandedPagesCleanly() {
        val items = (1..53).toList()
        val portraitPages = paginateLaunchpadApps(items, columns = 4, rows = 6)
        assertEquals(3, portraitPages.size)
        assertEquals(24, portraitPages[0].size)
        assertEquals(24, portraitPages[1].size)
        assertEquals(5, portraitPages[2].size)

        val expandedPages = paginateLaunchpadApps(items, columns = 6, rows = 5)
        assertEquals(2, expandedPages.size)
        assertEquals(30, expandedPages[0].size)
        assertEquals(23, expandedPages[1].size)

        val emptyPages = paginateLaunchpadApps(emptyList<Int>(), columns = 4, rows = 6)
        assertEquals(1, emptyPages.size)
        assertEquals(0, emptyPages[0].size)
    }
}
