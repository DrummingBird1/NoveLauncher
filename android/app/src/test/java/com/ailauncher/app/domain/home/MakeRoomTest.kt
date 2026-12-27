package com.ailauncher.app.domain.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MakeRoomTest {
    private fun icon(
        id: Long,
        x: Int,
    ) = HomeItem(id = id, x = x, y = 0, content = HomeContent.App(AppRef("app$id", "Main")))

    private val row =
        HomeLayout(columns = 5, rows = 2, pages = mapOf("home" to (1L..4L).map { icon(it, it.toInt() - 1) }), nextId = 5)

    private fun HomeLayout.order() = items("home").sortedBy { it.x }.map { it.id }

    @Test fun `the icons between shift towards the place left, instead of two swapping`() {
        assertEquals(listOf(2L, 3L, 1L, 4L), row.makeRoom(1, "home", 2, 0)!!.order())
    }

    @Test fun `a free place needs no preview`() {
        assertNull(row.roomPreview(1, "home", 4, 0))
    }

    @Test fun `the preview keeps the held icon in its own cell`() {
        val preview = row.roomPreview(1, "home", 2, 0)!!
        assertEquals(0, preview.find(1)!!.second.x)
    }

    @Test fun `a block dragged over icons never ends up on top of them`() {
        val clock = HomeItem(id = 9, x = 2, y = 2, spanX = 3, spanY = 2, content = HomeContent.Block(HomeBlock.CLOCK))
        val layout =
            HomeLayout(columns = 5, rows = 6, pages = mapOf("home" to (1L..4L).map { icon(it, it.toInt() - 1) } + clock), nextId = 10)

        val moved = layout.makeRoom(9, "home", 0, 0)!!

        val cells =
            moved.items("home").flatMap { item ->
                (0 until item.spanX).flatMap { dx -> (0 until item.spanY).map { dy -> item.x + dx to item.y + dy } }
            }
        assertEquals(cells.size, cells.toSet().size)
    }
}
