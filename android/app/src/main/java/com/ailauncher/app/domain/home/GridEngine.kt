package com.ailauncher.app.domain.home

/*
 * Pure grid editing. Every function returns a new layout, or null when the change can't be
 * made (no room, outside the grid, unknown id). Nothing here ever drops an item except
 * [remove], so a refused edit leaves the screen exactly as it was.
 */

fun HomeItem.overlaps(other: HomeItem): Boolean =
    x < other.x + other.spanX &&
        other.x < x + spanX &&
        y < other.y + other.spanY &&
        other.y < y + spanY

/** True when [item] lies inside [zone]'s grid and covers no other item (its own id aside). */
fun HomeLayout.fits(
    zone: String,
    item: HomeItem,
): Boolean =
    item.x >= 0 &&
        item.y >= 0 &&
        item.spanX >= 1 &&
        item.spanY >= 1 &&
        item.x + item.spanX <= columns &&
        item.y + item.spanY <= rowsIn(zone) &&
        (dockPage(zone)?.let { it < MAX_DOCK_PAGES && item.isDockable() } ?: true) &&
        items(zone).none { it.id != item.id && it.overlaps(item) }

/** One cell that is an app, a folder or a shortcut. */
fun HomeItem.isIcon(): Boolean =
    spanX == 1 &&
        spanY == 1 &&
        (content is HomeContent.App || content is HomeContent.Folder || content is HomeContent.Shortcut)

/**
 * v20: the dock takes icons, and widgets and blocks up to its own height. No stacks: a swipe up on
 * the dock is the launcher's.
 */
fun HomeItem.isDockable(): Boolean =
    stacked.isEmpty() &&
        (isIcon() || (spanY <= HomeLayout.DOCK_ROWS && (content is HomeContent.Widget || content is HomeContent.Block)))

/** First free rectangle of the given size, row by row from the top-left, as (x, y). */
fun HomeLayout.freeSpot(
    zone: String,
    spanX: Int = 1,
    spanY: Int = 1,
): Pair<Int, Int>? {
    val taken = items(zone)
    for (y in 0..rowsIn(zone) - spanY) {
        for (x in 0..columns - spanX) {
            val probe = HomeItem(id = 0, x = x, y = y, spanX = spanX, spanY = spanY, content = HomeContent.Block(HomeBlock.SEARCH))
            if (taken.none { it.overlaps(probe) }) return x to y
        }
    }
    return null
}

/**
 * Adds [content] to [zone], at [at] when given, otherwise in the first free spot.
 * The new item's id is `nextId` of the receiver.
 */
fun HomeLayout.add(
    zone: String,
    content: HomeContent,
    spanX: Int = 1,
    spanY: Int = 1,
    at: Pair<Int, Int>? = null,
): HomeLayout? {
    val (x, y) = at ?: freeSpot(zone, spanX, spanY) ?: return null
    val item = HomeItem(id = nextId, x = x, y = y, spanX = spanX, spanY = spanY, content = content)
    if (!fits(zone, item)) return null
    return withItems(zone, items(zone) + item).copy(nextId = nextId + 1)
}

/** Moves an item, possibly to another page or into/out of the dock. */
fun HomeLayout.move(
    id: Long,
    toZone: String,
    x: Int,
    y: Int,
): HomeLayout? {
    val (fromZone, item) = find(id) ?: return null
    val moved = item.copy(x = x, y = y)
    if (!fits(toZone, moved)) return null
    return withItems(fromZone, items(fromZone) - item).let { it.withItems(toZone, it.items(toZone) + moved) }
}

/**
 * Changes an item's size in place. A size that would stick out past the right or bottom
 * edge shifts the item left/up instead of being refused.
 */
fun HomeLayout.resize(
    id: Long,
    spanX: Int,
    spanY: Int,
): HomeLayout? {
    val (zone, item) = find(id) ?: return null
    if (spanX !in 1..columns || spanY !in 1..rowsIn(zone)) return null
    val resized =
        item.copy(
            x = item.x.coerceAtMost(columns - spanX),
            y = item.y.coerceAtMost(rowsIn(zone) - spanY),
            spanX = spanX,
            spanY = spanY,
        )
    if (!fits(zone, resized)) return null
    return withItems(zone, items(zone).map { if (it.id == id) resized else it })
}

/** Replaces what an item shows, keeping its place. For folder edits; one of a stack goes through [replaceEntry]. */
fun HomeLayout.replaceContent(
    id: Long,
    content: HomeContent,
): HomeLayout? {
    val (zone, item) = find(id) ?: return null
    return withItems(zone, items(zone).map { if (it.id == id) item.copy(content = content) else it })
}

fun HomeLayout.remove(id: Long): HomeLayout? {
    val (zone, item) = find(id) ?: return null
    return withItems(zone, items(zone) - item)
}

/**
 * Changes the grid size. Items that still fit keep their place, the rest move to the first
 * free spot on their own page (shrunk to the new width/height if needed), or from a full page
 * of the dock to its next one. Null when some
 * item can't be placed at all, so the caller can keep the current size.
 */
fun HomeLayout.regrid(
    newColumns: Int,
    newRows: Int,
): HomeLayout? {
    if (newColumns !in HomeLayout.MIN_COLUMNS..HomeLayout.MAX_COLUMNS) return null
    if (newRows !in HomeLayout.MIN_ROWS..HomeLayout.MAX_ROWS) return null
    var result = copy(columns = newColumns, rows = newRows, pages = emptyMap(), dock = emptyList(), moreDock = emptyList())
    val toMove = mutableListOf<Pair<String, HomeItem>>()
    for (zone in zones) {
        // Reading order, so items that have to move keep their relative order.
        val (staying, moving) =
            items(zone)
                .sortedWith(compareBy({ it.y }, { it.x }))
                .partition { it.x + it.spanX <= newColumns && it.y + it.spanY <= result.rowsIn(zone) }
        result = result.withItems(zone, staying)
        toMove += moving.map { zone to it }
    }
    for ((zone, item) in toMove) result = result.placeNear(zone, item) ?: return null
    return result
}

/** Puts [item] in the first free spot of [zone], or of the dock's further pages if that is where it was. */
private fun HomeLayout.placeNear(
    zone: String,
    item: HomeItem,
): HomeLayout? {
    val spanX = item.spanX.coerceIn(1, columns)
    val spanY = item.spanY.coerceIn(1, rowsIn(zone))
    return nextZones(zone).firstNotNullOfOrNull { to ->
        val (x, y) = freeSpot(to, spanX, spanY) ?: return@firstNotNullOfOrNull null
        val moved = item.copy(x = x, y = y, spanX = spanX, spanY = spanY)
        if (fits(to, moved)) withItems(to, items(to) + moved) else null
    }
}

/**
 * A layout from disk or a backup made safe to draw: grid size within limits, unique ids,
 * nothing overlapping or outside its grid. Misplaced items move to a free spot; only what
 * has no room at all, or an empty folder, is left out. A sound layout comes back unchanged.
 */
fun HomeLayout.sanitized(): HomeLayout {
    var result =
        copy(
            columns = columns.coerceIn(HomeLayout.MIN_COLUMNS, HomeLayout.MAX_COLUMNS),
            rows = rows.coerceIn(HomeLayout.MIN_ROWS, HomeLayout.MAX_ROWS),
            pages = pages.mapValues { emptyList() },
            dock = emptyList(),
            moreDock = emptyList(),
        )
    val used = mutableSetOf<Long>()
    var next = maxOf(nextId, (zones.flatMap { items(it) }.maxOfOrNull { it.id } ?: 0) + 1)
    val misplaced = mutableListOf<Pair<String, HomeItem>>()
    for (zone in zones) {
        for (original in items(zone)) {
            val content =
                when (val c = original.content) {
                    is HomeContent.Folder -> {
                        val apps = c.apps.distinctApps()
                        when (apps.size) {
                            0 -> continue
                            1 -> HomeContent.App(apps.single())
                            else -> c.copy(apps = apps)
                        }
                    }

                    else -> {
                        c
                    }
                }
            val id = if (original.id > 0 && used.add(original.id)) original.id else next++.also { used.add(it) }
            val item = original.copy(id = id, content = content).withSoundStack()
            if (result.fits(zone, item)) {
                result = result.withItems(zone, result.items(zone) + item)
            } else {
                misplaced += zone to item
            }
        }
    }
    // After every well-placed item has claimed its cells, so a bad one can't push a good one.
    for ((zone, item) in misplaced) result = result.placeNear(zone, item) ?: result
    return result.copy(nextId = next)
}
