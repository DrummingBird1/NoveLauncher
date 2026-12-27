package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.RemovedPage
import com.ailauncher.app.domain.models.withoutPage
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeLayoutsTest {
    private fun layoutWith(vararg apps: String) =
        apps.fold(HomeLayout()) { layout, app -> layout.add("home", HomeContent.App(AppRef(app)))!! }

    private val one = HomeLayouts(layoutWith("a", "b"))
    private val two = one.saveCopy("w", " Work ")!!

    @Test fun `a saved copy starts as the active layout and doesn't open`() {
        assertEquals(listOf(NamedLayout("w", "Work", one.main)), two.saved)
        assertEquals(HomeLayouts.MAIN, two.activeId)
        assertEquals(one.main, two.active)
    }

    @Test fun `a layout made elsewhere is added and opened, and the others stay`() {
        val made = layoutWith("z")
        val added = two.addAndOpen("n", " Nova ", made)!!
        assertEquals(two.saved + NamedLayout("n", "Nova", made), added.saved)
        assertEquals(made, added.active)
        assertEquals(two, added.delete("n"))
        assertNull(two.addAndOpen("w", "Taken", made))
        assertNull(two.addAndOpen(HomeLayouts.MAIN, "Main", made))
        assertNull(two.addAndOpen("n", " ", made))
    }

    @Test fun `a blank name or a taken id is refused`() {
        assertNull(one.saveCopy("w", "  "))
        assertNull(two.saveCopy("w", "Again"))
        assertNull(one.saveCopy(HomeLayouts.MAIN, "Main"))
        assertNull(two.rename("w", ""))
    }

    @Test fun `an edit changes only the active layout`() {
        val edited = two.switchTo("w")!!.editActive { it.remove(1) }!!
        assertEquals(one.main, edited.main)
        assertEquals(one.main.remove(1), edited.active)

        val back = edited.switchTo(HomeLayouts.MAIN)!!.editActive { it.remove(2) }!!
        assertEquals(one.main.remove(2), back.main)
        assertEquals(one.main.remove(1), back.layout("w"))
    }

    @Test fun `a refused edit is refused as a whole`() = assertNull(two.editActive { null })

    @Test fun `deleting the open layout goes back to the main one`() {
        assertEquals(one, two.switchTo("w")!!.delete("w"))
        assertEquals(one, two.delete("w"))
    }

    @Test fun `the main layout can't be deleted or named, and an unknown one can't be opened`() {
        assertNull(two.delete(HomeLayouts.MAIN))
        assertNull(two.rename(HomeLayouts.MAIN, "x"))
        assertNull(two.switchTo("gone"))
        assertNull(two.delete("gone"))
    }

    @Test fun `renaming keeps the id and the content`() =
        assertEquals(listOf(NamedLayout("w", "Office", one.main)), two.rename("w", "Office ")!!.saved)

    @Test fun `an uninstalled app leaves every layout`() {
        val cleaned = two.editEach { it.withoutApp("a", 0) }
        assertEquals(
            listOf("b", "b"),
            cleaned.all.flatMap { it.items("home") }.map { (it.content as HomeContent.App).app.packageName },
        )
    }

    @Test fun `opening a layout brings back a deleted page it has things on, and only that`() {
        val layout = HomeLayout().add("custom_1", HomeContent.App(AppRef("a")))!!.withItems("custom_2", emptyList())
        val pages = PagesSettings(enabledPages = listOf(LauncherPage.HOME, LauncherPage.APPS))
        val back = pages.withPagesOf(layout)
        val page = LauncherPage("custom_1", "2", "home", isBuiltIn = false)
        assertEquals(listOf(LauncherPage.HOME, page, LauncherPage.APPS), back.enabledPages)
        assertEquals(listOf(page), back.customPages)
        assertEquals(back, back.withPagesOf(layout))
    }

    @Test fun `a page that is only switched off comes back under its own name`() {
        val page = LauncherPage("custom_1", "Work", "tab", isBuiltIn = false)
        val layout = HomeLayout().add("custom_1", HomeContent.App(AppRef("a")))!!
        val back = PagesSettings(customPages = listOf(page)).withPagesOf(layout)
        assertEquals(page, back.enabledPages[1])
        assertEquals(listOf(page), back.customPages)
    }

    @Test fun `pages come back after the last page of one's own that follows Home`() {
        fun own(id: String) = LauncherPage(id, id, "home", isBuiltIn = false)

        fun order(vararg pages: LauncherPage): List<String> {
            val layout = HomeLayout().add("n1", HomeContent.App(AppRef("a")))!!.add("n2", HomeContent.App(AppRef("b")))!!
            return PagesSettings(enabledPages = pages.toList()).withPagesOf(layout).enabledPages.map { it.id }
        }
        val (home, apps, news) = Triple(LauncherPage.HOME, LauncherPage.APPS, LauncherPage.NEWS)
        assertEquals(listOf("home", "n1", "n2", "apps", "news"), order(home, apps, news))
        assertEquals(listOf("home", "apps", "x", "n1", "n2", "news"), order(home, apps, own("x"), news))
        assertEquals(listOf("x", "home", "n1", "n2", "news"), order(own("x"), home, news))
        assertEquals(listOf("apps", "news", "n1", "n2"), order(apps, news))
    }

    @Test fun `a page that was deleted goes back to its place, and an unknown one beside Home`() {
        val back = pages.withoutPage("p").withPagesOf(layoutOn("p", "new"))
        assertEquals(listOf("home", "p", "q", "new", "apps"), back.enabledPages.map { it.id })
        assertEquals(emptyList<RemovedPage>(), back.removedPages)
    }

    @Test fun `a name that is taken gets a number`() {
        val none = HomeLayouts(HomeLayout())
        assertEquals("Before Calm", none.freeName("Before Calm"))
        val one = none.saveCopy("a", "Before Calm")!!
        assertEquals("Before Calm 2", one.freeName("Before Calm"))
        assertEquals("Before Calm 3", one.saveCopy("b", "Before Calm 2")!!.freeName("Before Calm"))
        assertEquals("Before Calm 2", one.saveCopy("b", "Before Calm 3")!!.freeName("Before Calm"))
    }

    @Test fun `a big change saves the open layout first, whichever it is`() {
        val mine = HomeLayout().add("home", HomeContent.App(AppRef("mine")))!!
        val all = HomeLayouts(HomeLayout(), listOf(NamedLayout("w", "Work", mine)), activeId = "w")
        val after = all.editKeepingCopy("w", "c", "Before Calm") { HomeLayout(rows = 7) }!!
        assertEquals("w", after.activeId)
        assertEquals(HomeLayout(rows = 7), after.active)
        assertEquals(NamedLayout("c", "Before Calm", mine), after.saved.last())
        assertEquals(all.main, after.main)
        assertNull(all.editKeepingCopy("w", "c", "Before Calm") { null })
        val other = all.editKeepingCopy(HomeLayouts.MAIN, "c", "Before Calm") { HomeLayout(rows = 7) }!!
        assertEquals("a layout that is shown without being open", listOf(HomeLayout(rows = 7), mine, all.main), other.all)
    }

    private fun page(id: String) = LauncherPage(id, "Page $id", "tab", isBuiltIn = false)

    private fun layoutOn(vararg pages: String) = pages.fold(HomeLayout()) { layout, id -> layout.add(id, HomeContent.App(AppRef("a")))!! }

    private val pages =
        PagesSettings(
            enabledPages = listOf(LauncherPage.HOME, page("p"), page("q"), LauncherPage.APPS),
            customPages = listOf(page("p"), page("q")),
        )

    @Test fun `deleted pages come back as they were, in their places`() {
        for (order in listOf(listOf("p", "q"), listOf("q", "p"))) {
            val deleted = order.fold(pages) { left, id -> left.withoutPage(id) }
            assertEquals(listOf(LauncherPage.HOME, LauncherPage.APPS), deleted.enabledPages)
            assertEquals(emptyList<LauncherPage>(), deleted.customPages)
            val back = deleted.withPagesOf(layoutOn("p", "q"))
            assertEquals(pages.enabledPages, back.enabledPages)
            assertEquals(pages.customPages.toSet(), back.customPages.toSet())
            assertEquals(emptyList<RemovedPage>(), back.removedPages)
        }
        val one = pages.withoutPage("p").withoutPage("q").withPagesOf(layoutOn("q"))
        assertEquals(listOf("home", "q", "apps"), one.enabledPages.map { it.id })
        assertEquals("the other one is still remembered", listOf("p"), one.removedPages.map { it.page.id })
    }

    @Test fun `a page that was off, or a place that is not there, comes back at the end`() {
        val off = pages.copy(enabledPages = listOf(LauncherPage.HOME)).withoutPage("p")
        assertEquals(listOf(LauncherPage.HOME, page("p")), off.withPagesOf(layoutOn("p")).enabledPages)
        val far = PagesSettings(enabledPages = listOf(LauncherPage.HOME), removedPages = listOf(RemovedPage(page("p"), 9)))
        assertEquals(listOf(LauncherPage.HOME, page("p")), far.withPagesOf(layoutOn("p")).enabledPages)
    }

    @Test fun `a deleted page is remembered only for a layout that isn't open`() {
        val deleted = pages.withoutPage("p").withoutPage("q")
        val layouts = HomeLayouts(layoutOn("p"), listOf(NamedLayout("w", "Work", layoutOn("q"))), activeId = "w")
        assertEquals(listOf("p"), deleted.withRemovedPagesFor(layouts).removedPages.map { it.page.id })
        assertEquals(listOf("q"), deleted.withRemovedPagesFor(layouts.copy(activeId = HomeLayouts.MAIN)).removedPages.map { it.page.id })
        val both = layouts.useFor(ScreenShape.LARGE, HomeLayouts.MAIN)!!
        assertEquals("a screen's own is in use too", emptyList<RemovedPage>(), deleted.withRemovedPagesFor(both).removedPages)
    }

    @Test fun `a restore remembers the pages it doesn't bring`() {
        val restored = PagesSettings(enabledPages = listOf(LauncherPage.HOME, LauncherPage.APPS)).rememberingPagesOf(pages.withoutPage("q"))
        assertEquals(pages.enabledPages, restored.withPagesOf(layoutOn("p", "q")).enabledPages)
        assertEquals("nothing for a page it has", pages, pages.rememberingPagesOf(pages.withoutPage("q")))
    }

    @Test fun `pages stored before deleted ones were remembered still decode`() {
        val old = """{"enabledPages":[{"id":"home","displayName":"Home","iconName":"home"}],"customPages":[]}"""
        assertEquals(emptyList<RemovedPage>(), Json.decodeFromString(PagesSettings.serializer(), old).removedPages)
    }
}
