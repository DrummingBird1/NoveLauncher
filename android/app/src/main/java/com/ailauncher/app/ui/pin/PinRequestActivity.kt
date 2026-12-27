package com.ailauncher.app.ui.pin

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.UserHandle
import android.os.UserManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import com.ailauncher.app.AppLocales
import com.ailauncher.app.R
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.home.HomeContent
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeLayouts
import com.ailauncher.app.domain.home.ScreenShape
import com.ailauncher.app.domain.home.addPinned
import com.ailauncher.app.domain.home.ownId
import com.ailauncher.app.domain.models.AppearanceSettings
import com.ailauncher.app.domain.models.LauncherPage
import com.ailauncher.app.domain.repository.SettingsRepository
import com.ailauncher.app.ui.home.HomeByTime
import com.ailauncher.app.ui.home.HomeEditor
import com.ailauncher.app.ui.screens.HOME_ROW_HEIGHT_DP
import com.ailauncher.app.ui.theme.AILauncherTheme
import com.ailauncher.app.ui.widgets.LauncherWidgetHost
import com.ailauncher.app.ui.widgets.MAX_GRID_WIDTH_DP
import com.ailauncher.app.ui.widgets.WIDE_GRID_WIDTH_DP
import com.ailauncher.app.ui.widgets.gridSpan
import com.ailauncher.app.ui.widgets.homeCellWidthDp
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/**
 * v20: "add to Home screen" from another app. The system starts this for the default home
 * app when an app pins a shortcut or a widget (LauncherApps pin requests).
 *
 * The activity has to be exported, so nothing is added without the user pressing Add, and
 * a shortcut is kept only if the system reports it pinned afterwards.
 */
@AndroidEntryPoint
class PinRequestActivity : ComponentActivity() {
    @Inject lateinit var settingsRepo: SettingsRepository

    @Inject lateinit var home: HomeEditor

    @Inject lateinit var homeByTime: HomeByTime

    @Inject lateinit var appLauncher: AppLauncher

    @Inject lateinit var widgetHost: AppWidgetHost

    private lateinit var request: LauncherApps.PinItemRequest
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var adding = false

    // The installed provider behind a widget request, never the one the request describes.
    private var provider: AppWidgetProviderInfo? = null

    private val binder =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                acceptWidget()
            } else {
                releaseWidget()
                finish()
            }
        }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocales.attach(this, newBase))
    }

    override fun onResume() {
        super.onResume()
        AppLocales.onResume(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = savedInstanceState?.getInt(STATE_WIDGET_ID, widgetId) ?: widgetId
        adding = widgetId != AppWidgetManager.INVALID_APPWIDGET_ID
        if (adding) (widgetHost as? LauncherWidgetHost)?.keep(widgetId)
        val pinRequest = readRequest()
        val preview =
            pinRequest?.let {
                request = it
                preview()
            }
        if (preview == null) {
            releaseWidget()
            finish()
            return
        }
        setContent {
            val appearance by settingsRepo.appearanceFlow.collectAsState(initial = AppearanceSettings())
            AILauncherTheme(appearance = appearance) {
                AlertDialog(
                    onDismissRequest = ::finish,
                    title = { Text(stringResource(R.string.pin_confirm_title)) },
                    text = {
                        // No taps through another app's overlay (Android 8–11 let them pass).
                        val view = LocalView.current
                        SideEffect { view.rootView.filterTouchesWhenObscured = true }
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            preview.icon?.let { Image(it, null, Modifier.size(96.dp)) }
                            Text(preview.label, textAlign = TextAlign.Center)
                            Text(
                                preview.owner,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    },
                    confirmButton = { TextButton(onClick = ::add) { Text(stringResource(R.string.pin_add)) } },
                    dismissButton = { TextButton(onClick = ::finish) { Text(stringResource(R.string.action_cancel)) } },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_WIDGET_ID, widgetId)
    }

    // The activity is exported: whatever another app put in the intent must not crash the launcher.
    private fun readRequest(): LauncherApps.PinItemRequest? =
        try {
            getSystemService(LauncherApps::class.java).getPinItemRequest(intent)?.takeIf { it.isValid }
        } catch (e: Exception) {
            Timber.w(e, "Not a pin request")
            null
        }

    private fun accept(options: Bundle? = null): Boolean =
        try {
            request.isValid && request.accept(options)
        } catch (e: Exception) {
            Timber.w(e, "Pin request could not be accepted")
            false
        }

    private class Preview(
        val label: String,
        val icon: ImageBitmap?,
        val owner: String,
    )

    /** What is being pinned, or null when it can't go on the home screen. */
    private fun preview(): Preview? =
        try {
            when (request.requestType) {
                LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT -> {
                    request.shortcutInfo?.takeUnless { isPrivate(it.userHandle) || isKeptAway(it.`package`) }?.let { info ->
                        val label = (info.shortLabel ?: info.longLabel ?: info.id).toString()
                        Preview(label, appLauncher.shortcutIcon(info)?.scaled(), appName(info.`package`))
                    }
                }

                LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET -> {
                    installedProvider()?.let { info ->
                        provider = info
                        val image = info.loadPreviewImage(this, 0) ?: info.loadIcon(this, 0)
                        Preview(info.loadLabel(packageManager), image?.scaled(), appName(info.provider.packageName))
                    }
                }

                else -> {
                    null
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "Pin request could not be read")
            null
        }

    private fun installedProvider(): AppWidgetProviderInfo? {
        val asked = request.getAppWidgetProviderInfo(this) ?: return null
        if (isPrivate(asked.profile) || isKeptAway(asked.provider.packageName)) return null
        return AppWidgetManager
            .getInstance(this)
            .getInstalledProvidersForProfile(asked.profile)
            .firstOrNull { it.provider == asked.provider }
    }

    private fun appName(packageName: String): String =
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            // A work-profile app with no personal copy.
            packageName
        }

    // Hidden and personal-zone apps don't get onto the home screen.
    private fun isKeptAway(packageName: String): Boolean =
        runBlocking { settingsRepo.hiddenAppsFlow.first() }.let {
            packageName in it.hiddenPackages || packageName in it.privateFolderPackages
        }

    private fun Drawable.scaled(): ImageBitmap {
        val longest = maxOf(intrinsicWidth, intrinsicHeight)
        if (longest <= 0) return toBitmap(ICON_PX, ICON_PX).asImageBitmap()
        val scale = ICON_PX / longest.toFloat()
        val width = (intrinsicWidth * scale).toInt().coerceAtLeast(1)
        val height = (intrinsicHeight * scale).toInt().coerceAtLeast(1)
        return toBitmap(width, height).asImageBitmap()
    }

    // Nothing from a Private Space is ever shown on the home screen.
    private fun isPrivate(user: UserHandle): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
            getSystemService(LauncherApps::class.java).getLauncherUserInfo(user)?.userType ==
            UserManager.USER_TYPE_PROFILE_PRIVATE

    private fun add() {
        if (adding) return
        adding = true
        lifecycleScope.launch {
            guarded { addRequested() }
        }
    }

    // Every call on the request goes to the app that made it, and any of them may throw.
    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Pin request failed")
            releaseWidget()
            done(R.string.pin_failed)
        }
    }

    private suspend fun addRequested() {
        // v20: onto the layout the user will see on Home, not the one of the moment they last looked.
        homeByTime.updateForPin()
        val layouts = settingsRepo.homeLayoutsFlow.first()
        when {
            settingsRepo.securityFlow.first().isLayoutLocked -> {
                done(R.string.pin_locked)
            }

            // Ask for room before accepting: an accepted request can't be given back.
            layouts == null || layouts.addPinned(gridPages(), requested()) == null -> {
                done(R.string.home_no_room)
            }

            request.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT -> {
                withContext(NonCancellable) { acceptShortcut() }
            }

            else -> {
                bindWidget()
            }
        }
    }

    /** The item being asked for, to find out whether there is room for it. */
    private fun requested(): HomeContent {
        val info = request.shortcutInfo ?: return HomeContent.Widget(widgetId)
        val serial = getSystemService(UserManager::class.java).getSerialNumberForUser(info.userHandle)
        return HomeContent.Shortcut(info.`package`, info.id, "", serial)
    }

    private suspend fun gridPages(): List<String> {
        val pages = settingsRepo.pagesFlow.first()
        return (listOf(LauncherPage.HOME.id) + pages.enabledPages.filterNot { it.isBuiltIn }.map { it.id }).distinct()
    }

    private suspend fun acceptShortcut() {
        val info = request.shortcutInfo ?: return done(R.string.pin_failed)
        val serial = getSystemService(UserManager::class.java).getSerialNumberForUser(info.userHandle)
        if (!accept()) return done(R.string.pin_failed)
        val pinned =
            appLauncher.homeShortcut(info.`package`, info.id, serial, pinnedOnly = true)
                ?: return done(R.string.pin_failed)
        val label = (pinned.shortLabel ?: pinned.longLabel ?: pinned.id).toString()
        save(HomeContent.Shortcut(info.`package`, info.id, label, serial))
    }

    private fun bindWidget() {
        val info = provider ?: return done(R.string.pin_failed)
        widgetId = widgetHost.allocateAppWidgetId()
        try {
            if (AppWidgetManager.getInstance(this).bindAppWidgetIdIfAllowed(widgetId, info.profile, info.provider, null)) {
                acceptWidget()
            } else {
                binder.launch(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile),
                )
            }
        } catch (e: Exception) {
            Timber.w(e, "Pinned widget could not be bound")
            releaseWidget()
            done(R.string.pin_failed)
        }
    }

    // The asking app configures a pinned widget itself, so no configuration screen here.
    private fun acceptWidget() {
        lifecycleScope.launch(NonCancellable) {
            guarded { addWidget() }
        }
    }

    private suspend fun addWidget() {
        val id = widgetId
        val info = provider
        val options = Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, id) }
        if (info == null || !accept(options)) {
            releaseWidget()
            done(R.string.pin_failed)
            return
        }
        // The request is spent: a dialog recreated from here on must not release the id.
        widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        var saved = false
        try {
            val all = settingsRepo.homeLayoutsFlow.first()
            saved = save(HomeContent.Widget(id, info.provider.flattenToString())) { grid -> span(info, all, grid) }
        } finally {
            if (!saved) widgetHost.deleteAppWidgetId(id)
        }
    }

    /** The cells [info] takes on [grid]. A wrong guess of its width only means a widget a cell too big or small. */
    private fun span(
        info: AppWidgetProviderInfo,
        all: HomeLayouts?,
        grid: HomeLayout,
    ): Pair<Int, Int> {
        val screen = resources.configuration
        val landscape = all?.ownId(ScreenShape.LANDSCAPE)?.let(all::layout) == grid
        val own = landscape || all?.ownId(ScreenShape.LARGE)?.let(all::layout) == grid
        val width = if (landscape) maxOf(screen.screenWidthDp, screen.screenHeightDp) else screen.screenWidthDp
        return info.gridSpan(
            context = this,
            columns = grid.columns,
            rows = grid.rows,
            cellWidthDp = homeCellWidthDp(width, grid.columns, if (own) WIDE_GRID_WIDTH_DP else MAX_GRID_WIDTH_DP),
            cellHeightDp = HOME_ROW_HEIGHT_DP.toFloat(),
        )
    }

    /** Onto every layout in use that has room, see [addPinned]. */
    private suspend fun save(
        content: HomeContent,
        size: (HomeLayout) -> Pair<Int, Int> = { 1 to 1 },
    ): Boolean {
        val pages = gridPages()
        val saved = home.editAll { it.addPinned(pages, content, size) }
        done(if (saved) R.string.added_to_home else R.string.home_no_room)
        return saved
    }

    private fun releaseWidget() {
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) widgetHost.deleteAppWidgetId(widgetId)
        widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    }

    private fun done(message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        finish()
    }

    private companion object {
        const val STATE_WIDGET_ID = "pin_widget_id"
        const val ICON_PX = 288
    }
}
