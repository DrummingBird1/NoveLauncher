package com.ailauncher.app.data.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NowPlayingReaderTest {
    private data class S(
        val name: String,
        val playing: Boolean,
        val track: Boolean,
    )

    private fun show(vararg sessions: S) = sessions.toList().toShow({ it.playing }, { it.track })?.name

    @Test fun `what plays wins over what was used last`() {
        assertEquals("podcast", show(S("radio", playing = false, track = true), S("podcast", playing = true, track = true)))
    }

    @Test fun `a paused track stays until something else plays`() {
        assertEquals("radio", show(S("radio", playing = false, track = true), S("video", playing = false, track = true)))
    }

    @Test fun `a session that names no track is not shown`() {
        assertEquals("radio", show(S("game", playing = true, track = false), S("radio", playing = false, track = true)))
        assertNull(show(S("game", playing = true, track = false)))
        assertNull(show())
    }
}
