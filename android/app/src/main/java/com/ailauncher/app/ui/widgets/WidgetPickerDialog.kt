package com.ailauncher.app.ui.widgets

import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.ailauncher.app.R
import com.ailauncher.app.domain.models.ProfileState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** v20: the launcher's own widget list, grouped by app, with a preview and the size of each. */
@Composable
fun WidgetPickerDialog(
    profiles: List<ProfileState>,
    columns: Int,
    rows: Int,
    cellHeightDp: Float,
    excluded: Set<String>,
    onDismiss: () -> Unit,
    onPick: (WidgetOption) -> Unit,
    maxWidthDp: Int = MAX_GRID_WIDTH_DP,
) {
    val context = LocalContext.current
    val cellWidthDp = homeCellWidthDp(LocalConfiguration.current.screenWidthDp, columns, maxWidthDp)
    val catalog by produceState<List<WidgetOption>?>(null, profiles, columns, rows, cellWidthDp, excluded) {
        value = withContext(Dispatchers.IO) { loadWidgetCatalog(context, profiles, columns, rows, cellWidthDp, cellHeightDp, excluded) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var openApp by rememberSaveable { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.widget_picker_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.action_close)) }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.widget_search_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                val all = catalog
                if (all == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    val groups =
                        remember(all, query) {
                            val text = query.trim()
                            all
                                .filter { it.appName.contains(text, ignoreCase = true) || it.label.contains(text, ignoreCase = true) }
                                .groupBy { it.appName }
                        }
                    if (groups.isEmpty()) {
                        Text(stringResource(R.string.widget_none), modifier = Modifier.padding(vertical = 24.dp))
                    }
                    // Rows are keyed, so the list would otherwise stay where the old first row went.
                    val list = rememberLazyListState()
                    LaunchedEffect(query) { list.scrollToItem(0) }
                    LazyColumn(Modifier.fillMaxSize(), list, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        groups.forEach { (app, options) ->
                            // While searching, the matches are what the user came for.
                            val open = query.isNotBlank() || openApp == app
                            item(key = app) {
                                AppRow(app, options, open) { openApp = if (openApp == app) null else app }
                            }
                            if (open) {
                                items(options, key = { it.key }) { option -> WidgetRow(option) { onPick(option) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRow(
    app: String,
    options: List<WidgetOption>,
    open: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val info = options.first().info
    val icon by rememberDrawable(info.provider.packageName + info.profile) {
        // Through LauncherApps: a work app need not exist in the personal profile.
        val app = context.getSystemService(LauncherApps::class.java).getApplicationInfo(info.provider.packageName, 0, info.profile)
        context.packageManager.getUserBadgedIcon(app.loadIcon(context.packageManager), info.profile)
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp)) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } }
        Text(app, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(options.size.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
    }
}

@Composable
private fun WidgetRow(
    option: WidgetOption,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val preview by rememberDrawable(option.key) {
        option.info.loadPreviewImage(context, 0) ?: option.info.loadIcon(context, 0)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            preview?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Inside) }
        }
        Text(option.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Kept left to right, so width stays first in right-to-left languages.
        Text(
            "\u2066${option.spanX} \u00d7 ${option.spanY}\u2069",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Loads a drawable off the main thread; another app's broken resource leaves it empty. */
@Composable
private fun rememberDrawable(
    key: String,
    load: () -> Drawable?,
) = produceState<ImageBitmap?>(null, key) {
    value =
        withContext(Dispatchers.IO) {
            try {
                load()?.let { drawable ->
                    val scale = minOf(1f, MAX_PREVIEW_PX / maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight, 1).toFloat())
                    val width = (drawable.intrinsicWidth * scale).toInt()
                    val height = (drawable.intrinsicHeight * scale).toInt()
                    val bitmap =
                        if (width > 0 && height > 0) drawable.toBitmap(width, height) else drawable.toBitmap(FALLBACK_PX, FALLBACK_PX)
                    bitmap.asImageBitmap()
                }
            } catch (_: Exception) {
                null
            }
        }
}

private const val MAX_PREVIEW_PX = 600f
private const val FALLBACK_PX = 144
