package com.seenly.app.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.domain.model.AppLanguage
import com.seenly.app.domain.model.HomeSectionKey
import com.seenly.app.domain.model.LibrarySort
import com.seenly.app.domain.model.ThemeMode
import com.seenly.app.notifications.NotificationScheduler
import com.seenly.app.ui.appLocale
import com.seenly.app.ui.components.BlockTitle
import com.seenly.app.ui.components.ChoicePill
import com.seenly.app.ui.components.ChoiceRow
import com.seenly.app.ui.components.PageHeader
import com.seenly.app.ui.components.QuietButton
import com.seenly.app.ui.components.SwitchRow
import com.seenly.app.ui.seenlyViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenBackup: () -> Unit,
    viewModel: SettingsViewModel = seenlyViewModel { SettingsViewModel(container) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings = state.settings
    val context = LocalContext.current
    var showSortDialog by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(settings.notifications) {
        if (state.loaded) {
            NotificationScheduler.schedule(context, settings.notifications)
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(
            title = stringResource(R.string.settings_title),
            subtitle = stringResource(R.string.settings_subtitle),
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            item {
                SettingsCard(title = stringResource(R.string.settings_appearance)) {
                    Text(
                        text = stringResource(R.string.settings_theme),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    FlowRow(
                        modifier = Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            ChoicePill(
                                label = themeLabel(mode),
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.setTheme(mode) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_language),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    FlowRow(
                        modifier = Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppLanguage.entries.forEach { language ->
                            ChoicePill(
                                label = languageLabel(language),
                                selected = settings.language == language,
                                onClick = { viewModel.setLanguage(language) },
                            )
                        }
                    }
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.settings_library)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_default_sort),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = sortLabel(settings.defaultLibrarySort),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        QuietButton(onClick = { showSortDialog = true }) {
                            Text(stringResource(R.string.change))
                        }
                    }
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.settings_notifications)) {
                    Text(
                        text = stringResource(R.string.settings_notifications_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SwitchRow(
                        label = stringResource(R.string.settings_notify_upcoming),
                        checked = settings.notifications.upcomingEpisodes,
                        onChange = { checked ->
                            viewModel.setNotifications(
                                settings.notifications.copy(upcomingEpisodes = checked),
                            )
                            if (checked) requestNotificationPermissionIfNeeded()
                        },
                    )
                    SwitchRow(
                        label = stringResource(R.string.settings_notify_progress),
                        checked = settings.notifications.progressReminders,
                        onChange = { checked ->
                            viewModel.setNotifications(
                                settings.notifications.copy(progressReminders = checked),
                            )
                            if (checked) requestNotificationPermissionIfNeeded()
                        },
                    )
                    SwitchRow(
                        label = stringResource(R.string.settings_notify_weekly),
                        checked = settings.notifications.weeklySummary,
                        onChange = { checked ->
                            viewModel.setNotifications(
                                settings.notifications.copy(weeklySummary = checked),
                            )
                            if (checked) requestNotificationPermissionIfNeeded()
                        },
                    )
                    SwitchRow(
                        label = stringResource(R.string.settings_notify_completion),
                        checked = settings.notifications.seriesCompletion,
                        onChange = { checked ->
                            viewModel.setNotifications(
                                settings.notifications.copy(seriesCompletion = checked),
                            )
                            if (checked) requestNotificationPermissionIfNeeded()
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            R.string.settings_reminder_hour,
                            formatHour(settings.notifications.reminderHour),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Slider(
                        value = settings.notifications.reminderHour.toFloat(),
                        onValueChange = { value ->
                            viewModel.setNotifications(
                                settings.notifications.copy(reminderHour = value.roundToInt().coerceIn(0, 23)),
                            )
                        },
                        valueRange = 0f..23f,
                        steps = 22,
                    )
                    Text(
                        text = pluralStringResource(
                            R.plurals.settings_stale_days,
                            settings.notifications.staleAfterDays,
                            settings.notifications.staleAfterDays,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Slider(
                        value = settings.notifications.staleAfterDays.toFloat(),
                        onValueChange = { value ->
                            viewModel.setNotifications(
                                settings.notifications.copy(
                                    staleAfterDays = value.roundToInt().coerceIn(3, 30),
                                ),
                            )
                        },
                        valueRange = 3f..30f,
                        steps = 26,
                    )
                    Text(
                        text = stringResource(R.string.settings_notification_permission_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.settings_home_sections)) {
                    HomeSectionKey.onHome.forEach { section ->
                        SwitchRow(
                            label = homeSectionLabel(section),
                            checked = section in settings.homeSections,
                            onChange = { enabled -> viewModel.setHomeSection(section, enabled) },
                        )
                    }
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.settings_privacy)) {
                    Text(
                        text = stringResource(R.string.settings_privacy_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    QuietButton(onClick = onOpenBackup) {
                        Text(stringResource(R.string.settings_open_backup))
                    }
                }
            }

            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_version, state.versionName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.settings_attribution),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showSortDialog) {
        AlertDialog(
            onDismissRequest = { showSortDialog = false },
            title = { Text(stringResource(R.string.settings_default_sort)) },
            text = {
                Column {
                    LibrarySort.entries.forEach { sort ->
                        ChoiceRow(
                            label = sortLabel(sort),
                            selected = settings.defaultLibrarySort == sort,
                            onSelect = {
                                viewModel.setDefaultSort(sort)
                                showSortDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSortDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) {
        BlockTitle(title)
        content()
    }
}

@Composable
private fun themeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    },
)

@Composable
private fun languageLabel(language: AppLanguage): String = stringResource(
    when (language) {
        AppLanguage.SYSTEM -> R.string.language_system
        AppLanguage.ENGLISH -> R.string.language_english
        AppLanguage.ARABIC -> R.string.language_arabic
    },
)

@Composable
private fun sortLabel(sort: LibrarySort): String = stringResource(
    when (sort) {
        LibrarySort.RECENTLY_ADDED -> R.string.sort_recently_added
        LibrarySort.RECENTLY_WATCHED -> R.string.sort_recently_watched
        LibrarySort.TITLE_ASC -> R.string.sort_title_asc
        LibrarySort.TITLE_DESC -> R.string.sort_title_desc
        LibrarySort.RATING_DESC -> R.string.sort_rating_desc
        LibrarySort.RELEASE_DATE_DESC -> R.string.sort_release_desc
    },
)

@Composable
private fun homeSectionLabel(section: HomeSectionKey): String = stringResource(
    when (section) {
        HomeSectionKey.CONTINUE_WATCHING -> R.string.home_continue_watching
        HomeSectionKey.UPCOMING_EPISODES -> R.string.home_next_days
        HomeSectionKey.RECENTLY_WATCHED -> R.string.home_recently_watched
        HomeSectionKey.WATCHLIST -> R.string.home_watchlist
        HomeSectionKey.RECOMMENDATIONS -> R.string.home_recommendations
        HomeSectionKey.QUICK_STATS -> R.string.home_quick_stats
        HomeSectionKey.ACTIVITY_CALENDAR -> R.string.home_activity_calendar
    },
)

@Composable
private fun formatHour(hour: Int): String = String.format(appLocale(), "%02d:%02d", hour, 0)
