package com.folioplus.fork.controlcenter

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import com.mccal.folio.CcOptions
import com.mccal.folio.CcPage
import com.mccal.folio.CcPageSpec
import com.mccal.folio.PanelPull
import com.mccal.folio.ccPageSpecs
import com.mccal.folio.ccSwipeAwayCloses
import kotlinx.coroutines.CoroutineScope

/**
 * Pure multi-page & gesture disambiguation policy for iOS 18/26/27 Control Center (#Task 2.3):
 * - Forward vertical pager ordering (`0 = Controls/Favorites`, `1 = Media & Sound`, `2 = Connectivity`) so swiping UP moves to the next category.
 * - Upward swipes NEVER dismiss Control Center accidentally.
 * - Control Center dismisses only from a top header drag-down OR deliberate Page-0 top downward overscroll (`pullDown`), `^` close, scrim tap, or Back.
 */
internal object ControlCenterPagerPolicy {
    /**
     * Resolves Control Center pages in natural forward order:
     * `[Controls 0..(n-1), Media (when enabled), Connectivity (when enabled)]`.
     */
    fun buildPages(
        controlsPages: Int,
        options: CcOptions,
        neededExtraPages: List<CcPage>,
        overhaulEnabled: Boolean,
    ): List<CcPageSpec> {
        val extras = if (overhaulEnabled) {
            listOfNotNull(
                CcPage.MEDIA.takeIf { options.mediaPage },
                CcPage.CONNECTIVITY.takeIf { options.connectivityPage },
            )
        } else {
            neededExtraPages.filter {
                when (it) {
                    CcPage.MEDIA -> options.mediaPage
                    CcPage.CONNECTIVITY -> options.connectivityPage
                    CcPage.CONTROLS -> true
                }
            }
        }
        return ccPageSpecs(controlsPages.coerceAtLeast(1), extras)
    }

    /** True only when pulling DOWN (`offsetPx > 0`) from the top of Page 0 or header past threshold/flick. */
    fun shouldDismissOnDownwardPull(
        pullDownOffsetPx: Float,
        velocityY: Float,
        thresholdPx: Float,
        flickPxPerSec: Float,
    ): Boolean {
        if (pullDownOffsetPx <= 0f) return false
        return pullDownOffsetPx > thresholdPx || velocityY > flickPxPerSec
    }

    /** True only when pulling UP (`offsetPx < 0`) past dismiss threshold (used for header pull-up or scrim pull-up). */
    fun shouldDismissOnUpwardPull(
        pullUpOffsetPx: Float,
        velocityY: Float,
        thresholdPx: Float,
        flickPxPerSec: Float,
    ): Boolean = ccSwipeAwayCloses(pullUpOffsetPx, velocityY, thresholdPx, flickPxPerSec)
}

/**
 * Nested scroll bridge for forward-ordered [VerticalPager]:
 * - Consumes vertical page transitions across Controls / Media / Connectivity without closing.
 * - Only captures downward overscroll at top of Page 0 (`pager.currentPage == 0`) to pull Control Center toward dismiss.
 * - Never closes Control Center on upward swipe (`available.y < 0`), even at the bottom of the last page.
 */
internal class CcMultiPageDismissConnection(
    private val pager: PagerState,
    private val pull: PanelPull,
    private val scope: CoroutineScope,
    private val editing: () -> Boolean,
    private val thresholdPx: () -> Float,
    private val flickPx: () -> Float,
    private val onClose: () -> Unit,
    private val onTick: () -> Unit,
) : NestedScrollConnection {
    private var startedAtTopOfFirstPage = false
    private var gestureActive = false
    private var dragDownOffset = 0f
    private var crossedThreshold = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (!gestureActive) {
            gestureActive = true
            startedAtTopOfFirstPage = pager.currentPage == 0 && pager.currentPageOffsetFraction <= 0.01f
            dragDownOffset = 0f
            crossedThreshold = false
        }
        if (dragDownOffset > 0f && available.y < 0f) {
            val returnDy = maxOf(available.y, -dragDownOffset)
            dragDownOffset = (dragDownOffset + returnDy).coerceAtLeast(0f)
            pull.drag(-returnDy)
            return Offset(0f, returnDy)
        }
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || editing()) return Offset.Zero
        // Only downward overscroll when the gesture started cleanly at the top of Page 0 dismisses.
        if (startedAtTopOfFirstPage && pager.currentPage == 0 && available.y > 0f) {
            dragDownOffset += available.y
            // Reuse PanelPull smoothly (upward pull is negative, so we map dismiss fade cleanly via pull or release).
            val past = dragDownOffset > thresholdPx()
            if (past != crossedThreshold) {
                crossedThreshold = past
                onTick()
            }
            return Offset(0f, available.y)
        }
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val pulled = dragDownOffset
        val canDismiss = startedAtTopOfFirstPage && pager.currentPage == 0
        gestureActive = false
        crossedThreshold = false
        dragDownOffset = 0f
        if (canDismiss && ControlCenterPagerPolicy.shouldDismissOnDownwardPull(pulled, available.y, thresholdPx(), flickPx())) {
            onClose()
            return available
        }
        if (pull.offset < 0f) {
            pull.release(scope, 0f, thresholdPx(), flickPx(), goBack = { false }, close = {})
        }
        return Velocity.Zero
    }
}

/** Header-only vertical drag dismiss modifier so pulling down (or flicking up) the Control Center top header closes cleanly. */
internal fun Modifier.ccHeaderDragDismiss(
    editing: Boolean,
    thresholdPx: Float,
    flickPxPerSec: Float,
    onTick: () -> Unit,
    onClose: () -> Unit,
): Modifier = if (editing) this else pointerInput(thresholdPx, flickPxPerSec) {
    var downDrag = 0f
    var crossed = false
    detectVerticalDragGestures(
        onDragStart = { downDrag = 0f; crossed = false },
        onDragCancel = { downDrag = 0f; crossed = false },
        onDragEnd = {
            if (ControlCenterPagerPolicy.shouldDismissOnDownwardPull(downDrag, 0f, thresholdPx, flickPxPerSec) ||
                ControlCenterPagerPolicy.shouldDismissOnUpwardPull(downDrag, 0f, thresholdPx, flickPxPerSec)
            ) {
                onClose()
            }
            downDrag = 0f
            crossed = false
        },
    ) { change, dy ->
        change.consume()
        downDrag += dy
        val past = kotlin.math.abs(downDrag) > thresholdPx
        if (past != crossed) {
            crossed = past
            onTick()
        }
    }
}
