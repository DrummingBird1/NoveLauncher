package com.ailauncher.app.ui.home

import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.entries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StackFrontsTest {
    private val clock = HomeContent.Block(HomeBlock.CLOCK)
    private val music = HomeContent.Block(HomeBlock.MUSIC)
    private val calendar = HomeContent.Widget(7, "com.calendar/.W")
    private val stack = HomeItem(1, 0, 0, 4, 2, clock, stacked = listOf(music, calendar), autoChange = true)
    private val fronts = StackFronts()

    private fun front(shown: List<HomeContent> = stack.entries) = fronts.front(stack, shown)

    private fun back(
        now: Long,
        item: HomeItem = stack,
        shown: List<HomeContent> = item.entries,
        held: Boolean = false,
    ) = fronts.onReturn(HomeLayout(pages = mapOf("home" to listOf(item))), held, now) { shown }

    @Test fun `the first entry is in front until another is shown`() {
        assertEquals(clock, front())
        fronts.show(1, calendar, 0)
        assertEquals(calendar, front())
        assertEquals("another item", clock, fronts.front(stack.copy(id = 2), stack.entries))
    }

    @Test fun `an entry that may not be seen is never in front`() {
        fronts.show(1, calendar, 0)
        assertEquals("hidden or gone", clock, front(listOf(clock, music)))
        assertEquals("the same id in another layout", music, front(listOf(music)))
        assertNull(front(emptyList()))
    }

    @Test fun `coming back shows the next, at most once a minute`() {
        back(1_000)
        assertEquals("a fresh start shows the first", clock, front())
        back(60_999)
        assertEquals(clock, front())
        back(61_000)
        assertEquals(music, front())
        back(100_000)
        assertEquals(music, front())
        back(121_000)
        assertEquals(calendar, front())
        back(181_000)
        assertEquals("and around", clock, front())
    }

    @Test fun `nothing changes while the user is arranging or adding a widget`() {
        back(0)
        back(100_000, held = true)
        assertEquals(clock, front())
        back(100_001)
        assertEquals(music, front())
    }

    @Test fun `an entry with its dialog open stays in front`() {
        back(0)
        fronts.onDialog(1, open = true)
        back(100_000)
        assertEquals(clock, front())
        fronts.onDialog(1, open = false)
        back(100_001)
        assertEquals(music, front())
    }

    @Test fun `a swipe by hand starts the minute again`() {
        back(0)
        fronts.show(1, music, 50_000)
        back(70_000)
        assertEquals(music, front())
        back(110_000)
        assertEquals(calendar, front())
    }

    @Test fun `only stacks with the switch change, and hidden entries are passed over`() {
        val still = stack.copy(autoChange = false)
        back(0, still)
        back(100_000, still)
        assertEquals(clock, front())
        val shown = listOf(clock, calendar)
        back(200_000, shown = shown)
        back(300_000, shown = shown)
        assertEquals(calendar, front(shown))
        back(400_000, shown = emptyList())
        assertEquals(calendar, front(shown))
    }
}
