package com.ailauncher.app.ui.screens

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.db.QuickItemsDao
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.LocalIconCache
import com.ailauncher.app.ui.LockGestureSetupDialog
import com.ailauncher.app.ui.cover
import com.ailauncher.app.ui.home.GridSizeDialog
import com.ailauncher.app.ui.lock.CodeCheck
import com.ailauncher.app.ui.lock.LauncherLockScreen
import com.ailauncher.app.ui.lock.NoPhoneLockWarning
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** v20: a phone held sideways, or a low window: whatever doesn't fit can be scrolled to, and nothing is under the buttons. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w640dp-h280dp-land-mdpi")
class ShortWindowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun text(id: Int) = compose.onNodeWithText(context.getString(id))

    @Test fun `a pattern of all nine dots can be drawn and accepted`() {
        var pattern = emptyList<Int>()
        compose.setContent { PatternDialog(onDismiss = {}) { pattern = it } }

        // A dot gets its number as text once it is chosen, so the first without one is the next.
        val dot = hasClickAction() and SemanticsMatcher.keyNotDefined(SemanticsProperties.Text)
        repeat(9) {
            compose
                .onAllNodes(dot)
                .onFirst()
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
        }
        text(R.string.action_reset).performScrollTo().assertIsDisplayed()
        text(R.string.action_ok).assertIsDisplayed().performClick()

        assertEquals((0..8).toList(), pattern)
    }

    @Test fun `the size of the grid scrolls`() {
        compose.setContent { GridSizeDialog(5, 7, onDismiss = {}) { _, _ -> } }
        compose.onNodeWithContentDescription("${context.getString(R.string.grid_rows)} +").performScrollTo().assertIsDisplayed()
    }

    @Test fun `what is new scrolls to its end`() {
        compose.setContent { WhatsNewDialog {} }
        val last = context.resources.getStringArray(R.array.whats_new_items).last()
        compose.onNodeWithText(last).performScrollTo().assertIsDisplayed()
    }

    @Test fun `the two long explanations scroll`() {
        compose.setContent {
            LockGestureSetupDialog(onDismiss = {})
            NoPhoneLockWarning(onDismiss = {}, onContinue = {})
        }
        compose.onNode(hasText(context.getString(R.string.gesture_lock_setup_body)) and hasScrollAction()).assertExists()
        compose.onNode(hasText(context.getString(R.string.lock_no_phone_lock_message)) and hasScrollAction()).assertExists()
    }

    @Test fun `the PIN page of the Personal Zone scrolls, clear of buttons at the side`() {
        val viewModel =
            mockk<LauncherViewModel>(relaxed = true) {
                every { security } returns MutableStateFlow(SecuritySettings(personalZonePin = "set"))
                every { personalZoneApps } returns MutableStateFlow(null)
                every { appLockManager.relocks } returns MutableStateFlow(0)
            }
        compose.setContent { PersonalZoneScreen(viewModel) }
        text(R.string.action_enter).performScrollTo().assertIsDisplayed()

        val before =
            text(R.string.action_enter)
                .fetchSemanticsNode()
                .boundsInRoot.center.x
        compose.cover(
            androidx.core.graphics.Insets
                .of(0, 0, 48, 0),
        )
        assertEquals(
            before - 24,
            text(R.string.action_enter)
                .fetchSemanticsNode()
                .boundsInRoot.center.x,
            1f,
        )
    }

    @Test fun `the apps of the zone can be reached under a long list of tasks`() {
        val app = AppInfo("diary", "Diary", null, AppCategory.UTILITIES, false, 0, 0)
        compose.setContent {
            CompositionLocalProvider(LocalIconCache provides mockk(relaxed = true)) {
                Column(Modifier.fillMaxSize()) { ZoneApps(listOf(app)) { Box(Modifier.fillMaxWidth().height(400.dp)) { Text("tasks") } } }
            }
        }
        compose.onNodeWithTag("zone_apps").performScrollToNode(hasText("Diary"))
        compose.onNodeWithText("Diary").assertIsDisplayed()
    }

    @Test fun `turning the phone leaves the notes open`() {
        val dao =
            mockk<QuickItemsDao>(relaxed = true) {
                every { notesFlow() } returns flowOf(emptyList())
                every { tasksFlow() } returns flowOf(emptyList())
            }
        val viewModel = QuickItemsViewModel(dao)
        var sideways by mutableStateOf(false)
        compose.setContent {
            if (sideways) Box { QuickItemsCard(viewModel = viewModel) } else Column { QuickItemsCard(viewModel = viewModel) }
        }
        text(R.string.quick_tab_notes).performClick()
        sideways = true
        text(R.string.quick_empty_notes).assertExists()
    }

    @Test fun `the lock screen is clear of the camera at the side`() {
        compose.setContent {
            LauncherLockScreen(LockMethod.PIN, CodeCheck({ false }, { 0L }), hasPhoneLock = false, onPhoneLock = {}, onUnlocked = {})
        }
        val before =
            text(R.string.action_unlock)
                .fetchSemanticsNode()
                .boundsInRoot.center.x
        compose.cover(
            androidx.core.graphics.Insets
                .of(60, 0, 0, 0),
            WindowInsetsCompat.Type
                .displayCutout(),
        )
        assertEquals(
            before + 30,
            text(R.string.action_unlock)
                .fetchSemanticsNode()
                .boundsInRoot.center.x,
            1f,
        )
    }
}
