package com.ailauncher.app.ui.apps

import android.app.Application
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.iconpack.IconPackInfo
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppLook
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class EditAppDialogTest {
    @get:Rule val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val viewModel = mockk<EditAppViewModel>(relaxed = true)
    private val mail = AppInfo("mail", "Mail", null, AppCategory.UTILITIES, false, 0, 0, "mail.Main")
    private val look = AppLook(AppRef("mail", "mail.Main"))

    @Before fun setUp() {
        coEvery { viewModel.preview(any(), any()) } returns null
        coEvery { viewModel.packs() } returns listOf(IconPackInfo("pack", "Pack", null))
        coEvery { viewModel.icons("pack") } returns listOf("google_maps", "mail_box", "phone")
        coEvery { viewModel.icon(any(), any()) } returns ImageBitmap(8, 8)
    }

    private fun text(id: Int) = composeRule.onNodeWithText(context.getString(id))

    @Test fun `a new name is saved, and only for this app`() {
        composeRule.setContent { EditAppDialog(mail, {}, viewModel) }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Post")
        text(R.string.app_look_save).performClick()
        verify { viewModel.save(mail, look.copy(name = "Post")) }
    }

    @Test fun `the original name comes back with one tap`() {
        val renamed = mail.copy(label = "Post", look = look.copy(name = "Post"))
        composeRule.setContent { EditAppDialog(renamed, {}, viewModel) }
        composeRule.onNodeWithContentDescription(context.getString(R.string.app_look_restore_name)).performClick()
        text(R.string.app_look_save).performClick()
        verify { viewModel.save(renamed, look) }
    }

    @Test fun `an icon is found by name in a pack, and can be given back`() {
        composeRule.setContent { EditAppDialog(mail, {}, viewModel) }
        text(R.string.app_look_from_pack).performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("maps")
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription("phone").fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithContentDescription("google maps").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("google maps").performClick()

        text(R.string.app_look_save).performClick()
        verify { viewModel.save(mail, look.withPackIcon("pack", "google_maps")) }

        text(R.string.app_look_original_icon).performScrollTo().performClick()
        text(R.string.app_look_save).performClick()
        verify { viewModel.save(mail, look) }
    }

    @Test fun `closing without saving changes nothing`() {
        composeRule.setContent { EditAppDialog(mail, {}, viewModel) }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Post")
        text(R.string.action_cancel).performClick()
        verify { viewModel.cancel() }
        verify(exactly = 0) { viewModel.save(any(), any()) }
    }
}
