package com.seenly.app.ui.backup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.repository.BackupSummary
import com.seenly.app.domain.repository.ImportMode
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.ChoiceRow
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.PageHeader
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.SurfaceCard
import com.seenly.app.ui.seenlyViewModel
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
fun BackupScreen(
    container: AppContainer,
    onBack: () -> Unit,
    viewModel: BackupViewModel = seenlyViewModel { BackupViewModel(container) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    var showModeDialog by rememberSaveable { mutableStateOf(false) }
    var replaceSelected by rememberSaveable { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) viewModel.export(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingImport = uri
            replaceSelected = false
            showModeDialog = true
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(title = stringResource(R.string.backup_title), onBack = onBack)
        if (state.working) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        val errorText = appErrorText(state.error)
        if (errorText != null) {
            ErrorBanner(message = errorText, onDismiss = viewModel::dismiss)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.backup_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            state.summary?.let { summary ->
                item {
                    ResultCard(summary = summary, imported = state.imported)
                }
            }

            item {
                Column(Modifier.padding(top = 16.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.FileDownload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.backup_export),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.backup_export_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                exportLauncher.launch("seenly-backup-${LocalDate.now()}.json")
                            },
                            enabled = !state.working,
                            modifier = Modifier.heightIn(min = 52.dp),
                        ) {
                            Text(stringResource(R.string.backup_export))
                        }
                    }
                }
            }

            item {
                Column(Modifier.padding(top = 16.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.FileUpload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.backup_import),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.backup_import_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        QuietButton(
                            onClick = {
                                importLauncher.launch(arrayOf("application/json", "text/plain"))
                            },
                            enabled = !state.working,
                            modifier = Modifier.heightIn(min = 52.dp),
                        ) {
                            Text(stringResource(R.string.backup_import))
                        }
                    }
                }
            }

            item {
                Column(Modifier.padding(top = 16.dp)) {
                    Column {
                        Text(
                            text = stringResource(R.string.backup_about_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.backup_about_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.backup_credentials_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.backup_schema_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showModeDialog && pendingImport != null) {
        AlertDialog(
            onDismissRequest = {
                showModeDialog = false
                pendingImport = null
            },
            title = { Text(stringResource(R.string.backup_choose_mode)) },
            text = {
                Column {
                    ChoiceRow(
                        label = stringResource(R.string.backup_merge),
                        note = stringResource(R.string.backup_merge_description),
                        selected = !replaceSelected,
                        onSelect = { replaceSelected = false },
                    )
                    ChoiceRow(
                        label = stringResource(R.string.backup_replace),
                        note = stringResource(R.string.backup_replace_description),
                        selected = replaceSelected,
                        onSelect = { replaceSelected = true },
                    )
                    if (replaceSelected) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.backup_replace_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val uri = pendingImport
                        if (uri != null) {
                            viewModel.import(
                                uri,
                                if (replaceSelected) ImportMode.REPLACE else ImportMode.MERGE,
                            )
                        }
                        showModeDialog = false
                        pendingImport = null
                    },
                ) {
                    Text(
                        stringResource(
                            if (replaceSelected) R.string.backup_replace else R.string.backup_merge,
                        ),
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showModeDialog = false
                        pendingImport = null
                    },
                ) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun ResultCard(summary: BackupSummary, imported: Boolean) {
    SurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(
                    if (imported) R.string.backup_import_success else R.string.backup_export_success,
                ),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = listOf(
                pluralStringResource(R.plurals.titles_count, summary.mediaCount, summary.mediaCount),
                pluralStringResource(R.plurals.episodes_count, summary.episodeCount, summary.episodeCount),
                pluralStringResource(R.plurals.viewings_count, summary.eventCount, summary.eventCount),
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = listOf(
                pluralStringResource(R.plurals.lists_count, summary.listCount, summary.listCount),
                pluralStringResource(R.plurals.goals_count, summary.goalCount, summary.goalCount),
                stringResource(R.string.backup_summary_format, summary.schemaVersion),
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
