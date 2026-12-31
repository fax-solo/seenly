package com.seenly.app.ui.theme

import androidx.compose.ui.graphics.Color

// The app itself is black and white. All colour comes from the titles: see Tape.

/** Text on every tape, and the dark page. */
val Ink = Color(0xFF101114)

/** Text over artwork, which is always shaded dark, in both themes. */
val OnArtwork = Color(0xFFFFFFFF)
val OnArtworkQuiet = Color(0xFFD9DCE2)
val ArtworkShade = Ink

// Dark scheme
val DarkBackground = Ink
val DarkOnBackground = Color(0xFFFFFFFF)
val DarkSurfaceContainerLowest = Color(0xFF0A0B0D)
val DarkSurfaceContainerLow = Color(0xFF191B1F)
val DarkSurfaceContainer = Color(0xFF212329)
val DarkSurfaceContainerHigh = Color(0xFF2B2E35)
val DarkSurfaceContainerHighest = Color(0xFF33363E)
val DarkOnSurfaceVariant = Color(0xFFA9AEB8)
val DarkOutline = Color(0xFF737884)
val DarkOutlineVariant = Color(0xFF33363E)
val DarkError = Color(0xFFFF9C94)
val DarkOnError = Color(0xFF4A0905)
val DarkErrorContainer = Color(0xFF6E1B14)
val DarkOnErrorContainer = Color(0xFFFFDAD6)

// Light scheme
val LightBackground = Color(0xFFFFFFFF)
val LightOnBackground = Ink
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF5F6F8)
val LightSurfaceContainer = Color(0xFFECEEF1)
val LightSurfaceContainerHigh = Color(0xFFE2E5EA)
val LightSurfaceContainerHighest = Color(0xFFD5D8DE)
val LightOnSurfaceVariant = Color(0xFF565A63)
val LightOutline = Color(0xFF737884)
val LightOutlineVariant = Color(0xFFD5D8DE)
val LightError = Color(0xFFB3261E)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFFDAD6)
val LightOnErrorContainer = Color(0xFF410E0B)
