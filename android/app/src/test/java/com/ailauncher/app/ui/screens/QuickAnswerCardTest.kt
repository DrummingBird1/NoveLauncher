package com.ailauncher.app.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import com.ailauncher.app.domain.search.QuickAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The answer card in a right-to-left layout: the text itself must still run left to right. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class QuickAnswerCardTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun layoutOf(answer: QuickAnswers.Answer): TextLayoutResult {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                QuickAnswerCard(answer, onClick = {})
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule
            .onNodeWithText(answer.display, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun assertReadsLeftToRight(layout: TextLayoutResult) {
        val text = layout.layoutInput.text.text
        val lefts = text.indices.filter { text[it] != ' ' }.map { layout.getBoundingBox(it).left }
        assertEquals("\"$text\" is drawn out of order: $lefts", lefts.sorted(), lefts)
        assertTrue("\"$text\" should sit at the right, next to the icon", layout.getLineRight(0) > layout.size.width - 2)
    }

    @Test fun `a Hebrew unit conversion reads left to right`() {
        val answer = QuickAnswers.answer("5 ק\"מ למטר")!!
        assertEquals("5 km = 5000 m", answer.display)
        assertEquals("5000", answer.copyValue)
        assertReadsLeftToRight(layoutOf(answer))
    }

    @Test fun `a calculation reads left to right`() {
        val answer = QuickAnswers.answer("2-21")!!
        assertEquals("-19", answer.copyValue)
        assertReadsLeftToRight(layoutOf(answer))
    }
}
