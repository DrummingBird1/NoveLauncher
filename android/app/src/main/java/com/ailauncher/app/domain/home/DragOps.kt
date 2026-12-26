package com.ailauncher.app.domain.home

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
 * over it, else on the page [pageId].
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
): Landing {
    val toDock = dock != null && top + itemHeight / 2f >= dock.top
    val grid = if (toDock) dock!! else page
    val cellWidth = grid.width / columns
    val cellHeight = grid.height / grid.rows
    val x = left - grid.left
    val y = top - grid.top
    val (column, row) = dropCell(x, y, cellWidth, cellHeight, columns, grid.rows, item.spanX, item.spanY, rtl)
    return Landing(if (toDock) HomeLayout.DOCK else pageId, column, row, isSquarelyOnCell(x, y, cellWidth, cellHeight))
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

/** The nearest page that way that is a grid, passing over the others. [grids] says which pages are. */
fun nextGridPage(
    grids: List<Boolean>,
    from: Int,
    step: Int,
): Int? = generateSequence(from + step) { it + step }.takeWhile { it in grids.indices }.firstOrNull { grids[it] }
