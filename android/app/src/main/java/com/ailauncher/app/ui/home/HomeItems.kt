package com.ailauncher.app.ui.home

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.entries
import com.ailauncher.app.domain.home.isStackable
import com.ailauncher.app.domain.home.stackKey
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.gestures.gestureIcon
import com.ailauncher.app.ui.home.blocks.LiveBlock
import com.ailauncher.app.ui.launchApp
import com.ailauncher.app.ui.screens.ClockHeader
import com.ailauncher.app.ui.screens.HomeAppItem
import com.ailauncher.app.ui.screens.JewishCalendarLines
import com.ailauncher.app.ui.widgets.WidgetOption
import com.ailauncher.app.ui.widgets.WidgetTarget
import com.ailauncher.app.ui.widgets.waitingWidget

private val SUGGESTIONS_TITLE_HEIGHT = 24.dp

/** A suggestion row shorter than this shrinks icons too far, so the block shows fewer rows instead. */
private val MIN_SUGGESTION_ROW = 72.dp

/** The icon of an app on the home screen: tap opens it, a long press its menu. */
@Composable
internal fun HomeIcon(
    ui: HomeUi,
    look: HomeLook,
    app: RankedApp,
    size: Dp,
    hideLabel: Boolean,
    fromSuggestions: Boolean = false,
    onLaunch: () -> Unit = {},
) {
    val context = LocalContext.current
    HomeAppItem(
        rankedApp = app,
        iconSizeDp = size.value.toInt(),
        fontSizeSp = look.appearance.fontSizeSp,
        iconShape = look.appearance.iconShape,
        font = look.appearance.appFont,
        showScore = false,
        compact = true,
        onClick = {
            // v10: a tap here is the "this suggestion was right" signal.
            if (fromSuggestions) ui.viewModel.recordSuggestionTap(app.app.packageName)
            onLaunch()
            launchApp(context, app.app)
        },
        onLongClick = { if (!ui.touch.twoFingers) ui.open.longPressed = app.app.key },
        modifier = Modifier.gestureIcon(ui.touch, app.app),
        showLabel = !hideLabel,
    )
}

/** One entry of a place that can hold several. */
@Composable
private fun HomeEntry(
    ui: HomeUi,
    look: HomeLook,
    item: HomeItem,
    content: HomeContent,
    stacked: StackedEntry,
    zone: String,
) {
    val context = LocalContext.current
    val startEditing = { ui.viewModel.setHomeEditing(true) }
    when (content) {
        is HomeContent.Widget -> {
            val smartControl by ui.viewModel.smartControl.collectAsState()
            val haptics = LocalHapticFeedback.current
            HomeWidget(
                content.widgetId,
                content.provider,
                onUnavailable = {
                    if (!look.security.isLayoutLocked) {
                        val target = WidgetTarget(look.pageFor(zone), item.id, replaces = content)
                        val waiting = waitingWidget(context, content.widgetId, content.provider)
                        if (waiting != null) {
                            context.findLauncherActivity()?.addWidget(WidgetOption(waiting, "", "", item.spanX, item.spanY), target)
                        } else {
                            ui.open.pickWidget(target)
                        }
                    }
                },
                onScrollClaimed = ui.touch::cancel,
                onLongPress =
                    if (look.security.isLayoutLocked) {
                        null
                    } else {
                        {
                            if (smartControl.hapticFeedback) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            startEditing()
                        }
                    },
                shows = stacked.shows,
                onView = stacked.onWidget,
            )
        }

        is HomeContent.Block -> {
            if (content.block == HomeBlock.CLOCK) {
                val weather by ui.viewModel.weather.collectAsState()
                val jewishDay by ui.viewModel.jewishDay.collectAsStateWithLifecycle()
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().scaleDownToFit(),
                ) {
                    ClockHeader(
                        look.appearance.clock,
                        weather,
                        topPadding = 8.dp,
                        bottomPadding = 4.dp,
                        onClick = { ui.open.clockSettings = true },
                    )
                    JewishCalendarLines(jewishDay, look.appearance.jewishCalendar, look.shabbatActive, look.appearance.clock)
                }
            } else {
                LiveBlock(
                    block = content.block,
                    use24Hour = look.appearance.clock.use24Hour,
                    guarded = look.guarded,
                    homeRequest = look.homeRequest,
                    onLongClick = if (look.security.isLayoutLocked) null else startEditing,
                    onDialog = { open -> ui.viewModel.stackFronts.onDialog(item.id, open) },
                )
            }
        }

        is HomeContent.App, is HomeContent.Folder, is HomeContent.Shortcut -> {
            Unit
        }
    }
}

/** What an item shows. [pageScrolls]: a swipe up or down may be meant for the page it is on. */
@Composable
private fun HomeItemContent(
    ui: HomeUi,
    look: HomeLook,
    item: HomeItem,
    hideLabel: Boolean,
    zone: String,
    pageScrolls: () -> Boolean,
) {
    val context = LocalContext.current
    if (item.content.isStackable) {
        val shown = item.entries.filter { entry -> key(entry.stackKey) { !isOfHiddenApp(entry, look.hidden) } }
        if (shown.isEmpty() && look.editing) MissingItem()
        StackedContent(
            item = item,
            shown = shown,
            fronts = ui.viewModel.stackFronts,
            enabled = !look.editing,
            touch = ui.touch,
            pageScrolls = pageScrolls,
            label = { stackEntryName(it, look.homeApps, look.hidden) },
        ) { entry, stacked -> HomeEntry(ui, look, item, entry, stacked, zone) }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (isOfHiddenApp(item.content, look.hidden)) {
            if (look.editing) MissingItem()
            return@BoxWithConstraints
        }
        val iconSize = homeIconSize(maxWidth, maxHeight, look.appearance.iconSizeDp.dp, look.labelHeight, hideLabel)
        when (val content = item.content) {
            is HomeContent.App -> {
                val app = look.homeApps.app(content)
                if (app != null) {
                    HomeIcon(ui, look, app, iconSize, hideLabel)
                } else if (look.editing) {
                    MissingItem()
                }
            }

            is HomeContent.Folder -> {
                FolderTile(
                    name = content.name,
                    apps = look.homeApps.folder(content),
                    iconSize = iconSize,
                    fontSizeSp = look.appearance.folderFontSizeSp,
                    font = look.appearance.folderFont,
                    onClick = { ui.open.folder = item.id },
                    onLongClick = { if (!look.security.isLayoutLocked && !ui.touch.twoFingers) ui.viewModel.setHomeEditing(true) },
                    showLabel = !hideLabel,
                )
            }

            is HomeContent.Shortcut -> {
                ShortcutTile(
                    pin = content,
                    iconSize = iconSize,
                    fontSizeSp = look.appearance.fontSizeSp,
                    font = look.appearance.appFont,
                    onClick = { context.findLauncherActivity()?.launchPinnedShortcut(content) },
                    onLongClick = { if (!look.security.isLayoutLocked && !ui.touch.twoFingers) ui.viewModel.setHomeEditing(true) },
                    showLabel = !hideLabel,
                )
            }

            is HomeContent.Block -> {
                when (content.block) {
                    HomeBlock.SEARCH -> {
                        SearchBlock(onSearch = ui.openSearch, onMenu = { ui.open.menu = true })
                    }

                    HomeBlock.SUGGESTIONS -> {
                        // v10: Shabbat mode steps social/entertainment/games/shopping aside.
                        val available = maxHeight - SUGGESTIONS_TITLE_HEIGHT
                        val rows = (available / MIN_SUGGESTION_ROW).toInt().coerceIn(1, item.spanY)
                        val suggested =
                            remember(look.apps.rankedApps, look.shabbatActive, look.moment, item.spanX, rows) {
                                ui.viewModel.homeSuggestions(
                                    look.apps.rankedApps,
                                    look.shabbatActive,
                                    item.spanX * rows,
                                    look.moment?.suggestFirst.orEmpty(),
                                )
                            }
                        SeenEffect(
                            packages = remember(suggested) { suggested.map { it.app.packageName } },
                            onThisPage = look.shows(zone) && !look.editing,
                            onSeen = ui.viewModel::recordImpressions,
                        )
                        val rowHeight = available / rows
                        val blockWidth = maxWidth
                        Column(Modifier.fillMaxSize()) {
                            Text(
                                stringResource(R.string.recommended_now),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.height(SUGGESTIONS_TITLE_HEIGHT).padding(horizontal = 12.dp),
                            )
                            SuggestionRows(suggested, item.spanX, blockWidth) { app, cellWidth ->
                                val size = homeIconSize(cellWidth, rowHeight, look.appearance.iconSizeDp.dp, look.labelHeight, hideLabel)
                                HomeIcon(ui, look, app, size, hideLabel, fromSuggestions = true)
                            }
                        }
                    }

                    // Drawn by HomeEntry.
                    else -> {
                        Unit
                    }
                }
            }

            is HomeContent.Widget -> {
                Unit
            }
        }
    }
}

/** v20: one item of the home screen in its cell, on a page or in the dock ([zone]), with what arranging adds to it. */
@Composable
fun HomeCell(
    ui: HomeUi,
    look: HomeLook,
    item: HomeItem,
    zone: String,
    hideLabel: Boolean,
    joinTarget: Boolean,
    pageScrolls: () -> Boolean,
) {
    val current = look.layout ?: return
    // The dock is on every page.
    val page =
        look.pages.gridPages
            .indexOf(zone)
            .takeIf { it >= 0 }

    fun moveTo(index: Int): (() -> Unit)? =
        look.pages.gridPages
            .getOrNull(index)
            ?.let { to -> { ui.viewModel.moveHomeItemToPage(item.id, to) { ui.openPage(to) } } }
    EditableCell(
        editing = look.editing,
        item = item,
        drag = ui.drag,
        columns = current.columns,
        rows = current.rowsIn(zone),
        onRemove = { ui.viewModel.removeHomeItem(item.id) },
        onResize = { spanX, spanY, gesture -> ui.viewModel.resizeHomeItem(item.id, spanX, spanY, gesture) },
        label = if (look.editing) homeItemLabel(item, look.homeApps, look.hidden) else "",
        onNudge = { dx, dy -> ui.viewModel.nudgeHomeItem(item.id, dx, dy) },
        onPreviousPage = page?.let { moveTo(it - 1) },
        onNextPage = page?.let { moveTo(it + 1) },
        onToDock =
            {
                ui.viewModel.moveHomeItemToDock(
                    item.id,
                ) { ui.movedToDock = item.id }
            }.takeIf { page != null && item.stacked.isEmpty() },
        onFromDock =
            look.pageFor(zone).takeIf { zone == HomeLayout.DOCK }?.let { to -> { ui.viewModel.moveHomeItemToPage(item.id, to) {} } },
        joinTarget = joinTarget,
        onStack = { ui.open.stack = item.id }.takeIf { page != null && item.content.isStackable },
    ) { HomeItemContent(ui, look, item, hideLabel, zone, pageScrolls) }
}
