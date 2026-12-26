package com.ailauncher.app.domain.home

import kotlin.math.floor

/** A grid as it is on screen, in pixels. The dock can show fewer [rows] than it has. */
data class DrawnGrid(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val rows: Int,
)

/** The cell a dragged item is over. [squarely]: see [isSquarelyOnCell]. */
data class Landing(
    val zone: String,
    val x: Int,
    val y: Int,
    val squarely: Boolean,
)

/**
 * Where [item] lands with its top-left corner at ([left], [top]): in the dock if its middle is
 * over it, on the page [dockZone] of it that shows, else on the page [pageId].
 */
fun HomeLayout.landing(
    item: HomeItem,
    left: Float,
    top: Float,
    itemHeight: Float,
    pageId: String,
    page: DrawnGrid,
    dock: DrawnGrid?,
    rtl: Boolean,
    dockZone: String = HomeLayout.DOCK,
): Landing {
    val toDock = dock != null && top + itemHeight / 2f >= dock.top
    val grid = if (toDock) dock else page
    val cellWidth = grid.width / columns
    val cellHeight = grid.height / grid.rows
    val x = left - grid.left
    val y = top - grid.top
    val (column, row) = dropCell(x, y, cellWidth, cellHeight, columns, grid.rows, item.spanX, item.spanY, rtl)
    return Landing(if (toDock) dockZone else pageId, column, row, isSquarelyOnCell(x, y, cellWidth, cellHeight))
}

/** Which way a finger at [x] asks the pages to move: 1 to the next, -1 to the previous, 0 not at an [edge]. */
fun edgeStep(
    x: Float,
    width: Float,
    edge: Float,
    rtl: Boolean,
): Int =
    when {
        x <= edge -> if (rtl) 1 else -1
        x >= width - edge -> if (rtl) -1 else 1
        else -> 0
    }

/**
 * How far the dock is from its place, in page widths, with the pager at [position] (1.5 is halfway
 * from the second page to the third): none between two grid pages, and next to a list it moves with
 * the grid page. Null where there is no dock.
 */
fun dockShift(
    position: Float,
    grids: List<Boolean>,
): Float? {
    val page = floor(position).toInt()
    val offset = position - page
    val here = grids.getOrNull(page) == true
    val next = grids.getOrNull(page + 1) == true
    return when {
        offset == 0f -> 0f.takeIf { here }
        here && next -> 0f
        here -> -offset
        next -> 1f - offset
        else -> null
    }
}

/** The nearest page that way that is a grid, passing over the others. [grids] says which pages are. */
fun nextGridPage(
    grids: List<Boolean>,
    from: Int,
    step: Int,
): Int? = generateSequence(from + step) { it + step }.takeWhile { it in grids.indices }.firstOrNull { grids[it] }
