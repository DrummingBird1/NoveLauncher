package com.ailauncher.app.ui.gestures

import android.app.Application
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The recogniser on a real page: inside the pager, over a scrolling grid with an icon in it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class HomeTouchTest {
    @get:Rule val composeRule = createComposeRule()

    private val app = AppInfo("com.chat", "Chat", null, AppCategory.UNCATEGORIZED, false, 0L, 0L)
    private val seen = mutableListOf<Pair<HomeGesture, String?>>()
    private val touched = mutableListOf<String>()
    private var blocked = false
    private var handles = true
    private lateinit var pager: PagerState

    /**
     * An icon at the top left, empty space below it and a dock at the bottom. [gridHeight] is
     * taller than the screen when the grid scrolls.
     */
    private fun show(gridHeight: Int = 100) =
        composeRule.setContent {
            pager = rememberPagerState { 2 }
            HorizontalPager(pager, Modifier.fillMaxSize()) { index ->
                val touch = rememberHomeTouch()
                val scroll = rememberGridScroll()
                SideEffect { scroll.scrolls = true }
                Column(
                    Modifier
                        .fillMaxSize()
                        .testTag("page$index")
                        .homeGestures(
                            touch,
                            { scroll },
                            blocked = { blocked },
                            onGesture = { gesture, icon ->
                                seen += gesture to icon?.packageName
                                handles
                            },
                        ).homeEmptySpace(touch, blocked = { blocked }) { touched += "page held" },
                ) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll.state)) {
                        Box(
                            Modifier
                                .size(80.dp)
                                .testTag("icon$index")
                                .gestureIcon(touch, app)
                                .combinedClickable(
                                    onClick = { touched += "tapped" },
                                    onLongClick = { if (!touch.twoFingers) touched += "held" },
                                ),
                        )
                        Box(Modifier.fillMaxWidth().height(gridHeight.dp))
                    }
                    Box(Modifier.fillMaxWidth().height(60.dp).gestureDock(touch))
                }
            }
        }

    private fun page(block: TouchInjectionScope.() -> Unit) {
        composeRule.onNodeWithTag("page0").performTouchInput(block)
        composeRule.waitForIdle()
    }

    private val TouchInjectionScope.onIcon get() = Offset(40.dp.toPx(), 40.dp.toPx())
    private val TouchInjectionScope.onDock get() = Offset(centerX, height - 30.dp.toPx())
    private val TouchInjectionScope.empty get() = Offset(centerX, height * 0.7f)

    /** Both fingers move by the same number of steps, then lift. */
    private fun TouchInjectionScope.twoFingers(
        a: Pair<Offset, Offset>,
        b: Pair<Offset, Offset>,
    ) {
        down(0, a.first)
        down(1, b.first)
        for (step in 1..STEPS) {
            updatePointerTo(0, a.first + (a.second - a.first) * (step / STEPS.toFloat()))
            updatePointerTo(1, b.first + (b.second - b.first) * (step / STEPS.toFloat()))
            move()
        }
        up(0)
        up(1)
    }

    private fun TouchInjectionScope.by(
        x: Int,
        y: Int,
    ) = Offset(x.dp.toPx(), y.dp.toPx())

    @Test fun `a swipe up on an icon names the app and doesn't tap it`() {
        show()
        page { swipe(onIcon, onIcon + by(0, -39) + by(0, -40), 200) }
        page { swipe(empty, empty + by(0, -100), 200) }
        assertEquals(listOf(HomeGesture.SWIPE_UP to "com.chat", HomeGesture.SWIPE_UP to null), seen)
        assertEquals(emptyList<String>(), touched)
    }

    @Test fun `taps and long presses reach the icon, and only empty space gives a double tap`() {
        show()
        page { click(onIcon) }
        page { doubleClick(onIcon) }
        page { longClick(onIcon) }
        assertEquals(emptyList<Any>(), seen)
        assertEquals(listOf("tapped", "tapped", "tapped", "held"), touched)
        page { doubleClick(empty) }
        assertEquals(listOf<Any>(HomeGesture.DOUBLE_TAP to null), seen)
        page { longClick(empty) }
        assertEquals("page held", touched.last())
    }

    @Test fun `two fingers down give one gesture and no one-finger one`() {
        show()
        page { twoFingers(empty to empty + by(0, 120), empty + by(80, 0) to empty + by(80, 120)) }
        assertEquals(listOf<Any>(HomeGesture.TWO_FINGER_SWIPE_DOWN to null), seen)
    }

    @Test fun `a pinch that ends on an icon doesn't tap or hold it`() {
        show()
        page { twoFingers(onIcon to onIcon + by(4, 4), onIcon + by(180, 180) to onIcon + by(40, 40)) }
        assertEquals(listOf(HomeGesture.PINCH_IN), seen.map { it.first })
        assertEquals(emptyList<String>(), touched)
        page { click(onIcon) }
        assertEquals("the next touch is free again", listOf("tapped"), touched)
    }

    @Test fun `a page swipe turns the page and does nothing else`() {
        show()
        page { swipe(Offset(width * 0.9f, centerY), Offset(width * 0.1f, centerY + 30), 200) }
        assertEquals(1, pager.currentPage)
        assertEquals(emptyList<Any>(), seen)
    }

    @Test fun `two fingers that do nothing still turn the page`() {
        handles = false
        show()
        page {
            val from = Offset(width * 0.9f, centerY)
            twoFingers(from to from - by(200, 0), from + by(0, 90) to from + by(-200, 90))
        }
        assertEquals(1, pager.currentPage)
        assertEquals(emptyList<Any>(), seen)
    }

    @Test fun `a grid that scrolls takes the swipe until its edge`() {
        show(gridHeight = 1_500)
        page { swipe(empty, empty + by(0, -200), 200) }
        assertEquals("the grid scrolled", emptyList<Any>(), seen)
        repeat(12) { page { swipe(empty, empty + by(0, -250), 200) } }
        assertTrue("at the bottom a swipe up counts", seen.isNotEmpty() && seen.all { it.first == HomeGesture.SWIPE_UP })
        seen.clear()
        page { swipe(empty - by(0, 200), empty, 200) }
        assertEquals("scrolling back up is not a swipe down", emptyList<Any>(), seen)
    }

    @Test fun `a swipe from the dock counts wherever the grid is scrolled to`() {
        show(gridHeight = 1_500)
        page { swipe(onDock, onDock + by(0, -100), 200) }
        assertEquals(listOf(HomeGesture.SWIPE_UP), seen.map { it.first })
        seen.clear()
        page { swipe(empty, empty + by(0, -200), 200) }
        page { swipe(onDock - by(0, 10), onDock + by(0, 60), 200) }
        assertEquals("the grid is away from its top now", listOf(HomeGesture.SWIPE_DOWN), seen.map { it.first })
        seen.clear()
        page { swipe(empty - by(0, 200), empty - by(0, 100), 200) }
        assertEquals("the next touch on the grid scrolls it again", emptyList<Any>(), seen)
    }

    @Test fun `a long press without a touch works after a gesture with two fingers`() {
        show()
        page { twoFingers(onIcon to onIcon + by(4, 4), onIcon + by(180, 180) to onIcon + by(40, 40)) }
        // What a screen reader sends.
        composeRule.onNodeWithTag("icon0").performSemanticsAction(SemanticsActions.OnLongClick)
        assertEquals(listOf("held"), touched)
    }

    @Test fun `nothing is recognised while blocked`() {
        blocked = true
        show()
        page { swipe(empty, empty + by(0, -100), 200) }
        page { doubleClick(empty) }
        page { longClick(empty) }
        page { twoFingers(empty to empty + by(0, 120), empty + by(80, 0) to empty + by(80, 120)) }
        assertEquals(emptyList<Any>(), seen)
        assertEquals(emptyList<String>(), touched)
    }

    @Test fun `a touch the system takes away does nothing`() {
        show()
        // Far enough for a swipe, which would only count once the finger lifts.
        page {
            down(empty)
            moveBy(by(0, 100))
            cancel()
        }
        assertEquals("a swipe", emptyList<Any>(), seen)
        page {
            down(empty)
            cancel()
            advanceEventTime(100)
            click(empty)
        }
        assertEquals("the first half of a double tap", emptyList<Any>(), seen)
    }

    private companion object {
        const val STEPS = 12
    }
}
