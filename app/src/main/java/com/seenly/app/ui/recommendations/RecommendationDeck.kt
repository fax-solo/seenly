package com.seenly.app.ui.recommendations

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.ArtworkBackdrop
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.LoadingCard
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.formatRating
import com.seenly.app.ui.formatYear
import com.seenly.app.ui.theme.ArtworkShade
import com.seenly.app.ui.theme.Coral
import com.seenly.app.ui.theme.OnArtwork
import com.seenly.app.ui.theme.OnArtworkQuiet
import com.seenly.app.ui.theme.OnCoral
import kotlinx.coroutines.launch

private val CardHeight = 400.dp
private val CardShape = RoundedCornerShape(28.dp)

/**
 * One suggestion at a time. A swipe towards the main button plans the title, a swipe the
 * other way dismisses it for good. In Arabic the buttons change sides, and so does the swipe.
 */
@Composable
fun RecommendationDeck(
    state: RecommendationDeckUiState,
    onLike: (ProviderMedia) -> Unit,
    onDislike: (ProviderMedia) -> Unit,
    onSeenBefore: (ProviderMedia) -> Unit,
    onOpenDetails: (ProviderMedia) -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val errorText = appErrorText(state.error)
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (errorText != null) {
            ErrorBanner(message = errorText, onDismiss = onDismissError)
        }
        when {
            state.loading -> LoadingCard(Modifier.height(CardHeight), CardShape)

            state.cards.isEmpty() -> EmptyDeck(onRetry = onRetry)

            else -> DeckStack(state, onLike, onDislike, onSeenBefore, onOpenDetails)
        }
    }
}

@Composable
private fun EmptyDeck(onRetry: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, CardShape)
            .padding(24.dp),
    ) {
        Text(stringResource(R.string.deck_empty_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.deck_empty_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        QuietButton(onClick = onRetry) { Text(stringResource(R.string.details_refresh)) }
    }
}

@Composable
private fun DeckStack(
    state: RecommendationDeckUiState,
    onLike: (ProviderMedia) -> Unit,
    onDislike: (ProviderMedia) -> Unit,
    onSeenBefore: (ProviderMedia) -> Unit,
    onOpenDetails: (ProviderMedia) -> Unit,
) {
    val card = state.cards.first()
    val offsetX = remember(card.deckKey) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    val badgeAt = threshold / 4
    val toPlan = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val pulled = offsetX.value * toPlan
    val busy by rememberUpdatedState(state.busy)
    val dismiss = {
        if (!busy) {
            scope.launch {
                offsetX.animateTo(-threshold * 6 * toPlan)
                onDislike(card)
            }
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(CardHeight + 24.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            // Two plain cards behind say there is more to come.
            if (state.cards.size > 2) StackedCard(inset = 36.dp, lift = 24.dp, MaterialTheme.colorScheme.surfaceContainerHigh)
            if (state.cards.size > 1) StackedCard(inset = 18.dp, lift = 12.dp, MaterialTheme.colorScheme.surfaceContainerHighest)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CardHeight)
                    // Follows the finger, so it must not mirror in Arabic.
                    .graphicsLayer {
                        translationX = offsetX.value
                        rotationZ = offsetX.value / 70f
                    }
                    .pointerInput(card.deckKey) {
                        detectHorizontalDragGestures(
                            onDragCancel = { scope.launch { offsetX.animateTo(0f) } },
                            onDragEnd = {
                                when {
                                    offsetX.value * toPlan > threshold && !busy -> {
                                        onLike(card)
                                        scope.launch { offsetX.animateTo(0f) }
                                    }
                                    offsetX.value * toPlan < -threshold && !busy -> dismiss()
                                    else -> scope.launch { offsetX.animateTo(0f) }
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                scope.launch { offsetX.snapTo(offsetX.value + dragAmount) }
                            },
                        )
                    }
                    .clip(CardShape)
                    .clickable(onClickLabel = stringResource(R.string.open_details)) { onOpenDetails(card) },
            ) {
                DeckFace(card)
                if (pulled > badgeAt) {
                    SwipeBadge(stringResource(R.string.deck_plan), Coral, OnCoral, Modifier.align(Alignment.TopStart))
                } else if (pulled < -badgeAt) {
                    SwipeBadge(
                        stringResource(R.string.deck_not_interested),
                        OnArtwork,
                        ArtworkShade,
                        Modifier.align(Alignment.TopEnd),
                    )
                }
                if (state.busy) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(ArtworkShade.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator(color = Coral) }
                }
            }
        }
        state.links[card.deckKey]?.let { link ->
            Text(
                text = stringResource(R.string.deck_in_common, link.title, link.genres.take(3).joinToString(" · ")),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 14.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val quiet = MaterialTheme.colorScheme.surfaceContainerHigh
            val ink = MaterialTheme.colorScheme.onSurface
            DeckAction(Icons.Rounded.Close, stringResource(R.string.deck_not_interested), quiet, ink, !state.busy) { dismiss() }
            DeckAction(Icons.Rounded.Check, stringResource(R.string.deck_seen_before), quiet, ink, !state.busy) { onSeenBefore(card) }
            DeckAction(Icons.Rounded.Add, stringResource(R.string.deck_plan), Coral, OnCoral, !state.busy) { onLike(card) }
        }
    }
}

/** What to do with the card: three equal choices, with the main one in colour. */
@Composable
private fun RowScope.DeckAction(
    icon: ImageVector,
    label: String,
    container: Color,
    content: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = container,
        contentColor = content,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .semantics { role = Role.Button },
    ) {
        Column(
            modifier = Modifier
                .heightIn(min = 68.dp)
                .padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

@Composable
private fun BoxScope.StackedCard(inset: Dp, lift: Dp, color: Color) {
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = inset)
            .offset(y = -lift)
            .height(CardHeight)
            .background(color, CardShape),
    )
}

@Composable
private fun SwipeBadge(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = content,
        modifier = modifier
            .padding(18.dp)
            .background(container, CircleShape)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun BoxScope.DeckFace(media: ProviderMedia) {
    ArtworkBackdrop(media.posterUrl)
    Column(
        Modifier
            .align(Alignment.BottomStart)
            .padding(22.dp),
    ) {
        Text(
            text = media.title,
            style = MaterialTheme.typography.headlineLarge,
            color = OnArtwork,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        val facts = buildList {
            add(mediaTypeLabel(media.type))
            media.releaseDate?.let { add(formatYear(it.year)) }
            media.score?.let { add("★ ${formatRating(it).orEmpty()}") }
        }
        Text(
            text = facts.joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = OnArtworkQuiet,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (media.genres.isNotEmpty()) {
            Text(
                text = media.genres.take(3).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = OnArtworkQuiet,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
