package com.ailauncher.app.ui.home.blocks

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.CalendarContract
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ailauncher.app.data.LauncherNotificationListener
import com.ailauncher.app.data.api.ForecastState
import com.ailauncher.app.data.battery.BatteryState
import com.ailauncher.app.data.media.NowPlaying
import com.ailauncher.app.domain.agenda.Agenda
import com.ailauncher.app.domain.agenda.CalendarEvent
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.domain.models.HiddenAppsSettings
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.launchApp
import com.ailauncher.app.ui.location.DefaultCityNote
import com.ailauncher.app.ui.location.rememberLocationPermission
import com.ailauncher.app.ui.permission.PermissionState
import com.ailauncher.app.ui.permission.rememberPermission

/**
 * v20: a block that shows something live. It follows its source only while it is composed
 * (the pager composes just the visible page) and the launcher is started.
 */
@Composable
fun LiveBlock(
    block: HomeBlock,
    use24Hour: Boolean,
    hidden: HiddenAppsSettings,
    lockedPackages: Set<String>,
    onLongClick: (() -> Unit)?,
    viewModel: BlocksViewModel = hiltViewModel(),
) {
    when (block) {
        HomeBlock.BATTERY -> BatteryBlock(viewModel, onLongClick)
        HomeBlock.MUSIC -> MusicBlock(viewModel, hidden.hiddenPackages + hidden.privateFolderPackages + lockedPackages, onLongClick)
        HomeBlock.WEATHER -> WeatherBlock(viewModel, use24Hour, onLongClick)
        HomeBlock.AGENDA -> AgendaBlock(viewModel, use24Hour, hidden, lockedPackages, onLongClick)
        HomeBlock.CLOCK, HomeBlock.SEARCH, HomeBlock.SUGGESTIONS -> Unit
    }
}

@Composable
private fun BatteryBlock(
    viewModel: BlocksViewModel,
    onLongClick: (() -> Unit)?,
) {
    val context = LocalContext.current
    val state by remember { viewModel.battery.state() }.collectAsStateWithLifecycle(null as BatteryState?)
    BatteryCard(state, onClick = { context.open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }, onLongClick)
}

@Composable
private fun MusicBlock(
    viewModel: BlocksViewModel,
    excluded: Set<String>,
    onLongClick: (() -> Unit)?,
) {
    val context = LocalContext.current
    val music = viewModel.music
    val state by remember(excluded) { music.nowPlaying(excluded) }.collectAsStateWithLifecycle(null as NowPlaying?)
    MusicCard(
        state = state,
        actions = remember { MusicActions(music::previous, music::playOrPause, music::next) },
        onClick = {
            when (val now = state) {
                NowPlaying.NoAccess -> context.openNotificationAccess()
                is NowPlaying.Track -> launchApp(context, now.packageName)
                NowPlaying.Silence, null -> Unit
            }
        },
        onLongClick = onLongClick,
    )
}

@Composable
private fun WeatherBlock(
    viewModel: BlocksViewModel,
    use24Hour: Boolean,
    onLongClick: (() -> Unit)?,
) {
    val location = rememberLocationPermission()
    // Started again when location is allowed: the forecast is then for another place.
    val state by remember(location.granted) { viewModel.forecasts.forecast() }.collectAsStateWithLifecycle(null as ForecastState?)
    var open by rememberSaveable { mutableStateOf(false) }
    WeatherCard(state, use24Hour, onClick = { open = true }, onLongClick)
    if (open) WeatherDialog(state, use24Hour, onDismiss = { open = false }) { DefaultCityNote(location) }
}

@Composable
private fun AgendaBlock(
    viewModel: BlocksViewModel,
    use24Hour: Boolean,
    hidden: HiddenAppsSettings,
    lockedPackages: Set<String>,
    onLongClick: (() -> Unit)?,
) {
    val context = LocalContext.current
    val permission = rememberCalendarPermission()
    val private =
        remember(hidden, lockedPackages) {
            calendarIsPrivate(context.calendarApps(), hidden.hiddenPackages, hidden.privateFolderPackages + lockedPackages)
        }
    val state =
        when {
            !permission.granted -> {
                AgendaState.NoAccess(permission.blocked)
            }

            private -> {
                AgendaState.Private
            }

            else -> {
                val agenda by remember { viewModel.calendar.agenda() }.collectAsStateWithLifecycle(null as Agenda?)
                agenda?.let(AgendaState::Events)
            }
        }
    AgendaCard(
        state = state,
        use24Hour = use24Hour,
        onClick = { if (permission.granted) context.open(calendarIntent(System.currentTimeMillis())) else permission.request() },
        onEvent = { context.open(eventIntent(it)) },
        onLongClick = onLongClick,
    )
}

@Composable
fun rememberCalendarPermission(): PermissionState = rememberPermission(Manifest.permission.READ_CALENDAR, prefsName = "calendar_permission")

/**
 * Whether events must stay off the home screen: a calendar app is locked or in the private
 * folder, or the user hid every one there is. Hiding a spare calendar app changes nothing.
 */
internal fun calendarIsPrivate(
    calendarApps: Set<String>,
    hidden: Set<String>,
    guarded: Set<String>,
): Boolean = calendarApps.any { it in guarded } || (calendarApps.isNotEmpty() && calendarApps.all { it in hidden })

/**
 * Whose lock guards an intent that resolves to [target]. With no default app that is the system's
 * chooser, and a locked app among the [handlers] must not open from there without its lock.
 */
internal fun appToUnlock(
    target: String,
    handlers: List<String>,
    locked: Set<String>,
): String = if (target in handlers) target else handlers.firstOrNull { it in locked } ?: target

private fun Context.calendarApps(): Set<String> =
    packageManager.queryIntentActivities(calendarIntent(0), 0).map { it.activityInfo.packageName }.toSet()

/** The calendar app, open at [time]. */
private fun calendarIntent(time: Long): Intent =
    Intent(
        Intent.ACTION_VIEW,
        ContentUris.withAppendedId(
            CalendarContract.CONTENT_URI
                .buildUpon()
                .appendPath("time")
                .build(),
            time,
        ),
    )

private fun eventIntent(event: CalendarEvent): Intent =
    Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.eventId))
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end)

private fun Context.open(intent: Intent) {
    findLauncherActivity()?.openWithLockCheck(intent)
}

/** This app's own page under notification access, or the list of all apps before Android 11. */
private fun Context.openNotificationAccess() {
    val listener = ComponentName(this, LauncherNotificationListener::class.java).flattenToString()
    val own =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener)
    val hasOwnPage = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && own.resolveActivity(packageManager) != null
    open(if (hasOwnPage) own else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
}
