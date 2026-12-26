package com.ailauncher.app.ui.home

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.NamedLayout
import com.ailauncher.app.domain.home.delete
import com.ailauncher.app.domain.home.rename
import com.ailauncher.app.domain.home.saveCopy
import com.ailauncher.app.domain.home.switchTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class LayoutsDialogTest {
    @get:Rule val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var layouts by mutableStateOf(HomeLayouts(HomeLayout(), listOf(NamedLayout("w", "Work", HomeLayout()))))
    private var dismissed = false

    private fun str(
        id: Int,
        vararg args: Any,
    ) = app.getString(id, *args)

    private fun show() =
        compose.setContent {
            LayoutsDialog(
                layouts = layouts,
                onDismiss = { dismissed = true },
                onSwitch = { layouts = layouts.switchTo(it)!! },
                onSaveCopy = { layouts = layouts.saveCopy("new", it)!! },
                onRename = { id, name -> layouts = layouts.rename(id, name)!! },
                onDelete = { layouts = layouts.delete(it)!! },
            )
        }

    @Test fun `the open layout is marked and a tap opens another one`() {
        show()
        compose.onNodeWithText(str(R.string.layout_main)).assertIsSelected()
        compose.onNodeWithText("Work").performClick()
        assertEquals("w", layouts.activeId)
        assertTrue(dismissed)
    }

    @Test fun `saving asks for a name and doesn't take an empty one`() {
        show()
        compose.onNodeWithText(str(R.string.layout_save)).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement(" ")
        compose.onNodeWithText(str(R.string.action_ok)).assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("Evening")
        compose.onNodeWithText(str(R.string.action_ok)).performClick()
        assertEquals(listOf("Work", "Evening"), layouts.saved.map { it.name })
        assertEquals("saving a copy doesn't open it", HomeLayouts.MAIN, layouts.activeId)
    }

    @Test fun `renaming starts from the name it has`() {
        show()
        compose.onNodeWithContentDescription(str(R.string.layout_rename, "Work")).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Office")
        compose.onNodeWithText(str(R.string.action_ok)).performClick()
        assertEquals(listOf("Office"), layouts.saved.map { it.name })
    }

    @Test fun `deleting asks first`() {
        show()
        compose.onNodeWithContentDescription(str(R.string.layout_delete, "Work")).performClick()
        assertEquals(1, layouts.saved.size)
        compose.onNodeWithText(str(R.string.action_cancel)).performClick()
        assertEquals(1, layouts.saved.size)

        compose.onNodeWithContentDescription(str(R.string.layout_delete, "Work")).performClick()
        compose.onNodeWithText(str(R.string.layout_delete_confirm)).performClick()
        assertEquals(0, layouts.saved.size)
    }

    @Test fun `the suggested name is one that no layout has`() {
        layouts = HomeLayouts(HomeLayout(), listOf(NamedLayout("3", str(R.string.layout_new_name, 3), HomeLayout())))
        show()
        compose.onNodeWithText(str(R.string.layout_save)).performClick()
        compose.onNode(hasSetTextAction()).assertTextContains(str(R.string.layout_new_name, 2))
        compose.onNodeWithText(str(R.string.action_ok)).performClick()
        compose.onNodeWithText(str(R.string.layout_save)).performClick()
        compose.onNode(hasSetTextAction()).assertTextContains(str(R.string.layout_new_name, 4))
    }
}
