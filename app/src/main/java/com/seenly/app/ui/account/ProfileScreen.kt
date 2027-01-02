package com.seenly.app.ui.account

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.BuildConfig
import com.seenly.app.R
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.TrackedState
import com.seenly.app.domain.repository.AccountState
import com.seenly.app.domain.repository.LinkedBrowser
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.BlockButton
import com.seenly.app.ui.components.BlockTitle
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.MainButton
import com.seenly.app.ui.components.PageHeader
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.RoundButton
import com.seenly.app.ui.components.TwoViews
import com.seenly.app.ui.components.placeLabel
import com.seenly.app.ui.components.displayName
import com.seenly.app.ui.formatAgo
import com.seenly.app.ui.formatHoursShort
import com.seenly.app.ui.formatNumber
import com.seenly.app.ui.library.ShelfStrip
import com.seenly.app.ui.seenlyViewModel
import com.seenly.app.ui.tapes.PictureTape
import com.seenly.app.ui.tapes.Tape
import com.seenly.app.ui.theme.Ink
import com.seenly.app.ui.theme.snug
import kotlinx.coroutines.delay

private val EDGE = 16.dp
private const val CODE_LENGTH = 8

/** Text buttons that line up with the text above them. */
private val NoSides = PaddingValues(vertical = 8.dp)

private enum class Entry { SIGN_IN, CREATE, RECOVER }

/** Your shelf in short, the account with its browsers and phones, and the pages that are set up once. */
@Composable
fun ProfileScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenTracking: () -> Unit,
    onOpenPcSync: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    viewModel: AccountViewModel = seenlyViewModel { AccountViewModel(container) },
) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val shelf by viewModel.shelf.collectAsStateWithLifecycle()
    val linking = state.linking
    val linked = state.linked
    val scroll = rememberScrollState()
    // Each of these is a page of its own, so it starts at its top. Coming back from another page keeps the place.
    val part = listOf(!linking, linked == null, account.signedIn, account.recoveryCode == null).joinToString()
    var shown by rememberSaveable { mutableStateOf(part) }
    LaunchedEffect(part) {
        if (part != shown) {
            shown = part
            scroll.scrollTo(0)
        }
    }
    BackHandler(enabled = linking || linked != null, onBack = viewModel::closeLink)

    Column(Modifier.fillMaxSize().imePadding()) {
        PageHeader(
            title = stringResource(if (linking) R.string.link_browser else if (linked != null) R.string.link_title else R.string.profile_title),
            onBack = if (linking || linked != null) viewModel::closeLink else onBack,
        ) {
            if (!linking && linked == null) RoundButton(Icons.Rounded.Settings, stringResource(R.string.settings_title), onOpenSettings)
        }
        if (state.working || state.checkingUpdate || account.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        appErrorText(state.error)?.let { ErrorBanner(message = it, onDismiss = viewModel::dismiss) }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(start = EDGE, end = EDGE, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val code = account.recoveryCode
            when {
                account.signedIn && code != null -> RecoveryCode(code, viewModel::codeKept)
                account.signedIn && linking -> LinkPage(idle = !state.working, onLink = viewModel::linkBrowser)
                account.signedIn && linked != null -> LinkedPage(linked, viewModel, onOpenTracking, onOpenMedia)
                else -> {
                    if (account.signedIn) {
                        val style = MaterialTheme.typography.displayMedium
                        Column {
                            Text(account.name.orEmpty(), style = style, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.snug(style))
                            Quiet(
                                state.done?.let { stringResource(it) }
                                    ?: account.lastSavedAt?.let { stringResource(R.string.account_last_saved, formatAgo(it)) }
                                    ?: stringResource(R.string.account_not_saved_yet),
                            )
                        }
                    } else {
                        state.done?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyLarge) }
                    }
                    if (shelf.titles.isNotEmpty()) {
                        ShelfStrip(shelf.titles)
                        Figures(shelf)
                    }
                    if (account.signedIn) SignedIn(account, state, viewModel) else if (account.available) SignedOut(account, state.working, viewModel)
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Line(R.string.backup_title, onClick = onOpenBackup)
                        Line(R.string.tracking_title, onClick = onOpenTracking)
                        Line(R.string.sync_title, onClick = onOpenPcSync)
                        UpdateLine(state = state, onCheck = viewModel::checkForUpdate)
                    }
                    About(usesTmdb = account.available)
                }
            }
        }
    }
}

@Composable
private fun Figures(shelf: ShelfInShort) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf(
        formatHoursShort(shelf.minutes) to stringResource(R.string.profile_hours),
        formatNumber(shelf.series) to pluralStringResource(R.plurals.profile_series, shelf.series),
        formatNumber(shelf.films) to pluralStringResource(R.plurals.profile_films, shelf.films),
    ).forEach { (value, what) ->
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            val style = MaterialTheme.typography.headlineMedium
            Text(value, style = style, modifier = Modifier.snug(style))
            Quiet(what)
        }
    }
}

@Composable
private fun SignedOut(account: AccountState, working: Boolean, viewModel: AccountViewModel) {
    var entry by rememberSaveable { mutableStateOf(if (account.name != null) Entry.SIGN_IN else Entry.CREATE) }
    var name by rememberSaveable { mutableStateOf(account.name.orEmpty()) }
    // Not saveable: a password does not belong in Android's saved state.
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    if (entry == Entry.RECOVER) {
        Text(stringResource(R.string.account_recover_steps), style = MaterialTheme.typography.bodyLarge)
    } else {
        Column {
            BlockTitle(stringResource(R.string.profile_safe))
            Text(
                stringResource(if (account.name != null) R.string.account_signed_out_elsewhere else R.string.account_intro),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        TwoViews(
            first = stringResource(R.string.profile_new),
            second = stringResource(R.string.profile_have),
            onSecond = { entry = if (it) Entry.SIGN_IN else Entry.CREATE },
            isSecond = entry == Entry.SIGN_IN,
        )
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
    MainButton(onClick = go, enabled = ready, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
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
    Column {
        BlockTitle(stringResource(R.string.account_what_title))
        Quiet(stringResource(R.string.account_what))
        Quiet(stringResource(R.string.account_who_reads), Modifier.padding(top = 8.dp))
    }
}

/** The only way back in after a forgotten password, so it fills the page until it is kept. */
@Composable
private fun RecoveryCode(code: String, onKept: () -> Unit) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    Text(stringResource(R.string.account_code_title), style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
    Text(stringResource(R.string.account_code_why), style = MaterialTheme.typography.bodyLarge)
    Box(Modifier.fillMaxWidth().background(Tape.YELLOW.strong, MaterialTheme.shapes.medium)) {
        Text(
            // Two groups to a line, so it never breaks inside one.
            text = code.split('-').chunked(2).joinToString("\n") { it.joinToString("-") },
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
            color = Ink,
            modifier = Modifier.padding(20.dp),
        )
    }
    QuietButton(onClick = { context.copySecret(code); copied = true }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(if (copied) R.string.account_copied else R.string.account_copy))
    }
    MainButton(onClick = onKept, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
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

    Column {
        BlockTitle(stringResource(R.string.link_title))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (state.devices.browsers.isEmpty()) Quiet(stringResource(R.string.link_about), Modifier.padding(bottom = 6.dp))
            state.devices.browsers.forEach { browser ->
                Device(browser.name, stringResource(R.string.account_last_used, formatAgo(browser.lastUsedAt))) {
                    TextButton(onClick = { viewModel.unlink(browser) }, enabled = idle) { Text(stringResource(R.string.link_remove)) }
                }
            }
            MainButton(onClick = viewModel::startLink, enabled = idle, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(stringResource(R.string.link_browser))
            }
        }
        if (state.devices.phones.isNotEmpty()) {
            BlockTitle(stringResource(R.string.profile_phones))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.devices.phones.forEach { phone ->
                    Device(phone.name, if (phone.isThisOne) stringResource(R.string.account_this_phone) else stringResource(R.string.account_last_used, formatAgo(phone.lastUsedAt)))
                }
            }
        }
        BlockTitle(stringResource(R.string.account_title))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
                    .toggleable(account.savesNotes, enabled = idle, role = Role.Switch, onValueChange = viewModel::setNotes),
            ) {
                Device(stringResource(R.string.account_notes), stringResource(R.string.account_notes_about)) {
                    Switch(checked = account.savesNotes, onCheckedChange = null, enabled = idle, modifier = Modifier.padding(end = 6.dp))
                }
            }
            Line(R.string.account_save_now, R.string.account_automatic, idle, onClick = viewModel::save)
            Line(R.string.account_change_password, enabled = idle) { ask = Ask.PASSWORD }
            Line(R.string.account_download, enabled = idle) { saveFile.launch("seenly-account.json") }
            Line(R.string.account_sign_out, enabled = idle) { ask = Ask.SIGN_OUT }
            Line(R.string.account_sign_out_everywhere, enabled = idle) { ask = Ask.SIGN_OUT_EVERYWHERE }
            Line(R.string.account_delete, enabled = idle, danger = true) { ask = Ask.DELETE }
        }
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

/** A browser or phone, or anything else with a name, a note and something at its end. */
@Composable
private fun Device(name: String, note: String, end: @Composable () -> Unit = {}) = Row(
    modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
        .heightIn(min = 64.dp).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 8.dp)) {
        Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Quiet(note)
    }
    end()
}

@Composable
private fun UpdateLine(state: AccountUiState, onCheck: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val update = state.availableUpdate
    val noteText = when {
        state.checkingUpdate -> stringResource(R.string.update_checking)
        update != null -> stringResource(R.string.update_available, update.version)
        state.updateChecked -> stringResource(R.string.update_latest, BuildConfig.VERSION_NAME)
        else -> stringResource(R.string.more_version, BuildConfig.VERSION_NAME)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(enabled = !state.checkingUpdate, role = Role.Button) {
                if (update != null) runCatching { uriHandler.openUri(update.url) } else onCheck()
            }
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(if (update != null) R.string.update_download else R.string.update_check),
                style = MaterialTheme.typography.titleMedium,
                color = if (update != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Quiet(noteText)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Line(label: Int, note: Int? = null, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) = Row(
    modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Column(Modifier.weight(1f)) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium, color = if (enabled) color else color.copy(alpha = 0.5f))
        note?.let { Quiet(stringResource(it)) }
    }
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The code shown in the browser is typed in here; the page changes once the phone accepts it. */
@Composable
private fun ColumnScope.LinkPage(idle: Boolean, onLink: (String) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    val ready = idle && code.length == CODE_LENGTH
    val go = { if (ready) onLink(code) }
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Tape.YELLOW.pale).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(R.string.link_code_title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Ink)
        Text(stringResource(R.string.link_code_about), style = MaterialTheme.typography.bodyMedium, color = Ink)
    }
    OutlinedTextField(
        value = code,
        onValueChange = { typed -> code = typed.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(CODE_LENGTH) },
        label = { Text(stringResource(R.string.link_code_label)) },
        placeholder = { Text("XXXX-XXXX") },
        singleLine = true,
        enabled = idle,
        textStyle = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Ltr, letterSpacing = 0.12.em),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { go() }),
        modifier = Modifier.fillMaxWidth(),
    )
    MainButton(onClick = go, enabled = ready, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(stringResource(R.string.link_action))
    }
    Column {
        BlockTitle(stringResource(R.string.link_sends_title))
        Text(stringResource(R.string.link_sends), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ColumnScope.LinkedPage(browser: LinkedBrowser, viewModel: AccountViewModel, onOpenTracking: () -> Unit, onOpenMedia: (Long) -> Unit) {
    val arrived by viewModel.arrived.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().background(Tape.GREEN.strong, MaterialTheme.shapes.medium).padding(14.dp)) {
        val style = MaterialTheme.typography.displaySmall
        Text(stringResource(R.string.link_done_title, browser.name), style = style, color = Ink, modifier = Modifier.snug(style).semantics { heading() })
        Text(stringResource(R.string.link_done_about), style = MaterialTheme.typography.bodyLarge, color = Ink)
    }
    val known = arrived.filter { it.state != TrackedState.REVIEW }
    val questions = arrived.size - known.size
    Column {
        BlockTitle(stringResource(R.string.link_arrived), note = formatNumber(known.size))
        if (known.isEmpty()) Quiet(stringResource(R.string.link_nothing_yet))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            known.take(8).forEach { video ->
                PictureTape(
                    title = video.mediaTitle ?: video.detectedTitle,
                    note = listOfNotNull(
                        placeLabel(video.season ?: video.detectedSeason, video.episode ?: video.detectedEpisode),
                        stringResource(if (video.state == TrackedState.PENDING) R.string.tracking_waiting else R.string.tracking_seen),
                    ).joinToString(" · "),
                    picture = video.posterUrl,
                    strong = true,
                    onClick = { video.mediaId?.let(onOpenMedia) },
                )
            }
        }
        if (questions > 0) {
            BlockTitle(stringResource(R.string.tracking_review), note = formatNumber(questions))
            BlockButton(stringResource(R.string.tracking_choose), onOpenTracking)
        }
    }
    MainButton(onClick = viewModel::closeLink, modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)) { Text(stringResource(R.string.done)) }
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
private fun Quiet(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)

@Composable
private fun About(usesTmdb: Boolean) {
    Column(
        modifier = Modifier.padding(top = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AboutLine(stringResource(R.string.more_about_body))
        AboutLine(stringResource(R.string.more_attribution_body))
        if (usesTmdb) {
            // TMDB asks for its logo and this notice, unchanged and smaller than the app's own logo.
            Image(
                painter = painterResource(R.drawable.tmdb_logo),
                contentDescription = ProviderId.TMDB.displayName(),
                modifier = Modifier.padding(top = 12.dp),
            )
            AboutLine(stringResource(R.string.tmdb_notice), Modifier.padding(bottom = 12.dp))
        }
        AboutLine(stringResource(R.string.more_version, BuildConfig.VERSION_NAME))
    }
}

@Composable
private fun AboutLine(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier,
)
