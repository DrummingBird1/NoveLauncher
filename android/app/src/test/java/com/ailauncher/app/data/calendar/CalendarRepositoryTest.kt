package com.ailauncher.app.data.calendar

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Instances
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.domain.agenda.Agenda
import com.ailauncher.app.ui.home.blocks.calendarIsPrivate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class CalendarRepositoryTest {
    /** Stands in for the phone's calendar provider and remembers what it was asked. */
    private class FakeCalendar : ContentProvider() {
        val rows = mutableListOf<Map<String, Any?>>()
        var asked: Uri? = null
        var broken = false

        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            args: Array<out String>?,
            order: String?,
        ): Cursor {
            asked = uri
            check(!broken) { "Secret meeting" }
            return MatrixCursor(projection).apply { rows.forEach { row -> addRow(projection!!.map { row[it] }) } }
        }

        override fun getType(uri: Uri): String? = null

        override fun insert(
            uri: Uri,
            values: ContentValues?,
        ): Uri? = null

        override fun delete(
            uri: Uri,
            selection: String?,
            args: Array<out String>?,
        ) = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            args: Array<out String>?,
        ) = 0
    }

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val calendar = FakeCalendar()
    private val repo by lazy { CalendarRepository(context) }

    private fun row(
        title: String?,
        begin: Long = 1_000,
        visible: Int = 1,
        mine: Int? = null,
        status: Int? = null,
        place: String? = null,
    ) = mapOf(
        Instances.EVENT_ID to title.hashCode().toLong(),
        Instances.TITLE to title,
        Instances.BEGIN to begin,
        Instances.END to begin + 3_600_000,
        Instances.ALL_DAY to 0,
        Instances.EVENT_LOCATION to place,
        Instances.DISPLAY_COLOR to null,
        Instances.VISIBLE to visible,
        Instances.SELF_ATTENDEE_STATUS to mine,
        Instances.STATUS to status,
    )

    @Before fun setUp() {
        ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, calendar)
        shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR)
    }

    private fun titles(matching: String = "") = runBlocking { repo.events(0, 10_000, matching).map { it.title } }

    @Test fun `without the permission the calendar is not even asked`() {
        shadowOf(context).denyPermissions(Manifest.permission.READ_CALENDAR)
        calendar.rows += row("Dentist")
        assertEquals(emptyList<String>(), titles())
        assertEquals(null, calendar.asked)
    }

    @Test fun `hidden calendars, declined and cancelled events are left out`() {
        calendar.rows +=
            listOf(
                row("Dentist"),
                row("Other calendar", visible = 0),
                row("Declined", mine = Attendees.ATTENDEE_STATUS_DECLINED),
                row("Cancelled", status = Instances.STATUS_CANCELED),
                row("Accepted", mine = Attendees.ATTENDEE_STATUS_ACCEPTED, status = Instances.STATUS_CONFIRMED),
            )
        assertEquals(listOf("Dentist", "Accepted"), titles())
        assertEquals(listOf("0", "10000"), calendar.asked!!.pathSegments.takeLast(2))
    }

    @Test fun `a search looks in the title and the place, in any case`() {
        calendar.rows += listOf(row("Lunch with Dana"), row("Meeting", place = "DANA Hotel"), row("Dentist"), row(null))
        assertEquals(listOf("Lunch with Dana", "Meeting"), titles(" dana "))
        assertEquals(4, titles().size)
    }

    @Test fun `upcoming asks for the coming days only`() {
        val before = System.currentTimeMillis()
        runBlocking { repo.upcoming("x", days = 7) }
        val (from, to) =
            calendar.asked!!
                .pathSegments
                .takeLast(2)
                .map { it.toLong() }
        assertTrue(from >= before)
        assertEquals(7 * 86_400_000L, to - from)
    }

    @Test fun `a calendar that fails is an empty one, and nothing about it is logged`() {
        ShadowLog.reset()
        calendar.broken = true
        assertEquals(emptyList<String>(), titles())
        assertFalse(ShadowLog.getLogs().any { "Secret" in "${it.msg} ${it.throwable}" })
    }

    @Test fun `the agenda reads today and tomorrow`() {
        val now = System.currentTimeMillis()
        calendar.rows += row("Now", begin = now)
        val agenda = runBlocking { repo.agenda().first() }
        assertEquals(listOf("Now"), agenda.today.map { it.title })
    }

    @Test fun `a phone without a calendar provider has an empty agenda, not a crash`() {
        val resolver = shadowOf(context.contentResolver)
        resolver.setRegisterContentProviderException(CalendarContract.CONTENT_URI, SecurityException("Failed to find provider"))
        assertEquals(Agenda(), runBlocking { repo.agenda().first() })
    }

    @Test fun `a locked calendar app keeps events off the home screen, a hidden spare one does not`() {
        val apps = setOf("google", "samsung")
        assertFalse(calendarIsPrivate(apps, hidden = setOf("samsung"), guarded = emptySet()))
        assertTrue(calendarIsPrivate(apps, hidden = apps, guarded = emptySet()))
        assertTrue(calendarIsPrivate(apps, hidden = emptySet(), guarded = setOf("google")))
        assertFalse(calendarIsPrivate(emptySet(), hidden = setOf("x"), guarded = setOf("y")))
    }
}
