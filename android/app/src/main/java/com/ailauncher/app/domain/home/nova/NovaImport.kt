package com.ailauncher.app.domain.home.nova

import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.MAX_DOCK_PAGES
import com.ailauncher.app.domain.home.dockZone
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.home.sameApp
import com.ailauncher.app.domain.home.sizesUpTo
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.ProfileState
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * v20: a Nova Launcher home screen as a layout of ours. Pure: what the phone has comes in as
 * [NovaPhone], and nothing is dropped without being counted in [NovaReport].
 */

/** What this phone has that a backup can be matched with. */
data class NovaPhone(
    val apps: List<AppInfo>,
    val profiles: List<ProfileState> = emptyList(),
    /** Packages the user hid or keeps in the personal zone. Their names must not come up. */
    val hidden: Set<String> = emptySet(),
    /** The personal profile's widgets, as flattened component names. */
    val widgets: Set<String> = emptySet(),
    /** Only the default home app may use the shortcuts of other apps. */
    val canPin: Boolean = false,
    /** The launcher's pages with a grid, Home first. They are used before new ones are added. */
    val pages: List<String> = listOf(LauncherPage.HOME.id),
    /** Ids a new page can't have, since some layout already keeps things under them. */
    val takenPages: Set<String> = emptySet(),
    /** For a folder that has no name in Nova. */
    val folderName: String = "",
    /** This launcher. It isn't among [apps], and its icon has no place on its own home screen. */
    val ownPackage: String? = null,
    /** The number of the user it runs for. Only the phone's first user has 0. */
    val ownSerial: Long = 0,
)

/** Why something in the backup is not in the new layout. */
enum class NovaSkip {
    /** The only reason that comes with names, see [NovaReport.missingApps]. */
    NOT_INSTALLED,

    /** Hidden here, in the personal zone, or perhaps in a locked Private Space. */
    HIDDEN,
    OTHER_PROFILE,

    /** Web pages, direct calls and other things that don't open an app's own screen. */
    LINK,
    NOVA_ACTION,
    WIDGET,
    SHORTCUT,

    /** A folder with fewer than two apps left. Its one app is on the page itself. */
    FOLDER,
    TWICE_IN_FOLDER,
    NO_ROOM,
    UNKNOWN,
}

data class NovaReport(
    /** On the pages, in the dock and inside folders. */
    val apps: Int,
    val folders: Int,
    /** Empty places: each widget still has to be approved, one at a time. */
    val widgets: Int,
    val shortcuts: Int,
    /** Not exactly where they were in Nova, or not in the same size. */
    val moved: Int,
    val leftOut: Map<NovaSkip, Int>,
    val missingApps: List<String>,
)

data class NovaPlan(
    val layout: HomeLayout,
    val report: NovaReport,
    /** Pages the launcher doesn't have yet. */
    val newPages: List<String>,
    /** What the user called apps in Nova, for the apps in [layout] that have no name of the user's here. */
    val names: Map<AppRef, String> = emptyMap(),
) {
    val isEmpty: Boolean get() = with(report) { apps + folders + widgets + shortcuts == 0 }
}

/**
 * [mirror] turns left and right around. Nova most likely counts columns from the left in every
 * language, while ours count from the right in a right-to-left one, so there it should be true.
 */
fun planNovaImport(
    backup: NovaBackup,
    phone: NovaPhone,
    mirror: Boolean,
): NovaPlan = NovaPlanner(backup, phone, mirror).plan()

// Nova's own numbers, the same as in Android's launcher.
internal const val HOME_CONTAINER = -100L
internal const val DOCK_CONTAINER = -101L
private const val TYPE_PLACEHOLDER = -1
internal const val TYPE_APP = 0
private const val TYPE_OLD_SHORTCUT = 1
internal const val TYPE_FOLDER = 2
private const val TYPE_WIDGET = 4
private const val TYPE_CUSTOM_WIDGET = 5
private const val TYPE_SHORTCUT = 6

private const val MAX_PAGES = 30
private const val MAX_FOLDER_APPS = 500
private const val MAX_SHOWN_PACKAGE = 100

/** Positions past this are nonsense, and the item goes to a free place instead. */
private const val FAR_AWAY = 100.0

/** How far from a whole number still counts as whole. */
private const val WHOLE = 0.01

private val FOLDER_ORDER = compareBy<NovaRow>({ it.rank }, { it.screen }, { it.y }, { it.x })

private data class Cells(
    val x: Int,
    val y: Int,
    val spanX: Int,
    val spanY: Int,
)

/** Something to put on a grid, with the place it had in Nova, already mirrored if needed. */
private class Piece(
    val content: HomeContent,
    val x: Double,
    val y: Double,
    val spanX: Double,
    val spanY: Double,
) {
    val area = spanX * spanY

    /** The whole cells around the place, closest first: the place itself if it is on whole cells. */
    val roundings: List<Cells> =
        sides(x, spanX)
            .flatMap { (x, spanX) -> sides(y, spanY).map { (y, spanY) -> Cells(x, y, spanX, spanY) } }
            .sortedWith(compareBy({ distance(it) }, { -it.spanX * it.spanY }))

    val isWhole: Boolean get() = roundings.size == 1 && distance(roundings.single()) < WHOLE

    private fun sides(
        from: Double,
        span: Double,
    ): List<Pair<Int, Int>> {
        val ends = if (span == 1.0) emptyList() else bothWays(from + span)
        return bothWays(from).flatMap { start ->
            ends.filter { it > start }.map { start to it - start }.ifEmpty { listOf(start to 1) }
        }
    }

    private fun bothWays(value: Double): List<Int> {
        val nearest = value.roundToInt()
        return if (abs(value - nearest) < WHOLE) listOf(nearest) else listOf(floor(value).toInt(), ceil(value).toInt())
    }

    private fun distance(to: Cells): Double =
        abs(to.x - x) + abs(to.y - y) + abs(to.x + to.spanX - x - spanX) + abs(to.y + to.spanY - y - spanY)
}

/** One page or the dock while it is being filled. */
private class Grid(
    val columns: Int,
    val rows: Int,
) {
    val items = mutableListOf<Pair<Cells, HomeContent>>()
    private val taken = BooleanArray(columns * rows)
    private var free = taken.size

    fun put(
        cells: Cells,
        content: HomeContent,
    ): Boolean {
        if (!isFree(cells)) return false
        for (y in cells.y until cells.y + cells.spanY) for (x in cells.x until cells.x + cells.spanX) taken[y * columns + x] = true
        free -= cells.spanX * cells.spanY
        items += cells to content
        return true
    }

    fun isFree(cells: Cells): Boolean {
        val (x, y, spanX, spanY) = cells
        if (x < 0 || y < 0 || x + spanX > columns || y + spanY > rows) return false
        for (row in y until y + spanY) for (column in x until x + spanX) if (taken[row * columns + column]) return false
        return true
    }

    /**
     * The free cells closest to where [piece] was, a little smaller if there is no other way.
     * Never less than half of it, since a sliver of a widget is of no use.
     */
    fun nearest(piece: Piece): Cells? {
        val sizes = sizesUpTo(piece.spanX.roundToInt().coerceIn(1, columns), piece.spanY.roundToInt().coerceIn(1, rows))
        val (fullX, fullY) = sizes.first()
        return sizes
            .filter { (w, h) -> w * h <= free && w * h * 2 >= fullX * fullY }
            .firstNotNullOfOrNull { (w, h) ->
                (0..rows - h)
                    .flatMap { y -> (0..columns - w).map { x -> Cells(x, y, w, h) } }
                    .filter(::isFree)
                    .minByOrNull { abs(it.x - piece.x) + abs(it.y - piece.y) }
            }
    }
}

private class NovaPlanner(
    backup: NovaBackup,
    private val phone: NovaPhone,
    private val mirror: Boolean,
) {
    /** What is still to be read, by container. Taking a container out keeps a folder inside itself from going round. */
    private val waiting = backup.rows.filter { it.type != TYPE_PLACEHOLDER }.groupByTo(mutableMapOf()) { it.container }
    private val home = waiting.remove(HOME_CONTAINER).orEmpty().sortedWith(compareBy({ it.y }, { it.x }))
    private val dock = waiting.remove(DOCK_CONTAINER).orEmpty().sortedBy { it.x }
    private val screens = home.groupBy { it.screen }.toSortedMap(compareBy({ backup.screenOrder.placeOf(it) }, { it }))

    // Nova's own size. Its settings can be missing or behind, so it is at least what is in use.
    private val novaColumns = maxOf(backup.grid.columns ?: HomeLayout.DEFAULT_COLUMNS, home.maxOfOrNull { usedBy(it.x, it.spanX) } ?: 0)
    private val novaRows = maxOf(backup.grid.rows ?: HomeLayout.DEFAULT_ROWS, home.maxOfOrNull { usedBy(it.y, it.spanY) } ?: 0)
    private val dockColumns = maxOf(backup.grid.dockColumns ?: novaColumns, dock.maxOfOrNull { usedBy(it.x, it.spanX) } ?: 0)
    private val columns = novaColumns.coerceIn(HomeLayout.MIN_COLUMNS, HomeLayout.MAX_COLUMNS)
    private val rows = novaRows.coerceIn(HomeLayout.MIN_ROWS, HomeLayout.MAX_ROWS)

    // With cloned apps around there is no telling which of the two a row means.
    private val workSerial =
        phone.profiles
            .singleOrNull { it.profile == AppProfile.WORK || it.profile == AppProfile.CLONE }
            ?.takeIf { it.profile == AppProfile.WORK }
            ?.userSerial
    private val privateSpaceLocked = phone.profiles.any { it.profile == AppProfile.PRIVATE && it.isQuietModeEnabled }

    private val pages = mutableListOf<Grid>()
    private val dockScreens = dock.map { it.screen }.distinct().sorted()
    private val dockGrids = List(dockScreens.size.coerceIn(1, MAX_DOCK_PAGES)) { Grid(columns, HomeLayout.DOCK_ROWS) }
    private val leftOut = mutableMapOf<NovaSkip, Int>()
    private val missingApps = mutableListOf<String>()
    private val names = mutableMapOf<AppRef, String>()
    private var moved = 0

    /** From folders, which can only hold apps here. They go next to the folder. */
    private val besideFolder = mutableListOf<Piece>()

    fun plan(): NovaPlan {
        for (rowsOfScreen in screens.values) placeScreen(rowsOfScreen)
        placeDock().forEach { placeOn(pages, it) }
        if (pages.isEmpty()) pages += Grid(columns, rows)
        addSearch(pages.first())

        val pageIds = pageIds(pages.size)
        val layout = layout(pageIds)
        val placed = layout.zones.flatMap { layout.items(it) }.flatMapTo(hashSetOf()) { appsIn(it.content) }
        return NovaPlan(layout, report(layout), pageIds - phone.pages.toSet(), names.filterKeys { it in placed })
    }

    private fun placeScreen(rowsOfScreen: List<NovaRow>) {
        val pieces = rowsOfScreen.mapNotNull { row -> contentOf(row)?.let { piece(row, it, novaColumns, row.y) } }
        val beside = takeBesideFolder()
        if (pieces.isEmpty() && beside.isEmpty()) return
        val page = newPage() ?: return (pieces + beside).forEach(::noRoom)
        val own = mutableListOf(page)
        (settle(pieces, page) + beside).forEach { placeOn(own, it) }
    }

    /** Each page of Nova's dock on one here, as far as there are. Returns what doesn't fit in the dock. */
    private fun placeDock(): List<Piece> {
        val tooTall = mutableListOf<Piece>()
        val left =
            dockScreens.flatMapIndexed { index, screen ->
                val pieces =
                    dock.filter { it.screen == screen }.mapNotNull { row ->
                        contentOf(row)?.let { piece(row, it, dockColumns, 0.0) }
                    }
                val (low, tall) = pieces.partition { it.spanY.roundToInt() <= HomeLayout.DOCK_ROWS }
                tooTall += tall
                val own = dockGrids.getOrNull(index)
                val rest = (if (own == null) low else settle(low, own)) + takeBesideFolder()
                rest.filterNot { own != null && putNearest(own, it) }
            }
        return left.filterNot { piece -> dockGrids.any { putNearest(it, piece) } } + tooTall
    }

    private fun takeBesideFolder(): List<Piece> = besideFolder.toList().also { besideFolder.clear() }

    /**
     * Whole cells first, each exactly where it was. Then the ones on half cells, rounded to
     * whichever side is free. Returns those whose place is taken.
     */
    private fun settle(
        pieces: List<Piece>,
        grid: Grid,
    ): List<Piece> {
        val (whole, half) = pieces.sortedByDescending { it.area }.partition { it.isWhole }
        val left = whole.filterNot { grid.put(it.roundings.single(), it.content) }
        return left +
            half.filterNot { piece ->
                val cells = piece.roundings.firstOrNull(grid::isFree)
                (cells != null && grid.put(cells, piece.content)).also { if (it) moved++ }
            }
    }

    /** On one of [own], else on a new page, which comes straight after the last one there is. */
    private fun placeOn(
        own: MutableList<Grid>,
        piece: Piece,
    ) {
        if (own.any { putNearest(it, piece) }) return
        val page = newPage() ?: return noRoom(piece)
        if (own !== pages) own += page
        putNearest(page, piece)
    }

    private fun putNearest(
        grid: Grid,
        piece: Piece,
    ): Boolean {
        val cells = grid.nearest(piece) ?: return false
        moved++
        return grid.put(cells, piece.content)
    }

    private fun newPage(): Grid? = if (pages.size == MAX_PAGES) null else Grid(columns, rows).also { pages += it }

    private fun noRoom(piece: Piece) {
        val things = (piece.content as? HomeContent.Folder)?.let { it.apps.size + 1 } ?: 1
        skip(NovaSkip.NO_ROOM, things)
    }

    /** The way into search and the home menu, on every home screen that has been set up. */
    private fun addSearch(page: Grid) {
        (0 until rows).firstOrNull { y -> page.put(Cells(0, y, columns, 1), HomeContent.Block(HomeBlock.SEARCH)) }
    }

    private fun piece(
        row: NovaRow,
        content: HomeContent,
        gridColumns: Int,
        y: Double,
    ): Piece {
        val left = if (isPlace(row.x)) row.x else 0.0
        // Only a widget takes more than one cell.
        val (spanX, spanY) = if (content is HomeContent.Widget) sizeOf(row.spanX) to sizeOf(row.spanY) else 1.0 to 1.0
        val x = if (mirror) gridColumns - left - spanX else left
        return Piece(content, x, if (isPlace(y)) y else 0.0, spanX, spanY)
    }

    /** What [row] becomes, or null once it has been counted as left out. */
    private fun contentOf(row: NovaRow): HomeContent? = if (row.type == TYPE_FOLDER) folder(row) else single(row)

    private fun single(row: NovaRow): HomeContent? {
        val target = row.target
        return when {
            row.type == TYPE_WIDGET || row.type == TYPE_CUSTOM_WIDGET -> widget(row)

            row.type != TYPE_APP && row.type != TYPE_OLD_SHORTCUT && row.type != TYPE_SHORTCUT -> skip(NovaSkip.UNKNOWN)

            target.packageName == NOVA_PACKAGE -> skip(NovaSkip.NOVA_ACTION)

            // It is installed, so it must not be listed as missing.
            target.packageName == phone.ownPackage && !row.isOtherProfile() -> skip(NovaSkip.UNKNOWN)

            target.shortcutId.isNotEmpty() -> shortcut(row)

            row.type == TYPE_SHORTCUT -> skip(NovaSkip.SHORTCUT)

            row.type == TYPE_OLD_SHORTCUT -> oldShortcut(row)

            target.packageName.isEmpty() -> skip(NovaSkip.UNKNOWN)

            else -> app(row)
        }
    }

    private fun app(row: NovaRow): HomeContent? {
        val packageName = row.target.packageName
        if (packageName in phone.hidden) return skip(NovaSkip.HIDDEN)
        val copies = appsFor(row).filter { it.packageName == packageName }
        // An update can rename the activity, so the app counts and not only the exact name.
        val app = copies.firstOrNull { it.activityName == row.target.className } ?: copies.firstOrNull()
        return when {
            app != null -> {
                iconOf(app, row)
            }

            row.isOtherProfile() -> {
                skip(NovaSkip.OTHER_PROFILE)
            }

            // It may be there and only kept out of sight. That can't be told apart, so no name.
            privateSpaceLocked || phone.apps.any { it.packageName == packageName && it.profile == AppProfile.PRIVATE } -> {
                skip(NovaSkip.HIDDEN)
            }

            else -> {
                missingApps += novaName(row.title).ifEmpty { novaName(packageName).take(MAX_SHOWN_PACKAGE) }
                skip(NovaSkip.NOT_INSTALLED)
            }
        }
    }

    /** A name belongs to the app here and not to one icon, so of several the first counts. */
    private fun iconOf(
        app: AppInfo,
        row: NovaRow,
    ): HomeContent {
        if (row.isRenamed && app.look?.name.isNullOrEmpty()) {
            val name = AppLook(app.ref).named(novaName(row.title), app.originalLabel).name
            if (name.isNotEmpty()) names.putIfAbsent(app.ref, name)
        }
        return HomeContent.App(app.ref)
    }

    /** Before Android had app shortcuts these could be anything. Only the ones that just open an app are kept. */
    private fun oldShortcut(row: NovaRow): HomeContent? {
        val target = row.target
        if (target.packageName in phone.hidden) return skip(NovaSkip.HIDDEN)
        return appsFor(row)
            .firstOrNull { target.isPlain && it.packageName == target.packageName && it.activityName == target.className }
            ?.let { iconOf(it, row) }
            ?: skip(NovaSkip.LINK)
    }

    /** Not the personal copy of the app. */
    private fun NovaRow.isOtherProfile(): Boolean = listOf(profile, target.profile).any { it > 0 && it != phone.ownSerial }

    /** The apps of the profile [row] is from. A work app is never replaced with the personal copy. */
    private fun appsFor(row: NovaRow): List<AppInfo> =
        when {
            !row.isOtherProfile() -> phone.apps.filter { it.profile == AppProfile.PERSONAL }
            workSerial != null -> phone.apps.filter { it.profile == AppProfile.WORK && it.userSerial == workSerial }
            else -> emptyList()
        }

    private fun widget(row: NovaRow): HomeContent? {
        val (packageName, className) = novaComponent(row.provider) ?: return skip(NovaSkip.WIDGET)
        val provider = "$packageName/$className"
        return when {
            packageName == NOVA_PACKAGE -> skip(NovaSkip.NOVA_ACTION)

            packageName in phone.hidden -> skip(NovaSkip.HIDDEN)

            // A widget doesn't remember its profile, so the personal one would come back in its place.
            row.isOtherProfile() -> skip(NovaSkip.OTHER_PROFILE)

            provider !in phone.widgets -> skip(NovaSkip.WIDGET)

            // Never the id from the file: it could be that of one of our own widgets.
            else -> HomeContent.Widget(widgetId = 0, provider = provider)
        }
    }

    private fun shortcut(row: NovaRow): HomeContent? {
        val packageName = row.target.packageName
        if (packageName in phone.hidden) return skip(NovaSkip.HIDDEN)
        if (!phone.canPin) return skip(NovaSkip.SHORTCUT)
        val app = appsFor(row).firstOrNull { it.packageName == packageName }
        return when {
            app != null -> {
                HomeContent.Shortcut(
                    packageName,
                    row.target.shortcutId,
                    novaName(row.title).ifEmpty { app.label },
                    app.userSerial,
                )
            }

            row.isOtherProfile() -> {
                skip(NovaSkip.OTHER_PROFILE)
            }

            else -> {
                skip(NovaSkip.SHORTCUT)
            }
        }
    }

    private fun folder(row: NovaRow): HomeContent? {
        val apps = mutableListOf<AppRef>()
        for (inside in takeContents(row)) {
            when (val content = single(inside)) {
                null -> {}

                is HomeContent.App -> {
                    if (apps.any { it.sameApp(content.app) }) skip(NovaSkip.TWICE_IN_FOLDER) else apps += content.app
                }

                else -> {
                    besideFolder += piece(row, content, novaColumns, row.y)
                }
            }
        }
        if (apps.size > MAX_FOLDER_APPS) skip(NovaSkip.NO_ROOM, apps.size - MAX_FOLDER_APPS)
        if (apps.size >= 2) return HomeContent.Folder(novaName(row.title).ifEmpty { phone.folderName }, apps.take(MAX_FOLDER_APPS))
        skip(NovaSkip.FOLDER)
        return apps.singleOrNull()?.let { HomeContent.App(it) }
    }

    /** Everything in [folder], with a folder inside it opened up. */
    private fun takeContents(folder: NovaRow): List<NovaRow> {
        val found = mutableListOf<NovaRow>()
        val open = ArrayDeque(listOf(folder))
        while (open.isNotEmpty()) {
            val next = open.removeFirst()
            val (folders, others) =
                waiting
                    .remove(next.target.folder ?: next.id)
                    .orEmpty()
                    .sortedWith(FOLDER_ORDER)
                    .partition { it.type == TYPE_FOLDER }
            if (folders.isNotEmpty()) skip(NovaSkip.FOLDER, folders.size)
            found += others
            open += folders
        }
        return found
    }

    private fun skip(
        reason: NovaSkip,
        count: Int = 1,
    ): HomeContent? {
        leftOut.merge(reason, count, Int::plus)
        return null
    }

    private fun pageIds(count: Int): List<String> {
        val taken = phone.takenPages + phone.pages
        val new = generateSequence(2) { it + 1 }.map { "${LauncherPage.HOME.id}-$it" }.filter { it !in taken }
        return (phone.pages.asSequence() + new).take(count).toList()
    }

    private fun layout(pageIds: List<String>): HomeLayout {
        var nextId = 1L
        val zones = dockGrids.indices.map(::dockZone) + pageIds
        return zones
            .zip(dockGrids + pages)
            .fold(HomeLayout(columns, rows)) { layout, (zone, grid) ->
                layout.withItems(
                    zone,
                    grid.items.map { (at, content) -> HomeItem(nextId++, at.x, at.y, at.spanX, at.spanY, content) },
                )
            }.copy(nextId = nextId)
    }

    private fun report(layout: HomeLayout): NovaReport {
        val contents = layout.zones.flatMap { layout.items(it) }.map { it.content }
        val folders = contents.filterIsInstance<HomeContent.Folder>()
        return NovaReport(
            apps = contents.count { it is HomeContent.App } + folders.sumOf { it.apps.size },
            folders = folders.size,
            widgets = contents.count { it is HomeContent.Widget },
            shortcuts = contents.count { it is HomeContent.Shortcut },
            moved = moved,
            leftOut = leftOut.toMap(),
            missingApps = missingApps.distinct(),
        )
    }
}

private fun appsIn(content: HomeContent): List<AppRef> =
    when (content) {
        is HomeContent.App -> listOf(content.app)
        is HomeContent.Folder -> content.apps
        else -> emptyList()
    }

private fun isPlace(at: Double) = at >= -1 && at <= FAR_AWAY

private fun sizeOf(span: Double) = if (span > WHOLE && span <= FAR_AWAY) span else 1.0

/** The cells from the edge to the end of an item, or none if the position makes no sense. */
private fun usedBy(
    at: Double,
    span: Double,
): Int = if (isPlace(at)) ceil(at + sizeOf(span) - WHOLE).toInt() else 0

private fun List<Long>.placeOf(screen: Long): Int = indexOf(screen).let { if (it < 0) size else it }
