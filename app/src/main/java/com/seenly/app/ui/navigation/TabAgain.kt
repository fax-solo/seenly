package com.seenly.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.MutableSharedFlow

/** Carries a tap on the tab that is already open to its page. */
val LocalTabAgain = compositionLocalOf { MutableSharedFlow<Unit>() }

/** Tapping the open tab once more goes back to the top of its page. */
@Composable
fun OnTabAgain(toTop: suspend () -> Unit) {
    val taps = LocalTabAgain.current
    val latest by rememberUpdatedState(toTop)
    LaunchedEffect(taps) { taps.collect { latest() } }
}
