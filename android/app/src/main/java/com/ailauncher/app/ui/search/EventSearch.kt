package com.ailauncher.app.ui.search

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.ailauncher.app.R
import com.ailauncher.app.data.calendar.CalendarRepository
import com.ailauncher.app.domain.agenda.CalendarEvent
import com.ailauncher.app.domain.agenda.EventTime
import com.ailauncher.app.domain.agenda.timeOn
import com.ailauncher.app.domain.home.GuardedApps
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.home.blocks.calendarApps
import com.ailauncher.app.ui.home.blocks.eventIntent
import com.ailauncher.app.ui.home.blocks.rememberCalendarPermission
import com.ailauncher.app.ui.screens.ResultType
import com.ailauncher.app.ui.screens.SearchResult
import com.ailauncher.app.ui.screens.calendarTimeFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale

/**
 * v20: the coming calendar events that match [query]. Until the calendar is allowed it is a row that
 * offers to ask for it, and nothing once Android no longer asks. Hidden by the same rule as in the agenda block.
 */
@Composable
internal fun eventResults(
    query: String,
    guarded: GuardedApps,
    use24Hour: Boolean,
    calendar: CalendarRepository,
): List<SearchResult> {
    val context = LocalContext.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val permission = rememberCalendarPermission()
    val allowed by produceState(false, guarded) {
        value = false
        value =
            withContext(Dispatchers.IO) {
                val apps = context.calendarApps()
                apps.isNotEmpty() && !guarded.hidesEvents(apps)
            }
    }
    val events by produceState(emptyList<CalendarEvent>(), query, allowed, permission.granted) {
        if (query.isBlank() || !allowed || !permission.granted) {
            value = emptyList()
        } else {
            delay(TYPING_PAUSE_MS)
            // A repeating event is found once, at its next time.
            value = calendar.upcoming(query, DAYS_AHEAD).distinctBy { it.eventId }.take(MAX_EVENTS)
        }
    }
    return when {
        query.isBlank() || !allowed || (!permission.granted && permission.blocked) -> {
            emptyList()
        }

        !permission.granted -> {
            listOf(
                SearchResult(
                    ResultType.EVENT,
                    resources.getString(R.string.search_events_offer),
                    resources.getString(R.string.search_events_offer_note),
                    Icons.Rounded.CalendarMonth,
                    isOffer = true,
                    action = permission::request,
                ),
            )
        }

        else -> {
            events.map { event ->
                SearchResult(
                    ResultType.EVENT,
                    event.title.ifEmpty { resources.getString(R.string.agenda_untitled) },
                    event.whenAndWhere(resources, locale, use24Hour),
                    Icons.Rounded.CalendarMonth,
                ) { context.findLauncherActivity()?.openWithLockCheck(eventIntent(event)) }
            }
        }
    }
}

/** "Tomorrow, 9:00 · Main street 5". An event that has already begun is on today. */
internal fun CalendarEvent.whenAndWhere(
    resources: Resources,
    locale: Locale,
    use24Hour: Boolean,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val firstDay = Instant.ofEpochMilli(begin).atZone(if (allDay) ZoneOffset.UTC else zone).toLocalDate()
    val day = maxOf(firstDay, today)
    val dayText =
        when (day) {
            today -> {
                resources.getString(R.string.agenda_today)
            }

            today.plusDays(1) -> {
                resources.getString(R.string.agenda_tomorrow)
            }

            else -> {
                val pattern = DateFormat.getBestDateTimePattern(locale, "EEEdMMM")
                SimpleDateFormat(pattern, locale).format(Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant()))
            }
        }
    val time = calendarTimeFormat(use24Hour, locale)
    val timeText =
        when (val at = timeOn(day, zone)) {
            EventTime.AllDay -> resources.getString(R.string.agenda_all_day)
            is EventTime.From -> time.format(Date(at.millis))
            is EventTime.Until -> resources.getString(R.string.agenda_until, time.format(Date(at.millis)))
        }
    return listOf("$dayText, $timeText", location).filter { it.isNotEmpty() }.joinToString(" · ")
}

private const val TYPING_PAUSE_MS = 120L
private const val DAYS_AHEAD = 180
private const val MAX_EVENTS = 4
