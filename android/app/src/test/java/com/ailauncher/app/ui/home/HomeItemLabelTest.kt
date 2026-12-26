package com.ailauncher.app.ui.home

import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.addToStack
import com.ailauncher.app.domain.home.shownDockZones
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.ui.gestures.rememberGridScroll
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/** What a screen reader is told about the home screen while it is arranged. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "w400dp-h700dp-mdpi")
class HomeItemLabelTest {
    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun bindWidget(
        id: Int,
        packageName: String,
        name: String,
    ) {
        val activity =
            ActivityInfo().apply {
                applicationInfo = ApplicationInfo()
                nonLocalizedLabel = name
            }
        val info = AppWidgetProviderInfo().apply { provider = ComponentName(packageName, "$packageName.W") }
        ReflectionHelpers.setField(info, "providerInfo", activity)
        shadowOf(AppWidgetManager.getInstance(context)).addBoundWidget(id, info)
    }

    private fun spoken(hidden: HiddenAppsSettings): String {
        bindWidget(5, "bank", "Bank balance")
        bindWidget(6, "maps", "Maps traffic")
        val layout =
            HomeLayout()
                .add("home", HomeContent.App(AppRef("bank")))!!
                .add("home", HomeContent.Widget(5, "bank/bank.W"), 2, 2)!!
                // Restored on another phone: the system knows no such widget.
                .add("home", HomeContent.Widget(9, "bank/bank.W"), 2, 2)!!
                .add("home", HomeContent.Shortcut("bank", "s", "Bank transfer"))!!
                .add(HomeLayout.DOCK, HomeContent.Shortcut("bank", "s", "Bank transfer"))!!
                .add("home", HomeContent.Widget(6, "maps/maps.W"), 2, 2)!!
                .let { it.addToStack(it.nextId - 1, HomeContent.Widget(5, "bank/bank.W"))!! }
        compose.setContent {
            val pager = rememberPagerState { 1 }
            val drag = rememberHomeDrag(pager, listOf("home"))
            val cell: @Composable (HomeItem, Boolean, Boolean) -> Unit = { item, _, _ ->
                EditableCell(
                    editing = true,
                    item = item,
                    drag = drag,
                    columns = layout.columns,
                    rows = layout.rows,
                    onRemove = {},
                    onResize = { _, _, _ -> },
                    label = homeItemLabel(item, HomeApps(emptyList(), emptySet()), hidden),
                    onNudge = { _, _ -> },
                    onPreviousPage = {},
                    onNextPage = {},
                ) { if (isOfHiddenApp(item.content, hidden)) MissingItem() else Text("shown") }
            }
            Column(Modifier.fillMaxSize()) {
                HomeGrids(
                    layout = layout,
                    pageId = "home",
                    appearance = AppearanceSettings(),
                    editing = true,
                    drag = drag,
                    scrollState = rememberGridScroll(),
                    onDrop = { _, _, _ -> },
                    modifier = Modifier.weight(1f),
                    cell = cell,
                )
                HomeDock(
                    layout,
                    rememberDockPages(layout.shownDockZones(true)),
                    2,
                    AppearanceSettings(),
                    true,
                    drag,
                    pager,
                    listOf(true),
                    Modifier.height(160.dp),
                    cell = cell,
                )
            }
        }

        fun textOf(node: SemanticsNode): String =
            node.config.joinToString { "${it.key.name}=${it.value}" } + node.children.joinToString { textOf(it) }
        return textOf(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode())
    }

    private fun assertNothingOfTheBank(hidden: HiddenAppsSettings) {
        val spoken = spoken(hidden)
        assertFalse(spoken, spoken.contains("bank", ignoreCase = true))
        val stack = context.getString(R.string.stack_label, "Maps traffic, " + context.getString(R.string.home_item_hidden))
        assertTrue(spoken, spoken.contains(context.getString(R.string.action_remove_item, stack)))
        assertTrue("the actions are in what was checked", spoken.contains(context.getString(R.string.action_next_page)))
    }

    @Test fun `nothing says the name of a hidden app's widget or shortcut`() =
        assertNothingOfTheBank(HiddenAppsSettings(hiddenPackages = setOf("bank")))

    @Test fun `nor of one in the Personal Zone`() = assertNothingOfTheBank(HiddenAppsSettings(privateFolderPackages = setOf("bank")))

    @Test fun `the names of the others are said`() {
        val spoken = spoken(HiddenAppsSettings())
        assertTrue(spoken, spoken.contains("Bank balance") && spoken.contains("Bank transfer"))
    }
}
