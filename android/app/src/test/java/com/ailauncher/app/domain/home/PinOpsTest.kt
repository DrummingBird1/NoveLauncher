package com.ailauncher.app.domain.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PinOpsTest {
    private val chat = HomeContent.Shortcut("com.chat", "friend", "Friend", 0)
    private val empty = HomeLayout(columns = 4, rows = 4)

    private fun full(vararg pages: String) =
        pages.fold(empty) { layout, page -> layout.add(page, HomeContent.Block(HomeBlock.CLOCK), 4, 4)!! }

    @Test fun `goes to the first page with room`() {
        val next = full("home").addPinned(listOf("home", "second"), chat)!!
        assertEquals(listOf(chat), next.items("second").map { it.content })
    }

    @Test fun `shrinks before moving to another page`() {
        val layout = empty.add("home", HomeContent.Block(HomeBlock.CLOCK), 4, 3)!!
        val next = layout.addPinned(listOf("home", "second"), HomeContent.Widget(7), 4, 2)!!
        val item = next.items("home").last()
        assertEquals(4 to 1, item.spanX to item.spanY)
    }

    @Test fun `refuses when every page is full`() {
        assertNull(full("home", "second").addPinned(listOf("home", "second"), chat))
    }

    @Test fun `the same shortcut is not added twice`() {
        val once = empty.addPinned(listOf("home"), chat)!!
        assertSame(once, once.addPinned(listOf("home"), chat.copy(label = "Renamed")))
    }

    @Test fun `keeps the ids of one app and profile`() {
        val layout =
            listOf(chat, chat.copy(shortcutId = "group"), chat.copy(userSerial = 10), chat.copy(packageName = "com.other"))
                .fold(empty) { acc, shortcut -> acc.addPinned(listOf("home"), shortcut)!! }
        assertEquals(listOf("friend", "group"), layout.shortcutIds("com.chat", 0))
    }
}
