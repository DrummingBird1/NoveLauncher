package com.ailauncher.app.ui.screens

import android.content.pm.PackageManager
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.ailauncher.app.R
import com.ailauncher.app.data.news.NewsFeeds
import com.ailauncher.app.data.news.NewsItem
import com.ailauncher.app.data.news.newsDate
import com.ailauncher.app.domain.models.NewsSettings
import com.ailauncher.app.domain.models.NewsSource
import com.ailauncher.app.ui.launchApp
import com.ailauncher.app.ui.openLink
import com.ailauncher.app.ui.sideInsets
import kotlinx.coroutines.launch

/** For as long as the process lives, so that leaving the page and coming back doesn't load everything again. */
private val newsFeeds = NewsFeeds()

@Composable
fun NewsScreen(newsSettings: NewsSettings = NewsSettings()) {
    val context = LocalContext.current

    // v5: Toggle between RSS feed and embedded app
    var showEmbeddedApp by remember { mutableStateOf(newsSettings.useEmbeddedApp) }

    if (showEmbeddedApp) {
        // Embedded news app mode
        EmbeddedNewsApp(
            packageName = newsSettings.embeddedAppPackage,
            onSwitchToFeed = { showEmbeddedApp = false },
        )
    } else {
        // RSS feed mode
        RssFeedView(
            newsSettings = newsSettings,
            onSwitchToApp = { showEmbeddedApp = true },
        )
    }
}

@Composable
private fun EmbeddedNewsApp(
    packageName: String,
    onSwitchToFeed: () -> Unit,
) {
    val context = LocalContext.current

    // Known news app packages with their web fallback URLs
    val newsApps =
        mapOf(
            "com.google.android.googlequicksearchbox" to "https://news.google.com/?hl=iw",
            "com.google.android.apps.magazines" to "https://news.google.com/?hl=iw",
            "com.ynet" to "https://www.ynet.co.il",
            "com.walla.android" to "https://www.walla.co.il",
            "com.bbc.mondo" to "https://www.bbc.com/news",
            "com.cnn.mobile.android.phone" to "https://www.cnn.com",
            "com.yahoo.mobile.client.android.yahoo" to "https://news.yahoo.com",
        )

    val isInstalled =
        remember {
            try {
                context.packageManager.getApplicationInfo(packageName, 0)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }

    Column(Modifier.fillMaxSize().statusBarsPadding().windowInsetsPadding(sideInsets())) {
        // Top bar with switch option
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.page_news),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Row {
                // Switch to RSS mode
                IconButton(onClick = onSwitchToFeed) {
                    Icon(Icons.Rounded.RssFeed, stringResource(R.string.news_rss_mode), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // Open external app — go through launchApp so AppLockManager gets a say.
                if (isInstalled) {
                    IconButton(onClick = { launchApp(context, packageName) }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.OpenInNew,
                            stringResource(R.string.news_open_in_app),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // Show WebView with news site
        val webUrl = newsApps[packageName] ?: "https://news.google.com/?hl=iw"
        // v20: on a phone whose WebView is missing or turned off, creating one crashes.
        if (remember { WebView.getCurrentWebViewPackage() } == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.nothing_opens_this), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    webViewClient = WebViewClient()
                    loadUrl(webUrl)
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.destroy() },
        )
    }
}

@Composable
private fun RssFeedView(
    newsSettings: NewsSettings,
    onSwitchToApp: () -> Unit,
) {
    val context = LocalContext.current
    var news by remember { mutableStateOf<List<NewsItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var isStale by remember { mutableStateOf(false) }
    val sources =
        remember(newsSettings) {
            (NewsSource.ALL_SOURCES + newsSettings.customSources).filter { it.id in newsSettings.enabledSourceIds }
        }
    val scope = rememberCoroutineScope()

    fun load(forceRefresh: Boolean = false) {
        scope.launch {
            isLoading = true
            val list = newsFeeds.load(sources, newsSettings.maxArticles, forceRefresh)
            news = list?.items.orEmpty()
            isStale = list?.isStale == true
            failed = list == null
            isLoading = false
        }
    }

    LaunchedEffect(newsSettings) { load() }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(sideInsets())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Newspaper, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.page_news),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Row {
                // v5: Switch to embedded app
                IconButton(onClick = onSwitchToApp) {
                    Icon(
                        Icons.Rounded.PhoneAndroid,
                        stringResource(R.string.news_app_mode),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { load(forceRefresh = true) }) {
                    Icon(Icons.Rounded.Refresh, stringResource(R.string.action_refresh), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (isStale) {
            Text(
                stringResource(R.string.news_showing_cached),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        when {
            isLoading -> {
                Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary) }
            }

            sources.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.news_no_sources),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            failed -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.news_error_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { load(forceRefresh = true) }) { Text(stringResource(R.string.action_retry)) }
                    }
                }
            }

            else -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(news) { item ->
                        Card(
                            Modifier.fillMaxWidth().clickable { context.openLink(item.link) },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    item.source,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    item.title,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.description.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        item.description,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    newsDate(item.pubDate, LocalConfiguration.current.locales[0]),
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
    }
}
