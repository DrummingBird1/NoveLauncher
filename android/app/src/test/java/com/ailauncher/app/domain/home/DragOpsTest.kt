package com.ailauncher.app.domain.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DragOpsTest {
    private val page = "home"
    private val layout = HomeLayout(columns = 4, rows = 6).add(page, HomeContent.App(AppRef("a")))!!
    private val item = layout.items(page).single()

    // A phone on its side: a page that scrolls, and a dock with one of its two rows shown.
    private val grid = DrawnGrid(left = 0f, top = 0f, width = 400f, height = 480f, rows = 6)
    private val oneRow = DrawnGrid(left = 0f, top = 500f, width = 400f, height = 80f, rows = 1)

    private fun at(
        left: Float,
        top: Float,
        dock: DrawnGrid? = oneRow,
        rtl: Boolean = false,
    ) = layout.landing(item, left, top, itemHeight = 80f, pageId = page, page = grid, dock = dock, rtl = rtl)

    @Test fun `a dock that shows one row takes the item where it is let go`() {
        assertEquals(Landing(HomeLayout.DOCK, 2, 0, squarely = true), at(200f, 500f))
        // Halfway down the row it is still that row, and between two cells, not on one.
        assertEquals(Landing(HomeLayout.DOCK, 2, 0, squarely = false), at(200f, 530f))
    }

    @Test fun `a dock with both rows open takes either`() {
        val both = oneRow.copy(height = 160f, rows = 2)
        assertEquals(Landing(HomeLayout.DOCK, 1, 1, squarely = true), at(100f, 580f, both))
    }

    @Test fun `the page takes what is above the middle of the dock's edge`() {
        assertEquals(Landing(page, 0, 5, squarely = false), at(0f, 450f))
        assertEquals(Landing(page, 3, 2, squarely = true), at(300f, 160f, dock = null))
        assertEquals("right-to-left counts from the right", Landing(page, 0, 2, squarely = true), at(300f, 160f, rtl = true))
    }

    @Test fun `the sides of the screen lead to the next and previous page`() {
        assertEquals(listOf(-1, 0, 1), listOf(5f, 200f, 395f).map { edgeStep(it, 400f, 24f, rtl = false) })
        assertEquals(listOf(1, 0, -1), listOf(5f, 200f, 395f).map { edgeStep(it, 400f, 24f, rtl = true) })
    }

    @Test fun `pages that aren't grids are passed over`() {
        val grids = listOf(false, true, false, false, true)
        assertEquals(4, nextGridPage(grids, from = 1, step = 1))
        assertEquals(1, nextGridPage(grids, from = 4, step = -1))
        assertNull(nextGridPage(grids, from = 1, step = -1))
        assertNull(nextGridPage(grids, from = 4, step = 1))
    }
}
