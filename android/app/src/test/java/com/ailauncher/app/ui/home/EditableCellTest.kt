package com.ailauncher.app.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "mdpi")
class EditableCellTest {
    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test fun `the remove button takes a tap anywhere around its circle`() {
        var removed = 0
        compose.setContent {
            Box(Modifier.size(100.dp).testTag("cell")) {
                EditableCell(
                    editing = true,
                    item = HomeItem(id = 1, x = 0, y = 0, content = HomeContent.App(AppRef("a"))),
                    drag = rememberHomeDrag(rememberPagerState { 1 }, listOf("home")),
                    columns = 4,
                    rows = 6,
                    onRemove = { removed++ },
                    onResize = { _, _, _ -> },
                    label = "",
                    onNudge = { _, _ -> },
                ) {}
            }
        }
        compose.onNodeWithTag("cell").performTouchInput { click(Offset(40f, 40f)) }
        compose.runOnIdle { assertEquals(1, removed) }
        compose.onNodeWithTag("cell").performTouchInput { click(Offset(60f, 60f)) }
        compose.runOnIdle { assertEquals("the rest of the item is not the button", 1, removed) }
    }

    @Test fun `a screen reader can open the home menu from the page itself`() {
        var opened = 0
        compose.setContent { Box(Modifier.size(100.dp).menuForScreenReader("Home menu") { opened++ }) }
        compose.onNodeWithContentDescription("Home menu").performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(1, opened) }
    }

    private fun show(
        width: Int = 69,
        height: Int = 76,
        label: String = "Maps",
        onRemove: () -> Unit = {},
        onPreviousPage: (() -> Unit)? = null,
        onNextPage: (() -> Unit)? = null,
    ) = compose.setContent {
        Box(Modifier.size(width.dp, height.dp).testTag("cell")) {
            EditableCell(
                editing = true,
                item = HomeItem(id = 1, x = 0, y = 0, content = HomeContent.App(AppRef("a"))),
                drag = rememberHomeDrag(rememberPagerState { 1 }, listOf("home")),
                columns = 5,
                rows = 7,
                onRemove = onRemove,
                onResize = { _, _, _ -> },
                label = label,
                onNudge = { _, _ -> },
                onPreviousPage = onPreviousPage,
                onNextPage = onNextPage,
            ) {}
        }
    }

    @Test fun `on a phone's cell a tap on the middle of the icon doesn't remove it`() {
        var removed = 0
        show(onRemove = { removed++ })
        compose.onNodeWithTag("cell").performTouchInput { click(center) }
        compose.runOnIdle { assertEquals(0, removed) }
        compose.onNodeWithTag("cell").performTouchInput { click(Offset(26f, 28f)) }
        compose.runOnIdle { assertEquals(1, removed) }
    }

    @Test fun `the remove button says what it removes`() {
        show()
        compose.onNodeWithContentDescription(context.getString(R.string.action_remove_item, "Maps")).assertExists()
    }

    @Test fun `the stack button is on items with room for it, and the action on all`() {
        var opened = 0
        val name = context.getString(R.string.action_stack)
        var size by mutableStateOf(95)
        compose.setContent {
            Box(Modifier.size(200.dp, size.dp)) {
                EditableCell(
                    editing = true,
                    item = HomeItem(1, 0, 0, 2, 2, HomeContent.Widget(1, "a/.W")),
                    drag = rememberHomeDrag(rememberPagerState { 1 }, listOf("home")),
                    columns = 5,
                    rows = 7,
                    onRemove = {},
                    onResize = { _, _, _ -> },
                    label = "Maps",
                    onNudge = { _, _ -> },
                    onStack = { opened++ },
                ) {}
            }
        }
        compose.onNodeWithContentDescription(name).assertDoesNotExist()
        val actions = compose.onNodeWithContentDescription("Maps").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { actions.single { it.label == name }.action() }
        size = 96
        compose.onNodeWithContentDescription(name).performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(2, opened) }
    }

    @Test fun `a stack of any size opens its list with a button or a tap, and can still be dragged`() {
        var opened = 0
        var size by mutableStateOf(DpSize(60.dp, 40.dp))
        lateinit var drag: HomeDrag
        compose.setContent {
            drag = rememberHomeDrag(rememberPagerState { 1 }, listOf("home"))
            Box(Modifier.size(size).testTag("cell")) {
                EditableCell(
                    editing = true,
                    item = HomeItem(1, 0, 0, 1, 1, HomeContent.Widget(1, "a/.W"), stacked = listOf(HomeContent.Widget(2, "b/.W"))),
                    drag = drag,
                    columns = 5,
                    rows = 7,
                    onRemove = {},
                    onResize = { _, _, _ -> },
                    label = "Maps",
                    onNudge = { _, _ -> },
                    onStack = { opened++ },
                ) {}
            }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.action_stack)).performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, opened) }
        size = DpSize(200.dp, 80.dp)
        compose.onNodeWithTag("cell").performTouchInput { click() }
        compose.runOnIdle { assertEquals(2, opened) }
        compose.onNodeWithTag("cell").performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(10f, 0f)) }
        }
        compose.runOnIdle { assertEquals(1L, drag.id) }
        compose.onNodeWithTag("cell").performTouchInput { cancel() }
        compose.runOnIdle { assertEquals(2, opened) }
    }

    @Test fun `without a name it only says remove`() {
        show(label = "")
        compose.onNodeWithContentDescription(context.getString(R.string.action_remove)).assertExists()
    }

    @Test fun `a screen reader can move an item to a page beside this one, if there is one`() {
        var moved = 0
        show(onNextPage = { moved++ })
        val actions = compose.onNodeWithContentDescription("Maps").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { actions.single { it.label == context.getString(R.string.action_next_page) }.action() }
        assertEquals(1, moved)
        assertEquals(emptyList<Any>(), actions.filter { it.label == context.getString(R.string.action_previous_page) })
    }
}
