package com.ailauncher.app.ui.gestures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ailauncher.app.data.IconCache
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.gestures.GestureTargets
import com.ailauncher.app.domain.gestures.gestureShortcuts
import com.ailauncher.app.domain.gestures.shortcutIdsInUse
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.models.AppProfile
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.LockMethod
import com.ailauncher.app.domain.models.LockScope
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.domain.models.appStyle
import com.ailauncher.app.domain.repository.InstalledAppsRepository
import com.ailauncher.app.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** v20: the Gestures page in Settings and the icon swipe in an app's long-press sheet. */
@HiltViewModel
class GesturesViewModel
    @Inject
    constructor(
        private val settingsRepo: SettingsRepository,
        private val installedApps: InstalledAppsRepository,
        private val appLauncher: AppLauncher,
        val iconCache: IconCache,
    ) : ViewModel() {
        /** Null until read. */
        val settings: StateFlow<SmartControlSettings?> =
            settingsRepo.smartControlFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        /** Hidden and private apps are left out, so no list or name here gives them away. */
        val targets: StateFlow<GestureTargets?> =
            combine(
                settingsRepo.hiddenAppsFlow,
                settingsRepo.pagesFlow,
                combine(settingsRepo.appearanceFlow, settingsRepo.appLooksFlow) { appearance, looks -> appearance.appStyle(looks) }
                    .distinctUntilChanged(),
                installedApps.changes.onStart { emit(Unit) },
            ) { hidden, pages, style, _ ->
                val apps = installedApps.getInstalledApps(style)
                val secret = hidden.hiddenPackages + hidden.privateFolderPackages
                GestureTargets(
                    apps = apps.filter { it.profile != AppProfile.PRIVATE && it.packageName !in secret },
                    profileSerials = (apps.map { it.userSerial } + installedApps.getProfiles().map { it.userSerial }).toSet(),
                    pages = pages.enabledPages.ifEmpty { listOf(LauncherPage.HOME) },
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        val lockedApps: StateFlow<Set<String>> =
            settingsRepo.securityFlow
                .map { if (it.methodOf(LockScope.APPS) == LockMethod.NONE) emptySet() else it.lockedAppPackages }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

        suspend fun shortcutsOf(app: AppInfo): List<HomeContent.Shortcut> =
            withContext(Dispatchers.IO) {
                appLauncher.shortcutsFor(app, MAX_SHORTCUTS).map {
                    HomeContent.Shortcut(app.packageName, it.id, (it.shortLabel ?: it.longLabel ?: it.id).toString(), app.userSerial)
                }
            }

        fun edit(change: (SmartControlSettings) -> SmartControlSettings) {
            viewModelScope.launch {
                var before = SmartControlSettings()
                var after = before
                settingsRepo.editSmartControl {
                    before = it
                    after = change(it)
                    after
                }
                keepShortcuts(before, after)
            }
        }

        /** An app can drop a shortcut that isn't pinned, so the ones in use are, like those on the home screen. */
        private suspend fun keepShortcuts(
            before: SmartControlSettings,
            after: SmartControlSettings,
        ) {
            val old = before.gestureShortcuts().toSet()
            val new = after.gestureShortcuts().toSet()
            val changed = (old - new) + (new - old)
            if (changed.isEmpty()) return
            val layout = settingsRepo.homeLayoutFlow.first()
            changed.map { it.packageName to it.userSerial }.distinct().forEach { (packageName, serial) ->
                appLauncher.keepPinned(packageName, serial, shortcutIdsInUse(layout, after, packageName, serial))
            }
        }

        private companion object {
            const val MAX_SHORTCUTS = 20
        }
    }
