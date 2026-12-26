package com.ailauncher.app.domain.home

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Thousands of random edits with fixed seeds. Whatever the order, items never overlap or
 * leave their grid, ids stay unique, and nothing disappears unless it was removed.
 */
class HomeLayoutFuzzTest {
    private val zones = listOf("home", "second") + List(MAX_DOCK_PAGES, ::dockZone)

    @Test fun `random edits keep the layout sound and lose nothing`() {
        repeat(200) { seed ->
            val random = Random(seed)
            var layout = HomeLayout(columns = random.nextInt(3, 9), rows = random.nextInt(4, 13))
            var nextThing = 0
            val expected = mutableSetOf<String>()
            val history = ArrayDeque<String>()

            repeat(300) {
                val items = layout.zones.flatMap { layout.items(it) }
                val item = items.randomOrNull(random)
                val zone = zones.random(random)
                val x = random.nextInt(-1, layout.columns + 1)
                val y = random.nextInt(-1, layout.rowsIn(zone) + 1)
                val w = random.nextInt(0, 5)
                val h = random.nextInt(0, 4)
                val op = random.nextInt(21)
                history.addLast("$op zone=$zone at=$x,$y size=${w}x$h item=$item")
                if (history.size > 5) history.removeFirst()

                val next =
                    when (op) {
                        0, 1 -> {
                            val content = content(random, nextThing)
                            layout.add(zone, content, maxOf(w, 1), maxOf(h, 1))?.also {
                                nextThing++
                                expected += things(content)
                            }
                        }

                        2 -> {
                            item?.let { layout.moveOrSwap(it.id, zone, x, y) }
                        }

                        3 -> {
                            item?.let { layout.resize(it.id, w, h) }
                        }

                        4 -> {
                            item?.let { gone -> layout.remove(gone.id)?.also { expected -= things(gone).toSet() } }
                        }

                        5 -> {
                            layout.regrid(random.nextInt(2, 10), random.nextInt(3, 14))
                        }

                        6 -> {
                            item?.let {
                                val page = DrawnGrid(0f, 0f, 1000f, 1500f, layout.rows)
                                val dock = DrawnGrid(0f, 1500f, 1000f, 300f, random.nextInt(1, HomeLayout.DOCK_ROWS + 1))
                                val left = random.nextInt(-500, 1500).toFloat()
                                val top = random.nextInt(-500, 2500).toFloat()
                                val to =
                                    layout.landing(
                                        it,
                                        left,
                                        top,
                                        100f,
                                        "second",
                                        page,
                                        dock.takeIf { random.nextBoolean() },
                                        random.nextBoolean(),
                                        dockZone(random.nextInt(MAX_DOCK_PAGES)),
                                    )
                                assertTrue("seed $seed: $to", to.x in 0 until layout.columns && to.y in 0 until layout.rowsIn(to.zone))
                                layout.drop(it.id, to.zone, to.x, to.y, to.squarely, "New", random.nextBoolean())
                            }
                        }

                        7 -> {
                            item?.let { layout.nudge(it.id, random.nextInt(-1, 2), 1) }
                        }

                        8 -> {
                            item?.let { layout.nudge(it.id, if (random.nextBoolean()) 1 else -1, 0) }
                        }

                        10 -> {
                            item?.let { layout.moveToPage(it.id, if (random.nextBoolean()) "home" else "second") }
                        }

                        18 -> {
                            val content = HomeContent.App(AppRef("pinned.$nextThing"))
                            layout.pinToDock(content)?.also {
                                nextThing++
                                expected += things(content)
                            }
                        }

                        17 -> {
                            item?.let { layout.moveToDock(it.id) }
                        }

                        in 11..16 -> {
                            item?.let { layout.stackEdit(op - 11, it, random, HomeContent.Widget(100_000 + nextThing)) }?.also {
                                nextThing++
                                val now = it.all().flatMap(::things).toSet()
                                if (op - 11 in ADDING) expected += now - expected
                                if (op - 11 in REMOVING) expected -= (expected - now).single()
                            }
                        }

                        9 -> {
                            val content = HomeContent.Shortcut("pin.$nextThing", "id", "Pin")
                            layout.addPinned(listOf("home", "second"), content, maxOf(w, 1), maxOf(h, 1))?.also {
                                nextThing++
                                expected += things(content)
                            }
                        }

                        else -> {
                            val stored = Json.encodeToString(HomeLayout.serializer(), layout)
                            val read = Json.decodeFromString(HomeLayout.serializer(), stored).sanitized()
                            assertEquals("seed $seed: a sound layout changed on reload", items.toSet(), read.all().toSet())
                            read
                        }
                    }
                if (next != null) layout = next

                val trace = "seed $seed, last edits:\n" + history.joinToString("\n")
                assertSound(layout, trace)
                assertEquals(trace, expected, layout.all().flatMap(::things).toSet())
                assertEquals("$trace\nsomething is there twice", expected.size, layout.all().sumOf { things(it).size })
            }
        }
    }

    @Test fun `a copy for any screen has everything and is sound`() {
        repeat(3_000) { seed ->
            val random = Random(seed)
            var layout = HomeLayout(columns = random.nextInt(3, 9), rows = random.nextInt(4, 13))
            repeat(random.nextInt(60)) { n ->
                val sized =
                    layout.add(
                        zones.random(random),
                        content(random, n),
                        random.nextInt(1, layout.columns + 1),
                        random.nextInt(1, 4),
                    )
                layout = sized ?: layout.add(zones.random(random), content(random, n)) ?: layout
                val item = layout.all().randomOrNull(random)
                if (item != null && n % 3 == 0) layout = layout.stackEdit(0, item, random, HomeContent.Widget(100_000 + n)) ?: layout
            }
            val fit = random.nextInt(4, 13)
            val copy = layout.copyForScreen(fit)
            val trace = "seed $seed, $fit rows fit\n$layout\n$copy"
            assertSound(copy, trace)
            assertEquals(trace, HomeLayout.MAX_COLUMNS, copy.columns)
            assertTrue(trace, copy.rows <= layout.rows)
            assertEquals(trace, layout.nextId, copy.nextId)
            assertEquals(trace, layout.zones, copy.zones)
            for (zone in layout.zones) {
                val before = layout.items(zone).associateBy { it.id }
                val after = copy.items(zone).associateBy { it.id }
                assertEquals("$trace\n$zone", before.keys, after.keys)
                after.forEach { (id, item) ->
                    val old = before.getValue(id)
                    assertEquals(trace, old.entries, item.entries)
                    if (item.spanX to item.spanY != old.spanX to old.spanY) {
                        assertTrue("$trace\nchanged size: $item", item.entries.all { it is HomeContent.Block } && !isDock(zone))
                        assertTrue("$trace\ntoo small: $item", item.spanX * item.spanY * 2 >= old.spanX * old.spanY)
                    }
                }
            }
        }
    }

    @Test fun `random work with several layouts never touches one that isn't open`() {
        repeat(200) { seed ->
            val random = Random(seed)
            var layouts = HomeLayouts(HomeLayout())
            // What each layout should be, kept separately from the code under test.
            val expected = mutableMapOf(HomeLayouts.MAIN to layouts.main)
            var active = HomeLayouts.MAIN
            val screens = mutableMapOf<ScreenShape, String>()

            repeat(200) { n ->
                val shape = ScreenShape.entries.random(random)
                val id = (expected.keys + "gone").random(random)
                val next =
                    when (random.nextInt(13)) {
                        8 -> {
                            val added = HomeLayout(columns = 4).add("home", content(random, 1_000 + n))!!
                            layouts.addAndOpen("a$n", "Added $n", added)?.also {
                                expected["a$n"] = added
                                active = "a$n"
                            }
                        }

                        9 -> {
                            layouts.useFor(shape, id)?.also { screens[shape] = id }
                        }

                        10 -> {
                            layouts.open(id, shape)?.also { if (shape in screens) screens[shape] = id else active = id }
                        }

                        11 -> {
                            layouts.addCopyFor(shape, "s$n", "Screen $n", 5)?.also {
                                expected["s$n"] = expected.getValue(active).copyForScreen(5)
                                screens[shape] = "s$n"
                            }
                        }

                        12 -> {
                            val content = HomeContent.Shortcut("pin.$n", "id", "Pin")
                            val pin = { layout: HomeLayout -> layout.addPinned(listOf("home"), content) }
                            layouts.addPinned(listOf("home"), content)?.also {
                                (screens.values + active).toSet().forEach { used ->
                                    pin(expected.getValue(used))?.let { expected[used] = it }
                                }
                            }
                        }

                        0 -> {
                            layouts.saveCopy("l$n", "Name $n")?.also { expected["l$n"] = expected.getValue(active) }
                        }

                        1 -> {
                            layouts.delete(id)?.also {
                                expected -= id
                                screens.values.removeAll { it == id }
                                if (active == id) active = HomeLayouts.MAIN
                            }
                        }

                        2, 3 -> {
                            layouts.switchTo(id)?.also { active = id }
                        }

                        4 -> {
                            layouts.rename(id, "Other $n")
                        }

                        5 -> {
                            val app = "app.${random.nextInt(n + 1)}"
                            layouts.editEach { it.withoutApp(app, 0) }.also { expected.replaceAll { _, l -> l.withoutApp(app, 0) } }
                        }

                        else -> {
                            val content = content(random, n)
                            val change = { layout: HomeLayout ->
                                val chosen = layout.items("home").randomOrNull(Random(n))
                                when {
                                    chosen != null && n % 3 == 0 -> {
                                        layout.remove(chosen.id)
                                    }

                                    chosen != null && n % 3 == 1 -> {
                                        layout.stackEdit(
                                            n % 6,
                                            chosen,
                                            Random(n),
                                            HomeContent.Widget(100_000 + n),
                                        )
                                    }

                                    else -> {
                                        layout.add("home", content)
                                    }
                                }
                            }
                            layouts.editActive(change)?.also { expected[active] = change(expected.getValue(active))!! }
                        }
                    }
                if (next != null) layouts = next

                assertEquals("seed $seed step $n", expected.keys, layouts.saved.mapTo(mutableSetOf(HomeLayouts.MAIN)) { it.id })
                assertEquals("seed $seed step $n", expected.size, layouts.all.size)
                assertEquals("seed $seed step $n", expected.getValue(active), layouts.active)
                ScreenShape.entries.forEach {
                    assertEquals("seed $seed step $n: $it", expected.getValue(screens[it] ?: active), layouts.shown(it))
                }
                expected.forEach { (key, layout) -> assertEquals("seed $seed step $n: $key", layout, layouts.layout(key)) }
                layouts.all.forEach { assertSound(it, "seed $seed step $n") }
                val widgets =
                    expected.values
                        .flatMap { it.all() }
                        .flatMap(::things)
                        .filter { it.startsWith("widget.") }
                assertEquals("seed $seed step $n", widgets.toSet(), layouts.all.widgetIds().mapTo(mutableSetOf()) { "widget.$it" })
            }
        }
    }

    @Test fun `undo goes back through random edits one by one`() {
        repeat(200) { seed ->
            val random = Random(seed)
            var layout = HomeLayout()
            var steps = UndoSteps()
            // The layouts to go back to, kept separately from the code under test.
            var expected = emptyList<HomeLayout>()

            repeat(150) { n ->
                val trace = "seed $seed step $n"
                val item = layout.all().randomOrNull(random)
                val x = random.nextInt(layout.columns)
                val y = random.nextInt(layout.rows)
                if (random.nextInt(4) == 0) {
                    val back = steps.back(layout)
                    assertEquals(trace, expected.lastOrNull()?.copy(nextId = layout.nextId), back?.first)
                    if (back != null) {
                        layout = back.first
                        steps = back.second
                        expected = expected.dropLast(1)
                    }
                } else {
                    val next =
                        when (random.nextInt(7)) {
                            0, 1 -> layout.add(zones.random(random), content(random, n))
                            2 -> item?.let { layout.remove(it.id) }
                            3, 4 -> item?.let { layout.stackEdit(random.nextInt(6), it, random, HomeContent.Widget(100_000 + n)) }
                            5 -> item?.let { layout.drop(it.id, zones.random(random), x, y, random.nextBoolean(), "New") }
                            else -> item?.let { layout.resize(it.id, x, y) }
                        } ?: return@repeat
                    if (next.copy(nextId = layout.nextId) != layout) expected = (expected + layout).takeLast(UndoSteps.MAX_STEPS)
                    steps = steps.after(layout, next)
                    layout = next
                }
                assertEquals(trace, expected.size, steps.layouts.size)
                assertSound(layout, trace)
            }
        }
    }

    @Test fun `any stored layout is made sound`() {
        repeat(2_000) { seed ->
            val random = Random(seed)

            fun items() =
                List(random.nextInt(0, 30)) { i ->
                    HomeItem(
                        id = random.nextLong(-2, 6),
                        x = random.nextInt(-5, 15),
                        y = random.nextInt(-5, 15),
                        spanX = random.nextInt(-3, 12),
                        spanY = random.nextInt(-3, 12),
                        content = content(random, seed * 100 + i),
                        stacked = List(maxOf(0, random.nextInt(-6, 9))) { content(random, seed * 100 + random.nextInt(40)) },
                        autoChange = random.nextBoolean(),
                    )
                }
            val bad =
                HomeLayout(
                    columns = random.nextInt(-5, 30),
                    rows = random.nextInt(-5, 30),
                    pages = mapOf("home" to items(), "second" to items()),
                    dock = items(),
                    nextId = random.nextLong(-5, 5),
                )
            val clean = bad.sanitized()
            assertSound(clean, "seed $seed")
            assertEquals("seed $seed: cleaning twice changed it", clean, clean.sanitized())
        }
    }

    /** One of the things the sheet of a stack can do, on [item]. */
    private fun HomeLayout.stackEdit(
        op: Int,
        item: HomeItem,
        random: Random,
        new: HomeContent.Widget,
    ): HomeLayout? {
        val entry = item.entries.random(random)
        return when (op) {
            0 -> stackPartners(item.id).randomOrNull(random)?.let { stackOnto(item.id, it.id) }
            1 -> addToStack(item.id, new)
            2 -> moveInStack(item.id, entry, if (random.nextBoolean()) 1 else -1)
            3 -> takeFromStack(item.id, entry)
            4 -> setAutoChange(item.id, random.nextBoolean())
            else -> if (entry is HomeContent.Widget) removeFromStack(item.id, entry) else null
        }
    }

    private fun content(
        random: Random,
        n: Int,
    ): HomeContent =
        when (random.nextInt(7)) {
            0, 1 -> HomeContent.App(AppRef("app.$n", "Main"))
            2 -> HomeContent.Folder("F$n", listOf(AppRef("app.$n.a", "Main"), AppRef("app.$n.b", "Main")))
            3, 4, 5 -> HomeContent.Widget(n)
            else -> HomeContent.Block(HomeBlock.entries.random(random))
        }

    /** What must survive edits: apps (also inside folders), widgets and shortcuts, by name. */
    private fun things(item: HomeItem): List<String> = item.entries.flatMap(::things)

    private fun things(content: HomeContent): List<String> =
        when (content) {
            is HomeContent.App -> listOf(content.app.packageName)
            is HomeContent.Folder -> content.apps.map { it.packageName }
            is HomeContent.Widget -> listOf("widget.${content.widgetId}")
            is HomeContent.Shortcut -> listOf(content.packageName)
            is HomeContent.Block -> emptyList()
        }

    private fun HomeLayout.all() = zones.flatMap { items(it) }

    private fun assertSound(
        layout: HomeLayout,
        trace: String,
    ) {
        assertTrue(trace, layout.columns in HomeLayout.MIN_COLUMNS..HomeLayout.MAX_COLUMNS)
        assertTrue(trace, layout.rows in HomeLayout.MIN_ROWS..HomeLayout.MAX_ROWS)
        val ids = layout.all().map { it.id }
        assertEquals("$trace\nduplicate ids", ids.size, ids.toSet().size)
        assertTrue("$trace\nid not below nextId", ids.all { it < layout.nextId })
        // Found another way: as SettingsRepository.storedWidgetIds reads them, from the text.
        val inText = WIDGET_ID.findAll(Json.encodeToString(HomeLayout.serializer(), layout)).map { it.groupValues[1].toInt() }
        assertEquals("$trace\nwidget ids", inText.toSet(), listOf(layout).widgetIds())
        assertTrue("$trace\ndock pages", layout.moreDock.size < MAX_DOCK_PAGES && layout.moreDock.lastOrNull()?.isEmpty() != true)
        for (zone in layout.zones) {
            for (item in layout.items(zone)) {
                assertTrue("$trace\nmisplaced in $zone: $item", layout.fits(zone, item))
                if (item.stacked.isEmpty()) {
                    assertTrue("$trace\nnothing to change to: $item", !item.autoChange)
                } else {
                    assertTrue("$trace\na stack in the dock", !isDock(zone))
                    assertTrue("$trace\n$item", item.entries.size in 2..MAX_STACK && item.entries.all { it.isStackable })
                    assertEquals("$trace\nthe same twice", item.entries.size, item.entries.toSet().size)
                }
            }
        }
    }

    private companion object {
        val ADDING = listOf(1)
        val REMOVING = listOf(5)
        val WIDGET_ID = Regex("\"widgetId\"\\s*:\\s*(\\d+)")
    }
}
