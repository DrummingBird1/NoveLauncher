package com.ailauncher.app.domain.home

/*
 * v20: the dock has up to [MAX_DOCK_PAGES] pages, each a zone of its own. The first is
 * [HomeLayout.dock], as it always was; the others are in [HomeLayout.moreDock] and not in
 * [HomeLayout.pages], where they would become pages of the launcher.
 */

const val MAX_DOCK_PAGES = 3

fun dockZone(page: Int): String = if (page == 0) HomeLayout.DOCK else "${HomeLayout.DOCK}${page + 1}"

/** Which page of the dock [zone] is; null for a page of the launcher. */
fun dockPage(zone: String): Int? {
    if (!zone.startsWith(HomeLayout.DOCK)) return null
    val number = zone.removePrefix(HomeLayout.DOCK)
    return if (number.isEmpty()) 0 else number.toIntOrNull()?.minus(1)?.takeIf { it > 0 }
}

fun isDock(zone: String): Boolean = dockPage(zone) != null

val HomeLayout.dockZones: List<String> get() = List(moreDock.size + 1, ::dockZone)

/** How many rows of the dock hold something, on the fullest of its pages: the dock is as tall on all of them. */
fun HomeLayout.usedDockRows(): Int = dockZones.flatMap(::items).maxOfOrNull { it.y + it.spanY } ?: 0

/**
 * The pages with something on them that isn't [hidden]: a blank page would tell that something is.
 * While [arranging] all, and an empty one after the last, to drop on.
 */
fun HomeLayout.shownDockZones(
    arranging: Boolean,
    hidden: (HomeItem) -> Boolean = { false },
): List<String> {
    if (!arranging) return dockZones.filterNot { items(it).all(hidden) }.ifEmpty { listOf(HomeLayout.DOCK) }
    val used = dockZones.indexOfLast { items(it).isNotEmpty() } + 1
    return List((used + 1).coerceAtMost(MAX_DOCK_PAGES), ::dockZone)
}

/** Every page there is or could be. */
private val allDockZones = List(MAX_DOCK_PAGES, ::dockZone)

/** Where something from [zone] may go when it has no room there: on a further page of the dock, but on no other page. */
internal fun nextZones(zone: String): List<String> {
    val page = dockPage(zone) ?: return listOf(zone)
    return allDockZones.drop(page).ifEmpty { allDockZones }
}

/** On the first page with room, which can be a new one. Null when all are full. */
fun HomeLayout.pinToDock(content: HomeContent): HomeLayout? = allDockZones.firstNotNullOfOrNull { add(it, content) }

fun HomeLayout.hasRoomInDock(): Boolean = allDockZones.any { freeSpot(it) != null }

/** Moves an item to the dock, for people who can't drag it there: whole on any page, before smaller on the first. */
fun HomeLayout.moveToDock(id: Long): HomeLayout? {
    val (zone, item) = find(id) ?: return null
    if (isDock(zone)) return null
    return sizesUpTo(item.spanX, item.spanY.coerceAtMost(HomeLayout.DOCK_ROWS)).firstNotNullOfOrNull { (w, h) ->
        val sized = withItems(zone, items(zone).map { if (it.id == id) it.copy(spanX = w, spanY = h) else it })
        allDockZones.firstNotNullOfOrNull { sized.moveToPage(id, it) }
    }
}
