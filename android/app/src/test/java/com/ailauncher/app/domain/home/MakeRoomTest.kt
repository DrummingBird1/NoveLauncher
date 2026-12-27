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
}
