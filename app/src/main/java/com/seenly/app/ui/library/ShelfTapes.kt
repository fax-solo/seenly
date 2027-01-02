package com.seenly.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.tapes.filled
import com.seenly.app.ui.tapes.tapeColors
import com.seenly.app.ui.theme.Ink
import com.seenly.app.ui.theme.snug
import kotlin.math.sqrt

/** How much of a title has been watched, from 0 to 1. */
internal val LibraryEntry.seenPart: Float
    get() = when {
        status == WatchStatus.COMPLETED -> 1f
        else -> progressFraction ?: 0f
    }

/** The hours one title takes in all; a film without a length counts as an ordinary one. */
private val LibraryEntry.hours: Float
    get() {
        val length = media.runtimeMinutes?.takeIf { it > 0 } ?: if (media.type.hasEpisodes) 24 else 110
        return length * (if (media.type.hasEpisodes) episodesTotal.coerceAtLeast(1) else 1) / 60f
    }

/** Thicker with more hours: 46 for a film, 84 for a hundred hours and more. */
internal fun tapeWidth(entry: LibraryEntry): Int = (42 + 4.2f * sqrt(entry.hours)).toInt().coerceIn(46, 84)

/** Not all the same, as on a real shelf, and always the same for one title. */
internal fun tapeHeight(entry: LibraryEntry): Int = 122 + Math.floorMod(entry.media.title.hashCode(), 5) * 7

/** How many tapes stand on each line of a shelf that is [available] wide. */
internal fun <T> shelfLines(tapes: List<T>, available: Int, gap: Int, width: (T) -> Int): List<List<T>> {
    val lines = mutableListOf<MutableList<T>>()
    var used = 0
    for (tape in tapes) {
        val needed = width(tape)
        if (lines.isEmpty() || used + gap + needed > available) {
            lines += mutableListOf(tape)
            used = needed
        } else {
            lines.last() += tape
            used += gap + needed
        }
    }
    return lines
}

/** One line of standing tapes, on its board. */
@Composable
internal fun ShelfLine(entries: List<LibraryEntry>, scale: Float, note: @Composable (LibraryEntry) -> String, onOpen: (Long) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(SHELF_GAP.dp), verticalAlignment = Alignment.Bottom) {
            entries.forEach { StandingTape(it, scale, note(it)) { onOpen(it.media.id) } }
        }
        Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest))
    }
}

@Composable
internal fun StandingTape(entry: LibraryEntry, scale: Float, note: String, onOpen: () -> Unit) {
    val title = entry.media.title
    val colors = tapeColors(title)
    val part = entry.seenPart
    val typography = MaterialTheme.typography
    val style = typography.titleMedium.copy(color = Ink, fontWeight = FontWeight.Bold, lineHeight = 1.05.em)
    Box(
        modifier = Modifier
            .size(width = (tapeWidth(entry) * scale).dp, height = (tapeHeight(entry) * scale).dp)
            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
            .background(colors.pale)
            .drawBehind { drawRect(colors.strong, Offset(0f, size.height * (1 - part)), Size(size.width, size.height * part)) }
            .clickable(onClick = onOpen)
            .clearAndSetSemantics {
                contentDescription = "$title, $note"
                role = Role.Button
                onClick { onOpen(); true }
            }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        BasicText(
            text = title,
            style = style,
            // Long names get smaller letters first, and only then dots at the end.
            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = style.fontSize, stepSize = 1.sp),
            maxLines = if (title.length > 16) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.upwards(),
        )
    }
}

/** Lays a text out along the height and turns it, so it reads from the bottom to the top. */
private fun Modifier.upwards() = layout { measurable, constraints ->
    val text = measurable.measure(Constraints(maxWidth = constraints.maxHeight, maxHeight = constraints.maxWidth))
    layout(text.height, text.width) {
        text.place(-(text.width - text.height) / 2, (text.width - text.height) / 2)
    }
}.rotate(-90f)

/** A title of the list: its picture, name and how far it is. */
@Composable
internal fun ShelfRow(entry: LibraryEntry, note: String, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = tapeColors(entry.media.title)
    val typography = MaterialTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(colors.pale)
            .filled({ entry.seenPart }, colors.strong)
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 56.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterImage(
            url = entry.media.posterUrl,
            otherwise = listOf(entry.media.backdropUrl),
            contentDescription = null,
            alignment = BiasAlignment(0f, -0.5f),
            modifier = Modifier.size(56.dp),
        )
        Text(
            text = entry.media.title,
            style = typography.titleMedium,
            color = Ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(vertical = 4.dp).snug(typography.titleMedium),
        )
        Text(note, style = typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.padding(end = 14.dp))
    }
}

internal const val SHELF_GAP = 3

/** The shelf in small, without names: only the colours, for the top of the profile. */
@Composable
internal fun ShelfStrip(entries: List<LibraryEntry>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().clearAndSetSemantics {}) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            entries.forEach { entry ->
                Box(
                    Modifier.weight(tapeWidth(entry).toFloat()).height((tapeHeight(entry) / 2).dp)
                        .background(tapeColors(entry.media.title).strong, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                )
            }
            // A few titles do not fill the board.
            val room = 8 - entries.size
            if (room > 0) Spacer(Modifier.weight(room * 50f))
        }
        Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest))
    }
}
