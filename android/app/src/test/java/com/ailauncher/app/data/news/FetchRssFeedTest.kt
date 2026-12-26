package com.ailauncher.app.data.news

import android.app.Application
import com.ailauncher.app.domain.models.NewsSource
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class FetchRssFeedTest {
    private val server = MockWebServer()

    @Before fun start() = server.start()

    @After fun stop() = server.shutdown()

    private fun fetch(
        body: String,
        code: Int = 200,
    ): List<NewsItem> {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
        return runBlocking { fetchRssFeed(NewsSource("s", "Source", server.url("/rss").toString(), "en")) }
    }

    @Test fun `reads an RSS feed`() {
        val items =
            fetch(
                """
                <rss><channel><title>Channel</title>
                <item><title>First</title><link>https://example.com/1</link>
                <description><![CDATA[<p>Some&nbsp;text</p>]]></description><pubDate>today</pubDate></item>
                <item><title>Second</title><link>https://example.com/2</link></item>
                </channel></rss>
                """.trimIndent(),
            )

        assertEquals(NewsItem("First", "Some text", "https://example.com/1", "today", "Source"), items.first())
        assertEquals("https://example.com/2", items[1].link)
    }

    @Test fun `reads the links of an Atom feed`() {
        val items =
            fetch(
                """
                <feed><entry><title>First</title>
                <link rel="replies" href="https://example.com/1/comments"/>
                <link rel="alternate" href="https://example.com/1"/></entry></feed>
                """.trimIndent(),
            )

        assertEquals("https://example.com/1", items.single().link)
    }

    @Test fun `keeps what came before a feed broke off`() {
        val items = fetch("<rss><channel><item><title>First</title></item><item><title>Sec")

        assertEquals(listOf("First"), items.map { it.title })
    }

    @Test fun `a server error is a failure, not an empty list`() {
        assertTrue(runCatching { fetch("", code = 500) }.isFailure)
    }
}
