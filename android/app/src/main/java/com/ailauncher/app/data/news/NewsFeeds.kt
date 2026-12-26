package com.ailauncher.app.data.news

import com.ailauncher.app.domain.models.NewsSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import timber.log.Timber
import java.net.URL

data class NewsItem(
    val title: String,
    val description: String,
    val link: String,
    val pubDate: String,
    val source: String,
)

/** What the news page shows. [isStale]: some of it is from an earlier load, because its source didn't answer now. */
data class NewsList(
    val items: List<NewsItem>,
    val isStale: Boolean = false,
)

/**
 * v8: process-lifetime cache of RSS results. A TTL prevents hammering every feed each time
 * the user swipes onto the news page. Cleared with the process.
 *
 * v20: remembers the last good articles of each source. A feed that can't be reached used to
 * count as an empty one, so without a network an empty list replaced the good one.
 *
 * Not thread-safe: call [load] from one thread. [fetch] does its own switching.
 */
class NewsFeeds(
    private val fetch: suspend (NewsSource) -> List<NewsItem> = ::fetchRssFeed,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lastGood = mutableMapOf<String, List<NewsItem>>()
    private var loaded: NewsList? = null
    private var loadedKey = ""
    private var loadedAt = 0L

    /** Null when there is nothing to show: no source answered, now or before. */
    suspend fun load(
        sources: List<NewsSource>,
        maxArticles: Int,
        forceRefresh: Boolean = false,
    ): NewsList? {
        val key = sources.joinToString(",") { it.id } + "|$maxArticles"
        if (!forceRefresh && key == loadedKey && now() - loadedAt < TTL_MS) return loaded

        // At the same time, so that a slow source doesn't hold up the others.
        val answers = coroutineScope { sources.map { async { it to fetchOrEmpty(it) } }.awaitAll() }.filter { it.second.isNotEmpty() }
        answers.forEach { (source, articles) -> lastGood[source.id] = articles }
        val answered = answers.map { it.first }
        val shown = sources.flatMap { source -> lastGood[source.id].orEmpty().map { source to it } }.take(maxArticles)
        if (shown.isEmpty()) return null
        val list = NewsList(shown.map { it.second }, isStale = shown.any { (source, _) -> source !in answered })
        // With no answer at all (no network) the next visit to the page tries again.
        if (answered.isNotEmpty()) {
            loaded = list
            loadedKey = key
            loadedAt = now()
        }
        return list
    }

    private suspend fun fetchOrEmpty(source: NewsSource): List<NewsItem> =
        try {
            fetch(source)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "News source %s failed", source.id)
            emptyList()
        }

    private companion object {
        const val TTL_MS = 10 * 60 * 1000L
    }
}

/** The articles of one RSS or Atom feed. Throws when the feed can't be reached or read at all. */
internal suspend fun fetchRssFeed(source: NewsSource): List<NewsItem> =
    withContext(Dispatchers.IO) {
        val items = mutableListOf<NewsItem>()
        try {
            val conn = URL(source.url).openConnection()
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.getInputStream().use { stream ->
                val parser = XmlPullParserFactory.newInstance().newPullParser()
                parser.setInput(stream, "UTF-8")
                readItems(parser, source.name, items)
            }
        } catch (e: Exception) {
            // Broken halfway: what was read until then is still news.
            if (items.isEmpty()) throw e
        }
        items
    }

private fun readItems(
    parser: XmlPullParser,
    sourceName: String,
    into: MutableList<NewsItem>,
) {
    var ev = parser.eventType
    var inItem = false
    var title = ""
    var desc = ""
    var link = ""
    var pubDate = ""
    var tag = ""
    while (ev != XmlPullParser.END_DOCUMENT) {
        when (ev) {
            XmlPullParser.START_TAG -> {
                tag = parser.name ?: ""
                if (tag == "item" || tag == "entry") {
                    inItem = true
                    title = ""
                    desc = ""
                    link = ""
                    pubDate = ""
                }
                // Atom has the address in an attribute: <link rel="alternate" href="…"/>.
                if (inItem && tag == "link" && parser.getAttributeValue(null, "rel").let { it == null || it == "alternate" }) {
                    parser.getAttributeValue(null, "href")?.let { link = it }
                }
            }

            XmlPullParser.TEXT -> {
                if (inItem) {
                    val t = parser.text?.trim() ?: ""
                    when (tag) {
                        "title" -> title = t
                        "description", "summary", "content" -> desc = t.replace(Regex("<[^>]*>"), "").replace("&nbsp;", " ").trim()
                        "link" -> link = t
                        "pubDate", "published", "updated" -> pubDate = t
                    }
                }
            }

            XmlPullParser.END_TAG -> {
                if ((parser.name == "item" || parser.name == "entry") && inItem) {
                    inItem = false
                    if (title.isNotBlank()) into.add(NewsItem(title, desc, link, pubDate, sourceName))
                }
                tag = ""
            }
        }
        ev = parser.next()
    }
}
