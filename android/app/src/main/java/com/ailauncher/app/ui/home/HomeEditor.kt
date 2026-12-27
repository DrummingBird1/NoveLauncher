package com.ailauncher.app.ui.home

import android.appwidget.AppWidgetHost
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.gestures.gestureShortcuts
import com.ailauncher.app.domain.gestures.shortcutIdsInUse
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.UndoSteps
import com.ailauncher.app.domain.home.editEach
import com.ailauncher.app.domain.home.editLayout
import com.ailauncher.app.domain.home.idsInUse
import com.ailauncher.app.domain.home.shortcuts
import com.ailauncher.app.domain.home.shown
import com.ailauncher.app.domain.home.shownId
import com.ailauncher.app.domain.home.widgetIds
import com.ailauncher.app.domain.home.withoutApp
import com.ailauncher.app.domain.home.withoutPagesExcept
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.models.SmartControlSettings
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.during
import com.ailauncher.app.ui.widgets.LauncherWidgetHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
 * uses them, since a copied layout shares them with the one it was copied from, and no undo step.
 * A shortcut can be in a gesture too, so those are edited here as well.
 */
@Singleton
class HomeEditor
    @Inject
    constructor(
        private val settings: SettingsRepository,
        private val widgetHost: AppWidgetHost,
        private val appLauncher: AppLauncher,
        private val shownHome: ShownHome,
    ) {
        private val mutex = Mutex()
        private var recording = false
        private var undoSteps = UndoSteps()
            set(value) {
                field = value
                _canUndo.value = value.layouts.isNotEmpty()
            }
        private val _canUndo = MutableStateFlow(false)
        val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

        /**
         * Edits the layout on screen, or [layoutId] if that is still there. False when [change] refused,
         * or there is no layout yet. Edits with the same [gesture] are undone together.
         */
        suspend fun edit(
            gesture: Any? = null,
            layoutId: String? = null,
            change: (HomeLayout) -> HomeLayout?,
        ): Boolean =
            mutex.withLock {
                store({ old, new -> stepsAfter(old, new, gesture) }) { all ->
                    all.editLayout(layoutId?.takeIf { all.layout(it) != null } ?: all.shownId(shownHome.now), change)
                }
            }

        suspend fun editAll(change: (HomeLayouts) -> HomeLayouts?): Boolean =
            mutex.withLock { store({ old, new -> stepsAfter(old, new) }, change) }

        /**
         * Puts a whole home from the settings in place, imported or ready-made. False while the home layout is
         * locked, also if that happened after the page was drawn. The shortcuts of [new] are pinned first, since
         * only then does the system say which of them there are; [change] is told which there aren't.
         */
        suspend fun addMade(
            new: HomeLayout = HomeLayout(),
            change: (HomeLayouts, missing: Set<HomeContent.Shortcut>) -> HomeLayouts?,
        ): Boolean =
            mutex.withLock {
                if (settings.securityFlow.first().isLayoutLocked) return false
                val present = settings.homeLayoutsFlow.first() ?: return false
                val held = present.all + undoSteps.layouts
                val shortcuts = new.shortcuts().toSet()
                var added = false
                try {
                    keepShortcuts(shortcuts, held + new)
                    val missing =
                        shortcuts.filterTo(hashSetOf()) {
                            appLauncher.homeShortcut(it.packageName, it.shortcutId, it.userSerial, pinnedOnly = true) == null
                        }
                    added = store({ old, after -> stepsAfter(old, after) }) { change(it, missing) }
                } finally {
                    if (!added) keepShortcuts(shortcuts, held)
                }
                added
            }

        private fun stepsAfter(
            old: HomeLayouts,
            new: HomeLayouts,
            gesture: Any? = null,
        ): UndoSteps {
            val shape = shownHome.now
            if (!recording || old.shownId(shape) != new.shownId(shape)) return UndoSteps()
            return undoSteps.after(old.shown(shape), new.shown(shape), gesture)
        }

        /**
         * The layout that goes with [moment], see [during]. False, with nothing changed, while the home
         * screen is being edited, unless [evenEditing]. The session then goes on in the new layout, without
         * the undo steps of the old one.
         */
        suspend fun follow(
            moment: HomeMoment?,
            picked: Boolean = false,
            evenEditing: Boolean = false,
        ): Boolean =
            mutex.withLock {
                if (recording && !evenEditing) return false
                store({ _, _ -> UndoSteps() }) { it.during(moment, picked) }
                true
            }

        /** An editing session begins or ends. Its undo steps end with it. */
        suspend fun recordUndo(record: Boolean) {
            mutex.withLock {
                recording = record
                dropSteps()
            }
        }

        private suspend fun dropSteps() = store({ _, _ -> UndoSteps() }) { it }

        suspend fun undo() {
            mutex.withLock {
                var left = UndoSteps()
                val done =
                    store({ _, _ -> left }) { all ->
                        all.editLayout(all.shownId(shownHome.now)) { now ->
                            undoSteps.back(now)?.let { (previous, steps) ->
                                left = steps
                                previous
                            }
                        }
                    }
                // Something else changed the layout, like a restored backup: there is no way back past that.
                if (!done) dropSteps()
            }
        }

        private suspend fun store(
            steps: (old: HomeLayouts, new: HomeLayouts) -> UndoSteps,
            change: (HomeLayouts) -> HomeLayouts?,
        ): Boolean {
            var before: HomeLayouts? = null
            var after: HomeLayouts? = null
            settings.editHomeLayouts { current ->
                before = current
                change(current).also { after = it }
            }
            val old = before ?: return false
            val new = after ?: return false
            val held = old.all + undoSteps.layouts
            undoSteps = steps(old, new)
            giveBack(held, new.all + undoSteps.layouts)
            return true
        }

        private suspend fun giveBack(
            before: List<HomeLayout>,
            after: List<HomeLayout>,
        ) {
            val widgets = before.widgetIds() - after.widgetIds()
            // A stored layout that this version can't read may still have it.
            if (widgets.isNotEmpty()) (widgets - settings.storedWidgetIds().orEmpty()).forEach(::releaseWidget)
            keepShortcuts(before.flatMap { it.shortcuts() } - after.flatMap { it.shortcuts() }.toSet(), after)
        }

        /** Tells the apps of the [changed] shortcuts which ones are used now, by [layouts] or by a gesture. */
        private suspend fun keepShortcuts(
            changed: Collection<HomeContent.Shortcut>,
            layouts: List<HomeLayout>,
        ) {
            // Which shortcuts a layout that can't be read has isn't known, so what is pinned stays as it is.
            if (changed.isEmpty() || settings.hasUnreadableLayouts()) return
            val gestures = settings.smartControlFlow.first()
            changed.map { it.packageName to it.userSerial }.distinct().forEach { (packageName, serial) ->
                appLauncher.keepPinned(packageName, serial, shortcutIdsInUse(layouts, gestures, packageName, serial))
            }
        }

        /**
         * Changes what the gestures do. Here, since an app can drop a shortcut that isn't pinned, and
         * what is pinned depends on the layouts and the undo steps too.
         */
        suspend fun editGestures(change: (SmartControlSettings) -> SmartControlSettings) =
            mutex.withLock {
                var old = emptySet<HomeContent.Shortcut>()
                var new = emptySet<HomeContent.Shortcut>()
                settings.editSmartControl { before ->
                    change(before).also { after ->
                        old = before.gestureShortcuts().toSet()
                        new = after.gestureShortcuts().toSet()
                    }
                }
                val layouts =
                    settings.homeLayoutsFlow
                        .first()
                        ?.all
                        .orEmpty()
                keepShortcuts((old - new) + (new - old), layouts + undoSteps.layouts)
            }

        suspend fun forgetApp(
            packageName: String,
            userSerial: Long,
        ) = mutex.withLock {
            val change = { layout: HomeLayout -> layout.withoutApp(packageName, userSerial) }
            store({ _, _ -> undoSteps.map(change) }) { it.editEach(change) }
        }

        /**
         * Takes the things off pages that were deleted: from the opened layout and every screen's own, which
         * are one home in other shapes. The other layouts keep theirs, see withPagesOf.
         */
        suspend fun forgetDeletedPages() {
            mutex.withLock {
                // Never from defaults: that would read as "every custom page was deleted".
                val pages = settings.storedPagesFlow.first() ?: return
                val keep = (pages.enabledPages + pages.customPages).mapTo(hashSetOf(LauncherPage.HOME.id)) { it.id }
                val change = { layout: HomeLayout -> layout.withoutPagesExcept(keep) }
                store({ _, _ -> undoSteps.map(change) }) { all ->
                    all.idsInUse.fold(all) { left, id -> left.editLayout(id, change) ?: left }
                }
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
         * An editing session that the last screen didn't end, since it was destroyed, ends here.
         */
        suspend fun reclaimWidgets() {
            recordUndo(false)
            settings.homeLayoutsFlow.filterNotNull().first()
            mutex.withLock {
                val used = (settings.storedWidgetIds() ?: return) + undoSteps.layouts.widgetIds()
                val adding = (widgetHost as? LauncherWidgetHost)?.beingAdded.orEmpty()
                val held = runCatching { widgetHost.appWidgetIds.toSet() }.getOrDefault(emptySet())
                (held - used - adding).forEach(::releaseWidget)
            }
        }
    }
