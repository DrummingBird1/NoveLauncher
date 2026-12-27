package com.ailauncher.app.ui.screens

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.data.IconCache
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.drawer.DrawerSettings
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.domain.moments.MomentSettings
import com.ailauncher.app.ui.HomeRequest
import com.ailauncher.app.ui.LauncherActivity
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.LocalAppLauncher
import com.ailauncher.app.ui.LocalIconCache
import com.ailauncher.app.ui.apps.EditAppViewModel
import com.ailauncher.app.ui.cover
import com.ailauncher.app.ui.gestures.GesturesViewModel
import com.ailauncher.app.ui.gestures.fakeGesturesViewModel
import com.ailauncher.app.ui.home.HomeOverlays
import com.ailauncher.app.ui.home.ShownLayout
import com.ailauncher.app.ui.home.StackFronts
import com.ailauncher.app.ui.home.rememberHomeDrag
import com.ailauncher.app.ui.home.rememberHomeUi
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.lang.reflect.Proxy

/** A new name takes a while, and choosing a picture leaves the launcher: it may lock or be closed on the way. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class LongPressedAppTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val apps = listOf("Mail", "Maps").map { AppInfo(it, it, null, AppCategory.UTILITIES, false, 0, "$it.Main") }
    private val ranked = apps.map { RankedApp(it, 0f, 0, 0, 0, it.category) }
    private val appState = MutableStateFlow(LauncherViewModel.AppListState(isLoading = false, rankedApps = ranked))
    private val viewModel =
        mockk<LauncherViewModel>(relaxed = true) {
            every { appState } returns this@LongPressedAppTest.appState
            every { viewMode } returns MutableStateFlow(LauncherViewModel.ViewMode.GRID)
            every { appearance } returns MutableStateFlow(AppearanceSettings())
            every { debouncedSearchQuery } returns MutableStateFlow("")
            every { smartControl } returns MutableStateFlow(SmartControlSettings())
            every { security } returns MutableStateFlow(SecuritySettings())
            every { homeLayout } returns MutableStateFlow(HomeLayout().add("home", HomeContent.App(AppRef("Mail", "Mail.Main")))!!)
            every { shownLayout } returns
                MutableStateFlow(ShownLayout(HomeLayout().add("home", HomeContent.App(AppRef("Mail", "Mail.Main")))!!))
            every { hiddenApps } returns MutableStateFlow(HiddenAppsSettings())
            every { shabbatModeActive } returns MutableStateFlow(false)
            every { jewishDay } returns MutableStateFlow(null)
            every { homeLayouts } returns MutableStateFlow(null)
            every { moment } returns MutableStateFlow(null)
            every { moments } returns MutableStateFlow(MomentSettings())
            every { stackFronts } returns StackFronts()
            every { update } returns MutableStateFlow(null)
            every { currentPage } returns MutableStateFlow(LauncherPage.HOME)
            every { pagesSettings } returns MutableStateFlow(PagesSettings())
            every { homeEditing } returns MutableStateFlow(false)
            every { canUndoHomeEdit } returns MutableStateFlow(false)
            every { drawer } returns MutableStateFlow(DrawerSettings())
            every { profileSerials() } returns emptySet()
            every { dockItemFor(any(), any()) } returns null
            every { filteredApps() } answers { this@LongPressedAppTest.appState.value.rankedApps }
        }
    private val editor = mockk<EditAppViewModel>(relaxed = true) { coEvery { preview(any(), any()) } returns null }

    // hiltViewModel() looks here before it makes a new one.
    private val owner =
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }.also {
            val factory =
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T =
                        (if (modelClass == GesturesViewModel::class.java) fakeGesturesViewModel() else editor) as T
                }
            ViewModelProvider(it, factory)[EditAppViewModel::class.java]
            ViewModelProvider(it, factory)[GesturesViewModel::class.java]
        }

    /** What was saved comes back before the list of apps does. */
    private var appsAfterRestart = emptyList<RankedApp>()

    /** Home was pressed at some point before; that must not close what comes back. */
    private val homePress = mutableStateOf<HomeRequest?>(HomeRequest(animate = false))
    private val activityOfLauncher = mockk<LauncherActivity> { every { homeRequest } returns homePress }

    private fun text(id: Int) = composeRule.onNodeWithText(context.getString(id))

    private fun show(page: @Composable () -> Unit = { AppsScreen(viewModel, gridColumns = 4) }): StateRestorationTester {
        val launcher = mockk<AppLauncher>(relaxed = true) { every { shortcutsFor(any(), any()) } returns emptyList() }
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            val activity = LocalContext.current
            DisposableEffect(Unit) { onDispose { appState.value = appState.value.copy(rankedApps = appsAfterRestart) } }
            CompositionLocalProvider(
                LocalContext provides
                    remember {
                        val inLauncher =
                            object : ContextWrapper(activity) {
                                override fun getBaseContext(): Context = activityOfLauncher
                            }
                        ActivityWithHilt(inLauncher)
                    },
                LocalAppLauncher provides launcher,
                LocalIconCache provides IconCache(context),
                LocalViewModelStoreOwner provides owner,
            ) { page() }
        }
        return restoration
    }

    private fun startRenaming(app: String) {
        composeRule.onNodeWithText(app).performTouchInput { longClick() }
        text(R.string.app_look_title).performClick()
    }

    @Test fun `a name that is being typed comes back, once the list of apps is there again`() {
        val restoration = show()
        startRenaming("Mail")
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("Post")

        restoration.emulateSavedInstanceStateRestore()
        text(R.string.app_look_save).assertDoesNotExist()
        appState.value = appState.value.copy(rankedApps = ranked)
        text(R.string.app_look_save).performClick()

        verify { editor.save(apps[0], match { it.name == "Post" && it.app.packageName == "Mail" }) }
    }

    @Test fun `what was typed for an app that is gone does not turn up at the next one`() {
        val restoration = show()
        startRenaming("Mail")
        composeRule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement("Post")

        appsAfterRestart = ranked.drop(1)
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("Maps").performTouchInput { longClick() }

        text(R.string.action_app_info).assertExists()
        composeRule.onNodeWithText("Post").assertDoesNotExist()
    }

    @Test fun `on the home page too the menu comes back, and only a new press on Home closes it`() {
        appsAfterRestart = ranked
        val restoration = show { HomeOnItsOwn() }
        composeRule.onNodeWithText("Mail").performTouchInput { longClick() }
        text(R.string.action_app_info).assertExists()

        restoration.emulateSavedInstanceStateRestore()
        text(R.string.action_app_info).assertExists()

        homePress.value = HomeRequest(animate = true)
        text(R.string.action_app_info).assertDoesNotExist()
    }

    @Test fun `on a phone held sideways the home page is beside the camera, not under it`() {
        show { HomeOnItsOwn() }
        val left = {
            composeRule
                .onNodeWithText("Mail")
                .fetchSemanticsNode()
                .boundsInRoot.center.x
        }
        val before = left()
        composeRule.cover(Insets.of(100, 0, 0, 0), WindowInsetsCompat.Type.displayCutout())
        // The five columns got narrower too.
        assertEquals(before + 100 - 10, left(), 2f)
    }

    /** The home page with what opens over it, as the launcher puts them together. */
    @Composable
    private fun HomeOnItsOwn() {
        val drag = rememberHomeDrag(rememberPagerState { 1 }, listOf("home"))
        val ui = rememberHomeUi(viewModel, drag, {}, {})
        HomeScreen(ui, "home", 0.dp)
        HomeOverlays(ui)
    }
}

/** hiltViewModel() wants an activity made by Hilt, even for a view model that is already there. */
private class ActivityWithHilt(
    base: Context,
) : ComponentActivity(),
    GeneratedComponentManager<Any> {
    init {
        attachBaseContext(base)
    }

    override fun generatedComponent(): Any {
        val asked = Class.forName("dagger.hilt.android.internal.lifecycle.HiltViewModelFactory\$ActivityCreatorEntryPoint")
        return Proxy.newProxyInstance(asked.classLoader, arrayOf(asked, GeneratedComponent::class.java)) { _, method, _ ->
            if (method.returnType == Map::class.java) emptyMap<Class<*>, Boolean>() else null
        }
    }
}
