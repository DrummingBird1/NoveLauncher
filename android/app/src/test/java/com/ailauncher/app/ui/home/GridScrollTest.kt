package com.ailauncher.app.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.gestures.HomeGesture
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.entries
import com.ailauncher.app.ui.gestures.GridScroll
import com.ailauncher.app.ui.gestures.homeGestures
import com.ailauncher.app.ui.gestures.rememberGridScroll
import com.ailauncher.app.ui.gestures.rememberHomeTouch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The home gestures and a stack over the real grid: only a page that is too tall for the screen keeps a swipe for itself. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w400dp-h800dp-mdpi")
class GridScrollTest {
    @get:Rule val rule = createComposeRule()

    private val clock = HomeContent.Block(HomeBlock.CLOCK)
    private val music = HomeContent.Block(HomeBlock.MUSIC)
    private val stack = HomeItem(1, 0, 0, 4, 2, clock, stacked = listOf(music))
    private val fronts = StackFronts()
    private val gestures = mutableListOf<HomeGesture>()
    private lateinit var scroll: GridScroll

    /** Seven rows need 364 dp. */
    private var height by mutableStateOf(700)

    private val front get() = fronts.front(stack, stack.entries)

    private fun show() {
        rule.setContent {
            val touch = rememberHomeTouch()
            scroll = rememberGridScroll()
            Box(
                Modifier.fillMaxWidth().height(height.dp).testTag("page").homeGestures(
                    touch,
                    scroll,
                    blocked = { false },
                    onGesture = { gesture, _ -> gestures.add(gesture) },
                    onLongPress = {},
                ),
            ) {
                HomeGrid(listOf(stack), columns = 4, rows = 7, scrollState = scroll, modifier = Modifier.fillMaxSize()) { item ->
                    StackedContent(
                        item = item,
                        shown = item.entries,
                        fronts = fronts,
                        enabled = true,
                        touch = touch,
                        pageScrolls = { scroll.canScrollForward || scroll.canScrollBackward },
                        label = { "" },
                    ) { _, _ -> Box(Modifier.fillMaxSize()) }
                }
            }
        }
        settle()
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun turnTo(dp: Int) {
        rule.runOnIdle { height = dp }
        settle()
    }

    private fun swipeUpAt(y: Float) {
        rule.onNodeWithTag("page").performTouchInput { swipe(Offset(centerX, y), Offset(centerX, y - 100f), 200) }
        settle()
    }

    private fun swipesWork() {
        swipeUpAt(150f)
        assertEquals("on the stack it turns", music, front)
        assertEquals(emptyList<HomeGesture>(), gestures)
        swipeUpAt(600f)
        assertEquals("elsewhere it is the launcher's", listOf(HomeGesture.SWIPE_UP), gestures)
        assertEquals(music, front)
    }

    @Test fun `on a page that fits, a swipe up turns the stack and elsewhere is the launcher's`() {
        show()
        swipesWork()
    }

    @Test fun `on a page too tall for the screen it scrolls, and after turning the phone back it doesn't`() {
        height = 300
        show()
        swipeUpAt(150f)
        assertTrue("the page moved", scroll.state.value > 0)
        assertEquals(clock, front)
        swipeUpAt(250f)
        assertEquals(emptyList<HomeGesture>(), gestures)
        turnTo(700)
        swipesWork()
    }
}
