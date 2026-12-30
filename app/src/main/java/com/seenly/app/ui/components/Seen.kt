package com.seenly.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.seenly.app.ui.theme.Coral
import com.seenly.app.ui.theme.OnCoral
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The logo: two halves of a disc, slightly apart. Drawn on a 64-unit grid. */
@Composable
fun SeenlyMark(
    modifier: Modifier = Modifier,
    top: Color = Coral,
    bottom: Color = LocalContentColor.current,
) {
    Canvas(modifier) {
        val u = size.minDimension / 64f
        val half = Size(42 * u, 42 * u)
        drawArc(top, 180f, 180f, useCenter = false, topLeft = Offset(6 * u, 9 * u), size = half)
        drawArc(bottom, 0f, 180f, useCenter = false, topLeft = Offset(16 * u, 13 * u), size = half)
    }
}

/**
 * The logo as a control. At 0 the outlined halves sit apart ("not seen yet");
 * at 1 they have joined into a filled disc with a check ("seen").
 */
@Composable
fun SeenMark(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
    check: Color = MaterialTheme.colorScheme.background,
) {
    Canvas(modifier) {
        val p = progress().coerceIn(0f, 1f)
        val u = size.minDimension / 64f
        val radius = lerp(19f, 22f, p) * u
        val topCentre = Offset(lerp(28f, 32f, p) * u, lerp(28f, 32f, p) * u)
        val bottomCentre = Offset(lerp(36f, 32f, p) * u, lerp(36f, 32f, p) * u)
        val halves = listOf(topCentre to 180f, bottomCentre to 0f)
        halves.forEach { (centre, start) ->
            val shape = Path().apply {
                addArc(Rect(centre, radius), start, 180f)
                close()
            }
            if (p > 0f) drawPath(shape, color, alpha = p)
            drawPath(shape, color, style = Stroke(5 * u, join = StrokeJoin.Round))
        }
        val shown = ((p - 0.6f) / 0.4f).coerceIn(0f, 1f)
        if (shown > 0f) {
            val tick = Path().apply {
                moveTo(21 * u, 33 * u)
                lineTo(29 * u, 41 * u)
                lineTo(44 * u, 24 * u)
            }
            drawPath(
                path = tick,
                color = check,
                alpha = shown,
                style = Stroke(6 * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

private class SeenTap(val progress: () -> Float, val busy: Boolean, val tap: () -> Unit)

/**
 * Saves at once, then plays the join. Taps are ignored until it has played, so a
 * double tap cannot mark two episodes.
 */
@Composable
private fun rememberSeenTap(onSeen: () -> Unit): SeenTap {
    val progress = remember { Animatable(0f) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val action by rememberUpdatedState(onSeen)
    return SeenTap(progress = { progress.value }, busy = busy) {
        if (!busy) {
            busy = true
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            action()
            scope.launch {
                progress.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
                delay(450)
                progress.animateTo(0f, tween(200))
                busy = false
            }
        }
    }
}

/** The one main action of a screen: marks the next episode or film as seen. */
@Composable
fun SeenButton(
    label: String,
    doneLabel: String,
    onSeen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val seen = rememberSeenTap(onSeen)
    Button(
        onClick = seen.tap,
        modifier = modifier.heightIn(min = 54.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = Coral, contentColor = OnCoral),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
    ) {
        SeenMark(progress = seen.progress, modifier = Modifier.size(28.dp), check = Coral)
        Spacer(Modifier.width(10.dp))
        Text(
            text = if (seen.busy) doneLabel else label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** The same action in a row, next to the title it belongs to. */
@Composable
fun SeenIconButton(
    description: String,
    onSeen: () -> Unit,
    modifier: Modifier = Modifier,
    markSize: Dp = 32.dp,
) {
    val seen = rememberSeenTap(onSeen)
    IconButton(
        onClick = seen.tap,
        modifier = modifier
            .size(48.dp)
            .semantics { contentDescription = description },
    ) {
        SeenMark(
            progress = seen.progress,
            modifier = Modifier.size(markSize),
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
