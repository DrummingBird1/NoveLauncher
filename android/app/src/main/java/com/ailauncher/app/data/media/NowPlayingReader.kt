package com.ailauncher.app.data.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.MediaSessionManager.OnActiveSessionsChangedListener
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationManagerCompat
import com.ailauncher.app.data.LauncherNotificationListener
import com.ailauncher.app.domain.home.GuardedApps
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

/** v20: what the music block shows. */
sealed interface NowPlaying {
    /** The app has no notification access, which is what lets it see media sessions. */
    data object NoAccess : NowPlaying

    data object Silence : NowPlaying

    data class Track(
        val packageName: String,
        val title: String,
        val artist: String,
        val artwork: Bitmap?,
        val playing: Boolean,
        val hasPrevious: Boolean,
        val hasNext: Boolean,
    ) : NowPlaying
}

/** v20: follows the phone's media sessions only while someone collects [nowPlaying]. */
@Singleton
class NowPlayingReader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        // The session on screen, for the buttons. Main thread only.
        private var shown: MediaController? = null

        /** Sessions of the apps that [guarded] silences are never read. */
        fun nowPlaying(guarded: GuardedApps): Flow<NowPlaying> =
            flow {
                // Checked at every start, so coming back from the settings page is enough.
                val hasAccess = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
                val manager = context.getSystemService(MediaSessionManager::class.java)
                if (hasAccess && manager != null) emitAll(sessions(manager, guarded)) else emit(NowPlaying.NoAccess)
            }

        private fun sessions(
            manager: MediaSessionManager,
            guarded: GuardedApps,
        ): Flow<NowPlaying> =
            callbackFlow {
                val listenerService = ComponentName(context, LauncherNotificationListener::class.java)
                val handler = Handler(Looper.getMainLooper())
                var sessions = emptyList<Session>()

                fun publish() {
                    val session = sessions.toShow({ it.playing }, { it.track != null })
                    shown = session?.controller
                    trySend(session?.track ?: NowPlaying.Silence)
                }

                fun follow(controllers: List<MediaController>) {
                    sessions.forEach { it.controller.unregisterCallback(it) }
                    sessions = controllers.filterNot { guarded.silences(it.packageName) }.map { Session(it, ::publish) }
                    sessions.forEach { it.controller.registerCallback(it, handler) }
                    publish()
                }
                val onSessions = OnActiveSessionsChangedListener { follow(it.orEmpty()) }
                try {
                    manager.addOnActiveSessionsChangedListener(onSessions, listenerService, handler)
                    follow(manager.getActiveSessions(listenerService))
                } catch (_: SecurityException) {
                    // Access was taken away a moment ago.
                    trySend(NowPlaying.NoAccess)
                }
                awaitClose {
                    manager.removeOnActiveSessionsChangedListener(onSessions)
                    sessions.forEach { it.controller.unregisterCallback(it) }
                    shown = null
                }
            }.conflate().distinctUntilChanged()

        fun previous() {
            shown?.transportControls?.skipToPrevious()
        }

        fun next() {
            shown?.transportControls?.skipToNext()
        }

        fun playOrPause() {
            val controller = shown ?: return
            if (controller.playbackState.isPlaying()) controller.transportControls.pause() else controller.transportControls.play()
        }
    }

/** The session worth showing: one that is playing, else the most recent one with a track. */
internal fun <T> List<T>.toShow(
    isPlaying: (T) -> Boolean,
    hasTrack: (T) -> Boolean,
): T? = firstOrNull { isPlaying(it) && hasTrack(it) } ?: firstOrNull(hasTrack)

private fun PlaybackState?.isPlaying(): Boolean =
    when (this?.state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING -> true
        else -> false
    }

/** One media session with its last known state: reading the artwork again on every change would copy it each time. */
private class Session(
    val controller: MediaController,
    private val changed: () -> Unit,
) : MediaController.Callback() {
    private var metadata: MediaMetadata? = controller.metadata
    private var artwork: Bitmap? = metadata.artwork()
    private var playback: PlaybackState? = controller.playbackState

    val playing: Boolean get() = playback.isPlaying()

    val track: NowPlaying.Track?
        get() {
            val description = metadata?.description
            val title = description?.title?.toString().orEmpty()
            if (title.isBlank()) return null
            val actions = playback?.actions ?: 0
            return NowPlaying.Track(
                packageName = controller.packageName,
                title = title,
                artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: description?.subtitle?.toString().orEmpty(),
                artwork = artwork,
                playing = playing,
                hasPrevious = actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L,
                hasNext = actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
            )
        }

    override fun onMetadataChanged(metadata: MediaMetadata?) {
        this.metadata = metadata
        artwork = metadata.artwork()
        changed()
    }

    override fun onPlaybackStateChanged(state: PlaybackState?) {
        playback = state
        changed()
    }

    override fun onSessionDestroyed() {
        metadata = null
        changed()
    }

    // Only pictures the player hands over. An address of one is not followed: that would go online.
    private fun MediaMetadata?.artwork(): Bitmap? =
        this?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: this?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: this?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
}
