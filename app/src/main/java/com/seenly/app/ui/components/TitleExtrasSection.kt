package com.seenly.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.providers.CastMember
import com.seenly.app.domain.providers.StreamingService
import com.seenly.app.domain.providers.TitleExtras
import com.seenly.app.domain.providers.WatchOptions
import com.seenly.app.ui.appLocale
import java.util.Locale

/** Trailer, where to watch and cast. [side] is the space to the edge of the screen. */
@Composable
fun TitleExtrasSection(extras: TitleExtras, side: Dp, modifier: Modifier = Modifier) {
    if (extras.isEmpty) return
    val browser = LocalUriHandler.current
    // A phone without any browser must not close the app.
    val open = { address: String -> runCatching { browser.openUri(address) }; Unit }
    Column(modifier) {
        extras.trailerUrl?.let { trailer ->
            QuietButton(onClick = { open(trailer) }, modifier = Modifier.padding(horizontal = side, vertical = 8.dp)) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.extras_trailer))
            }
        }
        extras.watch?.let { WhereToWatch(it, open, Modifier.padding(horizontal = side, vertical = 8.dp)) }
        if (extras.cast.isNotEmpty()) Cast(extras.cast, side)
    }
}

@Composable
private fun WhereToWatch(watch: WatchOptions, open: (String) -> Unit, modifier: Modifier) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ExtrasHeading(stringResource(R.string.extras_watch))
        if (watch.stream.isNotEmpty()) Services(stringResource(R.string.extras_stream), watch.stream)
        if (watch.rentOrBuy.isNotEmpty()) Services(stringResource(R.string.extras_rent_buy), watch.rentOrBuy)
        val country = Locale("", watch.country).getDisplayCountry(appLocale())
        Text(
            text = stringResource(R.string.extras_watch_source, country),
            style = MaterialTheme.typography.labelSmall,
            color = quiet,
        )
        watch.link?.let { link ->
            TextButton(onClick = { open(link) }, contentPadding = PaddingValues(vertical = 8.dp)) {
                Text(stringResource(R.string.extras_all_offers))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Services(label: String, services: List<StreamingService>) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        services.take(MAX_SERVICES).forEach { service ->
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.small) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                ) {
                    if (service.logoUrl != null) {
                        PosterImage(service.logoUrl, contentDescription = null, modifier = Modifier.size(24.dp).clip(MaterialTheme.shapes.extraSmall))
                    }
                    Text(
                        text = service.name,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Cast(cast: List<CastMember>, side: Dp) {
    ExtrasHeading(stringResource(R.string.extras_cast), Modifier.padding(horizontal = side).padding(top = 8.dp, bottom = 8.dp))
    LazyRow(contentPadding = PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(cast, key = { it.name }) { person ->
            Column(Modifier.width(84.dp).semantics(mergeDescendants = true) {}) {
                PosterImage(
                    url = person.photoUrl,
                    contentDescription = null,
                    modifier = Modifier.width(84.dp).height(112.dp).clip(MaterialTheme.shapes.medium),
                )
                Text(
                    text = person.name,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
                person.role?.let { role ->
                    Text(
                        text = role,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ExtrasHeading(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.semantics { heading() })

private const val MAX_SERVICES = 12
