package com.seenly.app.ui.player

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import com.seenly.app.AppContainer
import com.seenly.app.domain.model.TrackedVideo
import com.seenly.app.domain.tracking.DetectedTitle
import com.seenly.app.domain.tracking.PlayerSnapshot
import com.seenly.app.domain.tracking.TitleParser
import com.seenly.app.tracking.VideoFile
import com.seenly.app.tracking.videoFile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PlayerProblem { CANNOT_OPEN, CANNOT_PLAY, NO_SOUND }

data class PlayerState(
    val title: DetectedTitle? = null,
    val playing: Boolean = false,
    val wide: Boolean = false,
    val problem: PlayerProblem? = null,
)

/** Plays one file and tells the tracking rules, every few seconds, which parts were really played. */
class PlayerViewModel(private val container: AppContainer, private val uri: Uri) : ViewModel() {

    val player: Player = container.newPlayer(container.appContext)
    private val monitor = container.playbackMonitor
    private val resume = container.resumePoints
    private var file: VideoFile? = null

    private val _state = MutableStateFlow(PlayerState())
    val state = _state.asStateFlow()

    /** What tracking made of this file so far; null until it has played for a moment. */
    val tracked = combine(container.trackingRepository.observeVideos(), _state) { videos, now ->
        now.title?.let { title -> videos.firstOrNull { it.isAbout(title) } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(playing = isPlaying) }
            look()
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) = look()

        override fun onVideoSizeChanged(size: VideoSize) {
            if (size.height > 0) _state.update { it.copy(wide = size.width * size.pixelWidthHeightRatio > size.height) }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val silent = tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO)
            if (silent) _state.update { it.copy(problem = PlayerProblem.NO_SOUND) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val reading = error.errorCode in 2000..2999
            _state.update { it.copy(problem = if (reading) PlayerProblem.CANNOT_OPEN else PlayerProblem.CANNOT_PLAY) }
        }
    }

    init {
        player.addListener(listener)
        viewModelScope.launch {
            val found = withContext(container.dispatchers.io) { container.appContext.videoFile(uri) }
            file = found
            _state.update { it.copy(title = TitleParser.detect(found.name)) }
            player.setMediaItem(MediaItem.fromUri(uri), withContext(container.dispatchers.io) { resume.find(found) })
            player.prepare()
            player.play()
            while (true) {
                delay(EVERY_MS)
                if (player.isPlaying) look()
            }
        }
    }

    private fun look() {
        val file = file ?: return
        val length = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        val position = player.currentPosition.coerceAtLeast(0)
        val snapshot = PlayerSnapshot(
            app = container.appContext.packageName,
            title = file.name,
            durationMs = length,
            positionMs = position,
            speed = player.playbackParameters.speed,
            playing = player.isPlaying,
            chosen = true,
        )
        monitor.report(this, snapshot, SystemClock.elapsedRealtime())
        if (length != null) resume.save(file, position, length, System.currentTimeMillis())
    }

    override fun onCleared() {
        look()
        monitor.report(this, null, SystemClock.elapsedRealtime())
        player.removeListener(listener)
        player.release()
    }

    private fun TrackedVideo.isAbout(title: DetectedTitle) =
        detectedTitle == title.title.take(200) && detectedSeason == title.season && detectedEpisode == title.episode

    private companion object {
        const val EVERY_MS = 5_000L
    }
}
