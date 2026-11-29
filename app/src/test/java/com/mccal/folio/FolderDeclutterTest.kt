package com.mccal.folio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderDeclutterTest {
    @Test
    fun folderBadgeUsesTopEndCornerWithZeroButtonOffset() {
        assertEquals(BadgeCorner.TOP_END, FolderBadge.CORNER)
        assertEquals(0f, FolderBadge.BUTTON, 0.001f)
        val placement = FolderBadge.placement(cellWidth = 90f)
        assertEquals(BadgeCorner.TOP_END, placement.corner)
        assertTrue(placement.endLimit > FolderBadge.ICON)
    }

    @Test
    fun folderHorizontalDisplacementStaysWithinViewportMargins() {
        assertEquals(0f, folderDisplacementDp(200f, screenWidthDp = 360f, folderWidthDp = 340f, marginDp = 16f), 0.001f)
        assertEquals(44f, folderDisplacementDp(80f, screenWidthDp = 420f, folderWidthDp = 300f, marginDp = 16f), 0.001f)
        assertEquals(-44f, folderDisplacementDp(-80f, screenWidthDp = 420f, folderWidthDp = 300f, marginDp = 16f), 0.001f)
    }
}
