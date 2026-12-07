package com.vmtube.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.ThemePreference

@Composable
fun VMTubeTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    dynamicColor: Boolean = true,
    contentMode: ContentMode = ContentMode.YOUTUBE,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themePreference) {
        ThemePreference.SYSTEM -> systemDark
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
    }

    val isMusic = contentMode == ContentMode.YOUTUBE_MUSIC
    val primaryColor = if (isMusic) MusicMagenta else YouTubeRed
    val primaryContainerDark = if (isMusic) MusicContainerDark else YouTubeRedContainerDark
    val primaryContainerLight = if (isMusic) MusicContainerLight else YouTubeRedContainerLight

    val colorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        val base = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        base.copy(primary = primaryColor, onPrimary = Color.White)
    } else if (useDark) {
        darkColorScheme(
            primary = primaryColor,
            onPrimary = Color.White,
            primaryContainer = primaryContainerDark,
            onPrimaryContainer = Color(0xFFFFD9DF),
            secondary = InfoBlue,
            onSecondary = Color.White,
            background = DarkBg,
            onBackground = DarkOnSurface,
            surface = DarkSurface,
            onSurface = DarkOnSurface,
            surfaceVariant = DarkSurfaceVariant,
            onSurfaceVariant = DarkOnSurfaceMuted,
            surfaceContainer = DarkSurfaceVariant,
            outline = DarkOutline
        )
    } else {
        lightColorScheme(
            primary = primaryColor,
            onPrimary = Color.White,
            primaryContainer = primaryContainerLight,
            onPrimaryContainer = Color(0xFF41000D),
            secondary = InfoBlue,
            onSecondary = Color.White,
            background = LightBg,
            onBackground = LightOnSurface,
            surface = LightSurface,
            onSurface = LightOnSurface,
            surfaceVariant = LightSurfaceVariant,
            onSurfaceVariant = LightOnSurfaceMuted,
            surfaceContainer = LightSurfaceVariant,
            outline = LightOutline
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
