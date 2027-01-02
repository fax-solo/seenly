package com.seenly.app.data.trakt

import com.seenly.app.core.network.PlainJson
import com.seenly.app.domain.model.PastWatch
import com.seenly.app.domain.model.TraktChoice
import com.seenly.app.domain.model.TraktNotFound
import com.seenly.app.domain.model.TraktResult
import com.seenly.app.domain.model.TraktStep
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Persistent snapshot of an in-progress or completed Trakt import and its undo ledger. */
@Serializable
internal data class SavedTraktImport(
    val step: TraktStep = TraktStep.NOTHING,
    val export: TraktExport = TraktExport(),
    val choice: TraktChoice = TraktChoice(),
    val processedKeys: Set<String> = emptySet(),
    val resolvedIds: Map<String, Long> = emptyMap(),
    val notFound: List<SavedNotFound> = emptyList(),
    val result: SavedResult = SavedResult(),
    val undo: TraktUndoLedger = TraktUndoLedger(),
)

@Serializable
internal data class SavedNotFound(
    val key: String,
    val title: String,
    val year: Int? = null,
    val series: Boolean,
    val viewings: Int,
    val needsAccount: Boolean = false,
) {
    fun toDomain() = TraktNotFound(key, title, year, series, viewings, needsAccount)

    companion object {
        fun fromDomain(item: TraktNotFound) =
            SavedNotFound(item.key, item.title, item.year, item.series, item.viewings, item.needsAccount)
    }
}

@Serializable
internal data class SavedResult(
    val added: Int = 0,
    val known: Int = 0,
    val viewings: Int = 0,
    val ratings: Int = 0,
    val words: Int = 0,
    val listed: Int = 0,
    val missedEpisodes: Int = 0,
) {
    fun toDomain() = TraktResult(added, known, viewings, ratings, words, listed, missedEpisodes)

    companion object {
        fun fromDomain(item: TraktResult) =
            SavedResult(item.added, item.known, item.viewings, item.ratings, item.words, item.listed, item.missedEpisodes)
    }
}

@Serializable
internal data class SavedPlay(
    val episodeId: Long? = null,
    val at: Long,
    val localDate: String,
    val guessed: Boolean = false,
) {
    fun toDomain() = PastWatch(episodeId, at, localDate, guessed)

    companion object {
        fun fromDomain(play: PastWatch) = SavedPlay(play.episodeId, play.at, play.localDate, play.guessed)
    }
}

@Serializable
internal data class TraktUndoEntry(
    val mediaId: Long,
    val addedMedia: Boolean = false,
    val plays: List<SavedPlay> = emptyList(),
    val wroteRating: Double? = null,
    val wroteReview: String? = null,
    val wroteNotes: String? = null,
    val wroteStatus: String? = null,
    val previousStatus: String? = null,
    val addedToFavorites: Boolean = false,
    val addedToListIds: List<Long> = emptyList(),
)

@Serializable
internal data class TraktUndoLedger(
    val entries: List<TraktUndoEntry> = emptyList(),
    val createdListIds: List<Long> = emptyList(),
    val appliedLists: Boolean = false,
)

/** Reads and atomically writes [SavedTraktImport] so long imports survive app restarts. */
internal class TraktStore(private val file: File) {

    fun load(): SavedTraktImport? {
        if (!file.isFile) return null
        return runCatching { PlainJson.decodeFromString<SavedTraktImport>(file.readText()) }.getOrNull()
    }

    fun save(data: SavedTraktImport) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(PlainJson.encodeToString(data))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }

    fun clear() {
        file.delete()
        File(file.parentFile, "${file.name}.tmp").delete()
    }
}
