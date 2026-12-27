package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.home.HomeLayout.Companion.DOCK
import com.ailauncher.app.domain.models.PageLayoutSettings
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.WidgetSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeMigrationTest {
    private val pages =
        PagesSettings(pageLayouts = mapOf("home" to PageLayoutSettings(dockApps = listOf("a", "gone", "b"))))

    private val present = setOf("a", "b")

    private fun slot(
        id: Int,
        index: Int,
        spanY: Int,
    ) = WidgetSlot(widgetId = id, pageId = "home", positionIndex = index, spanY = spanY)

    private fun migrate(
        widgets: List<WidgetSlot>,
        rows: Int = 7,
    ) = migrateHome(pages, widgets, columns = 5, rows = rows, present = present, providers = mapOf(10 to "p/w"))

    @Test fun `a fresh install gets the clock, search, suggestions and an empty dock`() {
        val result = migrateHome(PagesSettings(), emptyList(), columns = 5, rows = 7, present = emptySet())
        assertEquals(
            listOf(HomeBlock.CLOCK, HomeBlock.SEARCH, HomeBlock.SUGGESTIONS).map { HomeContent.Block(it) },
            result.layout.items("home").map { it.content },
        )
        assertTrue(result.layout.dock.isEmpty())
        assertTrue(result.overflowPageIds.isEmpty())
    }

    @Test fun `widgets keep their order and height, the dock keeps its installed apps`() {
        val layout = migrate(listOf(slot(11, 1, 1), slot(10, 0, 2))).layout
        val widgets = layout.items("home").filter { it.content is HomeContent.Widget }
        assertEquals(listOf(HomeContent.Widget(10, "p/w"), HomeContent.Widget(11)), widgets.map { it.content })
        assertEquals(listOf(3 to 2, 5 to 1), widgets.map { it.y to it.spanY })
        assertEquals(listOf("a", "b"), layout.items(DOCK).map { (it.content as HomeContent.App).app.packageName })
    }

    @Test fun `widgets that don't fit go to extra pages, none are lost`() {
        val widgets = (0 until 6).map { slot(it, it, 4) }
        val result = migrate(widgets, rows = 7)
        assertEquals(listOf("home-2", "home-3", "home-4", "home-5", "home-6"), result.overflowPageIds)
        val placed =
            result.layout.zones
                .flatMap { result.layout.items(it) }
                .mapNotNull { (it.content as? HomeContent.Widget)?.widgetId }
        assertEquals((0 until 6).toList(), placed.sorted())
    }

    @Test fun `suggestions shrink to one row when that is all that is left`() {
        val items = migrate(listOf(slot(10, 0, 2)), rows = 6).layout.items("home")
        assertEquals(1, items.single { it.content == HomeContent.Block(HomeBlock.SUGGESTIONS) }.spanY)
    }
}
