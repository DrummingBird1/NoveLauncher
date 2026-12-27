package com.ailauncher.app.ui.nova

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Process
import android.os.UserManager
import com.ailauncher.app.AppLocales
import com.ailauncher.app.R
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.home.AppRef
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.NamedLayout
import com.ailauncher.app.domain.home.ScreenShape
import com.ailauncher.app.domain.home.addAndOpen
import com.ailauncher.app.domain.home.freeName
import com.ailauncher.app.domain.home.nova.NovaPhone
import com.ailauncher.app.domain.home.nova.NovaPlan
import com.ailauncher.app.domain.home.nova.withNamesFromNova
import com.ailauncher.app.domain.home.nova.withoutNames
import com.ailauncher.app.domain.home.ownId
import com.ailauncher.app.domain.home.remove
import com.ailauncher.app.domain.home.takeBack
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.appStyle
import com.ailauncher.app.domain.repository.InstalledAppsRepository
import com.ailauncher.app.ui.home.HomeByTime
import com.ailauncher.app.ui.home.HomeEditor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

/** A layout that was just added, with what it takes to go back. */
data class AddedLayout(
    val id: String,
    val name: String,
    val layout: HomeLayout,
    val previousId: String,
    /** The same, unless a moment of the day had its own layout open: then the one that comes back after it. */
    val usualId: String,
    val newPages: List<String>,
    /** Shortcuts their apps no longer offer, so they aren't in the layout after all. */
    val lostShortcuts: Int,
    /** The names from Nova that apps have now and didn't before. */
    val names: Map<AppRef, String> = emptyMap(),
    /** v20: some screens have a layout of their own, which stays on them. */
    val screensKept: Boolean = false,
) {
    /** Whether the user renamed or changed the layout since. Not so when they deleted it: then nothing of it can be lost. */
    fun isChangedIn(all: HomeLayouts): Boolean = all.saved.any { it.id == id && it != NamedLayout(id, name, layout) }
}

/** v20: what the Nova import needs from the phone, and how its layout gets onto the home screen. */
class NovaImporter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val installedApps: InstalledAppsRepository,
        private val appLauncher: AppLauncher,
        private val editor: HomeEditor,
        private val homeByTime: HomeByTime,
    ) {
        fun canPin(): Boolean = appLauncher.hasShortcutAccess()

        suspend fun isLocked(): Boolean = settings.securityFlow.first().isLayoutLocked

        suspend fun isChanged(added: AddedLayout): Boolean = settings.homeLayoutsFlow.first()?.let(added::isChangedIn) == true

        private suspend fun style() = settings.appearanceFlow.first().appStyle(settings.appLooksFlow.first())

        suspend fun phone(): NovaPhone =
            withContext(Dispatchers.Default) {
                val hidden = settings.hiddenAppsFlow.first()
                val pages = settings.pagesFlow.first()
                val home = LauncherPage.HOME.id
                val layouts =
                    settings.homeLayoutsFlow
                        .first()
                        ?.all
                        .orEmpty()
                NovaPhone(
                    apps = installedApps.getInstalledApps(style()),
                    profiles = installedApps.getProfiles(),
                    hidden = hidden.hiddenPackages + hidden.privateFolderPackages,
                    widgets = AppWidgetManager.getInstance(context).installedProviders.mapTo(hashSetOf()) { it.provider.flattenToString() },
                    canPin = canPin(),
                    // Only pages after Home, or the second screen would come before the first.
                    pages =
                        listOf(home) +
                            pages.enabledPages
                                .dropWhile { it.id != home }
                                .drop(1)
                                .filterNot { it.isBuiltIn }
                                .map { it.id },
                    takenPages =
                        (pages.enabledPages + pages.customPages + pages.removedPages.map { it.page })
                            .mapTo(layouts.flatMapTo(hashSetOf()) { it.pages.keys }) { it.id },
                    folderName = AppLocales.wrap(context).getString(R.string.folder_default_name),
                    ownPackage = context.packageName,
                    ownSerial = context.getSystemService(UserManager::class.java).getSerialNumberForUser(Process.myUserHandle()),
                )
            }

        /**
         * Adds the planned layout beside the others and opens it. Null when that isn't possible,
         * and then nothing has changed.
         */
        suspend fun add(plan: NovaPlan): AddedLayout? =
            // Shortcuts and layout go together, so nothing stops this halfway.
            withContext(NonCancellable + Dispatchers.Default) {
                homeByTime.updateForPin()
                val id = UUID.randomUUID().toString()
                val baseName = AppLocales.wrap(context).getString(R.string.nova_layout_name)
                var name = baseName
                var previousId = HomeLayouts.MAIN
                var usualId = HomeLayouts.MAIN
                var screensKept = false
                var layout = plan.layout
                var lost = emptyList<HomeItem>()
                val added =
                    try {
                        editor.addMade(plan.layout) { all, missing ->
                            name = all.freeName(baseName)
                            previousId = all.activeId
                            screensKept = ScreenShape.entries.any { all.ownId(it) != null }
                            usualId = all.byMoment?.usualId ?: all.activeId
                            lost =
                                plan.layout.zones
                                    .flatMap { plan.layout.items(it) }
                                    .filter { it.content in missing }
                            layout = lost.fold(plan.layout) { left, item -> left.remove(item.id) ?: left }
                            all.addAndOpen(id, name, layout)
                        }
                    } catch (e: IOException) {
                        Timber.w(e, "The imported layout could not be saved")
                        false
                    }
                if (added) {
                    AddedLayout(id, name, layout, previousId, usualId, plan.newPages, lost.size, addNames(plan.names), screensKept)
                } else {
                    null
                }
            }

        /**
         * Back to how it was before [add]: the layout goes, and so do the pages that were made for
         * it and the names that came with it. False if the home layout is locked, if the layout was changed
         * since, as that work would go with it, or if this couldn't be saved.
         */
        suspend fun undo(added: AddedLayout): Boolean =
            withContext(NonCancellable + Dispatchers.Default) {
                if (isLocked()) return@withContext false
                try {
                    var isChanged = false
                    editor.editAll { all ->
                        isChanged = added.isChangedIn(all)
                        if (isChanged) return@editAll null
                        all.takeBack(added.id, added.previousId, added.usualId)
                    }
                    if (isChanged) return@withContext false
                    removeUnused(added.newPages)
                    if (added.names.isNotEmpty()) settings.editAppLooks { it.withoutNames(added.names) }
                    true
                } catch (e: IOException) {
                    Timber.w(e, "The import could not be undone")
                    false
                }
            }

        /** Returns the ones that were added. The layout is there by now, so it stays even if this fails. */
        private suspend fun addNames(names: Map<AppRef, String>): Map<AppRef, String> {
            if (names.isEmpty()) return emptyMap()
            var added = emptyMap<AppRef, String>()
            try {
                val apps = installedApps.getInstalledApps(style())
                val serials = (apps.map { it.userSerial } + installedApps.getProfiles().map { it.userSerial }).toSet()
                settings.editAppLooks { before ->
                    before.withNamesFromNova(names, apps, serials).also { after ->
                        added = (after.looks - before.looks.toSet()).associate { it.app to it.name }
                    }
                }
            } catch (e: IOException) {
                Timber.w(e, "The names from Nova could not be saved")
                return emptyMap()
            }
            return added
        }

        private suspend fun removeUnused(newPages: List<String>) {
            val pages = settings.storedPagesFlow.first() ?: return
            val layouts =
                settings.homeLayoutsFlow
                    .first()
                    ?.all
                    .orEmpty()
            val unused = newPages.filter { page -> page != pages.defaultPageId && layouts.all { it.items(page).isEmpty() } }
            if (unused.isEmpty()) return
            settings.savePages(
                pages.copy(
                    enabledPages = pages.enabledPages.filterNot { it.id in unused },
                    customPages = pages.customPages.filterNot { it.id in unused },
                ),
            )
        }
    }
