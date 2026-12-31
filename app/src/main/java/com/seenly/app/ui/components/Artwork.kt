package com.seenly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.seenly.app.ui.theme.ArtworkShade
import com.seenly.app.ui.theme.OnArtwork

/** Counts the screens that currently show artwork behind the status bar. */
class ArtworkAtTop {
    var screens by mutableIntStateOf(0)

    /** Screens that fill the top with the colour of a tape, which needs dark icons in both themes. */
    var tapes by mutableIntStateOf(0)
}

val LocalArtworkAtTop = staticCompositionLocalOf { ArtworkAtTop() }

/** While [visible], the status bar icons are light, whatever the theme. */
@Composable
fun ArtworkBehindStatusBar(visible: Boolean) {
    val artwork = LocalArtworkAtTop.current
    DisposableEffect(artwork, visible) {
        if (visible) artwork.screens++
        onDispose { if (visible) artwork.screens-- }
    }
}

@Composable
fun TapeBehindStatusBar(visible: Boolean) {
    val artwork = LocalArtworkAtTop.current
    DisposableEffect(artwork, visible) {
        if (visible) artwork.tapes++
        onDispose { if (visible) artwork.tapes-- }
    }
}

/** A title's picture filling the box behind text, shaded so light text stays readable on it. */
@Composable
fun BoxScope.ArtworkBackdrop(
    url: String?,
    otherwise: List<String?> = emptyList(),
    /** Only its colours, for a picture that is shown sharp in front of it. */
    blurred: Boolean = false,
    /** Where on the way down the text begins. */
    textFrom: Float = 0.72f,
) {
    PosterImage(
        url = url,
        otherwise = otherwise,
        contentDescription = null,
        large = true,
        // Posters keep their subject in the upper part.
        alignment = BiasAlignment(0f, -0.5f),
        modifier = Modifier
            .matchParentSize()
            .then(if (blurred) Modifier.blur(24.dp) else Modifier),
    )
    val scale = textFrom / 0.72f
    Box(
        Modifier
            .matchParentSize()
            .background(
                Brush.verticalGradient(
                    0f to ArtworkShade.copy(alpha = 0.55f),
                    0.26f * scale to ArtworkShade.copy(alpha = 0.05f),
                    0.42f * scale to ArtworkShade.copy(alpha = 0.15f),
                    textFrom to ArtworkShade.copy(alpha = 0.82f),
                    0.92f to ArtworkShade,
                ),
            ),
    )
}

/** A button that stays readable on any picture. */
@Composable
fun ArtworkIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = OnArtwork,
    container: Color = ArtworkShade.copy(alpha = 0.7f),
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = container,
            contentColor = tint,
        ),
        shape = MaterialTheme.shapes.medium,
    ) {
        Icon(icon, contentDescription = description)
    }
}

/** A small tape: how much of something is done. */
@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Box(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(color),
        )
    }
}
