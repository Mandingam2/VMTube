package com.vmtube.app.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.vmtube.app.core.model.AppColorTheme
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.ThemePreference

val LocalThemePalette = staticCompositionLocalOf { paletteFor(AppColorTheme.CRIMSON_PULSE) }
val LocalAdaptiveThemeActive = staticCompositionLocalOf { false }

@Composable
fun VMTubeTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    colorTheme: AppColorTheme = AppColorTheme.CRIMSON_PULSE,
    dynamicColor: Boolean = true,
    adaptivePalette: ColorThemePalette? = null,
    contentMode: ContentMode = ContentMode.YOUTUBE,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themePreference) {
        ThemePreference.SYSTEM -> systemDark
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
    }

    val palette = adaptivePalette ?: paletteFor(colorTheme)
    val isAdaptive = adaptivePalette != null
    val isMusic = contentMode == ContentMode.YOUTUBE_MUSIC
    val targetPrimary = when {
        useDark && isMusic -> palette.primaryMusicDark
        useDark -> palette.primaryYouTubeDark
        isMusic -> palette.primaryMusicLight
        else -> palette.primaryYouTubeLight
    }
    val targetOnPrimary = if (useDark) palette.onPrimaryDark else palette.onPrimaryLight

    val rawScheme = if (dynamicColor && !isAdaptive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        val base = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        base.copy(primary = targetPrimary, onPrimary = targetOnPrimary)
    } else if (useDark) {
        darkColorScheme(
            primary = targetPrimary,
            onPrimary = targetOnPrimary,
            primaryContainer = palette.primaryContainerDark,
            onPrimaryContainer = palette.onPrimaryContainerDark,
            secondary = palette.secondary,
            onSecondary = palette.onPrimaryDark,
            background = palette.darkBg,
            onBackground = DarkOnSurface,
            surface = palette.darkSurface,
            onSurface = DarkOnSurface,
            surfaceVariant = palette.darkSurfaceVariant,
            onSurfaceVariant = DarkOnSurfaceMuted,
            surfaceContainer = palette.darkSurfaceVariant,
            outline = palette.darkOutline
        )
    } else {
        lightColorScheme(
            primary = targetPrimary,
            onPrimary = targetOnPrimary,
            primaryContainer = palette.primaryContainerLight,
            onPrimaryContainer = palette.onPrimaryContainerLight,
            secondary = palette.secondary,
            onSecondary = palette.onPrimaryLight,
            background = palette.lightBg,
            onBackground = LightOnSurface,
            surface = palette.lightSurface,
            onSurface = LightOnSurface,
            surfaceVariant = palette.lightSurfaceVariant,
            onSurfaceVariant = LightOnSurfaceMuted,
            surfaceContainer = palette.lightSurfaceVariant,
            outline = palette.lightOutline
        )
    }

    val colorSpec = tween<androidx.compose.ui.graphics.Color>(durationMillis = if (isAdaptive) 420 else 260)
    val animPrimary by animateColorAsState(rawScheme.primary, animationSpec = colorSpec, label = "themePrimary")
    val animOnPrimary by animateColorAsState(rawScheme.onPrimary, animationSpec = colorSpec, label = "themeOnPrimary")
    val animPrimaryContainer by animateColorAsState(rawScheme.primaryContainer, animationSpec = colorSpec, label = "themePrimaryContainer")
    val animOnPrimaryContainer by animateColorAsState(rawScheme.onPrimaryContainer, animationSpec = colorSpec, label = "themeOnPrimaryContainer")
    val animSecondary by animateColorAsState(rawScheme.secondary, animationSpec = colorSpec, label = "themeSecondary")
    val animBackground by animateColorAsState(rawScheme.background, animationSpec = colorSpec, label = "themeBg")
    val animSurface by animateColorAsState(rawScheme.surface, animationSpec = colorSpec, label = "themeSurface")
    val animSurfaceVariant by animateColorAsState(rawScheme.surfaceVariant, animationSpec = colorSpec, label = "themeSurfaceVar")
    val animSurfaceContainer by animateColorAsState(rawScheme.surfaceContainer, animationSpec = colorSpec, label = "themeSurfaceCont")
    val animOutline by animateColorAsState(rawScheme.outline, animationSpec = colorSpec, label = "themeOutline")

    val animatedScheme = rawScheme.copy(
        primary = animPrimary,
        onPrimary = animOnPrimary,
        primaryContainer = animPrimaryContainer,
        onPrimaryContainer = animOnPrimaryContainer,
        secondary = animSecondary,
        background = animBackground,
        surface = animSurface,
        surfaceVariant = animSurfaceVariant,
        surfaceContainer = animSurfaceContainer,
        outline = animOutline
    )

    CompositionLocalProvider(
        LocalThemePalette provides palette,
        LocalAdaptiveThemeActive provides isAdaptive
    ) {
        MaterialTheme(
            colorScheme = animatedScheme,
            typography = Typography,
            content = content
        )
    }
}
