package com.ailauncher.app.ui.home.templates

import android.content.res.Resources
import android.text.format.DateUtils
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ailauncher.app.R
import com.ailauncher.app.domain.home.HomeLayout
import com.ailauncher.app.domain.home.HomeTemplate
import com.ailauncher.app.domain.home.KeptHome
import com.ailauncher.app.domain.home.migrateHome
import com.ailauncher.app.domain.home.withTemplate
import com.ailauncher.app.domain.models.PagesSettings
import com.ailauncher.app.ui.LocalReduceMotion
import com.ailauncher.app.ui.home.label
import com.ailauncher.app.ui.screens.OnboardingScreen
import com.ailauncher.app.ui.screens.homeRowsFor

private val HomeTemplate?.title: Int
    get() =
        when (this) {
            null -> R.string.template_standard
            HomeTemplate.CALM -> R.string.template_calm
            HomeTemplate.WORK -> R.string.template_work
            HomeTemplate.FAMILY -> R.string.template_family
            HomeTemplate.EVERYTHING -> R.string.template_everything
        }

private val HomeTemplate?.description: Int
    get() =
        when (this) {
            null -> R.string.template_standard_desc
            HomeTemplate.CALM -> R.string.template_calm_desc
            HomeTemplate.WORK -> R.string.template_work_desc
            HomeTemplate.FAMILY -> R.string.template_family_desc
            HomeTemplate.EVERYTHING -> R.string.template_everything_desc
        }

private fun HomeLayout.filledWith(
    template: HomeTemplate,
    source: TemplateSource,
    resources: Resources,
) = withTemplate(template, source.apps) { resources.getString(it.label) }

/**
 * v20: the first run, with ready-made home screens to choose from. "Standard", which is what is there without a choice,
 * is the screen as it always was. Skipping the rest of the steps keeps a choice that was made.
 */
@Composable
fun FirstRun(
    onComplete: () -> Unit,
    viewModel: HomeTemplatesViewModel = hiltViewModel(),
) {
    val offered by viewModel.offered.collectAsStateWithLifecycle()
    val source by viewModel.source.collectAsStateWithLifecycle()
    // The last step leaves for the system's settings, where Android may end this process: the steps come back, so must the
    // choice. By name, because an update of the app in between may rename the class.
    var chosenName by rememberSaveable { mutableStateOf<String?>(null) }
    val chosen = HomeTemplate.entries.find { it.name == chosenName }
    val rows = homeRowsFor(LocalConfiguration.current)
    val resources = LocalContext.current.resources
    val standard = remember(rows) { migrateHome(PagesSettings(), emptyList(), HomeLayout.DEFAULT_COLUMNS, rows, emptySet()).layout }
    val build = { template: HomeTemplate, apps: TemplateSource -> HomeLayout(rows = standard.rows).filledWith(template, apps, resources) }
    val layout =
        remember(chosen, source, standard, resources) {
            val apps = source
            if (chosen == null || apps == null) null else build(chosen, apps)
        }
    OnboardingScreen(
        onComplete = { viewModel.start(chosen, build, onComplete) },
        homeStep =
            if (offered) {
                {
                    TemplatePicker(
                        choices = listOf(null) + HomeTemplate.entries,
                        chosen = chosen,
                        onChoose = { chosenName = it?.name },
                        layout = layout ?: standard,
                        source = source,
                        viewModel = viewModel,
                    )
                }
            } else {
                null
            },
    )
}

/** v20: ready-made home screens in the settings, and the screens they replaced. */
@Composable
fun HomeTemplatesSection(
    layoutLocked: Boolean,
    viewModel: HomeTemplatesViewModel = hiltViewModel(),
) {
    val source by viewModel.source.collectAsStateWithLifecycle()
    val current by viewModel.current.collectAsStateWithLifecycle()
    val kept by viewModel.kept.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    var template by rememberSaveable { mutableStateOf(HomeTemplate.CALM) }
    // What a confirmed replacement does; null when nothing is being asked.
    var confirming by remember { mutableStateOf<((HomeLayout) -> HomeLayout)?>(null) }
    val apps = source
    val layout = remember(template, apps, current, resources) { apps?.let { current?.filledWith(template, it, resources) } }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.templates_settings_desc), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TemplatePicker(
            choices = HomeTemplate.entries,
            chosen = template,
            onChoose = { template = it ?: template },
            layout = layout,
            source = source,
            viewModel = viewModel,
        )
        if (layoutLocked) {
            Text(
                stringResource(R.string.templates_locked),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Button(
            enabled = !layoutLocked && apps != null && layout != null,
            onClick = { confirming = { now -> now.filledWith(template, requireNotNull(apps), resources) } },
            modifier = Modifier.testTag("template_apply"),
        ) { Text(stringResource(R.string.templates_apply)) }

        if (kept.isNotEmpty()) {
            Text(
                stringResource(R.string.templates_kept),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            kept.forEach { KeptRow(it, enabled = !layoutLocked) { confirming = { _ -> it.layout } } }
        }
    }

    confirming?.let { change ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text(stringResource(R.string.templates_confirm_title)) },
            text = { Text(stringResource(R.string.templates_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.replace(change)
                    confirming = null
                }) { Text(stringResource(R.string.templates_replace)) }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun KeptRow(
    kept: KeptHome,
    enabled: Boolean,
    onRestore: () -> Unit,
) {
    val context = LocalContext.current
    val date =
        remember(kept.keptAt, context) {
            DateUtils.formatDateTime(context, kept.keptAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)
        }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(date, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        TextButton(onClick = onRestore, enabled = enabled) { Text(stringResource(R.string.templates_restore)) }
    }
}

/** The names, what the chosen one is for, and how it looks with the user's own apps. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplatePicker(
    choices: List<HomeTemplate?>,
    chosen: HomeTemplate?,
    onChoose: (HomeTemplate?) -> Unit,
    layout: HomeLayout?,
    source: TemplateSource?,
    viewModel: HomeTemplatesViewModel,
) {
    val use24Hour by viewModel.use24Hour.collectAsStateWithLifecycle()
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            choices.forEach { choice ->
                FilterChip(
                    selected = choice == chosen,
                    onClick = { onChoose(choice) },
                    label = { Text(stringResource(choice.title)) },
                    modifier = Modifier.testTag("template_${choice?.name ?: "STANDARD"}"),
                )
            }
        }
        Text(
            stringResource(chosen.description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (layout == null || source == null) {
            Box(Modifier.heightIn(min = 300.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            val description = stringResource(R.string.template_preview, stringResource(chosen.title))
            Crossfade(layout, animationSpec = if (LocalReduceMotion.current) snap() else tween(), label = "template") { shown ->
                TemplatePreview(shown, source, viewModel.icons, use24Hour, description)
            }
        }
    }
}
