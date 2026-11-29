package com.mccal.folio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DuolioV025SettingsCleanupTest {

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "CHANGELOG.md").exists() }

    @Test
    fun `LauncherState JSON round-trips all canonical v025 settings`() {
        val original = LauncherState(
            glassToneMode = LiquidGlassToneMode.DARK,
            blurAmount = 0.42f,
            tintAmount = 0.15f,
            liquidAmount = 0.88f,
            gyroSpecularEnabled = false,
            subgridEnabled = true,
            bottomDockVerticalOffsetDp = 22f,
            widgetFirstPage1 = true,
            widgetFirstMigratedItemIds = setOf("com.app.one", "folder_2"),
            widgetFirstInsertedPage = true,
            avoidTopDeadZone = true,
            cornerCurvature = 0.78f,
            clipIconPackShapes = true,
            pinchToLaunchpad = false,
        )

        val encoded = encodeLauncherState(original).toString()
        val decoded = decodeLauncherState(encoded, null)

        assertEquals(LiquidGlassToneMode.DARK, decoded.toneMode)
        assertEquals(0.42f, decoded.blurAmount, 0.001f)
        assertEquals(0.15f, decoded.tintAmount, 0.001f)
        assertEquals(0.88f, decoded.liquidAmount, 0.001f)
        assertFalse(decoded.gyroSpecularEnabled)
        assertTrue(decoded.subgridEnabled)
        assertEquals(22f, decoded.bottomDockVerticalOffsetDp, 0.001f)
        assertTrue(decoded.widgetFirstPage1)
        assertEquals(setOf("com.app.one", "folder_2"), decoded.widgetFirstMigratedItemIds)
        assertTrue(decoded.widgetFirstInsertedPage)
        assertTrue(decoded.avoidTopDeadZone)
        assertEquals(0.78f, decoded.cornerCurvature, 0.001f)
        assertTrue(decoded.clipIconPackShapes)
        assertFalse(decoded.pinchToLaunchpad)
    }

    @Test
    fun `deleted Batch 1 settings are absent from search index and CustomizationSheet`() {
        val indexedTitles = SettingsEntries.map { it.first }.toSet()
        val deletedIds = listOf(
            R.string.fit_more_dock_apps,
            R.string.preview_frame_title,
            R.string.slab_ergonomics,
            R.string.slab_layout_mode,
            R.string.slab_side_bar_polish,
            R.string.slab_back_gesture_protection,
            R.string.slab_edge_buffer,
        )
        for (resId in deletedIds) {
            assertFalse("Deleted key $resId must not remain in SettingsEntries", resId in indexedTitles)
        }

        val sheetText = File(root, "app/src/main/java/com/mccal/folio/CustomizationSheet.kt").readText()
        assertFalse(sheetText.contains("R.string.fit_more_dock_apps"))
        assertFalse(sheetText.contains("R.string.preview_frame_title"))
        assertFalse(sheetText.contains("R.string.slab_ergonomics"))
        assertFalse(sheetText.contains("R.string.slab_layout_mode"))
        assertFalse(sheetText.contains("R.string.slab_side_bar_polish"))
        assertFalse(sheetText.contains("R.string.slab_back_gesture_protection"))
        assertFalse(sheetText.contains("PreviewDeviceBezel"))

        val expectedAdded = listOf(
            R.string.glass_blur_slider,
            R.string.glass_tint_slider,
            R.string.glass_liquid_slider,
            R.string.gyro_specular_rim,
            R.string.side_bar_edge_buffer,
            R.string.bottom_dock_vertical_offset,
        )
        for (resId in expectedAdded) {
            assertTrue("New Batch 1 setting $resId must exist in SettingsEntries", resId in indexedTitles)
        }
    }
}
