package com.ailauncher.app.ui

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ailauncher.app.data.IconCache
import com.ailauncher.app.data.InstalledAppsRepository
import com.ailauncher.app.data.JewishCalendarService
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.data.api.WeatherData
import com.ailauncher.app.data.api.WeatherService
import com.ailauncher.app.data.api.WeatherUpdates
import com.ailauncher.app.data.backup.BackupManager
import com.ailauncher.app.data.db.NotificationDao
import com.ailauncher.app.data.ml.AppPredictionEngine
import com.ailauncher.app.data.ml.SuggestionFeedbackRepository
import com.ailauncher.app.data.update.UpdateChecker
import com.ailauncher.app.domain.calendar.JewishDayInfo
import com.ailauncher.app.domain.drawer.DrawerSettings
import com.ailauncher.app.domain.drawer.withoutApp
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.Landing
import com.ailauncher.app.domain.home.ScreenShape
import com.ailauncher.app.domain.home.add
import com.ailauncher.app.domain.home.addApps
import com.ailauncher.app.domain.home.addCopyFor
import com.ailauncher.app.domain.home.addFolders
import com.ailauncher.app.domain.home.addToFolder
import com.ailauncher.app.domain.home.addToStack
import com.ailauncher.app.domain.home.defaultRows
import com.ailauncher.app.domain.home.delete
import com.ailauncher.app.domain.home.dockZones
import com.ailauncher.app.domain.home.drop
import com.ailauncher.app.domain.home.entries
import com.ailauncher.app.domain.home.freeName
import com.ailauncher.app.domain.home.holds
import com.ailauncher.app.domain.home.migrateHome
import com.ailauncher.app.domain.home.missingBlocks
import com.ailauncher.app.domain.home.moveToDock
import com.ailauncher.app.domain.home.moveToPage
import com.ailauncher.app.domain.home.nudge
import com.ailauncher.app.domain.home.open
import com.ailauncher.app.domain.home.pinToDock
import com.ailauncher.app.domain.home.ref
import com.ailauncher.app.domain.home.regrid
import com.ailauncher.app.domain.home.remove
import com.ailauncher.app.domain.home.rename
import com.ailauncher.app.domain.home.renameFolder
import com.ailauncher.app.domain.home.reorderInFolder
import com.ailauncher.app.domain.home.replaceEntry
import com.ailauncher.app.domain.home.resize
import com.ailauncher.app.domain.home.resolve
import com.ailauncher.app.domain.home.saveCopy
import com.ailauncher.app.domain.home.shownId
import com.ailauncher.app.domain.home.sizesUpTo
import com.ailauncher.app.domain.home.takeOutOfFolder
import com.ailauncher.app.domain.home.useFor
import com.ailauncher.app.domain.models.AdaptiveDisplaySettings
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.BackupDestination
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.NewsSettings
import com.ailauncher.app.domain.models.OnboardingState
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.domain.models.ProfileState
import com.ailauncher.app.domain.models.RankedApp
import com.ailauncher.app.domain.models.SecuritySettings
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.domain.models.SmartFolder
import com.ailauncher.app.domain.models.appStyle
import com.ailauncher.app.domain.models.gridPage
import com.ailauncher.app.domain.models.zoneApps
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.MomentSettings
import com.ailauncher.app.domain.moments.suggestingFirst
import com.ailauncher.app.domain.search.searchScore
import com.ailauncher.app.domain.usecases.GetRankedAppsUseCase
import com.ailauncher.app.security.AppLockManager
import com.ailauncher.app.ui.home.HomeByTime
import com.ailauncher.app.ui.home.HomeEditor
import com.ailauncher.app.ui.home.ShownHome
import com.ailauncher.app.ui.home.ShownLayout
import com.ailauncher.app.ui.home.StackFronts
import com.ailauncher.app.ui.home.hides
import com.ailauncher.app.ui.widgets.WidgetTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject

/**
 * v7 FIX #4: Now uses @HiltViewModel + @Inject constructor.
 * No more manual instantiation in Activity.
 */
@HiltViewModel
class LauncherViewModel
    @Inject
    constructor(
        private val getRankedApps: GetRankedAppsUseCase,
        val settingsRepo: SettingsRepository,
        val appLockManager: AppLockManager,
        val backupManager: BackupManager,
        val notificationDao: NotificationDao,
        private val predictionEngine: AppPredictionEngine,
        private val weatherService: WeatherService,
        private val iconCache: IconCache,
        private val installedApps: InstalledAppsRepository,
        private val home: HomeEditor,
        private val shownHome: ShownHome,
        private val homeByTime: HomeByTime,
        private val feedback: SuggestionFeedbackRepository,
        private val jewishCalendar: JewishCalendarService,
        private val updateChecker: UpdateChecker,
    ) : ViewModel() {
        data class AppListState(
            val isLoading: Boolean = true,
            val rankedApps: List<RankedApp> = emptyList(),
            val smartFolders: List<SmartFolder> = emptyList(),
            val hasUsagePermission: Boolean = false,
            val expandedFolder: AppCategory? = null,
            val searchQuery: String = "",
            val error: String? = null,
            // v10: Private Space apps (only while it's unlocked) and the user's other profiles.
            val privateSpaceApps: List<RankedApp> = emptyList(),
            val profiles: List<ProfileState> = emptyList(),
        )

        enum class ViewMode { GRID, CATEGORIES }

        private val _appState = MutableStateFlow(AppListState())
        val appState: StateFlow<AppListState> = _appState.asStateFlow()

        // v8 perf: search is debounced — typing in the apps screen no longer recomputes
        // the filter on every keystroke. The raw query updates `appState.searchQuery`
        // immediately so the text field stays responsive; the *filtered* list comes from
        // [debouncedSearchQuery].
        @OptIn(kotlinx.coroutines.FlowPreview::class)
        val debouncedSearchQuery: StateFlow<String> =
            appState
                .map { it.searchQuery }
                .debounce(180)
                .distinctUntilChanged()
                .stateIn(viewModelScope, SharingStarted.Eagerly, "")

        private val _viewMode = MutableStateFlow(ViewMode.GRID)
        val viewMode: StateFlow<ViewMode> = _viewMode.asStateFlow()

        val appearance = settingsRepo.appearanceFlow.stateIn(viewModelScope, SharingStarted.Eagerly, AppearanceSettings())
        val pagesSettings = settingsRepo.pagesFlow.stateIn(viewModelScope, SharingStarted.Eagerly, PagesSettings())
        val security = settingsRepo.securityFlow.stateIn(viewModelScope, SharingStarted.Eagerly, SecuritySettings())

        /** v20: the home grid; null until loaded, or until [ensureHomeLayout] has built it. */
        val shownLayout: StateFlow<ShownLayout?> = shownHome.shown.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        /** v20: the one on screen, see [ShownHome]. */
        val homeLayout: StateFlow<HomeLayout?> = shownLayout.map { it?.layout }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
        private val homeMutex = Mutex()

        /** v20: the order and the folders of the Apps page. */
        val drawer = settingsRepo.drawerFlow.stateIn(viewModelScope, SharingStarted.Eagerly, DrawerSettings())
        val newsSettings = settingsRepo.newsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, NewsSettings())
        val hiddenApps = settingsRepo.hiddenAppsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, HiddenAppsSettings())
        val smartControl = settingsRepo.smartControlFlow.stateIn(viewModelScope, SharingStarted.Eagerly, SmartControlSettings())
        val adaptiveDisplay = settingsRepo.adaptiveDisplayFlow.stateIn(viewModelScope, SharingStarted.Eagerly, AdaptiveDisplaySettings())
        val onboarding = settingsRepo.onboardingFlow.stateIn(viewModelScope, SharingStarted.Eagerly, OnboardingState())

        /** v20: how the launcher itself is locked; null until loaded, so the home screen never shows before the lock. */
        val launcherLock: StateFlow<LockMethod?> =
            settingsRepo.securityFlow
                .map { it.methodOf(LockScope.LAUNCHER) }
                .stateIn(viewModelScope, SharingStarted.Eagerly, null)

        /** v20: turns true once the home screen is the one for this time of day, so a start never shows the other first. */
        private val followedTime = MutableStateFlow(false)

        /** v20: the moment of the day the home screen shows, if that is on. */
        val moment: StateFlow<HomeMoment?> = homeByTime.moment
        val moments: StateFlow<MomentSettings> = settingsRepo.momentsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, MomentSettings())

        /**
         * v20: the user came back to the launcher. [busy]: from a step of adding a widget, which
         * belongs on the layout it was started on.
         */
        suspend fun followTime(busy: Boolean) {
            try {
                if (!busy) homeByTime.update()
            } finally {
                followedTime.value = true
            }
        }

        fun pinMoment(id: String?) {
            viewModelScope.launch { homeByTime.pin(id) }
        }

        /**
         * v10: false until the persisted appearance + onboarding state have loaded.
         * The StateFlows above start from defaults, so without this the first frame
         * of every cold start showed the onboarding screen (completed = false) in the
         * default theme before snapping to the real home screen. LauncherActivity
         * keeps the splash screen up until this turns true.
         */
        val settingsReady: StateFlow<Boolean> =
            combine(
                settingsRepo.appearanceFlow,
                settingsRepo.onboardingFlow,
                launcherLock.filterNotNull(),
                // Someone who doesn't use it doesn't wait for it.
                combine(followedTime, settingsRepo.momentsFlow) { followed, moments -> followed || !moments.enabled }.filter { it },
            ) { _, _, _, _ -> true }
                // Nor before the window is measured, or a screen with its own layout would show another first.
                .combine(shownHome.shape) { loaded, shape -> loaded && shape != null }
                .stateIn(viewModelScope, SharingStarted.Eagerly, false)

        private val _currentPage = MutableStateFlow(LauncherPage.HOME)
        val currentPage: StateFlow<LauncherPage> = _currentPage.asStateFlow()

        private val _toastMessage = MutableSharedFlow<String>()
        val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

        /** v10: toasts that need a string resource (the ViewModel holds no Context). */
        private val _toastRes = MutableSharedFlow<Int>()
        val toastRes: SharedFlow<Int> = _toastRes.asSharedFlow()

        /** v20: the apps in the Personal Zone, null until they are known. They are in no other list here, see [refreshInternal]. */
        private val installed = MutableStateFlow<List<AppInfo>?>(null)
        val personalZoneApps: StateFlow<List<AppInfo>?> =
            combine(installed, settingsRepo.hiddenAppsFlow) { apps, hidden -> apps?.let(hidden::zoneApps) }
                .stateIn(viewModelScope, SharingStarted.Eagerly, null)

        private var refreshJob: Job? = null
        private var lastRefreshAt = 0L

        private val weatherUpdates = WeatherUpdates({ weatherService.fetchWeather() }, weatherService::hasLocation)
        val weather: StateFlow<WeatherData?> = weatherUpdates.weather

        /**
         * v10: today's Jewish-calendar info, recomputed every minute — but only while
         * something on screen collects it *and* at least one calendar feature is on.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        val jewishDay: StateFlow<JewishDayInfo?> =
            appearance
                .map { it.jewishCalendar }
                .distinctUntilChanged()
                .flatMapLatest { s ->
                    if (!s.isUsed) {
                        flowOf<JewishDayInfo?>(null)
                    } else {
                        flow<JewishDayInfo?> {
                            while (true) {
                                emit(jewishCalendar.dayInfo(s))
                                delay(60_000)
                            }
                        }
                    }
                }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        /** v10: Shabbat mode is on and it is currently Shabbat/Yom Tov. */
        val shabbatModeActive: StateFlow<Boolean> =
            combine(jewishDay, appearance) { day, a ->
                a.jewishCalendar.shabbatMode && day?.isRestPeriodNow == true
            }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

        /**
         * Shabbat mode starting or ending changes which badges should show. v20: runs while the launcher
         * is in front. For as long as the process lives it kept the calculation above going behind other
         * apps; on return the first new value refreshes just the same.
         */
        suspend fun refreshOnShabbatChange() = shabbatModeActive.drop(1).collect { refreshInternal() }

        /** v10: a newer release found by the opt-in update check (not dismissed). */
        private val _update = MutableStateFlow<UpdateChecker.UpdateInfo?>(null)
        val update: StateFlow<UpdateChecker.UpdateInfo?> = _update.asStateFlow()

        override fun onCleared() {
            shownHome.hold(_homeEditing, false)
        }

        fun refreshWeather() {
            // The weather is part of the clock. Without one, nothing is asked for and no place is sent.
            if (homeLayout.value?.let { HomeBlock.CLOCK in it.missingBlocks() } != false) return
            viewModelScope.launch {
                try {
                    weatherUpdates.refresh()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Weather fetch failed")
                }
            }
        }

        init {
            iconCache.readAhead()
            refreshInternal()
            // v9: periodic refresh is no longer kicked off here. The launcher Activity
            // owns the lifecycle gate via repeatOnLifecycle(STARTED) — see
            // LauncherActivity.kt. Without that gate, the 15-minute UsageStats + ML
            // wakeups were still firing while the launcher was buried under another
            // foreground app, burning battery for state the user can't see anyway.
            viewModelScope.launch {
                homeLayout
                    .filterNotNull()
                    .map { HomeBlock.CLOCK in it.missingBlocks() }
                    .distinctUntilChanged()
                    .collect { refreshWeather() }
            }
            viewModelScope.launch { appLockManager.hashPlainCodes() }

            // v10: app installs/removals and profile changes (work apps paused,
            // Private Space unlocked) refresh right away — the user may still be
            // looking at the launcher when they happen.
            viewModelScope.launch {
                installedApps.changes.conflate().collect {
                    refreshInternal()
                    delay(CHANGES_PAUSE_MS) // v20: a night of updates is a few refreshes, not one for each app
                }
            }
            // v20: the home grid forgets uninstalled apps and deleted pages; v20: so do the drawer's folders.
            viewModelScope.launch {
                installedApps.removed.collect { (packageName, serial) ->
                    home.forgetApp(packageName, serial)
                    editDrawer { it.withoutApp(packageName, serial) }
                    settingsRepo.editAppLooks { it.without(packageName, serial) }
                }
            }
            viewModelScope.launch { settingsRepo.storedPagesFlow.distinctUntilChanged().collect { home.forgetDeletedPages() } }
            viewModelScope.launch { home.reclaimWidgets() }
            // Another icon pack, name or icon → rebuild the list with it. Reads the
            // repository flows, not the `appearance` StateFlow: that one starts from a
            // default value, which would look like a switch on every cold start.
            viewModelScope.launch {
                combine(settingsRepo.appearanceFlow, settingsRepo.appLooksFlow) { appearance, looks -> appearance.appStyle(looks) }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect { refreshInternal() }
            }
            // v20: other weekend days change today's suggestions right away. The repository
            // flow, for the same reason as above.
            viewModelScope.launch {
                settingsRepo.smartControlFlow
                    .map { it.weekend }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect { refreshInternal() }
            }
            viewModelScope.launch {
                smartControl.map { it.checkForUpdates }.distinctUntilChanged().collect { enabled ->
                    if (enabled) checkForUpdates(force = false)
                }
            }
        }

        /** Force a refresh ignoring the throttle. Call sites that explicitly need fresh data. */
        fun forceRefresh() = refreshInternal()

        /**
         * Throttled refresh — used by onResume. Skips work if the previous successful refresh
         * completed within [MIN_REFRESH_INTERVAL_MS]. Reduces UsageStatsManager churn when the
         * user just bounces in/out of an app.
         */
        fun refresh() {
            refreshWeather()
            val now = System.currentTimeMillis()
            if (now - lastRefreshAt < MIN_REFRESH_INTERVAL_MS) return
            refreshInternal()
        }

        private fun refreshInternal() {
            refreshJob?.cancel()
            refreshJob =
                viewModelScope.launch {
                    try {
                        _appState.value = _appState.value.copy(isLoading = _appState.value.rankedApps.isEmpty())
                        val result = getRankedApps.execute()
                        val hidden = hiddenApps.value

                        fun RankedApp.visible() =
                            app.packageName !in hidden.hiddenPackages &&
                                app.packageName !in hidden.privateFolderPackages
                        val visible = result.rankedApps.filter { it.visible() }
                        val visibleFolders =
                            result.smartFolders
                                .map { f ->
                                    f.copy(apps = f.apps.filter { it.visible() })
                                }.filter { it.apps.isNotEmpty() }

                        // Warm the in-memory icon cache from disk before the new list
                        // reaches composition, so a cold-started process doesn't re-decode
                        // every icon from PackageManager on the very first render. No-op
                        // for anything already resident (same-session refreshes).
                        val shown = (visible + result.privateSpaceApps).map { it.app }
                        iconCache.preloadFromDisk(shown.map { it.iconKey })
                        iconCache.draw(shown)
                        iconCache.trimDisk((result.rankedApps + result.privateSpaceApps).map { it.app.iconKey })
                        installed.value = result.rankedApps.map { it.app }

                        _appState.value =
                            _appState.value.copy(
                                isLoading = false,
                                rankedApps = visible,
                                smartFolders = visibleFolders,
                                hasUsagePermission = result.hasUsagePermission,
                                error = null,
                                privateSpaceApps = result.privateSpaceApps,
                                profiles = result.profiles,
                            )
                        lastRefreshAt = System.currentTimeMillis()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _appState.value = _appState.value.copy(isLoading = false, error = e.message)
                    }
                }
        }

        fun toggleViewMode() {
            _viewMode.value = if (_viewMode.value == ViewMode.GRID) ViewMode.CATEGORIES else ViewMode.GRID
        }

        fun editDrawer(change: (DrawerSettings) -> DrawerSettings) {
            viewModelScope.launch { settingsRepo.editDrawer(change) }
        }

        fun expandFolder(c: AppCategory?) {
            _appState.value = _appState.value.copy(expandedFolder = c)
        }

        fun updateSearch(q: String) {
            _appState.value = _appState.value.copy(searchQuery = q)
        }

        fun filteredApps(): List<RankedApp> {
            // v8: use debounced query for filtering so AppsScreen doesn't churn on every keystroke.
            val q = debouncedSearchQuery.value
            if (q.isBlank()) return _appState.value.rankedApps
            return searchApps(q)
        }

        /**
         * v10: ranked search over every visible app — SearchMatcher handles Hebrew ↔
         * English spellings, typos and initials; ties go to the app you use more.
         * Private Space apps are only in the pool while the space is unlocked.
         */
        fun searchApps(
            query: String,
            limit: Int = Int.MAX_VALUE,
        ): List<RankedApp> {
            if (query.isBlank()) return emptyList()
            val s = _appState.value
            return (s.rankedApps + s.privateSpaceApps)
                .map { it to it.app.searchScore(query) }
                .filter { it.second > 0 }
                .sortedWith(compareByDescending<Pair<RankedApp, Int>> { it.second }.thenByDescending { it.first.weightScore })
                .take(limit)
                .map { it.first }
        }

        /**
         * v10: what "Recommended now" shows. In Shabbat mode, social, entertainment,
         * game and shopping apps step aside (nothing is blocked — they're still in
         * the Apps page). v20: [first] are the categories the time of day asks for.
         */
        fun homeSuggestions(
            apps: List<RankedApp>,
            shabbatActive: Boolean,
            count: Int = 8,
            first: Set<AppCategory> = emptySet(),
        ): List<RankedApp> =
            (if (shabbatActive) apps.filter { it.app.category !in SHABBAT_QUIET_CATEGORIES } else apps).suggestingFirst(first, count)

        fun navigateToPage(p: LauncherPage) {
            _currentPage.value = p
        }

        fun updateAppearance(u: (AppearanceSettings) -> AppearanceSettings) {
            viewModelScope.launch { settingsRepo.saveAppearance(u(appearance.value)) }
        }

        fun setAppLocked(
            packageName: String,
            locked: Boolean,
        ) {
            viewModelScope.launch {
                if (!appLockManager.setAppLocked(packageName, locked)) {
                    _toastRes.emit(com.ailauncher.app.R.string.locks_unreadable_now)
                } else if (locked && appLockManager.methodOf(LockScope.APPS) == LockMethod.NONE) {
                    _toastRes.emit(com.ailauncher.app.R.string.lock_choose_method_first)
                }
            }
        }

        fun setLayoutLocked(l: Boolean) {
            viewModelScope.launch {
                if (!appLockManager.setLayoutLocked(l)) _toastRes.emit(com.ailauncher.app.R.string.locks_unreadable_now)
            }
        }

        /** v10: pause/resume work apps, lock/unlock Private Space. */
        fun setProfileQuietMode(
            userSerial: Long,
            enabled: Boolean,
        ) {
            if (!installedApps.setQuietMode(userSerial, enabled)) {
                viewModelScope.launch { _toastRes.emit(com.ailauncher.app.R.string.profile_toggle_failed) }
            }
        }

        fun performBackup(d: BackupDestination) {
            viewModelScope.launch {
                when (val r = backupManager.backup(d)) {
                    is BackupManager.BackupResult.Success -> _toastMessage.emit("✓ ${r.path}")
                    is BackupManager.BackupResult.Error -> _toastMessage.emit("✗ ${r.message}")
                }
            }
        }

        // ── v20: the home grid ─────────────────────────────────────────────

        /**
         * Builds the grid once, from the pre-11 widgets and dock (or from nothing on a
         * fresh install). [columns] and [rows] suit the current screen; [providerOf]
         * names a widget id's provider, which only the UI can ask for.
         */
        fun ensureHomeLayout(
            columns: Int,
            rows: Int,
            providerOf: (Int) -> String,
        ) {
            viewModelScope.launch {
                homeMutex.withLock {
                    if (settingsRepo.homeLayoutsFlow.first() != null) return@withLock
                    // The dock carries over only apps that are really there, so wait for the list.
                    appState.first { !it.isLoading && it.rankedApps.isNotEmpty() }
                    val widgetSlots = settingsRepo.widgetsFlow.first()
                    val pages = settingsRepo.pagesFlow.first()
                    val migrated =
                        migrateHome(
                            pages = pages,
                            widgets = widgetSlots,
                            columns = columns,
                            rows = rows,
                            present =
                                dockablePackages() +
                                    hiddenApps.value.hiddenPackages +
                                    hiddenApps.value.privateFolderPackages,
                            providers = widgetSlots.associate { it.widgetId to providerOf(it.widgetId) },
                        )
                    if (migrated.overflowPageIds.isNotEmpty()) {
                        // A run that was cut short may have saved these pages already.
                        val extra =
                            migrated.overflowPageIds
                                .mapIndexed { i, id -> LauncherPage(id, "${i + 2}", "home", isBuiltIn = false) }
                                .filter { page -> (pages.enabledPages + pages.customPages).none { it.id == page.id } }
                        val after = pages.enabledPages.indexOfFirst { it.id == LauncherPage.HOME.id } + 1
                        settingsRepo.savePages(
                            pages.copy(
                                enabledPages = pages.enabledPages.take(after) + extra + pages.enabledPages.drop(after),
                                customPages = pages.customPages + extra,
                            ),
                        )
                    }
                    settingsRepo.saveHomeLayout(migrated.layout)
                }
            }
        }

        /** One edit at a time, each on the freshly stored grid. [change] returns null to refuse. */
        private fun editHome(
            onRefused: suspend () -> Unit = { _toastRes.emit(com.ailauncher.app.R.string.home_no_room) },
            gesture: Any? = null,
            layoutId: String? = null,
            change: (HomeLayout) -> HomeLayout?,
        ) {
            viewModelScope.launch { if (!home.edit(gesture, layoutId, change)) onRefused() }
        }

        /** v20: the open layout and the ones saved beside it. */
        val homeLayouts: StateFlow<HomeLayouts?> = settingsRepo.homeLayoutsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        fun saveHomeLayoutCopy(name: String) =
            editHomeLayouts { it.saveCopy(UUID.randomUUID().toString(), name, from = it.shownId(shownHome.now)) }

        fun renameHomeLayout(
            id: String,
            name: String,
        ) = editHomeLayouts { it.rename(id, name) }

        fun deleteHomeLayout(id: String) = editHomeLayouts { it.delete(id) }

        fun openHomeLayout(id: String) = editHomeLayouts { it.open(id, shownHome.now) }

        /** v20: what [shape] shows from now on; null: the same as always. */
        fun useLayoutFor(
            shape: ScreenShape,
            layoutId: String?,
        ) = editHomeLayouts { it.useFor(shape, layoutId) }

        /** v20: a new layout for [shape], with [rows] that fit it. */
        fun copyLayoutFor(
            shape: ScreenShape,
            name: String,
            rows: Int,
        ) {
            viewModelScope.launch {
                val added = home.editAll { it.addCopyFor(shape, UUID.randomUUID().toString(), it.freeName(name), rows) }
                if (added && shape != shownHome.now) _toastRes.emit(com.ailauncher.app.R.string.screen_copy_ready)
            }
        }

        /** v20: from the size of the launcher's window. */
        fun measured(shape: ScreenShape) = shownHome.measured(shape)

        /** v20: keeps the layout on screen while [who] has something open that is about it. */
        fun holdShape(
            who: Any,
            on: Boolean,
        ) = shownHome.hold(who, on)

        private fun editHomeLayouts(change: (HomeLayouts) -> HomeLayouts?) {
            viewModelScope.launch { home.editAll(change) }
        }

        /** v20: whether there is an edit of this editing session to take back. */
        val canUndoHomeEdit: StateFlow<Boolean> = home.canUndo

        fun undoHomeEdit() {
            viewModelScope.launch { home.undo() }
        }

        /** v20: which entry each stack on the home screen shows. */
        val stackFronts = StackFronts()

        /**
         * v20: everything the home screen does when the launcher comes back to the front. [busy]: the user
         * is still adding a widget. [ownerOf] gives the app a widget is of.
         *
         * What chooses the layout comes first, or the stacks of the wrong one would change.
         */
        suspend fun onReturn(
            busy: Boolean,
            ownerOf: (HomeContent) -> String?,
        ) {
            followTime(busy)
            val layout = shownHome.shown.first()?.layout ?: return
            val hidden = settingsRepo.hiddenAppsFlow.first()
            stackFronts.onReturn(layout, held = busy || homeEditing.value, now = SystemClock.elapsedRealtime()) { item ->
                item.entries.filterNot { hidden.hides(ownerOf(it)) }
            }
        }

        private val _homeEditing = MutableStateFlow(false)

        /** v20: edit mode of the grid pages, where items are dragged, resized and removed. */
        val homeEditing: StateFlow<Boolean> = _homeEditing.asStateFlow()

        /** [onStored] runs after it, and not at all when nothing changed. */
        fun setHomeEditing(
            editing: Boolean,
            onStored: suspend () -> Unit = {},
        ) {
            if (_homeEditing.value == editing) return
            _homeEditing.value = editing
            // Held from before the first edit until after the last, so a session never spans two layouts.
            if (editing) shownHome.hold(_homeEditing, true)
            viewModelScope.launch {
                home.recordUndo(editing)
                // Not when editing began again meanwhile.
                if (!_homeEditing.value) shownHome.hold(_homeEditing, false)
                onStored()
            }
        }

        /** v20: [onStored] runs once [homeLayout] has the item in its new place, or when it has to stay in the old one. */
        fun dropHomeItem(
            id: Long,
            to: Landing,
            newFolderName: String,
            onStored: () -> Unit,
        ) {
            viewModelScope.launch {
                val dropped = homeLayout.value?.find(id)?.second
                if (home.edit { it.drop(id, to.zone, to.x, to.y, to.squarely, newFolderName, smartControl.value.fullMotion) }) {
                    val stored = shownHome.shown.first()?.layout
                    if (dropped != null && stored != null) showInStack(stored, dropped)
                    withTimeoutOrNull(1_000) { homeLayout.first { it == stored } }
                }
                onStored()
            }
        }

        /** v20: a stack that [joined] was dropped on shows what was in front in it. */
        private fun showInStack(
            layout: HomeLayout,
            joined: HomeItem,
        ) {
            if (layout.find(joined.id) != null) return
            val front = stackFronts.front(joined, joined.entries) ?: return
            val stack = layout.zones.flatMap(layout::items).firstOrNull { it.stacked.isNotEmpty() && front in it.entries } ?: return
            stackFronts.show(stack.id, front, SystemClock.elapsedRealtime())
        }

        /** v20: one change from the list of what is in one place. */
        fun editStack(change: (HomeLayout) -> HomeLayout?) = editHome(change = change)

        fun nudgeHomeItem(
            id: Long,
            dx: Int,
            dy: Int,
        ) = editHome { it.nudge(id, dx, dy) }

        /** v20: [onMoved] runs once it is there, and not when there was no room. */
        fun moveHomeItemToPage(
            id: Long,
            pageId: String,
            onMoved: () -> Unit,
        ) {
            viewModelScope.launch {
                if (home.edit { it.moveToPage(id, pageId) }) onMoved() else _toastRes.emit(com.ailauncher.app.R.string.home_no_room)
            }
        }

        fun moveHomeItemToDock(
            id: Long,
            onMoved: () -> Unit,
        ) {
            viewModelScope.launch {
                if (home.edit { it.moveToDock(id) }) onMoved() else _toastRes.emit(com.ailauncher.app.R.string.dock_no_room)
            }
        }

        fun renameHomeFolder(
            folderId: Long,
            name: String,
        ) = editHome(onRefused = {}) { it.renameFolder(folderId, name) }

        fun moveInHomeFolder(
            folderId: Long,
            app: AppRef,
            beside: AppRef,
        ) = editHome(onRefused = {}) { layout ->
            val apps = (layout.find(folderId)?.second?.content as? HomeContent.Folder)?.apps.orEmpty()
            layout.reorderInFolder(folderId, apps.indexOf(app), apps.indexOf(beside))
        }

        /** Out of the folder and onto the page it is used from. */
        fun removeFromHomeFolder(
            folderId: Long,
            app: AppRef,
        ) {
            // This page first, then another one that is there: a layout can still know a deleted page.
            val pageIds = listOf(gridPageId()) + pagesSettings.value.gridPages
            editHome { it.takeOutOfFolder(folderId, app, pageIds) }
        }

        fun addToHomeFolder(
            folderId: Long,
            apps: List<AppRef>,
        ) = editHome(onRefused = {}) { it.addToFolder(folderId, apps) }

        fun createHomeFolders(
            folders: List<HomeContent.Folder>,
            pageId: String,
        ) = editHome { layout ->
            val (next, left) = layout.addFolders(pageId, folders)
            if (left > 0) viewModelScope.launch { _toastRes.emit(com.ailauncher.app.R.string.home_no_room) }
            next
        }

        fun resizeHomeItem(
            id: Long,
            spanX: Int,
            spanY: Int,
            gesture: Any?,
        ) = editHome(onRefused = {}, gesture = gesture) { it.resize(id, spanX, spanY) }

        fun addBlock(
            block: HomeBlock,
            pageId: String,
        ) = editHome { layout ->
            (block.defaultRows downTo 1).firstNotNullOfOrNull { rows ->
                layout.add(pageId, HomeContent.Block(block), layout.columns, rows)
            }
        }

        fun addAppsToHome(
            apps: List<AppRef>,
            pageId: String = gridPageId(),
        ) {
            editHome { layout ->
                val next = layout.addApps(pageId, apps)
                // Some may not fit: keep what did. Either way say what happened, since the
                // app was often added from a page where the result can't be seen.
                val message =
                    if (apps.all { next.holds(pageId, it) }) {
                        com.ailauncher.app.R.string.added_to_home
                    } else {
                        com.ailauncher.app.R.string.home_no_room
                    }
                viewModelScope.launch { _toastRes.emit(message) }
                next
            }
        }

        fun setGridSize(
            columns: Int,
            rows: Int,
        ) = editHome(onRefused = { _toastRes.emit(com.ailauncher.app.R.string.grid_size_refused) }) { it.regrid(columns, rows) }

        /** The grid page on screen, or Home when a list page is. */
        private fun gridPageId(): String = pagesSettings.value.gridPage(currentPage.value.id)

        /** Every profile serial on this device, paused profiles included (see AppRef.resolve). */
        fun profileSerials(): Set<Long> {
            val state = appState.value
            return buildSet {
                state.profiles.forEach { add(it.userSerial) }
                state.rankedApps.forEach { add(it.app.userSerial) }
            }
        }

        fun addWidget(
            widgetId: Int,
            spanX: Int,
            spanY: Int,
            provider: String,
            target: WidgetTarget,
        ) {
            val content = HomeContent.Widget(widgetId, provider)
            viewModelScope.launch {
                // From the store: when the process died meanwhile, this runs before pagesSettings has loaded.
                val pageId = settingsRepo.pagesFlow.first().gridPage(target.pageId)
                // Item ids mean something only in the layout they were picked in. When that is gone, so are they.
                val gone = target.layoutId?.let { settingsRepo.homeLayoutsFlow.first()?.layout(it) == null } == true
                editHome(
                    layoutId = target.layoutId,
                    onRefused = {
                        home.releaseWidget(widgetId)
                        _toastRes.emit(com.ailauncher.app.R.string.home_no_room)
                    },
                ) { layout ->
                    // Takes over the unavailable one's place and size, or joins what is there.
                    val (_, pickedItem, replaces) = target
                    val itemId = pickedItem.takeUnless { gone }
                    val inPlace =
                        when {
                            itemId == null -> null
                            replaces != null -> layout.replaceEntry(itemId, replaces, content)
                            else -> layout.addToStack(itemId, content)
                        }
                    if (itemId != null && inPlace != null) stackFronts.show(itemId, content, SystemClock.elapsedRealtime())
                    // The size the list showed, else whatever smaller size still fits.
                    inPlace ?: sizesUpTo(spanX.coerceIn(1, layout.columns), spanY.coerceIn(1, layout.rows))
                        .firstNotNullOfOrNull { (w, h) -> layout.add(pageId, content, w, h) }
                }
            }
        }

        fun removeHomeItem(id: Long) = editHome(onRefused = {}) { it.remove(id) }

        fun hideApp(p: String) {
            viewModelScope.launch {
                val c = hiddenApps.value
                settingsRepo.saveHiddenApps(c.copy(hiddenPackages = c.hiddenPackages + p))
                forceRefresh()
            }
        }

        fun unhideApp(p: String) {
            viewModelScope.launch {
                val c = hiddenApps.value
                settingsRepo.saveHiddenApps(c.copy(hiddenPackages = c.hiddenPackages - p))
                forceRefresh()
            }
        }

        fun moveToPrivateFolder(p: String) {
            viewModelScope.launch {
                val c = hiddenApps.value
                settingsRepo.saveHiddenApps(c.copy(privateFolderPackages = c.privateFolderPackages + p))
                forceRefresh()
            }
        }

        /** Personal-profile packages the Home dock can show right now (installed, not hidden). */
        fun dockablePackages(): Set<String> =
            appState.value.rankedApps
                .filter { it.app.profile == AppProfile.PERSONAL }
                .mapTo(HashSet()) { it.app.packageName }

        /** The dock item showing [app], if any. */
        fun dockItemFor(
            layout: HomeLayout?,
            app: AppInfo,
        ): HomeItem? {
            val serials = profileSerials()
            val apps = listOf(app)
            return layout?.dockZones?.flatMap(layout::items)?.firstOrNull { item ->
                (item.content as? HomeContent.App)?.app?.resolve(apps, serials) != null
            }
        }

        /** Long-press → Pin to dock / Unpin. */
        fun toggleDockApp(app: AppInfo) {
            editHome(onRefused = {}) { layout ->
                val pinned = dockItemFor(layout, app)
                if (pinned != null) layout.remove(pinned.id) else layout.pinToDock(HomeContent.App(app.ref))
            }
        }

        fun completeOnboarding() {
            // lastSeenVersionCode = current version: someone who just finished onboarding
            // has seen everything there is to see — the "What's New" dialog is for
            // existing users after an update, not a redundant popup right after setup.
            viewModelScope.launch {
                settingsRepo.saveOnboarding(
                    OnboardingState(completed = true, lastSeenVersionCode = com.ailauncher.app.BuildConfig.VERSION_CODE),
                )
                // v20: only a new install; an update keeps the motion it had.
                settingsRepo.saveSmartControl(settingsRepo.smartControlFlow.first().copy(fullMotion = true))
            }
        }

        /** Marks the "What's New" dialog as seen for the currently-installed version. */
        fun markWhatsNewSeen(versionCode: Int) {
            viewModelScope.launch { settingsRepo.saveOnboarding(onboarding.value.copy(lastSeenVersionCode = versionCode)) }
        }

        /**
         * v7 FIX #13: Reset notification badge count when user opens an app.
         */
        fun markAppOpened(packageName: String) {
            viewModelScope.launch {
                try {
                    notificationDao.markOpened(packageName, System.currentTimeMillis())
                } catch (
                    e: Exception,
                ) {
                    Timber.w(e, "markOpened failed for %s", packageName)
                }
                refresh()
            }
        }

        // ── v10: learning from "Recommended now" ───────────────────────────

        private var lastImpressionAt = 0L

        /**
         * Called when the suggestions come into view, with the packages on screen. Counts one
         * impression per suggestion per visit (at most every 5 minutes, so bouncing in and out
         * of an app doesn't count as ignoring everything on screen).
         */
        fun recordImpressions(packages: List<String>) {
            val now = System.currentTimeMillis()
            if (now - lastImpressionAt < IMPRESSION_INTERVAL_MS) return
            lastImpressionAt = now
            viewModelScope.launch { feedback.recordImpressions(packages, now) }
        }

        fun recordSuggestionTap(packageName: String) {
            viewModelScope.launch { feedback.recordTap(packageName) }
        }

        fun resetLearnedSuggestions() {
            viewModelScope.launch {
                feedback.clear()
                forceRefresh()
            }
        }

        // ── v10: update check ──────────────────────────────────────────────

        fun checkForUpdates(force: Boolean) {
            viewModelScope.launch {
                val found = updateChecker.check(force)
                _update.value = found?.takeIf { !updateChecker.isDismissed(it.version) || force }
            }
        }

        fun dismissUpdate() {
            _update.value?.let { updateChecker.dismiss(it.version) }
            _update.value = null
        }

        /**
         * Trigger fresh ML prediction.
         */
        fun runPrediction() {
            viewModelScope.launch {
                try {
                    predictionEngine.predict()
                } catch (e: Exception) {
                    Timber.w(e, "Prediction failed")
                }
            }
        }

        /**
         * Single periodic-refresh tick. Called by the lifecycle-aware loop in
         * LauncherActivity. We expose it (rather than the loop itself) so the
         * Activity can cancel it cleanly via repeatOnLifecycle.
         */
        suspend fun periodicRefreshTick() {
            delay(15 * 60 * 1000L)
            refresh()
            runPrediction()
        }

        companion object {
            private const val CHANGES_PAUSE_MS = 1_000L
            private const val MIN_REFRESH_INTERVAL_MS = 60_000L // 1 min throttle for onResume
            private const val IMPRESSION_INTERVAL_MS = 5 * 60 * 1000L
            val SHABBAT_QUIET_CATEGORIES =
                setOf(
                    AppCategory.SOCIAL,
                    AppCategory.ENTERTAINMENT,
                    AppCategory.GAMES,
                    AppCategory.SHOPPING,
                )
        }
    }
