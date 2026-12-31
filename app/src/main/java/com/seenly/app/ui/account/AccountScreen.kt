package com.seenly.app.ui.account

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.repository.AccountState
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.ChoicePill
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.PageHeader
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.formatAgo
import com.seenly.app.ui.seenlyViewModel

/** Text buttons that line up with the text above them. */
private val NoSides = PaddingValues(vertical = 8.dp)

private enum class Entry { SIGN_IN, CREATE, RECOVER }

@Composable
fun AccountScreen(
    container: AppContainer,
    onBack: () -> Unit,
    viewModel: AccountViewModel = seenlyViewModel { AccountViewModel(container) },
) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().imePadding()) {
        PageHeader(title = stringResource(R.string.account_title), onBack = onBack)
        if (state.working || account.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        appErrorText(state.error)?.let { ErrorBanner(message = it, onDismiss = viewModel::dismiss) }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.done?.let {
                Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
            }
            val code = account.recoveryCode
            when {
                account.signedIn && code != null -> RecoveryCode(code, viewModel::codeKept)
                account.signedIn -> SignedIn(account, state, viewModel)
                else -> SignedOut(account, state.working, viewModel)
            }
        }
    }
}

@Composable
private fun SignedOut(account: AccountState, working: Boolean, viewModel: AccountViewModel) {
    var entry by rememberSaveable { mutableStateOf(Entry.SIGN_IN) }
    var name by rememberSaveable { mutableStateOf(account.name.orEmpty()) }
    // Not saveable: a password does not belong in Android's saved state.
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    Quiet(stringResource(if (account.name != null) R.string.account_signed_out_elsewhere else R.string.account_intro))
    if (entry != Entry.RECOVER) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoicePill(stringResource(R.string.account_sign_in), entry == Entry.SIGN_IN, onClick = { entry = Entry.SIGN_IN })
            ChoicePill(stringResource(R.string.account_create), entry == Entry.CREATE, onClick = { entry = Entry.CREATE })
        }
    } else {
        Text(stringResource(R.string.account_recover_steps), style = MaterialTheme.typography.bodyMedium)
    }

    val go = {
        when (entry) {
            Entry.SIGN_IN -> viewModel.signIn(name, password)
            Entry.CREATE -> viewModel.signUp(name, password)
            Entry.RECOVER -> viewModel.recover(name, code, password)
        }
    }
    val ready = !working && name.isNotBlank() && password.isNotEmpty() && (entry != Entry.RECOVER || code.isNotBlank())

    OutlinedTextField(
        value = name,
        onValueChange = { name = it.take(40) },
        label = { Text(stringResource(R.string.account_name)) },
        supportingText = if (entry == Entry.CREATE) ({ Text(stringResource(R.string.account_name_rule)) }) else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
    )
    if (entry == Entry.RECOVER) {
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.take(40) },
            label = { Text(stringResource(R.string.account_code)) },
            placeholder = { Text("XXXXX-XXXXX-XXXXX-XXXXX") },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    PasswordField(
        value = password,
        onChange = { password = it },
        label = stringResource(if (entry == Entry.RECOVER) R.string.account_new_password else R.string.account_password),
        new = entry != Entry.SIGN_IN,
        onDone = { if (ready) go() },
    )
    if (entry == Entry.CREATE) Quiet(stringResource(R.string.account_no_email))
    Button(onClick = go, enabled = ready, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(
            stringResource(
                when (entry) {
                    Entry.SIGN_IN -> R.string.account_sign_in
                    Entry.CREATE -> R.string.account_create
                    Entry.RECOVER -> R.string.account_set_password
                },
            ),
        )
    }
    if (entry != Entry.CREATE) {
        TextButton(onClick = { entry = if (entry == Entry.RECOVER) Entry.SIGN_IN else Entry.RECOVER }, contentPadding = NoSides) {
            Text(stringResource(if (entry == Entry.RECOVER) R.string.account_back_to_sign_in else R.string.account_forgot))
        }
    }
    HorizontalDivider()
    Text(stringResource(R.string.account_what_title), style = MaterialTheme.typography.titleSmall)
    Quiet(stringResource(R.string.account_what))
    Quiet(stringResource(R.string.account_who_reads))
}

/** The only way back in after a forgotten password, so it fills the page until it is kept. */
@Composable
private fun RecoveryCode(code: String, onKept: () -> Unit) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    Text(stringResource(R.string.account_code_title), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.account_code_why), style = MaterialTheme.typography.bodyMedium)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Text(
            // Two groups to a line, so it never breaks inside one.
            text = code.split('-').chunked(2).joinToString("\n") { it.joinToString("-") },
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
            modifier = Modifier.padding(20.dp),
        )
    }
    QuietButton(onClick = { context.copySecret(code); copied = true }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(if (copied) R.string.account_copied else R.string.account_copy))
    }
    Button(onClick = onKept, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(stringResource(R.string.account_code_kept))
    }
}

/** Android 13 and later show what was copied; this asks them not to. */
private fun Context.copySecret(text: String) {
    val clip = ClipData.newPlainText("Seenly", text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
}

private enum class Ask { PASSWORD, SIGN_OUT, SIGN_OUT_EVERYWHERE, DELETE }

@Composable
private fun ColumnScope.SignedIn(account: AccountState, state: AccountUiState, viewModel: AccountViewModel) {
    var ask by rememberSaveable { mutableStateOf<Ask?>(null) }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(viewModel::download)
    }
    val idle = !state.working && !account.saving

    Text(account.name.orEmpty(), style = MaterialTheme.typography.headlineSmall)
    Quiet(
        account.lastSavedAt?.let { stringResource(R.string.account_last_saved, formatAgo(it)) } ?: stringResource(R.string.account_not_saved_yet),
    )
    Button(onClick = viewModel::save, enabled = idle, modifier = Modifier.heightIn(min = 52.dp)) {
        Text(stringResource(R.string.account_save_now))
    }
    Quiet(stringResource(R.string.account_automatic))

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(account.savesNotes, enabled = idle, role = Role.Switch, onValueChange = viewModel::setNotes)
            .padding(vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.account_notes), style = MaterialTheme.typography.titleSmall)
            Quiet(stringResource(R.string.account_notes_about))
        }
        Switch(checked = account.savesNotes, onCheckedChange = null, enabled = idle)
    }

    if (state.phones.isNotEmpty()) {
        HorizontalDivider()
        Text(stringResource(R.string.account_phones), style = MaterialTheme.typography.titleSmall)
        state.phones.forEach { phone ->
            Column {
                Text(phone.name, style = MaterialTheme.typography.bodyMedium)
                Quiet(if (phone.isThisOne) stringResource(R.string.account_this_phone) else stringResource(R.string.account_last_used, formatAgo(phone.lastUsedAt)))
            }
        }
    }

    HorizontalDivider()
    Column {
        Action(R.string.account_change_password, idle) { ask = Ask.PASSWORD }
        Action(R.string.account_download, idle) { saveFile.launch("seenly-account.json") }
        Action(R.string.account_sign_out, idle) { ask = Ask.SIGN_OUT }
        Action(R.string.account_sign_out_everywhere, idle) { ask = Ask.SIGN_OUT_EVERYWHERE }
        Action(R.string.account_delete, idle, danger = true) { ask = Ask.DELETE }
    }

    val close = { ask = null }
    when (ask) {
        Ask.PASSWORD -> PasswordDialog(R.string.account_change_password, null, R.string.save, withNew = true, close) { old, new -> viewModel.changePassword(old, new) }
        Ask.DELETE -> PasswordDialog(R.string.account_delete, R.string.account_delete_about, R.string.account_delete_confirm, withNew = false, close) { old, _ -> viewModel.delete(old) }
        Ask.SIGN_OUT -> SignOutDialog(R.string.account_sign_out, R.string.account_sign_out_about, close) { viewModel.signOut(everywhere = false) }
        Ask.SIGN_OUT_EVERYWHERE ->
            SignOutDialog(R.string.account_sign_out_everywhere, R.string.account_sign_out_everywhere_about, close) { viewModel.signOut(everywhere = true) }
        null -> Unit
    }
}

@Composable
private fun Action(label: Int, enabled: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, contentPadding = NoSides, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(label), color = if (danger && enabled) MaterialTheme.colorScheme.error else Color.Unspecified)
    }
}

@Composable
private fun SignOutDialog(title: Int, about: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(about)) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(stringResource(R.string.account_sign_out)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PasswordDialog(title: Int, about: Int?, confirm: Int, withNew: Boolean, onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                about?.let { Text(stringResource(it)) }
                PasswordField(old, { old = it }, stringResource(R.string.account_password), new = false)
                if (withNew) PasswordField(new, { new = it }, stringResource(R.string.account_new_password), new = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm(old, new) }, enabled = old.isNotEmpty() && (!withNew || new.isNotEmpty())) {
                Text(stringResource(confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, label: String, new: Boolean, onDone: () -> Unit = {}) {
    var shown by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(200)) },
        label = { Text(label) },
        supportingText = if (new) ({ Text(stringResource(R.string.account_password_rule)) }) else null,
        singleLine = true,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { shown = !shown }) {
                Icon(
                    if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    stringResource(if (shown) R.string.account_hide_password else R.string.account_show_password),
                )
            }
        },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.fillMaxWidth().semantics { contentType = if (new) ContentType.NewPassword else ContentType.Password },
    )
}

@Composable
private fun Quiet(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
