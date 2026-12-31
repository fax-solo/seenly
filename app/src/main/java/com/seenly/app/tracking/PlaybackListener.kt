package com.seenly.app.tracking

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import com.seenly.app.SeenlyApp
import com.seenly.app.domain.tracking.PlayerSnapshot
import java.net.URI

/**
 * Follows the players on this phone: browsers, streaming apps and video players all tell
 * Android what they play, for the controls on the lock screen.
 *
 * Android shares that only with an app that has notification access. The notifications
 * themselves are never read here, and the manifest asks Android not to send them at all.
 */
class PlaybackListener : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private val followed = mutableMapOf<MediaSession.Token, Followed>()
    private val monitor get() = (application as SeenlyApp).container.playbackMonitor
    private var sessions: MediaSessionManager? = null
    private val changed = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }

    override fun onListenerConnected() {
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val self = ComponentName(this, PlaybackListener::class.java)
        try {
            if (sessions == null) manager.addOnActiveSessionsChangedListener(changed, self, handler)
            sessions = manager
            follow(manager.getActiveSessions(self))
        } catch (_: SecurityException) {
            // Access was taken away in the meantime.
        }
        monitor.refreshAccess()
    }

    override fun onListenerDisconnected() = stop()

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    private fun stop() {
        sessions?.removeOnActiveSessionsChangedListener(changed)
        sessions = null
        follow(emptyList())
        monitor.refreshAccess()
    }

    private fun follow(controllers: List<MediaController>) {
        val now = controllers.associateBy { it.sessionToken }
        (followed.keys - now.keys).toList().forEach { followed.remove(it)?.end() }
        for ((token, controller) in now) {
            if (token !in followed && !playsOnlySound(controller.packageName)) {
                followed[token] = Followed(controller).also { it.begin() }
            }
        }
    }

    private fun playsOnlySound(app: String): Boolean {
        if (audioApp.containsMatchIn(app) || app in socialApps) return true
        val info = runCatching { packageManager.getApplicationInfo(app, 0) }.getOrNull()
        return info?.category == ApplicationInfo.CATEGORY_AUDIO
    }

    private inner class Followed(private val controller: MediaController) : MediaController.Callback() {
        private val tick = object : Runnable {
            override fun run() = look()
        }

        fun begin() {
            controller.registerCallback(this, handler)
            look()
        }

        fun end() {
            look()
            handler.removeCallbacks(tick)
            controller.unregisterCallback(this)
            monitor.report(controller.sessionToken, null, SystemClock.elapsedRealtime())
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) = look()
        override fun onMetadataChanged(metadata: MediaMetadata?) = look()
        override fun onSessionDestroyed() {
            followed.remove(controller.sessionToken)?.end()
        }

        private fun look() {
            handler.removeCallbacks(tick)
            val at = SystemClock.elapsedRealtime()
            val snapshot = snapshot(controller.packageName, controller.metadata, controller.playbackState, at) ?: return
            monitor.report(controller.sessionToken, snapshot, at)
            if (snapshot.playing) handler.postDelayed(tick, EVERY_MS)
        }
    }

    internal companion object {
        private const val EVERY_MS = 15_000L

        private val audioApp =
            Regex("""spotify|music|podcast|audible|audiobook|soundcloud|deezer|anghami|tidal|shazam|radio""", RegexOption.IGNORE_CASE)
        private val socialApps = setOf(
            "com.google.android.youtube", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
            "com.instagram.android", "com.facebook.katana", "com.twitter.android", "com.reddit.frontpage",
            "tv.twitch.android.app", "com.whatsapp", "org.telegram.messenger",
        )
        private val domain = Regex("""(?:[a-z0-9-]+\.)+[a-z]{2,}""", RegexOption.IGNORE_CASE)

        fun snapshot(app: String, metadata: MediaMetadata?, state: PlaybackState?, at: Long): PlayerSnapshot? {
            if (metadata == null || state == null) return null
            fun line(key: String) = metadata.getText(key)?.toString()?.trim().orEmpty()
            val title = line(MediaMetadata.METADATA_KEY_TITLE).ifEmpty { line(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) }
            val others = listOf(
                MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM,
                MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
            ).map(::line).filter { it.isNotEmpty() }.distinct()
            // Browsers name the page's address or site where a song would have its artist.
            val address = others.firstNotNullOfOrNull(::address)
            val playing = state.state == PlaybackState.STATE_PLAYING
            var position = state.position.takeIf { it >= 0 }
            if (position != null && playing && state.lastPositionUpdateTime > 0) {
                position += ((at - state.lastPositionUpdateTime).coerceAtLeast(0) * state.playbackSpeed).toLong()
            }
            return PlayerSnapshot(
                app = app,
                title = title,
                others = others.filter { address(it) == null },
                host = address?.first,
                path = address?.second,
                durationMs = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).takeIf { it > 0 },
                positionMs = position,
                speed = state.playbackSpeed,
                playing = playing,
            )
        }

        private fun address(text: String): Pair<String, String?>? {
            if ("://" in text) {
                val uri = runCatching { URI(text.substringBefore('?').substringBefore('#')) }.getOrNull()
                val host = uri?.host ?: text.substringAfter("://").substringBefore('/')
                return host.lowercase().removePrefix("www.") to uri?.rawPath
            }
            return if (domain.matches(text)) text.lowercase().removePrefix("www.") to null else null
        }
    }
}
