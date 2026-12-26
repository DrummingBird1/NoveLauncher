package com.ailauncher.app.ui.home.templates

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.IconCache
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.KeptHome
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.appsOnHome
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.WidgetSlot
import com.ailauncher.app.domain.repository.SettingsRepository
import com.ailauncher.app.domain.usecases.GetRankedAppsUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h800dp")
class HomeTemplatesUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val settings = mockk<SettingsRepository>(relaxed = true)
    private var completed = 0

    private val apps =
        AppCategory.entries.flatMap { category ->
            (1..4).map { i ->
                val name = "${category.name.lowercase()}.$i"
                RankedApp(AppInfo(name, name, null, category, false, 0, 0, "A"), 0f, 0, 0, 0, category)
            }
        }

    private val mine = HomeLayout(columns = 5, rows = 6).add("home", HomeContent.App(AppRef("mine")))!!

    private fun viewModel(
        layout: HomeLayout? = null,
        widgets: List<WidgetSlot> = emptyList(),
        kept: List<KeptHome> = emptyList(),
    ): HomeTemplatesViewModel {
        every { settings.homeLayoutFlow } returns flowOf(layout)
        every { settings.widgetsFlow } returns flowOf(widgets)
        every { settings.keptHomesFlow } returns flowOf(kept)
        every { settings.appearanceFlow } returns flowOf(AppearanceSettings())
        every { settings.hiddenAppsFlow } returns flowOf(HiddenAppsSettings(hiddenPackages = setOf("social.1")))
        every { settings.securityFlow } returns flowOf(SecuritySettings(lockedAppPackages = setOf("social.2")))
        val ranked = mockk<GetRankedAppsUseCase>()
        coEvery { ranked.execute() } returns GetRankedAppsUseCase.Result(apps, emptyList(), true)
        return HomeTemplatesViewModel(context, settings, ranked, IconCache(context))
    }

    private fun text(
        @StringRes id: Int,
    ) = rule.activity.getString(id)

    private fun firstRun(viewModel: HomeTemplatesViewModel) {
        rule.setContent { FirstRun(onComplete = { completed++ }, viewModel = viewModel) }
        rule.waitForIdle()
    }

    private fun next(times: Int) =
        repeat(times) {
            rule.onNodeWithTag("onboarding_next").performClick()
            rule.waitForIdle()
        }

    private fun waitForPreview(
        @StringRes template: Int,
    ) = rule.waitUntil(5_000) {
        runCatching {
            rule.onNodeWithContentDescription(rule.activity.getString(R.string.template_preview, text(template))).fetchSemanticsNode()
        }.isSuccess
    }

    @Test fun `a chosen home is saved before the first run ends`() {
        val saved = slot<HomeLayout>()
        coEvery { settings.saveHomeLayout(capture(saved)) } answers { assertEquals(0, completed) }
        firstRun(viewModel())
        next(3)
        waitForPreview(R.string.template_standard)
        rule.onNodeWithTag("template_STANDARD").assertIsSelected()
        rule.onNodeWithTag("template_EVERYTHING").performScrollTo().performClick()
        waitForPreview(R.string.template_everything)
        next(3)
        rule.onNodeWithTag("onboarding_finish").performClick()
        rule.waitForIdle()

        assertEquals(1, completed)
        val home = saved.captured
        assertTrue(home.items("home").any { (it.content as? HomeContent.Block)?.block == HomeBlock.WEATHER })
        assertFalse(home.appsOnHome().any { it.packageName == "social.1" || it.packageName == "social.2" })
    }

    @Test fun `the standard home leaves the launcher to build its own`() {
        firstRun(viewModel())
        next(6)
        rule.onNodeWithTag("onboarding_finish").performClick()
        rule.waitForIdle()
        assertEquals(1, completed)
        coVerify(exactly = 0) { settings.saveHomeLayout(any()) }
    }

    @Test fun `skipping before a choice saves nothing`() {
        firstRun(viewModel())
        next(3)
        rule.onNodeWithText(text(R.string.action_skip)).performClick()
        rule.waitForIdle()
        assertEquals(1, completed)
        coVerify(exactly = 0) { settings.saveHomeLayout(any()) }
    }

    @Test fun `skipping the rest keeps the home that was chosen`() {
        val saved = slot<HomeLayout>()
        coEvery { settings.saveHomeLayout(capture(saved)) } returns Unit
        firstRun(viewModel())
        next(3)
        rule.onNodeWithTag("template_WORK").performScrollTo().performClick()
        next(1)
        rule.onNodeWithText(text(R.string.action_skip)).performClick()
        rule.waitUntil(5_000) { completed == 1 }
        assertTrue(saved.captured.items("home").any { (it.content as? HomeContent.Block)?.block == HomeBlock.AGENDA })
    }

    @Test fun `the choice outlives the process, like the step`() {
        val saved = slot<HomeLayout>()
        coEvery { settings.saveHomeLayout(capture(saved)) } returns Unit
        val restoration = StateRestorationTester(rule)
        // A new process has a new view model, whose apps are still to be loaded.
        restoration.setContent { FirstRun(onComplete = { completed++ }, viewModel = remember { viewModel() }) }
        rule.waitForIdle()
        next(3)
        rule.onNodeWithTag("template_WORK").performScrollTo().performClick()
        next(3)
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag("onboarding_finish").performClick()
        rule.waitUntil(5_000) { completed == 1 }
        assertTrue(saved.captured.items("home").any { (it.content as? HomeContent.Block)?.block == HomeBlock.AGENDA })
    }

    @Test fun `someone who has a screen, or widgets from before, is not offered another`() {
        firstRun(viewModel(layout = mine))
        next(5)
        rule.onNodeWithTag("onboarding_finish").assertExists()
    }

    @Test fun `widgets from an older version count as a screen`() {
        firstRun(viewModel(widgets = listOf(WidgetSlot(1))))
        next(5)
        rule.onNodeWithTag("onboarding_finish").assertExists()
    }

    @Test fun `in the settings nothing is replaced without a yes`() {
        val change = slot<(HomeLayout) -> HomeLayout>()
        coEvery { settings.replaceHomeLayout(capture(change)) } returns Unit
        val viewModel = viewModel(layout = mine)
        rule.setContent { HomeTemplatesSection(layoutLocked = false, viewModel = viewModel) }
        waitForPreview(R.string.template_calm)

        rule.onNodeWithTag("template_apply").performScrollTo().performClick()
        rule.onNodeWithText(text(R.string.action_cancel)).performClick()
        rule.waitForIdle()
        coVerify(exactly = 0) { settings.replaceHomeLayout(any()) }

        rule.onNodeWithTag("template_WORK").performScrollTo().performClick()
        waitForPreview(R.string.template_work)
        rule.onNodeWithTag("template_apply").performScrollTo().performClick()
        rule.onNodeWithText(text(R.string.templates_replace)).performClick()
        rule.waitForIdle()
        val result = change.captured(mine)
        assertTrue(result.items("home").any { (it.content as? HomeContent.Block)?.block == HomeBlock.AGENDA })
        assertFalse(result.appsOnHome().any { it.packageName == "mine" })
    }

    @Test fun `a previous screen can be brought back`() {
        val change = slot<(HomeLayout) -> HomeLayout>()
        coEvery { settings.replaceHomeLayout(capture(change)) } returns Unit
        val viewModel = viewModel(layout = HomeLayout(), kept = listOf(KeptHome(1_000, mine)))
        rule.setContent { HomeTemplatesSection(layoutLocked = false, viewModel = viewModel) }
        waitForPreview(R.string.template_calm)
        rule.onNodeWithText(text(R.string.templates_restore)).performScrollTo().performClick()
        rule.onNodeWithText(text(R.string.templates_replace)).performClick()
        rule.waitForIdle()
        assertEquals(mine, change.captured(HomeLayout()))
    }

    @Test fun `a locked layout stays`() {
        val viewModel = viewModel(layout = mine, kept = listOf(KeptHome(1_000, mine)))
        rule.setContent { HomeTemplatesSection(layoutLocked = true, viewModel = viewModel) }
        waitForPreview(R.string.template_calm)
        rule.onNodeWithTag("template_apply").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithText(text(R.string.templates_restore)).performScrollTo().assertIsNotEnabled()
    }
}
