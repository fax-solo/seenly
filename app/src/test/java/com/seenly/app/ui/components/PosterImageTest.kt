package com.seenly.app.ui.components

import android.app.Application
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ColorImage
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import com.seenly.app.ui.theme.SeenlyTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** An episode's picture gives way to the series' own when it is missing or does not load. */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PosterImageTest {

    @get:Rule
    val compose = createComposeRule()

    private val asked = CopyOnWriteArrayList<String>()

    @After
    fun reset() = SingletonImageLoader.reset()

    private fun show(url: String?, broken: Set<String> = emptySet()): List<String> {
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(ApplicationProvider.getApplicationContext<Application>()).components {
                add(
                    Interceptor { chain ->
                        val address = chain.request.data as String
                        if (address !in asked) asked += address
                        if (address in broken) {
                            ErrorResult(null, chain.request, IllegalStateException("404"))
                        } else {
                            SuccessResult(ColorImage(), chain.request, DataSource.NETWORK)
                        }
                    },
                )
            }.build(),
        )
        compose.setContent {
            SeenlyTheme { PosterImage(url, null, Modifier.size(84.dp, 58.dp), otherwise = listOf(null, "wide", "poster")) }
        }
        compose.waitUntil(10_000) { asked.isNotEmpty() && asked.last() !in broken }
        compose.waitForIdle()
        return asked
    }

    @Test
    fun `the episode's own picture comes first`() = assertEquals(listOf("still"), show("still"))

    @Test
    fun `without one the series' picture is shown`() = assertEquals(listOf("wide"), show(null))

    @Test
    fun `pictures that do not load are passed over`() =
        assertEquals(listOf("still", "wide", "poster"), show("still", broken = setOf("still", "wide")))
}
