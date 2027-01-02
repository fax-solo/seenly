package com.seenly.app

import android.app.Application
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.media3.common.Player
import android.content.Context
import androidx.core.app.LocaleManagerCompat
import coil3.ImageLoader
import com.seenly.app.ui.tapes.TapeBook
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.seenly.app.core.common.AppClock
import com.seenly.app.core.common.AppDispatchers
import com.seenly.app.core.common.DefaultAppDispatchers
import com.seenly.app.core.common.SystemAppClock
import com.seenly.app.core.database.SeenlyDatabase
import com.seenly.app.core.network.anilistRetrofit
import com.seenly.app.core.network.cinemetaRetrofit
import com.seenly.app.core.network.defaultOkHttpClient
import com.seenly.app.core.network.jikanRetrofit
import com.seenly.app.core.network.tmdbRetrofit
import com.seenly.app.core.network.tvmazeRetrofit
import com.seenly.app.core.preferences.DataStoreSettingsRepository
import com.seenly.app.data.backup.BackupRepositoryImpl
import com.seenly.app.data.cloud.CloudClient
import com.seenly.app.data.cloud.CloudLibrary
import com.seenly.app.data.cloud.CloudRepositoryImpl
import com.seenly.app.data.cloud.CloudSyncWorker
import com.seenly.app.data.cloud.worthRetrying
import com.seenly.app.data.remote.tmdb.TmdbApi
import com.seenly.app.data.remote.tmdb.TmdbProvider
import com.seenly.app.data.remote.tmdb.tmdbClient
import com.seenly.app.data.sync.PcSyncRepositoryImpl
import com.seenly.app.data.sync.PcSyncWorker
import com.seenly.app.data.remote.anilist.AniListApi
import com.seenly.app.data.remote.anilist.AniListProvider
import com.seenly.app.data.remote.cinemeta.CinemetaApi
import com.seenly.app.data.remote.cinemeta.CinemetaProvider
import com.seenly.app.data.remote.jikan.JikanApi
import com.seenly.app.data.remote.jikan.JikanProvider
import com.seenly.app.data.remote.ratings.MyAnimeListClient
import com.seenly.app.data.remote.ratings.RottenTomatoesClient
import com.seenly.app.data.remote.tvmaze.TvmazeApi
import com.seenly.app.data.remote.tvmaze.TvmazeProvider
import com.seenly.app.data.repository.CatalogRepositoryImpl
import com.seenly.app.data.repository.GoalsRepositoryImpl
import com.seenly.app.data.repository.LibraryRepositoryImpl
import com.seenly.app.data.repository.ListsRepositoryImpl
import com.seenly.app.data.repository.MetadataEnricher
import com.seenly.app.data.repository.StatisticsRepositoryImpl
import com.seenly.app.data.repository.WatchRepositoryImpl
import com.seenly.app.data.trakt.TraktImportRepositoryImpl
import com.seenly.app.data.update.UpdateChecker
import com.seenly.app.domain.repository.BackupRepository
import com.seenly.app.domain.repository.CatalogRepository
import com.seenly.app.domain.model.AppLanguage
import com.seenly.app.domain.repository.CloudRepository
import com.seenly.app.domain.repository.GoalsRepository
import com.seenly.app.domain.repository.LibraryRepository
import com.seenly.app.domain.repository.ListsRepository
import com.seenly.app.domain.repository.PcSyncRepository
import com.seenly.app.domain.repository.SettingsRepository
import com.seenly.app.domain.repository.StatisticsRepository
import com.seenly.app.domain.repository.TraktImportRepository
import com.seenly.app.domain.repository.WatchRepository
import com.seenly.app.data.tracking.TrackingRepositoryImpl
import com.seenly.app.domain.repository.TrackingRepository
import com.seenly.app.notifications.NotificationScheduler
import com.seenly.app.tracking.Incoming
import com.seenly.app.tracking.PlaybackMonitor
import com.seenly.app.tracking.ResumePoints
import com.seenly.app.tracking.phonePlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manual dependency container. One instance per process, owned by [SeenlyApp].
 * No service locator framework and no reflection-based injection.
 */
class AppContainer(
    private val application: Application,
    httpClient: () -> OkHttpClient = ::defaultOkHttpClient,
    /** Where accounts live. Empty: this build has no server, and accounts are not offered. */
    cloudUrl: String = BuildConfig.CLOUD_URL,
    /** Whether this build can follow other apps, which needs notification access. */
    val canTrack: Boolean = BuildConfig.TRACKING,
    /** Plays the files opened in Seenly. */
    val newPlayer: (Context) -> Player = ::phonePlayer,
) {

    val appContext: android.content.Context get() = application.applicationContext

    private val started = AtomicBoolean(false)

    val dispatchers: AppDispatchers = DefaultAppDispatchers()
    val clock: AppClock = SystemAppClock()

    val database: SeenlyDatabase by lazy { SeenlyDatabase.build(application) }

    val settingsRepository: SettingsRepository by lazy {
        DataStoreSettingsRepository(application, dispatchers)
    }

    private val okHttpClient by lazy(httpClient)

    /** Ratings scrapes must fail fast; they never run on an import's critical path. */
    private val ratingScrapeClient by lazy {
        okHttpClient.newBuilder()
            .callTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private val jikanProvider by lazy {
        JikanProvider(
            api = jikanRetrofit(okHttpClient).create(JikanApi::class.java),
            dispatchers = dispatchers,
        )
    }

    private val anilistProvider by lazy {
        AniListProvider(
            api = anilistRetrofit(okHttpClient).create(AniListApi::class.java),
            dispatchers = dispatchers,
            zoneProvider = { clock.zone() },
            // AniList never publishes episode titles; Jikan fills them in.
            episodeTitleSource = { malId -> jikanProvider.episodeTitles(malId) },
        )
    }

    /** The phone's own languages, with its country. The app's language may differ, and has no country. */
    private fun phoneLocales(): List<Locale> {
        val locales = LocaleManagerCompat.getSystemLocales(application)
        return (0 until locales.size()).mapNotNull { locales[it] }.ifEmpty { listOf(Locale.getDefault()) }
    }

    /** Only with an account: our server holds the key. */
    private val tmdbProvider by lazy {
        cloudUrl.takeIf { it.isNotEmpty() }?.let { server ->
            TmdbProvider(
                api = tmdbRetrofit(server, tmdbClient(okHttpClient) { account.token() }).create(TmdbApi::class.java),
                dispatchers = dispatchers,
                signedIn = { account.state.value.signedIn },
                language = {
                    settingsRepository.current().language.takeIf { it != AppLanguage.SYSTEM }?.tag ?: phoneLocales().first().language
                },
                country = { phoneLocales().map { it.country }.firstOrNull { it.isNotEmpty() }.orEmpty() },
            )
        }
    }

    private val cinemetaProvider by lazy {
        CinemetaProvider(
            api = cinemetaRetrofit(okHttpClient).create(CinemetaApi::class.java),
            dispatchers = dispatchers,
        )
    }

    private val tvmazeProvider by lazy {
        TvmazeProvider(
            api = tvmazeRetrofit(okHttpClient).create(TvmazeApi::class.java),
            dispatchers = dispatchers,
        )
    }

    private val metadataEnricher by lazy {
        MetadataEnricher(
            cinemeta = cinemetaProvider,
            jikan = jikanProvider,
            myAnimeList = MyAnimeListClient(ratingScrapeClient, dispatchers),
            rottenTomatoes = RottenTomatoesClient(ratingScrapeClient, dispatchers),
            clock = clock,
        )
    }

    val libraryRepository: LibraryRepository by lazy {
        LibraryRepositoryImpl(database, clock, dispatchers)
    }

    val watchRepository: WatchRepository by lazy {
        WatchRepositoryImpl(database, clock, dispatchers)
    }

    val listsRepository: ListsRepository by lazy {
        ListsRepositoryImpl(database, clock, dispatchers)
    }

    val goalsRepository: GoalsRepository by lazy {
        GoalsRepositoryImpl(database, clock, dispatchers)
    }

    val statisticsRepository: StatisticsRepository by lazy {
        StatisticsRepositoryImpl(database, clock, dispatchers)
    }

    val catalogRepository: CatalogRepository by lazy {
        CatalogRepositoryImpl(
            db = database,
            clock = clock,
            dispatchers = dispatchers,
            providers = listOfNotNull(anilistProvider, tmdbProvider, cinemetaProvider, jikanProvider, tvmazeProvider),
            enricher = metadataEnricher,
            backgroundScope = scope,
        )
    }

    val backupRepository: BackupRepository get() = backup

    val pcSyncRepository: PcSyncRepository by lazy {
        PcSyncRepositoryImpl(application, backup, watchRepository, clock, dispatchers)
    }

    val trackingRepository: TrackingRepository by lazy {
        TrackingRepositoryImpl(database, catalogRepository, watchRepository, clock, dispatchers)
    }

    val traktImportRepository: TraktImportRepository by lazy {
        TraktImportRepositoryImpl(
            context = application,
            db = database,
            catalog = catalogRepository,
            library = libraryRepository,
            watch = watchRepository,
            lists = listsRepository,
            clock = clock,
            dispatchers = dispatchers,
            scope = scope,
            isSignedIn = { cloudRepository.state.value.signedIn },
        )
    }

    val updateChecker: UpdateChecker by lazy {
        UpdateChecker(http = okHttpClient, dispatchers = dispatchers)
    }

    val cloudRepository: CloudRepository get() = account

    private val account by lazy {
        CloudRepositoryImpl(
            context = application,
            library = CloudLibrary(database, backup, clock),
            client = cloudUrl.takeIf { it.isNotEmpty() }?.let { CloudClient(it, okHttpClient) },
            catalog = catalogRepository,
            withoutDetails = database.cloudDao()::withoutDetails,
            clock = clock,
            dispatchers = dispatchers,
            takeIn = { trackingRepository.takeIn(it) },
            lookUp = { trackingRepository.retryPending(names = Int.MAX_VALUE) },
        )
    }

    /** What plays in other apps, brought in by [com.seenly.app.tracking.PlaybackListener]. */
    val playbackMonitor by lazy { PlaybackMonitor(application, scope) { trackingRepository } }

    val resumePoints by lazy { ResumePoints(application) }

    /** Handed over by another app, until the screen for it has opened. */
    val incoming = MutableStateFlow<Incoming?>(null)

    private val backup by lazy {
        BackupRepositoryImpl(
            context = application,
            db = database,
            clock = clock,
            dispatchers = dispatchers,
            appVersion = BuildConfig.VERSION_NAME,
        )
    }

    val imageLoader: ImageLoader by lazy {
        val cacheDir = application.cacheDir.resolve("image_cache").toOkioPath()
        ImageLoader.Builder(application)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
            }
            .diskCache(
                DiskCache.Builder()
                    .directory(cacheDir)
                    .maxSizeBytes(128L * 1024 * 1024)
                    .build(),
            )
            .crossfade(true)
            .build()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Which colour each title has. */
    val tapes: TapeBook by lazy { TapeBook(application, scope) }

    /** Called when the app comes to the front, so what was watched on the PC is there. */
    fun syncWithPc() {
        val state = pcSyncRepository.state.value
        if (!state.paired || clock.nowMillis() - (state.lastSyncAt ?: 0) < 60_000) return
        scope.launch { pcSyncRepository.sync() }
    }

    /** Called when the app comes to the front, so what was watched on another phone is there. */
    fun syncWithAccount() {
        val state = cloudRepository.state.value
        if (!state.signedIn || clock.nowMillis() - (state.lastSavedAt ?: 0) < 60_000) return
        scope.launch { cloudRepository.sync() }
    }

    /** Called when the app is left: Android finishes the saving, also later when offline. */
    fun saveToAccountLater() {
        if (cloudRepository.state.value.signedIn) CloudSyncWorker.enqueue(application)
    }

    /** Called when the app comes to the front: looks up what was watched without a connection. */
    fun catchUpTracking() {
        playbackMonitor.refreshAccess()
        scope.launch { runCatching { trackingRepository.retryPending() } }
        scope.launch { runCatching { traktImportRepository.carryOn() } }
    }

    /**
     * Starts long-lived observers exactly once. Kept deliberately small: channel
     * localization, built-in lists, completion notifications and cache housekeeping.
     */
    @OptIn(FlowPreview::class)
    fun start() {
        if (!started.compareAndSet(false, true)) return

        NotificationScheduler.createChannels(application)
        NotificationScheduler.scheduleMetadataRefresh(application)

        scope.launch {
            runCatching { listsRepository.ensureBuiltinLists() }
        }

        scope.launch {
            settingsRepository.settings.collect { settings ->
                NotificationScheduler.createChannels(application, settings.language)
            }
        }

        // Background checks run only while a PC is paired.
        scope.launch {
            pcSyncRepository.state.map { it.paired }.distinctUntilChanged().collect { paired ->
                runCatching { PcSyncWorker.schedule(application, paired) }
            }
        }

        // Saves a little after the last change, so ticking ten episodes is one upload.
        scope.launch {
            cloudRepository.state.map { it.signedIn }.distinctUntilChanged().collectLatest { signedIn ->
                if (!signedIn) return@collectLatest
                database.invalidationTracker
                    .createFlow("media", "progress", "watch_event", "media_list", "list_item", "goal", "title_alias", emitInitialState = false)
                    .debounce(10_000)
                    .collect {
                        // Without a connection Android saves it once there is one, also while the app stays open.
                        if (cloudRepository.sync().worthRetrying()) saveToAccountLater()
                    }
            }
        }

        // Immediate local notification whenever a title is finished.
        scope.launch {
            watchRepository.completions.collect { notice ->
                val settings = runCatching { settingsRepository.current() }.getOrNull() ?: return@collect
                if (settings.notifications.seriesCompletion) {
                    runCatching {
                        NotificationScheduler.postSeriesCompleted(
                            context = application,
                            title = notice.title,
                            language = settings.language,
                        )
                    }
                }
            }
        }

        scope.launch {
            val cutoff = clock.nowMillis() - 7L * 24 * 60 * 60 * 1000
            runCatching { database.mediaDao().deleteCacheOlderThan(cutoff) }
            runCatching { trackingRepository.removeOld() }
        }

        scope.launch {
            runCatching {
                val current = settingsRepository.current()
                NotificationScheduler.schedule(application, current.notifications)
            }
        }
    }
}
