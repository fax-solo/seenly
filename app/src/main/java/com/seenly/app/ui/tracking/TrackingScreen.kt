package com.seenly.app.ui.tracking

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.model.IgnoredTitle
import com.seenly.app.domain.model.TitleChoice
import com.seenly.app.domain.model.TrackedState
import com.seenly.app.domain.model.TrackedVideo
import com.seenly.app.tracking.Incoming
import com.seenly.app.tracking.PlaybackListener
import com.seenly.app.tracking.TrackingStatus
import com.seenly.app.ui.appErrorText
import com.seenly.app.ui.components.BlockButton
import com.seenly.app.ui.components.ErrorBanner
import com.seenly.app.ui.components.MainButton
import com.seenly.app.ui.components.PageHeader
import com.seenly.app.ui.components.PosterImage
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.SectionHeader
import com.seenly.app.ui.components.mediaTypeLabel
import com.seenly.app.ui.components.placeLabel
import com.seenly.app.ui.formatAgo
import com.seenly.app.ui.seenlyViewModel
import com.seenly.app.ui.tapes.filled
import com.seenly.app.ui.tapes.tapeColors
import com.seenly.app.ui.theme.Ink

@Composable
fun TrackingScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenVideo: (Uri) -> Unit,
    onOpenMedia: (Long) -> Unit,
    onOpenAccount: () -> Unit,
    viewModel: TrackingViewModel = seenlyViewModel { TrackingViewModel(container) },
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val videos by viewModel.videos.collectAsStateWithLifecycle()
    val ignored by viewModel.ignored.collectAsStateWithLifecycle()
    val account by container.cloudRepository.state.collectAsStateWithLifecycle()
    val question by viewModel.question.collectAsStateWithLifecycle()
    val incoming by container.incoming.collectAsStateWithLifecycle()
    LaunchedEffect(incoming) {
        (incoming as? Incoming.Page)?.let {
            container.incoming.value = null
            viewModel.ask(it.page)
        }
    }
    val chooseFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onOpenVideo) }

    // Access is given in Android's settings, so look again on the way back.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshAccess()
        onPauseOrDispose { }
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(title = stringResource(R.string.tracking_title), onBack = onBack)
        Content(
            canTrack = container.canTrack,
            status = status,
            videos = videos,
            ignored = ignored,
            viewModel = viewModel,
            onChooseFile = { chooseFile.launch(arrayOf("video/*")) },
            onOpenMedia = onOpenMedia,
            onLinkBrowser = onOpenAccount.takeIf { account.available },
        )
    }
    question?.let { ChoiceSheet(it, viewModel) }
}

@Composable
private fun Content(
    canTrack: Boolean,
    status: TrackingStatus,
    videos: List<TrackedVideo>?,
    ignored: List<IgnoredTitle>,
    viewModel: TrackingViewModel,
    onChooseFile: () -> Unit,
    onOpenMedia: (Long) -> Unit,
    onLinkBrowser: (() -> Unit)?,
) {
    val review = videos.orEmpty().filter { it.state == TrackedState.REVIEW }
    val recent = videos.orEmpty().filter { it.state != TrackedState.REVIEW }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "play") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Quieter(R.string.player_intro)
                MainButton(onClick = onChooseFile, modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Text(stringResource(R.string.player_choose), Modifier.padding(start = 8.dp))
                }
                Quieter(R.string.share_intro)
                if (onLinkBrowser != null) {
                    Quieter(R.string.link_intro)
                    BlockButton(stringResource(R.string.link_browser), onLinkBrowser)
                }
            }
        }
        if (canTrack) {
            item(key = "intro") {
                SectionHeader(stringResource(R.string.tracking_other_apps), Modifier.padding(top = 12.dp))
                Text(
                    text = stringResource(R.string.tracking_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            item(key = "access") {
                if (status.allowed) OnOff(status, viewModel::setOn) else AskForAccess()
            }
        }
        status.nowPlaying?.let { now ->
            item(key = "now") {
                SectionHeader(stringResource(R.string.tracking_now), Modifier.padding(top = 12.dp))
                val app = appName(now.app)
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(now.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Quiet(stringResource(R.string.tracking_in_app, app))
                    TextButton(onClick = { viewModel.ignoreApp(now.app) }, contentPadding = PaddingValues(0.dp)) {
                        Text(stringResource(R.string.tracking_ignore_app, app))
                    }
                }
            }
        }
        if (review.isNotEmpty()) {
            item(key = "review") { SectionHeader(stringResource(R.string.tracking_review), Modifier.padding(top = 12.dp)) }
            items(review, key = { it.id }) { video ->
                QuestionCard(video, onChoose = { viewModel.ask(video) }, onIgnore = { viewModel.ignore(video) })
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent") { SectionHeader(stringResource(R.string.tracking_recent), Modifier.padding(top = 12.dp)) }
            items(recent, key = { it.id }) { video ->
                RecentRow(video, onOpen = { video.mediaId?.let(onOpenMedia) }, onCorrect = { viewModel.ask(video) })
            }
        } else if ((status.allowed || !canTrack) && videos != null && review.isEmpty()) {
            item(key = "empty") {
                Quiet(stringResource(R.string.tracking_empty), Modifier.padding(horizontal = 16.dp, vertical = 16.dp))
            }
        }
        if (ignored.isNotEmpty() || status.ignoredApps.isNotEmpty()) {
            item(key = "ignored") { SectionHeader(stringResource(R.string.tracking_ignored), Modifier.padding(top = 12.dp)) }
            items(status.ignoredApps.sorted(), key = { "app_$it" }) { app ->
                LeftOutRow(appName(app)) { viewModel.noticeApp(app) }
            }
            items(ignored, key = { "title_${it.name}" }) { title ->
                LeftOutRow(title.shown) { viewModel.noticeTitle(title.name) }
            }
        }
    }
}

@Composable
private fun AskForAccess() {
    val context = LocalContext.current
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.tracking_privacy), style = MaterialTheme.typography.bodyMedium)
        MainButton(onClick = { context.openAccessSettings() }, modifier = Modifier.heightIn(min = 52.dp)) {
            Text(stringResource(R.string.tracking_allow))
        }
        // Android 13 and later hold this back for apps that did not come from a store.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Quiet(stringResource(R.string.tracking_restricted))
            TextButton(onClick = { context.openAppInfo() }, contentPadding = PaddingValues(0.dp)) {
                Text(stringResource(R.string.tracking_app_info))
            }
        }
    }
}

private fun Context.openAccessSettings() {
    val all = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return startActivity(all)
    val own = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
        ComponentName(this, PlaybackListener::class.java).flattenToString(),
    )
    try {
        startActivity(own)
    } catch (_: ActivityNotFoundException) {
        startActivity(all)
    }
}

private fun Context.openAppInfo() =
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

@Composable
private fun OnOff(status: TrackingStatus, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = !status.paused, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.tracking_on), style = MaterialTheme.typography.titleMedium)
            Quiet(stringResource(R.string.tracking_on_note))
        }
        Switch(checked = !status.paused, onCheckedChange = null)
    }
}

/** Seen, but Seenly could not tell what it was. */
@Composable
private fun QuestionCard(video: TrackedVideo, onChoose: () -> Unit, onIgnore: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)
        .border(2.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium).padding(14.dp),
) {
    Text(video.detectedTitle, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Quiet(listOfNotNull(placeLabel(video.detectedSeason, video.detectedEpisode), whereAndWhen(video)).joinToString(" · "))
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MainButton(onClick = onChoose, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.tracking_choose), textAlign = TextAlign.Center) }
        QuietButton(onClick = onIgnore, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.tracking_ignore), textAlign = TextAlign.Center) }
    }
}

/** What was noticed, as a tape filled as far as it was watched. */
@Composable
private fun RecentRow(video: TrackedVideo, onOpen: () -> Unit, onCorrect: () -> Unit) {
    val name = video.mediaTitle ?: video.detectedTitle
    val colors = tapeColors(name)
    val seen = if (video.finished) 1f else video.seen.toFloat()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(colors.pale)
            .filled({ seen }, colors.strong)
            .clickable(enabled = video.mediaId != null, onClick = onOpen)
            .heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterImage(url = video.posterUrl, contentDescription = null, modifier = Modifier.size(width = 48.dp, height = 64.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val progress = when {
                video.state == TrackedState.PENDING -> stringResource(R.string.tracking_waiting)
                video.finished -> stringResource(R.string.tracking_seen)
                else -> stringResource(R.string.tracking_percent, (video.seen * 100).toInt())
            }
            val place = placeLabel(video.season ?: video.detectedSeason, video.episode ?: video.detectedEpisode)
            Text(listOfNotNull(place, progress, whereAndWhen(video)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = Ink)
        }
        IconButton(onClick = onCorrect) {
            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.tracking_correct), tint = Ink)
        }
    }
}

@Composable
private fun LeftOutRow(name: String, onNotice: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(onClick = onNotice) { Text(stringResource(R.string.tracking_notice_again)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceSheet(question: Question, viewModel: TrackingViewModel) {
    ModalBottomSheet(
        onDismissRequest = viewModel::close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "fields") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val shared = question.page != null
                    Text(
                        stringResource(if (shared) R.string.share_label else R.string.tracking_choose),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (shared) Quiet(stringResource(R.string.share_choose))
                    // The name was wrong, so it starts selected and the first letter replaces it.
                    var name by remember { mutableStateOf(TextFieldValue(question.query, TextRange(0, question.query.length))) }
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            if (it.text != name.text) viewModel.setQuery(it.text)
                            name = it
                        },
                        label = { Text(stringResource(R.string.tracking_search)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField(R.string.tracking_season, question.season, viewModel::setSeason, Modifier.weight(1f))
                        NumberField(R.string.tracking_episode, question.episode, viewModel::setEpisode, Modifier.weight(1f))
                    }
                    if (!shared) TextButton(
                        onClick = viewModel::notATitle,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.tracking_not_title)) }
                }
            }
            item(key = "state") {
                if (question.searching || question.saving) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
                }
                appErrorText(question.error)?.let { ErrorBanner(message = it) }
                if (!question.searching && question.rows.isEmpty() && question.error == null) {
                    Quiet(stringResource(R.string.tracking_no_results), Modifier.padding(horizontal = 16.dp, vertical = 16.dp))
                }
            }
            items(question.rows, key = { it.choice.toString() }) { row -> ChoiceItem(row, !question.saving) { viewModel.choose(row) } }
        }
    }
}

@Composable
private fun NumberField(label: Int, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
private fun ChoiceItem(row: ChoiceRow, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PosterImage(
            url = row.posterUrl,
            contentDescription = null,
            modifier = Modifier.size(width = 44.dp, height = 62.dp).clip(MaterialTheme.shapes.small),
        )
        Column {
            Text(row.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val own = if (row.choice is TitleChoice.InLibrary) stringResource(R.string.tracking_in_library) else null
            Quiet(listOfNotNull(mediaTypeLabel(row.type), row.year?.toString(), own).joinToString(" · "))
        }
    }
}

@Composable
private fun Quieter(text: Int) = Text(
    text = stringResource(text),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Quiet(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier,
)

@Composable
private fun whereAndWhen(video: TrackedVideo): String {
    val now = System.currentTimeMillis()
    val app = when (video.app) {
        "" -> stringResource(R.string.share_source)
        TrackedVideo.LINKED_BROWSER -> stringResource(R.string.link_source)
        else -> appName(video.app)
    }
    if (now - video.lastAt < 60_000) return app
    return "$app · ${formatAgo(video.lastAt, now)}"
}

@Composable
private fun appName(app: String): String {
    val packages = LocalContext.current.packageManager
    return remember(app) {
        runCatching { packages.getApplicationLabel(packages.getApplicationInfo(app, 0)).toString() }.getOrNull()
            ?: knownApps[app]
            ?: app
    }
}

/** Android hides most installed apps from Seenly; these are the usual ones with video. */
private val knownApps = mapOf(
    "com.netflix.mediaclient" to "Netflix",
    "com.amazon.avod.thirdpartyclient" to "Prime Video",
    "com.disney.disneyplus" to "Disney+",
    "com.crunchyroll.crunchyroid" to "Crunchyroll",
    "org.mozilla.firefox" to "Firefox",
    "com.android.chrome" to "Chrome",
    "org.videolan.vlc" to "VLC",
    "com.mxtech.videoplayer.ad" to "MX Player",
    "net.mbc.shahid" to "Shahid",
)
