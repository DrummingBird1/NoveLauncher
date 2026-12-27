package com.ailauncher.app.domain.home

/*
 * v20: a copy of a layout for a wide screen, see ScreenLayouts.kt. Everything is in the copy, on the page
 * it was on, and only the launcher's own blocks change their size.
 */

private const val STATUS_BAR_DP = 48
private const val LOWEST_ROW_DP = 56

/** Rows of a comfortable height under a status bar and over one dock row. By the shorter side, so it fits both ways. */
fun rowsThatFit(shortSideDp: Int): Int =
    ((shortSideDp - STATUS_BAR_DP) / LOWEST_ROW_DP - 1).coerceIn(HomeLayout.MIN_ROWS, HomeLayout.MAX_ROWS)

/**
 * As wide as a grid can be. With as many rows as before if they fit, and what was in the middle still
 * there; else in the fewest rows that hold every page. If none do, it scrolls as the layout did.
 */
fun HomeLayout.copyForScreen(rowsThatFit: Int): HomeLayout {
    val wide = copy(columns = HomeLayout.MAX_COLUMNS)
    val packed = (rowsThatFit until rows).firstNotNullOfOrNull { wide.copy(rows = it).packedPages(pages) }
    val arranged = packed?.stretched(from = columns) ?: wide.copy(pages = pages.mapValues { (_, items) -> items.map(::widened) })
    return dockZones.fold(arranged) { layout, zone -> layout.withItems(zone, dockInTheMiddle(items(zone))) }
}

private val HomeLayout.toTheMiddle: Int get() = (HomeLayout.MAX_COLUMNS - columns) / 2

/** A widget keeps its size, as what is the smallest or largest it works at isn't known here. */
private val HomeItem.isResizable: Boolean get() = entries.all { it is HomeContent.Block }

/** Nothing else is in the rows of an item as wide as the grid, so it can be stretched. */
private fun HomeLayout.widened(item: HomeItem): HomeItem =
    if (item.spanX == columns && item.isResizable) {
        item.copy(spanX = HomeLayout.MAX_COLUMNS)
    } else {
        item.copy(x = item.x + toTheMiddle)
    }

/** A block of the launcher as wide as the grid was is stretched again, unless something was put beside it. */
private fun HomeLayout.stretched(from: Int): HomeLayout =
    pages.keys.fold(this) { layout, page ->
        val items = layout.items(page)
        layout.withItems(
            page,
            items.map { item ->
                val alone = items.none { it.id != item.id && it.y < item.y + item.spanY && item.y < it.y + it.spanY }
                if (alone && item.spanX == from && item.isResizable) item.copy(x = 0, spanX = HomeLayout.MAX_COLUMNS) else item
            },
        )
    }

private val readingOrder = compareBy<HomeItem>({ it.y }, { it.x })

private fun HomeLayout.packedPages(from: Map<String, List<HomeItem>>): HomeLayout? {
    val empty = copy(pages = from.mapValues { emptyList() })
    return from.entries.fold(empty as HomeLayout?) { layout, (page, items) -> layout?.packed(page, items) }
}

private fun HomeLayout.packed(
    page: String,
    items: List<HomeItem>,
): HomeLayout? {
    val (icons, large) = items.sortedWith(readingOrder).partition { it.spanX == 1 && it.spanY == 1 }
    return (large + icons).fold(this as HomeLayout?) { layout, item -> layout?.placed(page, item) }
}

/** In the first free spot, a block of the launcher smaller if it has to be, but not under half of what it was. */
private fun HomeLayout.placed(
    page: String,
    item: HomeItem,
): HomeLayout? {
    val area = item.spanX * item.spanY
    val sizes =
        if (item.isResizable) sizesUpTo(item.spanX, item.spanY).filter { (w, h) -> w * h * 2 >= area } else listOf(item.spanX to item.spanY)
    return sizes.firstNotNullOfOrNull { (w, h) ->
        freeSpot(page, w, h)?.let { (x, y) -> withItems(page, items(page) + item.copy(x = x, y = y, spanX = w, spanY = h)) }
    }
}

/**
 * One page of the dock: in one row if that is wide enough, since height is what a wide screen lacks. Icons
 * go on in the second row; anything else that needs two rows stays arranged as it is.
 */
private fun HomeLayout.dockInTheMiddle(items: List<HomeItem>): List<HomeItem> {
    val inOrder = items.sortedWith(readingOrder)
    val width = inOrder.sumOf { it.spanX }
    if (width > HomeLayout.MAX_COLUMNS && !inOrder.all { it.isIcon() }) return items.map { it.copy(x = it.x + toTheMiddle) }
    return inOrder.chunked(HomeLayout.MAX_COLUMNS).flatMapIndexed { row, inRow ->
        val rowWidth = inRow.sumOf { it.spanX }
        var x = (HomeLayout.MAX_COLUMNS - rowWidth) / 2
        inRow.map { item -> item.copy(x = x, y = row).also { x += item.spanX } }
    }
}
