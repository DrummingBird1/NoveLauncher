package com.ailauncher.app.domain.home

import kotlin.math.abs

/**
 * v20: the layout with [id] at ([x], [y]) and the icons in its way moved aside: along the row to
 * the nearest gap, else each one to the nearest free cell. What can't move aside (a widget, the
 * clock) leaves the rules of [moveOrSwap]. Null when there is no room.
 */
fun HomeLayout.makeRoom(
    id: Long,
    zone: String,
    x: Int,
    y: Int,
): HomeLayout? {
    val (fromZone, item) = find(id) ?: return null
    val lifted = remove(id) ?: return null
    val target = item.copy(x = x, y = y)
    val inTheWay = lifted.items(zone).filter { it.overlaps(target) }
    if (inTheWay.isEmpty() || !inTheWay.all { it.isIcon() }) return moveOrSwap(id, zone, x, y)
    val emptied = (item.x to item.y).takeIf { fromZone == zone }
    // Only a single cell can push a row along; anything larger sends what it covers to free cells.
    val shifted = if (item.isIcon() && item.spanX == 1 && item.spanY == 1) lifted.shiftRow(zone, x, y, emptied) else null
    if (shifted != null) return shifted.withItems(zone, shifted.items(zone) + target)

    val cleared = lifted.withItems(zone, lifted.items(zone) - inTheWay.toSet())
    if (!cleared.fits(zone, target)) return null
    val start: HomeLayout? = cleared.withItems(zone, cleared.items(zone) + target)
    return inTheWay
        .sortedWith(compareBy({ it.y }, { it.x }))
        .fold(start) { layout, icon ->
            layout?.nearestFreeCell(zone, icon, emptied)?.let { (toX, toY) ->
                layout.withItems(zone, layout.items(zone) + icon.copy(x = toX, y = toY))
            }
        } ?: moveOrSwap(id, zone, x, y)
}

/**
 * The layout to preview while [id] is held there: null unless icons are in the way and can step aside.
 */
fun HomeLayout.roomPreview(
    id: Long,
    zone: String,
    x: Int,
    y: Int,
): HomeLayout? {
    val (_, item) = find(id) ?: return null
    val target = item.copy(x = x, y = y)
    val inTheWay = items(zone).filter { it.id != id && it.overlaps(target) }
    if (inTheWay.isEmpty() || !inTheWay.all { it.isIcon() }) return null
    return makeRoom(id, zone, x, y)?.let { around(id, it) }
}

/** Moves the icons between ([x], [y]) and the nearest gap in that row one cell towards the gap. */
private fun HomeLayout.shiftRow(
    zone: String,
    x: Int,
    y: Int,
    emptied: Pair<Int, Int>?,
): HomeLayout? {
    fun at(column: Int) = items(zone).firstOrNull { column in it.x until it.x + it.spanX && y in it.y until it.y + it.spanY }

    fun run(step: Int): List<HomeItem>? {
        val icons =
            generateSequence(x) { it + step }
                .takeWhile { it in 0 until columns }
                .map(::at)
                .takeWhile { it != null }
                .toList()
        val gap = x + step * icons.size
        return icons.filterNotNull().takeIf { gap in 0 until columns && icons.all { icon -> icon!!.isIcon() } }
    }
    val (step, icons) =
        listOf(-1, 1)
            .mapNotNull { step -> run(step)?.let { step to it } }
            .minWithOrNull(compareBy({ it.second.size }, { (x + it.first * it.second.size to y) != emptied }))
            ?: return null
    return withItems(zone, items(zone).map { if (it in icons) it.copy(x = it.x + step) else it })
}

/** The free cell nearest to [icon]; of two as near, the one the dragged item left, then the same row. */
private fun HomeLayout.nearestFreeCell(
    zone: String,
    icon: HomeItem,
    emptied: Pair<Int, Int>?,
): Pair<Int, Int>? =
    (0 until rowsIn(zone))
        .flatMap { y -> (0 until columns).map { x -> x to y } }
        .filter { (x, y) -> fits(zone, icon.copy(x = x, y = y)) }
        .minWithOrNull(compareBy({ (x, y) -> abs(x - icon.x) + abs(y - icon.y) }, { it != emptied }, { it.second != icon.y }))

/** What the pages show while [id] is held over a place the others made room for: it keeps its own cell, which has the gesture. */
fun HomeLayout.around(
    id: Long,
    made: HomeLayout,
): HomeLayout {
    val (zone, item) = find(id) ?: return this
    val others = made.remove(id) ?: return this
    return others.withItems(zone, others.items(zone) + item)
}
