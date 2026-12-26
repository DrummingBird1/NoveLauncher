package com.ailauncher.app.domain.home

/*
 * v20: several widgets or cards in one place, one of them in front. A stack is an ordinary item
 * with more in it, so everything that moves or sizes items treats it as one. Same rule as in
 * GridEngine: null means "refused".
 *
 * What to change is named by the entry itself and not by its position, since the layout can change
 * between opening the sheet and tapping. The entries of one stack are always different.
 */

const val MAX_STACK = 5

/** Everything in this place, in order. Never empty. */
val HomeItem.entries: List<HomeContent> get() = listOf(content) + stacked

/** This place with [entries] in it, at least one. The same card twice becomes one. */
fun HomeItem.withEntries(entries: List<HomeContent>): HomeItem {
    val kept = entries.distinct()
    return copy(content = kept.first(), stacked = kept.drop(1), autoChange = autoChange && kept.size > 1)
}

/** Search has the button of the home menu, and suggestions learn from having been seen: neither may be behind another. */
val HomeContent.isStackable: Boolean
    get() =
        when (this) {
            is HomeContent.Widget -> true
            is HomeContent.Block -> block != HomeBlock.SEARCH && block != HomeBlock.SUGGESTIONS
            is HomeContent.App, is HomeContent.Folder, is HomeContent.Shortcut -> false
        }

/**
 * Names an entry on screen. With the provider: after a restore, a new widget's id can be the one
 * an unavailable widget still has.
 */
val HomeContent.stackKey: String
    get() =
        when (this) {
            is HomeContent.Widget -> "w:$widgetId:$provider"
            is HomeContent.Block -> "b:$block"
            else -> toString()
        }

/** Everything on the pages and in the dock, also what is behind the front of a stack. */
internal fun HomeLayout.allContents(): List<HomeContent> = zones.flatMap { items(it) }.flatMap { it.entries }

/** For [sanitized]: only what may be in a stack, nothing twice and not too many. */
internal fun HomeItem.withSoundStack(): HomeItem =
    withEntries(if (content.isStackable) entries.filter { it.isStackable }.distinct().take(MAX_STACK) else listOf(content))

private fun HomeItem.joined(other: HomeItem): List<HomeContent>? =
    (entries + other.entries)
        .takeIf { all -> all.all { it.isStackable } && entries.none { it.isWaiting && it in other.entries } }
        ?.distinct()
        ?.takeIf { it.size <= MAX_STACK }

/** A place from an import that waits for the user to allow its widget. Two for the same widget look alike, and one would be lost. */
private val HomeContent.isWaiting: Boolean get() = this is HomeContent.Widget && widgetId == 0

/**
 * The item that [id], let go at [x], [y], joins: the one its middle is over. Exactly on an item of
 * its own size, only [squarely] joins; off to a side changes places, as with icons.
 */
fun HomeLayout.stackTarget(
    id: Long,
    zone: String,
    x: Int,
    y: Int,
    squarely: Boolean,
): HomeItem? {
    if (zone == HomeLayout.DOCK) return null
    val item = find(id)?.second ?: return null

    // In half cells, or the middle of an even size would be on the line between two items.
    fun middleInside(target: HomeItem) =
        2 * x + item.spanX in 2 * target.x + 1 until 2 * (target.x + target.spanX) &&
            2 * y + item.spanY in 2 * target.y + 1 until 2 * (target.y + target.spanY)
    val target = items(zone).firstOrNull { it.id != id && middleInside(it) } ?: return null
    val swaps = !squarely && target.x == x && target.y == y && target.spanX == item.spanX && target.spanY == item.spanY
    return target.takeIf { !swaps && it.joined(item) != null }
}

/** Puts all of [id] behind what is in [targetId], which grows to the larger size where there is room. */
fun HomeLayout.stackOnto(
    id: Long,
    targetId: Long,
): HomeLayout? {
    if (id == targetId) return null
    val item = find(id)?.second ?: return null
    val (zone, target) = find(targetId) ?: return null
    if (zone == HomeLayout.DOCK) return null
    val joined = target.joined(item) ?: return null
    val layout =
        remove(id)?.changeItem(targetId) { it.copy(autoChange = it.autoChange || item.autoChange).withEntries(joined) } ?: return null
    return layout.resize(targetId, maxOf(item.spanX, target.spanX), maxOf(item.spanY, target.spanY)) ?: layout
}

/** The items on the same page that could be one stack with [id]. */
fun HomeLayout.stackPartners(id: Long): List<HomeItem> {
    val (zone, item) = find(id) ?: return emptyList()
    if (zone == HomeLayout.DOCK) return emptyList()
    return items(zone).filter { it.id != id && it.joined(item) != null }
}

/**
 * Adds [content] at the end. One that is there already changes nothing and is not refused: whoever
 * adds a widget gives a refused one's id back, and here that id is in use.
 */
fun HomeLayout.addToStack(
    id: Long,
    content: HomeContent,
): HomeLayout? {
    val (zone, item) = find(id) ?: return null
    if (zone == HomeLayout.DOCK || !item.content.isStackable || !content.isStackable) return null
    if (content in item.entries) return this
    if (item.entries.size >= MAX_STACK) return null
    return changeItem(id) { it.withEntries(it.entries + content) }
}

/** Puts [new] in the place of [old], which may also be alone. */
fun HomeLayout.replaceEntry(
    id: Long,
    old: HomeContent,
    new: HomeContent,
): HomeLayout? {
    val item = find(id)?.second?.takeIf { old in it.entries } ?: return null
    if (item.stacked.isNotEmpty() && !new.isStackable) return null
    return changeItem(id) { it.withEntries(it.entries.map { entry -> if (entry == old) new else entry }) }
}

/** Moves an entry [by] places towards the end, or with a negative number towards the front. */
fun HomeLayout.moveInStack(
    id: Long,
    entry: HomeContent,
    by: Int,
): HomeLayout? {
    val entries = find(id)?.second?.entries ?: return null
    val from = entries.indexOf(entry)
    if (from < 0 || from + by !in entries.indices) return null
    return changeItem(id) { it.withEntries((entries - entry).toMutableList().apply { add(from + by, entry) }) }
}

/** Gives an entry a place of its own on the same page, as large as the stack if there is room. */
fun HomeLayout.takeFromStack(
    id: Long,
    entry: HomeContent,
): HomeLayout? {
    val (zone, item) = find(id) ?: return null
    val rest = removeFromStack(id, entry) ?: return null
    return sizesUpTo(item.spanX, item.spanY).firstNotNullOfOrNull { (w, h) -> rest.add(zone, entry, w, h) }
}

/** Null for the last one, which goes with the item: [remove]. */
fun HomeLayout.removeFromStack(
    id: Long,
    entry: HomeContent,
): HomeLayout? {
    val item = find(id)?.second?.takeIf { it.stacked.isNotEmpty() && entry in it.entries } ?: return null
    return changeItem(id) { it.withEntries(item.entries - entry) }
}

fun HomeLayout.setAutoChange(
    id: Long,
    on: Boolean,
): HomeLayout? {
    if (find(id)?.second?.stacked.isNullOrEmpty()) return null
    return changeItem(id) { it.copy(autoChange = on) }
}

private fun HomeLayout.changeItem(
    id: Long,
    change: (HomeItem) -> HomeItem,
): HomeLayout? {
    val (zone, item) = find(id) ?: return null
    return withItems(zone, items(zone).map { if (it.id == item.id) change(it) else it })
}
