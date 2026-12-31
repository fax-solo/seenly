package com.seenly.app.tracking

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.seenly.app.domain.repository.TrackingRepository
import com.seenly.app.domain.tracking.PlaybackMeter
import com.seenly.app.domain.tracking.PlayerSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NowPlaying(val app: String, val title: String)

data class TrackingStatus(
    /** The user gave Seenly notification access. */
    val allowed: Boolean = false,
    val paused: Boolean = false,
    /** Apps the user left out, by package name. */
    val ignoredApps: Set<String> = emptySet(),
    val nowPlaying: NowPlaying? = null,
)

/**
 * Takes what players report, measures it and hands it to the tracking rules. It knows nothing
 * about Android's sessions: [PlaybackListener] brings those here, and
 * Seenly's own player reports here as well.
 */
class PlaybackMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val repository: () -> TrackingRepository,
) {
    private class Event(val player: Any, val snapshot: PlayerSnapshot?, val at: Long)

    // App-private and excluded from device backups (data_extraction_rules.xml).
    private val prefs = context.getSharedPreferences("tracking", Context.MODE_PRIVATE)
    private val _status = MutableStateFlow(
        TrackingStatus(
            allowed = hasAccess(),
            paused = prefs.getBoolean(PAUSED, false),
            ignoredApps = prefs.getStringSet(IGNORED, null).orEmpty().toSet(),
        ),
    )
    val status = _status.asStateFlow()

    private val events = Channel<Event>(Channel.UNLIMITED)

    init {
        scope.launch {
            val meters = mutableMapOf<Any, PlaybackMeter>()
            val playing = linkedMapOf<Any, NowPlaying>()
            for (event in events) {
                val snapshot = event.snapshot?.takeIf(::wanted)
                if (snapshot == null) {
                    // The player is gone, or must not be followed: what it played so far is already stored.
                    meters -= event.player
                    playing -= event.player
                } else {
                    val meter = meters.getOrPut(event.player) { PlaybackMeter() }
                    playing -= event.player
                    if (snapshot.playing) playing[event.player] = NowPlaying(snapshot.app, snapshot.title)
                    for (report in meter.update(snapshot, event.at)) {
                        try {
                            if (repository().report(report)) meter.stored(report)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // The seconds stay in the meter and go out with the next report.
                        }
                    }
                }
                _status.update { it.copy(nowPlaying = playing.values.lastOrNull()) }
            }
        }
    }

    /** [player] stands for one player; [snapshot] is null once it has gone. */
    fun report(player: Any, snapshot: PlayerSnapshot?, elapsedRealtimeMs: Long) {
        events.trySend(Event(player, snapshot, elapsedRealtimeMs))
    }

    private fun wanted(snapshot: PlayerSnapshot): Boolean {
        val now = _status.value
        if (snapshot.chosen) return true
        return !now.paused && snapshot.app !in now.ignoredApps && snapshot.title.isNotBlank() && !snapshot.isSocial
    }

    fun refreshAccess() = _status.update { it.copy(allowed = hasAccess()) }

    fun setPaused(paused: Boolean) {
        prefs.edit { putBoolean(PAUSED, paused) }
        _status.update { it.copy(paused = paused, nowPlaying = it.nowPlaying.takeUnless { paused }) }
    }

    fun setIgnored(app: String, ignored: Boolean) {
        val apps = _status.value.ignoredApps.let { if (ignored) it + app else it - app }
        prefs.edit { putStringSet(IGNORED, apps) }
        _status.update { it.copy(ignoredApps = apps) }
    }

    private fun hasAccess() = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    private companion object {
        const val PAUSED = "paused"
        const val IGNORED = "ignored_apps"
    }
}
