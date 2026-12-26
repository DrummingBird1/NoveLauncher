package com.ailauncher.app.domain.home.nova

import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.dockZone
import com.ailauncher.app.domain.home.dockZones
import com.ailauncher.app.domain.home.fits
import com.ailauncher.app.domain.home.isDock
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.home.sanitized
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.ProfileState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

private const val HOME = -100L
private const val DOCK = -101L

class NovaImportTest {
    private var nextRow = 1L

    private fun installed(
        packageName: String,
        profile: AppProfile = AppProfile.PERSONAL,
        serial: Long = 0,
    ) = AppInfo(packageName, "Label of $packageName", null, AppCategory.UNCATEGORIZED, false, 0, 0, "$packageName.Main", profile, serial)

    private val phone =
        NovaPhone(
            apps = ('a'..'z').map { installed("app.$it") },
            widgets = setOf("app.a/app.a.Widget"),
            canPin = true,
            folderName = "Folder",
        )

    private fun target(
        packageName: String,
        className: String = "$packageName.Main",
    ) = NovaTarget(packageName, className, isPlain = true)

    private fun app(
        name: Char,
        x: Double,
        y: Double,
        screen: Long = 0,
        container: Long = HOME,
        rank: Long = 0,
    ) = NovaRow(nextRow++, container, 0, x, y, screen, target = target("app.$name"), title = "Title $name", rank = rank)

    private fun widget(
        x: Double,
        y: Double,
        spanX: Double,
        spanY: Double,
        provider: String = "app.a/.Widget",
    ) = NovaRow(nextRow++, HOME, 4, x, y, 0, spanX, spanY, provider = provider)

    private fun folder(
        x: Double,
        y: Double,
        title: String = "Games",
        container: Long = HOME,
    ) = NovaRow(nextRow++, container, 2, x, y, title = title)

    private fun plan(
        vararg rows: NovaRow,
        grid: NovaGrid = NovaGrid(5, 6, 5),
        phone: NovaPhone = this.phone,
        mirror: Boolean = false,
        order: List<Long> = emptyList(),
    ) = planNovaImport(NovaBackup(rows.toList(), grid, order), phone, mirror)

    private fun NovaPlan.places(zone: String = "home"): Map<String, List<Int>> =
        layout.items(zone).filter { it.content !is HomeContent.Block }.associate { nameOf(it) to listOf(it.x, it.y, it.spanX, it.spanY) }

    private fun NovaPlan.firstOnHome(): HomeContent = layout.items("home").first().content

    private fun nameOf(item: HomeItem): String =
        when (val content = item.content) {
            is HomeContent.App -> content.app.packageName.removePrefix("app.")
            is HomeContent.Folder -> content.apps.joinToString("+") { it.packageName.removePrefix("app.") }
            is HomeContent.Widget -> "widget"
            is HomeContent.Shortcut -> content.shortcutId
            is HomeContent.Block -> content.block.name
        }

    @Test fun `icons and widgets stay exactly where they were`() {
        val plan = plan(app('a', 0.0, 0.0), app('b', 4.0, 5.0), widget(1.0, 1.0, 3.0, 2.0))
        assertEquals(5 to 6, plan.layout.columns to plan.layout.rows)
        assertEquals(mapOf("a" to listOf(0, 0, 1, 1), "b" to listOf(4, 5, 1, 1), "widget" to listOf(1, 1, 3, 2)), plan.places())
        assertEquals(NovaReport(2, 0, 1, 0, 0, emptyMap(), emptyList()), plan.report)
        assertTrue(plan.layout.items("home").any { it.content == HomeContent.App(AppRef("app.a", "app.a.Main")) })
        assertTrue(plan.newPages.isEmpty())
    }

    @Test fun `mirrored, the left edge becomes the far side`() {
        val plan = plan(app('a', 0.0, 0.0), widget(3.0, 1.0, 2.0, 1.0), app('b', 0.0, 0.0, container = DOCK), mirror = true)
        assertEquals(mapOf("a" to listOf(4, 0, 1, 1), "widget" to listOf(0, 1, 2, 1)), plan.places())
        assertEquals(mapOf("b" to listOf(4, 0, 1, 1)), plan.places(HomeLayout.DOCK))
        assertEquals(0, plan.report.moved)
    }

    @Test fun `two widgets of two and a half columns become three and two`() {
        val plan = plan(widget(0.0, 0.0, 2.5, 2.0), widget(2.5, 0.0, 2.5, 2.0))
        val spans =
            plan.layout
                .items("home")
                .filter { it.content is HomeContent.Widget }
                .map { it.x to it.spanX }
        assertEquals(listOf(0 to 3, 3 to 2), spans)
        assertEquals(2, plan.report.moved)
    }

    @Test fun `widgets on one place are spread out and never become a stack`() {
        val plan = plan(widget(0.0, 0.0, 2.0, 2.0), widget(0.0, 0.0, 2.0, 2.0), widget(1.0, 0.0, 2.0, 2.0))
        val widgets =
            plan.layout.zones
                .flatMap { plan.layout.items(it) }
                .filter { it.content is HomeContent.Widget }
        assertEquals(3, widgets.size)
        assertTrue(widgets.all { it.stacked.isEmpty() })
        assertEquals(plan.layout, plan.layout.sanitized())
    }

    @Test fun `a half-cell icon takes the free side, and whole-cell ones are never pushed`() {
        val plan = plan(app('h', 1.5, 0.0), app('a', 1.0, 0.0), app('b', 0.0, 1.0), app('i', -0.5, 1.0))
        assertEquals(
            mapOf("a" to listOf(1, 0, 1, 1), "b" to listOf(0, 1, 1, 1), "h" to listOf(2, 0, 1, 1), "i" to listOf(0, 0, 1, 1)),
            plan.places(),
        )
        assertEquals(2, plan.report.moved)
    }

    @Test fun `what has no room on a full screen goes to a page right after it`() {
        val full = (0..5).flatMap { y -> (0..4).map { x -> app('a' + (y * 5 + x) % 26, x.toDouble(), y.toDouble()) } }
        val plan = plan(*full.toTypedArray(), app('y', 2.0, 3.0), app('z', 0.0, 0.0, screen = 7))
        assertEquals(30, plan.layout.items("home").size)
        assertEquals(mapOf("y" to listOf(2, 3, 1, 1)), plan.places("home-2"))
        assertEquals(mapOf("z" to listOf(0, 0, 1, 1)), plan.places("home-3"))
        assertEquals(listOf("home-2", "home-3"), plan.newPages)
        assertEquals(1, plan.report.moved)
    }

    @Test fun `a widget may shrink to fit, but not to a sliver`() {
        // Everything taken but two columns at the end of every row.
        val icons = (0..5).flatMap { y -> (0..2).map { x -> app('a', x.toDouble(), y.toDouble()) } }.toTypedArray()
        val shrunk = plan(*icons, widget(0.5, 0.5, 3.0, 2.0))
        assertEquals(listOf(3, 0, 2, 2), shrunk.places()["widget"])
        val moved = plan(*icons, widget(0.5, 0.0, 4.5, 6.0))
        assertNull(moved.places()["widget"])
        assertEquals(listOf(0, 0, 5, 6), moved.places("home-2")["widget"])
    }

    @Test fun `screens close up in Nova's order and use the pages that are there`() {
        val rows = arrayOf(app('a', 0.0, 0.0, 9), app('b', 0.0, 0.0, 2), app('c', 0.0, 0.0, 4), NovaRow(99, HOME, 4, 0.0, 0.0, 3))
        val byNumber = plan(*rows)
        assertEquals(listOf("b", "c", "a"), listOf("home", "home-2", "home-3").map { byNumber.places(it).keys.single() })

        val ranked =
            plan(*rows, order = listOf(9, 2, 4), phone = phone.copy(pages = listOf("home", "custom_1"), takenPages = setOf("home-2")))
        assertEquals(listOf("a", "b", "c"), listOf("home", "custom_1", "home-3").map { ranked.places(it).keys.single() })
        assertEquals(listOf("home-3"), ranked.newPages)
    }

    @Test fun `the grid grows to what is in use, within our limits`() {
        assertEquals(7, plan(app('a', 6.0, 0.0)).layout.columns)
        assertEquals(3 to 4, plan(app('a', 0.0, 0.0), grid = NovaGrid(2, 2)).layout.run { columns to rows })
        val wide = plan(app('a', 0.0, 0.0), app('b', 11.0, 14.0), grid = NovaGrid())
        assertEquals(8 to 12, wide.layout.run { columns to rows })
        assertEquals(listOf(7, 11, 1, 1), wide.places()["b"])
        assertEquals(1, wide.report.moved)
    }

    @Test fun `positions that make no sense cost the place and not the item`() {
        val bad = listOf(Double.NaN, Double.POSITIVE_INFINITY, 1e300, -50.0)
        val plan = plan(*bad.mapIndexed { i, at -> app('a' + i, at, at) }.toTypedArray(), widget(0.0, 0.0, Double.NaN, -3.0))
        assertEquals(5 to 6, plan.layout.columns to plan.layout.rows)
        assertEquals(4, plan.report.apps)
        assertEquals(1, plan.report.widgets)
    }

    @Test fun `dock pages stay pages, and what a wider dock had goes to the second row`() {
        val slots = (0..6).map { app('a' + it, it.toDouble(), 0.0, container = DOCK) }
        val plan = plan(*slots.toTypedArray(), app('m', 1.0, 0.0, 1, DOCK), app('n', 2.0, 0.0, 2, DOCK), grid = NovaGrid(5, 6, 7))
        val dock = plan.places(HomeLayout.DOCK)
        assertEquals((0..4).map { listOf(it, 0, 1, 1) }, "abcde".map { dock[it.toString()] })
        assertEquals(setOf(1), "fg".map { dock.getValue(it.toString())[1] }.toSet())
        assertEquals(mapOf("m" to listOf(1, 0, 1, 1)), plan.places(dockZone(1)))
        assertEquals(mapOf("n" to listOf(2, 0, 1, 1)), plan.places(dockZone(2)))
        assertEquals("only the two in the second row", 2, plan.report.moved)
        assertEquals(setOf("home"), plan.layout.pages.keys)
    }

    @Test fun `a full or a further dock page goes to the others, then to the home pages`() {
        val four = (0..3).map { app('a' + it, 0.0, 0.0, it.toLong(), DOCK) }
        val further = plan(*four.toTypedArray())
        assertEquals(setOf("a", "d"), further.places(HomeLayout.DOCK).keys)
        assertEquals(3, further.layout.dockZones.size)

        val wide = (0..11).map { app('a' + it, it.toDouble(), 0.0, container = DOCK) }
        val full = plan(*wide.toTypedArray())
        assertEquals(10, full.layout.dock.size)
        assertEquals("no page Nova didn't have", 1, full.layout.dockZones.size)
        assertEquals(2, full.places().size)
    }

    @Test fun `a widget in the dock stays there if it is low enough`() {
        val low = plan(widget(0.0, 0.0, 4.0, 1.0).copy(container = DOCK), app('a', 0.0, 0.0))
        assertEquals(mapOf("widget" to listOf(0, 0, 4, 1)), low.places(HomeLayout.DOCK))
        val tall = plan(widget(0.0, 0.0, 4.0, 3.0).copy(container = DOCK), app('a', 0.0, 0.0))
        assertTrue(tall.layout.dock.isEmpty())
        assertEquals(1, tall.report.widgets)
        assertEquals(setOf("a", "widget"), tall.places().keys)
    }

    @Test fun `a folder keeps its order, and what isn't an app goes next to it`() {
        val folder = folder(2.0, 2.0)
        val shortcut = NovaRow(nextRow++, folder.id, 6, 3.0, 0.0, target = NovaTarget("app.s", shortcutId = "chat"), title = "Chat")
        val plan =
            plan(
                folder,
                app('c', 0.0, 0.0, container = folder.id, rank = 2),
                app('a', 1.0, 0.0, container = folder.id, rank = 0),
                app('b', 2.0, 0.0, container = folder.id, rank = 1),
                app('a', 2.0, 1.0, container = folder.id, rank = 3),
                shortcut,
            )
        assertEquals(setOf("a+b+c", "chat"), plan.places().keys)
        assertEquals(listOf(2, 2, 1, 1), plan.places()["a+b+c"])
        assertEquals(
            "Games",
            plan.layout
                .items("home")
                .map { it.content }
                .filterIsInstance<HomeContent.Folder>()
                .single()
                .name,
        )
        assertEquals(mapOf(NovaSkip.TWICE_IN_FOLDER to 1), plan.report.leftOut)
        assertEquals(listOf(3, 1, 1, 1), listOf(plan.report.apps, plan.report.folders, plan.report.shortcuts, plan.report.moved))
    }

    @Test fun `without ranks a folder is read row by row`() {
        val folder = folder(0.0, 0.0, title = "")
        val inside =
            listOf(
                app('d', 0.0, 1.0, container = folder.id),
                app('b', 1.0, 0.0, container = folder.id),
                app('a', 0.0, 0.0, container = folder.id),
            )
        val plan = plan(folder, *inside.toTypedArray())
        assertEquals(setOf("a+b+d"), plan.places().keys)
        assertEquals(
            "Folder",
            (
                plan.firstOnHome() as HomeContent.Folder
            ).name,
        )
    }

    @Test fun `a smart folder has the apps of its drawer group, which are not on the home screen otherwise`() {
        val smart = folder(0.0, 0.0).copy(target = NovaTarget(NOVA_PACKAGE, "FOLDER:-208", folder = -208))
        val plan =
            plan(
                smart,
                app('a', 0.0, 0.0, container = -208),
                app('b', 1.0, 0.0, container = -208),
                app('c', 1.0, 0.0, container = -300),
            )
        assertEquals(setOf("a+b"), plan.places().keys)
        assertTrue(plan.report.leftOut.isEmpty())
    }

    @Test fun `a folder left with one app is that app, an empty one goes`() {
        val one = folder(1.0, 1.0)
        val gone = app('a', 0.0, 0.0, container = one.id).copy(target = target("not.here"), title = "Old\u202E game")
        val plan = plan(one, gone, app('b', 1.0, 0.0, container = one.id), folder(3.0, 3.0))
        assertEquals(mapOf("b" to listOf(1, 1, 1, 1)), plan.places())
        assertEquals(mapOf(NovaSkip.FOLDER to 2, NovaSkip.NOT_INSTALLED to 1), plan.report.leftOut)
        assertEquals(listOf("Old game"), plan.report.missingApps)
    }

    @Test fun `folders inside folders open up, and one inside itself ends`() {
        val outer = folder(0.0, 0.0)
        val inner = folder(0.0, 0.0, container = outer.id)
        val loop = folder(0.0, 0.0, container = inner.id).copy(id = inner.id)
        val plan = plan(outer, inner, loop, app('a', 0.0, 0.0, container = outer.id), app('b', 0.0, 0.0, container = inner.id))
        assertEquals(setOf("a+b"), plan.places().keys)
        assertEquals(mapOf(NovaSkip.FOLDER to 2), plan.report.leftOut)
    }

    @Test fun `hidden apps are counted and never named`() {
        val hidden = phone.copy(hidden = setOf("app.b", "not.here"), widgets = setOf("app.b/app.b.Widget"))
        val folder = folder(4.0, 0.0)
        val plan =
            plan(
                app('b', 0.0, 0.0),
                app('a', 1.0, 0.0).copy(target = target("not.here")),
                app('b', 2.0, 0.0).copy(type = 1),
                app('b', 3.0, 0.0).copy(type = 6, target = NovaTarget("app.b", shortcutId = "x")),
                widget(0.0, 1.0, 1.0, 1.0, "app.b/.Widget"),
                folder,
                app('b', 0.0, 0.0, container = folder.id),
                phone = hidden,
            )
        assertEquals(mapOf(NovaSkip.HIDDEN to 6, NovaSkip.FOLDER to 1), plan.report.leftOut)
        assertTrue(plan.report.missingApps.isEmpty())
        assertTrue(plan.isEmpty)
    }

    @Test fun `an app that may be in the Private Space is not named`() {
        val row = app('a', 0.0, 0.0).copy(target = target("my.secret"))
        val locked = phone.copy(profiles = listOf(ProfileState(AppProfile.PRIVATE, 11, isQuietModeEnabled = true)))
        val open = phone.copy(apps = phone.apps + installed("my.secret", AppProfile.PRIVATE, 11))
        for (here in listOf(locked, open)) {
            val report = plan(row, phone = here).report
            assertEquals(mapOf(NovaSkip.HIDDEN to 1), report.leftOut)
            assertTrue(report.missingApps.isEmpty())
        }
    }

    @Test fun `a work app comes from the one work profile and never from the personal one`() {
        val row = app('a', 0.0, 0.0).copy(profile = 10)
        val work = ProfileState(AppProfile.WORK, 12, isQuietModeEnabled = false)
        val withWork = phone.copy(apps = phone.apps + installed("app.a", AppProfile.WORK, 12), profiles = listOf(work))
        val placed =
            plan(row, phone = withWork).firstOnHome()
        assertEquals(HomeContent.App(AppRef("app.a", "app.a.Main", 12)), placed)

        val leftOut = mapOf(NovaSkip.OTHER_PROFILE to 1)
        assertEquals("no work profile", leftOut, plan(row).report.leftOut)
        assertEquals("paused", leftOut, plan(row, phone = phone.copy(profiles = listOf(work))).report.leftOut)
        val two = withWork.copy(profiles = listOf(work, work.copy(userSerial = 13)))
        assertEquals("two of them", leftOut, plan(row, phone = two).report.leftOut)
        val clones = withWork.copy(profiles = listOf(work, ProfileState(AppProfile.CLONE, 95, isQuietModeEnabled = false)))
        assertEquals("cloned apps too", leftOut, plan(row, phone = clones).report.leftOut)
        val widget = widget(0.0, 0.0, 2.0, 2.0).copy(target = NovaTarget(profile = 10))
        assertEquals("a work widget", leftOut, plan(widget, phone = withWork).report.leftOut)
    }

    @Test fun `a second user of the phone gets their own apps, whatever their number is`() {
        val second =
            phone.copy(
                apps = listOf(installed("app.a", serial = 10), installed("app.b", serial = 10), installed("app.b", AppProfile.WORK, 11)),
                profiles = listOf(ProfileState(AppProfile.WORK, 11, isQuietModeEnabled = false)),
                ownSerial = 10,
            )
        val a = app('a', 0.0, 0.0).copy(profile = 10, target = target("app.a").copy(profile = 10))
        val plan = plan(a, app('b', 1.0, 0.0).copy(profile = 11), widget(0.0, 2.0, 2.0, 2.0).copy(profile = 10), phone = second)
        val apps = plan.layout.items("home").mapNotNull { (it.content as? HomeContent.App)?.app }
        assertEquals(setOf(AppRef("app.a", "app.a.Main", 10), AppRef("app.b", "app.b.Main", 11)), apps.toSet())
        assertEquals(1, plan.report.widgets)
        assertEquals(emptyMap<NovaSkip, Int>(), plan.report.leftOut)
    }

    @Test fun `names chosen in Nova come along, but never over one given here`() {
        fun renamed(
            name: Char,
            x: Double,
            title: String,
        ) = app(name, x, 0.0).copy(title = title, isRenamed = true)
        val c = installed("app.c")
        val here = phone.copy(apps = phone.apps - c + c.copy(look = AppLook(c.ref, name = "Mine")), hidden = setOf("app.h"))
        val folder = folder(4.0, 0.0)
        val plan =
            plan(
                renamed('a', 0.0, " My\n\u202Eapp "),
                renamed('a', 1.0, "Second"),
                app('b', 2.0, 0.0),
                renamed('c', 3.0, "Theirs"),
                renamed('d', 0.0, "Label of app.d").copy(y = 1.0),
                renamed('h', 1.0, "Hidden").copy(y = 1.0),
                folder,
                renamed('e', 0.0, "In a folder").copy(container = folder.id),
                app('f', 1.0, 0.0, container = folder.id),
                phone = here,
            )
        assertEquals(mapOf(AppRef("app.a", "app.a.Main") to "My app", AppRef("app.e", "app.e.Main") to "In a folder"), plan.names)
    }

    @Test fun `the launcher's own icon is not called a missing app`() {
        val here = phone.copy(ownPackage = "this.launcher")
        val own = app('a', 0.0, 0.0).copy(target = target("this.launcher"))
        val report = plan(own, own.copy(id = 900, type = 1), phone = here).report
        assertEquals(mapOf(NovaSkip.UNKNOWN to 2), report.leftOut)
        assertTrue(report.missingApps.isEmpty())
    }

    @Test fun `an app whose activity was renamed is still found`() {
        val plan = plan(app('a', 0.0, 0.0).copy(target = target("app.a", "app.a.OldMain")))
        assertEquals(HomeContent.App(AppRef("app.a", "app.a.Main")), plan.firstOnHome())
    }

    @Test fun `an old shortcut is kept only when it just opens an app`() {
        fun old(target: NovaTarget) = app('a', 0.0, 0.0).copy(type = 1, target = target)
        val kept = plan(old(target("app.a")))
        assertEquals(setOf("a"), kept.places().keys)
        val left =
            plan(
                old(target("app.a").copy(isPlain = false)),
                old(target("app.a", "app.a.Other")),
                old(NovaTarget()),
                old(NovaTarget(NOVA_PACKAGE, "$NOVA_PACKAGE.Action")),
            )
        assertEquals(mapOf(NovaSkip.LINK to 3, NovaSkip.NOVA_ACTION to 1), left.report.leftOut)
        assertTrue(left.report.missingApps.isEmpty())
    }

    @Test fun `app shortcuts need the home role and an installed app`() {
        val row = NovaRow(1, HOME, 6, 0.0, 0.0, title = "Mom\u202E", target = NovaTarget("app.s", shortcutId = "id1"))
        assertEquals(HomeContent.Shortcut("app.s", "id1", "Mom"), plan(row).firstOnHome())
        val leftOut = mapOf(NovaSkip.SHORTCUT to 1)
        assertEquals(leftOut, plan(row, phone = phone.copy(canPin = false)).report.leftOut)
        assertEquals(leftOut, plan(row.copy(target = NovaTarget("not.here", shortcutId = "id1"))).report.leftOut)
        assertEquals("one without an id", leftOut, plan(row.copy(target = target("app.s"))).report.leftOut)
    }

    @Test fun `a widget keeps its provider and never Nova's id`() {
        val plan = plan(widget(0.0, 0.0, 2.0, 2.0), widget(2.0, 0.0, 2.0, 2.0, "not.here/.Widget"), widget(0.0, 3.0, 1.0, 1.0, ""))
        assertEquals(HomeContent.Widget(0, "app.a/app.a.Widget"), plan.firstOnHome())
        assertEquals(mapOf(NovaSkip.WIDGET to 2), plan.report.leftOut)
    }

    @Test fun `the search bar is added when a row is free`() {
        val block = HomeContent.Block(HomeBlock.SEARCH)
        val search = plan(app('a', 0.0, 0.0)).layout.items("home").single { it.content == block }
        assertEquals(listOf(0, 1, 5, 1), listOf(search.x, search.y, search.spanX, search.spanY))
        val noRow = plan(*(0..5).map { app('a', 0.0, it.toDouble()) }.toTypedArray())
        assertFalse(noRow.layout.items("home").any { it.content == block })
    }

    @Test fun `an unknown kind of item is counted and a placeholder isn't`() {
        val plan = plan(app('a', 0.0, 0.0).copy(type = 1001), app('a', 0.0, 0.0).copy(type = null), app('a', 0.0, 0.0).copy(type = -1))
        assertEquals(mapOf(NovaSkip.UNKNOWN to 2), plan.report.leftOut)
        assertTrue(plan.isEmpty)
        assertTrue(plan(grid = NovaGrid()).isEmpty)
    }

    @Test fun `random backups never overlap, and every item is placed or counted`() {
        repeat(3_000) { seed ->
            val random = Random(seed)
            val rows = randomRows(random)
            val phone =
                phone.copy(
                    hidden = setOf("app.x", "app.y"),
                    canPin = random.nextBoolean(),
                    profiles = listOf(ProfileState(AppProfile.WORK, 12, false)),
                    pages = listOf("home", "custom_1").take(random.nextInt(1, 3)),
                )

            fun sizeOrNull(max: Int) = random.nextInt(max).takeIf { it > 0 }
            val backup =
                NovaBackup(
                    rows,
                    NovaGrid(sizeOrNull(13), sizeOrNull(15), sizeOrNull(9)),
                    if (random.nextBoolean()) listOf(2, 0) else emptyList(),
                )
            val plan = planNovaImport(backup, phone, random.nextBoolean())
            val report = plan.report
            val trace = "seed $seed: $report"

            val counted = report.apps + report.folders + report.widgets + report.shortcuts + report.leftOut.values.sum()
            assertEquals(trace, onHomeScreen(rows), counted)
            assertTrue(trace, report.moved <= counted)
            for (zone in plan.layout.zones) {
                plan.layout.items(zone).forEach { assertTrue("$trace\n$zone: $it", plan.layout.fits(zone, it)) }
                assertTrue("$trace\nempty page $zone", isDock(zone) || zone == "home" || plan.layout.items(zone).isNotEmpty())
            }
            assertEquals("$trace\nchanged on reload", plan.layout, plan.layout.sanitized())
            assertEquals(trace, plan.layout.pages.keys - phone.pages.toSet(), plan.newPages.toSet())
            assertFalse(trace, plan.layout.toString().let { "app.x" in it || "app.y" in it })
        }
    }

    private fun randomRows(random: Random): List<NovaRow> {
        fun position() = if (random.nextInt(40) == 0) Double.NaN else random.nextInt(-2, 20) / 2.0

        fun span() = random.nextInt(0, 9) / 2.0
        val containers = listOf(HOME, HOME, HOME, DOCK, -208L)
        return List(random.nextInt(120)) { i ->
            val name = "app." + ('a' + random.nextInt(26))
            NovaRow(
                id = if (random.nextInt(30) == 0) 1 else i + 1L,
                container = if (random.nextInt(3) == 0) random.nextLong(1, 40) else containers.random(random),
                type = listOf(0, 0, 0, 1, 2, 2, 4, 4, 5, 6, 1001, -1, null).random(random),
                x = position(),
                y = position(),
                screen = random.nextLong(4),
                spanX = span(),
                spanY = span(),
                title = "Title $i",
                target =
                    NovaTarget(
                        packageName = if (random.nextInt(8) == 0) "not.here" else name,
                        className = if (random.nextInt(8) == 0) "" else "$name.Main",
                        shortcutId = if (random.nextInt(4) == 0) "s$i" else "",
                        folder = (-208L).takeIf { random.nextInt(10) == 0 },
                        isPlain = random.nextBoolean(),
                    ),
                provider = listOf("app.a/.Widget", "app.a/.Widget", "not.here/.Widget", "").random(random),
                profile = listOf(-1L, -1, 0, 10).random(random),
                rank = random.nextLong(5),
            )
        }
    }

    /** How many rows Nova shows on the home screen, worked out apart from the code under test. */
    private fun onHomeScreen(rows: List<NovaRow>): Int {
        val real = rows.filter { it.type != -1 }.toMutableList()
        val reached = real.filter { it.container == HOME || it.container == DOCK }.toMutableList()
        real -= reached.toSet()
        var next = 0
        while (next < reached.size) {
            val row = reached[next++]
            if (row.type != 2) continue
            val inside = real.filter { it.container == (row.target.folder ?: row.id) }
            real -= inside.toSet()
            reached += inside
        }
        return reached.size
    }
}
