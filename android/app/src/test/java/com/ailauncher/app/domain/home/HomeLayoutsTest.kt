package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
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
}
