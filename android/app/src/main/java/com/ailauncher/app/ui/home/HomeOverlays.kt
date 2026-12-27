package com.ailauncher.app.ui.home

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.ScreenShape
import com.ailauncher.app.domain.home.appsOnHome
import com.ailauncher.app.domain.home.entries
import com.ailauncher.app.domain.home.isStackable
import com.ailauncher.app.domain.home.rowsThatFit
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.location.DefaultCityNote
import com.ailauncher.app.ui.location.rememberLocationPermission
import com.ailauncher.app.ui.screens.HOME_ROW_HEIGHT_DP
import com.ailauncher.app.ui.screens.LongPressedApp
import com.ailauncher.app.ui.screens.MomentChoice
import com.ailauncher.app.ui.screens.SettingsActivity
import com.ailauncher.app.ui.screens.SliderSetting
import com.ailauncher.app.ui.screens.SwitchSetting
import com.ailauncher.app.ui.widgets.MAX_GRID_WIDTH_DP
import com.ailauncher.app.ui.widgets.WIDE_GRID_WIDTH_DP
import com.ailauncher.app.ui.widgets.WidgetPickerDialog
import com.ailauncher.app.ui.widgets.WidgetTarget

/** The shortest side a large screen can have. */
private const val LARGE_SIDE_DP = 600

/** v20: whatever is open over the home screen. What it adds goes to the page on screen. */
@Composable
fun HomeOverlays(ui: HomeUi) {
    val look = rememberHomeLook(ui.viewModel)
    val pageId = look.pageFor(HomeLayout.DOCK)
    val open = ui.open
    val context = LocalContext.current
    BackHandler(enabled = look.editing && look.currentPageId in look.pages.gridPages) { ui.viewModel.setHomeEditing(false) }

    // v9: honour the SmartControl haptic setting when the long-press menu opens.
    val smartControl by ui.viewModel.smartControl.collectAsState()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(open.longPressed, open.menu) {
        if ((open.longPressed != null || open.menu) && smartControl.hapticFeedback) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // Home pressed closes whatever is open over the grid. A press from before this was made is an
    // old one, and the app menu that came back with the page stays.
    val oldRequest = remember { look.homeRequest }
    LaunchedEffect(look.homeRequest) { if (look.homeRequest != null && look.homeRequest !== oldRequest) open.closeAll() }
    LaunchedEffect(look.editing) { if (!look.editing) open.stack = null }
    LayoutChangeEffect(look.shown?.id, open::closeForOtherLayout)
    LayoutChangeEffect(
        ui.viewModel.homeLayouts
            .collectAsState()
            .value
            ?.activeId,
        open::closeForOpenedLayout,
    )
    // v20: turning the phone must not swap the layout under something that is about an item or the grid of it.
    val aboutLayout =
        open.folder != null || open.addingToFolder != null || open.sizingGrid || open.pickingWidget || open.stack != null
    DisposableEffect(aboutLayout) {
        ui.viewModel.holdShape(open, aboutLayout)
        onDispose { ui.viewModel.holdShape(open, false) }
    }
    val root = LocalView.current.rootView

    open.addingToFolder?.let { folderId ->
        AddAppsDialog(look.apps.rankedApps, onDismiss = { open.addingToFolder = null }) { ui.viewModel.addToHomeFolder(folderId, it) }
    }
    if (open.suggestingFolders) {
        look.layout?.let { current ->
            FolderSuggestionsDialog(
                apps = look.apps.rankedApps,
                taken = current.appsOnHome(),
                onDismiss = { open.suggestingFolders = false },
                onCreate = { ui.viewModel.createHomeFolders(it, pageId) },
            )
        }
    }
    if (open.addingApps) {
        AddAppsDialog(look.apps.rankedApps, onDismiss = { open.addingApps = false }) { ui.viewModel.addAppsToHome(it, pageId) }
    }
    if (open.pickingWidget) {
        look.layout?.let { current ->
            WidgetPickerDialog(
                profiles = look.apps.profiles,
                columns = current.columns,
                rows = current.rows,
                cellHeightDp = HOME_ROW_HEIGHT_DP.toFloat(),
                excluded = look.hidden.hiddenPackages + look.hidden.privateFolderPackages,
                maxWidthDp = if (look.shown?.own == true) WIDE_GRID_WIDTH_DP else MAX_GRID_WIDTH_DP,
                onDismiss = { open.pickingWidget = false },
                onPick = {
                    open.pickingWidget = false
                    context.findLauncherActivity()?.addWidget(it, open.widgetTarget.copy(layoutId = look.shown?.id))
                },
            )
        }
    }
    if (open.sizingGrid) {
        look.layout?.let { current ->
            GridSizeDialog(current.columns, current.rows, onDismiss = { open.sizingGrid = false }, onApply = ui.viewModel::setGridSize)
        }
    }

    if (open.choosingLayout) {
        val layouts by ui.viewModel.homeLayouts.collectAsState()
        val moments by ui.viewModel.moments.collectAsState()
        layouts?.let { all ->
            LayoutsDialog(
                layouts = all,
                shape = look.shown?.shape ?: ScreenShape.NORMAL,
                onUseFor = ui.viewModel::useLayoutFor,
                onCopyFor = { shape, name ->
                    // For a large screen that isn't open now its size isn't known.
                    val side =
                        if (shape == ScreenShape.LARGE && look.shown?.shape != ScreenShape.LARGE) {
                            LARGE_SIDE_DP
                        } else {
                            (minOf(root.width, root.height) / root.resources.displayMetrics.density).toInt()
                        }
                    ui.viewModel.copyLayoutFor(shape, name, rowsThatFit(side))
                },
                onDismiss = { open.choosingLayout = false },
                onSwitch = ui.viewModel::openHomeLayout,
                onSaveCopy = ui.viewModel::saveHomeLayoutCopy,
                onRename = ui.viewModel::renameHomeLayout,
                onDelete = ui.viewModel::deleteHomeLayout,
                // Not while editing, when the home screen has to stay as it is.
                byTime =
                    if (moments.enabled && !look.editing) {
                        { MomentChoice(moments, look.appearance.jewishCalendar.isUsed, onPin = ui.viewModel::pinMoment) }
                    } else {
                        null
                    },
            )
        }
    }

    val folderItem = open.folder?.let { look.layout?.find(it)?.second }
    // A folder down to one app is an icon again; it must not reopen when it grows back.
    LaunchedEffect(look.layout != null && folderItem?.content !is HomeContent.Folder) {
        if (look.layout != null && folderItem?.content !is HomeContent.Folder) open.folder = null
    }
    (folderItem?.content as? HomeContent.Folder)?.let { folder ->
        FolderDialog(
            name = folder.name,
            entries = look.homeApps.folderEntries(folder),
            editable = !look.security.isLayoutLocked,
            onRename = { ui.viewModel.renameHomeFolder(folderItem.id, it) },
            onMove = { app, beside -> ui.viewModel.moveInHomeFolder(folderItem.id, app, beside) },
            onTakeOut = { ui.viewModel.removeFromHomeFolder(folderItem.id, it) },
            onAddApps = { open.addingToFolder = folderItem.id },
            onDismiss = { open.folder = null },
        ) { app ->
            // A cell of the folder's grid is 72dp wide and as tall as it needs.
            val size =
                homeIconSize(
                    72.dp,
                    Dp.Infinity,
                    minOf(look.appearance.iconSizeDp, 56).dp,
                    look.labelHeight,
                    look.appearance.hideFolderLabels,
                )
            HomeIcon(ui, look, app, size, look.appearance.hideFolderLabels, onLaunch = { open.folder = null })
        }
    }

    val stackLayout = look.layout
    val stackItem = open.stack?.let { stackLayout?.find(it)?.second }
    if (look.editing && stackLayout != null && stackItem?.content?.isStackable == true) {
        StackSheet(
            layout = stackLayout,
            item = stackItem,
            nameOf = { stackEntryName(it, look.homeApps, look.hidden) },
            onEdit = ui.viewModel::editStack,
            onAddWidget = { open.pickWidget(WidgetTarget(pageId, stackItem.id)) },
            onDismiss = { open.stack = null },
        )
    }

    LongPressedApp(open.longPressed, look.apps.rankedApps, ui.viewModel) { open.longPressed = null }

    if (open.menu) {
        HomeMenu(
            layoutLocked = look.security.isLayoutLocked,
            onDismiss = { open.menu = false },
            onSearch = ui.openSearch,
            onEdit = { ui.viewModel.setHomeEditing(true) },
            onAddApps = { open.addingApps = true },
            onAddWidget = { open.pickWidget(WidgetTarget(pageId)) },
            onLayouts = { open.choosingLayout = true },
            onSettings = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
        )
    }

    // Quick clock settings dialog
    if (open.clockSettings) {
        val clock = look.appearance.clock
        // The weather line sits under the clock; this is where it can stop using the default city.
        val location = rememberLocationPermission()
        AlertDialog(
            onDismissRequest = { open.clockSettings = false },
            title = { Text(stringResource(R.string.clock_settings_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SliderSetting(
                        stringResource(R.string.label_size),
                        clock.fontSize.toFloat(),
                        24f..120f,
                        "${clock.fontSize}",
                    ) { newSize ->
                        ui.viewModel.updateAppearance { a -> a.copy(clock = a.clock.copy(fontSize = newSize.toInt())) }
                    }
                    SwitchSetting(stringResource(R.string.clock_24_hour), clock.use24Hour) { v ->
                        ui.viewModel.updateAppearance { a -> a.copy(clock = a.clock.copy(use24Hour = v)) }
                    }
                    SwitchSetting(stringResource(R.string.clock_show_date), clock.showDate) { v ->
                        ui.viewModel.updateAppearance { a -> a.copy(clock = a.clock.copy(showDate = v)) }
                    }
                    SwitchSetting(stringResource(R.string.jc_show_hebrew_date), look.appearance.jewishCalendar.showHebrewDate) { v ->
                        ui.viewModel.updateAppearance { a -> a.copy(jewishCalendar = a.jewishCalendar.copy(showHebrewDate = v)) }
                    }
                    DefaultCityNote(location, Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton(onClick = { open.clockSettings = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

/** v20: what a long press on empty space offers. */
@Composable
private fun HomeMenu(
    layoutLocked: Boolean,
    onDismiss: () -> Unit,
    onSearch: () -> Unit,
    onEdit: () -> Unit,
    onAddApps: () -> Unit,
    onAddWidget: () -> Unit,
    onLayouts: () -> Unit,
    onSettings: () -> Unit,
) {
    @Composable
    fun Entry(
        icon: ImageVector,
        label: Int,
        action: () -> Unit,
    ) {
        TextButton(
            onClick = {
                onDismiss()
                action()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(icon, null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(label), Modifier.weight(1f))
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_menu_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Entry(Icons.Rounded.Search, R.string.action_search, onSearch)
                if (!layoutLocked) {
                    Entry(Icons.Rounded.Edit, R.string.edit_home, onEdit)
                    Entry(Icons.AutoMirrored.Rounded.AddToHomeScreen, R.string.add_apps, onAddApps)
                    Entry(Icons.Rounded.Widgets, R.string.action_widgets, onAddWidget)
                    Entry(Icons.Rounded.Dashboard, R.string.layouts_title, onLayouts)
                }
                Entry(Icons.Rounded.Settings, R.string.action_settings, onSettings)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
