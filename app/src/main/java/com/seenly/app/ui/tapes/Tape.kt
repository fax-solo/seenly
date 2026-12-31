package com.seenly.app.ui.tapes

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.scale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The colour of a title everywhere in the app: [strong] is what has been watched, [pale] what is
 * left. Text on both is Ink.
 */
enum class Tape(val strong: Color, val pale: Color, /** On the colour wheel, in degrees. */ val hue: Float) {
    RED(Color(0xFFFF7468), Color(0xFFFFC9C4), 5f),
    ORANGE(Color(0xFFFF9A3C), Color(0xFFFFDBB8), 29f),
    YELLOW(Color(0xFFFFC931), Color(0xFFFFEDB5), 43f),
    LIME(Color(0xFFC4E04A), Color(0xFFE9F4B8), 71f),
    GREEN(Color(0xFF4FCB8A), Color(0xFFBFEFD5), 149f),
    MINT(Color(0xFF7ADBD0), Color(0xFFCCF3EE), 173f),
    SKY(Color(0xFF6FB7FF), Color(0xFFCBE5FF), 210f),
    LILAC(Color(0xFFB9A2FF), Color(0xFFE2D9FF), 255f),
    PINK(Color(0xFFFF8FB8), Color(0xFFFFD3E3), 338f),
}

/** Without artwork the name decides, so a title keeps its colour without a connection. */
fun tapeByName(title: String): Tape = Tape.entries[Math.floorMod(title.trim().lowercase().hashCode(), Tape.entries.size)]

private fun apart(a: Float, b: Float): Float = abs(a - b).let { min(it, 360f - it) }

/**
 * The tape closest to [hue]. One that the titles beside it already have counts as farther away,
 * so a row of dark red posters still gets different colours.
 */
fun tapeFor(hue: Float, beside: Collection<Tape>): Tape =
    Tape.entries.minBy { tape -> apart(tape.hue, hue) + TAKEN * beside.count { it == tape } }

/** The hue that stands out most in a picture, or null when it is nearly grey. */
fun mainHue(pixels: IntArray): Float? {
    val weights = FloatArray(HUES)
    for (pixel in pixels) {
        val r = pixel shr 16 and 0xFF
        val g = pixel shr 8 and 0xFF
        val b = pixel and 0xFF
        val most = max(r, max(g, b))
        val spread = most - min(r, min(g, b))
        if (spread < 24) continue
        val sixth = when (most) {
            r -> (g - b) / spread.toFloat()
            g -> (b - r) / spread.toFloat() + 2f
            else -> (r - g) / spread.toFloat() + 4f
        }
        val hue = (sixth * 60f + 360f) % 360f
        // Strong and light colours are what one remembers of a poster.
        weights[(hue / (360f / HUES)).toInt() % HUES] += spread / 255f * most / 255f
    }
    if (weights.sum() < pixels.size * GREY) return null
    val best = weights.indices.maxBy { i -> weights[i] + (weights[(i + 1) % HUES] + weights[(i + HUES - 1) % HUES]) / 2 }
    return (best + 0.5f) * 360f / HUES
}

fun mainHue(picture: Bitmap): Float? {
    val small = picture.scale(SIDE, SIDE)
    val pixels = IntArray(SIDE * SIDE)
    small.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
    return mainHue(pixels)
}

private const val TAKEN = 45f
private const val HUES = 36
private const val GREY = 0.02f
private const val SIDE = 40
