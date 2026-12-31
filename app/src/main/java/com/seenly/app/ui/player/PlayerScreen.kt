package com.seenly.app.ui.player

import android.app.Activity
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.PlayerView
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.model.TrackedState
import com.seenly.app.domain.model.TrackedVideo
import com.seenly.app.ui.components.placeLabel
import com.seenly.app.ui.seenlyViewModel
import com.seenly.app.ui.tapes.tapeColors

private const val CONTROLS_APPEAR_MS = 500L

/** A downloaded episode or film, played in Seenly so that it is counted without any permission. */
@Composable
fun PlayerScreen(
    container: AppContainer,
    uri: Uri,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = seenlyViewModel { PlayerViewModel(container, uri) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tracked by viewModel.tracked.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    var controls by remember { mutableStateOf(true) }

    FullScreen(activity)
    LaunchedEffect(state.wide) {
        if (state.wide) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
    // Turning the phone also stops the screen for a moment; only leaving it should pause.
    LifecycleStartEffect(Unit) {
        onStopOrDispose { if (activity?.isChangingConfigurations != true) viewModel.player.pause() }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val name = tracked?.mediaTitle ?: state.title?.title.orEmpty()
        Video(viewModel, state.playing, tapeColors(name).strong.toArgb()) { controls = it }
        if (controls || state.problem != null) TopLine(state, tracked, onBack)
        state.problem?.takeIf { it != PlayerProblem.NO_SOUND }?.let {
            Text(
                text = stringResource(if (it == PlayerProblem.CANNOT_OPEN) R.string.player_cannot_open else R.string.player_cannot_play),
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Video(viewModel: PlayerViewModel, playing: Boolean, color: Int, onControls: (Boolean) -> Unit) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                // Time runs from left to right in every language.
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                player = viewModel.player
                setShowSubtitleButton(true)
                setShowPreviousButton(false)
                setShowNextButton(false)
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                controllerShowTimeoutMs = 3_500
                setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { onControls(it == View.VISIBLE) })
            }
        },
        update = {
            it.findViewById<DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)?.run {
                setPlayedColor(color)
                setScrubberColor(color)
            }
            if (it.keepScreenOn != playing) {
                it.keepScreenOn = playing
                // Playback often starts while the controls still appear. PlayerView then forgets to let them fade.
                if (playing) it.postDelayed({ if (it.isControllerFullyVisible) it.showController() }, CONTROLS_APPEAR_MS)
            }
        },
        onRelease = { it.player = null },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun TopLine(state: PlayerState, tracked: TrackedVideo?, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
            .safeDrawingPadding()
            .padding(end = 16.dp, bottom = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = Color.White)
        }
        Column(Modifier.padding(start = 4.dp)) {
            Text(
                text = tracked?.mediaTitle ?: state.title?.title.orEmpty(),
                style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val place = placeLabel(tracked?.season ?: state.title?.season, tracked?.episode ?: state.title?.episode)
            val progress = when {
                state.problem == PlayerProblem.NO_SOUND -> stringResource(R.string.player_no_sound)
                tracked == null -> null
                tracked.state == TrackedState.REVIEW -> stringResource(R.string.player_ask_later)
                tracked.finished -> stringResource(R.string.tracking_seen)
                else -> stringResource(R.string.tracking_percent, (tracked.seen * 100).toInt())
            }
            Text(
                text = listOfNotNull(place, progress).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
private fun FullScreen(activity: Activity?) {
    DisposableEffect(activity) {
        val window = activity?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            if (activity?.isChangingConfigurations == false) {
                bars?.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}
