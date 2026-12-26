package com.ailauncher.app.ui.screens

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.moments.MomentSettings
import com.ailauncher.app.domain.moments.switchedOn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class MomentsSettingsTest {
    @get:Rule val composeRule = createComposeRule()

    private var settings by mutableStateOf(MomentSettings())

    private fun text(
        @StringRes id: Int,
    ) = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun show(shabbatMode: Boolean? = null) =
        composeRule.setContent {
            MomentsSection(
                settings = settings,
                layouts = listOf(LayoutChoice(HomeLayouts.MAIN, "Main"), LayoutChoice("w", "Office")),
                weekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
                shabbatMode = shabbatMode,
                onOpenShabbatSettings = {},
            ) { change -> settings = change(settings) }
        }

    @Test fun `without anything of the Jewish calendar, Shabbat isn't mentioned`() {
        settings = MomentSettings().switchedOn(emptySet())
        show()
        composeRule.onNodeWithText(text(R.string.moments_automatic)).assertIsSelected()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.moments_add)))
        composeRule.onNodeWithText(text(R.string.moment_kind_shabbat)).assertDoesNotExist()
    }

    @Test fun `a moment gets a layout of its own, and one that was deleted counts as none`() {
        settings = MomentSettings().switchedOn(emptySet()).let { all -> all.copy(moments = all.moments.filter { it.id == "work" }) }
        show()
        // The card's hours, however this phone writes them: 17:00 or 5:00 PM.
        val hours = hasText(":00", substring = true)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hours)
        composeRule.onNode(hours).performClick()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Office"))
        composeRule.onNodeWithText("Office").performClick()
        assertEquals("w", settings.moments.single().layoutId)

        settings = settings.copy(moments = settings.moments.map { it.copy(layoutId = "gone") })
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.moments_layout_same)).assertIsSelected()
        assertTrue(settings.enabled)
    }
}
