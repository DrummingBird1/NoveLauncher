package com.ailauncher.app.ui.widgets

import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class WaitingWidgetTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test fun `only a place without a widget id leads to its installed widget`() {
        val clock = AppWidgetProviderInfo().apply { provider = ComponentName("clock", "clock.Big") }
        val other = AppWidgetProviderInfo().apply { provider = ComponentName("clock", "clock.Small") }
        shadowOf(AppWidgetManager.getInstance(context)).run {
            addInstalledProvider(other)
            addInstalledProvider(clock)
        }
        assertEquals(clock.provider, waitingWidget(context, 0, "clock/clock.Big")?.provider)
        assertNull("one that was added before", waitingWidget(context, 7, "clock/clock.Big"))
        assertNull("an app that is gone", waitingWidget(context, 0, "gone/gone.Widget"))
        assertNull("nothing stored", waitingWidget(context, 0, ""))
    }
}
