package com.ailauncher.app.ui.screens

import android.app.Application
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.MomentKind
import com.ailauncher.app.domain.moments.MomentSettings
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Settings are an Activity of their own, which has to hand "Reduce motion" to its pages as the launcher does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w400dp-h2400dp")
class SettingsMotionTest {
    @get:Rule val composeRule = createComposeRule()

    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After fun tearDown() = scope.cancel()

    @Test fun `with less motion a moment's card is open at once`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo =
            SettingsRepository(app, PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") })
        runBlocking {
            repo.saveSmartControl(SmartControlSettings(reduceMotion = true))
            repo.editMoments {
                MomentSettings(
                    enabled = true,
                    moments = listOf(HomeMoment("w", MomentKind.WORK), HomeMoment("g", name = "Gym")),
                )
            }
        }
        val deps =
            SettingsDeps(
                settingsRepo = repo,
                appLockManager = mockk(relaxed = true),
                prompter = mockk(relaxed = true),
                backupManager = mockk(relaxed = true),
                usageStatsRepo = mockk(relaxed = true),
                iconPackManager = mockk(relaxed = true),
                jewishCalendar = mockk(relaxed = true),
                updateChecker = mockk(relaxed = true),
                feedbackRepo = mockk(relaxed = true),
                installedAppsRepo = mockk(relaxed = true),
                homeByTime = mockk(relaxed = true),
            )
        composeRule.setContent { SettingsTheme(repo) { SettingsRoot(deps, SettingsPage.MOMENTS) {} } }
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Gym").fetchSemanticsNodes().size == 2 }

        // The second card, under the one that opens; the first "Gym" is the chip.
        fun nextCard() = composeRule.onAllNodesWithText("Gym")[1].getBoundsInRoot().top
        val before = nextCard()
        composeRule.mainClock.autoAdvance = false
        composeRule.onAllNodesWithText(app.getString(R.string.moment_kind_work))[1].performClick()
        // Long enough to draw it, and far too short for the animation.
        val steps =
            (1..8).map {
                composeRule.mainClock.advanceTimeByFrame()
                nextCard()
            }
        val atOnce = steps.last()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.moments_layout)).assertExists()
        assertEquals("$before $steps", nextCard(), atOnce)
        assert(atOnce > before)
    }
}
