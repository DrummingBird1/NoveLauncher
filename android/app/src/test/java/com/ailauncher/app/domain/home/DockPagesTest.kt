package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.LauncherPage
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DockPagesTest {
    private fun app(name: String) = HomeContent.App(AppRef(name))

    private val second = dockZone(1)
    private val third = dockZone(2)

    /** Two rows of three. */
    private fun withApps(count: Int) =
        (0 until count).fold(HomeLayout(columns = 3, rows = 5)) { layout, i -> layout.pinToDock(app("a$i"))!! }

    @Test fun `the dock's pages are zones of their own`() {
        assertEquals(listOf("@dock", "@dock2", "@dock3"), (0..2).map(::dockZone))
        assertEquals(listOf(0, 1, 2), (0..2).map { dockPage(dockZone(it)) })
        assertEquals(listOf(null, null, null, null), listOf("home", "custom_1", "@dock0", "@dockx").map(::dockPage))
    }

    @Test fun `pinning opens a second and a third page and then refuses`() {
        assertEquals(emptyList<List<HomeItem>>(), withApps(6).moreDock)
        val full = withApps(18)
        assertEquals(listOf(6, 6), full.moreDock.map { it.size })
        assertTrue(withApps(17).hasRoomInDock())
        assertFalse(full.hasRoomInDock())
        assertNull(full.pinToDock(app("more")))
        assertNull("no fourth page", full.add(dockZone(3), app("more")))
    }

    @Test fun `an empty page at the end is not kept, one in the middle is`() {
        val third = HomeLayout().add(third, app("a"))!!
        assertEquals(listOf(0, 1), third.moreDock.map { it.size })
        assertEquals(listOf("@dock3"), third.shownDockZones(arranging = false))
        assertEquals(listOf("@dock", "@dock2", "@dock3"), third.shownDockZones(arranging = true))
        assertEquals(HomeLayout(nextId = 2), third.remove(1))
    }

    @Test fun `a page with only hidden things is left out, but not while arranging`() {
        val layout = withApps(1).add(second, app("bank"))!!.add(third, app("mail"))!!

        fun shown(
            arranging: Boolean,
            vararg hidden: String,
        ) = layout.shownDockZones(arranging) { (it.content as HomeContent.App).app.packageName in hidden }
        assertEquals(listOf("@dock", "@dock3"), shown(false, "bank"))
        assertEquals(listOf("@dock", "@dock2", "@dock3"), shown(true, "bank"))
        assertEquals("never none", listOf("@dock"), shown(false, "a0", "bank", "mail"))
    }

    @Test fun `while arranging there is one empty page to drop on`() {
        assertEquals(listOf("@dock"), HomeLayout().shownDockZones(arranging = true))
        assertEquals(listOf("@dock", "@dock2"), withApps(1).shownDockZones(arranging = true))
        assertEquals(listOf("@dock"), withApps(1).shownDockZones(arranging = false))
        val dropped = withApps(1).drop(1, second, 2, 0, squarely = true, newFolderName = "New")!!
        assertEquals(emptyList<HomeItem>(), dropped.dock)
        assertEquals(listOf(listOf(HomeItem(1, 2, 0, content = app("a0")))), dropped.moreDock)
    }

    @Test fun `the dock is as tall as its fullest page`() {
        val layout = withApps(1).add(second, HomeContent.Widget(1, "a/.W"), 2, 2)!!
        assertEquals(2, layout.usedDockRows())
    }

    @Test fun `a narrower grid moves on to the next page, after what is there`() {
        val wide = HomeLayout(columns = 4, rows = 5).add(HomeLayout.DOCK, HomeContent.Widget(1, "a/.W"), 4, 2)!!
        val narrow = wide.add(second, app("b"))!!.regrid(3, 5)!!
        assertEquals(listOf(3), narrow.dock.map { it.spanX })
        val row = (0 until 8).fold(HomeLayout(columns = 4, rows = 5)) { layout, i -> layout.pinToDock(app("a$i"))!! }
        val moved = row.add(second, app("b"), at = 0 to 0)!!.regrid(3, 5)!!
        assertEquals(6, moved.dock.size)
        assertEquals(
            listOf(9L, 4L, 8L),
            moved.moreDock
                .single()
                .sortedBy { it.x }
                .map { it.id },
        )
        val full = (0 until 24).fold(HomeLayout(columns = 4, rows = 5)) { layout, i -> layout.pinToDock(app("a$i"))!! }
        assertNull("18 places for 24", full.regrid(3, 5))
    }

    @Test fun `what is on a page too many looks for room on the others`() {
        val stored = HomeLayout(moreDock = List(5) { listOf(HomeItem(10L + it, 0, 0, content = app("a$it"))) }, nextId = 20)
        val sound = stored.sanitized()
        assertEquals(2, sound.moreDock.size)
        assertEquals(
            (10L..14L).toSet(),
            sound.dockZones
                .flatMap(sound::items)
                .map { it.id }
                .toSet(),
        )
        assertEquals(sound, sound.sanitized())
    }

    @Test fun `without dragging a widget goes whole to a further page rather than small to the first`() {
        val layout = withApps(4).add("home", HomeContent.Widget(1, "a/.W"), 3, 2)!!
        val moved = layout.moveToDock(5)!!
        assertEquals(listOf(HomeItem(5, 0, 0, 3, 2, HomeContent.Widget(1, "a/.W"))), moved.moreDock.single())
        assertNull("it is there", moved.moveToDock(5))
    }

    @Test fun `an uninstalled app leaves every page of the dock`() {
        assertEquals(17, withApps(18).withoutApp("a17", 0).let { it.dockZones.flatMap(it::items) }.size)
    }

    @Test fun `they are not stored until used, and an unknown item costs only itself`() {
        assertFalse(Json.encodeToString(HomeLayout.serializer(), withApps(6)).contains("moreDock"))
        val text = Json.encodeToString(HomeLayout.serializer(), withApps(8))
        assertEquals(withApps(8), Json.decodeFromString(HomeLayout.serializer(), text))
        val unknown = text.replaceFirst("\"moreDock\":[[", "\"moreDock\":[[{\"id\":90,\"x\":2,\"y\":1,\"content\":{\"type\":\"later\"}},")
        assertEquals(withApps(8), Json.decodeFromString(HomeLayout.serializer(), unknown))
    }

    @Test fun `they never become pages of the launcher`() {
        val layout = withApps(8)
        assertEquals(emptySet<String>(), layout.pages.keys)
        assertEquals(layout.zones, listOf(HomeLayout.DOCK, second))
        assertEquals(layout.moreDock, layout.add(LauncherPage.HOME.id, app("x"))!!.moreDock)
    }
}
