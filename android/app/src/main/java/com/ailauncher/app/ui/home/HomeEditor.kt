package com.ailauncher.app.ui.home

import android.appwidget.AppWidgetHost
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.editActive
import com.ailauncher.app.domain.home.editEach
import com.ailauncher.app.domain.home.shortcutIds
import com.ailauncher.app.domain.home.shortcuts
import com.ailauncher.app.domain.home.widgetIds
import com.ailauncher.app.domain.home.withoutApp
import com.ailauncher.app.domain.home.withoutPagesExcept
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.ui.widgets.LauncherWidgetHost
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v20: how the launcher changes its home layouts: one edit at a time, each on the freshly
 * stored ones. A widget's id and a shortcut's pin go back to the system only once no layout
 * uses them, since a copied layout shares them with the one it was copied from.
 */
@Singleton
class HomeEditor
    @Inject
    constructor(
        private val settings: SettingsRepository,
        private val widgetHost: AppWidgetHost,
        private val appLauncher: AppLauncher,
    ) {
        private val mutex = Mutex()

        /** Edits the layout on screen. False when [change] refused, or there is no layout yet. */
        suspend fun edit(change: (HomeLayout) -> HomeLayout?): Boolean = editAll { it.editActive(change) }

        suspend fun editAll(change: (HomeLayouts) -> HomeLayouts?): Boolean = mutex.withLock { store(change) }

        private suspend fun store(change: (HomeLayouts) -> HomeLayouts?): Boolean {
            var before: HomeLayouts? = null
            var after: HomeLayouts? = null
            settings.editHomeLayouts { current ->
                before = current
                change(current).also { after = it }
            }
            val old = before ?: return false
            val new = after ?: return false
            giveBack(old.all, new.all)
            return true
        }

        private fun giveBack(
            before: List<HomeLayout>,
            after: List<HomeLayout>,
        ) {
            (before.widgetIds() - after.widgetIds()).forEach(::releaseWidget)
            (before.flatMap { it.shortcuts() } - after.flatMap { it.shortcuts() }.toSet())
                .map { it.packageName to it.userSerial }
                .distinct()
                .forEach { (packageName, serial) ->
                    appLauncher.keepPinned(packageName, serial, after.flatMap { it.shortcutIds(packageName, serial) }.distinct())
                }
        }

        suspend fun forgetApp(
            packageName: String,
            userSerial: Long,
        ) = editAll { all -> all.editEach { it.withoutApp(packageName, userSerial) } }

        /** Takes the open layout's things off pages that were deleted. The other layouts keep theirs, see withPagesOf. */
        suspend fun forgetDeletedPages() {
            mutex.withLock {
                // Never from defaults: that would read as "every custom page was deleted".
                val pages = settings.storedPagesFlow.first() ?: return
                val keep = (pages.enabledPages + pages.customPages).mapTo(hashSetOf(LauncherPage.HOME.id)) { it.id }
                store { all -> all.editActive { it.withoutPagesExcept(keep) } }
            }
        }

        fun releaseWidget(widgetId: Int) {
            try {
                widgetHost.deleteAppWidgetId(widgetId)
            } catch (e: Exception) {
                Timber.w(e, "deleteAppWidgetId failed")
            }
        }

        /**
         * Gives back the widget ids that nothing uses: left behind by a restored backup, a reset, or
         * an add that was cut short. For the launcher's start. Waits for the first layout, which is
         * built from the ids of the versions before 11, and leaves alone what is being added now.
         */
        suspend fun reclaimWidgets() {
            settings.homeLayoutsFlow.filterNotNull().first()
            mutex.withLock {
                val used = settings.storedWidgetIds() ?: return
                val adding = (widgetHost as? LauncherWidgetHost)?.beingAdded.orEmpty()
                val held = runCatching { widgetHost.appWidgetIds.toSet() }.getOrDefault(emptySet())
                (held - used - adding).forEach(::releaseWidget)
            }
        }
    }
