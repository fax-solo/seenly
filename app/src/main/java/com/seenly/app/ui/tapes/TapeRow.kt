package com.seenly.app.ui.tapes

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.theme.Ink
import com.seenly.app.ui.theme.snug

/** Fills from the side reading starts at. */
fun Modifier.filled(part: () -> Float, color: Color) = drawBehind {
    val width = size.width * part().coerceIn(0f, 1f)
    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
    drawRect(color, Offset(left, 0f), Size(width, size.height))
}

/** A tape with a name on it and a short note at its end; [part] of it is done. */
@Composable
fun TapeRow(
    name: String,
    note: String?,
    part: Float,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    detail: String? = null,
    colors: TapeColors = LocalTape.current,
    height: Dp = 56.dp,
) {
    val filled by animateFloatAsState(part, label = "part")
    val typography = MaterialTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(colors.pale)
            .filled({ filled }, colors.strong)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = height)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = typography.titleMedium, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.snug(typography.titleMedium))
            if (detail != null) Text(detail, style = typography.bodySmall, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (note != null) Text(note, style = typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Ink)
    }
}

/** A tape with the picture of its title in front; pale for what is done, strong for what is to come. */
@Composable
fun PictureTape(title: String, note: String, picture: String?, strong: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = tapeColors(title)
    val typography = MaterialTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(if (strong) colors.strong else colors.pale)
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterImage(url = picture, contentDescription = null, alignment = BiasAlignment(0f, -0.5f), modifier = Modifier.size(64.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text(title, style = typography.titleMedium, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.snug(typography.titleMedium))
            Text(note, style = typography.bodySmall, fontWeight = FontWeight.Medium, color = Ink)
        }
    }
}
