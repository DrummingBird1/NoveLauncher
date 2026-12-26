package com.ailauncher.app.domain.search

import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchTest {
    private val signal = AppInfo("org.app", "Signal", null, AppCategory.SOCIAL, false, 0, 0)
    private val renamed = signal.copy(label = "Family")

    @Test fun `a renamed app is found by its new name and by its own`() {
        assertEquals(100, renamed.searchScore("family"))
        assertEquals(99, renamed.searchScore("signal"))
        assertEquals(0, renamed.searchScore("zzz"))
    }

    @Test fun `the app that is called that now comes first`() {
        assertTrue(signal.searchScore("signal") > renamed.searchScore("signal"))
    }

    @Test fun `icons are searched by words, best first`() {
        val names = listOf("my_maps", "google_maps", "maps", "phone")
        assertEquals("maps", searchIcons(names, "maps").first())
        assertEquals(setOf("maps", "my_maps", "google_maps"), searchIcons(names, "maps").toSet())
        assertEquals(listOf("google_maps"), searchIcons(names, "google maps").take(1))
        assertEquals(names, searchIcons(names, " "))
    }
}
