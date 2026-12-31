package com.seenly.app

import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * A player without a decoder, for tests and the live phone: time passes in it as in a real one,
 * [speed] times as fast, but there is no picture. The APK never contains it.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PretendVideoPlayer(private val minutes: Int = 24, private val speed: Float = 40f) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val handler = Handler(Looper.getMainLooper())
    private var item: MediaItem? = null
    private var play = false
    private var ready = STATE_IDLE
    private var position = 0L
    private val length = minutes * 60_000L
    private val ended = Runnable {
        position = length
        ready = STATE_ENDED
        invalidateState()
    }

    override fun getState(): State {
        val commands = Player.Commands.Builder().addAll(
            COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_SET_MEDIA_ITEM, COMMAND_RELEASE,
            COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD, COMMAND_SEEK_TO_DEFAULT_POSITION,
            COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_TIMELINE, COMMAND_GET_TRACKS, COMMAND_SET_VIDEO_SURFACE,
        ).build()
        val state = State.Builder().setAvailableCommands(commands)
            .setPlaybackParameters(PlaybackParameters(speed))
            .setPlayWhenReady(play, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        item?.let {
            state.setPlaylist(listOf(MediaItemData.Builder("video").setMediaItem(it).setIsSeekable(true).setDurationUs(length * 1000).build()))
                .setContentPositionMs(position)
        }
        return state.setPlaybackState(if (item == null) STATE_IDLE else ready).build()
    }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> = change {
        item = mediaItems.firstOrNull()
        position = startPositionMs.takeIf { it != C.TIME_UNSET } ?: 0
    }

    override fun handlePrepare(): ListenableFuture<*> = change { ready = STATE_READY }
    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> = change { play = playWhenReady }
    override fun handleStop(): ListenableFuture<*> = change { ready = STATE_IDLE }
    override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> = Futures.immediateVoidFuture()
    override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> = Futures.immediateVoidFuture()
    override fun handleRelease(): ListenableFuture<*> = change { play = false }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> = change {
        position = positionMs.takeIf { it != C.TIME_UNSET } ?: 0
        if (ready == STATE_ENDED) ready = STATE_READY
    }

    private fun change(what: () -> Unit): ListenableFuture<*> {
        position = contentPosition.coerceIn(0, length)
        what()
        handler.removeCallbacks(ended)
        if (play && ready == STATE_READY) handler.postDelayed(ended, ((length - position) / speed).toLong())
        return Futures.immediateVoidFuture()
    }
}
