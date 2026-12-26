package com.ailauncher.app.data.media

import android.app.Application
import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.ailauncher.app.data.LauncherNotificationListener
import com.ailauncher.app.domain.home.GuardedApps
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Which of the phone's media sessions the music block gets to see. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NowPlayingSessionsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun allowAccess() {
        val listener = ComponentName(context, LauncherNotificationListener::class.java).flattenToString()
        Settings.Secure.putString(context.contentResolver, "enabled_notification_listeners", listener)
        play("player", "Song", PlaybackState.STATE_PLAYING)
        play("radio", "News", PlaybackState.STATE_PAUSED)
    }

    private fun play(
        packageName: String,
        title: String,
        state: Int,
    ) {
        val controller = MediaController(context, MediaSession(context, packageName).sessionToken)
        shadowOf(controller).setPackageName(packageName)
        shadowOf(controller).setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).build())
        shadowOf(controller).setPlaybackState(PlaybackState.Builder().setState(state, 0, 1f).build())
        shadowOf(context.getSystemService(MediaSessionManager::class.java)).addController(controller)
    }

    private fun title(guarded: GuardedApps) =
        when (val playing = runBlocking { NowPlayingReader(context).nowPlaying(guarded).first() }) {
            is NowPlaying.Track -> playing.title
            else -> playing.toString()
        }

    @Test fun `a hidden, private or locked player is passed over`() {
        assertEquals("Song", title(GuardedApps()))
        assertEquals("News", title(GuardedApps(hidden = setOf("player"))))
        assertEquals("News", title(GuardedApps(privateFolder = setOf("player"))))
        assertEquals("News", title(GuardedApps(locked = setOf("player"))))
    }

    @Test fun `while the list of locked apps can't be read nothing is shown`() {
        assertEquals("Silence", title(GuardedApps(lockedUnknown = true)))
    }
}
