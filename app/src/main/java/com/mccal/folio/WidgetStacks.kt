package com.mccal.folio

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable

enum class StackSwipeAxis(@StringRes val label: Int) {
    VERTICAL(R.string.stack_swipe_vertical),
    HORIZONTAL(R.string.stack_swipe_horizontal);

    companion object {
        fun parse(raw: String?): StackSwipeAxis = entries.firstOrNull { it.name == raw } ?: VERTICAL
    }
}

@Immutable
data class SmartStackOptions(
    val smartRotate: Boolean = true,
    val widgetSuggestions: Boolean = false,
    val swipeAxis: StackSwipeAxis = StackSwipeAxis.VERTICAL,
)

/**
 * iOS-style Smart Stacks. A widget placement shows its own widget first; [extras] are further widgets
 * stacked behind it in the same spot (swipe vertically or horizontally between them). Pure logic, unit-tested.
 *
 * Safety: the widget host deletes any bound widget id that Home doesn't retain, so every stacked id
 * must stay in [retained] for as long as its placement (or the undoable previous layout) exists.
 */
internal object WidgetStacks {
    /** All cards of a stack in display order. */
    fun cards(primary: Int, extras: List<Int>?): List<Int> = (listOf(primary) + extras.orEmpty()).distinct()

    /** Bound widget ids held by stacks whose placement still exists in one of [slots]. */
    fun retained(stacks: Map<Int, List<Int>>, slots: Set<Int>): Set<Int> =
        stacks.filterKeys { it in slots }.values.flatten().filter { it >= 0 }.toSet()

    /** Drops stacks for placements that no longer exist and empty stacks. */
    fun prune(stacks: Map<Int, List<Int>>, slots: Set<Int>): Map<Int, List<Int>> =
        stacks.filter { (slot, extras) -> slot in slots && extras.isNotEmpty() }

    fun pruneOptions(map: Map<Int, SmartStackOptions>, activeSlots: Set<Int>): Map<Int, SmartStackOptions> =
        map.filterKeys { it in activeSlots }

    fun optionsFor(map: Map<Int, SmartStackOptions>, slot: Int, defaultRotate: Boolean): SmartStackOptions =
        map[slot] ?: SmartStackOptions(smartRotate = defaultRotate)

    fun add(extras: List<Int>?, primary: Int, id: Int): List<Int> =
        if (id == primary || extras?.contains(id) == true) extras.orEmpty() else extras.orEmpty() + id

    /** Reorders cards inside a stack cleanly, including promoting a card to index 0 as the new primary. */
    fun move(primary: Int, extras: List<Int>, fromIndex: Int, toIndex: Int): Pair<Int, List<Int>>? {
        val all = cards(primary, extras)
        if (fromIndex !in all.indices || toIndex !in all.indices || fromIndex == toIndex) return null
        val mutable = all.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        return mutable.first() to mutable.drop(1)
    }

    /**
     * Removes [id] from a stack. Returns the new primary id and extras, or null when [id] isn't in the
     * stack or is its only card (remove the whole widget instead).
     */
    fun remove(primary: Int, extras: List<Int>, id: Int): Pair<Int, List<Int>>? = when {
        id != primary && id in extras -> primary to (extras - id)
        id == primary && extras.isNotEmpty() -> extras.first() to extras.drop(1)
        else -> null
    }

    /** Makes [id] the card shown first, keeping the others in their order after it. */
    fun showFirst(primary: Int, extras: List<Int>, id: Int): Pair<Int, List<Int>>? {
        val all = cards(primary, extras)
        if (id !in all || id == primary) return null
        val rest = all - id
        return id to rest
    }
}

/** Stacks and Smart Rotate for Home's widget drawing (provided by LauncherScreen). */
internal val LocalWidgetStacks = androidx.compose.runtime.compositionLocalOf { emptyMap<Int, List<Int>>() }
internal val LocalStackRotate = androidx.compose.runtime.compositionLocalOf { true }
internal val LocalWidgetStackOptions = androidx.compose.runtime.compositionLocalOf { emptyMap<Int, SmartStackOptions>() }

/** Size of a widget on the Today View's two-column grid. */
enum class TodaySize(@androidx.annotation.StringRes val label: Int, val columns: Int, val rows: Int) {
    SMALL(R.string.small, 1, 1), MEDIUM(R.string.medium, 2, 1), LARGE(R.string.large, 2, 2);

    companion object {
        /** iOS-style size for a widget's preferred Home footprint (in 4×6 grid cells). */
        fun forSpan(width: Int, height: Int): TodaySize = when {
            width <= 2 && height <= 2 -> SMALL
            height <= 2 -> MEDIUM
            else -> LARGE
        }
    }
}

/** One widget on the Today View: a bound app widget id (>= 0) or a Folio built-in card id (< 0). */
data class TodayWidget(val id: Int, val size: TodaySize)

internal val DEFAULT_TODAY_WIDGETS = listOf(TodayWidget(CLOCK_WIDGET, TodaySize.SMALL), TodayWidget(DATE_WIDGET, TodaySize.SMALL))

/** Pure edits for the Today View's widget list. */
internal object TodayWidgets {
    fun add(list: List<TodayWidget>, widget: TodayWidget) = if (list.any { it.id == widget.id }) list else list + widget
    fun remove(list: List<TodayWidget>, id: Int) = list.filterNot { it.id == id }
    /** Moves a widget up (-1) or down (+1) one place. */
    fun move(list: List<TodayWidget>, id: Int, delta: Int): List<TodayWidget> {
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return list
        return list.toMutableList().apply { add(to, removeAt(from)) }
    }
    fun retained(list: List<TodayWidget>): Set<Int> = list.map { it.id }.filter { it >= 0 }.toSet()
}
