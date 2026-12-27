package com.ailauncher.app.ui.home

import android.app.Application
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.Landing
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.landing
import com.ailauncher.app.domain.home.move
import com.ailauncher.app.ui.LocalReduceMotion
import com.ailauncher.app.ui.gestures.rememberGridScroll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Outside the test class on purpose: JUnit loads every type in a test class's signatures, this
 * lambda's too, and Paparazzi's tests fail once Android's View is loaded in the JVM they share.
 */
@Composable
private fun FakeWidget(onCreate: () -> Unit) =
    AndroidView({ context ->
        onCreate()
        View(context)
    })

/** Dragging an item within a page and to another one, over a real pager. The page between them isn't a grid. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w400dp-h600dp-mdpi")
class HomeDragTest {
    @get:Rule val compose = createComposeRule()

    private val pages = listOf("home", "apps", "second")

    // 4 × 6 cells of 100 × 100 pixels, a widget over the first one.
    private var layout by mutableStateOf(HomeLayout(columns = 4, rows = 6).add("home", HomeContent.Widget(5), 1, 1)!!)
    private lateinit var pager: PagerState
    private lateinit var drag: HomeDrag
    private val drops = mutableListOf<Landing>()

    /** What the launcher does with a drop, for the test to run when it likes: storing takes a while. */
    private var store: () -> Unit = {}
    private var viewsMade = 0

    private fun show(
        direction: LayoutDirection = LayoutDirection.Ltr,
        reduceMotion: Boolean = false,
    ) = compose.setContent {
        CompositionLocalProvider(LocalLayoutDirection provides direction, LocalReduceMotion provides reduceMotion) {
            pager = rememberPagerState { pages.size }
            drag = rememberHomeDrag(pager, pages)
            Box(Modifier.fillMaxSize()) {
                HorizontalPager(pager) { if (pages[it] == "apps") Box(Modifier.fillMaxSize()) else Page(pages[it]) }
                DraggedItem(drag, pager, pages.map { it != "apps" })
            }
        }
    }

    @Composable
    private fun Page(pageId: String) {
        var grid by remember { mutableStateOf<LayoutCoordinates?>(null) }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        TakeDrops(drag, pageId) { id, onStored ->
            val item = layout.find(id)!!.second
            val to =
                layout.landing(
                    item,
                    drag.topLeft.x,
                    drag.topLeft.y,
                    drag.size.height.toFloat(),
                    pageId,
                    grid!!.drawn(layout.rows),
                    null,
                    rtl,
                )
            drops += to
            store = {
                layout = layout.move(id, to.zone, to.x, to.y)!!
                onStored()
            }
        }
        HomeGrid(
            layout.items(pageId),
            layout.columns,
            layout.rows,
            rememberGridScroll(),
            Modifier.fillMaxSize(),
            onPlaced = { grid = it },
        ) {
            EditableCell(
                editing = true,
                item = it,
                drag = drag,
                columns = layout.columns,
                rows = layout.rows,
                onRemove = {},
                onResize = { _, _, _ -> },
                label = "",
                onNudge = { _, _ -> },
            ) {
                FakeWidget { viewsMade++ }
            }
        }
    }

    // Through the root, whose coordinates stay put while the pages move.
    private fun touch(block: TouchInjectionScope.() -> Unit) = compose.onRoot().performTouchInput(block)

    private fun dragTo(points: List<Offset>) {
        touch {
            points.forEach { point ->
                moveTo(point - Offset(1f, 0f))
                moveTo(point)
            }
        }
        // The clock alone doesn't tell the composition that the finger moved.
        compose.waitForIdle()
    }

    @Test fun `a dropped item waits where it was let go until its new place is stored`() {
        show()
        touch { down(Offset(50f, 60f)) }
        dragTo(listOf(Offset(150f, 160f), Offset(250f, 260f)))
        touch { up() }
        compose.waitForIdle()

        assertEquals(listOf(Landing("home", 2, 2, squarely = true)), drops)
        assertEquals("still the dragged item", 1L, drag.id)
        assertEquals(200f, drag.topLeft.x, 20f)
        assertEquals(200f, drag.topLeft.y, 20f)

        compose.runOnIdle { store() }
        compose.waitForIdle()
        assertNull(drag.id)
        assertEquals(2 to 2, layout.items("home").single().let { it.x to it.y })
    }

    private fun toTheNextPage(
        startX: Float,
        edgeX: Float,
    ) {
        touch { down(Offset(startX, 60f)) }
        dragTo(listOf(Offset(200f, 160f), Offset(edgeX, 160f)))
        compose.mainClock.advanceTimeBy(300)
        assertEquals("not before it was held there a moment", 0, pager.currentPage)
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals("past the page that isn't a grid", 2, pager.currentPage)
        assertEquals("the widget keeps its view", 1, viewsMade)

        dragTo(listOf(Offset(250f, 260f)))
        touch { up() }
        compose.waitForIdle()
        assertEquals("second", drops.single().zone)
        compose.runOnIdle { store() }
        compose.waitForIdle()
        assertEquals(emptyList<Any>(), layout.items("home"))
        assertEquals(1L, layout.items("second").single().id)
        assertNull(drag.id)
    }

    @Test fun `an item held at the side goes to the next grid page and drops there`() {
        show()
        toTheNextPage(startX = 50f, edgeX = 390f)
        assertEquals(2 to 2, drops.single().let { it.x to it.y })
    }

    @Test fun `right-to-left the next page is on the left`() {
        show(LayoutDirection.Rtl)
        toTheNextPage(startX = 350f, edgeX = 10f)
        assertEquals("columns count from the right", 1 to 2, drops.single().let { it.x to it.y })
    }

    @Test fun `with less motion the page changes at once`() {
        show(reduceMotion = true)
        toTheNextPage(startX = 50f, edgeX = 390f)
    }

    @Test fun `letting go while the pages move drops on the page they stop at`() {
        show()
        touch { down(Offset(50f, 60f)) }
        dragTo(listOf(Offset(200f, 160f), Offset(390f, 160f)))
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(700)
        touch { up() }
        assertEquals(emptyList<Landing>(), drops)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("second", drops.single().zone)
    }

    @Test fun `there is nowhere to go before the first page`() {
        show()
        touch { down(Offset(50f, 60f)) }
        dragTo(listOf(Offset(10f, 160f)))
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(0, pager.currentPage)
        touch { cancel() }
        compose.waitForIdle()
        assertNull(drag.id)
        assertEquals(emptyList<Landing>(), drops)
    }
}
