package com.ailauncher.app.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.GuardedApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class OpenBehindLockTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val event = Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/events/7"))
    private val asked = mutableListOf<String>()

    private fun installCalendar() {
        val calendar = ComponentName("calendar", "calendar.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(calendar)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            calendar,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("content")
                addDataAuthority("com.android.calendar", null)
            },
        )
    }

    private fun open(
        guarded: GuardedApps = GuardedApps(),
        from: Context = app,
        rightCode: Boolean = true,
    ) = from.openBehindLock(event, guarded) { name, open ->
        asked += name
        if (rightCode) open()
    }

    private fun assertRefused(message: Int) {
        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals(app.getString(message), ShadowToast.getTextOfLatestToast())
    }

    @Test fun `it opens in a task of its own, once its lock is open`() {
        installCalendar()
        open(rightCode = false)
        assertNull(shadowOf(app).nextStartedActivity)

        open()
        val started = shadowOf(app).nextStartedActivity
        assertEquals(event.data, started.data)
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, started.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertEquals(listOf("calendar", "calendar"), asked)
        assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test fun `an app in the private folder stays behind the Personal Zone`() {
        installCalendar()
        open(GuardedApps(privateFolder = setOf("calendar")))
        assertRefused(R.string.block_app_hidden)
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun `with no app for it, it says so`() {
        open()
        assertRefused(R.string.nothing_opens_this)
    }

    @Test fun `an activity the home app may not open is no crash`() {
        installCalendar()
        val closed =
            object : ContextWrapper(app) {
                override fun startActivity(intent: Intent) = throw SecurityException("not exported")
            }
        open(from = closed)
        assertRefused(R.string.nothing_opens_this)
        assertNotNull(asked.single())
    }
}
