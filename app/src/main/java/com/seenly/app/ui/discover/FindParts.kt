package com.seenly.app.ui.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.seenly.app.R
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.ui.components.ArtworkIconButton
import com.seenly.app.ui.components.EdgeButton
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.formatYear
import com.seenly.app.ui.tapes.tapeColors
import com.seenly.app.ui.theme.ArtworkShade
import com.seenly.app.ui.theme.Ink
import com.seenly.app.ui.theme.OnArtwork
import com.seenly.app.ui.theme.snug
import kotlin.math.abs

/** What can be done with a suggestion. */
internal class PickActions(
    val plan: () -> Unit,
    val another: (() -> Unit)?,
    val open: () -> Unit,
    val seenBefore: () -> Unit,
    val notForMe: () -> Unit,
)

@Composable
private fun ProviderMedia.facts(like: String?): String {
    val length = runtimeMinutes?.takeIf { it > 0 }?.let { stringResource(R.string.minutes_short, it) }
    val parts = listOfNotNull(mediaTypeLabel(type), length, releaseDate?.let { formatYear(it.year) }, score?.let { "★ ${formatRating(it)}" })
    val why = like?.let { stringResource(R.string.find_because, it) }
    return listOfNotNull(parts.joinToString(" · "), why).joinToString("\n")
}

/** One suggestion: its picture, and below it what it is on its own colour. */
@Composable
internal fun PickCard(item: ProviderMedia, like: String?, busy: Boolean, actions: PickActions, onGrow: () -> Unit, modifier: Modifier = Modifier) {
    val colors = tapeColors(item.title)
    val grow = stringResource(R.string.find_full_screen, item.title)
    Column(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colors.strong)) {
        Box(Modifier.fillMaxWidth().height(272.dp).clickable(role = Role.Button, onClick = onGrow).semantics { contentDescription = grow }) {
            PickPicture(item, Modifier.fillMaxSize())
        }
        Column(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.open_details), onClick = actions.open).padding(horizontal = 14.dp, vertical = 10.dp)) {
            val style = MaterialTheme.typography.headlineMedium
            Text(item.title, style = style, color = Ink, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.snug(style))
            Text(item.facts(like), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Ink)
        }
        PickButtons(colors.strong, busy, actions, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp))
    }
}

/** The same suggestion over the whole screen. A swipe brings another one. */
@Composable
internal fun PickFullScreen(item: ProviderMedia, like: String?, busy: Boolean, actions: PickActions, onClose: () -> Unit) {
    val next = rememberUpdatedState(actions.another)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val colors = tapeColors(item.title)
        Column(
            Modifier.fillMaxSize().background(ArtworkShade).pointerInput(Unit) {
                var pulled = 0f
                detectHorizontalDragGestures(
                    onDragStart = { pulled = 0f },
                    onDragEnd = { if (abs(pulled) > 72.dp.toPx()) next.value?.invoke() },
                ) { change, by -> change.consume(); pulled += by }
            },
        ) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                PickPicture(item, Modifier.fillMaxSize())
                ArtworkIconButton(
                    icon = Icons.Rounded.Close,
                    description = stringResource(R.string.close),
                    onClick = onClose,
                    tint = OnArtwork,
                    container = ArtworkShade,
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp),
                )
            }
            Column(
                Modifier.fillMaxWidth().background(colors.strong).navigationBarsPadding()
                    // Long names in large letters may need more than what is left below the picture.
                    .heightIn(max = 460.dp).verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                val style = MaterialTheme.typography.displayMedium
                Text(
                    item.title, style = style, color = Ink, maxLines = 4, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.open_details), onClick = actions.open).snug(style),
                )
                Text(item.facts(like), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Ink, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
                PickButtons(colors.strong, busy, actions)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    QuietChoice(R.string.deck_seen_before, busy, actions.seenBefore)
                    QuietChoice(R.string.deck_not_interested, busy, actions.notForMe)
                }
            }
        }
    }
}

@Composable
private fun PickPicture(item: ProviderMedia, modifier: Modifier) = PosterImage(
    url = item.posterUrl ?: item.backdropUrl,
    otherwise = listOf(item.backdropUrl),
    contentDescription = null,
    large = true,
    // Posters keep their subject in the upper part.
    alignment = BiasAlignment(0f, -0.4f),
    modifier = modifier,
)

@Composable
private fun RowScope.QuietChoice(label: Int, busy: Boolean, onClick: () -> Unit) =
    TextButton(onClick = onClick, enabled = !busy, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
        Text(stringResource(label), color = Ink, textAlign = TextAlign.Center)
    }

@Composable
private fun PickButtons(color: Color, busy: Boolean, actions: PickActions, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    InkButton(stringResource(R.string.find_plan), color, busy, actions.plan, Modifier.weight(1f))
    CompositionLocalProvider(LocalContentColor provides Ink) {
        EdgeButton(onClick = { actions.another?.invoke() }, enabled = !busy && actions.another != null, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
            Text(stringResource(R.string.find_another), color = Ink, textAlign = TextAlign.Center)
        }
    }
}

/** A black button on a tape, with its letters in the colour of the tape. */
@Composable
private fun InkButton(label: String, color: Color, busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, spoken: String = label) = Box(
    modifier = modifier
        .clip(MaterialTheme.shapes.small)
        .background(Ink)
        .clickable(enabled = !busy, role = Role.Button, onClick = onClick)
        .semantics { if (spoken != label) contentDescription = spoken }
        .heightIn(min = 52.dp)
        .padding(horizontal = 12.dp),
    contentAlignment = Alignment.Center,
) {
    if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = color, strokeWidth = 2.dp)
    else Text(label, style = MaterialTheme.typography.labelLarge, color = color, textAlign = TextAlign.Center)
}

/** A title that was found: its picture, what it is, and one button. [onButton] is null when it is already on the shelf. */
@Composable
internal fun FoundRow(
    title: String,
    picture: String?,
    facts: String,
    button: String?,
    busy: Boolean,
    onOpen: () -> Unit,
    onButton: () -> Unit,
    modifier: Modifier = Modifier,
    own: Boolean = false,
) {
    val colors = tapeColors(title)
    val scheme = MaterialTheme.colorScheme
    val ink = if (own) Ink else scheme.onSurface
    val typography = MaterialTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(if (own) colors.pale else scheme.surfaceContainer)
            .clickable(onClickLabel = stringResource(R.string.open_details), onClick = onOpen)
            .heightIn(min = 84.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterImage(url = picture, contentDescription = null, modifier = Modifier.width(60.dp).height(84.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(title, style = typography.titleMedium, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.snug(typography.titleMedium))
            Text(facts, style = typography.bodySmall, fontWeight = FontWeight.Medium, color = if (own) Ink else scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (button != null) {
            InkButton(button, colors.strong, busy, onButton, Modifier.padding(end = 10.dp), spoken = "$button: $title")
        }
    }
}

/** What a catalogue says about a title, in one line. */
@Composable
internal fun ProviderMedia.shortFacts(): String = listOfNotNull(
    mediaTypeLabel(type),
    releaseDate?.let { formatYear(it.year) },
    score?.let { "★ ${formatRating(it)}" },
).joinToString(" · ")
