package com.seenly.app.domain.providers

import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.ProviderId
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** The rows are what the catalogues really answered on 2026-12-30, shortened. */
class SearchRankingTest {

    private fun anime(title: String, popularity: Int, year: Int, film: Boolean = false, vararg names: String) = ProviderMedia(
        provider = ProviderId.ANILIST, externalId = title, title = title, alternateTitles = names.toList(),
        type = if (film) MediaType.ANIME_MOVIE else MediaType.ANIME_SERIES,
        popularity = popularity.toDouble(), releaseDate = LocalDate.of(year, 1, 1),
    )

    private fun other(title: String, year: Int?, series: Boolean = false, weight: Int? = null) = ProviderMedia(
        provider = if (weight != null) ProviderId.TVMAZE else ProviderId.CINEMETA, externalId = "$title/$year/$series", title = title,
        type = if (series || weight != null) MediaType.TV_SERIES else MediaType.MOVIE,
        popularity = weight?.toDouble(), releaseDate = year?.let { LocalDate.of(it, 1, 1) },
    )

    private fun rank(query: String, vararg items: ProviderMedia) = SearchRanking.rank(
        query, items.toList(),
        priority = { listOf(ProviderId.ANILIST, ProviderId.CINEMETA, ProviderId.TVMAZE).indexOf(it) },
        sameTitle = { "${it.title.lowercase().trim('.')}|${it.releaseDate?.year}|${it.type.hasEpisodes}" },
    ).map { "${it.title} ${it.releaseDate?.year}" }

    @Test
    fun `a film comes before an unknown anime clip of the same name`() {
        val found = rank(
            "Dune", anime("DUNE", 3754, 2017), other("Dune", 2021), other("Dune: Part Two", 2024), other("Dune", 1984),
            other("Dune: Prophecy", 2024, series = true), other("Dune: Prophecy", 2024, weight = 100),
        )
        assertEquals(listOf("Dune 2021", "Dune 1984", "DUNE 2017", "Dune: Prophecy 2024", "Dune: Part Two 2024"), found)
    }

    @Test
    fun `a row without a picture borrows it from the same title elsewhere`() {
        val first = other("Dune", 2021)
        val second = other("Dune", 2021, weight = 5).copy(posterUrl = "https://pictures.test/dune.jpg")
        val merged = SearchRanking.merge(listOf(first, second))
        assertEquals(first.externalId to "https://pictures.test/dune.jpg", merged.externalId to merged.posterUrl)
        assertEquals(listOf(second.link), merged.sameAs)
    }

    @Test
    fun `the film itself comes before an advert for it`() {
        val found = rank(
            "Your Name", anime("Suntory Minami Alps no Tennen Mizu", 7525, 2016),
            anime("Your Name.", 739835, 2016, film = true), other("Your Name.", 2016), other("Call Me by Your Name", 2017),
        )
        assertEquals(listOf("Your Name. 2016", "Call Me by Your Name 2017", "Suntory Minami Alps no Tennen Mizu 2016"), found)
    }

    @Test
    fun `an empty entry with the same name stays below real titles`() {
        val found = rank("Your Name", other("Your Name", null, series = true), other("Call Me by Your Name", 2017))
        assertEquals(listOf("Call Me by Your Name 2017", "Your Name null"), found)
    }

    @Test
    fun `a famous anime found by the start of its name comes before an unknown film`() {
        val found = rank("Frieren", anime("Frieren: Beyond Journey’s End", 512587, 2023), other("Frieren", 1996))
        assertEquals("Frieren: Beyond Journey’s End 2023", found.first())
    }

    @Test
    fun `a well known series comes before old films of the same name`() {
        val found = rank(
            "Severance", other("Severance", 2006), other("Severance", 1988),
            other("Severance", 2022, series = true), other("Severance", 2022, weight = 100),
        )
        assertEquals(listOf("Severance 2022", "Severance 2006", "Severance 1988"), found)
    }

    @Test
    fun `anime and its live action version both stay on top`() {
        val found = rank(
            "one piece", anime("ONE PIECE", 781430, 1999), anime("ONE PIECE: The Movie", 36600, 2000, film = true),
            other("One Piece Film: Red", 2022), other("One Piece", 2023, series = true), other("One Piece", 2023, weight = 99),
        )
        assertEquals(listOf("ONE PIECE 1999", "One Piece 2023"), found.take(2))
    }

    @Test
    fun `a Japanese name finds the anime too`() {
        val found = rank(
            "Kimi no Na wa", other("Kimi no na wa", 1953),
            anime("Your Name.", 739835, 2016, true, "Kimi no Na wa.", "君の名は。"),
        )
        assertEquals("Your Name. 2016", found.first())
    }
}
