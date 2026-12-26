package com.ailauncher.app.ui.home

import android.app.Application
import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.dockZone
import com.ailauncher.app.domain.home.remove
import com.ailauncher.app.domain.home.shownDockZones
import com.ailauncher.app.domain.models.AppearanceSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The dock over a pager of a list, two grid pages and a list. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w400dp-h700dp-mdpi")
class HomeDockTest {
    @get:Rule val rule = createComposeRule()

    private var layout by mutableStateOf(
        HomeLayout(columns = 4, rows = 5).add(HomeLayout.DOCK, HomeContent.App(AppRef("a")), at = 0 to 0)!!,
    )
    private lateinit var dockPager: PagerState
    private val pager = PagerState(currentPage = 1) { 4 }
    private var made = 0
    private var taps = 0
    private val lifecycles = mutableMapOf<Long, Lifecycle>()
    private val lifecycle get() = lifecycles.getValue(1)

    private fun show(direction: LayoutDirection = LayoutDirection.Ltr) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Box(Modifier.fillMaxSize().testTag("launcher")) {
                    HorizontalPager(pager, Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize()) }
                    HomeDock(
                        layout = layout,
                        dock = rememberDockPages(layout.shownDockZones(false)).also { dockPager = it.pager },
                        rows = 1,
                        appearance = AppearanceSettings(),
                        editing = false,
                        drag = rememberHomeDrag(pager, listOf("apps", "home", "second", "news")),
                        pager = pager,
                        grids = listOf(false, true, true, false),
                        modifier = Modifier.align(Alignment.BottomCenter).height(80.dp),
                    ) { item, _, _ ->
                        val owner = LocalLifecycleOwner.current
                        SideEffect { lifecycles[item.id] = owner.lifecycle }
                        Box(Modifier.fillMaxSize().testTag(if (item.id == 1L) "icon" else "icon${item.id}").clickable { taps++ }) {
                            AndroidView(factory = { View(it).also { made++ } })
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun dock(block: TouchInjectionScope.() -> Unit) {
        rule.onNodeWithTag("home_dock").performTouchInput(block)
        rule.waitForIdle()
    }

    private fun goTo(page: Int) {
        rule.runOnIdle { runBlocking { pager.scrollToPage(page) } }
        rule.waitForIdle()
    }

    @Test fun `the dock stands still over the grid pages, rests behind a list and is never built again`() {
        show()
        val place = rule.onNodeWithTag("icon").fetchSemanticsNode().boundsInRoot
        goTo(2)
        assertEquals(place, rule.onNodeWithTag("icon").fetchSemanticsNode().boundsInRoot)
        assertEquals(Lifecycle.State.RESUMED, lifecycle.currentState)
        goTo(3)
        rule.onNodeWithTag("icon").assertIsNotDisplayed()
        rule.onNodeWithTag("launcher").performTouchInput { click(place.center) }
        assertEquals("the list gets the touch", 0, taps)
        assertEquals(Lifecycle.State.CREATED, lifecycle.currentState)
        goTo(1)
        rule.onNodeWithTag("icon").assertIsDisplayed()
        assertEquals(Lifecycle.State.RESUMED, lifecycle.currentState)
        assertEquals(1, made)
    }

    @Test fun `a swipe sideways on the dock turns the page and taps nothing`() {
        show()
        dock { swipe(center, center - Offset(150f, 0f), 100) }
        assertEquals(2, pager.settledPage)
        dock { swipe(center, center + Offset(150f, 0f), 100) }
        assertEquals(1, pager.settledPage)
        assertEquals(0, taps)
        rule.onNodeWithTag("icon").performTouchInput { click() }
        assertEquals(1, taps)
    }

    @Test fun `with a second page a swipe sideways turns the dock, and what was there keeps its view`() {
        show()
        layout = layout.add(dockZone(1), HomeContent.App(AppRef("b")))!!
        rule.waitForIdle()
        assertEquals("one more, and the first not again", 2, made)
        assertEquals(Lifecycle.State.CREATED, lifecycles.getValue(2).currentState)
        dock { swipe(center, center - Offset(150f, 0f), 100) }
        assertEquals(1, dockPager.settledPage)
        assertEquals(Lifecycle.State.RESUMED, lifecycles.getValue(2).currentState)
        assertEquals(Lifecycle.State.CREATED, lifecycle.currentState)
        dock { swipe(center, center - Offset(150f, 0f), 100) }
        assertEquals("the last page is the end", 1, dockPager.settledPage)
        assertEquals("the launcher's page stays", 1, pager.settledPage)
        rule.onNodeWithTag("home_dock").performTouchInput {
            down(center + Offset(130f, 0f))
            repeat(10) { moveBy(Offset(-25f, 0f)) }
        }
        rule.waitForIdle()
        assertEquals("not even while the finger is down", 0f, pager.currentPageOffsetFraction, 0.001f)
        dock { up() }
        layout = layout.remove(2)!!
        rule.waitForIdle()
        dock { swipe(center, center - Offset(150f, 0f), 100) }
        assertEquals("one page again", 2, pager.settledPage)
        assertEquals(2, made)
    }

    @Test fun `from right to left it turns the other way`() {
        show(LayoutDirection.Rtl)
        dock { swipe(center, center + Offset(150f, 0f), 100) }
        assertEquals(2, pager.settledPage)
    }

    @Test fun `a slow drag ends on the nearer page and not between two`() {
        show()
        dock { swipe(center, center - Offset(80f, 0f), 2_000) }
        assertEquals(1, pager.settledPage)
        assertEquals(0f, pager.currentPageOffsetFraction, 0.001f)
        dock { swipe(center + Offset(130f, 0f), center - Offset(130f, 0f), 2_000) }
        assertEquals(2, pager.settledPage)
        assertEquals(0f, pager.currentPageOffsetFraction, 0.001f)
    }

    @Test fun `next to a list the dock leaves with its page`() {
        show()
        rule.runOnIdle { runBlocking { pager.scrollToPage(2, 0.25f) } }
        rule.waitForIdle()
        assertEquals(
            -100f,
            rule
                .onNodeWithTag("home_dock")
                .fetchSemanticsNode()
                .positionInRoot.x,
            1f,
        )
    }
}
