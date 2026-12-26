package com.ailauncher.app.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.IconShape
import com.ailauncher.app.domain.models.LauncherFont
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.ui.screens.HomeAppItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class)
class HomeLabelsTest {
    @get:Rule val compose = createComposeRule()

    private val maps =
        RankedApp(AppInfo("maps", "Maps", null, AppCategory.UTILITIES, false, 0, 0), 0f, 0, 0, 0, AppCategory.UTILITIES)

    private fun assertOnlySpoken(
        name: String,
        content: @Composable () -> Unit,
    ) {
        compose.setContent(content)
        compose.onAllNodesWithText(name).assertCountEquals(0)
        compose.onNodeWithContentDescription(name).assertExists()
    }

    @Test fun `an app without its label still says its name`() =
        assertOnlySpoken("Maps") {
            HomeAppItem(
                rankedApp = maps,
                iconSizeDp = 56,
                fontSizeSp = 12,
                iconShape = IconShape.CIRCLE,
                font = LauncherFont.SYSTEM_DEFAULT,
                onClick = {},
                showLabel = false,
            )
        }

    @Test fun `a folder without its label still says its name`() =
        assertOnlySpoken("Travel") {
            FolderTile("Travel", emptyList(), 56.dp, 12, LauncherFont.SYSTEM_DEFAULT, onClick = {}, showLabel = false)
        }

    @Test fun `labels are shown until they are switched off`() {
        val settings = AppearanceSettings()
        assertFalse(settings.hideHomeLabels || settings.hideDockLabels || settings.hideFolderLabels)
    }

    @Test fun `an icon takes the room its label leaves`() {
        fun size(
            height: Dp,
            hideLabel: Boolean,
        ) = homeIconSize(cellWidth = 90.dp, cellHeight = height, chosen = 56.dp, label = 15.dp, hideLabel = hideLabel)

        // Room to spare: as big as chosen, and by the label's height more without one.
        assertEquals(56.dp, size(100.dp, hideLabel = false))
        assertEquals(71.dp, size(100.dp, hideLabel = true))
        // A short cell: what is left beside the padding.
        assertEquals(29.dp, size(52.dp, hideLabel = false))
        assertEquals(44.dp, size(52.dp, hideLabel = true))
        // Never wider than the cell.
        assertEquals(48.dp, homeIconSize(60.dp, 100.dp, 56.dp, 15.dp, hideLabel = true))
    }

    @Test fun `a suggestion is sized for its own cell, not for the whole block`() {
        val widths = mutableListOf<Dp>()
        compose.setContent {
            Column {
                SuggestionRows(
                    listOf(maps, maps, maps),
                    columns = 8,
                    width = 320.dp,
                ) { _, width -> widths += width }
            }
        }
        compose.runOnIdle { assertEquals(List(3) { 40.dp }, widths) }
    }
}
