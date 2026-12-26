package com.ailauncher.app.data.news

import com.ailauncher.app.domain.models.NewsSettings
import com.ailauncher.app.domain.models.NewsSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class NewsFeedsTest {
    private val one = NewsSource("one", "One", "https://one.example/rss", "en")
    private val two = NewsSource("two", "Two", "https://two.example/rss", "en")

    private var time = 0L
    private var fetches = 0

    /** What each source answers now; a missing one can't be reached. */
    private val online = mutableMapOf<String, List<NewsItem>>()

    private val feeds =
        NewsFeeds(
            fetch = { source ->
                fetches++
                online[source.id] ?: throw IOException("no network")
            },
            now = { time },
        )

    private fun item(title: String) = NewsItem(title, "", "https://example.com/$title", "", "")

    private fun NewsList?.titles() = this?.items?.map { it.title }

    @Test fun `with no network the last good list stays and is marked as old`() =
        runTest {
            online["one"] = listOf(item("a"))
            assertFalse(feeds.load(listOf(one), 10)!!.isStale)

            online.clear()
            val offline = feeds.load(listOf(one), 10, forceRefresh = true)

            assertEquals(listOf("a"), offline.titles())
            assertTrue(offline!!.isStale)
        }

    @Test fun `an empty answer doesn't replace a good list`() =
        runTest {
            online["one"] = listOf(item("a"))
            feeds.load(listOf(one), 10)

            online["one"] = emptyList()
            val list = feeds.load(listOf(one), 10, forceRefresh = true)

            assertEquals(listOf("a"), list.titles())
            assertTrue(list!!.isStale)
        }

    @Test fun `a source that fails keeps its old articles beside the new ones of the others`() =
        runTest {
            online["one"] = listOf(item("a"))
            online["two"] = listOf(item("b"))
            feeds.load(listOf(one, two), 10)

            online.remove("one")
            online["two"] = listOf(item("c"))
            val list = feeds.load(listOf(one, two), 10, forceRefresh = true)

            assertEquals(listOf("a", "c"), list.titles())
            assertTrue(list!!.isStale)
        }

    @Test fun `a source that never answered doesn't make the list old`() =
        runTest {
            online["one"] = listOf(item("a"))

            val list = feeds.load(listOf(one, two), 10)

            assertEquals(listOf("a"), list.titles())
            assertFalse(list!!.isStale)
        }

    @Test fun `a source whose articles don't fit in the list doesn't make it old`() =
        runTest {
            online["one"] = listOf(item("a"), item("b"))
            online["two"] = listOf(item("c"))
            feeds.load(listOf(one, two), 2)

            online.remove("two")
            val list = feeds.load(listOf(one, two), 2, forceRefresh = true)

            assertEquals(listOf("a", "b"), list.titles())
            assertFalse(list!!.isStale)
        }

    @Test fun `nothing now and nothing before is an error`() =
        runTest {
            assertNull(feeds.load(listOf(one), 10))
        }

    @Test fun `a good list is served for ten minutes, then loaded again`() =
        runTest {
            online["one"] = listOf(item("a"))
            feeds.load(listOf(one), 10)
            feeds.load(listOf(one), 10)
            assertEquals(1, fetches)

            time += 10 * 60 * 1000L
            feeds.load(listOf(one), 10)
            assertEquals(2, fetches)
        }

    @Test fun `a failed load is tried again at the next visit`() =
        runTest {
            feeds.load(listOf(one), 10)
            online["one"] = listOf(item("a"))

            assertEquals(listOf("a"), feeds.load(listOf(one), 10).titles())
        }

    @Test fun `other sources or another length load at once`() =
        runTest {
            online["one"] = listOf(item("a"), item("b"))
            online["two"] = listOf(item("c"))
            feeds.load(listOf(one), 10)

            assertEquals(listOf("a"), feeds.load(listOf(one), 1).titles())
            assertEquals(listOf("a", "b", "c"), feeds.load(listOf(one, two), 10).titles())
        }

    @Test fun `every built-in source is https, and a stored id that is gone is ignored`() {
        assertTrue(NewsSource.ALL_SOURCES.all { it.url.startsWith("https://") })

        val stored = NewsSettings(enabledSourceIds = setOf("cnn", "ynet"))
        assertEquals(listOf("ynet"), NewsSource.ALL_SOURCES.filter { it.id in stored.enabledSourceIds }.map { it.id })
    }

    @Test fun `a slow source doesn't hold up the others`() =
        runTest {
            val feeds =
                NewsFeeds(
                    fetch = { source ->
                        delay(if (source == one) 5_000 else 3_000)
                        listOf(item(source.id))
                    },
                )

            val list = feeds.load(listOf(one, two), 10)

            assertEquals(5_000L, testScheduler.currentTime)
            assertEquals(listOf("one", "two"), list.titles())
        }
}
