package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.home.AppRole.BROWSER
import com.ailauncher.app.domain.home.AppRole.CALENDAR
import com.ailauncher.app.domain.home.AppRole.CAMERA
import com.ailauncher.app.domain.home.AppRole.MAIL
import com.ailauncher.app.domain.home.AppRole.MESSAGES
import com.ailauncher.app.domain.home.AppRole.PHONE
import com.ailauncher.app.domain.home.AppRole.PHOTOS
import com.ailauncher.app.domain.home.HomeBlock.AGENDA
import com.ailauncher.app.domain.home.HomeBlock.BATTERY
import com.ailauncher.app.domain.home.HomeBlock.CLOCK
import com.ailauncher.app.domain.home.HomeBlock.MUSIC
import com.ailauncher.app.domain.home.HomeBlock.SEARCH
import com.ailauncher.app.domain.home.HomeBlock.SUGGESTIONS
import com.ailauncher.app.domain.home.HomeBlock.WEATHER
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.RankedApp

/*
 * v20: ready-made home screens, filled with the apps that are on this phone. A template is a
 * list of bands from top to bottom. The grid's height decides how many of them fit and how
 * tall they get, and every row of icons is filled, so no screen is left with a hole.
 */

/** The phone's own choice for an everyday job, such as the default dialer. */
enum class AppRole { PHONE, MESSAGES, BROWSER, CAMERA, MAIL, CALENDAR, PHOTOS }

/** The apps a template may use, the most useful first. Built by [templateApps]. */
data class TemplateApps(
    val ranked: List<SuggestionCandidate>,
    val roles: Map<AppRole, AppRef>,
)

/**
 * One horizontal strip. Bands with a higher [rank] are left out first on a short screen and
 * grow last on a tall one. No [blocks] means a strip of icons and folders.
 */
internal class Band(
    val rank: Int,
    val rows: IntRange,
    vararg val blocks: HomeBlock,
)

/**
 * @property columns the grid width it is designed for.
 * @property icons how many single apps of each kind stand before the folders.
 * @property folders the folders it prefers; others follow if there is room.
 */
enum class HomeTemplate(
    val columns: Int,
    internal val bands: List<Band>,
    internal val dock: List<AppRole>,
    internal val icons: Map<FolderGroup, Int> = emptyMap(),
    internal val folders: List<FolderGroup> = emptyList(),
) {
    /** A big clock, a search bar and four apps. */
    CALM(
        columns = 4,
        bands = listOf(Band(1, 2..3, CLOCK), Band(2, 1..1, SEARCH)),
        dock = listOf(PHONE, MESSAGES, BROWSER, CAMERA),
    ),

    /** The day's meetings, with work apps under them. */
    WORK(
        columns = 5,
        bands =
            listOf(
                Band(1, 2..2, CLOCK),
                Band(2, 1..1, SEARCH),
                Band(3, 1..3, AGENDA),
                Band(4, 1..2),
            ),
        dock = listOf(PHONE, MESSAGES, MAIL, CALENDAR, BROWSER),
        icons = mapOf(FolderGroup.WORK to 3, FolderGroup.COMMUNICATION to 2),
        folders =
            listOf(FolderGroup.WORK, FolderGroup.COMMUNICATION, FolderGroup.MONEY, FolderGroup.AI_CREATIVE, FolderGroup.TOOLS),
    ),

    /** Weather, plans and the people apps, on a roomy grid. */
    FAMILY(
        columns = 4,
        bands =
            listOf(
                Band(1, 2..2, CLOCK),
                Band(4, 1..2, WEATHER),
                Band(5, 1..2, AGENDA),
                Band(3, 1..1, SEARCH),
                Band(2, 1..2),
            ),
        dock = listOf(PHONE, MESSAGES, CAMERA, PHOTOS),
        icons = mapOf(FolderGroup.COMMUNICATION to 2, FolderGroup.TRANSPORT to 1, FolderGroup.SHOPPING to 1),
        folders =
            listOf(FolderGroup.COMMUNICATION, FolderGroup.ENTERTAINMENT, FolderGroup.GAMES, FolderGroup.SHOPPING, FolderGroup.HEALTH),
    ),

    /** Every block and a folder for every kind of app. */
    EVERYTHING(
        columns = 5,
        bands =
            listOf(
                Band(1, 2..2, CLOCK),
                Band(5, 1..1, WEATHER, BATTERY),
                Band(2, 1..1, SEARCH),
                Band(4, 1..2, SUGGESTIONS),
                Band(6, 1..1, MUSIC),
                Band(3, 1..2),
            ),
        dock = listOf(PHONE, MESSAGES, BROWSER, CAMERA, PHOTOS),
        folders = FolderGroup.entries,
    ),
}

/**
 * What a template may put on the screen, out of [ranked] (the most useful first). Leaves out
 * [excluded] packages (hidden, in the private folder or locked) and every profile but the
 * personal one: a paused work profile would leave holes, and Private Space stays private.
 *
 * @param roles for each job, the user's default app, or every app that can do it if there is none.
 */
fun templateApps(
    ranked: List<RankedApp>,
    roles: Map<AppRole, Set<String>>,
    excluded: Set<String>,
): TemplateApps {
    val usable = ranked.map { it.app }.filter { it.profile == AppProfile.PERSONAL && it.packageName !in excluded }
    return TemplateApps(
        ranked = usable.map { SuggestionCandidate(it.ref, it.category) },
        roles = roles.mapNotNull { (role, names) -> usable.firstOrNull { it.packageName in names }?.let { role to it.ref } }.toMap(),
    )
}

/**
 * This layout with [template] in place of the home page and the dock. The user's other pages stay
 * as they are: the grid takes the template's width only if nothing on them has to move for it.
 */
fun HomeLayout.withTemplate(
    template: HomeTemplate,
    apps: TemplateApps,
    folderName: (FolderGroup) -> String,
): HomeLayout {
    val home = LauncherPage.HOME.id
    val others = copy(pages = pages - home, dock = emptyList(), moreDock = emptyList())
    val fits = others.pages.values.all { items -> items.all { it.x + it.spanX <= template.columns } }
    var result = (if (fits) others.copy(columns = template.columns) else others).withItems(home, emptyList())
    val width = result.columns

    val dock = dockApps(template, apps, width)
    dock.forEachIndexed { x, app -> result = result.add(HomeLayout.DOCK, HomeContent.App(app), at = x to 0) ?: result }

    val mostCells = template.bands.filter { it.blocks.isEmpty() }.sumOf { it.rows.last } * width
    val cells = cells(template, apps, taken = dock, count = mostCells, folderName)
    // A second row of icons only if there is enough to fill it.
    val rowsOfCells = if (cells.size < width) minOf(cells.size, 1) else cells.size / width
    val heights = fitBands(template.bands.map { it.fillable(rowsOfCells) }, rows)

    // Rows to spare stay empty above the last band, so it sits next to the dock and the thumb.
    var y = 0
    template.bands.forEachIndexed { i, band ->
        if (i == template.bands.lastIndex) y = rows - heights[i]
        if (heights[i] > 0) result = result.addBand(band, y, heights[i], cells)
        y += heights[i]
    }
    return result
}

private fun Band.fillable(rowsOfCells: Int): Band =
    when {
        blocks.isNotEmpty() -> this
        rowsOfCells == 0 -> Band(rank, IntRange.EMPTY)
        else -> Band(rank, rows.first..minOf(rows.last, rowsOfCells))
    }

/** Each band's height in a grid of [rows]: the least important are dropped until the rest fit, then all grow in turn. */
internal fun fitBands(
    bands: List<Band>,
    rows: Int,
): List<Int> {
    val byRank = bands.indices.filter { !bands[it].rows.isEmpty() }.sortedBy { bands[it].rank }
    val heights = IntArray(bands.size)
    var left = rows
    for (i in byRank) {
        if (bands[i].rows.first > left) continue
        heights[i] = bands[i].rows.first
        left -= heights[i]
    }
    while (left > 0) {
        val growing = byRank.filter { heights[it] in 1 until bands[it].rows.last }.take(left)
        if (growing.isEmpty()) break
        growing.forEach { heights[it]++ }
        left -= growing.size
    }
    return heights.toList()
}

private fun HomeLayout.addBand(
    band: Band,
    y: Int,
    height: Int,
    cells: List<HomeContent>,
): HomeLayout {
    val home = LauncherPage.HOME.id
    if (band.blocks.isEmpty()) {
        return cells.take(height * columns).foldIndexed(this) { i, layout, content ->
            layout.add(home, content, at = i % columns to y + i / columns) ?: layout
        }
    }
    // Blocks that share a strip: the first takes the bigger part.
    var x = 0
    var result = this
    band.blocks.forEachIndexed { i, block ->
        val left = columns - x
        val blocksLeft = band.blocks.size - i
        val span = (left + blocksLeft - 1) / blocksLeft
        result = result.add(home, HomeContent.Block(block), span, height, at = x to y) ?: result
        x += span
    }
    return result
}

/** The template's everyday apps; the next best ones stand in for what this phone doesn't have. */
private fun dockApps(
    template: HomeTemplate,
    apps: TemplateApps,
    width: Int,
): List<AppRef> {
    val chosen = template.dock.mapNotNull { apps.roles[it] }.distinctApps()
    return (chosen + apps.others(chosen).map { it.app }).take(width)
}

/** Up to [count] icons and folders: the template's own first, then single apps until the last row is full. */
private fun cells(
    template: HomeTemplate,
    apps: TemplateApps,
    taken: List<AppRef>,
    count: Int,
    folderName: (FolderGroup) -> String,
): List<HomeContent> {
    val free = apps.others(taken)
    val icons = template.icons.flatMap { (group, most) -> free.filter { it.group == group }.take(most) }.map { it.app }
    val folders =
        suggestFolders(apps.ranked, (taken + icons).toSet())
            .sortedBy { folder -> template.folders.indexOf(folder.group).takeIf { it >= 0 } ?: Int.MAX_VALUE }
            .take((count - icons.size).coerceAtLeast(0))
    val singles = apps.others(taken + icons + folders.flatMap { it.apps })
    return (
        icons.map { HomeContent.App(it) } +
            folders.map { HomeContent.Folder(folderName(it.group), it.apps) } +
            singles.map { HomeContent.App(it.app) }
    ).take(count)
}

private val SuggestionCandidate.group: FolderGroup? get() = folderGroupOf(app.packageName, category)

/** The apps not in [taken], those with a clear purpose before system tools and the like. */
private fun TemplateApps.others(taken: List<AppRef>): List<SuggestionCandidate> =
    ranked.filter { candidate -> taken.none { it.sameApp(candidate.app) } }.sortedBy { it.group == null }
