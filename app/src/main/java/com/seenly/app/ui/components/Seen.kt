package com.seenly.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.seenly.app.ui.tapes.Tape
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The logo: three tapes, the middle one not finished. Drawn on a 44-unit grid. */
@Composable
fun SeenlyMark(
    modifier: Modifier = Modifier,
    colors: List<Color> = listOf(Tape.YELLOW.strong, Tape.SKY.strong, Tape.RED.strong),
) {
    val rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier) {
        val u = size.minDimension / 44f
        listOf(36f, 24f, 36f).forEachIndexed { index, width ->
            val left = if (rightToLeft) 40f - width else 4f
            drawRoundRect(colors[index], Offset(left * u, (5f + 12f * index) * u), Size(width * u, 10f * u), CornerRadius(2f * u))
        }
    }
}

/** "Seen". Drawn on a 20-unit grid, with square ends. */
@Composable
fun CheckMark(modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    Canvas(modifier.size(20.dp)) {
        val u = size.minDimension / 20f
        val tick = Path().apply {
            moveTo(3f * u, 10.5f * u)
            lineTo(8f * u, 15.5f * u)
            lineTo(17f * u, 5f * u)
        }
        drawPath(tick, color, style = Stroke(3f * u))
    }
}

/** [tap] saves at once; while [busy] further taps are ignored, so a double tap cannot mark two episodes. */
class SeenTap(val busy: Boolean, val tap: () -> Unit)

@Composable
fun rememberSeenTap(onSeen: () -> Unit): SeenTap {
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val action by rememberUpdatedState(onSeen)
    return SeenTap(busy) {
        if (!busy) {
            busy = true
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            action()
            scope.launch {
                delay(700)
                busy = false
            }
        }
    }
}

/** The main action of a page. */
@Composable
fun MainButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = Button(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    shape = MaterialTheme.shapes.medium,
    colors = colors,
    contentPadding = contentPadding,
    content = content,
)

/** A second choice: only its edge is drawn. */
@Composable
fun EdgeButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) = OutlinedButton(
    onClick = onClick,
    modifier = modifier.heightIn(min = 48.dp),
    enabled = enabled,
    shape = MaterialTheme.shapes.small,
    border = BorderStroke(2.dp, LocalContentColor.current.copy(alpha = if (enabled) 1f else 0.4f)),
    colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current),
    contentPadding = contentPadding,
    content = content,
)
