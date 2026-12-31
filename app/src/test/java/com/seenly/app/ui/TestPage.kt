package com.seenly.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.seenly.app.AppContainer
import com.seenly.app.domain.repository.SettingsRepository
import com.seenly.app.ui.theme.SeenlyTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** One page of the app on its own, which can be ended in the order Android does it. */
class TestPage(private val compose: ComposeContentTestRule, private val container: AppContainer) : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()

    fun show(page: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalViewModelStoreOwner provides this) { SeenlyTheme(darkTheme = true) { page() } }
    }

    /** Pages save on the main thread, which only runs in a test while the screen is waited for. */
    fun until(isSo: () -> Boolean) = compose.waitUntil(WAIT) { compose.waitForIdle(); isSo() }

    /** First the view models, then the database. Settings are shared by every test in a process, so [reset] them. */
    fun end(reset: suspend SettingsRepository.() -> Unit = {}) {
        val done = CoroutineScope(Dispatchers.IO).launch { container.settingsRepository.reset() }
        until { done.isCompleted }
        compose.runOnUiThread { viewModelStore.clear() }
        container.database.close()
    }

    private companion object {
        const val WAIT = 15_000L
    }
}
