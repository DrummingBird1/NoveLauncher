package com.ailauncher.app.data.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Instances
import androidx.core.content.ContextCompat
import com.ailauncher.app.domain.agenda.Agenda
import com.ailauncher.app.domain.agenda.CalendarEvent
import com.ailauncher.app.domain.agenda.agendaOf
import com.ailauncher.app.domain.agenda.agendaRange
import com.ailauncher.app.domain.agenda.changesIn
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v20: reads the phone's calendars. Nothing read here is stored, sent or logged. Without
 * READ_CALENDAR every query is simply empty; asking for it is up to the screen that needs it
 * (rememberCalendarPermission).
 */
@Singleton
class CalendarRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        fun canRead(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

        /**
         * Occurrences that touch [from]..[to] (epoch milliseconds), by start time, from calendars the
         * user shows. Cancelled and declined ones are left out. A [matching] text must appear in the
         * title or the place.
         */
        suspend fun events(
            from: Long,
            to: Long,
            matching: String = "",
        ): List<CalendarEvent> =
            withContext(Dispatchers.IO) {
                if (!canRead()) return@withContext emptyList()
                val range = Instances.CONTENT_URI.buildUpon()
                ContentUris.appendId(range, from)
                ContentUris.appendId(range, to)
                try {
                    context.contentResolver
                        .query(range.build(), COLUMNS, null, null, "${Instances.BEGIN} ASC")
                        ?.use { it.events(matching.trim()) }
                        .orEmpty()
                } catch (_: RuntimeException) {
                    // No calendar provider, or one that failed. The reason may quote an event, so it isn't logged.
                    emptyList()
                }
            }

        /** Events that match [text] in the next [days] days, starting now. */
        suspend fun upcoming(
            text: String,
            days: Int,
        ): List<CalendarEvent> {
            val now = System.currentTimeMillis()
            return events(now, now + TimeUnit.DAYS.toMillis(days.toLong()), text)
        }

        /** Today and tomorrow, again whenever the calendar changes, an event ends or a new day starts. */
        fun agenda(): Flow<Agenda> =
            flow {
                val changed = Channel<Unit>(Channel.CONFLATED)
                val observer =
                    object : ContentObserver(Handler(Looper.getMainLooper())) {
                        override fun onChange(selfChange: Boolean) {
                            changed.trySend(Unit)
                        }
                    }
                try {
                    context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
                } catch (_: SecurityException) {
                    // What Android throws when the calendar provider was removed or disabled.
                }
                try {
                    while (true) {
                        val now = Instant.now()
                        val zone = ZoneId.systemDefault()
                        val range = agendaRange(now, zone)
                        val agenda = agendaOf(events(range.first, range.last), now, zone)
                        emit(agenda)
                        withTimeoutOrNull(agenda.changesIn(now, zone)) { changed.receive() }
                    }
                } finally {
                    context.contentResolver.unregisterContentObserver(observer)
                }
            }

        private fun Cursor.events(matching: String): List<CalendarEvent> =
            buildList {
                while (moveToNext()) {
                    if (getInt(VISIBLE) == 0) continue
                    if (getInt(MY_STATUS) == Attendees.ATTENDEE_STATUS_DECLINED) continue
                    // Null (no status) reads as 0, tentative.
                    if (getInt(STATUS) == Instances.STATUS_CANCELED) continue
                    val event =
                        CalendarEvent(
                            eventId = getLong(EVENT_ID),
                            title = getString(TITLE).orEmpty().trim(),
                            begin = getLong(BEGIN),
                            end = getLong(END),
                            allDay = getInt(ALL_DAY) != 0,
                            location = getString(LOCATION).orEmpty().trim(),
                            color = getInt(COLOR),
                        )
                    if (event.title.contains(matching, ignoreCase = true) ||
                        event.location.contains(matching, ignoreCase = true)
                    ) {
                        add(event)
                    }
                }
            }

        private companion object {
            val COLUMNS =
                arrayOf(
                    Instances.EVENT_ID,
                    Instances.TITLE,
                    Instances.BEGIN,
                    Instances.END,
                    Instances.ALL_DAY,
                    Instances.EVENT_LOCATION,
                    Instances.DISPLAY_COLOR,
                    Instances.VISIBLE,
                    Instances.SELF_ATTENDEE_STATUS,
                    Instances.STATUS,
                )

            // Positions in COLUMNS.
            const val EVENT_ID = 0
            const val TITLE = 1
            const val BEGIN = 2
            const val END = 3
            const val ALL_DAY = 4
            const val LOCATION = 5
            const val COLOR = 6
            const val VISIBLE = 7
            const val MY_STATUS = 8
            const val STATUS = 9
        }
    }
