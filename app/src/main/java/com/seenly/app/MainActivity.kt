package com.seenly.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seenly.app.domain.model.AppLanguage
import com.seenly.app.domain.model.AppSettings
import com.seenly.app.domain.model.ThemeMode
import com.seenly.app.tracking.Incoming
import com.seenly.app.ui.navigation.SeenlyRoot
import com.seenly.app.ui.theme.SeenlyTheme

class MainActivity : AppCompatActivity() {
    override fun onStart() {
        super.onStart()
        val container = (application as SeenlyApp).container
        container.syncWithPc()
        container.syncWithAccount()
        container.catchUpTracking()
    }

    override fun onStop() {
        super.onStop()
        (application as SeenlyApp).container.saveToAccountLater()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    /** A video opened with Seenly, or a page shared to it. */
    private fun take(intent: Intent) {
        val from = referrer?.takeIf { it.scheme == "android-app" }?.host
        Incoming.read(intent, from)?.let { (application as SeenlyApp).container.incoming.value = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as SeenlyApp).container
        // Opened again from the list of recent apps, Android repeats an old request.
        val again = savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!again) take(intent)

        setContent {
            val settingsState by container.settingsRepository.settings
                .collectAsStateWithLifecycle(initialValue = null)
            val settings: AppSettings? = settingsState
            val darkTheme = when (settings?.themeMode ?: ThemeMode.SYSTEM) {
                ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            val language = settings?.language
            LaunchedEffect(language) {
                if (language == null) return@LaunchedEffect
                val locales = when (language) {
                    AppLanguage.SYSTEM -> LocaleListCompat.getEmptyLocaleList()
                    AppLanguage.ENGLISH -> LocaleListCompat.forLanguageTags("en")
                    AppLanguage.ARABIC -> LocaleListCompat.forLanguageTags("ar")
                }
                if (AppCompatDelegate.getApplicationLocales() != locales) {
                    AppCompatDelegate.setApplicationLocales(locales)
                }
            }

            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val window = (view.context as? Activity)?.window ?: return@SideEffect
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightNavigationBars = !darkTheme
                }
            }

            SeenlyTheme(darkTheme = darkTheme) {
                SeenlyRoot(container = container)
            }
        }
    }
}
