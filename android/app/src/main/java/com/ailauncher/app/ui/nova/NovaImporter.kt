package com.ailauncher.app.ui.nova

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Process
import android.os.UserManager
import com.ailauncher.app.AppLocales
import com.ailauncher.app.R
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeItem
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.addAndOpen
import com.ailauncher.app.domain.home.delete
import com.ailauncher.app.domain.home.nova.NovaPhone
import com.ailauncher.app.domain.home.nova.NovaPlan
import com.ailauncher.app.domain.home.remove
import com.ailauncher.app.domain.home.shortcutIds
import com.ailauncher.app.domain.home.shortcuts
import com.ailauncher.app.domain.home.switchTo
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.repository.InstalledAppsRepository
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
    val previousId: String,
    val newPages: List<String>,
    /** Shortcuts their apps no longer offer, so they aren't in the layout after all. */
    val lostShortcuts: Int,
)

/** v20: what the Nova import needs from the phone, and how its layout gets onto the home screen. */
class NovaImporter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settings: SettingsRepository,
        private val installedApps: InstalledAppsRepository,
        private val appLauncher: AppLauncher,
        private val editor: HomeEditor,
    ) {
        fun canPin(): Boolean = appLauncher.hasShortcutAccess()

        suspend fun isLocked(): Boolean = settings.securityFlow.first().isLayoutLocked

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
                    apps = installedApps.getInstalledApps(settings.appearanceFlow.first().iconPackPackage),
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
                    takenPages = ((pages.enabledPages + pages.customPages).map { it.id } + layouts.flatMap { it.pages.keys }).toSet(),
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
                val before = settings.homeLayoutsFlow.first() ?: return@withContext null
                if (isLocked()) return@withContext null
                val lost = pin(plan.layout, before.all)
                val layout = lost.fold(plan.layout) { layout, item -> layout.remove(item.id) ?: layout }
                val id = UUID.randomUUID().toString()
                val baseName = AppLocales.wrap(context).getString(R.string.nova_layout_name)
                var name = baseName
                val added =
                    try {
                        editor.editAll { all ->
                            name = freeName(baseName, all)
                            all.addAndOpen(id, name, layout)
                        }
                    } catch (e: IOException) {
                        Timber.w(e, "The imported layout could not be saved")
                        false
                    }
                if (added) {
                    AddedLayout(id, name, before.activeId, plan.newPages, lost.size)
                } else {
                    keepPinned(plan.layout, before.all)
                    null
                }
            }

        /**
         * Back to how it was before [add]: the layout goes, and so do the pages that were made for
         * it. False if the home layout is locked or that couldn't be saved.
         */
        suspend fun undo(added: AddedLayout): Boolean =
            withContext(NonCancellable + Dispatchers.Default) {
                if (isLocked()) return@withContext false
                try {
                    editor.editAll { all ->
                        val without = all.delete(added.id)
                        if (all.activeId == added.id) without?.switchTo(added.previousId) ?: without else without
                    }
                    removeUnused(added.newPages)
                    true
                } catch (e: IOException) {
                    Timber.w(e, "The import could not be undone")
                    false
                }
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

        /** Asks the system to keep the shortcuts of [new] too, and returns the ones it doesn't have. */
        private fun pin(
            new: HomeLayout,
            others: List<HomeLayout>,
        ): List<HomeItem> {
            keepPinned(new, others + new)
            return new.zones.flatMap { new.items(it) }.filter { item ->
                val shortcut = item.content as? HomeContent.Shortcut
                shortcut != null &&
                    appLauncher.homeShortcut(shortcut.packageName, shortcut.shortcutId, shortcut.userSerial, pinnedOnly = true) == null
            }
        }

        /** For every app with a shortcut in [new]: its shortcuts in all of [layouts], since each call replaces the whole list. */
        private fun keepPinned(
            new: HomeLayout,
            layouts: List<HomeLayout>,
        ) = new.shortcuts().map { it.packageName to it.userSerial }.distinct().forEach { (packageName, serial) ->
            appLauncher.keepPinned(packageName, serial, layouts.flatMap { it.shortcutIds(packageName, serial) }.distinct())
        }

        private fun freeName(
            base: String,
            all: HomeLayouts,
        ): String {
            val taken = all.saved.mapTo(hashSetOf()) { it.name }
            return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }.first { it !in taken }
        }
    }
