package com.seenly.app.ui.tapes

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.seenly.app.ui.components.posterAddresses
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Remembers which tape each title has. A title gets its colour once, from its artwork, and keeps it. */
class TapeBook(
    private val context: Context,
    private val scope: CoroutineScope,
    private val hueOf: suspend (Context, String) -> Float? = ::hueOfPicture,
) {
    private val saved = context.getSharedPreferences("tapes", Context.MODE_PRIVATE)
    private val _known = MutableStateFlow(
        saved.all.mapNotNull { (title, name) -> Tape.entries.firstOrNull { it.name == name }?.let { title to it } }.toMap(),
    )
    val known: StateFlow<Map<String, Tape>> = _known.asStateFlow()

    private val oneAtATime = Mutex()

    /** Pictures that gave no colour. They are tried again the next time the app starts. */
    private val without = mutableSetOf<String>()

    /** Finds the colours of [titles] (name to picture), which are shown next to each other. */
    fun learn(titles: List<Pair<String, String?>>) {
        if (titles.all { (title, _) -> title in known.value }) return
        scope.launch {
            oneAtATime.withLock {
                for ((title, picture) in titles) {
                    if (title in known.value || picture.isNullOrBlank() || picture in without) continue
                    val hue = hueOf(context, picture)
                    if (hue == null) {
                        without += picture
                        continue
                    }
                    val tape = tapeFor(hue, beside = titles.mapNotNull { (other, _) -> known.value[other] })
                    _known.update { it + (title to tape) }
                    saved.edit { putString(title, tape.name) }
                }
            }
        }
    }
}

private suspend fun hueOfPicture(context: Context, address: String): Float? {
    for (one in posterAddresses(address, large = false)) {
        val request = ImageRequest.Builder(context).data(one).size(80).allowHardware(false).build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: continue
        return mainHue(result.image.toBitmap())
    }
    return null
}

val LocalTapeBook = staticCompositionLocalOf<TapeBook?> { null }

/** The two colours of a title. They change softly when its artwork turns out to have another one. */
data class TapeColors(val strong: Color, val pale: Color)

@Composable
fun tapeColors(title: String): TapeColors {
    val book = LocalTapeBook.current
    val tape = if (book == null) {
        tapeByName(title)
    } else {
        val known by book.known.collectAsStateWithLifecycle()
        known[title] ?: tapeByName(title)
    }
    val strong by animateColorAsState(tape.strong, label = "strong")
    val pale by animateColorAsState(tape.pale, label = "pale")
    return TapeColors(strong, pale)
}

/** The tape of the title a page is about. */
val LocalTape = compositionLocalOf { TapeColors(Tape.YELLOW.strong, Tape.YELLOW.pale) }
