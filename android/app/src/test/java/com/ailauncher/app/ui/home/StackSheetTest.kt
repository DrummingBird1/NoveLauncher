package com.ailauncher.app.ui.home

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.addToStack
import com.ailauncher.app.domain.home.entries
import com.ailauncher.app.domain.home.stackKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "en-w400dp-h900dp")
class StackSheetTest {
    @get:Rule val compose = createComposeRule()

    private fun widget(id: Int) = HomeContent.Widget(id, "app$id/.W")

    private val clock = HomeContent.Block(HomeBlock.CLOCK)

    // Item 1 has two widgets, item 2 is another one and item 3 an icon-like card that can't be stacked.
    private var layout by mutableStateOf(
        HomeLayout(columns = 4, rows = 8)
            .add("home", widget(1), 4, 2)!!
            .addToStack(1, widget(2))!!
            .add("home", clock, 4, 2)!!
            .add("home", HomeContent.Block(HomeBlock.SEARCH), 4, 1)!!,
    )
    private var added = 0

    private val stack get() = layout.find(1)!!.second

    private fun show() =
        compose.setContent {
            StackSheet(
                layout = layout,
                item = stack,
                nameOf = { if (it is HomeContent.Widget) "Widget ${it.widgetId}" else "Clock" },
                onEdit = { change -> change(layout)?.let { layout = it } },
                onAddWidget = { added++ },
                onDismiss = {},
            )
        }

    private fun press(description: String) {
        compose.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    private fun tap(text: String) {
        compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    @Test fun `up and down change the order`() {
        show()
        compose.onNodeWithContentDescription("Move Widget 1 up").assertIsNotEnabled()
        press("Move Widget 1 down")
        assertEquals(listOf(widget(2), widget(1)), stack.entries)
        press("Move Widget 1 up")
        assertEquals(listOf(widget(1), widget(2)), stack.entries)
    }

    @Test fun `the name has the full width, over buttons large enough to hit`() {
        show()
        val name = compose.onNodeWithText("Widget 1").getUnclippedBoundsInRoot()
        val buttons = listOf("Move Widget 1 up", "Move Widget 1 down", "Take Widget 1 out", "Remove Widget 1")
        val bounds = buttons.map { compose.onNodeWithContentDescription(it).getUnclippedBoundsInRoot() }
        for (button in bounds) {
            assertTrue("$name $button", name.bottom <= button.top && name.left <= button.left && name.right >= button.right)
        }
        // Each is drawn smaller than the room it has.
        assertTrue("$bounds", bounds.zipWithNext().all { (one, next) -> next.left - one.left >= 48.dp })
    }

    @Test fun `taking out gives a place of its own, removing doesn't`() {
        show()
        press("Take Widget 2 out")
        assertEquals(listOf(widget(1)), stack.entries)
        assertEquals(1, layout.items("home").count { it.content == widget(2) })
        compose.onNodeWithContentDescription("Remove Widget 1").assertDoesNotExist()

        tap("Stack with Widget 2")
        press("Remove Widget 1")
        assertEquals(listOf(widget(2)), stack.entries)
        assertNull(layout.items("home").find { widget(1) in it.entries })
    }

    @Test fun `the switch for changing on return is there from two on`() {
        show()
        val text = "Show the next one when I come back to the home screen"
        compose.onNode(isToggleable()).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(true, stack.autoChange)
        press("Remove Widget 2")
        assertEquals(false, stack.autoChange)
        compose.onNodeWithText(text).assertDoesNotExist()
    }

    @Test fun `only what can be in a stack is offered, and joins this one`() {
        show()
        tap("Stack with Clock")
        assertEquals(listOf("w:1:app1/.W", "w:2:app2/.W", "b:CLOCK"), stack.entries.map { it.stackKey })
        compose.onNodeWithText("Stack with", substring = true).assertDoesNotExist()
    }

    @Test fun `a widget can be added until the place is full`() {
        show()
        tap("Add a widget here")
        assertEquals(1, added)
        for (id in 3..5) layout = layout.addToStack(1, widget(id))!!
        compose.waitForIdle()
        compose.onNodeWithText("Add a widget here").assertIsNotEnabled()
        compose.onNodeWithText("Up to 5 widgets fit in one place").assertExists()
    }
}
