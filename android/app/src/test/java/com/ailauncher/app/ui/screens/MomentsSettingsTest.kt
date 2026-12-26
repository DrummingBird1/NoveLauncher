package com.ailauncher.app.ui.screens

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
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
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class MomentsSettingsTest {
    @get:Rule val composeRule = createComposeRule()

    private var settings by mutableStateOf(MomentSettings())
    private val pinned = mutableListOf<String?>()

    private fun text(
        @StringRes id: Int,
    ) = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun show() = composeRule.setContent { Section() }

    @Composable
    private fun Section() =
        MomentsSection(
            settings = settings,
            layouts = listOf(LayoutChoice(HomeLayouts.MAIN, "Main"), LayoutChoice("w", "Office")),
            weekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
            shabbatMode = null,
            onOpenShabbatSettings = {},
            onPin = { pinned += it },
        ) { change -> settings = change(settings) }

    @Test fun `without anything of the Jewish calendar, Shabbat isn't mentioned`() {
        settings = MomentSettings().switchedOn(emptySet())
        show()
        composeRule.onNodeWithText(text(R.string.moments_automatic)).assertIsSelected()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.moments_add)))
        composeRule.onNodeWithText(text(R.string.moment_kind_shabbat)).assertDoesNotExist()
    }

    /** Only the work moment, with its card on screen. */
    private fun showWork() {
        settings = MomentSettings().switchedOn(emptySet()).let { all -> all.copy(moments = all.moments.filter { it.id == "work" }) }
        show()
        composeRule.onNode(hasScrollAction()).performScrollToNode(card)
    }

    // The card's hours, however this phone writes them: 17:00 or 5:00 PM.
    private val card = hasText(":00", substring = true) and SemanticsMatcher.keyNotDefined(SemanticsProperties.Role)

    @Test fun `a moment is chosen, not only saved`() {
        settings = MomentSettings().switchedOn(emptySet())
        show()
        composeRule.onAllNodesWithText(text(R.string.moment_kind_work))[0].performClick()
        composeRule.onNodeWithText(text(R.string.moments_automatic)).performClick()
        assertEquals(listOf("work", null), pinned)
    }

    @Test fun `a pinned Shabbat that isn't shown counts as automatic`() {
        settings = MomentSettings().switchedOn(emptySet()).copy(pinnedId = "shabbat")
        show()
        composeRule.onNodeWithText(text(R.string.moments_automatic)).assertIsSelected()
    }

    @Test fun `a screen reader hears that a card opens and closes`() {
        showWork()
        composeRule.onNode(card).assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
        composeRule.onNode(card).performSemanticsAction(SemanticsActions.Expand)
        composeRule.onNode(card).assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))
        composeRule.onNode(card).assert(SemanticsMatcher.keyNotDefined(SemanticsActions.Expand))
    }

    @Test
    @Config(qualifiers = "es-w360dp-h2400dp")
    fun `with large text the two hours stand one under the other`() {
        settings = MomentSettings().switchedOn(emptySet()).let { all -> all.copy(moments = all.moments.filter { it.id == "work" }) }
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) { Section() }
        }
        composeRule.onNode(card).performClick()
        val from = composeRule.onNodeWithText("Desde", substring = true).getBoundsInRoot()
        val until = composeRule.onNodeWithText("Hasta", substring = true).getBoundsInRoot()
        assertTrue("$from $until", until.top >= from.bottom)
    }

    @Test
    @Config(qualifiers = "w640dp-h290dp-land")
    fun `on a very low screen the hour is typed`() {
        pickStart()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(2)
        composeRule.onNodeWithText(text(R.string.action_ok)).performClick()
        assertEquals(9 * 60, settings.moments.single().start)
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land")
    fun `on a phone held sideways the clock face has the width it needs`() {
        pickStart()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.action_ok)).assertIsDisplayed()
        // The hours beside the clock face, and the twelve hours on it.
        val inDialog = hasAnyAncestor(isDialog()) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)
        val bounds = composeRule.onAllNodes(inDialog).fetchSemanticsNodes().map { it.boundsInWindow }
        val density =
            ApplicationProvider
                .getApplicationContext<Context>()
                .resources.displayMetrics.density
        val width = (bounds.maxOf { it.right } - bounds.minOf { it.left }) / density
        assertTrue("$width $bounds", width > 450)
        assertTrue("$bounds", bounds.all { it.width > 0 && it.height > 0 && it.bottom <= 360 * density })
    }

    private fun pickStart() {
        showWork()
        composeRule.onNode(card).performClick()
        val from = hasText(text(R.string.moments_from).substringBefore("%"), substring = true) and hasRole(Role.Button)
        composeRule.onNode(hasScrollAction()).performScrollToNode(from)
        composeRule.onNode(from).performClick()
    }

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    @Test fun `the note about Shabbat mode calls it by its name in every language`() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        for (language in listOf("he", "en", "ar", "fr", "ru", "es", "de")) {
            val config = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
            val texts = app.createConfigurationContext(config)
            val name = texts.getString(R.string.jc_shabbat_mode)
            assertTrue("$language: $name", texts.getString(R.string.moments_shabbat_off).contains(name, ignoreCase = true))
        }
    }

    @Test fun `a moment gets a layout of its own, and one that was deleted counts as none`() {
        showWork()
        composeRule.onNode(card).performClick()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Office"))
        composeRule.onNodeWithText("Office").performClick()
        assertEquals("w", settings.moments.single().layoutId)

        settings = settings.copy(moments = settings.moments.map { it.copy(layoutId = "gone") })
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.moments_layout_same)).assertIsSelected()
        assertTrue(settings.enabled)
    }
}
