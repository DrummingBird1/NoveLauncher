package com.ailauncher.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ailauncher.app.R
import com.ailauncher.app.domain.drawer.DrawerList
import com.ailauncher.app.domain.drawer.LetterSection
import com.ailauncher.app.domain.drawer.drawerList
import com.ailauncher.app.domain.drawer.moveFolder
import com.ailauncher.app.domain.drawer.scriptOf
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.SmartFolder
import com.ailauncher.app.ui.KeyboardAsInset
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.drawer.DrawerFolderCard
import com.ailauncher.app.ui.drawer.DrawerFolderDialogs
import com.ailauncher.app.ui.drawer.DrawerFolderDialogsState
import com.ailauncher.app.ui.drawer.FolderPageButtons
import com.ailauncher.app.ui.drawer.LETTER_STRIP_WIDTH
import com.ailauncher.app.ui.drawer.LetterStrip
import com.ailauncher.app.ui.drawer.SortMenu
import com.ailauncher.app.ui.drawer.inFolder
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.home.HomeApps
import com.ailauncher.app.ui.launchApp
import com.ailauncher.app.ui.listPadding
import com.ailauncher.app.ui.sideInsets
import com.ailauncher.app.ui.theme.launcherFontFamily

@Composable
fun AppsScreen(
    viewModel: LauncherViewModel,
    gridColumns: Int,
    bottomInset: Boolean = true,
) {
    val appState by viewModel.appState.collectAsState()
    val viewMode by viewModel.viewMode.collectAsState()
    val appearance by viewModel.appearance.collectAsState()
    val query by viewModel.debouncedSearchQuery.collectAsState()
    val context = LocalContext.current
    // v8: long-press target shared between grid + folders.
    // v20: by its key, so that the name being typed for it is still there after the launcher was locked.
    var longPressed by rememberSaveable { mutableStateOf<String?>(null) }
    // v10: Personal / Work filter, shown only when a work profile exists.
    var profileFilter by rememberSaveable { mutableStateOf(ProfileFilter.ALL) }
    val drawer by viewModel.drawer.collectAsState()
    val security by viewModel.security.collectAsState()
    val folderDialogs = remember { DrawerFolderDialogsState() }
    val homeApps = remember(appState.rankedApps, appState.profiles) { HomeApps(appState.rankedApps, viewModel.profileSerials()) }
    val listPadding = listPadding(bottomInset)

    // v9: honour the SmartControl haptic setting on long-press (see HomeScreen).
    val smartControl by viewModel.smartControl.collectAsState()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(longPressed) {
        if (longPressed != null && smartControl.hapticFeedback) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // Home pressed closes whatever is open over the page: this may be the page it goes to. A press from
    // before the page was made is an old one, and the app menu that came back with the page stays.
    val homeRequest = context.findLauncherActivity()?.homeRequest?.value
    val oldRequest = remember { homeRequest }
    LaunchedEffect(homeRequest) {
        if (homeRequest === oldRequest) return@LaunchedEffect
        folderDialogs.closeAll()
        longPressed = null
    }

    val workProfile = appState.profiles.firstOrNull { it.profile == AppProfile.WORK }
    val privateSpace = appState.profiles.firstOrNull { it.profile == AppProfile.PRIVATE }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(sideInsets())
                .padding(horizontal = PAGE_MARGIN),
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        // Search bar
        SearchBar(
            query = appState.searchQuery,
            onQueryChange = { viewModel.updateSearch(it) },
        )

        Spacer(modifier = Modifier.height(12.dp))

        // View mode toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text =
                    stringResource(
                        when {
                            viewMode == LauncherViewModel.ViewMode.GRID -> R.string.all_apps
                            drawer.folders.isEmpty() && drawer.automaticFolders -> R.string.smart_folders
                            else -> R.string.view_mode_folders
                        },
                    ),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (viewMode == LauncherViewModel.ViewMode.GRID) {
                SortMenu(drawer.sort) { sort -> viewModel.editDrawer { it.copy(sort = sort) } }
            } else if (!security.isLayoutLocked) {
                FolderPageButtons(
                    automaticFolders = drawer.automaticFolders,
                    onAutomaticFolders = { shown -> viewModel.editDrawer { it.copy(automaticFolders = shown) } },
                    onNewFolder = { folderDialogs.naming = true },
                )
            }
            TextButton(onClick = { viewModel.toggleViewMode() }) {
                Text(
                    text =
                        stringResource(
                            if (viewMode ==
                                LauncherViewModel.ViewMode.GRID
                            ) {
                                R.string.view_mode_folders
                            } else {
                                R.string.view_mode_list
                            },
                        ),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        if (workProfile != null && viewMode == LauncherViewModel.ViewMode.GRID) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileFilter.entries.forEach { f ->
                    FilterChip(selected = profileFilter == f, onClick = { profileFilter = f }, label = { Text(stringResource(f.labelRes)) })
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (appState.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else {
            when (viewMode) {
                LauncherViewModel.ViewMode.GRID -> {
                    val firstScript = scriptOf(LocalConfiguration.current.locales[0].language)
                    val list =
                        remember(appState.rankedApps, query, profileFilter, drawer.sort, firstScript) {
                            val apps =
                                viewModel.filteredApps().filter {
                                    when (profileFilter) {
                                        ProfileFilter.ALL -> {
                                            it.app.profile != AppProfile.PRIVATE
                                        }

                                        ProfileFilter.PERSONAL -> {
                                            it.app.profile == AppProfile.PERSONAL ||
                                                it.app.profile == AppProfile.CLONE
                                        }

                                        ProfileFilter.WORK -> {
                                            it.app.profile == AppProfile.WORK
                                        }
                                    }
                                }
                            // What was searched for keeps the best match first.
                            if (query.isBlank()) drawerList(apps, drawer.sort, firstScript) else DrawerList(apps)
                        }
                    // Apps are keyed, so the grid would otherwise stay with the one it showed before.
                    val gridState = rememberLazyGridState()
                    val arrangement = "${drawer.sort} $profileFilter $query"
                    var shownArrangement by rememberSaveable { mutableStateOf(arrangement) }
                    LaunchedEffect(arrangement) {
                        if (arrangement != shownArrangement) gridState.scrollToItem(0)
                        shownArrangement = arrangement
                    }
                    AppGrid(
                        apps = list.apps,
                        sections = list.sections,
                        state = gridState,
                        contentPadding = listPadding,
                        haptic = smartControl.hapticFeedback,
                        gridColumns = gridColumns,
                        iconSizeDp = appearance.iconSizeDp,
                        fontSizeSp = appearance.fontSizeSp,
                        iconShape = appearance.iconShape,
                        font = appearance.appFont,
                        onAppClick = { launchApp(context, it.app) },
                        onAppLongClick = { longPressed = it.app.key },
                        header =
                            if (workProfile != null && workProfile.isQuietModeEnabled && profileFilter != ProfileFilter.PERSONAL) {
                                {
                                    ProfileBanner(
                                        text = stringResource(R.string.work_apps_paused),
                                        action = stringResource(R.string.work_apps_turn_on),
                                        onAction = { viewModel.setProfileQuietMode(workProfile.userSerial, false) },
                                    )
                                }
                            } else {
                                null
                            },
                        footer =
                            if ((privateSpace != null && profileFilter == ProfileFilter.ALL && query.isBlank()) ||
                                (workProfile != null && !workProfile.isQuietModeEnabled && profileFilter == ProfileFilter.WORK)
                            ) {
                                {
                                    if (privateSpace != null && profileFilter == ProfileFilter.ALL && query.isBlank()) {
                                        PrivateSpaceSection(
                                            locked = privateSpace.isQuietModeEnabled,
                                            apps = appState.privateSpaceApps,
                                            gridColumns = gridColumns,
                                            iconSizeDp = appearance.iconSizeDp,
                                            fontSizeSp = appearance.fontSizeSp,
                                            iconShape = appearance.iconShape,
                                            font = appearance.appFont,
                                            onToggle = {
                                                viewModel.setProfileQuietMode(
                                                    privateSpace.userSerial,
                                                    !privateSpace.isQuietModeEnabled,
                                                )
                                            },
                                            onAppClick = { launchApp(context, it.app) },
                                            onAppLongClick = { longPressed = it.app.key },
                                        )
                                    }
                                    if (workProfile != null && !workProfile.isQuietModeEnabled && profileFilter == ProfileFilter.WORK) {
                                        TextButton(onClick = { viewModel.setProfileQuietMode(workProfile.userSerial, true) }) {
                                            Text(stringResource(R.string.work_apps_pause))
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                    )
                }

                LauncherViewModel.ViewMode.CATEGORIES -> {
                    FolderView(
                        folders = if (drawer.automaticFolders) appState.smartFolders else emptyList(),
                        contentPadding = listPadding,
                        ownFolders = {
                            itemsIndexed(drawer.folders, key = { _, folder -> folder.id }) { i, folder ->
                                DrawerFolderCard(
                                    folder = folder,
                                    apps = remember(homeApps, folder) { homeApps.inFolder(folder).map { it.second } },
                                    iconSizeDp = appearance.folderIconSizeDp,
                                    fontSizeSp = appearance.folderFontSizeSp,
                                    font = appearance.folderFont,
                                    editable = !security.isLayoutLocked,
                                    isFirst = i == 0,
                                    isLast = i == drawer.folders.lastIndex,
                                    onOpen = { folderDialogs.opened = folder.id },
                                    onMove = { by -> viewModel.editDrawer { it.moveFolder(folder.id, by) } },
                                    onDelete = { folderDialogs.deleting = folder.id },
                                )
                            }
                            if (drawer.folders.isEmpty() && !drawer.automaticFolders) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Text(stringResource(R.string.drawer_no_folders), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        },
                        expandedFolder = appState.expandedFolder,
                        folderIconSizeDp = appearance.folderIconSizeDp,
                        folderFontSizeSp = appearance.folderFontSizeSp,
                        folderFont = appearance.folderFont,
                        onFolderClick = { viewModel.expandFolder(it) },
                        onAppClick = { launchApp(context, it.app) },
                    )
                }
            }
        }
    }

    DrawerFolderDialogs(
        state = folderDialogs,
        drawer = drawer,
        rankedApps = appState.rankedApps,
        homeApps = homeApps,
        editable = !security.isLayoutLocked,
        onEdit = viewModel::editDrawer,
    ) { app ->
        HomeAppItem(
            rankedApp = app,
            iconSizeDp = appearance.iconSizeDp,
            fontSizeSp = appearance.fontSizeSp,
            iconShape = appearance.iconShape,
            font = appearance.appFont,
            onClick = {
                folderDialogs.opened = null
                launchApp(context, app.app)
            },
            onLongClick = {
                folderDialogs.opened = null
                longPressed = app.app.key
            },
        )
    }

    LongPressedApp(longPressed, appState.rankedApps + appState.privateSpaceApps, viewModel) { longPressed = null }
}

private enum class ProfileFilter(
    val labelRes: Int,
) {
    ALL(R.string.profile_filter_all),
    PERSONAL(R.string.profile_filter_personal),
    WORK(R.string.profile_filter_work),
}

@Composable
private fun ProfileBanner(
    text: String,
    action: String,
    onAction: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f), fontSize = 14.sp)
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

/**
 * v10: Android 15 Private Space. Locked → a single row with an unlock button
 * (the OS asks for the space's own credential). Unlocked → its apps, plus a
 * lock button. These apps never appear in suggestions, folders or search
 * while the space is locked — see GetRankedAppsUseCase.
 */
@Composable
private fun PrivateSpaceSection(
    locked: Boolean,
    apps: List<RankedApp>,
    gridColumns: Int,
    iconSizeDp: Int,
    fontSizeSp: Int,
    iconShape: com.ailauncher.app.domain.models.IconShape,
    font: com.ailauncher.app.domain.models.LauncherFont,
    onToggle: () -> Unit,
    onAppClick: (RankedApp) -> Unit,
    onAppLongClick: (RankedApp) -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.private_space_title),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onToggle) {
                    Text(stringResource(if (locked) R.string.private_space_unlock else R.string.private_space_lock))
                }
            }
            if (!locked && apps.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                apps.chunked(gridColumns).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { app ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                HomeAppItem(
                                    app,
                                    iconSizeDp,
                                    fontSizeSp,
                                    iconShape,
                                    font,
                                    onClick = { onAppClick(app) },
                                    onLongClick = { onAppLongClick(app) },
                                )
                            }
                        }
                        repeat(gridColumns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    KeyboardAsInset(focused)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        if (query.isEmpty()) {
            Text(stringResource(R.string.search_apps_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        }
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        )
    }
}

/** With [sections], the letters of the list run along the grid's end edge. */
@Composable
fun AppGrid(
    apps: List<RankedApp>,
    gridColumns: Int,
    iconSizeDp: Int,
    fontSizeSp: Int,
    iconShape: com.ailauncher.app.domain.models.IconShape,
    font: com.ailauncher.app.domain.models.LauncherFont,
    onAppClick: (RankedApp) -> Unit,
    onAppLongClick: ((RankedApp) -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    sections: List<LetterSection> = emptyList(),
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(),
    haptic: Boolean = true,
) {
    val hasLetters = sections.size > 1
    // The letters come before the grid for TalkBack too, or they are reached only past every app.
    Box(Modifier.fillMaxSize().semantics { isTraversalGroup = true }) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(gridColumns),
            state = state,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(end = if (hasLetters) LETTER_STRIP_WIDTH - PAGE_MARGIN else 0.dp)
                    .testTag("apps_grid"),
        ) {
            // Only real content gets a row — an empty one still costs the grid's spacing.
            header?.let { h -> item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") { h() } }
            // v10: AppInfo.key, not packageName — one package can have several
            // launcher activities and can exist in more than one profile, and
            // duplicate keys crash a Lazy grid.
            items(apps, key = { it.app.key }, contentType = { "app" }) { rankedApp ->
                HomeAppItem(
                    rankedApp = rankedApp,
                    iconSizeDp = iconSizeDp,
                    fontSizeSp = fontSizeSp,
                    iconShape = iconShape,
                    font = font,
                    onClick = { onAppClick(rankedApp) },
                    onLongClick = onAppLongClick?.let { cb -> { cb(rankedApp) } },
                )
            }
            footer?.let { f -> item(span = { GridItemSpan(maxLineSpan) }, contentType = "footer") { f() } }
        }
        if (hasLetters) {
            LetterStrip(
                sections = sections,
                gridState = state,
                itemsBefore = if (header != null) 1 else 0,
                haptic = haptic,
                // Out into the page's margin, to the very edge.
                modifier = Modifier.offset(x = PAGE_MARGIN).padding(contentPadding),
            )
        }
    }
}

private val PAGE_MARGIN = 16.dp

@Composable
fun FolderView(
    folders: List<SmartFolder>,
    expandedFolder: AppCategory?,
    folderIconSizeDp: Int,
    folderFontSizeSp: Int,
    folderFont: com.ailauncher.app.domain.models.LauncherFont,
    onFolderClick: (AppCategory?) -> Unit,
    onAppClick: (RankedApp) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    ownFolders: LazyGridScope.() -> Unit = {},
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().testTag("apps_folders"),
    ) {
        ownFolders()
        items(folders, key = { it.category.name }) { folder ->
            FolderCard(
                folder = folder,
                isExpanded = expandedFolder == folder.category,
                iconSizeDp = folderIconSizeDp,
                fontSizeSp = folderFontSizeSp,
                font = folderFont,
                onClick = {
                    onFolderClick(if (expandedFolder == folder.category) null else folder.category)
                },
                onAppClick = onAppClick,
            )
        }
    }
}

@Composable
fun FolderCard(
    folder: SmartFolder,
    isExpanded: Boolean,
    iconSizeDp: Int,
    fontSizeSp: Int,
    font: com.ailauncher.app.domain.models.LauncherFont,
    onClick: () -> Unit,
    onAppClick: (RankedApp) -> Unit,
) {
    // Settings → Fonts → Folders: the folder name, its count and the app list inside.
    val fontFamily = launcherFontFamily(font)
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            FolderSummary(stringResource(folder.category.displayNameRes), folder.apps, iconSizeDp, fontSizeSp, font)
            val reduceMotion = com.ailauncher.app.ui.LocalReduceMotion.current
            AnimatedVisibility(
                visible = isExpanded,
                enter = if (reduceMotion) EnterTransition.None else fadeIn() + expandVertically(),
                exit = if (reduceMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
            ) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    folder.apps.forEach { rankedApp ->
                        androidx.compose.runtime.key(rankedApp.app.key) {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { onAppClick(rankedApp) }
                                        .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val icon = rankedApp.app.icon
                                val bitmap =
                                    icon?.let { drw ->
                                        com.ailauncher.app.ui.LocalIconCache.current
                                            .getOrLoad(rankedApp.app.iconKey) { drw }
                                    }
                                if (bitmap != null) {
                                    Image(
                                        bitmap = bitmap,
                                        contentDescription = null,
                                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)),
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    rankedApp.app.label,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontFamily = fontFamily,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The top of a folder's card: its name, how many apps it has and the first of them. */
@Composable
internal fun ColumnScope.FolderSummary(
    name: String,
    apps: List<RankedApp>,
    iconSizeDp: Int,
    fontSizeSp: Int,
    font: com.ailauncher.app.domain.models.LauncherFont,
    trailing: @Composable () -> Unit = {},
) {
    val fontFamily = launcherFontFamily(font)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = name,
            fontSize = fontSizeSp.sp,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = fontFamily,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            "${apps.size}",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = fontFamily,
        )
        trailing()
    }
    Spacer(modifier = Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        apps.take(4).forEach { app ->
            val icon = app.app.icon
            val bitmap =
                icon?.let { drw ->
                    com.ailauncher.app.ui.LocalIconCache.current
                        .getOrLoad(app.app.iconKey) { drw }
                }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = app.app.label,
                    modifier = Modifier.size(iconSizeDp.dp).clip(RoundedCornerShape(8.dp)),
                )
            }
        }
    }
}
