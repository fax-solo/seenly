package com.seenly.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val SeenlyDarkColorScheme = darkColorScheme(
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    primary = DarkOnBackground,
    onPrimary = DarkBackground,
    primaryContainer = DarkSurfaceContainerHighest,
    onPrimaryContainer = DarkOnBackground,
    secondary = DarkOnSurfaceVariant,
    onSecondary = DarkBackground,
    secondaryContainer = DarkSurfaceContainerHigh,
    onSecondaryContainer = DarkOnBackground,
    tertiary = DarkOnBackground,
    onTertiary = DarkBackground,
    tertiaryContainer = DarkSurfaceContainerHighest,
    onTertiaryContainer = DarkOnBackground,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
    surface = DarkBackground,
    onSurface = DarkOnBackground,
    surfaceVariant = DarkSurfaceContainerHigh,
    surfaceTint = DarkOnBackground,
    inverseSurface = DarkOnBackground,
    inverseOnSurface = DarkBackground,
    inversePrimary = DarkBackground,
)

private val SeenlyLightColorScheme = lightColorScheme(
    background = LightBackground,
    onBackground = LightOnBackground,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    primary = LightOnBackground,
    onPrimary = LightBackground,
    primaryContainer = LightSurfaceContainerHighest,
    onPrimaryContainer = LightOnBackground,
    secondary = LightOnSurfaceVariant,
    onSecondary = LightBackground,
    secondaryContainer = LightSurfaceContainerHigh,
    onSecondaryContainer = LightOnBackground,
    tertiary = LightOnBackground,
    onTertiary = LightBackground,
    tertiaryContainer = LightSurfaceContainerHighest,
    onTertiaryContainer = LightOnBackground,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
    surface = LightBackground,
    onSurface = LightOnBackground,
    surfaceVariant = LightSurfaceContainerHigh,
    surfaceTint = LightOnBackground,
    inverseSurface = LightOnBackground,
    inverseOnSurface = LightBackground,
    inversePrimary = LightBackground,
)

private val SeenlyShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

/** Spacing tokens used consistently across the app. */
data class Spacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
)

val LocalSpacing = staticCompositionLocalOf { Spacing() }

/** Whether Seenly's own dark theme is on; it can differ from the phone's setting. */
val LocalDarkTheme = staticCompositionLocalOf { true }

@Composable
fun SeenlyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) SeenlyDarkColorScheme else SeenlyLightColorScheme
    CompositionLocalProvider(
        LocalSpacing provides Spacing(),
        LocalDarkTheme provides darkTheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SeenlyTypography,
            shapes = SeenlyShapes,
            content = content,
        )
    }
}
