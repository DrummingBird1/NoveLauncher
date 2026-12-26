package com.ailauncher.app.domain.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StackOpsTest {
    private val page = "home"
    private val clock = HomeContent.Block(HomeBlock.CLOCK)
    private val weather = HomeContent.Block(HomeBlock.WEATHER)

    private fun widget(id: Int) = HomeContent.Widget(id, "p/w$id")

    private fun HomeLayout.item(id: Long) = find(id)!!.second

    private fun stack(vararg entries: HomeContent) =
        entries.drop(1).fold(HomeLayout().add(page, entries.first(), 3, 2)!!) { layout, entry -> layout.addToStack(1, entry)!! }

    // Two 2x2 widgets beside each other, and a 1x1 one below.
    private val three =
        HomeLayout()
            .add(page, widget(1), 2, 2, at = 0 to 0)!!
            .add(page, widget(2), 2, 2, at = 2 to 0)!!
            .add(page, widget(3), 1, 1, at = 0 to 4)!!

    private fun HomeLayout.targetAt(
        id: Long,
        x: Int,
        y: Int,
        squarely: Boolean = false,
    ) = stackTarget(id, page, x, y, squarely)?.id

    @Test fun `the middle of the dragged item says which one it joins`() {
        assertEquals("an odd size", 1L, three.targetAt(3, 1, 1))
        assertEquals(2L, three.targetAt(3, 2, 1))
        assertNull(three.targetAt(3, 4, 0))
        assertNull("an even size, its middle between the two", three.targetAt(1, 1, 0))
        assertNull("nor on the lower edge of one", three.targetAt(1, 2, 1))
        val wide = three.remove(1)!!.add(page, widget(4), 3, 1, at = 0 to 5)!!
        assertEquals(2L, wide.targetAt(4, 1, 0))
        assertNull(wide.targetAt(4, 0, 0))
    }

    @Test fun `the same size joins squarely, and off to a side changes places`() {
        assertEquals(2L, three.targetAt(1, 2, 0, squarely = true))
        assertNull(three.targetAt(1, 2, 0, squarely = false))
        val joined = three.drop(1, page, 2, 0, squarely = true, "")!!
        assertEquals(listOf(widget(2), widget(1)), joined.item(2).entries)
        assertNull(joined.find(1))
        val swapped = three.drop(1, page, 2, 0, squarely = false, "")!!
        assertEquals(2, swapped.item(1).x)
        assertEquals(0, swapped.item(2).x)
    }

    @Test fun `a widget that waits for approval stacks, but not on one just like it`() {
        val waiting = HomeContent.Widget(0, "p/w")
        val layout =
            HomeLayout()
                .add(page, waiting, 2, 2)!!
                .add(page, waiting, 2, 2)!!
                .add(page, HomeContent.Widget(0, "p/other"), 2, 2)!!
        assertNull(layout.stackOnto(1, 2))
        assertEquals(listOf(3L), layout.stackPartners(1).map { it.id })
        val stacked = layout.stackOnto(3, 1)!!
        // Allowed by the user: the real one takes its place, and only its place.
        val allowed = stacked.replaceEntry(1, waiting, widget(7))!!
        assertEquals(listOf(widget(7), HomeContent.Widget(0, "p/other")), allowed.item(1).entries)
        assertEquals(listOf(waiting), allowed.item(2).entries)
    }

    @Test fun `only widgets and cards stack, and only on a page`() {
        val layout =
            HomeLayout()
                .add(page, widget(1), 1, 1, at = 0 to 0)!!
                .add(page, HomeContent.App(AppRef("a")), at = 1 to 0)!!
                .add(page, HomeContent.Block(HomeBlock.SEARCH), 1, 1, at = 2 to 0)!!
                .add(page, HomeContent.Block(HomeBlock.SUGGESTIONS), 1, 1, at = 3 to 0)!!
                .add(page, clock, 1, 1, at = 4 to 0)!!
                .add(HomeLayout.DOCK, HomeContent.App(AppRef("b")), at = 0 to 0)!!
        assertEquals(listOf(5L), (2..6L).filter { layout.stackOnto(1, it) != null })
        assertEquals(listOf(5L), layout.stackPartners(1).map { it.id })
        assertEquals(emptyList<Any>(), layout.stackPartners(2))
        assertNull(layout.stackTarget(1, HomeLayout.DOCK, 0, 0, squarely = true))
        assertNull(layout.stackOnto(1, 1))
        assertNull(layout.addToStack(1, HomeContent.App(AppRef("c"))))
        assertNull(layout.addToStack(2, widget(9)))
    }

    @Test fun `two stacks join up to five and the sixth is refused`() {
        val five =
            stack(widget(1), widget(2), widget(3))
                .add(page, widget(4), 2, 2)!!
                .addToStack(2, widget(5))!!
        val joined = five.stackOnto(2, 1)!!
        assertEquals((1..5).map(::widget), joined.item(1).entries)
        assertNull(joined.addToStack(1, widget(6)))
        val more = joined.add(page, widget(6), 1, 1)!!
        assertNull(more.stackOnto(3, 1))
        assertEquals(emptyList<Any>(), more.stackPartners(3))
        assertNull(more.targetAt(3, 1, 1))
    }

    @Test fun `a stack grows only where there is room`() {
        val grown = three.stackOnto(2, 3)!!.item(3)
        assertEquals(listOf(0, 4, 2, 2), listOf(grown.x, grown.y, grown.spanX, grown.spanY))
        val crowded = three.add(page, widget(4), 1, 1, at = 1 to 4)!!.stackOnto(2, 3)!!.item(3)
        assertEquals(listOf(0, 4, 1, 1), listOf(crowded.x, crowded.y, crowded.spanX, crowded.spanY))
    }

    @Test fun `the target keeps its id and place, and the switch of either stays on`() {
        val layout = stack(widget(1), widget(2)).setAutoChange(1, true)!!.add(page, clock, 5, 2, at = 0 to 3)!!
        val joined = layout.stackOnto(1, 2)!!.item(2)
        assertEquals(listOf(clock, widget(1), widget(2)), joined.entries)
        assertTrue(joined.autoChange)
        assertEquals(0 to 3, joined.x to joined.y)
    }

    @Test fun `a stacked widget is not given back`() {
        assertEquals(listOf(three).widgetIds(), listOf(three.stackOnto(1, 2)!!).widgetIds())
        assertEquals(setOf(1, 2, 3), listOf(three.stackOnto(1, 2)!!.stackOnto(3, 2)!!).widgetIds())
    }

    @Test fun `taking one out gives it a place on the same page, at the stack's size or smaller`() {
        val layout = stack(widget(1), widget(2), clock)
        val taken = layout.takeFromStack(1, widget(1))!!
        assertEquals(listOf(widget(2), clock), taken.item(1).entries)
        assertEquals(widget(1), taken.item(2).content)
        assertEquals(3 to 2, taken.item(2).run { spanX to spanY })
        assertEquals(page, taken.find(2)!!.first)

        val filled = layout.add(page, widget(8), 5, 5, at = 0 to 2)!!
        assertEquals("beside the stack", 2 to 2, filled.takeFromStack(1, clock)!!.item(3).run { spanX to spanY })
        assertNull("no room", filled.add(page, widget(9), 2, 2, at = 3 to 0)!!.takeFromStack(1, clock))
        assertNull("the only one", three.takeFromStack(1, widget(1)))
    }

    @Test fun `moving and removing name the entry`() {
        val layout = stack(widget(1), widget(2), clock).setAutoChange(1, true)!!
        assertEquals(listOf(widget(2), widget(1), clock), layout.moveInStack(1, widget(1), 1)!!.item(1).entries)
        assertEquals(listOf(widget(1), clock, widget(2)), layout.moveInStack(1, clock, -1)!!.item(1).entries)
        assertNull(layout.moveInStack(1, widget(1), -1))
        assertNull(layout.moveInStack(1, clock, 1))
        assertNull(layout.moveInStack(1, widget(7), 1))

        val one = layout.removeFromStack(1, clock)!!.removeFromStack(1, widget(1))!!
        assertEquals(listOf(widget(2)), one.item(1).entries)
        assertEquals("nothing is left to change to", false, one.item(1).autoChange)
        assertNull(one.removeFromStack(1, widget(2)))
        assertNull(one.setAutoChange(1, true))
    }

    @Test fun `replacing one leaves the others`() {
        val layout = stack(widget(1), widget(2), clock)
        assertEquals(listOf(widget(1), widget(9), clock), layout.replaceEntry(1, widget(2), widget(9))!!.item(1).entries)
        assertNull("gone meanwhile", layout.replaceEntry(1, widget(7), widget(9)))
        // After a restore: the same id, but the widget it was belongs to another app.
        val twins = stack(HomeContent.Widget(4, "a/w"), HomeContent.Widget(4, "b/w"))
        assertEquals(
            listOf(HomeContent.Widget(4, "a/w"), widget(9)),
            twins.replaceEntry(1, HomeContent.Widget(4, "b/w"), widget(9))!!.item(1).entries,
        )
        assertNotEquals(HomeContent.Widget(4, "a/w").stackKey, HomeContent.Widget(4, "b/w").stackKey)
    }

    @Test fun `two of the same card become one`() {
        val layout = stack(clock, weather).add(page, clock, 5, 2)!!
        assertEquals(listOf(clock, weather), layout.stackOnto(2, 1)!!.item(1).entries)
    }

    @Test fun `adding what is there already changes nothing and is not refused`() {
        val full = stack(widget(1), widget(2), widget(3), widget(4), widget(5))
        assertSame(full, full.addToStack(1, widget(5)))
    }

    @Test fun `a card behind another one is not offered again`() {
        val missing = stack(widget(1), weather).missingBlocks()
        assertEquals(HomeBlock.entries - HomeBlock.WEATHER, missing)
    }

    @Test fun `moving, swapping and a new grid keep all of a stack`() {
        val item = stack(widget(1), widget(2)).setAutoChange(1, true)!!
        val kept = item.moveToPage(1, "second")!!.regrid(3, 4)!!.item(1)
        assertEquals(listOf(widget(1), widget(2)), kept.entries)
        assertTrue(kept.autoChange)
    }

    @Test fun `an uninstalled app's widget stays in a stack, as it does alone`() {
        val layout = stack(widget(1), HomeContent.Widget(2, "gone/w"))
        assertEquals(layout, layout.withoutApp("gone", 0))
    }

    @Test fun `a stored stack is made sound`() {
        fun clean(item: HomeItem) =
            HomeLayout(pages = mapOf(page to listOf(item)))
                .sanitized()
                .items(page)
                .single()
        val app = HomeContent.App(AppRef("a"))
        val stored = HomeItem(1, 0, 0, 2, 2, widget(1), listOf(app, widget(1), clock) + (2..9).map(::widget), autoChange = true)
        assertEquals(listOf(widget(1), clock, widget(2), widget(3), widget(4)), clean(stored).entries)
        assertEquals(HomeItem(1, 0, 0, 1, 1, app), clean(HomeItem(1, 0, 0, 1, 1, app, listOf(clock), autoChange = true)))
    }
}
