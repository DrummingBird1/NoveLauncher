package com.ailauncher.app.ui.widgets

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.saveable.Saver
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.models.LauncherPage
import timber.log.Timber

/**
 * v20: where a new widget goes: the page it was picked on, or into the item [itemId] on it, as one more
 * in that place or instead of the unavailable widget [replaces].
 */
data class WidgetTarget(
    val pageId: String,
    val itemId: Long? = null,
    val replaces: HomeContent.Widget? = null,
    /** The layout on screen when it was picked, which [itemId] is an item of. The phone may be turned before the widget is ready. */
    val layoutId: String? = null,
) {
    fun toBundle() =
        Bundle().apply {
            putString("page", pageId)
            itemId?.let { putLong("item", it) }
            replaces?.let {
                putInt("replaces_id", it.widgetId)
                putString("replaces_provider", it.provider)
            }
            layoutId?.let { putString("layout", it) }
        }

    companion object {
        fun from(bundle: Bundle): WidgetTarget? {
            val pageId = bundle.getString("page") ?: return null
            val itemId = if (bundle.containsKey("item")) bundle.getLong("item") else null
            val replaces = bundle.getString("replaces_provider")?.let { HomeContent.Widget(bundle.getInt("replaces_id"), it) }
            return WidgetTarget(pageId, itemId, replaces, bundle.getString("layout"))
        }

        val Saver = Saver<WidgetTarget, Bundle>(save = { it.toBundle() }, restore = ::from)
    }
}

/**
 * v10: the full "add a widget" flow. v20: the widget comes from the launcher's own list.
 *
 * 1. Allocate an id and bind it to the provider, asking the system's permission dialog
 *    the first time.
 * 2. If the widget declares a configuration activity (weather, notes, photo widgets),
 *    run it. Skipping this left those widgets permanently empty.
 * 3. Only then save the item, at the size the list showed.
 *
 * Every exit path that doesn't end in a saved widget releases the id with
 * [AppWidgetHost.deleteAppWidgetId]; a cancelled dialog or configuration used to leak
 * one bound id each time.
 *
 * The configuration step must go through
 * [AppWidgetHost.startAppWidgetConfigureActivityForResult] (configuration activities are
 * usually not exported, and only the host's IntentSender may start them), which reports
 * back through the Activity's onActivityResult, so the Activity forwards that to
 * [onActivityResult].
 */
class WidgetHostController(
    private val activity: ComponentActivity,
    private val host: () -> AppWidgetHost,
    private val onWidgetReady: (widgetId: Int, spanX: Int, spanY: Int, provider: String, target: WidgetTarget) -> Unit,
) {
    private var pendingId = AppWidgetManager.INVALID_APPWIDGET_ID

    /** v20: between the steps of adding a widget; a system dialog or the widget's own setup may be open. */
    val isAdding: Boolean get() = pendingId != AppWidgetManager.INVALID_APPWIDGET_ID

    private var pendingSpanX = 1
    private var pendingSpanY = 1
    private var pendingTarget = WidgetTarget(LauncherPage.HOME.id)

    private val binder =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK || pendingId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                release(pendingId)
            } else {
                configureOrFinish(pendingId)
            }
        }

    fun add(
        option: WidgetOption,
        target: WidgetTarget,
    ) {
        release(pendingId)
        val id = host().allocateAppWidgetId()
        pendingId = id
        pendingSpanX = option.spanX
        pendingSpanY = option.spanY
        pendingTarget = target
        val info = option.info
        try {
            if (AppWidgetManager.getInstance(activity).bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) {
                configureOrFinish(id)
            } else {
                binder.launch(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile),
                )
            }
        } catch (e: Exception) {
            // The provider vanished, or this device has no permission dialog for it.
            Timber.w(e, "Widget could not be bound")
            release(id)
        }
    }

    private fun configureOrFinish(id: Int) {
        val info = AppWidgetManager.getInstance(activity).getAppWidgetInfo(id)
        if (info == null) {
            release(id)
            return
        }
        val configOptional =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
        if (info.configure != null && !configOptional) {
            pendingId = id
            try {
                host().startAppWidgetConfigureActivityForResult(activity, id, 0, REQUEST_CONFIGURE, null)
                return
            } catch (e: Exception) {
                // Broken provider (activity missing). Add it unconfigured rather than losing it.
                Timber.w(e, "Widget configuration activity failed to start")
            }
        }
        finish(id, info)
    }

    /** Forward from Activity.onActivityResult. Returns true if the result was ours. */
    fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
    ): Boolean {
        if (requestCode != REQUEST_CONFIGURE) return false
        val id = pendingId
        val info = AppWidgetManager.getInstance(activity).getAppWidgetInfo(id)
        if (resultCode == Activity.RESULT_OK && info != null) finish(id, info) else release(id)
        return true
    }

    fun onSaveInstanceState(out: Bundle) {
        out.putInt(STATE_PENDING_ID, pendingId)
        out.putIntArray(STATE_PENDING_SPAN, intArrayOf(pendingSpanX, pendingSpanY))
        // The launcher can be killed while a widget's own setup screen is open.
        out.putBundle(STATE_PENDING_TARGET, pendingTarget.toBundle())
    }

    fun onRestoreInstanceState(state: Bundle?) {
        pendingId = state?.getInt(STATE_PENDING_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (pendingId != AppWidgetManager.INVALID_APPWIDGET_ID) (host() as? LauncherWidgetHost)?.keep(pendingId)
        state?.getIntArray(STATE_PENDING_SPAN)?.takeIf { it.size == 2 }?.let {
            pendingSpanX = it[0]
            pendingSpanY = it[1]
        }
        state?.getBundle(STATE_PENDING_TARGET)?.let(WidgetTarget::from)?.let { pendingTarget = it }
    }

    private fun finish(
        id: Int,
        info: AppWidgetProviderInfo,
    ) {
        pendingId = AppWidgetManager.INVALID_APPWIDGET_ID
        onWidgetReady(id, pendingSpanX, pendingSpanY, info.provider.flattenToString(), pendingTarget)
    }

    private fun release(id: Int) {
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            try {
                host().deleteAppWidgetId(id)
            } catch (e: Exception) {
                Timber.w(e, "deleteAppWidgetId failed")
            }
        }
        pendingId = AppWidgetManager.INVALID_APPWIDGET_ID
    }

    companion object {
        internal const val REQUEST_CONFIGURE = 0x4E01
        private const val STATE_PENDING_ID = "widget_pending_id"
        private const val STATE_PENDING_SPAN = "widget_pending_span"
        private const val STATE_PENDING_TARGET = "widget_pending_target"
    }
}
