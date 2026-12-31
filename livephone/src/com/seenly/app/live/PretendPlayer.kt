package com.seenly.app.live

import android.media.MediaMetadata
import android.media.session.PlaybackState
import com.seenly.app.AppContainer
import com.seenly.app.tracking.PlaybackListener
import kotlin.concurrent.thread

/**
 * Says what a browser or video player would tell Android, two minutes of video every second.
 * Everything after that is the app's own code. The connection to real players is Android's.
 */
internal object PretendPlayer {
    private class Video(
        val app: String, val title: String, val artist: String?, val minutes: Int, val until: Double = 1.0,
    )

    private val videos = listOf(
        Video("org.mozilla.firefox", "Tougen Anki Episode 3 English Subbed - AnimeSite", "https://animesite.example/watch/tougen-anki-episode-3", 24),
        Video("org.videolan.vlc", "[Group] Blue.Box.S02E09.1080p.WEB-DL.x265.mkv", null, 24),
        Video("com.android.chrome", "Severance S2 E1 - StreamSite", "streamsite.example", 24, until = 0.3),
        Video("com.android.chrome", "Qzxv Wplk Episode 4 - StreamSite", "streamsite.example", 24),
        Video("com.netflix.mediaclient", "Dune", null, 60),
        Video("com.android.chrome", "Relaxing sounds Episode 9 - YouTube", "youtube.com", 60),
    )

    private var clock = 1_000_000L

    fun start(container: AppContainer, number: Int, note: (String) -> Unit) {
        val video = videos.getOrNull(number) ?: return
        if (!container.playbackMonitor.status.value.allowed) return note("The app for every phone cannot see other apps. Start with LIVEPHONE_TRACKING=true and allow access.")
        note("Pretending ${video.app} plays: ${video.title}")
        thread(isDaemon = true) {
            val player = Any()
            val length = video.minutes * 60_000L
            val metadata = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, video.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, video.artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, length)
                .build()
            val end = (length * video.until).toLong()
            val from = synchronized(this) { clock.also { clock += end + 60_000 } }
            for (position in (0..end step 15_000)) {
                val playing = position + 15_000 <= end
                val state = PlaybackState.Builder()
                    .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, position, 1f, from + position)
                    .build()
                val at = from + position
                container.playbackMonitor.report(player, PlaybackListener.snapshot(video.app, metadata, state, at), at)
                Thread.sleep(125)
            }
            container.playbackMonitor.report(player, null, from + end)
        }
    }
}
