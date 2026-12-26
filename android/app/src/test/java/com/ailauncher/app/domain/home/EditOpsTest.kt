package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditOpsTest {
    private val page = "home"

    private fun app(name: String) = HomeContent.App(AppRef(name))

    private fun HomeLayout.at(id: Long) = find(id)!!.let { (zone, item) -> Triple(zone, item.x, item.y) }

    private val two =
        HomeLayout()
            .add(page, app("a"))!!
            .add(page, app("b"))!!

    @Test fun `dropping onto a same-size item swaps them`() {
        val swapped = two.moveOrSwap(1, page, 1, 0)!!
        assertEquals(Triple(page, 1, 0), swapped.at(1))
        assertEquals(Triple(page, 0, 0), swapped.at(2))
    }

    @Test fun `swapping works between the dock and a page`() {
        val layout = two.add(HomeLayout.DOCK, app("c"))!!
        val swapped = layout.moveOrSwap(1, HomeLayout.DOCK, 0, 0)!!
        assertEquals(Triple(HomeLayout.DOCK, 0, 0), swapped.at(1))
        assertEquals(Triple(page, 0, 0), swapped.at(3))
    }

    @Test fun `an item of another size is not swapped`() {
        val layout = two.add(page, HomeContent.Widget(7), 2, 2, at = 0 to 1)!!
        assertNull(layout.moveOrSwap(1, page, 0, 1))
    }

    @Test fun `a drop cell is rounded, clamped and mirrored`() {
        assertEquals(1 to 2, dropCell(90f, 210f, 100f, 100f, 5, 7, 1, 1, rtl = false))
        assertEquals(3 to 6, dropCell(900f, 900f, 100f, 100f, 5, 7, 2, 1, rtl = false))
        assertEquals(0 to 0, dropCell(-500f, -500f, 100f, 100f, 5, 7, 1, 1, rtl = false))
        // Two columns wide at the left edge of an RTL grid is logical column 3.
        assertEquals(3 to 0, dropCell(0f, 0f, 100f, 100f, 5, 7, 2, 1, rtl = true))
    }

    @Test fun `a resize drag changes whole cells within limits`() {
        assertEquals(2, spanAfterDrag(2, 40f, 100f, 5))
        assertEquals(3, spanAfterDrag(2, 60f, 100f, 5))
        assertEquals(1, spanAfterDrag(2, -900f, 100f, 5))
        assertEquals(5, spanAfterDrag(2, 900f, 100f, 5))
    }

    @Test fun `an uninstalled app leaves pages, dock and folders`() {
        val layout =
            two
                .add(page, HomeContent.Folder("f", listOf(AppRef("a"), AppRef("c"))))!!
                .add(HomeLayout.DOCK, app("a"))!!
        val result = layout.withoutApp("a", 0)
        assertEquals(listOf(app("b"), app("c")), result.items(page).map { it.content })
        assertEquals(emptyList<HomeItem>(), result.dock)
    }

    @Test fun `the same package in another profile stays`() {
        val layout = two.add(page, HomeContent.App(AppRef("a", userSerial = 10)))!!
        assertEquals(2, layout.withoutApp("a", 0).items(page).size)
    }

    @Test fun `deleted pages go with what was on them`() {
        val layout = two.add("custom_1", HomeContent.Widget(5), 2, 2)!!
        assertEquals(setOf(page), layout.withoutPagesExcept(setOf(page)).pages.keys)
    }

    @Test fun `adding apps skips the ones already there and stops when full`() {
        val small = HomeLayout(columns = 3, rows = 4).add(page, app("a"))!!
        val result = small.addApps(page, ('a'..'z').map { AppRef(it.toString()) })
        assertEquals(12, result.items(page).size)
        assertEquals(1, result.items(page).count { it.content == app("a") })
    }

    @Test fun `dropping squarely on an icon makes a folder`() {
        val result = two.drop(1, page, 1, 0, squarely = true, newFolderName = "New")!!
        val folder = result.items(page).single()
        assertEquals(HomeContent.Folder("New", listOf(AppRef("b"), AppRef("a"))), folder.content)
        assertEquals(1, folder.x)
    }

    @Test fun `dropping off-centre on an icon swaps instead`() {
        val result = two.drop(1, page, 1, 0, squarely = false, newFolderName = "New")!!
        assertEquals(Triple(page, 1, 0), result.at(1))
        assertEquals(Triple(page, 0, 0), result.at(2))
    }

    @Test fun `a widget is never a folder target`() {
        val layout = two.add(page, HomeContent.Widget(7), 1, 1, at = 0 to 1)!!
        assertNull(layout.folderTarget(1, page, 0, 1))
        assertNull(layout.folderTarget(3, page, 0, 0))
    }

    @Test fun `a drop is square only near a cell`() {
        assertEquals(true, isSquarelyOnCell(110f, 190f, 100f, 100f))
        assertEquals(false, isSquarelyOnCell(140f, 200f, 100f, 100f))
    }

    @Test fun `an entry from the old dock counts as the same app`() {
        val migrated = HomeLayout().add(page, HomeContent.App(AppRef("a")))!!
        val full = AppRef("a", "a.Main")
        assertEquals(1, migrated.addApps(page, listOf(full)).items(page).size)
        val suggested = suggestFolders(listOf(SuggestionCandidate(full, AppCategory.GAMES)), migrated.appsOnHome())
        assertEquals(emptyList<SuggestedFolder>(), suggested)
    }

    @Test fun `a widget takes enough cells for its minimum size`() {
        assertEquals(3, widgetSpan(180f, 80f, 5))
        assertEquals(1, widgetSpan(0f, 80f, 5))
        assertEquals(5, widgetSpan(900f, 80f, 5))
    }

    @Test fun `a nudge passes over what cannot change places`() {
        val layout =
            HomeLayout(columns = 4, rows = 4)
                .add("home", HomeContent.Widget(1), at = 0 to 0)!!
                .add("home", HomeContent.Widget(2), 4, 1, at = 0 to 1)!!
        val id = layout.items("home").first().id
        val moved = layout.nudge(id, 0, 1)!!
        assertEquals(0 to 2, moved.find(id)!!.second.let { it.x to it.y })
        assertEquals(null, layout.nudge(id, -1, 0))
        assertEquals(
            1 to 0,
            layout
                .nudge(id, 1, 0)!!
                .find(id)!!
                .second
                .let { it.x to it.y },
        )
    }

    @Test fun `a folder never takes the same app twice`() {
        // An entry carried over from the old dock has no activity name.
        val layout =
            HomeLayout()
                .add("home", HomeContent.App(AppRef("gmail")))!!
                .add("home", HomeContent.App(AppRef("gmail", ".Main")))!!
        val (first, second) = layout.items("home").map { it.id }
        assertEquals(null, layout.combine(second, first, "F"))
        assertEquals(listOf(AppRef("a")), listOf(AppRef("a"), AppRef("a", ".Main")).distinctApps())
    }

    @Test fun `smaller widget sizes go by area then squareness`() {
        assertEquals(listOf(2 to 2, 2 to 1, 1 to 2, 1 to 1), sizesUpTo(2, 2))
        val sizes = sizesUpTo(4, 2)
        assertEquals(4 to 2, sizes.first())
        assertEquals(true, sizes.indexOf(4 to 1) < sizes.indexOf(1 to 2))
    }

    @Test fun `a search block on another page is no way to this page's menu`() {
        val layout = two.add("custom_1", HomeContent.Block(HomeBlock.SEARCH), 5, 1)!!
        assertEquals(true, layout.hasSearchBlock("custom_1"))
        assertEquals(false, layout.hasSearchBlock("home"))
        val inDock = layout.moveToDock(layout.items("custom_1").first { it.content == HomeContent.Block(HomeBlock.SEARCH) }.id)!!
        assertEquals("the dock is under every page", true, inDock.hasSearchBlock("home"))
    }

    @Test fun `missing blocks are the ones on no page`() {
        val layout = two.add("custom_1", HomeContent.Block(HomeBlock.SEARCH), 5, 1)!!
        assertEquals(HomeBlock.entries - HomeBlock.SEARCH, layout.missingBlocks())
    }

    @Test fun `an item moves to the first free spot of another page, or stays`() {
        val layout =
            two
                .add("second", app("c"))!!
                .add(page, HomeContent.Widget(7), 2, 2)!!
        assertEquals(Triple("second", 1, 0), layout.moveToPage(1, "second")!!.at(1))
        assertEquals(Triple("second", 1, 0), layout.moveToPage(4, "second")!!.at(4))
        val full = layout.add("second", HomeContent.Widget(8), layout.columns, layout.rows - 1, at = 0 to 1)!!
        assertNull("too big for what is left", full.moveToPage(4, "second"))
        assertNull(layout.moveToPage(99, "second"))
    }

    @Test fun `out of a folder an app goes only to a page that is there`() {
        val folder = HomeContent.Folder("f", listOf(AppRef("a"), AppRef("b"), AppRef("c")))
        val layout =
            HomeLayout(columns = 3, rows = 4)
                .add(page, folder)!!
                .add(page, HomeContent.Widget(5), 3, 3, at = 0 to 1)!!
                .add(page, HomeContent.Widget(6), 2, 1)!!
                // A page that was deleted while another layout was open.
                .withItems("gone", emptyList())
        val pages = PagesSettings(enabledPages = listOf(LauncherPage.HOME, LauncherPage("there", "2", "tab", isBuiltIn = false)))
        val out = layout.takeOutOfFolder(1, AppRef("a"), pages.gridPages)!!
        assertEquals(listOf(app("a")), out.items("there").map { it.content })
        val nowhere = layout.takeOutOfFolder(1, AppRef("a"), listOf(page))!!
        assertEquals(emptyList<HomeItem>(), nowhere.items("gone"))
        assertEquals(folder.copy(apps = folder.apps.drop(1)), nowhere.find(1)!!.second.content)
    }

    private val withWidget = HomeLayout(columns = 4, rows = 5).add("home", HomeContent.Widget(1, "a/.W"), 3, 4)!!

    @Test fun `a widget dropped on the dock becomes as tall as the dock`() {
        val dropped = withWidget.drop(1, HomeLayout.DOCK, 1, 0, squarely = true, newFolderName = "New")!!
        assertEquals(listOf(HomeItem(1, 1, 0, 3, 2, HomeContent.Widget(1, "a/.W"))), dropped.dock)
        assertEquals(2, dropped.usedDockRows())
        assertNull("no taller there", dropped.resize(1, 3, 3))
        val full = withWidget.add(HomeLayout.DOCK, app("a"), at = 2 to 1)!!
        assertNull("nor half in", full.drop(1, HomeLayout.DOCK, 1, 0, squarely = true, newFolderName = "New"))
    }

    @Test fun `without dragging it goes to the dock as large as there is room`() {
        val icons =
            (0 until MAX_DOCK_PAGES).fold(withWidget) { layout, i ->
                layout.add(dockZone(i), app("a$i"), at = 0 to 0)!!.add(dockZone(i), app("b$i"), at = 3 to 0)!!
            }
        val item = icons.moveToDock(1)!!.dock.single { it.id == 1L }
        assertEquals(listOf(1, 0, 2, 2), listOf(item.x, item.y, item.spanX, item.spanY))
        val taken = (0 until 8 * MAX_DOCK_PAGES).fold(withWidget) { layout, i -> layout.pinToDock(app("app$i"))!! }
        assertNull(taken.moveToDock(1))
    }

    @Test fun `a stack stays out of the dock`() {
        val stack = withWidget.addToStack(1, HomeContent.Widget(2, "b/.W"))!!
        assertNull(stack.moveToDock(1))
        assertNull(stack.drop(1, HomeLayout.DOCK, 0, 0, squarely = true, newFolderName = "New"))
    }

    @Test fun `a widget in the dock survives a new grid and a reload`() {
        val layout = withWidget.moveToDock(1)!!.add(HomeLayout.DOCK, app("a"))!!
        assertEquals(
            "three columns of widget leave no cell",
            listOf(2L),
            layout
                .regrid(3, 5)!!
                .moreDock
                .single()
                .map { it.id },
        )
        assertEquals(
            setOf(1L, 2L),
            layout
                .regrid(5, 6)!!
                .dock
                .map { it.id }
                .toSet(),
        )
        assertEquals(layout, layout.sanitized())
    }
}
