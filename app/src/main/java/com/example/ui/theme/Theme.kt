package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class SemanticColors(
    val cardBorder: Color,
    val healthy: Color,
    val healthyContainer: Color,
    val moderate: Color,
    val moderateContainer: Color,
    val heavy: Color,
    val heavyContainer: Color,
    val cpuAccent: Color,
    val cpuContainer: Color,
    val storageAccent: Color,
    val storageContainer: Color,
    val trackBackground: Color
)

private val LightSemanticColors = SemanticColors(
    cardBorder = LightBorder,
    healthy = StatusHealthyLight,
    healthyContainer = StatusHealthyContainerLight,
    moderate = StatusModerateLight,
    moderateContainer = StatusModerateContainerLight,
    heavy = StatusHeavyLight,
    heavyContainer = StatusHeavyContainerLight,
    cpuAccent = StatusCpuLight,
    cpuContainer = StatusCpuContainerLight,
    storageAccent = StatusStorageLight,
    storageContainer = StatusStorageContainerLight,
    trackBackground = Color(0xFFE1ECE9)
)

private val DarkSemanticColors = SemanticColors(
    cardBorder = DarkBorder,
    healthy = StatusHealthyDark,
    healthyContainer = StatusHealthyContainerDark,
    moderate = StatusModerateDark,
    moderateContainer = StatusModerateContainerDark,
    heavy = StatusHeavyDark,
    heavyContainer = StatusHeavyContainerDark,
    cpuAccent = StatusCpuDark,
    cpuContainer = StatusCpuContainerDark,
    storageAccent = StatusStorageDark,
    storageContainer = StatusStorageContainerDark,
    trackBackground = Color(0xFF20332F)
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = LightBorder,
    error = StatusHeavyLight,
    errorContainer = StatusHeavyContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = StatusHeavyDark,
    errorContainer = StatusHeavyContainerDark
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

object TinhGonTheme {
    val semantic: SemanticColors
        @Composable get() = LocalSemanticColors.current
}

@Composable
fun TinhGonAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semantic = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalSemanticColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
