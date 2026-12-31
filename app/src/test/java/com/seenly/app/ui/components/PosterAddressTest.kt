package com.seenly.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class PosterAddressTest {
    private val small = "https://images.metahub.space/poster/small/tt1160419/img"

    @Test
    fun `a small series or film poster is asked for in a sharper size first`() {
        val medium = "https://images.metahub.space/poster/medium/tt1160419/img"
        val large = "https://images.metahub.space/poster/large/tt1160419/img"
        assertEquals(listOf(large, medium, small), posterAddresses(small, large = true))
        assertEquals(listOf(medium, small), posterAddresses(small, large = false))
    }

    @Test
    fun `other pictures keep their address`() {
        val anime = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx1.jpg"
        assertEquals(listOf(anime), posterAddresses(anime, large = true))
    }
}
