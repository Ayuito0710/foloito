package com.mccal.folio

import kotlin.math.abs

/**
 * Pure deterministic layout engine for Expandable 2x2 Large Folders on the Home Grid (#Step 7 Pillar 4).
 * Zero Android UI runtime dependency so it can be unit-tested at JVM speed.
 */
internal sealed interface LargeFolderSlot {
    data class DirectApp(val appId: String) : LargeFolderSlot
    data class MiniCluster(val appIds: List<String>) : LargeFolderSlot
}

/**
 * Resolves the 3+1 rule for a 2x2 Large Folder:
 * - If the folder has <= 4 apps, all apps render as direct 1-tap full icons.
 * - If the folder has >= 5 apps, the first 3 render as direct 1-tap icons and slot 4 becomes
 *   a 2x2 mini-cluster showing apps #4..#7 which opens [FolderPanel] when tapped.
 */
internal fun buildLargeFolderSlots(appIds: List<String>): List<LargeFolderSlot> {
    if (appIds.isEmpty()) return emptyList()
    return if (appIds.size <= 4) {
        appIds.map(LargeFolderSlot::DirectApp)
    } else {
        appIds.take(3).map(LargeFolderSlot::DirectApp) +
            listOf(LargeFolderSlot.MiniCluster(appIds.drop(3).take(4)))
    }
}

/** Clamps a 2x2 folder top-left anchor `(col, row)` strictly inside the `GRID_COLUMNS x pageRows` page. */
internal fun clampLargeFolderAnchor(col: Int, row: Int, pageRows: Int): Pair<Int, Int> {
    val maxCol = (GRID_COLUMNS - 2).coerceAtLeast(0)
    val maxRow = (pageRows - 2).coerceAtLeast(0)
    return col.coerceIn(0, maxCol) to row.coerceIn(0, maxRow)
}

/** All 4 global grid cell indices covered by a 2x2 folder anchored at `(col, row)` on [page]. */
internal fun largeFolderAnchorCells(page: Int, col: Int, row: Int): List<Int> = listOf(
    homeCellIndex(page, row * GRID_COLUMNS + col),
    homeCellIndex(page, row * GRID_COLUMNS + col + 1),
    homeCellIndex(page, (row + 1) * GRID_COLUMNS + col),
    homeCellIndex(page, (row + 1) * GRID_COLUMNS + col + 1),
)

/** The 3 satellite indices (`+1`, `+GRID_COLUMNS`, `+GRID_COLUMNS + 1`) covered by a 2x2 folder at [anchorIndex]. */
internal fun largeFolderSatelliteCells(anchorIndex: Int): Set<Int> {
    val page = homeCellPage(anchorIndex)
    val local = homeCellLocal(anchorIndex)
    val col = local % GRID_COLUMNS
    val row = local / GRID_COLUMNS
    if (col + 1 >= GRID_COLUMNS || row + 1 >= GRID_ROWS) return emptySet()
    return setOf(
        homeCellIndex(page, row * GRID_COLUMNS + col + 1),
        homeCellIndex(page, (row + 1) * GRID_COLUMNS + col),
        homeCellIndex(page, (row + 1) * GRID_COLUMNS + col + 1),
    )
}

/** All satellite cells covered by all `large = true` folders across the layout. */
internal fun largeFolderCoveredCells(layout: HomeLayout, exceptFolderId: String? = null): Set<Int> = buildSet {
    for (folder in layout.folders) {
        if (!folder.large || folder.id == exceptFolderId) continue
        val anchor = layout.indexOfShortcut(folder.id) ?: continue
        addAll(largeFolderSatelliteCells(anchor))
    }
}

/** Maps all 4 global cell indices of every `large = true` folder back to its `folder.id`. */
internal fun largeFolderCellOwners(layout: HomeLayout): Map<Int, String> = buildMap {
    for (folder in layout.folders) {
        if (!folder.large) continue
        val anchor = layout.indexOfShortcut(folder.id) ?: continue
        put(anchor, folder.id)
        for (sat in largeFolderSatelliteCells(anchor)) {
            put(sat, folder.id)
        }
    }
}

/**
 * Expands [folderId] from 1x1 to 2x2 on its Home page, shifting any displaced 1x1 apps or 1x1 folders
 * cleanly forward into free visible cells (with zero lost items). Returns `null` if widgets or
 * other 2x2 folders leave no valid 2x2 region on that page.
 */
internal fun expandFolderMakingRoom(
    layout: HomeLayout,
    folderId: String,
    appRows: Int = MAX_APP_ROWS,
): HomeLayout? {
    val folder = layout.folder(folderId) ?: return null
    if (folder.large) return layout
    val currentAnchor = layout.indexOfShortcut(folderId) ?: return null
    val page = homeCellPage(currentAnchor)
    if (page < 0) return null

    val pageRows = visibleHomeRows(appRows)
    val local = homeCellLocal(currentAnchor)
    val startCol = local % GRID_COLUMNS
    val startRow = local / GRID_COLUMNS
    val (clampedCol, clampedRow) = clampLargeFolderAnchor(startCol, startRow, pageRows)

    val otherSatellites = largeFolderCoveredCells(layout, exceptFolderId = folderId)
    val otherLargeAnchors = layout.folders
        .filter { it.large && it.id != folderId }
        .mapNotNull { layout.indexOfShortcut(it.id) }
        .toSet()
    val widgetCells = layout.widgetPlacements.flatMapTo(mutableSetOf()) { it.coveredIndices() }
    val hardBlocked = widgetCells + otherSatellites + otherLargeAnchors

    // Build all candidate 2x2 anchors on this page ordered by distance from clampedCol/clampedRow.
    val candidates = buildList {
        for (r in 0..(pageRows - 2).coerceAtLeast(0)) {
            for (c in 0..(GRID_COLUMNS - 2).coerceAtLeast(0)) {
                add(c to r)
            }
        }
    }.sortedBy { (c, r) -> abs(c - clampedCol) + abs(r - clampedRow) }

    val chosen = candidates.firstOrNull { (c, r) ->
        largeFolderAnchorCells(page, c, r).none { it in hardBlocked }
    } ?: return null

    val chosenCells = largeFolderAnchorCells(page, chosen.first, chosen.second)
    val newAnchor = chosenCells.first()

    val nextSlots = layout.slots.toMutableList()
    while (nextSlots.size <= maxOf(currentAnchor, chosenCells.max())) nextSlots.add(null)

    // Remove the expanding folder from its old slot first.
    nextSlots[currentAnchor] = null

    // Collect displaced 1x1 shortcuts (never losing a single app or 1x1 folder!).
    val displaced = chosenCells.mapNotNull { idx ->
        nextSlots.getOrNull(idx)?.also { nextSlots[idx] = null }
    }

    // Place the enlarged folder anchor.
    nextSlots[newAnchor] = folderId

    val reservedAll = (widgetCells + otherSatellites + otherLargeAnchors + chosenCells).toMutableSet()

    // Put displaced 1x1 items back: prefer vacated currentAnchor (if free) or earliest free slot on this page, then overflow.
    var nextSearchStart = homeCellIndex(page, 0)
    val maxLimit = HOME_CELLS * (layout.pageCount + 2)
    for (item in displaced) {
        val reuseOld = if (currentAnchor !in reservedAll && nextSlots.getOrNull(currentAnchor) == null) currentAnchor else -1
        val targetSlot = if (reuseOld >= 0) {
            reuseOld
        } else {
            var probe = nextSearchStart
            while (probe < maxLimit && (probe in reservedAll || !homeCellShown(probe, appRows) || nextSlots.getOrNull(probe) != null)) {
                probe++
            }
            if (probe >= maxLimit) return null
            nextSearchStart = probe + 1
            probe
        }
        while (nextSlots.size <= targetSlot) nextSlots.add(null)
        nextSlots[targetSlot] = item
    }

    return layout.copy(
        slots = nextSlots.dropLastWhile { it == null },
        folders = layout.folders.map { if (it.id == folderId) it.copy(large = true) else it },
    )
}

/** Shrinks a 2x2 Large Folder back to a 1x1 tile at its anchor cell, freeing the 3 satellite cells. */
internal fun shrinkFolderTo1x1(layout: HomeLayout, folderId: String): HomeLayout {
    val folder = layout.folder(folderId) ?: return layout
    if (!folder.large) return layout
    return layout.copy(
        folders = layout.folders.map { if (it.id == folderId) it.copy(large = false) else it },
    )
}
