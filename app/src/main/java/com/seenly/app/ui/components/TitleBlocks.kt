package com.seenly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.providers.CastMember
import com.seenly.app.domain.providers.WatchOptions
import com.seenly.app.ui.appLocale
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.tapes.LocalTape
import com.seenly.app.ui.theme.Ink
import com.seenly.app.ui.theme.snug
import java.util.Locale

// The blocks of a title's page and of its preview: ratings, story, where to watch, cast and facts.

/** The name of a block, and a short fact at its end. */
@Composable
fun BlockTitle(text: String, modifier: Modifier = Modifier, note: String? = null) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = MaterialTheme.typography.headlineSmall
        Text(text, style = style, modifier = Modifier.weight(1f).snug(style).semantics { heading() })
        if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Equal boxes beside each other, [columns] in a row, or fewer when the letters are large. */
@Composable
fun <T> Boxes(items: List<T>, columns: Int, modifier: Modifier = Modifier, gap: Int = 4, box: @Composable (T, Modifier) -> Unit) {
    val fitting = if (LocalDensity.current.fontScale > 1.3f) (columns - 1).coerceAtLeast(1) else columns
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap.dp)) {
        items.chunked(fitting).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
                row.forEach { box(it, Modifier.weight(1f).fillMaxHeight()) }
                repeat(fitting - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A wide quiet button under a block. */
@Composable
fun BlockButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) = Text(
    text = text,
    style = MaterialTheme.typography.labelLarge,
    textAlign = TextAlign.Center,
    modifier = modifier
        .fillMaxWidth()
        .clip(MaterialTheme.shapes.small)
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp)
        .padding(horizontal = 12.dp, vertical = 9.dp),
)

/** What others think: a score and who gave it. */
data class Score(val value: String, val source: String)

@Composable
fun scoresOf(imdb: Double?, critics: Int?, audience: Int?, mal: Double?, anilist: Double? = null): List<Score> = buildList {
    if (mal != null) add(Score(formatRating(mal).orEmpty(), stringResource(R.string.rating_myanimelist)))
    if (anilist != null) add(Score(formatRating(anilist).orEmpty(), "AniList"))
    if (critics != null) add(Score("${formatNumber(critics)}%", stringResource(R.string.rating_critics)))
    if (audience != null) add(Score("${formatNumber(audience)}%", stringResource(R.string.rating_audience)))
    if (imdb != null) add(Score(formatRating(imdb).orEmpty(), stringResource(R.string.rating_imdb)))
}

@Composable
fun Scores(scores: List<Score>, modifier: Modifier = Modifier) {
    if (scores.isEmpty()) return
    Column(modifier) {
        BlockTitle(stringResource(R.string.title_ratings))
        // Four stand better in two rows of two.
        Boxes(scores, columns = if (scores.size == 4) 2 else 3) { score, box ->
            Column(
                box
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .semantics(mergeDescendants = true) {},
            ) {
                val style = MaterialTheme.typography.headlineMedium
                Text(score.value, style = style, modifier = Modifier.snug(style))
                Text(score.source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val emptyLines = Regex("""\s*\n\s*\n\s*""")

@Composable
fun Story(text: String, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    var cut by rememberSaveable(text) { mutableStateOf(false) }
    Column(modifier) {
        BlockTitle(stringResource(R.string.title_story))
        Text(
            // Some sources leave several empty lines between two paragraphs.
            text = remember(text) { text.trim().replace(emptyLines, "\n\n") },
            // Often in English, also when the app is in Arabic.
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            onTextLayout = { if (!expanded) cut = it.hasVisualOverflow },
            maxLines = if (expanded) Int.MAX_VALUE else 6,
            overflow = TextOverflow.Ellipsis,
        )
        if (cut || expanded) {
            BlockButton(
                text = stringResource(if (expanded) R.string.show_less else R.string.show_more),
                onClick = { expanded = !expanded },
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** Opens [address]; a phone without any browser must not close the app. */
@Composable
fun rememberOpenPage(): (String) -> Unit {
    val browser = LocalUriHandler.current
    return { address -> runCatching { browser.openUri(address) } }
}

private class Offer(val name: String, val logo: String?, val included: Boolean)

@Composable
fun WhereToWatch(watch: WatchOptions, modifier: Modifier = Modifier) {
    val open = rememberOpenPage()
    var all by rememberSaveable { mutableStateOf(false) }
    val offers = watch.stream.map { Offer(it.name, it.logoUrl, true) } + watch.rentOrBuy.map { Offer(it.name, it.logoUrl, false) }
    Column(modifier) {
        BlockTitle(stringResource(R.string.extras_watch))
        Boxes(if (all) offers else offers.take(FIRST_OFFERS), columns = 2) { offer, box ->
            val scheme = MaterialTheme.colorScheme
            val ink = if (offer.included) scheme.background else scheme.onBackground
            val link = watch.link
            Row(
                modifier = box
                    .clip(MaterialTheme.shapes.small)
                    .background(if (offer.included) scheme.onBackground else scheme.surfaceContainer)
                    .then(if (link != null) Modifier.clickable { open(link) } else Modifier.semantics(mergeDescendants = true) {})
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (offer.logo != null) PosterImage(offer.logo, contentDescription = null, modifier = Modifier.size(32.dp).clip(MaterialTheme.shapes.extraSmall))
                Column(Modifier.weight(1f)) {
                    val style = MaterialTheme.typography.titleSmall
                    Text(offer.name, style = style, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.snug(style))
                    Text(stringResource(if (offer.included) R.string.extras_stream else R.string.extras_rent_buy), style = MaterialTheme.typography.bodySmall, color = ink)
                }
            }
        }
        if (offers.size > FIRST_OFFERS && !all) {
            BlockButton(stringResource(R.string.extras_all_offers), onClick = { all = true }, modifier = Modifier.padding(top = 4.dp))
        }
        Text(
            text = stringResource(R.string.extras_watch_source, Locale("", watch.country).getDisplayCountry(appLocale())),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
fun Cast(cast: List<CastMember>, title: String, modifier: Modifier = Modifier) {
    if (cast.isEmpty()) return
    var all by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        BlockTitle(title)
        Boxes(if (all) cast else cast.take(FIRST_PEOPLE), columns = 2) { person, box ->
            Row(
                modifier = box
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .heightIn(min = 81.dp)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val picture = Modifier.align(Alignment.Top).size(width = 54.dp, height = 81.dp)
                if (person.photoUrl != null) {
                    PosterImage(person.photoUrl, contentDescription = null, alignment = BiasAlignment(0f, -0.6f), modifier = picture)
                } else {
                    Column(picture.background(LocalTape.current.pale), Arrangement.Center, Alignment.CenterHorizontally) {
                        Text(person.name.take(1), style = MaterialTheme.typography.titleLarge, color = Ink)
                    }
                }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Text(person.name, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    person.role?.takeIf { it.isNotBlank() }?.let { role ->
                        Text(role, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (cast.size > FIRST_PEOPLE && !all) {
            BlockButton(stringResource(R.string.title_everyone), onClick = { all = true }, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Names and what they are, one below the other. */
@Composable
fun FactRows(facts: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    if (facts.isEmpty()) return
    val large = LocalDensity.current.fontScale > 1.3f
    Block(modifier) {
        facts.forEachIndexed { index, (name, value) ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val quiet = MaterialTheme.colorScheme.onSurfaceVariant
            val row = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp).semantics(mergeDescendants = true) {}
            if (large) {
                Column(row) {
                    Text(name, style = MaterialTheme.typography.bodySmall, color = quiet)
                    Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            } else {
                Row(row, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(name, style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.width(108.dp))
                    Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** A quiet box around things that belong together. */
@Composable
fun Block(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier = modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainer),
    content = content,
)

private const val FIRST_OFFERS = 6
private const val FIRST_PEOPLE = 4
