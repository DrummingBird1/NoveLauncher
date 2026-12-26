package com.ailauncher.app.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.unit.dp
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

    @Test fun `the remove button takes a tap anywhere in 48dp`() {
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
        compose.onNodeWithTag("cell").performTouchInput { click(Offset(44f, 44f)) }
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
}
