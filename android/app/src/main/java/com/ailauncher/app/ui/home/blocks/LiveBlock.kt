package com.ailauncher.app.ui.home.blocks

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.CalendarContract
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ailauncher.app.R
import com.ailauncher.app.data.LauncherNotificationListener
import com.ailauncher.app.data.api.ForecastState
import com.ailauncher.app.data.battery.BatteryState
import com.ailauncher.app.data.media.NowPlaying
import com.ailauncher.app.domain.agenda.Agenda
import com.ailauncher.app.domain.agenda.CalendarEvent
import com.ailauncher.app.domain.home.GuardedApps
import com.ailauncher.app.domain.home.HomeBlock
import com.ailauncher.app.ui.HomeRequest
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.launchApp
import com.ailauncher.app.ui.location.DefaultCityNote
import com.ailauncher.app.ui.location.rememberLocationPermission
import com.ailauncher.app.ui.openOutside
import com.ailauncher.app.ui.permission.PermissionState
import com.ailauncher.app.ui.permission.rememberPermission

/**
 * v20: a block that shows something live. It follows its source with the lifecycle of its page
 * (see PageOnScreen): not on a page the pager only keeps ready, nor behind another app.
 */
@Composable
fun LiveBlock(
    block: HomeBlock,
    use24Hour: Boolean,
    guarded: GuardedApps,
    homeRequest: HomeRequest?,
    onLongClick: (() -> Unit)?,
    // The block opened a dialog of its own, or closed it.
    onDialog: (open: Boolean) -> Unit = {},
    viewModel: BlocksViewModel = hiltViewModel(),
) {
    when (block) {
        HomeBlock.BATTERY -> BatteryBlock(viewModel, onLongClick)
        HomeBlock.MUSIC -> MusicBlock(viewModel, guarded, onLongClick)
        HomeBlock.WEATHER -> WeatherBlock(viewModel, use24Hour, homeRequest, onLongClick, onDialog)
        HomeBlock.AGENDA -> AgendaBlock(viewModel, use24Hour, guarded, onLongClick)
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
    guarded: GuardedApps,
    onLongClick: (() -> Unit)?,
) {
    val context = LocalContext.current
    val music = viewModel.music
    val state by remember(guarded) { music.nowPlaying(guarded) }.collectAsStateWithLifecycle(null as NowPlaying?)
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
    homeRequest: HomeRequest?,
    onLongClick: (() -> Unit)?,
    onDialog: (open: Boolean) -> Unit,
) {
    val location = rememberLocationPermission()
    // Started again when location is allowed: the forecast is then for another place.
    val state by remember(location.granted) { viewModel.forecasts.forecast() }.collectAsStateWithLifecycle(null as ForecastState?)
    var open by rememberSaveable { mutableStateOf(false) }
    // Home pressed closes it, like everything else that is open over the grid.
    LaunchedEffect(homeRequest) { if (homeRequest != null) open = false }
    WeatherCard(state, use24Hour, onClick = { open = true }, onLongClick)
    if (open) {
        DisposableEffect(Unit) {
            onDialog(true)
            onDispose { onDialog(false) }
        }
        WeatherDialog(state, use24Hour, onDismiss = { open = false }) {
            if (location.granted) {
                if (state?.forecast?.forDevice == false) NoLocationNote()
            } else {
                DefaultCityNote(location)
            }
        }
    }
}

/** Location is allowed, but the phone has none to give: its location is off, or nothing has asked for one since it started. */
@Composable
private fun NoLocationNote() {
    val context = LocalContext.current
    Column {
        Text(stringResource(R.string.weather_no_location), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { context.openOutside(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) {
            Text(stringResource(R.string.weather_location_settings))
        }
    }
}

@Composable
private fun AgendaBlock(
    viewModel: BlocksViewModel,
    use24Hour: Boolean,
    guarded: GuardedApps,
    onLongClick: (() -> Unit)?,
) {
    val context = LocalContext.current
    val permission = rememberCalendarPermission()
    val hidden = remember(guarded) { guarded.hidesEvents(context.calendarApps()) }
    val state =
        when {
            // First of all: with nothing to show there is no reason to ask for the calendar.
            hidden -> {
                AgendaState.Private
            }

            !permission.granted -> {
                AgendaState.NoAccess(permission.blocked)
            }

            else -> {
                val agenda by remember { viewModel.calendar.agenda() }.collectAsStateWithLifecycle(null as Agenda?)
                agenda?.let(AgendaState::Events)
            }
        }
    AgendaCard(
        state = state,
        use24Hour = use24Hour,
        onClick = {
            if (hidden || permission.granted) context.open(calendarIntent(System.currentTimeMillis())) else permission.request()
        },
        onEvent = { context.open(eventIntent(it)) },
        onLongClick = onLongClick,
    )
}

@Composable
fun rememberCalendarPermission(): PermissionState = rememberPermission(Manifest.permission.READ_CALENDAR, prefsName = "calendar_permission")

/** Every app on the phone that shows a calendar. */
internal fun Context.calendarApps(): Set<String> =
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

internal fun eventIntent(event: CalendarEvent): Intent =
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
