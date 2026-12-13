package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.pdfreader.domain.model.ThemeMode

private val BookFlowLightColorScheme = lightColorScheme(
    primary = WarmBrownPrimaryLight,
    onPrimary = OnWarmBrownPrimaryLight,
    primaryContainer = WarmBrownContainerLight,
    onPrimaryContainer = OnWarmBrownContainerLight,
    secondary = MutedGoldSecondaryLight,
    onSecondary = OnMutedGoldSecondaryLight,
    secondaryContainer = MutedGoldContainerLight,
    onSecondaryContainer = OnMutedGoldSecondaryContainerLight,
    tertiary = SageOliveTertiaryLight,
    onTertiary = OnSageOliveTertiaryLight,
    tertiaryContainer = SageOliveContainerLight,
    onTertiaryContainer = OnSageOliveContainerLight,
    background = BackgroundLight,
    onBackground = OnBackgroundLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

private val BookFlowDarkColorScheme = darkColorScheme(
    primary = WarmBrownPrimaryDark,
    onPrimary = OnWarmBrownPrimaryDark,
    primaryContainer = WarmBrownContainerDark,
    onPrimaryContainer = OnWarmBrownContainerDark,
    secondary = MutedGoldSecondaryDark,
    onSecondary = OnMutedGoldSecondaryDark,
    secondaryContainer = MutedGoldContainerDark,
    onSecondaryContainer = OnMutedGoldSecondaryContainerDark,
    tertiary = SageOliveTertiaryDark,
    onTertiary = OnSageOliveTertiaryDark,
    tertiaryContainer = SageOliveContainerDark,
    onTertiaryContainer = OnSageOliveContainerDark,
    background = BackgroundDark,
    onBackground = OnBackgroundDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BookFlowTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) BookFlowDarkColorScheme else BookFlowLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content
    )
}

@Composable
fun PdfReaderTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) = BookFlowTheme(themeMode = themeMode, content = content)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) = BookFlowTheme(
    themeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT,
    content = content
)
