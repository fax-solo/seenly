package com.seenly.app.data.trakt

import android.content.Context
import android.net.Uri
import com.seenly.app.core.common.AppClock
import com.seenly.app.core.common.AppDispatchers
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.core.common.getOrNull
import com.seenly.app.core.database.SeenlyDatabase
import com.seenly.app.domain.model.MediaCategory
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.PastWatch
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.SmartList
import com.seenly.app.domain.model.TraktChoice
import com.seenly.app.domain.model.TraktImportState
import com.seenly.app.domain.model.TraktNotFound
import com.seenly.app.domain.model.TraktResult
import com.seenly.app.domain.model.TraktStep
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.domain.repository.CatalogRepository
import com.seenly.app.domain.repository.LibraryRepository
import com.seenly.app.domain.repository.ListsRepository
import com.seenly.app.domain.repository.TraktImportRepository
import com.seenly.app.domain.repository.WatchRepository
import com.seenly.app.domain.tracking.TitleParser
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Imports a Trakt Raw Export ZIP on the phone. Everything is matched by IMDb/TMDB ID (never by
 * name alone), existing Seenly data always wins, and [undo] removes only what this import added.
 */
class TraktImportRepositoryImpl(
    private val context: Context,
    private val db: SeenlyDatabase,
    private val catalog: CatalogRepository,
    private val library: LibraryRepository,
    private val watch: WatchRepository,
    private val lists: ListsRepository,
    private val clock: AppClock,
    private val dispatchers: AppDispatchers,
    private val scope: CoroutineScope,
    private val isSignedIn: () -> Boolean,
    private val scheduleWork: () -> Unit = { TraktImportWorker.enqueue(context) },
    private val cancelWork: () -> Unit = { TraktImportWorker.cancel(context) },
) : TraktImportRepository {

    private val store = TraktStore(context.filesDir.resolve("trakt_import.json"))
    private val mutex = Mutex()
    private val mediaDao = db.mediaDao()
    private val seasonDao = db.seasonDao()
    private val episodeDao = db.episodeDao()
    private val progressDao = db.progressDao()
    private val watchEventDao = db.watchEventDao()
    private val listDao = db.listDao()

    private var saved: SavedTraktImport = loadInitial()
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(saved.toUiState())
    override val state: StateFlow<TraktImportState> = _state.asStateFlow()

    private fun loadInitial(): SavedTraktImport {
        val loaded = store.load() ?: return SavedTraktImport()
        return when (loaded.step) {
            TraktStep.READING, TraktStep.UNDOING -> SavedTraktImport()
            TraktStep.RUNNING -> loaded.copy(step = TraktStep.WAITING)
            else -> loaded
        }
    }

    override suspend fun open(uri: Uri): Outcome<Unit> = withContext(dispatchers.io) {
        activeJob?.cancel()
        cancelWork()
        mutex.withLock {
            emit(saved.copy(step = TraktStep.READING), persist = false)
            val result = try {
                val stream = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("cannot_open")
                stream.use(TraktZip::read)
            } catch (_: TraktZip.TooLarge) {
                emit(SavedTraktImport(), persist = false)
                return@withLock Outcome.Failure(AppError.Data("backup_too_large"))
            } catch (_: TraktZip.NotFromTrakt) {
                emit(SavedTraktImport(), persist = false)
                return@withLock Outcome.Failure(AppError.Data("invalid_backup"))
            } catch (_: IOException) {
                emit(SavedTraktImport(), persist = false)
                return@withLock Outcome.Failure(AppError.Data("cannot_open"))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                emit(SavedTraktImport(), persist = false)
                return@withLock Outcome.Failure(AppError.Data("invalid_backup"))
            }

            val next = SavedTraktImport(
                step = TraktStep.READY,
                export = result,
                choice = saved.choice,
            )
            emit(next, persist = true)
            Outcome.Success(Unit)
        }
    }

    override suspend fun start(choice: TraktChoice) {
        mutex.withLock {
            if (saved.step == TraktStep.NOTHING || saved.step == TraktStep.READING || saved.step == TraktStep.UNDOING) return
            emit(saved.copy(step = TraktStep.RUNNING, choice = choice), persist = true)
            launchImportLocked()
        }
    }

    override suspend fun stop() {
        activeJob?.cancel()
        activeJob = null
        cancelWork()
        mutex.withLock {
            if (saved.step == TraktStep.RUNNING || saved.step == TraktStep.WAITING) {
                val nextStep = if (remainingTitles(saved).isEmpty() && saved.undo.appliedLists) TraktStep.DONE else TraktStep.READY
                emit(saved.copy(step = nextStep), persist = true)
            }
        }
    }

    override suspend fun carryOn(): Boolean {
        val shouldRun = mutex.withLock {
            saved.step == TraktStep.WAITING || saved.step == TraktStep.RUNNING
        }
        if (!shouldRun) return true
        return withContext(dispatchers.io) { runImport() }
    }

    override suspend fun lookAgain() {
        mutex.withLock {
            if (saved.notFound.isEmpty()) return
            val retryKeys = saved.notFound.mapTo(mutableSetOf()) { it.key }
            emit(
                saved.copy(
                    step = TraktStep.RUNNING,
                    processedKeys = saved.processedKeys - retryKeys,
                    notFound = emptyList(),
                ),
                persist = true,
            )
            launchImportLocked()
        }
    }

    override suspend fun pick(key: String, provider: ProviderId, externalId: String): Outcome<Unit> =
        withContext(dispatchers.io) {
            mutex.withLock {
                val title = saved.export.titles.firstOrNull { it.key == key }
                    ?: return@withLock Outcome.Failure(AppError.Invalid("title_not_found"))
                val resolution = importByProviderId(provider, externalId, title.series)
                when (resolution) {
                    is ResolveResult.Resolved -> {
                        applyTitle(title, resolution.mediaId, resolution.added)
                        val updatedNotFound = saved.notFound.filterNot { it.key == key }
                        val next = saved.copy(
                            processedKeys = saved.processedKeys + key,
                            resolvedIds = saved.resolvedIds + (key to resolution.mediaId),
                            notFound = updatedNotFound,
                        )
                        emit(next, persist = true)
                        if (saved.undo.appliedLists) applyListsForTitle(key, resolution.mediaId)
                        Outcome.Success(Unit)
                    }
                    is ResolveResult.Wait -> Outcome.Failure(resolution.error)
                    is ResolveResult.Missing -> Outcome.Failure(AppError.Invalid("title_not_found"))
                }
            }
        }

    override suspend fun undo() {
        activeJob?.cancel()
        activeJob = null
        cancelWork()
        withContext(dispatchers.io) {
            mutex.withLock {
                if (saved.step == TraktStep.NOTHING) return@withLock
                emit(saved.copy(step = TraktStep.UNDOING), persist = false)
                val ledger = saved.undo
                for (entry in ledger.entries.asReversed()) {
                    undoEntry(entry)
                }
                for (listId in ledger.createdListIds) {
                    if (listDao.orderedMediaIds(listId).isEmpty()) {
                        lists.deleteList(listId)
                    }
                }
                store.clear()
                emit(SavedTraktImport(), persist = false)
            }
        }
    }

    private fun launchImportLocked() {
        activeJob?.cancel()
        activeJob = scope.launch(dispatchers.io) {
            val finished = runImport()
            if (!finished) scheduleWork()
        }
    }

    /** Processes remaining titles; returns true if done/stopped, false if paused waiting for network. */
    private suspend fun runImport(): Boolean {
        while (true) {
            val nextTitle = mutex.withLock {
                if (saved.step != TraktStep.RUNNING && saved.step != TraktStep.WAITING) return true
                if (saved.step != TraktStep.RUNNING) emit(saved.copy(step = TraktStep.RUNNING), persist = false)
                remainingTitles(saved).firstOrNull()
            }
            if (nextTitle == null) {
                mutex.withLock {
                    if (!saved.undo.appliedLists) applyAllLists()
                    emit(saved.copy(step = TraktStep.DONE), persist = true)
                }
                return true
            }

            _state.value = saved.toUiState(current = nextTitle.title)
            when (val resolution = resolveTitle(nextTitle)) {
                is ResolveResult.Resolved -> mutex.withLock {
                    if (saved.step != TraktStep.RUNNING) return true
                    applyTitle(nextTitle, resolution.mediaId, resolution.added)
                    emit(
                        saved.copy(
                            processedKeys = saved.processedKeys + nextTitle.key,
                            resolvedIds = saved.resolvedIds + (nextTitle.key to resolution.mediaId),
                        ),
                        persist = true,
                    )
                }
                is ResolveResult.Missing -> mutex.withLock {
                    if (saved.step != TraktStep.RUNNING) return true
                    val missing = SavedNotFound(
                        key = nextTitle.key,
                        title = nextTitle.title,
                        year = nextTitle.year,
                        series = nextTitle.series,
                        viewings = nextTitle.plays.size,
                        needsAccount = resolution.needsAccount,
                    )
                    emit(
                        saved.copy(
                            processedKeys = saved.processedKeys + nextTitle.key,
                            notFound = saved.notFound + missing,
                        ),
                        persist = true,
                    )
                }
                is ResolveResult.Wait -> {
                    mutex.withLock {
                        if (saved.step == TraktStep.RUNNING) {
                            emit(saved.copy(step = TraktStep.WAITING), persist = true)
                        }
                    }
                    return false
                }
            }
        }
    }

    private sealed interface ResolveResult {
        data class Resolved(val mediaId: Long, val added: Boolean) : ResolveResult
        data class Missing(val needsAccount: Boolean = false) : ResolveResult
        data class Wait(val error: AppError) : ResolveResult
    }

    private suspend fun resolveTitle(item: TraktTitle): ResolveResult {
        findLocalMatch(item)?.let { return ResolveResult.Resolved(it, added = false) }

        var needsAccount = false
        if (item.imdb != null) {
            val cinemetaId = "${if (item.series) "series" else "movie"}/${item.imdb}"
            when (val res = importByProviderId(ProviderId.CINEMETA, cinemetaId, item.series)) {
                is ResolveResult.Resolved -> {
                    maybeLinkAnime(res.mediaId, item)
                    return res
                }
                is ResolveResult.Wait -> return res
                is ResolveResult.Missing -> Unit
            }
        }

        if (item.tmdb != null) {
            val tmdbId = "${if (item.series) "tv" else "movie"}/${item.tmdb}"
            when (val res = importByProviderId(ProviderId.TMDB, tmdbId, item.series)) {
                is ResolveResult.Resolved -> {
                    maybeLinkAnime(res.mediaId, item)
                    return res
                }
                is ResolveResult.Wait -> return res
                is ResolveResult.Missing -> needsAccount = res.needsAccount
            }
        }

        return ResolveResult.Missing(needsAccount = needsAccount && !isSignedIn())
    }

    private suspend fun findLocalMatch(item: TraktTitle): Long? {
        if (item.imdb != null) {
            val cinemetaId = "${if (item.series) "series" else "movie"}/${item.imdb}"
            mediaDao.findProviderId(ProviderId.CINEMETA.name, cinemetaId)?.let { return it.mediaId }
            mediaDao.getAll().firstOrNull {
                it.imdbId == item.imdb && MediaType.fromStorage(it.type)?.isSeries == item.series
            }?.let { return it.id }
        }
        if (item.tmdb != null) {
            val tmdbId = "${if (item.series) "tv" else "movie"}/${item.tmdb}"
            mediaDao.findProviderId(ProviderId.TMDB.name, tmdbId)?.let { return it.mediaId }
        }
        return null
    }

    private suspend fun importByProviderId(provider: ProviderId, externalId: String, series: Boolean): ResolveResult {
        mediaDao.findProviderId(provider.name, externalId)?.let {
            return ResolveResult.Resolved(it.mediaId, added = false)
        }
        val details = when (val outcome = catalog.details(provider, externalId)) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> return classifyFailure(outcome.error)
        }
        val existing = catalog.findPotentialLocalMatch(details.media)
        return when (val imported = catalog.importTitle(provider, externalId, existing)) {
            is Outcome.Success -> ResolveResult.Resolved(imported.value, added = existing == null)
            is Outcome.Failure -> classifyFailure(imported.error)
        }
    }

    /** If a title is Japanese animation, attach its AniList identity so anime season/type matching works. */
    private suspend fun maybeLinkAnime(mediaId: Long, item: TraktTitle) {
        val media = mediaDao.getById(mediaId) ?: return
        val genres = mediaDao.genresForMedia(mediaId)
        val isAnimation = genres.any { it.equals("Animation", ignoreCase = true) }
        val isAnime = MediaType.fromStorage(media.type)?.category == MediaCategory.ANIME ||
            (isAnimation && media.tags.any { it.equals("Japan", ignoreCase = true) || it.equals("JP", ignoreCase = true) })
        if (!isAnime) return
        val alreadyLinked = mediaDao.providerIdsFor(mediaId).any { it.provider == ProviderId.ANILIST.name }
        if (alreadyLinked) return

        val results = catalog.search(media.title, ProviderId.ANILIST, null).getOrNull()?.items.orEmpty()
        val match = pickAniListMatch(results, media.title, item.year, item.series) ?: return
        catalog.importTitle(ProviderId.ANILIST, match.externalId, linkToMediaId = mediaId)
    }

    private fun pickAniListMatch(
        candidates: List<ProviderMedia>,
        title: String,
        year: Int?,
        series: Boolean,
    ): ProviderMedia? {
        val norm = TitleParser.normalize(title)
        return candidates
            .filter { it.type.isSeries == series }
            .firstOrNull { candidate ->
                val sameTitle = (listOf(candidate.title, candidate.originalTitle) + candidate.alternateTitles)
                    .filterNotNull()
                    .any { TitleParser.normalize(it) == norm }
                val sameYear = year == null || candidate.releaseDate?.year == null || candidate.releaseDate.year == year
                sameTitle && sameYear
            }
    }

    private fun classifyFailure(error: AppError): ResolveResult = when (error) {
        is AppError.Offline, is AppError.Unavailable, is AppError.RateLimited -> ResolveResult.Wait(error)
        is AppError.Auth -> ResolveResult.Missing(needsAccount = true)
        else -> ResolveResult.Missing(needsAccount = false)
    }

    private suspend fun applyTitle(item: TraktTitle, mediaId: Long, addedMedia: Boolean) {
        val choice = saved.choice
        val media = mediaDao.getById(mediaId) ?: return
        val progress = progressDao.get(mediaId)
        val existingEntry = saved.undo.entries.firstOrNull { it.mediaId == mediaId }

        var addedPlays: List<PastWatch> = emptyList()
        var missedEpisodes = 0
        if (choice.history && item.plays.isNotEmpty()) {
            val mapped = mapPlays(item, mediaId, media.releaseDate)
            missedEpisodes = mapped.missed
            if (mapped.plays.isNotEmpty()) {
                addedPlays = watch.addPast(mediaId, mapped.plays)
            }
        }

        val newRating = if (choice.ratings && item.rating != null && media.personalRating == null) item.rating.toDouble() else null
        val newReview = if (choice.words && item.review != null && media.review.isNullOrBlank()) item.review else null
        val newNotes = if (choice.words && item.notes != null && media.personalNotes.isNullOrBlank()) item.notes else null
        if (newRating != null || newReview != null || newNotes != null) {
            library.updatePersonalInfo(
                mediaId = mediaId,
                rating = newRating ?: media.personalRating,
                review = newReview ?: media.review,
                isSpoiler = if (newReview != null) item.reviewIsSpoiler else media.reviewIsSpoiler,
                notes = newNotes ?: media.personalNotes,
            )
        }

        var wroteStatus: String? = null
        val previousStatus = progress?.status
        if (choice.dropped && item.hidden && (addedMedia || previousStatus == null || previousStatus == WatchStatus.PLAN_TO_WATCH.name)) {
            watch.setStatus(mediaId, WatchStatus.DROPPED)
            wroteStatus = WatchStatus.DROPPED.name
        } else if (choice.watchlist && item.watchlist && previousStatus == null) {
            watch.setStatus(mediaId, WatchStatus.PLAN_TO_WATCH)
            wroteStatus = WatchStatus.PLAN_TO_WATCH.name
        }

        val entry = TraktUndoEntry(
            mediaId = mediaId,
            addedMedia = addedMedia || existingEntry?.addedMedia == true,
            plays = (existingEntry?.plays.orEmpty() + addedPlays.map(SavedPlay::fromDomain)),
            wroteRating = newRating ?: existingEntry?.wroteRating,
            wroteReview = newReview ?: existingEntry?.wroteReview,
            wroteNotes = newNotes ?: existingEntry?.wroteNotes,
            wroteStatus = wroteStatus ?: existingEntry?.wroteStatus,
            previousStatus = if (wroteStatus != null) previousStatus else existingEntry?.previousStatus,
            addedToFavorites = existingEntry?.addedToFavorites == true,
            addedToListIds = existingEntry?.addedToListIds.orEmpty(),
        )
        val entries = saved.undo.entries.filterNot { it.mediaId == mediaId } + entry
        val res = saved.result
        saved = saved.copy(
            result = res.copy(
                added = res.added + if (addedMedia) 1 else 0,
                known = res.known + if (!addedMedia) 1 else 0,
                viewings = res.viewings + addedPlays.size,
                ratings = res.ratings + if (newRating != null) 1 else 0,
                words = res.words + (if (newReview != null) 1 else 0) + (if (newNotes != null) 1 else 0),
                missedEpisodes = res.missedEpisodes + missedEpisodes,
            ),
            undo = saved.undo.copy(entries = entries),
        )
    }

    private data class MappedPlays(val plays: List<PastWatch>, val missed: Int)

    private suspend fun mapPlays(item: TraktTitle, mediaId: Long, releaseDate: String?): MappedPlays {
        val keys = if (item.series) episodeDao.orderedEpisodeKeys(mediaId) else emptyList()
        val fallbackAt = parseReleaseMillis(releaseDate) ?: item.since ?: clock.nowMillis()
        val zone = ZoneId.systemDefault()
        val plays = mutableListOf<PastWatch>()
        var missed = 0

        for (play in item.plays) {
            val episodeId = if (item.series) {
                val season = play.season ?: 1
                keys.firstOrNull { it.seasonNumber == season && it.episodeNumber == play.number }?.episodeId
            } else {
                null
            }
            if (item.series && episodeId == null) {
                missed++
                continue
            }
            val guessed = play.at == null
            val at = play.at ?: fallbackAt
            val localDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toString()
            plays += PastWatch(episodeId = episodeId, at = at, localDate = localDate, guessed = guessed)
        }
        return MappedPlays(plays, missed)
    }

    private suspend fun applyAllLists() {
        if (!saved.choice.lists) {
            saved = saved.copy(undo = saved.undo.copy(appliedLists = true))
            return
        }
        lists.ensureBuiltinLists()
        val favListId = listDao.findSmartList(SmartList.FAVORITES.name)?.id
        var listedCount = 0
        val entriesByMedia = saved.undo.entries.associateBy { it.mediaId }.toMutableMap()
        val createdLists = saved.undo.createdListIds.toMutableList()

        if (favListId != null) {
            for (key in saved.export.favorites) {
                val mediaId = saved.resolvedIds[key] ?: continue
                if (listDao.contains(favListId, mediaId) == 0 && lists.addToList(favListId, mediaId) is Outcome.Success) {
                    listedCount++
                    val old = entriesByMedia[mediaId] ?: TraktUndoEntry(mediaId = mediaId)
                    entriesByMedia[mediaId] = old.copy(addedToFavorites = true)
                }
            }
        }

        for (traktList in saved.export.lists) {
            val existing = listDao.findByName(traktList.name)
            val listId = existing?.id ?: when (val created = lists.createList(traktList.name, traktList.description)) {
                is Outcome.Success -> created.value.also { createdLists += it }
                is Outcome.Failure -> null
            } ?: continue

            for (key in traktList.items) {
                val mediaId = saved.resolvedIds[key] ?: continue
                if (listDao.contains(listId, mediaId) == 0 && lists.addToList(listId, mediaId) is Outcome.Success) {
                    listedCount++
                    val old = entriesByMedia[mediaId] ?: TraktUndoEntry(mediaId = mediaId)
                    entriesByMedia[mediaId] = old.copy(addedToListIds = (old.addedToListIds + listId).distinct())
                }
            }
        }

        saved = saved.copy(
            result = saved.result.copy(listed = saved.result.listed + listedCount),
            undo = saved.undo.copy(
                entries = entriesByMedia.values.toList(),
                createdListIds = createdLists,
                appliedLists = true,
            ),
        )
    }

    private suspend fun applyListsForTitle(key: String, mediaId: Long) {
        if (!saved.choice.lists) return
        lists.ensureBuiltinLists()
        val favListId = listDao.findSmartList(SmartList.FAVORITES.name)?.id
        var listedCount = 0
        var entry = saved.undo.entries.firstOrNull { it.mediaId == mediaId } ?: TraktUndoEntry(mediaId = mediaId)
        val createdLists = saved.undo.createdListIds.toMutableList()

        if (favListId != null && key in saved.export.favorites && listDao.contains(favListId, mediaId) == 0) {
            if (lists.addToList(favListId, mediaId) is Outcome.Success) {
                listedCount++
                entry = entry.copy(addedToFavorites = true)
            }
        }
        for (traktList in saved.export.lists) {
            if (key !in traktList.items) continue
            val existing = listDao.findByName(traktList.name)
            val listId = existing?.id ?: when (val created = lists.createList(traktList.name, traktList.description)) {
                is Outcome.Success -> created.value.also { createdLists += it }
                is Outcome.Failure -> null
            } ?: continue
            if (listDao.contains(listId, mediaId) == 0 && lists.addToList(listId, mediaId) is Outcome.Success) {
                listedCount++
                entry = entry.copy(addedToListIds = (entry.addedToListIds + listId).distinct())
            }
        }
        if (listedCount > 0 || createdLists.size != saved.undo.createdListIds.size) {
            val entries = saved.undo.entries.filterNot { it.mediaId == mediaId } + entry
            emit(
                saved.copy(
                    result = saved.result.copy(listed = saved.result.listed + listedCount),
                    undo = saved.undo.copy(entries = entries, createdListIds = createdLists),
                ),
                persist = true,
            )
        }
    }

    private suspend fun undoEntry(entry: TraktUndoEntry) {
        if (entry.plays.isNotEmpty()) {
            watch.removePast(entry.mediaId, entry.plays.map(SavedPlay::toDomain))
        }
        val media = mediaDao.getById(entry.mediaId)
        if (media != null && (entry.wroteRating != null || entry.wroteReview != null || entry.wroteNotes != null)) {
            val nextRating = if (entry.wroteRating != null && media.personalRating == entry.wroteRating) null else media.personalRating
            val nextReview = if (entry.wroteReview != null && media.review == entry.wroteReview) null else media.review
            val nextNotes = if (entry.wroteNotes != null && media.personalNotes == entry.wroteNotes) null else media.personalNotes
            library.updatePersonalInfo(
                mediaId = entry.mediaId,
                rating = nextRating,
                review = nextReview,
                isSpoiler = if (nextReview == null) false else media.reviewIsSpoiler,
                notes = nextNotes,
            )
        }
        if (entry.wroteStatus != null) {
            val progress = progressDao.get(entry.mediaId)
            if (progress?.status == entry.wroteStatus) {
                val fallback = entry.previousStatus?.let { WatchStatus.fromStorage(it) } ?: WatchStatus.PLAN_TO_WATCH
                watch.setStatus(entry.mediaId, fallback)
            }
        }
        if (entry.addedToFavorites) {
            listDao.findSmartList(SmartList.FAVORITES.name)?.id?.let { lists.removeFromList(it, entry.mediaId) }
        }
        for (listId in entry.addedToListIds) {
            lists.removeFromList(listId, entry.mediaId)
        }
        if (entry.addedMedia) {
            val remaining = mediaDao.getById(entry.mediaId)
            val hasEvents = watchEventDao.completedCountForMedia(entry.mediaId) > 0
            val hasPersonal = remaining != null && (remaining.personalRating != null || remaining.review != null || remaining.personalNotes != null)
            if (remaining != null && !hasEvents && !hasPersonal) {
                library.deleteMedia(entry.mediaId)
            }
        }
    }

    private fun remainingTitles(state: SavedTraktImport): List<TraktTitle> =
        state.export.wanted(state.choice).filterNot { it.key in state.processedKeys }

    private fun emit(next: SavedTraktImport, persist: Boolean, current: String? = null) {
        saved = next
        if (persist) store.save(next)
        _state.value = next.toUiState(current)
    }

    private fun SavedTraktImport.toUiState(current: String? = null): TraktImportState {
        val wanted = export.wanted(choice)
        val wantedKeys = wanted.mapTo(mutableSetOf()) { it.key }
        val done = processedKeys.count { it in wantedKeys }
        return TraktImportState(
            step = step,
            contents = export.contents(),
            choice = choice,
            done = done,
            total = wanted.size,
            current = current,
            result = result.toDomain(),
            notFound = notFound.map(SavedNotFound::toDomain),
        )
    }

    private fun parseReleaseMillis(date: String?): Long? =
        date?.let { runCatching { LocalDate.parse(it).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull() }
}
