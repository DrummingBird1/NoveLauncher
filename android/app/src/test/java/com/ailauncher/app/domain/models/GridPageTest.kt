package com.ailauncher.app.domain.models

import org.junit.Assert.assertEquals
import org.junit.Test

class GridPageTest {
    private val mine = LauncherPage("custom_1", "Work", "tab", isBuiltIn = false)
    private val pages = PagesSettings(enabledPages = listOf(LauncherPage.HOME, LauncherPage.APPS, mine), customPages = listOf(mine))

    @Test fun `what is added goes to the grid page it was added from`() {
        assertEquals("custom_1", pages.gridPage("custom_1"))
        assertEquals("home", pages.gridPage("home"))
        assertEquals("a list has no cells", "home", pages.gridPage("apps"))
    }

    @Test fun `a page that was deleted or switched off meanwhile gives way to Home`() {
        assertEquals("home", pages.copy(enabledPages = listOf(LauncherPage.HOME), customPages = emptyList()).gridPage("custom_1"))
        assertEquals("home", pages.copy(enabledPages = listOf(LauncherPage.HOME)).gridPage("custom_1"))
    }
}
