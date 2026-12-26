package com.ailauncher.app.domain.home

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * What edit mode does on top of GridEngine. Same rule: null means "refused", and the
 * screen stays as it was.
 */

/**
 * Moves an item to a cell. Dropping it exactly onto an item of the same size swaps the two,
 * which is the only way to reorder a row or a dock that is full.
 */
fun HomeLayout.moveOrSwap(
    id: Long,
    toZone: String,
    x: Int,
    y: Int,
): HomeLayout? {
    move(id, toZone, x, y)?.let { return it }
    val (fromZone, item) = find(id) ?: return null
    val other =
        items(toZone).firstOrNull {
            it.id != id && it.x == x && it.y == y && it.spanX == item.spanX && it.spanY == item.spanY
        } ?: return null
    val lifted = remove(id)?.remove(other.id) ?: return null
    val dragged = item.copy(x = x, y = y)
    if (!lifted.fits(toZone, dragged)) return null
    val placed = lifted.withItems(toZone, lifted.items(toZone) + dragged)
    val displaced = other.copy(x = item.x, y = item.y)
    if (!placed.fits(fromZone, displaced)) return null
    return placed.withItems(fromZone, placed.items(fromZone) + displaced)
}

/**
 * Moves an item one step towards ([dx], [dy]), for people who can't drag it: to the nearest
 * cell that way that takes it, passing over what can't change places with it. Null when
 * there is none.
 */
fun HomeLayout.nudge(
    id: Long,
    dx: Int,
    dy: Int,
): HomeLayout? {
    val (zone, item) = find(id) ?: return null
    return generateSequence(item.x + dx to item.y + dy) { (x, y) -> x + dx to y + dy }
        .takeWhile { (x, y) -> x >= 0 && y >= 0 && x + item.spanX <= columns && y + item.spanY <= rowsIn(zone) }
        .firstNotNullOfOrNull { (x, y) -> moveOrSwap(id, zone, x, y) }
}

/** Moves an item to the first free spot of another page, for people who can't drag it there. Null when there is none. */
fun HomeLayout.moveToPage(
    id: Long,
    pageId: String,
): HomeLayout? {
    val item = find(id)?.second ?: return null
    val (x, y) = freeSpot(pageId, item.spanX, item.spanY) ?: return null
    return move(id, pageId, x, y)
}

/** The same into the dock, as large as there is room for. */
fun HomeLayout.moveToDock(id: Long): HomeLayout? {
    val (zone, item) = find(id) ?: return null
    if (zone == HomeLayout.DOCK) return null
    return sizesUpTo(item.spanX, item.spanY.coerceAtMost(HomeLayout.DOCK_ROWS)).firstNotNullOfOrNull { (w, h) ->
        withItems(zone, items(zone).map { if (it.id == id) it.copy(spanX = w, spanY = h) else it }).moveToPage(id, HomeLayout.DOCK)
    }
}

/** The logical cell under a dragged item's top-left corner, kept inside the grid. */
fun dropCell(
    leftPx: Float,
    topPx: Float,
    cellWidth: Float,
    cellHeight: Float,
    columns: Int,
    rows: Int,
    spanX: Int,
    spanY: Int,
    rtl: Boolean,
): Pair<Int, Int> {
    val fromLeft = (leftPx / cellWidth).roundToInt().coerceIn(0, (columns - spanX).coerceAtLeast(0))
    val y = (topPx / cellHeight).roundToInt().coerceIn(0, (rows - spanY).coerceAtLeast(0))
    // Right-to-left grids count columns from the right edge.
    val x = if (rtl) (columns - spanX - fromLeft).coerceAtLeast(0) else fromLeft
    return x to y
}

/**
 * Whether a drop landed squarely on a cell, not between two. Squarely onto an icon means
 * "into a folder with it"; off to a side means "change places".
 */
fun isSquarelyOnCell(
    leftPx: Float,
    topPx: Float,
    cellWidth: Float,
    cellHeight: Float,
): Boolean {
    fun off(
        position: Float,
        cell: Float,
    ) = abs(position / cell - (position / cell).roundToInt())

    // Past the grid's start it is not on any cell, however round the number.
    return leftPx >= -cellWidth * SQUARE_DROP && topPx >= -cellHeight * SQUARE_DROP &&
        off(leftPx, cellWidth) <= SQUARE_DROP && off(topPx, cellHeight) <= SQUARE_DROP
}

private const val SQUARE_DROP = 0.25f

/** Whether [pageId], or the dock under it, has the search block, and with it a button for the home menu. */
fun HomeLayout.hasSearchBlock(pageId: String): Boolean =
    (items(pageId) + dock).any {
        (it.content as? HomeContent.Block)?.block ==
            HomeBlock.SEARCH
    }

/** The other single-cell icon at [x], [y] that [id] could be dropped into. */
fun HomeLayout.folderTarget(
    id: Long,
    zone: String,
    x: Int,
    y: Int,
): HomeItem? {
    fun HomeItem.joins() = isIcon() && content !is HomeContent.Shortcut
    if (find(id)?.second?.joins() != true) return null
    return items(zone).firstOrNull {
        it.id != id && it.x == x && it.y == y && it.joins()
    }
}

/** What letting go of a dragged item does: into a folder or a stack, else move or swap. */
fun HomeLayout.drop(
    id: Long,
    zone: String,
    x: Int,
    y: Int,
    squarely: Boolean,
    newFolderName: String,
): HomeLayout? {
    if (squarely) {
        folderTarget(id, zone, x, y)?.let { target ->
            combine(id, target.id, newFolderName)?.let { return it }
        }
    }
    stackTarget(id, zone, x, y, squarely)?.let { return stackOnto(id, it.id) }
    val sized = if (zone == HomeLayout.DOCK) lowEnoughForDock(id) else this
    return sized.moveOrSwap(id, zone, x, y)
}

/** Dropped on the dock, a widget or block too tall for it becomes as tall as it is. */
private fun HomeLayout.lowEnoughForDock(id: Long): HomeLayout {
    val (zone, item) = find(id) ?: return this
    if (item.stacked.isNotEmpty() || item.spanY <= HomeLayout.DOCK_ROWS) return this
    return withItems(zone, items(zone).map { if (it.id == id) it.copy(spanY = HomeLayout.DOCK_ROWS) else it })
}

/** The size a resize drag of [delta] pixels asks for. */
fun spanAfterDrag(
    start: Int,
    delta: Float,
    cell: Float,
    max: Int,
): Int = (start + (delta / cell).roundToInt()).coerceIn(1, max)

/** Takes an uninstalled app off the pages, the dock and every folder. */
fun HomeLayout.withoutApp(
    packageName: String,
    userSerial: Long,
): HomeLayout {
    fun AppRef.gone() = this.packageName == packageName && this.userSerial == userSerial

    fun clean(items: List<HomeItem>): List<HomeItem> =
        items.mapNotNull { item ->
            when (val c = item.content) {
                is HomeContent.App -> {
                    item.takeUnless { c.app.gone() }
                }

                is HomeContent.Folder -> {
                    item.copy(content = c.copy(apps = c.apps.filterNot { it.gone() }))
                }

                is HomeContent.Shortcut -> {
                    item.takeUnless { c.packageName == packageName && c.userSerial == userSerial }
                }

                else -> {
                    item
                }
            }
        }
    // sanitized() turns a folder left with one app into that app, and drops an empty one.
    return copy(pages = pages.mapValues { clean(it.value) }, dock = clean(dock)).sanitized()
}

/** Forgets every page not in [keep]. */
fun HomeLayout.withoutPagesExcept(keep: Set<String>): HomeLayout = copy(pages = pages.filterKeys { it in keep })

/** Puts each app not already on [zone] into the next free cell, as many as fit. */
fun HomeLayout.addApps(
    zone: String,
    apps: List<AppRef>,
): HomeLayout =
    apps.distinct().fold(this) { layout, app ->
        if (layout.holds(zone, app)) {
            layout
        } else {
            layout.add(zone, HomeContent.App(app)) ?: layout
        }
    }

/** Whether [zone] has an icon of its own for [app]. */
fun HomeLayout.holds(
    zone: String,
    app: AppRef,
): Boolean = items(zone).any { (it.content as? HomeContent.App)?.app?.sameApp(app) == true }

/** Cells a widget needs along one side to get at least [minDp]. */
fun widgetSpan(
    minDp: Float,
    cellDp: Float,
    max: Int,
): Int = ceil(minDp / cellDp).toInt().coerceIn(1, max)

/**
 * The sizes to try for a new item wanting [spanX] by [spanY], largest area first and, at
 * the same area, the squarer then wider one, so a crowded page doesn't leave it a one-cell sliver.
 */
fun sizesUpTo(
    spanX: Int,
    spanY: Int,
): List<Pair<Int, Int>> =
    (1..spanX)
        .flatMap { w -> (1..spanY).map { h -> w to h } }
        .sortedWith(
            compareByDescending<Pair<Int, Int>> {
                it.first * it.second
            }.thenByDescending { minOf(it.first, it.second) }.thenByDescending { it.first },
        )

/** Rows a built-in block takes when it is put back; all of them span the full width. */
val HomeBlock.defaultRows: Int
    get() =
        when (this) {
            HomeBlock.SEARCH, HomeBlock.BATTERY -> 1
            HomeBlock.CLOCK, HomeBlock.SUGGESTIONS, HomeBlock.MUSIC, HomeBlock.WEATHER, HomeBlock.AGENDA -> 2
        }

/** Built-in blocks that are nowhere on the home screen. */
fun HomeLayout.missingBlocks(): List<HomeBlock> {
    val present = allContents().mapNotNull { (it as? HomeContent.Block)?.block }
    return HomeBlock.entries.filter { it !in present }
}
