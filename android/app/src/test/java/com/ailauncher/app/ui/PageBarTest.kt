package com.ailauncher.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.models.LauncherPage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h700dp")
class PageBarTest {
    @get:Rule val compose = createComposeRule()

    private var selected by mutableIntStateOf(0)

    private fun show(count: Int) =
        compose.setContent {
            val pages = List(count) { LauncherPage("p$it", "Page $it", "home", isBuiltIn = false) }
            PageBar(pages, selected, FontFamily.Default) { selected = it }
        }

    private fun page(index: Int) = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[index]

    @Test fun `many pages keep their width, and the open one is in view`() {
        show(12)
        page(0).assertWidthIsAtLeast(48.dp).assertIsDisplayed()
        selected = 11
        page(11).assertWidthIsAtLeast(48.dp).assertIsDisplayed().assertIsSelected()
        page(10).performClick()
        compose.runOnIdle { assertEquals(10, selected) }
    }

    @Test fun `a few pages share the whole width and don't scroll`() {
        show(4)
        compose.onNode(hasScrollAction()).assertDoesNotExist()
        page(3).assertWidthIsAtLeast(80.dp).assertIsDisplayed()
    }
}
