package com.mccal.folio

import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeHoldGestureStateMachineTest {

    @Test
    fun normalTap_cancelsAnticipationAndReturnsToIdleWithoutMenuOrEdit() = runBlocking {
        val controller = HomeHoldGestureController()
        controller.beginAnticipation(this, "app:camera", reduceMotion = true)
        yield()
        assertEquals(HoldGesturePhase.ANTICIPATION, controller.phase)
        assertEquals(HoldGestureTransitions.ANTICIPATION_SCALE, controller.scaleFor("app:camera"), 1e-4f)

        controller.cancelAnticipation(this, reduceMotion = true)
        yield()
        assertEquals(HoldGesturePhase.IDLE, controller.phase)
        assertEquals(1f, controller.scaleFor("app:camera"), 1e-4f)
    }

    @Test
    fun fastSwipeYield_before160msAndPast12dpYieldsCleanlyToPagerOrSpotlight() = runBlocking {
        val outcome = HoldGestureTransitions.decideAnticipationMove(elapsedMs = 110L, movedDp = 15f)
        assertEquals(AnticipationMoveOutcome.YIELD_TO_SWIPE, outcome)

        val controller = HomeHoldGestureController()
        controller.beginAnticipation(this, "app:notes", reduceMotion = true)
        yield()
        controller.cancelAnticipation(this, reduceMotion = true)
        yield()
        assertEquals(HoldGesturePhase.IDLE, controller.phase)
    }

    @Test
    fun path1HoldAndRelease_opensMenuWithoutTriggeringDragEdit() = runBlocking {
        assertEquals(340L, HoldGestureTransitions.resolveMenuHoldTimeoutMs(400L))
        assertEquals(AnticipationMoveOutcome.CONTINUE, HoldGestureTransitions.decideAnticipationMove(200L, 10f))

        val controller = HomeHoldGestureController()
        controller.beginAnticipation(this, "app:mail", reduceMotion = true)
        yield()
        controller.enterMenuOpen()
        assertEquals(HoldGesturePhase.MENU_OPEN, controller.phase)
        assertFalse("Small jitter <=14dp keeps Path 1 menu open", HoldGestureTransitions.shouldDragOutOfMenu(12f))

        controller.settleMenuClosed()
        assertEquals(HoldGesturePhase.IDLE, controller.phase)
    }

    @Test
    fun path2HoldThenDragOut_transitionsFromMenuToDragEdit() = runBlocking {
        val controller = HomeHoldGestureController()
        controller.beginAnticipation(this, "app:maps", reduceMotion = true)
        yield()
        controller.enterMenuOpen()
        assertTrue("Movement >14dp transitions open menu into live drag", HoldGestureTransitions.shouldDragOutOfMenu(18f))

        controller.enterDragEdit(this)
        yield()
        assertEquals(HoldGesturePhase.DRAG_EDIT, controller.phase)
        assertEquals(1f, controller.scaleFor("app:maps"), 1e-4f)
    }

    @Test
    fun path3FastDragShortcut_skipsMenuBetween160And379msWhenPast12dp() = runBlocking {
        val outcome = HoldGestureTransitions.decideAnticipationMove(elapsedMs = 240L, movedDp = 16f)
        assertEquals(AnticipationMoveOutcome.FAST_DRAG, outcome)

        val controller = HomeHoldGestureController()
        controller.beginAnticipation(this, "app:music", reduceMotion = true)
        yield()
        controller.enterDragEdit(this)
        yield()
        assertEquals(HoldGesturePhase.DRAG_EDIT, controller.phase)
    }

    @Test
    fun appContextMenuRunsInWindowWithoutDialogOrLauncherSheetsAndClearsBlur() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "app/src/main/java/com/mccal/folio/AppContextMenu.kt").exists() }
        val menuSrc = File(root, "app/src/main/java/com/mccal/folio/AppContextMenu.kt").readText()
        val menuCode = menuSrc
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""//.*"""), "")
        val dragSrc = File(root, "app/src/main/java/com/mccal/folio/HomeDrag.kt").readText()

        assertFalse("AppContextMenu must run in-window without Dialog", Regex("""\bDialog\s*\(""").containsMatchIn(menuCode))
        assertFalse("AppContextMenu must NOT register LauncherSheets blur", Regex("""\bRegisterOpenWindow\s*\(""").containsMatchIn(menuCode))
        assertTrue("AppContextMenu must register synchronized in-window MenuBlur", menuCode.contains("RegisterMenuBlur"))
        val dismissMs = Regex("""MENU_DISMISS_MS\s*=\s*(\d+)""").find(menuCode)?.groupValues?.get(1)?.toIntOrNull()
        assertTrue("Dismiss duration must be <= 140ms (was $dismissMs)", dismissMs != null && dismissMs <= 140)
        assertTrue("HomeDrag must wire 3-path state transitions", dragSrc.contains("decideAnticipationMove") && dragSrc.contains("shouldDragOutOfMenu"))

        val owner = Any()
        var currentBlur = 1f
        val unregister = MenuBlur.register(owner) { currentBlur }
        assertEquals(1f, MenuBlur.level(owner), 1e-4f)
        currentBlur = 0f
        assertEquals(0f, MenuBlur.level(owner), 1e-4f)
        unregister()
        assertEquals(0f, MenuBlur.level(owner), 1e-4f)
    }

    @Test
    fun releaseTapGuard_suppressesGhostTapWithin120msAndZLayersSeparateBlurFromMenu() {
        val controller = HomeHoldGestureController()
        controller.markMenuReleased("app:chrome", uptimeMs = 1_000L)
        assertTrue("All icons are suppressed while menu is still open", controller.isSuppressingTap("app:gmail", nowUptimeMs = 1_080L))
        controller.settleMenuClosed()
        assertTrue("Ghost tap inside 120ms window must be suppressed after release", controller.isSuppressingTap("app:chrome", nowUptimeMs = 1_080L))
        assertFalse("Other icons are unaffected once menu closes", controller.isSuppressingTap("app:gmail", nowUptimeMs = 1_080L))
        assertFalse("Tap after 120ms suppression window expires is allowed", controller.isSuppressingTap("app:chrome", nowUptimeMs = 1_200L))

        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "app/src/main/java/com/mccal/folio/LauncherScreen.kt").exists() }
        val dragSrc = File(root, "app/src/main/java/com/mccal/folio/HomeDrag.kt").readText()
        val launcherSrc = File(root, "app/src/main/java/com/mccal/folio/LauncherScreen.kt").readText()
        val mainActivitySrc = File(root, "app/src/main/java/com/mccal/folio/MainActivity.kt").readText()

        assertTrue("HomeDrag must consume UP after hold menu release", dragSrc.contains("markMenuReleased") && dragSrc.contains("change.consume()"))
        assertTrue("LauncherScreen must blur Z-Layer 1 separately from Z-Layer 2/3 AppContextMenu", launcherSrc.contains("HomeMenuBlurredLayer") && launcherSrc.contains("HomeAppContextMenuLayer"))
        assertFalse("MainActivity root container must NOT apply MenuBlur over AppContextMenu", mainActivitySrc.contains("menuBlur > 0.02f"))
    }
}
