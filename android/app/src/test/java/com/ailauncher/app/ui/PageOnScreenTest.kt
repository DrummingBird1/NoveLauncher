package com.ailauncher.app.ui

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class PageOnScreenTest {
    @get:Rule val rule = createComposeRule()

    private val pager = PagerState { 4 }
    private val composed = mutableSetOf<Int>()
    private val onScreen = mutableMapOf<Int, Boolean>()
    private val running = mutableSetOf<Int>()

    /** Runs for as long as someone collects it, like a block's source. */
    private fun source(page: Int): Flow<Unit> =
        flow {
            running += page
            try {
                awaitCancellation()
            } finally {
                running -= page
            }
        }

    private val sources = List(4, ::source)

    private fun show() {
        rule.setContent {
            // The neighbours are always composed here, as they are on a phone after a swipe.
            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
                PageOnScreen(pager, page) {
                    sources[page].collectAsStateWithLifecycle(Unit)
                    val shows = isPageOnScreen()
                    SideEffect {
                        composed += page
                        onScreen[page] = shows
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun scrollTo(
        page: Int,
        offset: Float = 0f,
    ) {
        rule.runOnUiThread { runBlocking { pager.scrollToPage(page, offset) } }
        rule.waitForIdle()
    }

    private fun shown() = onScreen.filterValues { it }.keys

    @Test fun `a page that is only kept ready does not run`() {
        show()
        assertEquals(setOf(0, 1), composed)
        assertEquals(setOf(0), running)

        scrollTo(1)
        assertEquals(setOf(0, 1, 2), composed)
        assertEquals(setOf(1), running)
        assertEquals(setOf(1), shown())
    }

    @Test fun `both pages run while a swipe shows both`() {
        show()
        scrollTo(1, offset = 0.3f)
        assertEquals(setOf(1, 2), running)
        assertEquals(setOf(1, 2), shown())
    }
}
