package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.home.ScreenShape.LANDSCAPE
import com.ailauncher.app.domain.home.ScreenShape.LARGE
import com.ailauncher.app.domain.home.ScreenShape.NORMAL
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.during
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenLayoutsTest {
    private fun app(name: String) = HomeContent.App(AppRef(name))

    private val main = HomeLayout().add("home", app("a"))!!
    private val wide = HomeLayout(columns = 8, rows = 4).add("home", app("b"))!!
    private val office = HomeLayout().add("home", app("c"))!!
    private val all = HomeLayouts(main, listOf(NamedLayout("wide", "Wide", wide), NamedLayout("office", "Office", office)))
    private val turned = all.useFor(LANDSCAPE, "wide")!!

    @Test fun `each window size has its kind`() {
        val kinds =
            mapOf(
                (411f to 891f) to NORMAL,
                (360f to 640f) to NORMAL,
                (411f to 797f) to NORMAL,
                (800f to 360f) to LANDSCAPE,
                (891f to 411f) to LANDSCAPE,
                (640f to 360f) to LANDSCAPE,
                (841f to 701f) to LARGE,
                (701f to 841f) to LARGE,
                (852f to 883f) to LARGE,
                (800f to 1280f) to LARGE,
                (600f to 600f) to LARGE,
                (411f to 400f) to NORMAL,
                (640f to 800f) to LARGE,
                (640f to 590f) to LANDSCAPE,
                (568f to 320f) to NORMAL,
                (Float.NaN to Float.NaN) to NORMAL,
            )
        kinds.forEach { (size, kind) -> assertEquals("$size", kind, screenShape(size.first, size.second)) }
    }

    @Test fun `without anything set every screen shows the opened layout`() {
        assertEquals(listOf("office", "office", "office"), ScreenShape.entries.map(all.switchTo("office")!!::shownId))
        assertEquals(setOf(HomeLayouts.MAIN), all.idsInUse)
    }

    @Test fun `a screen with its own layout wins over the opened one`() {
        val open = turned.switchTo("office")!!
        assertEquals(listOf("office", "wide", "office"), ScreenShape.entries.map(open::shownId))
        assertEquals(wide, open.shown(LANDSCAPE))
        assertEquals(setOf("office", "wide"), open.idsInUse)
    }

    @Test fun `a moment changes the opened layout and not the screen's own`() {
        val work = turned.during(HomeMoment("m", layoutId = "office"))!!
        assertEquals("office" to "wide", work.shownId(NORMAL) to work.shownId(LANDSCAPE))
        assertEquals(HomeLayouts.MAIN to "wide", work.during(null)!!.let { it.shownId(NORMAL) to it.shownId(LANDSCAPE) })
    }

    @Test fun `a screen whose layout is gone shows the opened one`() {
        val lost = all.copy(screens = mapOf("large" to "gone"))
        assertEquals(HomeLayouts.MAIN, lost.shownId(LARGE))
        assertEquals(setOf(HomeLayouts.MAIN), lost.idsInUse)
    }

    @Test fun `opening a layout on a screen with its own changes only that screen`() {
        val opened = turned.open("office", LANDSCAPE)!!
        assertEquals(HomeLayouts.MAIN, opened.activeId)
        assertEquals("office", opened.shownId(LANDSCAPE))
        assertEquals("office", turned.open("office", NORMAL)!!.activeId)
        assertEquals("a screen without one", "office", turned.open("office", LARGE)!!.activeId)
        assertNull(turned.open("gone", LANDSCAPE))
    }

    @Test fun `deleting a layout frees the screens that used it`() {
        val left = turned.useFor(LARGE, "wide")!!.delete("wide")!!
        assertEquals(emptyMap<String, String>(), left.screens)
        assertEquals("another one's stays", turned.screens, turned.delete("office")!!.screens)
    }

    @Test fun `a new copy keeps the former layout and is made from the usual one`() {
        val copied = turned.during(HomeMoment("m", layoutId = "office"))!!.addCopyFor(LANDSCAPE, "new", "Landscape", 5)!!
        assertEquals(main.copyForScreen(5), copied.shown(LANDSCAPE))
        assertEquals(wide, copied.layout("wide"))
        assertEquals("office", copied.activeId)
        assertNull(turned.addCopyFor(LANDSCAPE, "wide", "Again", 5))
        assertNull(turned.addCopyFor(NORMAL, "new", "Upright", 5))
    }

    @Test fun `going back to the same as always keeps the layout in the list`() {
        val back = turned.useFor(LANDSCAPE, null)!!
        assertEquals(all, back)
        assertNull(turned.useFor(NORMAL, "wide"))
        assertNull(turned.useFor(LANDSCAPE, "gone"))
    }

    @Test fun `keep it upright is no layout, and only for a phone`() {
        val upright = all.useFor(LANDSCAPE, KEEP_UPRIGHT)!!
        assertEquals(HomeLayouts.MAIN, upright.shownId(LANDSCAPE))
        assertEquals("office", upright.open("office", LANDSCAPE)!!.activeId)
        assertNull(all.useFor(LARGE, KEEP_UPRIGHT))
    }

    @Test fun `a pin goes to the opened layout and every screen's own, and not to the others`() {
        val widget = HomeContent.Widget(7, "p/w")
        val sizes = mutableListOf<Int>()
        val pinned =
            turned.addPinned(listOf("home"), widget) {
                sizes += it.columns
                2 to 1
            }!!
        assertEquals(listOf(5, 8), sizes)
        val added = pinned.all.map { layout -> layout.items("home").count { it.content == widget } }
        assertEquals(listOf(1, 1, 0), added)
    }

    @Test fun `a pin is added once to a layout that is used twice, and where there is room`() {
        val widget = HomeContent.Widget(7)
        val twice = turned.useFor(LARGE, "wide")!!.switchTo("wide")!!
        val added = twice.addPinned(listOf("home"), widget)!!
        assertEquals(1, added.shown(LARGE).items("home").count { it.content == widget })

        val full = main.add("home", HomeContent.Widget(1), 5, 6)!!.let { it.addApps("home", List(4) { n -> AppRef("n$n") }) }
        val someRoom = turned.copy(main = full)
        assertEquals(full, someRoom.addPinned(listOf("home"), widget)!!.main)
        assertNull(all.copy(main = full).addPinned(listOf("home"), widget))
    }

    @Test fun `an import during a moment stays when the moment ends`() {
        val during = turned.during(HomeMoment("m", layoutId = "office"))!!.addAndOpen("nova", "Nova", main)!!
        val after = during.during(null)!!
        assertEquals("nova" to "wide", after.shownId(NORMAL) to after.shownId(LANDSCAPE))
        assertEquals(
            "taking it back leaves the screens",
            turned.screens,
            after.takeBack("nova", HomeLayouts.MAIN, HomeLayouts.MAIN)!!.screens,
        )
    }
}
