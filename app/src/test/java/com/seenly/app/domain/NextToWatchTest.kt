package com.seenly.app.domain

import com.seenly.app.domain.model.nextToWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextToWatchTest {

    private fun next(count: Int, seen: Set<Int>, unaired: Set<Int> = emptySet()): Int? =
        nextToWatch((1..count).toList(), watched = { it in seen }, aired = { it !in unaired })

    @Test
    fun `starts at the first episode`() = assertEquals(1, next(5, emptySet()))

    @Test
    fun `continues after the furthest seen episode instead of an earlier gap`() =
        assertEquals(5, next(6, setOf(1, 3, 4)))

    @Test
    fun `prefers an aired episode over one that is still to come`() =
        assertEquals(4, next(5, setOf(1, 2), unaired = setOf(3)))

    @Test
    fun `shows the coming episode when nothing aired is left ahead`() =
        assertEquals(4, next(5, setOf(1, 3), unaired = setOf(4, 5)))

    @Test
    fun `offers earlier gaps once the end is reached`() = assertEquals(2, next(4, setOf(1, 3, 4)))

    @Test
    fun `is empty when everything is seen`() = assertNull(next(3, setOf(1, 2, 3)))
}
