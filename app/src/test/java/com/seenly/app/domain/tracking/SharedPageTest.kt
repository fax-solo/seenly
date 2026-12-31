package com.seenly.app.domain.tracking

import org.junit.Assert.assertEquals
import org.junit.Test

class SharedPageTest {
    private fun read(text: String, heading: String? = null) =
        SharedPage.read(text, heading, "browser").let { Triple(it.title, it.season, it.episode) }

    @Test
    fun `reads what browsers share`() {
        assertEquals(
            Triple("Tougen Anki", null, 3),
            read("https://animesite.example/watch/tougen-anki-episode-3?x=1", "Tougen Anki Episode 3 English Subbed - AnimeSite"),
        )
        assertEquals(Triple("Dark", 1, 3), read("https://site.example/a", "Dark S1 E3 - Site"))
        assertEquals(Triple("Dune", null, null), read("https://site.example/a", "Watch Dune - Site"))
        assertEquals(3, read("https://site.example/a", "مشاهدة انمي Tougen Anki الحلقة 3 مترجمة").third)
    }

    @Test
    fun `only an address is enough when it names the episode`() {
        assertEquals(Triple("dark", 1, 3), read("https://site.example/show/dark/season-1/episode-3"))
        assertEquals(Triple("dark", 1, 3), read("https://site.example/show/dark/season-1/episode-3", "https://site.example/show/dark"))
    }

    @Test
    fun `apps put the title and address in one text`() {
        assertEquals(Triple("Severance", 2, 1), read("Severance S2 E1\nhttps://stream.example/x"))
        assertEquals(Triple("Dark", null, null), read("“Dark” https://stream.example/title/80100172?s=a"))
    }

    @Test
    fun `nothing readable leaves the title to the user`() {
        assertEquals(Triple("", null, null), read("https://site.example/w/8f3k2"))
        assertEquals(Triple("", null, null), read(""))
        assertEquals(Triple("", null, null), read("https://["))
    }
}
