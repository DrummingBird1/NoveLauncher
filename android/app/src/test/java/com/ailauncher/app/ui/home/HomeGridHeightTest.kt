package com.ailauncher.app.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.ui.gestures.GridScroll
import com.ailauncher.app.ui.gestures.rememberGridScroll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w384dp-h832dp")
class HomeGridHeightTest {
    @get:Rule val compose = createComposeRule()

    private fun showGrid(
        height: Dp,
        rows: Int,
    ) {
        val item = HomeItem(id = 1, x = 0, y = 0, content = HomeContent.Block(HomeBlock.CLOCK))
        compose.setContent {
            HomeGrid(
                items = listOf(item),
                columns = 5,
                rows = rows,
                scrollState = rememberGridScroll(),
                modifier = Modifier.size(width = 368.dp, height = height),
            ) { Box(Modifier.fillMaxSize().testTag("cell")) }
        }
    }

    @Test fun `ten rows on a tall phone shrink to fit instead of scrolling`() {
        showGrid(height = 620.dp, rows = 10)
        compose.onNodeWithTag("cell").assertHeightIsEqualTo(62.dp)
    }

    @Test fun `a phone on its side still scrolls with full rows`() {
        showGrid(height = 300.dp, rows = 9)
        compose.onNodeWithTag("cell").assertHeightIsEqualTo(80.dp)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-mdpi")
    fun `the empty sides of a wide window scroll the grid too`() {
        lateinit var scroll: GridScroll
        val item = HomeItem(id = 1, x = 0, y = 0, content = HomeContent.Block(HomeBlock.CLOCK))
        compose.setContent {
            scroll = rememberGridScroll()
            HomeGrid(listOf(item), columns = 5, rows = 7, scrollState = scroll, modifier = Modifier.fillMaxSize().testTag("page")) {
                Box(Modifier.fillMaxSize().testTag("cell"))
            }
        }
        // Still 600dp wide, in the middle.
        assertEquals(
            100f,
            compose
                .onNodeWithTag("cell")
                .fetchSemanticsNode()
                .boundsInRoot.left,
        )

        compose.onNodeWithTag("page").performTouchInput { swipe(Offset(40f, 300f), Offset(40f, 100f)) }
        compose.runOnIdle { assertTrue(scroll.state.value > 0) }
    }
}
