package com.ailauncher.app.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ailauncher.app.domain.home.GuardedApps
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.gridPage
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.ui.HomeRequest
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.gestures.GridScroll
import com.ailauncher.app.ui.gestures.HomeTouch
import com.ailauncher.app.ui.gestures.rememberHomeTouch
import com.ailauncher.app.ui.widgets.WidgetTarget

/** v20: what is open over the home screen. One dialog can lead to the next, so all of it is here. */
@Stable
class OpenDialogs internal constructor(
    pickingWidget: MutableState<Boolean>,
    widgetTarget: MutableState<WidgetTarget>,
    stack: MutableState<Long?>,
    longPressed: MutableState<String?>,
) {
    var clockSettings by mutableStateOf(false)
    var menu by mutableStateOf(false)
    var folder by mutableStateOf<Long?>(null)
    var addingApps by mutableStateOf(false)
    var addingToFolder by mutableStateOf<Long?>(null)
    var suggestingFolders by mutableStateOf(false)
    var sizingGrid by mutableStateOf(false)
    var choosingLayout by mutableStateOf(false)
    var pickingWidget by pickingWidget
    var widgetTarget by widgetTarget
        private set

    /** The item whose list of widgets is open. */
    var stack by stack

    /** The key of the app whose menu is open. */
    var longPressed by longPressed

    fun pickWidget(target: WidgetTarget) {
        widgetTarget = target
        pickingWidget = true
    }

    fun closeAll() {
        closeForOtherLayout()
        closeForOpenedLayout()
        clockSettings = false
        menu = false
        choosingLayout = false
        longPressed = null
    }

    /** Another layout is on screen: what was being done to an item of the last one, or to its grid, ends. Copies share item ids. */
    fun closeForOtherLayout() {
        folder = null
        addingToFolder = null
        sizingGrid = false
        pickingWidget = false
        stack = null
    }

    /**
     * A layout was opened, by hand or by the time of day. Turning the phone leaves these: they name no
     * item on the grid, and what they add goes to the layout then on screen.
     */
    fun closeForOpenedLayout() {
        addingApps = false
        suggestingFolders = false
    }
}

/** v20: what everything that draws home items works with. */
@Stable
class HomeUi internal constructor(
    val viewModel: LauncherViewModel,
    val drag: HomeDrag,
    val touch: HomeTouch,
    val open: OpenDialogs,
    val openSearch: () -> Unit,
    val openPage: (pageId: String) -> Unit,
) {
    /** How far each composed grid page is scrolled, where it is too tall for the screen. */
    internal val scrolls = mutableMapOf<String, GridScroll>()

    /** An item that was moved to the dock without a drag, until the dock has turned to it. */
    internal var movedToDock by mutableStateOf<Long?>(null)

    fun scrollOnScreen(): GridScroll? = scrolls[viewModel.currentPage.value.id]

    /** Arranging, or a menu is open: no gestures then. */
    fun isBusy(): Boolean {
        val editing = viewModel.homeEditing.value && !viewModel.security.value.isLayoutLocked
        // An app that is gone by now has no menu, and must not leave the gestures off.
        return editing || open.menu ||
            viewModel.appState.value.rankedApps
                .any { it.app.key == open.longPressed }
    }
}

@Composable
fun rememberHomeUi(
    viewModel: LauncherViewModel,
    drag: HomeDrag,
    onOpenSearch: () -> Unit,
    onOpenPage: (pageId: String) -> Unit,
): HomeUi {
    val touch = rememberHomeTouch()
    val pickingWidget = rememberSaveable { mutableStateOf(false) }
    val widgetTarget = rememberSaveable(stateSaver = WidgetTarget.Saver) { mutableStateOf(WidgetTarget(LauncherPage.HOME.id)) }
    val stack = rememberSaveable { mutableStateOf<Long?>(null) }
    val longPressed = rememberSaveable { mutableStateOf<String?>(null) }
    val open = remember { OpenDialogs(pickingWidget, widgetTarget, stack, longPressed) }
    val search by rememberUpdatedState(onOpenSearch)
    val page by rememberUpdatedState(onOpenPage)
    return remember(viewModel, drag, touch) { HomeUi(viewModel, drag, touch, open, { search() }, { page(it) }) }
}

/** v20: the state the home items are drawn from, as it is now. */
class HomeLook internal constructor(
    val apps: LauncherViewModel.AppListState,
    val homeApps: HomeApps,
    val layout: HomeLayout?,
    /** Which of the layouts that is. */
    val shown: ShownLayout?,
    val appearance: AppearanceSettings,
    val hidden: HiddenAppsSettings,
    val security: SecuritySettings,
    val guarded: GuardedApps,
    val pages: PagesSettings,
    val currentPageId: String,
    val editing: Boolean,
    val shabbatActive: Boolean,
    val moment: HomeMoment?,
    val homeRequest: HomeRequest?,
    /** Under an icon. */
    val labelHeight: Dp,
) {
    /** Whether [zone] is on screen; the dock is with every grid page. */
    fun shows(zone: String): Boolean = if (zone == HomeLayout.DOCK) currentPageId in pages.gridPages else currentPageId == zone

    /** The page something made from [zone] goes to: the dock is on every one of them. */
    fun pageFor(zone: String): String = if (zone == HomeLayout.DOCK) pages.gridPage(currentPageId) else zone
}

@Composable
fun rememberHomeLook(viewModel: LauncherViewModel): HomeLook {
    val apps by viewModel.appState.collectAsState()
    val hidden by viewModel.hiddenApps.collectAsState()
    val appearance by viewModel.appearance.collectAsState()
    val shown by viewModel.shownLayout.collectAsState()
    val security by viewModel.security.collectAsState()
    val shabbatActive by viewModel.shabbatModeActive.collectAsStateWithLifecycle()
    val moment by viewModel.moment.collectAsStateWithLifecycle()
    val currentPage by viewModel.currentPage.collectAsState()
    val pages by viewModel.pagesSettings.collectAsState()
    val editRequested by viewModel.homeEditing.collectAsState()
    return HomeLook(
        apps = apps,
        homeApps = remember(apps.rankedApps, apps.profiles) { HomeApps(apps.rankedApps, viewModel.profileSerials()) },
        layout = shown?.layout,
        shown = shown,
        appearance = appearance,
        hidden = hidden,
        security = security,
        guarded = remember(hidden, security) { GuardedApps(hidden, security) },
        pages = pages,
        currentPageId = currentPage.id,
        editing = editRequested && !security.isLayoutLocked,
        shabbatActive = shabbatActive,
        moment = moment,
        homeRequest =
            LocalContext.current
                .findLauncherActivity()
                ?.homeRequest
                ?.value,
        labelHeight =
            with(LocalDensity.current) { (maxOf(appearance.fontSizeSp, appearance.folderFontSizeSp) * HOME_LABEL_LINE).sp.toDp() },
    )
}
