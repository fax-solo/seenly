package com.seenly.app.data.trakt

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TraktZipTest {

    @Test
    fun `reads new raw export layout with lists, reviews, notes, hidden, and left-out entries`() {
        val bytes = zipOf(
            "trakt-export/watched-history-1.json" to """
                [
                  {"watched_at":"2024-03-01T20:00:00.000Z","movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"imdb":"tt1160419","tmdb":438631}}},
                  {"watched_at":"2024-03-02T20:00:00.000Z","episode":{"season":1,"number":1,"title":"Secrets"},"show":{"title":"Dark","year":2017,"ids":{"trakt":2,"imdb":"tt5753856","tmdb":70523}}}
                ]
            """,
            "trakt-export/watched-shows.json" to """
                [
                  {"show":{"title":"Dark","year":2017,"ids":{"trakt":2,"imdb":"tt5753856"}},"seasons":[{"number":1,"episodes":[{"number":1,"last_watched_at":"2024-03-02T20:00:00.000Z"},{"number":2,"last_watched_at":"2024-03-03T20:00:00.000Z"}]}]}
                ]
            """,
            "trakt-export/ratings-movies.json" to """
                [{"rating":9,"rated_at":"2024-03-01T21:00:00.000Z","movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"imdb":"tt1160419"}}}]
            """,
            "trakt-export/lists-watchlist.json" to """
                [{"listed_at":"2024-02-01T10:00:00.000Z","movie":{"title":"Arrival","year":2016,"ids":{"trakt":3,"imdb":"tt2543164"}}}]
            """,
            "trakt-export/lists-favorites.json" to """
                [{"rank":1,"listed_at":"2024-03-01T21:00:00.000Z","movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"imdb":"tt1160419"}}}]
            """,
            "trakt-export/lists-lists.json" to """
                [{"name":"Sci-Fi","description":"Space","ids":{"trakt":10,"slug":"sci-fi"}}]
            """,
            "trakt-export/lists-list-10-sci-fi.json" to """
                [
                  {"rank":2,"movie":{"title":"Arrival","year":2016,"ids":{"trakt":3,"imdb":"tt2543164"}}},
                  {"rank":1,"movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"imdb":"tt1160419"}}}
                ]
            """,
            "trakt-export/comments-movies.json" to """
                [{"comment":{"comment":"Great","spoiler":true,"parent_id":0,"created_at":"2024-03-01T21:00:00.000Z"},"movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"imdb":"tt1160419"}}}]
            """,
            "trakt-export/notes-shows.json" to """
                [{"note":{"notes":"Rewatch with family"},"show":{"title":"Dark","year":2017,"ids":{"trakt":2,"imdb":"tt5753856"}}}]
            """,
            "trakt-export/hidden-dropped.json" to """
                [{"show":{"title":"Dark","year":2017,"ids":{"trakt":2,"imdb":"tt5753856"}}}]
            """,
            "trakt-export/ratings-episodes.json" to """[{"rating":8}]""",
        )

        val export = TraktZip.read(ByteArrayInputStream(bytes))
        val contents = export.contents()

        assertFalse(contents.incomplete)
        assertEquals(2, contents.films)
        assertEquals(1, contents.series)
        assertEquals(3, contents.viewings)
        assertEquals(1, contents.ratings)
        assertEquals(1, contents.watchlist)
        assertEquals(1, contents.favorites)
        assertEquals(1, contents.lists)
        assertEquals(1, contents.reviews)
        assertEquals(1, contents.notes)
        assertEquals(1, contents.hidden)
        assertEquals(1, contents.leftOut)
        assertEquals(listOf("movie/1", "movie/3"), export.lists.single().items)
    }

    @Test
    fun `reads older folder layout and marks incomplete on _errors or damaged json`() {
        val bytes = zipOf(
            "watched/history-movies.json" to """[{"watched_at":"2023-01-01T12:00:00Z","movie":{"title":"Heat","year":1995,"ids":{"imdb":"tt0113277"}}}]""",
            "ratings/shows.json" to """[{"rating":10,"show":{"title":"Dark","year":2017,"ids":{"imdb":"tt5753856"}}}""",
            "_errors.json" to """[{"error":"timeout"}]""",
        )
        val export = TraktZip.read(ByteArrayInputStream(bytes))
        assertTrue(export.incomplete)
        assertEquals(2, export.titles.size)
        assertEquals("Heat", export.titles.first().title)
    }

    @Test(expected = TraktZip.NotFromTrakt::class)
    fun `rejects zip with no trakt files`() {
        val bytes = zipOf("readme.txt" to "hello")
        TraktZip.read(ByteArrayInputStream(bytes))
    }

    @Test
    fun `streams 10000 plays without error`() {
        val plays = (1..10_000).joinToString(",") { i ->
            """{"watched_at":"2024-01-01T00:00:00Z","episode":{"season":1,"number":$i},"show":{"title":"Long Show","year":2020,"ids":{"trakt":99,"imdb":"tt0000099"}}}"""
        }
        val bytes = zipOf("watched-history-1.json" to "[$plays]")
        val export = TraktZip.read(ByteArrayInputStream(bytes))
        assertEquals(10_000, export.contents().viewings)
    }

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
