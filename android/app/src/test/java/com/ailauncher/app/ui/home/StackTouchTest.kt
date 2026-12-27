package com.ailauncher.app.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class StackTouchTest {
    private fun touch(
        dx: Float = 0f,
        dy: Float = 0f,
        fingers: Int = 1,
        onStrip: Boolean = false,
        pageScrolls: Boolean = false,
        scrolls: Set<Int> = emptySet(),
    ) = stackTouch(fingers, dx, dy, slop = 8f, onStrip, pageScrolls) { it in scrolls }

    @Test fun `a vertical drag turns the stack, once it is past the slop`() {
        assertEquals(StackTouch.WAIT, touch(dy = -8f))
        assertEquals(StackTouch.TURN, touch(dy = -9f))
        assertEquals(StackTouch.TURN, touch(dx = 5f, dy = 9f))
    }

    @Test fun `sideways and two fingers are the launcher's`() {
        assertEquals(StackTouch.LET_GO, touch(dx = 9f, dy = 9f))
        assertEquals(StackTouch.LET_GO, touch(dx = 12f, dy = 9f, onStrip = true))
        assertEquals(StackTouch.LET_GO, touch(dy = -9f, fingers = 2))
        assertEquals("also before anything moved", StackTouch.LET_GO, touch(fingers = 2))
    }

    @Test fun `a list keeps the direction it can scroll in`() {
        assertEquals("a finger going up asks for what is below", StackTouch.LET_GO, touch(dy = -9f, scrolls = setOf(1)))
        assertEquals(StackTouch.TURN, touch(dy = 9f, scrolls = setOf(1)))
        assertEquals(StackTouch.LET_GO, touch(dy = 9f, scrolls = setOf(-1)))
    }

    @Test fun `the strip along the dots turns whatever scrolls`() {
        assertEquals(StackTouch.LET_GO, touch(dy = 9f, pageScrolls = true))
        assertEquals(StackTouch.TURN, touch(dy = 9f, onStrip = true, pageScrolls = true, scrolls = setOf(-1, 1)))
    }

    @Test fun `past a quarter or with a flick it goes on, else back`() {
        assertEquals(0, turnAfter(0.25f, 0f, 400f))
        assertEquals(1, turnAfter(0.26f, 0f, 400f))
        assertEquals(-1, turnAfter(-0.26f, 100f, 400f))
        assertEquals(1, turnAfter(0.05f, 400f, 400f))
        assertEquals(-1, turnAfter(-0.05f, -400f, 400f))
        assertEquals("flicked back", 0, turnAfter(0.6f, -400f, 400f))
        assertEquals(0, turnAfter(0f, 900f, 400f))
    }

    @Test fun `every entry is placed the shortest way around`() {
        for (count in 2..5) {
            for (front in 0 until count) {
                assertEquals(0f, placeOf(front, front.toFloat(), count), 0f)
                val next = placeOf((front + 1) % count, front + 0.3f, count)
                assertEquals("$count entries, next after $front", 0.7f, next, 0.001f)
                val previous = placeOf((front + count - 1) % count, front - 0.3f, count)
                assertEquals("$count entries, previous before $front", -0.7f, previous, 0.001f)
            }
        }
    }
}
