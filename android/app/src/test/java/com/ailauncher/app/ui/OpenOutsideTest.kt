package com.ailauncher.app.ui

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** checkActivities makes Robolectric throw like a phone does when no app can open the intent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class OpenOutsideTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val message get() = app.getString(R.string.nothing_opens_this)

    @Before fun noAppOpensAnything() = shadowOf(app).checkActivities(true)

    private fun installBrowser() {
        val browser = ComponentName("com.example.browser", "com.example.browser.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(browser)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            browser,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("https")
            },
        )
    }

    @Test fun `a link with no browser says so instead of crashing`() {
        app.openLink("https://example.com")

        assertEquals(message, ShadowToast.getTextOfLatestToast())
    }

    @Test fun `a number with no dialer says so instead of crashing`() {
        app.openOutside(Intent(Intent.ACTION_DIAL, Uri.parse("tel:100")))

        assertEquals(message, ShadowToast.getTextOfLatestToast())
    }

    @Test fun `a link opens without a message when there is a browser`() {
        installBrowser()

        app.openLink("https://example.com")

        assertEquals("https://example.com", shadowOf(app).nextStartedActivity.dataString)
        assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test fun `the next choice opens when the first can't`() {
        installBrowser()

        app.openOutside(viewIntent("market://details?id=x"), viewIntent("https://example.com/x"))

        assertEquals("https://example.com/x", shadowOf(app).nextStartedActivity.dataString)
        assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test fun `the silent variant only reports the failure`() {
        assertFalse(app.tryOpenOutside(viewIntent("https://example.com")))

        assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test fun `only a context outside an activity asks for a new task`() {
        installBrowser()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

        fun page() = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))

        assertTrue(activity.tryOpenOutside(page()))
        assertEquals(0, shadowOf(app).nextStartedActivity.flags and Intent.FLAG_ACTIVITY_NEW_TASK)

        assertTrue(app.tryOpenOutside(page()))
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, shadowOf(app).nextStartedActivity.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test fun `a link never opens inside the home app's own task`() {
        installBrowser()

        Robolectric
            .buildActivity(Activity::class.java)
            .setup()
            .get()
            .openLink("https://example.com")

        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, shadowOf(app).nextStartedActivity.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test fun `a missing picker says so instead of crashing`() {
        val picker =
            object : ActivityResultLauncher<String>() {
                override val contract: ActivityResultContract<String, *> get() = error("unused")

                override fun launch(
                    input: String,
                    options: ActivityOptionsCompat?,
                ) = app.startActivity(Intent(input).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

                override fun unregister() = Unit
            }

        app.openOutside(picker, "pick")

        assertEquals(message, ShadowToast.getTextOfLatestToast())
    }
}
