package com.seenly.app.domain.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleParserTest {

    private fun check(text: String, host: String?, title: String, season: Int?, episode: Int?) =
        assertEquals(text, DetectedTitle(title, season, episode), TitleParser.detect(text, host = host))

    @Test
    fun `reads series, season and episode out of real page titles`() {
        check("TOUGEN ANKI | E2 - The Truth - Watch on Crunchyroll", "crunchyroll.com", "TOUGEN ANKI", null, 2)
        check("Watch Tougen Anki Episode 2 English Subbed Online Free - HiAnime", "hianime.to", "Tougen Anki", null, 2)
        check("Breaking Bad S02E05 - Breakage", "x.com", "Breaking Bad", 2, 5)
        check("Dark: Season 1 Episode 3 | Netflix", "netflix.com", "Dark", 1, 3)
        check("Severance 2x04 Woe’s Hollow", "site.tv", "Severance", 2, 4)
        check("مسلسل Dark الموسم الثاني الحلقة ٥ مترجمة", "site.com", "Dark", 2, 5)
        check("انمي Tougen Anki الحلقة 2 مترجمة اون لاين", "site.com", "Tougen Anki", null, 2)
        check("Mushoku Tensei 2nd Season - Episode 7", "site.com", "Mushoku Tensei", 2, 7)
        check("Episode 4 - Frieren - AnimeSite", "animesite.com", "Frieren", null, 4)
        check("Mob Psycho 100 Episode 3", "a.com", "Mob Psycho 100", null, 3)
        check("One Piece Episode 1122", "a.com", "One Piece", null, 1122)
        check("Titan Season 3 Part 2 Episode 5", "a.com", "Titan Season 3 Part 2", null, 5)
    }

    @Test
    fun `films and ordinary videos carry no episode number`() {
        assertNull(TitleParser.detect("Free Guy - Disney+", host = "disneyplus.com").episode)
        check("Free Guy | SomeSite", "somesite.com", "Free Guy", null, null)
        check("Watch Inception Full Movie Online Free - 123site", "123site.com", "Inception", null, null)
        assertNull(TitleParser.detect("Recorded at 1920x1080").episode)
        assertNull(TitleParser.detect("Blade Runner 2049").episode)
    }

    @Test
    fun `reads the names of downloaded files`() {
        check("[SubsPlease] Tougen Anki - 02 (1080p) [A1B2C3D4].mkv", null, "Tougen Anki", null, 2)
        check("Severance.S02E04.Woes.Hollow.1080p.WEB-DL.x265.mkv", null, "Severance", 2, 4)
        check("Tougen_Anki_-_12v2_[720p].mp4", null, "Tougen Anki", null, 12)
        check("Tougen Anki 05.mkv", null, "Tougen Anki", null, 5)
        check("Inception.2010.1080p.BluRay.x264.mp4", null, "Inception", null, null)
        check("Blade Runner 2049 (2017).mkv", null, "Blade Runner 2049", null, null)
        check("Dark Season 1 Episode 3.mp4", null, "Dark", 1, 3)
        check("انمي Tougen Anki الحلقة 7.mp4", null, "Tougen Anki", null, 7)
    }

    @Test
    fun `finds the series on the line next to the episode`() {
        assertEquals(DetectedTitle("TOUGEN ANKI", null, 2), TitleParser.detect("E2 - The Truth", listOf("TOUGEN ANKI")))
        assertEquals(DetectedTitle("Dark", 1, 3), TitleParser.detect("Dark", listOf("S1:E3 Past and Present")))
        assertEquals(DetectedTitle("Frieren", null, 4), TitleParser.detect("Episode 4 - Frieren"))
    }

    @Test
    fun `the page address helps when the title says nothing`() {
        assertEquals(
            DetectedTitle("tougen anki", null, 2),
            TitleParser.detect("Player", host = "x.tv", path = "/watch/tougen-anki-episode-2"),
        )
        assertEquals(DetectedTitle("dark", 1, 3), TitleParser.detect("", host = "x.tv", path = "/show/dark/season-1/episode-3"))
    }

    @Test
    fun `similar names`() {
        assertEquals(1.0, TitleParser.similarity("The Office", "office"), 0.0)
        assertTrue(TitleParser.similarity("Dark", "Dark Matter") < 0.9)
        assertEquals("pokemon and friends", TitleParser.normalize("Pokémon & Friends!"))
    }
}
