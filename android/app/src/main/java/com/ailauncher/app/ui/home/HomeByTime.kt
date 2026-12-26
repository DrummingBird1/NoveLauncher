package com.ailauncher.app.ui.home

import com.ailauncher.app.data.JewishCalendarService
import com.ailauncher.app.data.SettingsRepository
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.at
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v20: keeps the home screen to the time of day, for users who switched that on. Nothing here runs
 * by itself: the launcher calls [update] when the user comes back to it, so the home screen never
 * changes while it is looked at or edited.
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

        private val _moment = MutableStateFlow<HomeMoment?>(null)

        /** The moment the home screen shows; null without one, or when this is off. */
        val moment: StateFlow<HomeMoment?> = _moment.asStateFlow()

        suspend fun update() {
            val next =
                withContext(Dispatchers.Default) {
                    val moments = settings.momentsFlow.first()
                    val calendar = settings.appearanceFlow.first().jewishCalendar
                    moments.at(now(), resting = moments.enabled && jewishCalendar.isShabbatModeActive(calendar))
                }
            if (editor.follow(next)) _moment.value = next
        }

        /** Shows the moment [id] until the user goes back to automatic, which is null. */
        suspend fun pin(id: String?) {
            settings.editMoments { it.copy(pinnedId = id) }
            update()
        }
    }
