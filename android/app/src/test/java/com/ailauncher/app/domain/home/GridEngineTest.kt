package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.home.HomeLayout.Companion.DOCK
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GridEngineTest {
    private fun app(name: String) = HomeContent.App(AppRef(name))

    private val widget = HomeContent.Widget(7, "p/w")

    private val empty = HomeLayout(columns = 5, rows = 6)

    private fun HomeLayout.ids(zone: String) = items(zone).map { it.id }.sorted()

    @Test fun `add fills the grid row by row and stops when full`() {
        var layout = empty
        repeat(30) { layout = layout.add("home", app("a$it"))!! }
        assertEquals(0 to 0, layout.items("home")[0].let { it.x to it.y })
        assertEquals(0 to 1, layout.items("home")[5].let { it.x to it.y })
        assertNull(layout.add("home", app("one-too-many")))
    }

    @Test fun `add at a taken or outside position is refused`() {
        val layout = empty.add("home", widget, 3, 2)!!
        assertNull(layout.add("home", app("a"), at = 2 to 1))
        assertNull(layout.add("home", app("a"), at = 5 to 0))
        assertNull(layout.add("home", widget, 6, 1))
        assertNotNull(layout.add("home", app("a"), at = 3 to 0))
    }

    @Test fun `two widgets sit side by side`() {
        val layout = empty.add("home", widget, 3, 2)!!.add("home", widget, 2, 1)!!
        assertEquals(listOf(0 to 0, 3 to 0), layout.items("home").map { it.x to it.y })
    }

    @Test fun `the dock takes ten single cells at most, or widgets and blocks up to its height`() {
        var layout = empty
        assertNotNull(layout.add(DOCK, widget, 5, 2))
        assertNotNull(layout.add(DOCK, HomeContent.Block(HomeBlock.SEARCH), 5, 1))
        assertNull(layout.add(DOCK, widget, 2, 3))
        assertNull("an icon is one cell", layout.add(DOCK, app("a"), 2, 1))
        repeat(10) { layout = layout.add(DOCK, app("a$it"))!! }
        assertNull(layout.add(DOCK, app("eleventh")))
    }

    @Test fun `move between a page and the dock keeps the item`() {
        val layout = empty.add("home", app("a"))!!
        val docked = layout.move(1, DOCK, 2, 1)!!
        assertEquals(emptyList<Long>(), docked.ids("home"))
        assertEquals(listOf(1L), docked.ids(DOCK))
        assertEquals(listOf(1L), docked.move(1, "home-2", 4, 5)!!.ids("home-2"))
    }

    @Test fun `move onto another item is refused, onto its own place allowed`() {
        val layout = empty.add("home", app("a"))!!.add("home", app("b"))!!
        assertNull(layout.move(1, "home", 1, 0))
        assertNotNull(layout.move(1, "home", 0, 0))
        assertNull(layout.move(99, "home", 3, 3))
    }

    @Test fun `resize shifts in from the edge and refuses a collision`() {
        val layout = empty.add("home", widget, at = 4 to 5)!!
        val grown = layout.resize(1, 3, 2)!!.items("home").single()
        assertEquals(2 to 4, grown.x to grown.y)
        val blocked = layout.add("home", app("a"), at = 3 to 5)!!
        assertNull(blocked.resize(1, 2, 1))
        assertNull(layout.resize(1, 6, 1))
    }

    @Test fun `regrid keeps what fits and relocates the rest`() {
        val layout = empty.add("home", app("a"), at = 4 to 5)!!.add("home", widget, 5, 2)!!
        val smaller = layout.regrid(4, 4)!!
        val items = smaller.items("home").associateBy { it.id }
        assertEquals(4, items.getValue(2).spanX)
        assertTrue(items.values.all { smaller.fits("home", it) })
        assertEquals(2, items.size)
    }

    @Test fun `regrid is refused rather than losing an item`() {
        var layout = empty
        repeat(30) { layout = layout.add("home", app("a$it"))!! }
        assertNull(layout.regrid(4, 4))
    }

    @Test fun `app onto app makes a folder, app onto folder joins it`() {
        val layout = empty.add("home", app("a"))!!.add("home", app("b"))!!.add("home", app("c"))!!
        val once = layout.combine(1, 2, "New")!!
        assertEquals(HomeContent.Folder("New", listOf(AppRef("b"), AppRef("a"))), once.find(2)!!.second.content)
        val twice = once.combine(3, 2, "ignored")!!
        assertEquals(3, (twice.find(2)!!.second.content as HomeContent.Folder).apps.size)
        assertEquals(listOf(2L), twice.ids("home"))
    }

    @Test fun `the same app twice makes no folder, a folder keeps its name`() {
        val twins = empty.add("home", app("a"))!!.add("home", app("a"))!!
        assertNull(twins.combine(1, 2, "x"))
        val layout = empty.add("home", HomeContent.Folder("kept", listOf(AppRef("a"), AppRef("b"))))!!.add("home", app("c"))!!
        assertEquals(
            "kept",
            (
                layout
                    .combine(1, 2, "New")!!
                    .find(2)!!
                    .second.content as HomeContent.Folder
            ).name,
        )
    }

    @Test fun `a damaged layout is made safe without losing what still fits`() {
        val damaged =
            HomeLayout(
                columns = 0,
                rows = 99,
                pages =
                    mapOf(
                        "home" to
                            listOf(
                                HomeItem(1, 0, 0, content = app("a")),
                                HomeItem(1, 0, 0, content = app("b")),
                                HomeItem(3, 9, 9, content = app("c")),
                                HomeItem(4, 1, 1, content = HomeContent.Folder("f", emptyList())),
                            ),
                    ),
                dock = listOf(HomeItem(5, 0, 0, 2, 2, widget), HomeItem(6, 2, 0, 2, 1, app("d"))),
            )
        val safe = damaged.sanitized()
        assertEquals(HomeLayout.MIN_COLUMNS to HomeLayout.MAX_ROWS, safe.columns to safe.rows)
        assertEquals(3, safe.items("home").size)
        assertTrue(safe.items("home").all { safe.fits("home", it) })
        assertEquals(
            3,
            safe
                .items("home")
                .map { it.id }
                .toSet()
                .size,
        )
        assertTrue(safe.items("home").all { it.id < safe.nextId })
        assertEquals("a widget may be there, a wide icon not", listOf(5L), safe.ids(DOCK))
        assertEquals(safe, safe.sanitized())
    }

    @Test fun `a paused profile's app never resolves to the personal copy`() {
        val personal =
            AppInfo("mail", "Mail", null, AppCategory.WORK, false, 0, 0, activityName = ".Main", userSerial = 0)
        val workRef = AppRef("mail", ".Main", 10)
        assertNull(workRef.resolve(listOf(personal), profileSerials = setOf(0L, 10L)))
        assertEquals(personal, workRef.resolve(listOf(personal), profileSerials = setOf(0L)))
    }

    @Test fun `widgets cannot be combined`() {
        val layout = empty.add("home", widget)!!.add("home", app("a"))!!
        assertNull(layout.combine(1, 2, "x"))
        assertNull(layout.combine(2, 1, "x"))
        assertNull(layout.combine(2, 2, "x"))
    }

    @Test fun `taking apps out of a folder shrinks it away`() {
        val folder = HomeContent.Folder("f", listOf(AppRef("a"), AppRef("b"), AppRef("c")))
        val layout = empty.add("home", folder)!!
        val two = layout.removeFromFolder(1, AppRef("a"), placeOn = "home")!!
        assertEquals(2, two.items("home").size)
        val single = two.removeFromFolder(1, AppRef("b"))!!
        assertEquals(app("c"), single.find(1)!!.second.content)
    }

    @Test fun `taking an app out with no room leaves the folder whole`() {
        var layout = empty.add("home", HomeContent.Folder("f", listOf(AppRef("a"), AppRef("b"), AppRef("c"))))!!
        repeat(29) { layout = layout.add("home", app("x$it"))!! }
        assertNull(layout.removeFromFolder(1, AppRef("a"), placeOn = "home"))
    }

    @Test fun `reorder inside a folder`() {
        val layout = empty.add("home", HomeContent.Folder("f", listOf(AppRef("a"), AppRef("b"), AppRef("c"))))!!
        val moved =
            layout
                .reorderInFolder(1, 2, 0)!!
                .find(1)!!
                .second.content as HomeContent.Folder
        assertEquals(listOf("c", "a", "b"), moved.apps.map { it.packageName })
        assertNull(layout.reorderInFolder(1, 0, 3))
    }

    /**
     * Thousands of random edits with a fixed seed. After every accepted one: no overlap,
     * nothing outside its grid, unique ids, and no app lost or duplicated.
     */
    @Test fun `random editing never corrupts the layout`() {
        repeat(20) { seed ->
            val random = Random(seed)
            var layout = HomeLayout(columns = 5, rows = 6)
            var nextApp = 0
            val apps = mutableSetOf<String>()

            fun zone() = listOf(DOCK, "home", "home-2").random(random)

            fun id() =
                layout.zones
                    .flatMap { layout.items(it) }
                    .randomOrNull(random)
                    ?.id ?: 0L

            repeat(1000) {
                val before = layout
                val next =
                    when (random.nextInt(7)) {
                        0 -> {
                            val name = "a${nextApp++}"
                            layout.add(zone(), app(name))?.also { apps += name }
                        }

                        1 -> {
                            layout.add(zone(), widget, random.nextInt(1, 6), random.nextInt(1, 4))
                        }

                        2 -> {
                            layout.move(id(), zone(), random.nextInt(-1, 6), random.nextInt(-1, 7))
                        }

                        3 -> {
                            layout.resize(id(), random.nextInt(0, 7), random.nextInt(0, 5))
                        }

                        4 -> {
                            layout.combine(id(), id(), "f")
                        }

                        5 -> {
                            layout.regrid(random.nextInt(3, 8), random.nextInt(4, 9))
                        }

                        else -> {
                            val target = id()
                            val content = layout.find(target)?.second?.content
                            if (random.nextBoolean() && content is HomeContent.Folder) {
                                layout.removeFromFolder(target, content.apps.random(random), placeOn = zone())
                            } else {
                                layout.remove(target)?.also {
                                    if (content is HomeContent.App) apps -= content.app.packageName
                                    if (content is HomeContent.Folder) apps -= content.apps.map { a -> a.packageName }.toSet()
                                }
                            }
                        }
                    }
                layout = next ?: before
                layout.assertSound(apps, "seed $seed step $it")
                assertEquals(layout, layout.sanitized())
            }
        }
    }

    private fun HomeLayout.assertSound(
        apps: Set<String>,
        where: String,
    ) {
        val all = zones.flatMap { items(it) }
        assertEquals(where, all.size, all.map { it.id }.toSet().size)
        assertTrue(where, all.all { it.id < nextId })
        zones.forEach { zone -> assertTrue("$where zone $zone", items(zone).all { fits(zone, it) }) }
        val placed =
            all.flatMap {
                when (val c = it.content) {
                    is HomeContent.App -> listOf(c.app.packageName)
                    is HomeContent.Folder -> c.apps.map { a -> a.packageName }
                    else -> emptyList()
                }
            }
        assertEquals(where, apps.sorted(), placed.sorted())
    }
}
