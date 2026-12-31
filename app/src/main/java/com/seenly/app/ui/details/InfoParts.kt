package com.seenly.app.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.model.Episode
import com.seenly.app.domain.model.Media
import com.seenly.app.domain.model.Season
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.ui.components.Boxes
import com.seenly.app.ui.components.CheckMark
import com.seenly.app.ui.components.MainButton
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.components.rememberOpenPage
import com.seenly.app.ui.components.rememberSeenTap
import com.seenly.app.ui.components.watchStatusLabel
import com.seenly.app.ui.formatComing
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.formatYear
import com.seenly.app.ui.tapes.LocalTape
import com.seenly.app.ui.theme.Ink
import com.seenly.app.ui.theme.snug
import java.time.LocalDate

/** The space to the edge of the screen on a title's page. */
internal val SIDE = 16.dp

/** The top of the page: its picture, and all that one does most on the colour of its tape. */
@Composable
internal fun InfoHeader(media: Media, trailer: String?, buttons: @Composable () -> Unit) {
    val tape = LocalTape.current
    val open = rememberOpenPage()
    val typography = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().background(tape.strong)) {
        Box(Modifier.fillMaxWidth()) {
            val pictures = listOf(media.backdropUrl, media.posterUrl).filterNot { it.isNullOrBlank() }
            val height = when {
                pictures.isEmpty() -> 150
                LocalConfiguration.current.screenHeightDp < 520 -> 190
                else -> 290
            }
            PosterImage(
                url = pictures.firstOrNull(),
                otherwise = pictures.drop(1),
                contentDescription = null,
                large = true,
                // Posters keep their subject in the upper part.
                alignment = BiasAlignment(0f, -0.4f),
                modifier = Modifier.fillMaxWidth().height(height.dp),
            )
            if (trailer != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(Ink)
                        .clickable(role = Role.Button) { open(trailer) }
                        .heightIn(min = 48.dp)
                        .padding(start = 10.dp, end = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = tape.strong)
                    Text(stringResource(R.string.title_trailer), style = typography.labelLarge, color = tape.strong)
                }
            }
        }
        Column(Modifier.padding(start = SIDE, end = SIDE, top = 14.dp, bottom = 16.dp)) {
            val style = when {
                media.title.length > 40 -> typography.headlineMedium
                media.title.length > 18 -> typography.displaySmall
                else -> typography.displayMedium
            }
            Text(media.title, style = style, color = Ink, modifier = Modifier.snug(style).semantics { heading() })
            media.originalTitle?.takeIf { it != media.title }?.let {
                Text(it, style = typography.bodyMedium, fontWeight = FontWeight.Medium, color = Ink)
            }
            Text(
                text = factsLine(media),
                style = typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = Ink,
                modifier = Modifier.padding(bottom = 14.dp),
            )
            buttons()
        }
    }
}

/** "TV series, 2022 to now. 52 minutes an episode." */
@Composable
private fun factsLine(media: Media): String {
    val series = media.type.hasEpisodes
    val from = media.releaseDate?.year?.let { formatYear(it) }
    val until = media.endDate?.year?.let { formatYear(it) }
    val years = when {
        from == null -> null
        until == null || until == from || !series -> from
        else -> stringResource(R.string.title_years, from, until)
    }
    val kind = mediaTypeLabel(media.type)
    val length = media.runtimeMinutes?.takeIf { it > 0 }
        ?.let { stringResource(if (series) R.string.title_minutes_an_episode else R.string.minutes_short, it) }
    return listOfNotNull(kind, years, length).joinToString(" · ")
}

/** The one thing to do now: black on the colour of the tape. */
@Composable
internal fun MainAction(label: String, onSeen: () -> Unit) {
    val seen = rememberSeenTap(onSeen)
    MainButton(
        onClick = seen.tap,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = LocalTape.current.strong),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        CheckMark(Modifier.padding(end = 10.dp).size(24.dp))
        Text(
            text = if (seen.busy) stringResource(R.string.seen_done) else label,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
    }
}

/** Instead of the main button when there is nothing left to watch. */
@Composable
internal fun AllSeen(text: String, actionLabel: String? = null, onAction: () -> Unit = {}) = Box(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(LocalTape.current.pale).heightIn(min = 64.dp).padding(horizontal = 14.dp),
    contentAlignment = Alignment.CenterStart,
) {
    TextBesideButton(
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CheckMark(Modifier.background(Ink, MaterialTheme.shapes.extraSmall).padding(8.dp), color = LocalTape.current.strong)
                Text(text, style = MaterialTheme.typography.titleLarge, color = Ink)
            }
        },
        button = {
            if (actionLabel != null) {
                TextButton(onClick = onAction, colors = ButtonDefaults.textButtonColors(contentColor = Ink)) { Text(actionLabel) }
            }
        },
    )
}

/** Status, rating, favourite and lists. */
@Composable
internal fun TitleActions(
    status: WatchStatus,
    rating: Double?,
    favorite: Boolean,
    onStatus: (WatchStatus) -> Unit,
    onRate: () -> Unit,
    onFavorite: () -> Unit,
    onLists: () -> Unit,
) {
    var choosing by remember { mutableStateOf(false) }
    val change = stringResource(R.string.status_change)
    val rated = formatRating(rating)
    val yours = stringResource(R.string.details_rating)
    val actions = listOf<@Composable (Modifier) -> Unit>(
        { box ->
            Box(box) {
                ActionBox(
                    label = watchStatusLabel(status),
                    onClick = { choosing = true },
                    modifier = Modifier.matchParentSize(),
                    description = "$change: ${watchStatusLabel(status)}",
                )
                // Gives the box its height.
                Box(Modifier.heightIn(min = 52.dp))
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    WatchStatus.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(watchStatusLabel(option)) },
                            trailingIcon = { if (option == status) CheckMark() },
                            onClick = {
                                choosing = false
                                onStatus(option)
                            },
                        )
                    }
                }
            }
        },
        { box ->
            ActionBox(
                label = if (rated != null) stringResource(R.string.title_rated, rated) else stringResource(R.string.title_rate_it),
                onClick = onRate,
                modifier = box,
                lit = rated != null,
                description = rated?.let { "$yours: $it" },
            )
        },
        { box -> ActionBox(stringResource(R.string.details_favorite), onFavorite, box.semantics { selected = favorite }, lit = favorite) },
        { box -> ActionBox(stringResource(R.string.details_add_to_list), onLists, box) },
    )
    Boxes(actions, columns = 2, gap = 6, modifier = Modifier.padding(top = 6.dp)) { action, box -> action(box) }
}

@Composable
private fun ActionBox(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, lit: Boolean = false, description: String? = null) {
    val shape = MaterialTheme.shapes.small
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (lit) LocalTape.current.pale else Color.Transparent)
            .border(2.dp, Ink, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Ink, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** What is up next, or how long it still takes. */
@Composable
internal fun NextBlock(next: Episode, season: Season?, today: LocalDate, backdrop: String?, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val aired = next.hasAired(today)
    val typography = MaterialTheme.typography
    val number = next.number
    val place = when {
        number == null -> stringResource(R.string.next_episode)
        season?.number != null && season.number > 0 -> stringResource(R.string.season_and_episode, season.number, number)
        else -> stringResource(R.string.episode_number, number)
    }
    val above = if (aired) stringResource(R.string.next_episode) else next.airDate!!.formatMedium()
    val big = if (aired) next.ownTitle ?: place else next.airDate!!.formatComing(today)
    val below = when {
        !aired -> if (number != null) stringResource(R.string.title_comes_out, number) else null
        next.ownTitle != null && number != null -> place
        else -> next.runtimeMinutes?.let { stringResource(R.string.minutes_short, it) }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(LocalTape.current.pale)
            .clickable(onClickLabel = stringResource(R.string.episode_options), onClick = onOpen)
            .heightIn(min = 92.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (next.stillUrl != null || backdrop != null) {
            PosterImage(next.stillUrl, contentDescription = null, otherwise = listOf(backdrop), modifier = Modifier.size(width = 132.dp, height = 92.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(above, style = typography.labelMedium, color = Ink)
            Text(big, style = typography.titleLarge, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.snug(typography.titleLarge))
            if (below != null) Text(below, style = typography.bodySmall, color = Ink)
        }
    }
}

/** Back, the name once the header has scrolled away, and the menu. */
@Composable
internal fun InfoBar(title: String?, onBack: () -> Unit, menu: (@Composable (close: () -> Unit) -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    val tape = LocalTape.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (title != null) tape.strong else Color.Transparent)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack)
        val style = MaterialTheme.typography.titleLarge
        Text(
            text = title.orEmpty(),
            style = style,
            color = Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp).snug(style),
        )
        if (menu != null) Box {
            BarButton(Icons.Rounded.MoreVert, stringResource(R.string.more)) { open = true }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) { menu { open = false } }
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, description: String, onClick: () -> Unit) = IconButton(
    onClick = onClick,
    modifier = Modifier.size(48.dp),
    colors = IconButtonDefaults.iconButtonColors(containerColor = Ink, contentColor = LocalTape.current.strong),
    shape = MaterialTheme.shapes.small,
) { Icon(icon, contentDescription = description) }

/** A text with its button at the end; below it when large letters need the width. */
@Composable
internal fun TextBesideButton(modifier: Modifier = Modifier, text: @Composable () -> Unit, button: @Composable () -> Unit) {
    if (LocalDensity.current.fontScale > 1.25f) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            text()
            button()
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { text() }
            button()
        }
    }
}

/** A season's own name, when it says more than its number. */
internal val Season.ownTitle: String?
    get() = title?.trim()?.takeIf { it.isNotEmpty() && !it.matches(Regex("(season|part|الموسم)\\s*\\d+", RegexOption.IGNORE_CASE)) }

/** "2 of 13" */
@Composable
internal fun countOf(done: Int, all: Int): String = stringResource(R.string.title_count, formatNumber(done), formatNumber(all))
