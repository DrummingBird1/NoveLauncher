package com.ailauncher.app.ui.home

import com.ailauncher.app.data.JewishCalendarService
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.at
import com.ailauncher.app.domain.moments.shown
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v20: keeps the home screen to the time of day, for users who switched that on. Nothing here runs
 * by itself: the launcher calls [update] when the user comes back to it, so the home screen never
 * changes while it is looked at or edited. A failed write (a full disk) is only logged, and the next
 * return tries again: it must not take the home screen down.
 */
@Singleton
class HomeByTime
    @Inject
    constructor(
        private val settings: SettingsRepository,
        private val jewishCalendar: JewishCalendarService,
        private val editor: HomeEditor,
    ) {
        internal var now: () -> LocalDateTime = LocalDateTime::now

        private val mutex = Mutex()

        /** The user picked a moment, and it wasn't shown yet: the home screen was being edited, or the write failed. */
        private var picked = false

        private val _moment = MutableStateFlow<HomeMoment?>(null)

        /** The moment the home screen shows; null without one, or when this is off. */
        val moment: StateFlow<HomeMoment?> = _moment.asStateFlow()

        /** The launcher is in sight, or a widget is on its way to the layout that is open. */
        var inUse = false

        suspend fun update() = mutex.withLock { orLog { follow() } }

        /**
         * Before something is added from outside the home screen, by another app or the settings: it goes where the
         * user will see it, also if edit mode was left on behind that screen.
         */
        suspend fun updateForPin() = mutex.withLock { orLog { follow(evenEditing = !inUse) } }

        private suspend fun follow(evenEditing: Boolean = false) {
            val next =
                withContext(Dispatchers.Default) {
                    val moments = settings.momentsFlow.first()
                    val calendar = settings.appearanceFlow.first().jewishCalendar
                    moments
                        .copy(moments = moments.shown(shabbatUsed = calendar.isUsed))
                        .at(now(), resting = moments.enabled && jewishCalendar.isShabbatModeActive(calendar))
                }
            if (editor.follow(next, picked, evenEditing)) {
                picked = false
                _moment.value = next
            }
        }

        /** Shows the moment [id] until the user goes back to automatic, which is null. */
        suspend fun pin(id: String?) =
            mutex.withLock {
                orLog {
                    settings.editMoments { it.copy(pinnedId = id) }
                    picked = id != null
                    follow()
                }
            }

        private suspend fun orLog(step: suspend () -> Unit) {
            try {
                step()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "The home screen could not follow the time")
            }
        }
    }
