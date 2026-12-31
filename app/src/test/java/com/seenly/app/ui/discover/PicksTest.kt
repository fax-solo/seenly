package com.seenly.app.ui.discover

import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.Media
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.ui.recommendations.deckKey
import org.junit.Assert.assertEquals
import org.junit.Test

/** What Find offers for the time you have, your own titles in a search, and the last searches. */
class PicksTest {

    private fun title(name: String, type: MediaType, minutes: Int? = null) =
        ProviderMedia(provider = ProviderId.ANILIST, externalId = name, type = type, title = name, runtimeMinutes = minutes)

    private val anime = title("Anime", MediaType.ANIME_SERIES)
    private val long = title("Long anime", MediaType.ANIME_SERIES, 50)
    private val series = title("Series", MediaType.TV_SERIES)
    private val comedy = title("Comedy", MediaType.TV_SERIES, 22)
    private val film = title("Film", MediaType.MOVIE, 90)
    private val short = title("Short film", MediaType.ANIME_MOVIE, 20)
    private val all = listOf(anime, long, series, comedy, film, short)

    private fun picks(time: FreeTime, skipped: List<String> = emptyList()) = picksFor(time, all, skipped).map { it.title }

    @Test
    fun `the length decides, or the kind when it is not known`() {
        assertEquals(listOf("Anime", "Comedy"), picks(FreeTime.SHORT))
        assertEquals(listOf("Long anime", "Series"), picks(FreeTime.HOUR))
        assertEquals(listOf("Film", "Short film"), picks(FreeTime.FILM))
    }

    @Test
    fun `another one goes round, and what was put off first comes back first`() {
        val skipped = listOf(anime.deckKey)
        assertEquals(listOf("Comedy", "Anime"), picks(FreeTime.SHORT, skipped))
        assertEquals(listOf("Anime", "Comedy"), picks(FreeTime.SHORT, skipped + comedy.deckKey))
    }

    @Test
    fun `your titles are found by any name, those that begin with it and are being watched first`() {
        fun own(id: Long, name: String, status: WatchStatus, original: String? = null, others: List<String> = emptyList()) =
            LibraryEntry(Media(id = id, type = MediaType.ANIME_SERIES, title = name, originalTitle = original, alternateTitles = others), status)
        val library = listOf(
            own(1, "Into the Storm", WatchStatus.WATCHING),
            own(2, "Tougen Anki", WatchStatus.PLAN_TO_WATCH),
            own(3, "Tokyo Revengers", WatchStatus.WATCHING),
            own(4, "Attack on Titan", WatchStatus.COMPLETED, original = "Shingeki no Kyojin", others = listOf("AoT")),
            own(5, "Dark", WatchStatus.WATCHING),
        )
        assertEquals(listOf(3L, 2L, 1L), ownTitles(" to", library).map { it.media.id })
        assertEquals(listOf(4L), ownTitles("shingeki", library).map { it.media.id })
        assertEquals(listOf(4L), ownTitles("aot", library).map { it.media.id })
        assertEquals(emptyList<LibraryEntry>(), ownTitles("  ", library))
    }

    @Test
    fun `each search is kept once, the last one first`() {
        assertEquals(listOf("dune", "Dark"), withSearch(listOf("Dark", "Dune"), " dune "))
        assertEquals(listOf("Dark"), withSearch(listOf("Dark"), "  "))
        assertEquals(RECENT_KEPT, (1..20).fold(emptyList<String>()) { kept, n -> withSearch(kept, "search $n") }.size)
    }
}
