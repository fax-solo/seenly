package com.seenly.app.ui.tapes

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TapeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `a picture gets the tape closest to what stands out in it`() {
        // Mostly dark, a little orange, with some blue shadow.
        val night = IntArray(1000) { if (it < 700) Color.rgb(16, 17, 20) else if (it < 900) Color.rgb(255, 150, 50) else Color.rgb(40, 50, 80) }
        assertEquals(Tape.ORANGE, tapeFor(mainHue(night)!!, emptyList()))
        assertEquals(Tape.SKY, tapeFor(mainHue(IntArray(100) { Color.rgb(60, 140, 230) })!!, emptyList()))
        // Red lies on both sides of zero degrees.
        assertEquals(Tape.RED, tapeFor(mainHue(IntArray(100) { if (it % 2 == 0) Color.rgb(230, 30, 40) else Color.rgb(230, 40, 30) })!!, emptyList()))
    }

    @Test
    fun `a grey picture has no colour`() {
        assertNull(mainHue(IntArray(100) { Color.rgb(it, it + 5, it + 10) }))
    }

    @Test
    fun `titles with the same colour in their artwork still differ`() {
        val given = mutableListOf<Tape>()
        repeat(4) { given += tapeFor(5f, given) }
        assertEquals(Tape.RED, given.first())
        assertEquals(4, given.toSet().size)
    }

    @Test
    fun `a colour is found once and kept, and without a picture the name decides`() {
        val asked = mutableListOf<String>()
        fun book(hue: Float?) = TapeBook(context, TestScope(UnconfinedTestDispatcher())) { _, address -> asked += address; hue }

        val first = book(210f)
        first.learn(listOf("Blue Box" to "blue", "No Picture" to null))
        assertEquals(mapOf("Blue Box" to Tape.SKY), first.known.value)
        first.learn(listOf("Blue Box" to "another", "No Picture" to null))
        // The next start of the app.
        assertEquals(mapOf("Blue Box" to Tape.SKY), book(5f).known.value)
        assertEquals(listOf("blue"), asked)
        assertEquals(tapeByName("No Picture"), tapeByName(" no picture"))
        // The browser extension works out the same colour; its own test expects the same one.
        assertEquals(Tape.MINT, tapeByName("Blue Box"))
    }

    @Test
    fun `a picture that does not load is not asked for again and again`() {
        var asked = 0
        val book = TapeBook(context, TestScope(UnconfinedTestDispatcher())) { _, _ -> asked++; null }
        repeat(3) { book.learn(listOf("Offline" to "nowhere")) }
        assertEquals(1, asked)
        assertEquals(emptyMap<String, Tape>(), book.known.value)
    }
}
