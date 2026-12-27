package com.ailauncher.app.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.Landing
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.shownDockZones
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.ui.gestures.rememberGridScroll
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page and the dock together, as PagesWithDock shows them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w400dp-h700dp-mdpi")
class HomeGridsTest {
    @get:Rule val compose = createComposeRule()

    private fun app(name: String) = HomeContent.App(AppRef(name))

    // Item 1 on the page, item 2 in the first dock row.
    private val oneDockRow =
        HomeLayout(columns = 4, rows = 5)
            .add("home", app("a"))!!
            .add(HomeLayout.DOCK, app("b"), at = 0 to 0)!!

    private var layout by mutableStateOf(oneDockRow)
    private var editing by mutableStateOf(false)
    private var appearance by mutableStateOf(AppearanceSettings())
    private val hidesLabel = mutableMapOf<Long, Boolean>()
    private var outlined by mutableStateOf<Long?>(null)
    private val drops = mutableListOf<Pair<Long, Landing>>()
    private lateinit var drag: HomeDrag

    private fun show() =
        compose.setContent {
            val pager = rememberPagerState { 1 }
            drag = rememberHomeDrag(pager, listOf("home"))
            val cell: @Composable (HomeItem, Boolean, Boolean) -> Unit = { item, hideLabel, joinTarget ->
                SideEffect {
                    hidesLabel[item.id] = hideLabel
                    if (joinTarget) outlined = item.id
                }
                Box(Modifier.fillMaxSize().testTag("cell${item.id}")) {
                    EditableCell(
                        editing = editing,
                        item = item,
                        drag = drag,
                        columns = layout.columns,
                        rows = layout.rows,
                        onRemove = {},
                        onResize = { _, _, _ -> },
                        label = "",
                        onNudge = { _, _ -> },
                    ) {}
                }
            }
            val dockRows = openDockRows(layout, editing)
            Column(Modifier.fillMaxSize()) {
                HomeGrids(
                    layout = layout,
                    pageId = "home",
                    appearance = appearance,
                    editing = editing,
                    drag = drag,
                    scrollState = rememberGridScroll(),
                    onDrop = { id, to, onStored ->
                        drops += id to to
                        onStored()
                    },
                    modifier = Modifier.weight(1f),
                    cell = cell,
                )
                HomeDock(
                    layout = layout,
                    dock = rememberDockPages(layout.shownDockZones(editing)),
                    rows = dockRows,
                    appearance = appearance,
                    editing = editing,
                    drag = drag,
                    pager = pager,
                    grids = listOf(true),
                    modifier = Modifier.height(80.dp * dockRows),
                    cell = cell,
                )
            }
        }

    private fun boundsOf(id: Long) = compose.onNodeWithTag("cell$id").fetchSemanticsNode().boundsInRoot

    /** Holds item 1 with its corner exactly on the corner of [target]. */
    private fun holdOver(target: Long) {
        val to = boundsOf(target).topLeft
        val from = boundsOf(1).center
        compose.onRoot().performTouchInput {
            down(from)
            moveBy(Offset(0f, 60f))
            moveBy(Offset(0f, 60f))
        }
        compose.waitForIdle()
        val rest = compose.runOnIdle { to - drag.topLeft }
        compose.onRoot().performTouchInput { moveBy(rest) }
        compose.waitForIdle()
    }

    @Test fun `each switch hides the names of its own place`() {
        show()
        compose.runOnIdle { assertEquals(mapOf(1L to false, 2L to false), hidesLabel) }
        appearance = AppearanceSettings(hideHomeLabels = true)
        compose.runOnIdle { assertEquals(mapOf(1L to true, 2L to false), hidesLabel) }
        appearance = AppearanceSettings(hideDockLabels = true)
        compose.runOnIdle { assertEquals(mapOf(1L to false, 2L to true), hidesLabel) }
    }

    @Test fun `a widget over the middle of another is outlined and says where it was dropped`() {
        layout =
            HomeLayout(columns = 4, rows = 5)
                .add("home", HomeContent.Widget(1, "a/.W"), 2, 1, at = 0 to 0)!!
                .add("home", HomeContent.Widget(2, "b/.W"), 4, 2, at = 0 to 3)!!
        editing = true
        show()
        holdOver(2)
        compose.runOnIdle { assertEquals(2L, outlined) }
        compose.onRoot().performTouchInput { up() }
        compose.runOnIdle { assertEquals(listOf(1L to Landing("home", 0, 3, squarely = true)), drops) }
    }

    @Test fun `an icon in the second dock row is outlined and takes the drop`() {
        show()
        compose.waitForIdle()
        // Edit mode opens the second row only now, after the page was first shown with one.
        editing = true
        layout = oneDockRow.add(HomeLayout.DOCK, app("c"), at = 2 to 1)!!
        compose.waitForIdle()

        holdOver(3)
        compose.runOnIdle { assertEquals(3L, outlined) }
        compose.onRoot().performTouchInput { up() }
        compose.runOnIdle { assertEquals(listOf(1L to Landing(HomeLayout.DOCK, 2, 1, squarely = true)), drops) }
    }
}
