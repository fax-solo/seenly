package com.seenly.app.ui.sync

import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.model.PcSyncState
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.PageHeader
import com.seenly.app.ui.seenlyViewModel
import kotlinx.coroutines.flow.take

@Composable
fun PcSyncScreen(
    container: AppContainer,
    onBack: () -> Unit,
    viewModel: PcSyncViewModel = seenlyViewModel { PcSyncViewModel(container) },
) {
    val pairing by viewModel.pairing.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    PcSyncContent(
        pairing = pairing,
        state = state,
        onBack = onBack,
        onPair = viewModel::pair,
        onSync = viewModel::sync,
        onUnpair = viewModel::unpair,
        onDismissError = viewModel::dismissError,
    )
}

@Composable
internal fun PcSyncContent(
    pairing: PcSyncState,
    state: PcSyncUiState,
    onBack: () -> Unit,
    onPair: (code: String, address: String) -> Unit,
    onSync: () -> Unit,
    onUnpair: () -> Unit,
    onDismissError: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        PageHeader(title = stringResource(R.string.sync_title), onBack = onBack)
        if (state.working) LinearProgressIndicator(Modifier.fillMaxWidth())
        appErrorText(state.error)?.let { ErrorBanner(message = it, onDismiss = onDismissError) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.sync_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                if (pairing.paired) {
                    PairedCard(pairing, state, onSync, onUnpair)
                } else {
                    PairCard(state.working, onPair)
                }
            }
        }
    }
}

@Composable
private fun PairedCard(pairing: PcSyncState, state: PcSyncUiState, onSync: () -> Unit, onUnpair: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = pairing.pcName?.let { stringResource(R.string.sync_paired_with, it) }
                    ?: stringResource(R.string.sync_paired),
                style = MaterialTheme.typography.titleMedium,
            )
            pairing.lastSyncAt?.let { at ->
                Text(
                    text = stringResource(
                        R.string.sync_last,
                        DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.added?.let { added ->
                Text(
                    text = if (added == 0) stringResource(R.string.sync_up_to_date) else stringResource(R.string.sync_added, added),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                Button(onClick = onSync, enabled = !state.working, modifier = Modifier.heightIn(min = 52.dp)) { Text(stringResource(R.string.sync_now)) }
                TextButton(onClick = onUnpair, enabled = !state.working) { Text(stringResource(R.string.sync_unpair)) }
            }
        }
    }
}

@Composable
private fun PairCard(working: Boolean, onPair: (code: String, address: String) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var showAddress by rememberSaveable { mutableStateOf(false) }
    // Codes and addresses read left to right in Arabic too.
    val leftToRight = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr)
    Column(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.sync_steps), style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.take(24) },
                label = { Text(stringResource(R.string.sync_code)) },
                placeholder = { Text("XXXX-XXXX-XXXX-XXXX") },
                singleLine = true,
                textStyle = leftToRight,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if (showAddress) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it.take(60) },
                    label = { Text(stringResource(R.string.sync_address)) },
                    placeholder = { Text("192.168.1.20") },
                    singleLine = true,
                    textStyle = leftToRight,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onPair(code, address) },
                    enabled = !working && code.isNotBlank(),
                    modifier = Modifier.heightIn(min = 52.dp),
                ) {
                    Text(stringResource(R.string.sync_pair))
                }
                if (!showAddress) {
                    TextButton(onClick = { showAddress = true }) { Text(stringResource(R.string.sync_enter_address)) }
                }
            }
        }
    }
}
