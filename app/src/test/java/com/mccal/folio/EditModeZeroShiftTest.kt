package com.mccal.folio

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditModeZeroShiftTest {

    @Test
    fun editModeOnRail_keepsZeroEditRoomAndZeroControlsDrop() {
        assertEquals(0f, computeEditRoomDp(editActive = true, editControlsOnRail = true, rawRoomDp = 44f), 1e-4f)
        assertEquals(0f, computeEditRoomDp(editActive = false, editControlsOnRail = false, rawRoomDp = 44f), 1e-4f)
        assertEquals(44f, computeEditRoomDp(editActive = true, editControlsOnRail = false, rawRoomDp = 44f), 1e-4f)

        assertEquals(0f, computeControlsDropDp(editActive = true, controlShelf = false, editControlsOnRail = true, expanded = false), 1e-4f)
        assertEquals(0f, computeControlsDropDp(editActive = true, controlShelf = false, editControlsOnRail = true, expanded = true), 1e-4f)
        assertTrue(computeControlsDropDp(editActive = true, controlShelf = false, editControlsOnRail = false, expanded = false) > 0f)
    }

    @Test
    fun launcherScreen_hidesTopJiggleBarWhenOnRailAndRendersFiveVerticalButtons() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "app/src/main/java/com/mccal/folio/LauncherScreen.kt").exists() }
        val launcherSrc = File(root, "app/src/main/java/com/mccal/folio/LauncherScreen.kt").readText()
        val workspaceSrc = File(root, "app/src/main/java/com/mccal/folio/HomeWorkspace.kt").readText()

        assertTrue("Top jiggle bar must stay hidden when editControlsOnRail is true", launcherSrc.contains("homeEdit.active && sheet.isEmpty() && !editControlsOnRail"))
        listOf("rail-edit", "rail-undo", "rail-redo", "rail-add-widget", "rail-done").forEach { tag ->
            assertTrue("Missing bottom-right edit stack tag $tag", launcherSrc.contains("\"$tag\""))
        }
        assertTrue("CircleControl must visually dim disabled Undo/Redo buttons", workspaceSrc.contains("if (enabled) 1f else 0.38f"))
    }
}
