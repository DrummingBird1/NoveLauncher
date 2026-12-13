package com.ailauncher.app.domain.home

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

/** Forgets every page not in [keep]; also returns the widget ids that went with them. */
fun HomeLayout.withoutPagesExcept(keep: Set<String>): Pair<HomeLayout, List<Int>> {
    val (kept, dropped) = pages.entries.partition { it.key in keep }
    val widgetIds = dropped.flatMap { it.value }.mapNotNull { (it.content as? HomeContent.Widget)?.widgetId }
    return copy(pages = kept.associate { it.key to it.value }) to widgetIds
}

/** Puts each app not already on [zone] into the next free cell, as many as fit. */
fun HomeLayout.addApps(
    zone: String,
    apps: List<AppRef>,
): HomeLayout =
    apps.distinct().fold(this) { layout, app ->
        if (layout.items(zone).any { it.content == HomeContent.App(app) }) {
            layout
        } else {
            layout.add(zone, HomeContent.App(app)) ?: layout
        }
    }

/** Rows a built-in block takes when it is put back; all of them span the full width. */
val HomeBlock.defaultRows: Int
    get() =
        when (this) {
            HomeBlock.SEARCH -> 1
            HomeBlock.CLOCK, HomeBlock.SUGGESTIONS -> 2
        }

/** Built-in blocks that are on no page. */
fun HomeLayout.missingBlocks(): List<HomeBlock> {
    val present = pages.values.flatten().mapNotNull { (it.content as? HomeContent.Block)?.block }
    return HomeBlock.entries.filter { it !in present }
}
