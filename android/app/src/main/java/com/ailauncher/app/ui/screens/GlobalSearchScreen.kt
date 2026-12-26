package com.ailauncher.app.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AppShortcut
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ailauncher.app.R
import com.ailauncher.app.data.calendar.CalendarRepository
import com.ailauncher.app.data.launcher.AppLauncher
import com.ailauncher.app.domain.home.GuardedApps
import com.ailauncher.app.domain.models.AppInfo
import com.ailauncher.app.domain.search.QuickAnswers
import com.ailauncher.app.domain.search.SearchMatcher
import com.ailauncher.app.domain.search.appsWithSearchableShortcuts
import com.ailauncher.app.domain.search.nameScore
import com.ailauncher.app.ui.KeyboardAsInset
import com.ailauncher.app.ui.LauncherViewModel
import com.ailauncher.app.ui.LocalAppLauncher
import com.ailauncher.app.ui.LocalIconCache
import com.ailauncher.app.ui.findLauncherActivity
import com.ailauncher.app.ui.home.blocks.BlocksViewModel
import com.ailauncher.app.ui.launchApp
import com.ailauncher.app.ui.listPadding
import com.ailauncher.app.ui.openLink
import com.ailauncher.app.ui.openOutside
import com.ailauncher.app.ui.search.QuickAction
import com.ailauncher.app.ui.search.eventResults
import com.ailauncher.app.ui.sideInsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * v6 feature #9: Unified search — apps, contacts, settings, web.
 *
 * v10: apps come from the launcher's own ranked list (LauncherViewModel.searchApps)
 * instead of a fresh PackageManager query, which means:
 * - hidden and private-folder apps no longer leak into search results;
 * - work-profile and (unlocked) Private Space apps are included;
 * - matching is SearchMatcher's: Hebrew ↔ English spellings, typos, initials.
 * Plus an instant-answer card (calculator, unit conversion) from QuickAnswers.
 *
 * v20: app shortcuts ("New message"), quick actions (Wi-Fi, flashlight, …) and calendar events too.
 */
data class SearchResult(
    val type: ResultType,
    val title: String,
    val subtitle: String = "",
    val icon: ImageVector,
    val bitmap: ImageBitmap? = null,
    /** v20: offers something instead of being a match; search stays open after a tap. */
    val isOffer: Boolean = false,
    val action: () -> Unit,
)

/** In the order the groups are listed. */
enum class ResultType(
    @StringRes val displayNameRes: Int,
) {
    APP(R.string.search_type_app),
    SHORTCUT(R.string.search_type_shortcut),
    ACTION(R.string.search_type_action),
    SETTING(R.string.search_type_setting),
    CONTACT(R.string.search_type_contact),
    EVENT(R.string.search_type_event),
    WEB(R.string.search_type_web),
}

internal val SEARCHABLE_SETTINGS_PAGES =
    listOf(
        SettingsPage.APPEARANCE to R.string.settings_appearance,
        SettingsPage.THEMES to R.string.settings_themes,
        SettingsPage.FONTS to R.string.settings_fonts,
        SettingsPage.ICON_SHAPES to R.string.settings_icon_shapes,
        SettingsPage.CLOCK to R.string.settings_clock,
        SettingsPage.PAGES to R.string.settings_pages,
        SettingsPage.HOME_TEMPLATES to R.string.settings_home_templates,
        SettingsPage.MOMENTS to R.string.moments_title,
        SettingsPage.BACKUP to R.string.settings_backup,
        SettingsPage.SECURITY to R.string.settings_security,
        SettingsPage.NEWS_SOURCES to R.string.settings_news_sources,
        SettingsPage.HIDDEN_APPS to R.string.settings_hidden_apps,
        SettingsPage.WALLPAPER to R.string.settings_wallpapers,
        SettingsPage.GESTURES to R.string.settings_gestures,
        SettingsPage.JEWISH_CALENDAR to R.string.settings_jewish_calendar,
        SettingsPage.ABOUT to R.string.settings_about,
        SettingsPage.STATISTICS to R.string.settings_statistics,
        SettingsPage.ICON_PACKS to R.string.settings_icon_packs,
        SettingsPage.NOVA_IMPORT to R.string.nova_title,
    )

@Composable
fun GlobalSearchScreen(
    viewModel: LauncherViewModel,
    onDismiss: () -> Unit,
    calendar: CalendarRepository = hiltViewModel<BlocksViewModel>().calendar,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val iconCache = LocalIconCache.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var answer by remember { mutableStateOf<QuickAnswers.Answer?>(null) }
    var hasLocalMatches by remember { mutableStateOf(true) }
    val focusRequester = remember { FocusRequester() }
    KeyboardAsInset()

    // v20: read when the list of apps changes, not for every letter.
    val appLauncher = LocalAppLauncher.current
    val appState by viewModel.appState.collectAsState()
    val hidden by viewModel.hiddenApps.collectAsState()
    val security by viewModel.security.collectAsState()
    val shortcuts by produceState(emptyList<Pair<AppInfo, ShortcutInfo>>(), appState.rankedApps, hidden, security) {
        val apps = appsWithSearchableShortcuts(appState.rankedApps, hidden, security)
        value = withContext(Dispatchers.IO) { appLauncher.shortcutsOf(apps) }
    }
    val quickActions by produceState(emptyList<QuickAction>()) {
        value = withContext(Dispatchers.IO) { QuickAction.entries.filter { it.isAvailable(context) } }
    }

    // v20: beside the other results, which don't wait for the calendar.
    val appearance by viewModel.appearance.collectAsState()
    val guarded = remember(hidden, security) { GuardedApps(hidden, security) }
    val events = eventResults(query, guarded, appearance.clock.use24Hour, calendar)

    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    // v10: system Back closes the overlay (it used to do nothing).
    androidx.activity.compose.BackHandler(onBack = onDismiss)

    LaunchedEffect(query, shortcuts, quickActions) {
        if (query.isBlank()) {
            results = emptyList()
            answer = null
            return@LaunchedEffect
        }
        delay(120) // let fast typing settle before querying contacts
        answer = withContext(Dispatchers.Default) { QuickAnswers.answer(query) }

        val apps =
            viewModel.searchApps(query, limit = 6).map { ranked ->
                val app = ranked.app
                SearchResult(
                    ResultType.APP,
                    app.label,
                    "",
                    Icons.Rounded.Apps,
                    bitmap = app.icon?.let { d -> iconCache.getOrLoad(app.iconKey) { d } },
                ) { launchApp(context, app) } // routed through the app-lock check
            }

        val shortcutMatches = withContext(Dispatchers.IO) { searchShortcuts(context, appLauncher, shortcuts, query) }
        val actionMatches =
            quickActions
                .map { it to nameScore(query, it.names(resources)) }
                .filter { it.second > 0 }
                .sortedByDescending { it.second }
                .map { (action, _) ->
                    SearchResult(ResultType.ACTION, resources.getString(action.label), "", action.icon) { action.run(context) }
                }

        val contacts = withContext(Dispatchers.IO) { searchContacts(context, query) }

        val settingsMatches =
            SEARCHABLE_SETTINGS_PAGES.mapNotNull { (page, labelRes) ->
                val label = resources.getString(labelRes)
                if (SearchMatcher.score(query, label) >= 58) {
                    SearchResult(ResultType.SETTING, label, "", Icons.Rounded.Settings) {
                        context.startActivity(
                            Intent(context, SettingsActivity::class.java).apply {
                                putExtra(SettingsActivity.EXTRA_SHORTCUT_PAGE, page.name)
                            },
                        )
                    }
                } else {
                    null
                }
            }

        val local = apps + shortcutMatches + actionMatches + settingsMatches + contacts
        hasLocalMatches = local.isNotEmpty() || answer != null

        // Web search fallback — always offered, even when nothing local matched.
        results = local +
            SearchResult(ResultType.WEB, resources.getString(R.string.search_google_for, query), "", Icons.Rounded.Search) {
                context.openLink("https://www.google.com/search?q=${Uri.encode(query)}")
            }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.97f)).clickable(onClick = onDismiss)) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(sideInsets())
                .padding(start = 16.dp, top = 16.dp, end = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_close)) }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(
                            RoundedCornerShape(28.dp),
                        ).background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    if (query.isEmpty()) {
                        Text(
                            stringResource(R.string.search_all_hint),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 16.sp,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = listPadding(),
                modifier = Modifier.testTag("search_results"),
            ) {
                answer?.let { a ->
                    item(key = "answer") {
                        QuickAnswerCard(a, onClick = { copyToClipboard(context, a.copyValue) })
                    }
                }
                if (query.isNotBlank() && !hasLocalMatches && events.all { it.isOffer }) {
                    item {
                        Text(
                            stringResource(R.string.search_no_local_matches),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }
                (results + events).groupBy { it.type }.toSortedMap(compareBy { it.ordinal }).forEach { (type, items) ->
                    item {
                        Text(
                            stringResource(type.displayNameRes),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                    items(items) { result ->
                        Card(
                            Modifier.fillMaxWidth().clickable {
                                result.action()
                                if (!result.isOffer) onDismiss()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (result.bitmap != null) {
                                    Image(result.bitmap, null, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
                                } else {
                                    Box(
                                        Modifier
                                            .size(
                                                36.dp,
                                            ).clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(result.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(result.title, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                                    if (result.subtitle.isNotBlank()) {
                                        Text(
                                            result.subtitle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** v20: the best few of [shortcuts]; of equal matches, the one whose app is used more. */
private fun searchShortcuts(
    context: Context,
    appLauncher: AppLauncher,
    shortcuts: List<Pair<AppInfo, ShortcutInfo>>,
    query: String,
): List<SearchResult> =
    shortcuts
        .map { it to nameScore(query, listOfNotNull(it.second.shortLabel, it.second.longLabel).map(CharSequence::toString)) }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
        .take(MAX_SHORTCUTS)
        .map { (match, _) ->
            val (app, shortcut) = match
            SearchResult(
                ResultType.SHORTCUT,
                (shortcut.shortLabel ?: shortcut.longLabel).toString(),
                app.label,
                Icons.Rounded.AppShortcut,
                bitmap =
                    appLauncher.badgedShortcutIcon(shortcut)?.let { icon ->
                        runCatching { icon.toBitmap(SHORTCUT_ICON_PX, SHORTCUT_ICON_PX).asImageBitmap() }.getOrNull()
                    },
            ) { context.findLauncherActivity()?.launchShortcutWithLockCheck(app, shortcut) }
        }

private const val MAX_SHORTCUTS = 4
private const val SHORTCUT_ICON_PX = 128

/** Contacts by name (only if READ_CONTACTS is granted — silently skipped otherwise). */
private fun searchContacts(
    context: Context,
    query: String,
): List<SearchResult> {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
        return emptyList()
    }
    return try {
        val resolver: ContentResolver = context.contentResolver
        val projection =
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val out = mutableListOf<SearchResult>()
        resolver
            .query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                arrayOf("%$query%"),
                null,
            )?.use { cursor ->
                while (cursor.moveToNext() && out.size < 5) {
                    val name = cursor.getString(0) ?: continue
                    val number = cursor.getString(1) ?: continue
                    out.add(
                        SearchResult(ResultType.CONTACT, name, number, Icons.Rounded.Person) {
                            context.openOutside(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
                        },
                    )
                }
            }
        out
    } catch (_: Exception) {
        emptyList()
    }
}

/**
 * A calculation or conversion result. The text is numbers and Latin unit symbols,
 * so it always runs left to right: as a right-to-left paragraph "5 km = 5000 m" is
 * drawn with its ends swapped. It still sits next to the icon in either layout.
 */
@Composable
internal fun QuickAnswerCard(
    answer: QuickAnswers.Answer,
    onClick: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Calculate, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(
                answer.display,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left,
                style = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Rounded.ContentCopy,
                stringResource(R.string.search_copy_result),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun copyToClipboard(
    context: Context,
    text: String,
) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("NoveLauncher", text))
    // Android 13+ shows its own clipboard confirmation.
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, context.getString(R.string.search_copied, text), Toast.LENGTH_SHORT).show()
    }
}
