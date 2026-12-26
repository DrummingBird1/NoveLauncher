package com.ailauncher.app.ui.drawer

import android.app.Application
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.bottomCenter
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.topCenter
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.drawer.LetterSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class LetterStripTest {
    @get:Rule val composeRule = createComposeRule()

    /** Ten letters of ten apps each, in rows of five; the last 20 fill the screen at the list's end. */
    private val sections = "ABCDEFGHIJ".mapIndexed { i, letter -> LetterSection("$letter", i * 10) }
    private lateinit var grid: LazyGridState
    private lateinit var view: View
    private val pager = PagerState { 2 }
    private val ticks = mutableListOf<HapticFeedbackType>()

    private val strip get() = composeRule.onNodeWithTag("letter_strip")

    private fun show(
        direction: LayoutDirection = LayoutDirection.Ltr,
        haptic: Boolean = true,
    ) = composeRule.setContent {
        val haptics =
            object : HapticFeedback {
                override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                    ticks += hapticFeedbackType
                }
            }
        CompositionLocalProvider(LocalLayoutDirection provides direction, LocalHapticFeedback provides haptics) {
            grid = rememberLazyGridState()
            view = LocalView.current
            HorizontalPager(pager, Modifier.size(300.dp, 400.dp)) {
                Box(Modifier.fillMaxSize()) {
                    LazyVerticalGrid(GridCells.Fixed(5), Modifier.testTag("list"), grid) {
                        items(100) { Box(Modifier.height(100.dp)) }
                    }
                    LetterStrip(sections, grid, itemsBefore = 0, haptic = haptic)
                }
            }
        }
    }

    private fun letter() = strip.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    @Test fun `dragging shows each letter in a bubble, ticks, and takes the list along`() {
        show()
        strip.performTouchInput { down(topCenter) }
        composeRule.onNodeWithTag("letter_bubble").assertIsDisplayed()
        composeRule.onNodeWithText("A").assertExists()

        // The middle of the fourth letter.
        strip.performTouchInput { moveTo(Offset(centerX, height * 0.35f)) }
        composeRule.onNodeWithText("D").assertExists()
        composeRule.runOnIdle { assertEquals(30, grid.firstVisibleItemIndex) }

        strip.performTouchInput { up() }
        composeRule.onNodeWithTag("letter_bubble").assertDoesNotExist()
        assertEquals("D", letter())
        assertEquals("one for A and one for D", List(2) { HapticFeedbackType.TextHandleMove }, ticks)
    }

    @Test fun `with haptics off in the settings it does not tick`() {
        show(haptic = false)
        strip.performTouchInput { click(bottomCenter) }

        assertEquals("J", letter())
        assertTrue(ticks.isEmpty())
    }

    @Test fun `a letter the list cannot scroll up to is still the current one`() {
        show()
        strip.performTouchInput { click(bottomCenter) }
        composeRule.runOnIdle { assertEquals(80, grid.firstVisibleItemIndex) }
        assertEquals("J", letter())

        composeRule.onNodeWithTag("list").performScrollToIndex(0)
        composeRule.waitForIdle()
        assertEquals("A", letter())
    }

    @Test fun `a drag that starts on the letters never turns the page`() {
        show()
        strip.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(-25f, 0f)) }
            up()
        }

        composeRule.runOnIdle { assertEquals(0, pager.currentPage) }
        assertEquals(0f, pager.currentPageOffsetFraction, 0f)
    }

    @Test fun `nor does it count as the system's back gesture`() {
        show()

        val letters = strip.fetchSemanticsNode().boundsInWindow
        val excluded = view.systemGestureExclusionRects.single()
        assertEquals(letters.left.roundToInt()..letters.right.roundToInt(), excluded.left..excluded.right)
        assertEquals(letters.top.roundToInt()..letters.bottom.roundToInt(), excluded.top..excluded.bottom)
    }

    @Test fun `it lies on the end edge, low, with the bubble clear of the finger`() {
        show()
        strip.performTouchInput { down(topCenter) }

        val letters = strip.getBoundsInRoot()
        assertEquals(300.dp, letters.right)
        assertEquals(400.dp, letters.bottom)
        assertTrue(letters.top > 100.dp)
        assertTrue(composeRule.onNodeWithTag("letter_bubble").getBoundsInRoot().right < letters.left)
    }

    @Test fun `right to left, both change sides`() {
        show(LayoutDirection.Rtl)
        strip.performTouchInput { down(topCenter) }

        val letters = strip.getBoundsInRoot()
        assertEquals(0.dp, letters.left)
        assertTrue(composeRule.onNodeWithTag("letter_bubble").getBoundsInRoot().left > letters.right)
    }

    @Test fun `for TalkBack it is a slider with a step for every letter`() {
        show()
        val range = strip.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0f..9f, range.range)
        assertEquals(8, range.steps)
        assertEquals("A", letter())

        strip.performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        composeRule.waitForIdle()
        assertEquals("B", letter())

        strip.performSemanticsAction(SemanticsActions.SetProgress) { it(8.7f) }
        composeRule.waitForIdle()
        assertEquals("J", letter())

        strip.performSemanticsAction(SemanticsActions.SetProgress) { it(8.6f) }
        composeRule.waitForIdle()
        assertEquals("I", letter())
    }
}
