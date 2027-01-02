package com.seenly.app.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.model.TraktChoice
import com.seenly.app.domain.model.TraktContents
import com.seenly.app.domain.model.TraktImportState
import com.seenly.app.domain.model.TraktNotFound
import com.seenly.app.domain.model.TraktResult
import com.seenly.app.domain.model.TraktStep
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.BlockTitle
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.MainButton
import com.seenly.app.ui.components.PageHeader
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.SurfaceCard
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.seenlyViewModel

private const val TRAKT_EXPORT_URL = "https://trakt.tv/settings/data"

@Composable
fun TraktScreen(
    container: AppContainer,
    onBack: () -> Unit,
    viewModel: TraktViewModel = seenlyViewModel { TraktViewModel(container) },
) {
    val state by viewModel.importState.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var confirmUndo by rememberSaveable { mutableStateOf(false) }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.open(uri)
    }
    val pickZip = {
        zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(title = stringResource(R.string.trakt_title), onBack = onBack)
        if (state.step == TraktStep.READING || state.step == TraktStep.UNDOING) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        appErrorText(ui.error)?.let { ErrorBanner(message = it, onDismiss = viewModel::dismissError) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state.step) {
                TraktStep.NOTHING, TraktStep.READING -> item {
                    GuideSection(busy = state.step == TraktStep.READING, onChooseZip = pickZip)
                }
                TraktStep.READY -> item {
                    PreviewSection(
                        contents = state.contents,
                        initialChoice = state.choice,
                        onStart = viewModel::start,
                        onChooseAnother = pickZip,
                    )
                }
                TraktStep.RUNNING, TraktStep.WAITING -> item {
                    ProgressSection(state = state, onStop = viewModel::stop)
                }
                TraktStep.DONE -> {
                    item {
                        SummarySection(
                            result = state.result,
                            leftOut = state.contents.leftOut,
                            onUndo = { confirmUndo = true },
                            onChooseAnother = pickZip,
                        )
                    }
                    if (state.notFound.isNotEmpty()) {
                        item {
                            NotFoundHeader(
                                count = state.notFound.size,
                                onRetryAll = viewModel::lookAgain,
                            )
                        }
                        items(state.notFound, key = { it.key }) { item ->
                            NotFoundRow(item = item, onChoose = { viewModel.openPick(item) })
                        }
                    }
                }
                TraktStep.UNDOING -> item {
                    Text(
                        text = stringResource(R.string.trakt_undoing),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (confirmUndo) {
        AlertDialog(
            onDismissRequest = { confirmUndo = false },
            title = { Text(stringResource(R.string.trakt_undo_title)) },
            text = { Text(stringResource(R.string.trakt_undo_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmUndo = false
                        viewModel.undo()
                    },
                ) { Text(stringResource(R.string.trakt_undo)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmUndo = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    ui.pick?.let { pick ->
        PickSheet(
            pick = pick,
            onDismiss = viewModel::closePick,
            onQueryChange = viewModel::setPickQuery,
            onChoose = viewModel::choosePick,
        )
    }
}

@Composable
private fun GuideSection(busy: Boolean, onChooseZip: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.trakt_intro),
            style = MaterialTheme.typography.bodyLarge,
        )
        SurfaceCard {
            Text(stringResource(R.string.trakt_step_1), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.trakt_step_2), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.trakt_step_3), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            QuietButton(
                onClick = { runCatching { uriHandler.openUri(TRAKT_EXPORT_URL) } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.trakt_open_website))
            }
        }
        MainButton(
            onClick = onChooseZip,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(R.string.trakt_choose_zip))
        }
    }
}

@Composable
private fun PreviewSection(
    contents: TraktContents,
    initialChoice: TraktChoice,
    onStart: (TraktChoice) -> Unit,
    onChooseAnother: () -> Unit,
) {
    var choice by remember(initialChoice) { mutableStateOf(initialChoice) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (contents.incomplete) {
            SurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.trakt_incomplete), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        SurfaceCard {
            Text(stringResource(R.string.trakt_found_in_file), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                text = listOf(
                    pluralStringResource(R.plurals.titles_count, contents.films + contents.series, contents.films + contents.series),
                    pluralStringResource(R.plurals.viewings_count, contents.viewings, contents.viewings),
                    pluralStringResource(R.plurals.lists_count, contents.lists, contents.lists),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (contents.leftOut > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = pluralStringResource(R.plurals.trakt_left_out, contents.leftOut, contents.leftOut),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        BlockTitle(stringResource(R.string.trakt_what_to_bring))
        Column {
            ChoiceCheckRow(
                label = stringResource(R.string.trakt_choice_history, formatNumber(contents.viewings)),
                checked = choice.history,
                enabled = contents.viewings > 0,
                onChecked = { choice = choice.copy(history = it) },
            )
            ChoiceCheckRow(
                label = stringResource(R.string.trakt_choice_ratings, formatNumber(contents.ratings)),
                checked = choice.ratings,
                enabled = contents.ratings > 0,
                onChecked = { choice = choice.copy(ratings = it) },
            )
            ChoiceCheckRow(
                label = stringResource(R.string.trakt_choice_watchlist, formatNumber(contents.watchlist)),
                checked = choice.watchlist,
                enabled = contents.watchlist > 0,
                onChecked = { choice = choice.copy(watchlist = it) },
            )
            ChoiceCheckRow(
                label = stringResource(R.string.trakt_choice_lists, formatNumber(contents.favorites + contents.lists)),
                checked = choice.lists,
                enabled = contents.favorites + contents.lists > 0,
                onChecked = { choice = choice.copy(lists = it) },
            )
            ChoiceCheckRow(
                label = stringResource(R.string.trakt_choice_words, formatNumber(contents.reviews + contents.notes)),
                checked = choice.words,
                enabled = contents.reviews + contents.notes > 0,
                onChecked = { choice = choice.copy(words = it) },
            )
            ChoiceCheckRow(
                label = stringResource(R.string.trakt_choice_dropped, formatNumber(contents.hidden)),
                checked = choice.dropped,
                enabled = contents.hidden > 0,
                onChecked = { choice = choice.copy(dropped = it) },
            )
        }
        MainButton(
            onClick = { onStart(choice) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(stringResource(R.string.trakt_start))
        }
        QuietButton(
            onClick = onChooseAnother,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.trakt_choose_another))
        }
    }
}

@Composable
private fun ChoiceCheckRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChecked)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProgressSection(state: TraktImportState, onStop: () -> Unit) {
    val progress = if (state.total > 0) state.done.toFloat() / state.total.toFloat() else 0f
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SurfaceCard {
            Text(
                text = stringResource(
                    if (state.step == TraktStep.WAITING) R.string.trakt_waiting else R.string.trakt_running,
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text(
                text = "${formatNumber(state.done)} / ${formatNumber(state.total)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.current?.let { title ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        QuietButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.trakt_stop))
        }
    }
}

@Composable
private fun SummarySection(
    result: TraktResult,
    leftOut: Int,
    onUndo: () -> Unit,
    onChooseAnother: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SurfaceCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.trakt_done), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = listOf(
                    pluralStringResource(R.plurals.titles_count, result.added + result.known, result.added + result.known),
                    pluralStringResource(R.plurals.viewings_count, result.viewings, result.viewings),
                    pluralStringResource(R.plurals.lists_count, result.listed, result.listed),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (result.ratings > 0 || result.words > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.trakt_summary_extras, formatNumber(result.ratings), formatNumber(result.words)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (result.missedEpisodes > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = pluralStringResource(R.plurals.trakt_missed_episodes, result.missedEpisodes, result.missedEpisodes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (leftOut > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = pluralStringResource(R.plurals.trakt_left_out, leftOut, leftOut),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(onClick = onUndo, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.trakt_undo))
            }
            QuietButton(onClick = onChooseAnother, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.trakt_choose_another))
            }
        }
    }
}

@Composable
private fun NotFoundHeader(count: Int, onRetryAll: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = pluralStringResource(R.plurals.trakt_not_found_count, count, count),
            style = MaterialTheme.typography.titleMedium,
        )
        TextButton(onClick = onRetryAll) { Text(stringResource(R.string.try_again)) }
    }
}

@Composable
private fun NotFoundRow(item: TraktNotFound, onChoose: () -> Unit) {
    SurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val note = listOfNotNull(
                    item.year?.toString(),
                    item.viewings.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.viewings_count, it, it) },
                    if (item.needsAccount) stringResource(R.string.trakt_needs_account) else null,
                ).joinToString(" · ")
                if (note.isNotEmpty()) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = onChoose) { Text(stringResource(R.string.trakt_pick)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickSheet(
    pick: TraktPickUi,
    onDismiss: () -> Unit,
    onQueryChange: (String) -> Unit,
    onChoose: (ProviderMedia) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item(key = "header") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.trakt_pick_title), style = MaterialTheme.typography.titleLarge)
                    var text by remember(pick.target.key) {
                        mutableStateOf(TextFieldValue(pick.query, TextRange(0, pick.query.length)))
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = {
                            if (it.text != text.text) onQueryChange(it.text)
                            text = it
                        },
                        label = { Text(stringResource(R.string.tracking_search)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item(key = "status") {
                if (pick.searching || pick.saving) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
                }
                appErrorText(pick.error)?.let { ErrorBanner(message = it) }
                if (!pick.searching && pick.results.isEmpty() && pick.error == null) {
                    Text(
                        text = stringResource(R.string.tracking_no_results),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    )
                }
            }
            items(pick.results, key = { "${it.provider}:${it.externalId}" }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !pick.saving) { onChoose(item) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PosterImage(
                        url = item.posterUrl,
                        contentDescription = null,
                        modifier = Modifier.size(width = 44.dp, height = 62.dp).clip(MaterialTheme.shapes.small),
                    )
                    Column {
                        Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = listOfNotNull(mediaTypeLabel(item.type), item.releaseDate?.year?.toString()).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
