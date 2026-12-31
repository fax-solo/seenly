package com.seenly.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.core.common.AppError
import com.seenly.app.ui.appErrorText
import kotlinx.coroutines.delay

/**
 * Quiet shapes where the content will be. They come only after a moment, so what is already on the
 * phone opens without a flash.
 */
@Composable
private fun Shapes(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(150)
        visible = true
    }
    val pulse by rememberInfiniteTransition(label = "loading").animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse",
    )
    val label = stringResource(R.string.loading)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (visible) pulse else 0f }
            .clearAndSetSemantics { contentDescription = label },
        content = content,
    )
}

@Composable
private fun Block(modifier: Modifier, shape: Shape = MaterialTheme.shapes.small) =
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, shape))

/** The narrowest a poster gets in a grid. */
val PosterMinWidth = 104.dp

/** One large card. */
@Composable
fun LoadingCard(modifier: Modifier, shape: Shape) = Shapes { Block(modifier.fillMaxWidth(), shape) }

/** Posters with a line of text below each, as many side by side as the real grid will have. */
@Composable
fun LoadingPosters(rows: Int, modifier: Modifier = Modifier) = BoxWithConstraints(modifier) {
    val columns = ((maxWidth + 12.dp) / (PosterMinWidth + 12.dp)).toInt().coerceAtLeast(1)
    Shapes { repeat(rows) {
        Row(Modifier.padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(columns) {
                Column(Modifier.weight(1f)) {
                    Block(Modifier.fillMaxWidth().aspectRatio(2f / 3f), MaterialTheme.shapes.medium)
                    Spacer(Modifier.height(8.dp))
                    Block(Modifier.fillMaxWidth(0.8f).height(12.dp))
                }
            }
        }
    } }
}

/** A page of rows: a small picture and two lines of text. */
@Composable
fun LoadingRows(modifier: Modifier = Modifier, rows: Int = 6) = Shapes(modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
    repeat(rows) {
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Block(Modifier.size(56.dp), MaterialTheme.shapes.medium)
            Spacer(Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Block(Modifier.fillMaxWidth(0.7f).height(14.dp))
                Block(Modifier.fillMaxWidth(0.4f).height(12.dp))
            }
        }
    }
}

/** A page that leads with a large picture, as Home and a title do. */
@Composable
fun LoadingTitlePage(modifier: Modifier = Modifier) = Shapes(modifier) {
    Block(Modifier.fillMaxWidth().height(300.dp), MaterialTheme.shapes.extraSmall)
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Block(Modifier.fillMaxWidth(0.6f).height(26.dp))
        Block(Modifier.fillMaxWidth(0.35f).height(14.dp))
        Block(Modifier.fillMaxWidth().height(52.dp), MaterialTheme.shapes.large)
        repeat(3) { Block(Modifier.fillMaxWidth().height(56.dp), MaterialTheme.shapes.medium) }
    }
}

/** Lines of text still on their way. */
@Composable
fun LoadingText(modifier: Modifier = Modifier, height: Dp = 12.dp) = Shapes(modifier.padding(vertical = 16.dp)) {
    listOf(0.4f, 1f, 1f, 0.7f).forEach { part ->
        Block(Modifier.fillMaxWidth(part).height(height))
        Spacer(Modifier.height(10.dp))
    }
}

/** For a page that needs the internet and got nothing: says why, and tries again. */
@Composable
fun NothingLoaded(error: AppError, onRetry: () -> Unit, modifier: Modifier = Modifier) = EmptyState(
    icon = Icons.Rounded.CloudOff,
    title = stringResource(if (error is AppError.Offline) R.string.offline_title else R.string.sources_down_title),
    message = if (error is AppError.Offline) stringResource(R.string.offline_message) else appErrorText(error).orEmpty(),
    actionLabel = stringResource(R.string.try_again),
    onAction = onRetry,
    modifier = modifier,
)
