package com.ailauncher.app.domain.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UndoStepsTest {
    private val page = "home"
    private val start = HomeLayout().add(page, app("a"))!!

    private fun app(name: String) = HomeContent.App(AppRef(name))

    private fun HomeLayout.apps() = items(page).map { (it.content as HomeContent.App).app.packageName }

    @Test fun `each step goes back one edit`() {
        val two = start.add(page, app("b"))!!
        val three = two.remove(1)!!
        val steps = UndoSteps().after(start, two).after(two, three)

        val (first, rest) = steps.back(three)!!
        assertEquals(listOf("a", "b"), first.apps())
        val (second, none) = rest.back(first)!!
        assertEquals(listOf("a"), second.apps())
        assertNull(none.back(second))
    }

    @Test fun `an id given to an undone item is not given again`() {
        val two = start.add(page, app("b"))!!
        val (back, _) = UndoSteps().after(start, two).back(two)!!
        assertEquals(two.nextId, back.nextId)
        val again = back.add(page, app("c"))!!
        assertEquals(listOf(1L, 3L), again.items(page).map { it.id })
    }

    @Test fun `one drag of the resize handle is one step`() {
        val widget = HomeLayout().add(page, HomeContent.Widget(5), 1, 1)!!
        val wide = widget.resize(1, 2, 1)!!
        val wider = wide.resize(1, 3, 1)!!
        val drag = Any()
        val steps = UndoSteps().after(widget, wide, drag).after(wide, wider, drag)
        assertEquals(listOf(widget), steps.layouts)
        // Another drag is another step.
        assertEquals(2, steps.after(wider, widget.resize(1, 4, 1)!!, Any()).layouts.size)
        // A drag that ends where it began is none.
        assertEquals(emptyList<HomeLayout>(), steps.after(wider, widget, drag).layouts)
    }

    @Test fun `only the last steps are kept`() {
        var layout = HomeLayout().add(page, HomeContent.Widget(5), 1, 1)!!
        var steps = UndoSteps()
        repeat(UndoSteps.MAX_STEPS + 5) {
            val next = layout.moveOrSwap(1, page, if (it % 2 == 0) 1 else 0, 0)!!
            steps = steps.after(layout, next)
            layout = next
        }
        assertEquals(UndoSteps.MAX_STEPS, steps.layouts.size)
    }

    @Test fun `a layout that something else changed is not overwritten`() {
        val two = start.add(page, app("b"))!!
        val steps = UndoSteps().after(start, two)
        val imported = two.add(page, app("c"))!!
        assertNull(steps.back(imported))
        // The next edit starts over from there.
        val next = imported.remove(1)!!
        assertEquals(listOf(imported), steps.after(imported, next).layouts)
    }

    @Test fun `going back doesn't bring in an app that was uninstalled`() {
        val two = start.add(page, app("b"))!!
        val three = two.remove(1)!!
        val steps = UndoSteps().after(start, two).after(two, three).map { it.withoutApp("a", 0) }
        // Taking "a" off is no longer a change, so the one step left is adding "b".
        val now = three.withoutApp("a", 0)
        assertEquals(1, steps.layouts.size)
        assertEquals(emptyList<String>(), steps.back(now)!!.first.apps())
    }

    @Test fun `a drag that passes its first size and goes on is still a step`() {
        val widget = HomeLayout().add(page, HomeContent.Widget(5), 1, 1)!!
        val wide = widget.resize(1, 2, 1)!!
        val drag = Any()

        fun UndoSteps.outBackOut() = after(widget, wide, drag).after(wide, widget, drag).after(widget, wide, drag)
        assertEquals(listOf(widget), UndoSteps().outBackOut().layouts)

        val before = HomeLayout().add(page, HomeContent.Widget(5), 1, 2)!!
        assertEquals(listOf(before, widget), UndoSteps().after(before, widget).outBackOut().layouts)
    }
}
