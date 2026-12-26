package com.ailauncher.app.ui.home

import android.app.Application
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.TextView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.entries
import com.ailauncher.app.domain.home.stackKey
import com.ailauncher.app.domain.home.withEntries
import com.ailauncher.app.ui.LocalReduceMotion
import com.ailauncher.app.ui.gestures.homeGestures
import com.ailauncher.app.ui.gestures.rememberGridScroll
import com.ailauncher.app.ui.gestures.rememberHomeTouch
import com.ailauncher.app.ui.widgets.LongPressWidgetView
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A stack on a real page, with real Android views in it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "en")
class StackedContentTest {
    @get:Rule val rule = createComposeRule()

    private val first = HomeContent.Widget(1, "com.a/.W")
    private val second = HomeContent.Widget(2, "com.b/.W")
    private val third = HomeContent.Block(HomeBlock.MUSIC)

    private var item by mutableStateOf(HomeItem(1, 0, 0, 4, 2, first))
    private var hidden by mutableStateOf(emptySet<HomeContent>())
    private var enabled by mutableStateOf(true)
    private var reduceMotion = false
    private val fronts = StackFronts()
    private val pager = PagerState { 2 }
    private val gestures = mutableListOf<HomeGesture>()

    private val made = mutableListOf<String>()
    private val views = mutableMapOf<String, LongPressWidgetView>()
    private val touches = mutableMapOf<String, MutableList<Int>>()
    private val clicks = mutableListOf<String>()
    private val running = mutableSetOf<String>()

    /** The entries whose widget is a list of this many rows. */
    private val lists = mutableMapOf<String, Int>()

    private fun source(key: String): Flow<Unit> =
        flow {
            running += key
            try {
                awaitCancellation()
            } finally {
                running -= key
            }
        }

    private val sources = listOf(first, second, third).associate { it.stackKey to source(it.stackKey) }

    private fun widget(
        context: Context,
        key: String,
    ): LongPressWidgetView {
        made += key
        return LongPressWidgetView(context).apply {
            val child: View =
                lists[key]?.let { rows ->
                    ListView(context).apply {
                        adapter =
                            object : ArrayAdapter<String>(context, 0, List(rows) { "row $it" }) {
                                override fun getView(
                                    position: Int,
                                    convertView: View?,
                                    parent: ViewGroup,
                                ) = TextView(context).apply {
                                    text = getItem(position)
                                    minimumHeight = 100
                                }
                            }
                    }
                } ?: View(context).apply {
                    setOnClickListener { clicks += key }
                    setOnTouchListener { _, event ->
                        touches.getOrPut(key) { mutableListOf() } += event.actionMasked
                        false
                    }
                }
            addView(child, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            views[key] = this
        }
    }

    private fun show(vararg entries: HomeContent) {
        item = item.withEntries(entries.toList())
        rule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
                HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                    val touch = rememberHomeTouch()
                    val scroll = rememberGridScroll()
                    Box(
                        Modifier.fillMaxSize().testTag("page$page").homeGestures(
                            touch,
                            scroll,
                            blocked = { false },
                            onGesture = { gesture, _ -> gestures.add(gesture) },
                            onLongPress = {},
                        ),
                    ) {
                        if (page == 0) {
                            Box(Modifier.size(300.dp, 200.dp).testTag("stack")) {
                                StackedContent(
                                    item = item,
                                    shown = item.entries.filter { it !in hidden },
                                    fronts = fronts,
                                    enabled = enabled,
                                    touch = touch,
                                    pageScrolls = { false },
                                    label = { NAMES.getValue(it.stackKey) },
                                ) { content, stacked ->
                                    val key = content.stackKey
                                    sources.getValue(key).collectAsStateWithLifecycle(Unit)
                                    if (content is HomeContent.Widget) {
                                        AndroidView(
                                            factory = { widget(it, key) },
                                            modifier = Modifier.fillMaxSize(),
                                            update = {
                                                it.visibility = if (stacked.shows) View.VISIBLE else View.INVISIBLE
                                                stacked.onWidget(it)
                                            },
                                        )
                                    } else {
                                        Box(Modifier.fillMaxSize())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun change(block: () -> Unit) {
        rule.runOnIdle(block)
        settle()
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        rule.onNodeWithTag("stack").performTouchInput(block)
        settle()
    }

    private fun TouchInjectionScope.drag(
        dx: Float = 0f,
        dy: Float = 0f,
        from: Offset = center,
    ) = swipe(from, from + Offset(dx, dy), 200)

    private val front get() = fronts.front(item, item.entries.filter { it !in hidden })

    @Test fun `a second widget keeps the first one's view`() {
        show(first)
        val view = views.getValue(first.stackKey)
        val parent = view.parent
        change { item = item.withEntries(listOf(first, second, third)) }
        change { enabled = false }
        change { item = item.withEntries(listOf(third, second, first)) }
        change { enabled = true }
        change { item = item.withEntries(listOf(third, first)) }
        assertEquals(listOf(first.stackKey, second.stackKey), made)
        assertEquals("not moved in the tree either", parent, view.parent)
    }

    @Test fun `swiping up shows the next and around, down the previous`() {
        show(first, second, third)
        touch { drag(dy = -height * 0.4f) }
        assertEquals(second, front)
        touch { drag(dy = -height * 0.4f) }
        touch { drag(dy = -height * 0.4f) }
        assertEquals(first, front)
        touch { drag(dy = height * 0.4f) }
        assertEquals(third, front)
        assertEquals("the page's own swipes stay out of it", emptyList<HomeGesture>(), gestures)
    }

    @Test fun `two quick swipes turn twice`() {
        show(first, second, third)
        touch {
            drag(dy = -height * 0.4f)
            advanceEventTime(30)
            down(center)
            repeat(7) { moveBy(Offset(0f, -height * 0.06f)) }
            advanceEventTime(100)
            up()
        }
        assertEquals("caught before the first turn was done", third, front)
    }

    @Test fun `a finger that stops before it lifts was only looking`() {
        show(first, second)

        fun peek(waits: Long) =
            touch {
                down(center)
                repeat(4) { moveBy(Offset(0f, -height * 0.05f)) }
                advanceEventTime(waits)
                up()
            }
        peek(waits = 200)
        assertEquals(first, front)
        peek(waits = 0)
        assertEquals("as fast, but without stopping", second, front)
    }

    @Test fun `one widget alone leaves the swipe to the launcher`() {
        show(first)
        touch { drag(dy = -height * 0.4f) }
        assertEquals(listOf(HomeGesture.SWIPE_UP), gestures)
    }

    @Test fun `turning cancels the widget's touch, and a tap reaches it`() {
        show(first, second)
        touch { drag(dy = -height * 0.4f) }
        assertEquals(MotionEvent.ACTION_CANCEL, touches.getValue(first.stackKey).last())
        assertEquals(emptyList<String>(), clicks)
        touch {
            down(center)
            up()
        }
        assertEquals("only the one in front", listOf(second.stackKey), clicks)
    }

    @Test fun `a list that can scroll keeps the drag, at its end the stack turns`() {
        lists[first.stackKey] = 12
        show(first, second)
        val list = views.getValue(first.stackKey).getChildAt(0) as ListView
        touch { drag(dy = -height * 0.4f) }
        assertEquals(first, front)
        assertTrue("the list scrolled", list.firstVisiblePosition > 0 || list.getChildAt(0).top < 0)

        change { list.setSelection(11) }
        assertFalse(list.canScrollList(1))
        touch {
            advanceEventTime(1_000)
            drag(dy = -height * 0.4f)
        }
        assertEquals(second, front)
    }

    @Test fun `the strip along the dots turns the stack over a list`() {
        lists[first.stackKey] = 12
        show(first, second)
        touch { drag(dy = -height * 0.4f, from = Offset(width - 5f, centerY)) }
        assertEquals(second, front)
    }

    @Test fun `a sideways drag turns the page`() {
        show(first, second)
        touch { drag(dx = -width * 0.9f, dy = 10f, from = Offset(width * 0.95f, centerY)) }
        assertEquals(1, pager.currentPage)
        assertEquals(first, front)
    }

    @Test fun `a second finger settles the stack back, and the gesture is the launcher's`() {
        show(first, second)
        touch {
            down(0, center)
            moveBy(0, Offset(0f, 30f))
            down(1, center + Offset(60f, 30f))
            repeat(10) {
                updatePointerBy(0, Offset(0f, 12f))
                updatePointerBy(1, Offset(0f, 12f))
                move()
            }
            up(0)
            up(1)
        }
        assertEquals(first, front)
        assertEquals(listOf(HomeGesture.TWO_FINGER_SWIPE_DOWN), gestures)
    }

    @Test fun `only what is in view runs`() {
        show(first, second, third)
        assertEquals(setOf(first.stackKey), running)
        assertEquals(View.INVISIBLE, views.getValue(second.stackKey).visibility)
        touch {
            down(center)
            repeat(5) { moveBy(Offset(0f, -12f)) }
        }
        assertTrue("while turning, the next one too", second.stackKey in running)
        touch {
            repeat(3) { moveBy(Offset(0f, -12f)) }
            up()
        }
        assertEquals(second, front)
        assertEquals(setOf(second.stackKey), running)
        assertEquals(View.INVISIBLE, views.getValue(first.stackKey).visibility)
    }

    @Test fun `a hidden entry is not shown, counted or named`() {
        hidden = setOf(second)
        show(first, second, third)
        assertEquals(listOf(first.stackKey), made)
        rule.onNodeWithContentDescription("1 of 2: Notes").assertHasClickAction()
        touch { drag(dy = -height * 0.4f) }
        assertEquals(third, front)
        rule.onNodeWithContentDescription("2 of 2: Music").assertExists()
        change { hidden = setOf(second, third) }
        rule.onNodeWithContentDescription("1 of 1: Notes").assertDoesNotExist()
    }

    @Test fun `while arranging, a mark says that something hidden is here too`() {
        show(first, second)
        change { enabled = false }
        rule.onNodeWithContentDescription("Hidden item").assertDoesNotExist()
        change { hidden = setOf(second) }
        rule.onNodeWithContentDescription("Hidden item").assertExists()
        change { enabled = true }
        rule.onNodeWithContentDescription("Hidden item").assertDoesNotExist()
    }

    @Test fun `the dots are a button for the next`() {
        show(first, second)
        rule.onNodeWithContentDescription("1 of 2: Notes").performSemanticsAction(SemanticsActions.OnClick)
        settle()
        rule.onNodeWithContentDescription("2 of 2: Mail").assertExists()
        assertEquals(second, front)
    }

    @Test fun `nothing turns while arranging`() {
        show(first, second)
        change { enabled = false }
        touch { drag(dy = -height * 0.4f) }
        assertEquals(first, front)
    }

    @Test fun `with reduced motion the change is immediate`() {
        reduceMotion = true
        show(first, second)
        rule.onNodeWithTag("stack").performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(0f, -10f)) }
        }
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("stack").performTouchInput { up() }
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        assertEquals(second, front)
        assertEquals(setOf(second.stackKey), running)
    }

    private companion object {
        val NAMES = mapOf("w:1:com.a/.W" to "Notes", "w:2:com.b/.W" to "Mail", "b:MUSIC" to "Music")
    }
}
