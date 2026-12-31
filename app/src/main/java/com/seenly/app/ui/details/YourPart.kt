package com.seenly.app.ui.details

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seenly.app.R
import com.seenly.app.domain.model.Media
import com.seenly.app.domain.model.MediaList
import com.seenly.app.domain.model.MediaType
import com.seenly.app.ui.components.EdgeButton
import com.seenly.app.ui.components.RatingStars
import com.seenly.app.ui.components.SurfaceCard
import com.seenly.app.ui.components.mediaListName
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.formatMedium
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.formatRating

// What you wrote about a title, and the questions its page asks.

@Composable
internal fun SectionTitle(title: String, trailing: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SIDE, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun RewatchCard(
    count: Int,
    onEdit: () -> Unit,
) {
    SurfaceCard(modifier = Modifier.padding(horizontal = SIDE, vertical = 6.dp)) {
        TextBesideButton(
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.details_rewatch_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = formatNumber(count),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            button = {
                EdgeButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Replay, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.details_set_rewatch_count))
                }
            },
        )
    }
}

@Composable
internal fun RewatchDialog(
    currentCount: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var input by rememberSaveable(currentCount) { mutableStateOf(currentCount.toString()) }
    val parsed = input.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details_rewatch_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.details_rewatch_message),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { value ->
                        if (value.length <= 3 && value.all(Char::isDigit)) input = value
                    },
                    label = { Text(stringResource(R.string.details_rewatch_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null && parsed in 0..100,
                onClick = { parsed?.let(onSave) },
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
internal fun ReviewSection(
    media: Media,
    revealSpoiler: Boolean,
    onToggleSpoiler: () -> Unit,
    onEdit: () -> Unit,
) {
    val hasReview = !media.review.isNullOrBlank()
    val hasNotes = !media.personalNotes.isNullOrBlank()
    if (!hasReview && !hasNotes && media.personalRating == null) {
        SurfaceCard(modifier = Modifier.padding(horizontal = SIDE, vertical = 6.dp)) {
            TextBesideButton(
                text = {
                    Column(Modifier.padding(end = 8.dp)) {
                        Text(
                            text = stringResource(R.string.details_review),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.details_review_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                button = {
                    EdgeButton(onClick = onEdit) { Text(stringResource(R.string.details_write_review)) }
                },
            )
        }
        return
    }

    SurfaceCard(modifier = Modifier.padding(horizontal = SIDE, vertical = 6.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.details_review),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onEdit) {
                    Text(stringResource(R.string.edit))
                }
            }
            RatingStars(media.personalRating)
            if (hasReview) {
                Spacer(Modifier.height(6.dp))
                if (media.reviewIsSpoiler && !revealSpoiler) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                text = stringResource(R.string.details_spoiler_warning),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            TextButton(onClick = onToggleSpoiler) {
                                Text(stringResource(R.string.details_show_spoiler))
                            }
                        }
                    }
                } else {
                    Text(
                        text = media.review.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    )
                    if (media.reviewIsSpoiler) {
                        TextButton(onClick = onToggleSpoiler) {
                            Text(stringResource(R.string.details_hide_spoiler))
                        }
                    }
                }
            }
            if (hasNotes) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.details_notes),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = media.personalNotes.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            media.reviewUpdatedAt?.let { updated ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        R.string.details_review_updated,
                        java.time.Instant.ofEpochMilli(updated)
                            .atZone(java.time.ZoneId.systemDefault())
                            .toLocalDate()
                            .formatMedium(),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun ReviewDialog(
    media: Media,
    onDismiss: () -> Unit,
    onSave: (Double?, String?, Boolean, String?) -> Unit,
) {
    var hasRating by remember { mutableStateOf(media.personalRating != null) }
    var rating by remember { mutableFloatStateOf((media.personalRating ?: 7.0).toFloat()) }
    var review by remember { mutableStateOf(media.review.orEmpty()) }
    var spoiler by remember { mutableStateOf(media.reviewIsSpoiler) }
    var notes by remember { mutableStateOf(media.personalNotes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details_review)) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.details_rating),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (hasRating) {
                        Text(
                            text = "${formatRating(rating.toDouble())} / 10",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = hasRating,
                        onCheckedChange = { checked -> hasRating = checked },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (hasRating) {
                            stringResource(R.string.details_rating)
                        } else {
                            stringResource(R.string.details_no_rating)
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (hasRating) {
                    Slider(
                        value = rating,
                        onValueChange = { rating = it },
                        valueRange = 0f..10f,
                        steps = 19,
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = review,
                    onValueChange = { review = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp),
                    label = { Text(stringResource(R.string.details_review)) },
                    placeholder = { Text(stringResource(R.string.details_review_hint)) },
                    minLines = 4,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.details_spoiler),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = spoiler, onCheckedChange = { spoiler = it })
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.details_notes)) },
                    placeholder = { Text(stringResource(R.string.details_notes_hint)) },
                    minLines = 2,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        if (hasRating) rating.toDouble() else null,
                        review.trim().takeIf { it.isNotEmpty() },
                        spoiler,
                        notes.trim().takeIf { it.isNotEmpty() },
                    )
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun EditTitleDialog(
    media: Media,
    onDismiss: () -> Unit,
    onSave: (String, MediaType, Int?, Int?, Int?) -> Unit,
) {
    var title by remember { mutableStateOf(media.title) }
    var type by remember { mutableStateOf(media.type) }
    var seasons by remember { mutableStateOf(media.totalSeasons?.toString().orEmpty()) }
    var episodes by remember { mutableStateOf(media.totalEpisodes?.toString().orEmpty()) }
    var runtime by remember { mutableStateOf(media.runtimeMinutes?.toString().orEmpty()) }
    var typeMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details_edit_title)) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.details_title)) },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                Box {
                    EdgeButton(
                        onClick = { typeMenu = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(mediaTypeLabel(type), modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = typeMenu, onDismissRequest = { typeMenu = false }) {
                        MediaType.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(mediaTypeLabel(option)) },
                                onClick = {
                                    type = option
                                    typeMenu = false
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = seasons,
                    onValueChange = { value -> seasons = value.filter { it.isDigit() } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.details_total_seasons)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = episodes,
                    onValueChange = { value -> episodes = value.filter { it.isDigit() } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.details_total_episodes)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = runtime,
                    onValueChange = { value -> runtime = value.filter { it.isDigit() } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.details_runtime_minutes)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.details_local_edit_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        title,
                        type,
                        seasons.toIntOrNull(),
                        episodes.toIntOrNull(),
                        runtime.toIntOrNull(),
                    )
                },
                enabled = title.isNotBlank(),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun ListPickerDialog(
    lists: List<MediaList>,
    memberships: Set<Long>,
    onToggle: (Long, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details_add_to_list)) },
        text = {
            if (lists.isEmpty()) {
                Text(stringResource(R.string.lists_empty_title))
            } else {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    lists.forEach { list ->
                        val member = list.id in memberships
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggle(list.id, member) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = member,
                                onCheckedChange = { onToggle(list.id, member) },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(mediaListName(list), style = MaterialTheme.typography.bodyMedium)
                                if (list.description != null) {
                                    Text(
                                        text = list.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
        },
    )
}
