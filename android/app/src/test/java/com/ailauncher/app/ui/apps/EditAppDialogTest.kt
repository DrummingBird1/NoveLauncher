package com.ailauncher.app.ui.apps

import android.app.Application
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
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
    private val mail = AppInfo("mail", "Mail", null, AppCategory.UTILITIES, false, 0, "mail.Main")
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

    @Test fun `what was typed and chosen is still there after the launcher was closed meanwhile`() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { EditAppDialog(mail, {}, viewModel) }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Post")
        text(R.string.app_look_from_pack).performScrollTo().performClick()
        // The pack's icons are read off the main thread.
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithContentDescription("phone").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithContentDescription("phone").performClick()

        restoration.emulateSavedInstanceStateRestore()
        text(R.string.app_look_save).performClick()
        verify { viewModel.save(mail, look.withPackIcon("pack", "phone").copy(name = "Post")) }
    }

    @Test fun `a screen reader hears that a picture could not be opened`() {
        val picker =
            object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    dispatchResult(requestCode, Uri.parse("content://photos/1"))
                }
            }
        val owner =
            object : ActivityResultRegistryOwner {
                override val activityResultRegistry = picker
            }
        coEvery { viewModel.import(any()) } returns null
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { EditAppDialog(mail, {}, viewModel) }
        }
        val spoken = composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        spoken.assertTextEquals("")

        text(R.string.app_look_from_picture).performScrollTo().performClick()
        spoken.assertTextEquals(context.getString(R.string.app_look_picture_failed))
    }

    @Test fun `each search shows its best matches, not where the first icon went`() {
        coEvery { viewModel.icons("pack") } returns listOf("about_phone") + (1..100).map { "p_%03d".format(it) }
        composeRule.setContent { PackIconPicker(viewModel, "pack", {}) { _, _ -> } }
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithContentDescription("about phone").fetchSemanticsNodes().isNotEmpty() }

        composeRule.onNode(hasSetTextAction()).performTextInput("p")
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithContentDescription("about phone").fetchSemanticsNodes().isEmpty() }
        composeRule.onNodeWithContentDescription("p 001").assertIsDisplayed()
    }

    @Test fun `closing without saving changes nothing`() {
        composeRule.setContent { EditAppDialog(mail, {}, viewModel) }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Post")
        text(R.string.action_cancel).performClick()
        verify { viewModel.cancel() }
        verify(exactly = 0) { viewModel.save(any(), any()) }
    }
}
