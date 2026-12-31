package com.seenly.app.domain.providers

import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.tracking.TitleParser

/**
 * Puts the results of several catalogues in one order: how well the name fits, then how well
 * known the title is, then the place its own catalogue gave it.
 */
object SearchRanking {
    /** AniList: people who have it on their list. */
    private const val KNOWN_ANIME = 20_000.0
    private const val FAMOUS_ANIME = 100_000.0

    /** TVmaze: its weight goes from 0 to 100, and most series anyone looks for are near the top. */
    private const val KNOWN_SERIES = 98.0

    /** TMDB: people who gave it a score. */
    private const val KNOWN_TMDB = 1_000.0

    private class Ranked(
        val item: ProviderMedia,
        val fit: Int,
        val exact: Boolean,
        val known: Boolean,
        val obscureAnime: Boolean,
        val place: Int,
    )

    /** [sameTitle] gives rows of different catalogues the same key when they are one title. */
    fun rank(
        query: String,
        items: List<ProviderMedia>,
        priority: (ProviderId) -> Int,
        sameTitle: (ProviderMedia) -> String,
    ): List<ProviderMedia> {
        val wanted = TitleParser.normalize(query)
        // Only TVmaze and TMDB know how popular a series is, but its row gives way to the other catalogue's.
        val knownSeries = items
            .filter {
                val popularity = it.popularity ?: 0.0
                (it.provider == ProviderId.TVMAZE && popularity >= KNOWN_SERIES) || (it.provider == ProviderId.TMDB && popularity >= KNOWN_TMDB)
            }
            .map(sameTitle).toSet()
        val places = mutableMapOf<Pair<ProviderId, Boolean>, Int>()
        val placed = items.map { item ->
            val group = item.provider to item.type.hasEpisodes
            val place = places.getOrDefault(group, 0)
            places[group] = place + 1
            item to place
        }
        return placed
            .sortedBy { (item, _) -> priority(item.provider) }
            .groupBy { (item, _) -> sameTitle(item) }.values
            .map { same -> merge(same.map { it.first }) to same.first().second }
            .map { (item, place) ->
                val anime = item.provider == ProviderId.ANILIST
                val popularity = item.popularity ?: 0.0
                val nameFit = (listOfNotNull(item.title, item.originalTitle) + item.alternateTitles)
                    .maxOf { fit(TitleParser.normalize(it), wanted) }
                Ranked(
                    item = item,
                    fit = when {
                        // Entries without a year are mostly empty: no picture, no details.
                        item.releaseDate == null -> minOf(nameFit, 1)
                        // "Frieren" means the famous series, not an unknown film with just that name.
                        nameFit == 2 && anime && popularity >= FAMOUS_ANIME -> 3
                        else -> nameFit
                    },
                    exact = nameFit == 3,
                    known = if (anime) popularity >= KNOWN_ANIME else sameTitle(item) in knownSeries,
                    obscureAnime = anime && popularity < KNOWN_ANIME,
                    place = place,
                )
            }
            .sortedWith(
                compareByDescending<Ranked> { it.fit }
                    .thenByDescending { it.known }
                    .thenBy { it.item.releaseDate == null }
                    .thenByDescending { it.exact }
                    .thenBy { it.obscureAnime }
                    .thenBy { it.place }
                    .thenBy { it.item.type.hasEpisodes },
            )
            .map { it.item }
    }

    /** 3 the same name, 2 begins with it, 1 has it somewhere, 0 anything else. */
    private fun fit(name: String, wanted: String): Int = when {
        wanted.isEmpty() -> 0
        name == wanted -> 3
        name.startsWith("$wanted ") -> 2
        " $wanted " in " $name " -> 1
        else -> 0
    }

    /** One row for results that are the same title. The first is shown, with a picture of another if it has none. */
    fun merge(same: List<ProviderMedia>): ProviderMedia = same.first().copy(
        posterUrl = same.firstNotNullOfOrNull { it.posterUrl },
        sameAs = same.drop(1).map { it.link },
    )
}
