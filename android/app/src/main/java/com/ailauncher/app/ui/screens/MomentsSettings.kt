package com.ailauncher.app.ui.screens

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.TimePickerDisplayMode
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ailauncher.app.R
import com.ailauncher.app.domain.models.AppCategory
import com.ailauncher.app.domain.moments.ALL_DAYS
import com.ailauncher.app.domain.moments.HomeMoment
import com.ailauncher.app.domain.moments.MomentKind
import com.ailauncher.app.domain.moments.MomentSettings
import com.ailauncher.app.domain.moments.shown
import com.ailauncher.app.domain.moments.switchedOn
import com.ailauncher.app.domain.moments.with
import com.ailauncher.app.domain.moments.without
import com.ailauncher.app.ui.LocalReduceMotion
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Calendar
import java.util.Locale
import java.util.UUID

/** A layout a moment can show. */
class LayoutChoice(
    val id: String,
    val name: String,
)

/**
 * v20: the home screen by time of day. [layouts] are the ones a moment can open; empty when only the main one exists.
 * [weekend] fills in the working days the first time. [shabbatMode] is null for users who have
 * nothing of the Jewish calendar on: they don't see the Shabbat moment at all.
 */
@Composable
fun MomentsSection(
    settings: MomentSettings,
    layouts: List<LayoutChoice>,
    weekend: Set<DayOfWeek>,
    shabbatMode: Boolean?,
    onOpenShabbatSettings: () -> Unit,
    onPin: (id: String?) -> Unit,
    onUpdate: ((MomentSettings) -> MomentSettings) -> Unit,
) {
    val shown = settings.shown(shabbatUsed = shabbatMode != null)
    val newName = stringResource(R.string.moment_kind_own)
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SwitchSetting(stringResource(R.string.moments_title), settings.enabled) { on ->
                onUpdate { if (on) it.switchedOn(weekend) else it.copy(enabled = false) }
            }
        }
        item { Note(stringResource(R.string.moments_note)) }
        if (!settings.enabled) return@LazyColumn

        item { SectionLabel(stringResource(R.string.moments_show_now)) }
        item { MomentChoice(settings, shabbatUsed = shabbatMode != null, onPin = onPin) }

        item { SectionLabel(stringResource(R.string.moments_list)) }
        items(shown, key = { it.id }) { moment ->
            MomentCard(
                moment = moment,
                layouts = layouts,
                shabbatMode = shabbatMode == true,
                onOpenShabbatSettings = onOpenShabbatSettings,
                onDelete = { onUpdate { it.without(moment.id) } }.takeIf { moment.kind == MomentKind.OWN },
            ) { change -> onUpdate { all -> all.moments.firstOrNull { it.id == moment.id }?.let { all.with(change(it)) } ?: all } }
        }
        item {
            OutlinedButton(onClick = {
                onUpdate { it.with(HomeMoment(UUID.randomUUID().toString(), name = newName, start = 12 * 60, end = 13 * 60)) }
            }) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.moments_add))
            }
        }
    }
}

/** Automatic, or one moment that stays until automatic is chosen again. */
@Composable
fun MomentChoice(
    settings: MomentSettings,
    shabbatUsed: Boolean,
    onPin: (id: String?) -> Unit,
) = ChipRow {
    val shown = settings.shown(shabbatUsed)
    FilterChip(
        selected = shown.none { it.id == settings.pinnedId },
        onClick = { onPin(null) },
        label = { Text(stringResource(R.string.moments_automatic)) },
    )
    shown.forEach { moment ->
        FilterChip(
            selected = settings.pinnedId == moment.id,
            onClick = { onPin(moment.id) },
            label = { Text(moment.displayName()) },
        )
    }
}

@Composable
fun HomeMoment.displayName(): String = name.ifBlank { stringResource(kind.nameRes) }

@get:StringRes
private val MomentKind.nameRes: Int
    get() =
        when (this) {
            MomentKind.MORNING -> R.string.moment_kind_morning
            MomentKind.WORK -> R.string.moment_kind_work
            MomentKind.EVENING -> R.string.moment_kind_evening
            MomentKind.SHABBAT -> R.string.moment_kind_shabbat
            MomentKind.OWN -> R.string.moment_kind_own
        }

val MomentKind.icon: ImageVector
    get() =
        when (this) {
            MomentKind.MORNING -> Icons.Rounded.WbSunny
            MomentKind.WORK -> Icons.Rounded.Work
            MomentKind.EVENING -> Icons.Rounded.DarkMode
            MomentKind.SHABBAT -> Icons.Rounded.LocalFireDepartment
            MomentKind.OWN -> Icons.Rounded.Schedule
        }

@Composable
private fun MomentCard(
    moment: HomeMoment,
    layouts: List<LayoutChoice>,
    shabbatMode: Boolean,
    onOpenShabbatSettings: () -> Unit,
    onDelete: (() -> Unit)?,
    onChange: ((HomeMoment) -> HomeMoment) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val name = moment.displayName()
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                // How a screen reader knows that the row opens, and whether it is open.
                .semantics {
                    val turn = {
                        open = !open
                        true
                    }
                    if (open) collapse(action = turn) else expand(action = turn)
                }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(moment.kind.icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(name, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                Note(moment.whenText())
            }
            Icon(
                if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                null,
                Modifier.padding(end = 12.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Switch(
                checked = moment.enabled,
                onCheckedChange = { on -> onChange { it.copy(enabled = on) } },
                modifier = Modifier.semantics { contentDescription = name },
            )
        }
        // Without motion the details are simply there.
        if (LocalReduceMotion.current) {
            if (open) MomentDetails(moment, layouts, shabbatMode, onOpenShabbatSettings, onDelete, onChange)
        } else {
            AnimatedVisibility(open) { MomentDetails(moment, layouts, shabbatMode, onOpenShabbatSettings, onDelete, onChange) }
        }
    }
}

@Composable
private fun MomentDetails(
    moment: HomeMoment,
    layouts: List<LayoutChoice>,
    shabbatMode: Boolean,
    onOpenShabbatSettings: () -> Unit,
    onDelete: (() -> Unit)?,
    onChange: ((HomeMoment) -> HomeMoment) -> Unit,
) = Column(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    if (moment.kind == MomentKind.SHABBAT) {
        if (!shabbatMode) {
            Note(stringResource(R.string.moments_shabbat_off))
            TextButton(onClick = onOpenShabbatSettings) { Text(stringResource(R.string.jc_shabbat_mode)) }
        }
    } else {
        if (moment.kind == MomentKind.OWN) {
            // Saved as it is typed, so the text can't fall behind what is stored.
            var name by rememberSaveable { mutableStateOf(moment.name) }
            OutlinedTextField(
                value = name,
                onValueChange = { typed ->
                    name = typed.take(MAX_NAME)
                    onChange { it.copy(name = name) }
                },
                label = { Text(stringResource(R.string.moments_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        ChipRow {
            TimeButton(R.string.moments_from, moment.start) { minutes -> onChange { it.copy(start = minutes) } }
            TimeButton(R.string.moments_until, moment.end) { minutes -> onChange { it.copy(end = minutes) } }
        }
        ChipRow {
            daysInOrder().forEach { day ->
                val selected = day.value in moment.days
                FilterChip(
                    selected = selected,
                    onClick = { onChange { it.copy(days = if (selected) it.days - day.value else it.days + day.value) } },
                    label = { Text(day.getDisplayName(TextStyle.SHORT, currentLocale())) },
                )
            }
        }
    }

    Text(stringResource(R.string.moments_layout), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
    ChipRow {
        (listOf(null) + layouts).forEach { layout ->
            FilterChip(
                // A layout that was deleted since counts as none.
                selected = if (layout == null) layouts.none { it.id == moment.layoutId } else moment.layoutId == layout.id,
                onClick = { onChange { it.copy(layoutId = layout?.id) } },
                label = { Text(layout?.name ?: stringResource(R.string.moments_layout_same)) },
            )
        }
    }
    if (layouts.isEmpty()) Note(stringResource(R.string.moments_layout_hint))

    if (moment.kind != MomentKind.SHABBAT) {
        Text(stringResource(R.string.moments_suggest), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        ChipRow {
            SUGGESTIBLE.forEach { category ->
                val selected = category in moment.suggestFirst
                FilterChip(
                    selected = selected,
                    onClick = {
                        onChange { it.copy(suggestFirst = if (selected) it.suggestFirst - category else it.suggestFirst + category) }
                    },
                    label = { Text(stringResource(category.displayNameRes)) },
                )
            }
        }
    }
    onDelete?.let { TextButton(onClick = it) { Text(stringResource(R.string.moments_delete), color = MaterialTheme.colorScheme.error) } }
}

/** "09:00 – 17:00 · Sun, Mon, Tue", or when Shabbat mode is on. */
@Composable
private fun HomeMoment.whenText(): String {
    if (kind == MomentKind.SHABBAT) return stringResource(R.string.moments_shabbat_when)
    val hours = if (start == end) stringResource(R.string.moments_all_day) else "${clockText(start)} – ${clockText(end)}"
    val locale = currentLocale()
    val on =
        when (days) {
            ALL_DAYS -> stringResource(R.string.moments_every_day)
            emptySet<Int>() -> stringResource(R.string.moments_no_day)
            else -> daysInOrder().filter { it.value in days }.joinToString { it.getDisplayName(TextStyle.SHORT, locale) }
        }
    return "$hours · $on"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeButton(
    @StringRes label: Int,
    minutes: Int,
    onPick: (Int) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { picking = true }) { Text(stringResource(label, clockText(minutes))) }
    if (!picking) return
    val state = rememberTimePickerState(minutes / 60, minutes % 60, DateFormat.is24HourFormat(LocalContext.current))
    var typing by rememberSaveable { mutableStateOf(false) }
    val mode = if (typing) TimePickerDisplayMode.Input else TimePickerDisplayMode.Picker
    // Where there is no height for the clock face, the time is typed.
    val roomForClock = LocalConfiguration.current.screenHeightDp.dp > TimePickerDialogDefaults.MinHeightForTimePicker
    TimePickerDialog(
        onDismissRequest = { picking = false },
        title = { TimePickerDialogDefaults.Title(mode) },
        modeToggleButton = {
            if (roomForClock) TimePickerDialogDefaults.DisplayModeToggle(onDisplayModeChange = { typing = !typing }, displayMode = mode)
        },
        confirmButton = {
            TextButton(onClick = {
                onPick(state.hour * 60 + state.minute)
                picking = false
            }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        if (roomForClock && !typing) TimePicker(state) else TimeInput(state)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
private fun Note(text: String) = Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

/** The week as people here know it: Sunday first in Israel and America, Monday in Europe. */
@Composable
private fun daysInOrder(): List<DayOfWeek> = WeekFields.of(currentLocale()).firstDayOfWeek.let { first -> (0L..6L).map(first::plus) }

@Composable
private fun clockText(minutes: Int): String {
    val time =
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minutes / 60)
            set(Calendar.MINUTE, minutes % 60)
        }
    return DateFormat.getTimeFormat(LocalContext.current).format(time.time)
}

private const val MAX_NAME = 24

private val SUGGESTIBLE = AppCategory.entries - setOf(AppCategory.SYSTEM, AppCategory.UNCATEGORIZED)
