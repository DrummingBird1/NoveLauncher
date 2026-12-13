package com.ailauncher.app.domain.home

import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.WidgetSlot
import com.ailauncher.app.domain.models.dockPackages

/*
 * One-time build of a HomeLayout from the pre-11 settings (and for a fresh install, where
 * there is nothing to carry over): clock and search bar on top, then the existing widgets at full width,
 * then "Recommended now" if there is room; the dock keeps its apps. The old settings keys
 * are left untouched.
 */

private const val CLOCK_ROWS = 2
private const val SUGGESTION_ROWS = 2

/** Pages the migration had to create because the widgets didn't fit on the first one. */
data class MigratedHome(
    val layout: HomeLayout,
    val overflowPageIds: List<String>,
)

/**
 * @param columns grid width, [rows] grid height, both already chosen for this screen.
 * @param present package names that can be shown (installed, personal profile, not hidden).
 * @param providers widget id → flattened provider ComponentName, where known.
 */
fun migrateHome(
    pages: PagesSettings,
    widgets: List<WidgetSlot>,
    columns: Int,
    rows: Int,
    present: Set<String>,
    providers: Map<Int, String> = emptyMap(),
): MigratedHome {
    val home = LauncherPage.HOME.id
    var layout =
        HomeLayout(
            columns = columns.coerceIn(HomeLayout.MIN_COLUMNS, HomeLayout.MAX_COLUMNS),
            rows = rows.coerceIn(HomeLayout.MIN_ROWS, HomeLayout.MAX_ROWS),
        )
    layout = layout.add(home, HomeContent.Block(HomeBlock.CLOCK), layout.columns, CLOCK_ROWS) ?: layout
    // The way into search and the home menu, on every screen that has been set up.
    layout = layout.add(home, HomeContent.Block(HomeBlock.SEARCH), layout.columns, 1) ?: layout

    val overflow = mutableListOf<String>()
    var page = home
    widgets
        .filter { it.pageId == home }
        .sortedBy { it.positionIndex }
        .forEach { slot ->
            val content = HomeContent.Widget(slot.widgetId, providers[slot.widgetId].orEmpty())
            val height = slot.spanY.coerceIn(1, layout.rows)
            layout = layout.add(page, content, layout.columns, height)
                ?: run {
                    page = "$home-${overflow.size + 2}"
                    overflow += page
                    // An empty page always has room for one item no taller than the grid.
                    requireNotNull(layout.add(page, content, layout.columns, height))
                }
        }

    val suggestions = HomeContent.Block(HomeBlock.SUGGESTIONS)
    layout = (SUGGESTION_ROWS downTo 1).firstNotNullOfOrNull { layout.add(home, suggestions, layout.columns, it) } ?: layout

    pages.dockPackages(present).forEach { packageName ->
        layout = layout.add(HomeLayout.DOCK, HomeContent.App(AppRef(packageName))) ?: layout
    }
    return MigratedHome(layout, overflow)
}
