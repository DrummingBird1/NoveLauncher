package com.ailauncher.app.ui.widgets

import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.ailauncher.app.domain.home.HomeContent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class WidgetHostControllerTest {
    private val provider = ComponentName("weather", "weather.Widget")
    private val info =
        AppWidgetProviderInfo().also {
            it.provider = provider
            ReflectionHelpers.setField(it, "providerInfo", ActivityInfo().apply { applicationInfo = ApplicationInfo() })
        }
    private val added = mutableListOf<String>()

    private fun controller(): Triple<ComponentActivity, WidgetHostController, LauncherWidgetHost> {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).get()
        val host = LauncherWidgetHost(activity, 1)
        val controller =
            WidgetHostController(activity, { host }) { _, spanX, spanY, name, target -> added += "$name ${spanX}x$spanY $target" }
        return Triple(activity, controller, host)
    }

    /** The launcher is killed while the user is in the widget's setup screen, and comes back for its result. */
    private fun addAcrossProcessDeath(target: WidgetTarget) {
        val state = Bundle()
        val (_, first) = controller()
        first.add(WidgetOption(info, "Weather", "Weather", 3, 2), target)
        first.onSaveInstanceState(state)
        // Robolectric gives out 0, which Android never does: it means no widget.
        val id = 5
        state.putInt("widget_pending_id", id)

        val (activity, second, host) = controller()
        second.onRestoreInstanceState(state)
        assertEquals("or HomeEditor.reclaimWidgets would delete it at start", setOf(id), host.beingAdded)
        shadowOf(AppWidgetManager.getInstance(activity)).addBoundWidget(id, info)
        second.onActivityResult(WidgetHostController.REQUEST_CONFIGURE, Activity.RESULT_OK)
    }

    @Test fun `a widget lands on the page it was picked on, also after process death`() {
        addAcrossProcessDeath(WidgetTarget("custom_1"))
        assertEquals(listOf("${provider.flattenToString()} 3x2 ${WidgetTarget("custom_1")}"), added)
    }

    @Test fun `and still takes the place of the unavailable one`() {
        val target = WidgetTarget("home", itemId = 7, replaces = HomeContent.Widget(3, "gone/.W"))
        addAcrossProcessDeath(target)
        assertEquals(listOf("${provider.flattenToString()} 3x2 $target"), added)
    }

    @Test fun `and still joins the stack it was picked for`() {
        addAcrossProcessDeath(WidgetTarget("home", itemId = 7))
        assertEquals(listOf("${provider.flattenToString()} 3x2 ${WidgetTarget("home", itemId = 7)}"), added)
    }
}
