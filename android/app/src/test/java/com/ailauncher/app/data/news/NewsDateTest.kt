package com.ailauncher.app.data.news

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.util.Locale

class NewsDateTest {
    private val utc = ZoneId.of("UTC")

    @Test fun `an RSS date and an Atom date come out the same, in the reader's time zone`() {
        val rss = newsDate("Sun, 27 Dec 2026 14:48:50 +0200", Locale.US, utc)

        assertEquals(rss, newsDate("2026-12-27T12:48:50Z", Locale.US, utc))
        assertTrue(rss, "Dec 27, 2026" in rss && "12:48" in rss)
    }

    @Test fun `what isn't a date stays as it came`() {
        assertEquals("yesterday", newsDate("yesterday", Locale.US, utc))
        assertEquals("", newsDate("", Locale.US, utc))
    }
}
