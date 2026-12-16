package com.vmtube.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.vmtube.app.core.model.AppColorTheme

val YouTubeRed = Color(0xFFFF1F38)
val YouTubeRedContainerDark = Color(0xFF4B0C15)
val YouTubeRedContainerLight = Color(0xFFFFD9DC)

val MusicMagenta = Color(0xFFFF3D6E)
val MusicContainerDark = Color(0xFF4A0E24)
val MusicContainerLight = Color(0xFFFFD9E3)

val DarkBg = Color(0xFF0B0C10)
val DarkSurface = Color(0xFF14161D)
val DarkSurfaceVariant = Color(0xFF1E222D)
val DarkOnSurface = Color(0xFFF3F4F8)
val DarkOnSurfaceMuted = Color(0xFFA0A7B8)
val DarkOutline = Color(0xFF2D3342)

val LightBg = Color(0xFFF8F9FC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFEEF1F6)
val LightOnSurface = Color(0xFF14171F)
val LightOnSurfaceMuted = Color(0xFF5D6475)
val LightOutline = Color(0xFFD6DCE8)

val SuccessGreen = Color(0xFF22C55E)
val WarningAmber = Color(0xFFF59E0B)
val InfoBlue = Color(0xFF3B82F6)

data class ColorThemePalette(
    val theme: AppColorTheme,
    val primaryYouTubeDark: Color,
    val primaryMusicDark: Color,
    val onPrimaryDark: Color,
    val primaryYouTubeLight: Color,
    val primaryMusicLight: Color,
    val onPrimaryLight: Color,
    val primaryContainerDark: Color,
    val onPrimaryContainerDark: Color,
    val primaryContainerLight: Color,
    val onPrimaryContainerLight: Color,
    val secondary: Color,
    val darkBg: Color,
    val darkSurface: Color,
    val darkSurfaceVariant: Color,
    val darkOutline: Color,
    val lightBg: Color,
    val lightSurface: Color,
    val lightSurfaceVariant: Color,
    val lightOutline: Color,
    val previewStart: Color,
    val previewEnd: Color
)

private val CrimsonPulsePalette = ColorThemePalette(
    theme = AppColorTheme.CRIMSON_PULSE,
    primaryYouTubeDark = YouTubeRed,
    primaryMusicDark = MusicMagenta,
    onPrimaryDark = Color.White,
    primaryYouTubeLight = Color(0xFFE11D48),
    primaryMusicLight = Color(0xFFE11D64),
    onPrimaryLight = Color.White,
    primaryContainerDark = YouTubeRedContainerDark,
    onPrimaryContainerDark = Color(0xFFFFD9DF),
    primaryContainerLight = YouTubeRedContainerLight,
    onPrimaryContainerLight = Color(0xFF41000D),
    secondary = InfoBlue,
    darkBg = DarkBg,
    darkSurface = DarkSurface,
    darkSurfaceVariant = DarkSurfaceVariant,
    darkOutline = DarkOutline,
    lightBg = LightBg,
    lightSurface = LightSurface,
    lightSurfaceVariant = LightSurfaceVariant,
    lightOutline = LightOutline,
    previewStart = Color(0xFFFF1F38),
    previewEnd = Color(0xFFFF3D6E)
)

private val AmethystVibePalette = ColorThemePalette(
    theme = AppColorTheme.AMETHYST_VIBE,
    primaryYouTubeDark = Color(0xFFA238FF),
    primaryMusicDark = Color(0xFFC054FF),
    onPrimaryDark = Color.White,
    primaryYouTubeLight = Color(0xFF7C1FFF),
    primaryMusicLight = Color(0xFF9F2FFF),
    onPrimaryLight = Color.White,
    primaryContainerDark = Color(0xFF341459),
    onPrimaryContainerDark = Color(0xFFF0DCFF),
    primaryContainerLight = Color(0xFFECD9FF),
    onPrimaryContainerLight = Color(0xFF2B0052),
    secondary = Color(0xFFFF5CA8),
    darkBg = Color(0xFF0B0714),
    darkSurface = Color(0xFF150F24),
    darkSurfaceVariant = Color(0xFF211836),
    darkOutline = Color(0xFF392B57),
    lightBg = Color(0xFFF8F5FF),
    lightSurface = Color(0xFFFFFFFF),
    lightSurfaceVariant = Color(0xFFEDE6FA),
    lightOutline = Color(0xFFD7CAE8),
    previewStart = Color(0xFF8B2CF5),
    previewEnd = Color(0xFFE048B8)
)

private val OceanNeonPalette = ColorThemePalette(
    theme = AppColorTheme.OCEAN_NEON,
    primaryYouTubeDark = Color(0xFF0EA5E9),
    primaryMusicDark = Color(0xFF0D9488),
    onPrimaryDark = Color.White,
    primaryYouTubeLight = Color(0xFF0284C7),
    primaryMusicLight = Color(0xFF0F766E),
    onPrimaryLight = Color.White,
    primaryContainerDark = Color(0xFF0B3552),
    onPrimaryContainerDark = Color(0xFFD2F0FF),
    primaryContainerLight = Color(0xFFD2EEFF),
    onPrimaryContainerLight = Color(0xFF00263D),
    secondary = Color(0xFF38BDF8),
    darkBg = Color(0xFF070E18),
    darkSurface = Color(0xFF0F1B2B),
    darkSurfaceVariant = Color(0xFF17283D),
    darkOutline = Color(0xFF273F5C),
    lightBg = Color(0xFFF3F9FD),
    lightSurface = Color(0xFFFFFFFF),
    lightSurfaceVariant = Color(0xFFE3F0F8),
    lightOutline = Color(0xFFC5DCEB),
    previewStart = Color(0xFF0284C7),
    previewEnd = Color(0xFF06D6A0)
)

private val EmeraldGroovePalette = ColorThemePalette(
    theme = AppColorTheme.EMERALD_GROOVE,
    primaryYouTubeDark = Color(0xFF10B981),
    primaryMusicDark = Color(0xFF059669),
    onPrimaryDark = Color.White,
    primaryYouTubeLight = Color(0xFF059669),
    primaryMusicLight = Color(0xFF047857),
    onPrimaryLight = Color.White,
    primaryContainerDark = Color(0xFF0C3B2B),
    onPrimaryContainerDark = Color(0xFFCFFCEB),
    primaryContainerLight = Color(0xFFCFF7E8),
    onPrimaryContainerLight = Color(0xFF00291B),
    secondary = Color(0xFF34D399),
    darkBg = Color(0xFF07110D),
    darkSurface = Color(0xFF10201A),
    darkSurfaceVariant = Color(0xFF182E25),
    darkOutline = Color(0xFF28473B),
    lightBg = Color(0xFFF3FBF8),
    lightSurface = Color(0xFFFFFFFF),
    lightSurfaceVariant = Color(0xFFE2F3EC),
    lightOutline = Color(0xFFC4E0D4),
    previewStart = Color(0xFF059669),
    previewEnd = Color(0xFF34D399)
)

private val SunsetAmberPalette = ColorThemePalette(
    theme = AppColorTheme.SUNSET_AMBER,
    primaryYouTubeDark = Color(0xFFFF6B2B),
    primaryMusicDark = Color(0xFFE67E00),
    onPrimaryDark = Color.White,
    primaryYouTubeLight = Color(0xFFEA580C),
    primaryMusicLight = Color(0xFFD97706),
    onPrimaryLight = Color.White,
    primaryContainerDark = Color(0xFF4D210B),
    onPrimaryContainerDark = Color(0xFFFFE2D4),
    primaryContainerLight = Color(0xFFFFE0CF),
    onPrimaryContainerLight = Color(0xFF3D1500),
    secondary = Color(0xFFFFB020),
    darkBg = Color(0xFF130B07),
    darkSurface = Color(0xFF20140E),
    darkSurfaceVariant = Color(0xFF2D1D15),
    darkOutline = Color(0xFF4A3124),
    lightBg = Color(0xFFFFF8F2),
    lightSurface = Color(0xFFFFFFFF),
    lightSurfaceVariant = Color(0xFFFAECE2),
    lightOutline = Color(0xFFE6D0C0),
    previewStart = Color(0xFFFF5E2B),
    previewEnd = Color(0xFFFFB020)
)

private val RoseVelvetPalette = ColorThemePalette(
    theme = AppColorTheme.ROSE_VELVET,
    primaryYouTubeDark = Color(0xFFF43F5E),
    primaryMusicDark = Color(0xFFEC4899),
    onPrimaryDark = Color.White,
    primaryYouTubeLight = Color(0xFFE11D48),
    primaryMusicLight = Color(0xFFDB2777),
    onPrimaryLight = Color.White,
    primaryContainerDark = Color(0xFF4F132E),
    onPrimaryContainerDark = Color(0xFFFFD9EA),
    primaryContainerLight = Color(0xFFFFD9EA),
    onPrimaryContainerLight = Color(0xFF420022),
    secondary = Color(0xFFF472B6),
    darkBg = Color(0xFF130910),
    darkSurface = Color(0xFF21111C),
    darkSurfaceVariant = Color(0xFF2E1828),
    darkOutline = Color(0xFF4A2A41),
    lightBg = Color(0xFFFFF5F8),
    lightSurface = Color(0xFFFFFFFF),
    lightSurfaceVariant = Color(0xFFFCE7F0),
    lightOutline = Color(0xFFE8C8D7),
    previewStart = Color(0xFFF43F5E),
    previewEnd = Color(0xFFEC4899)
)

private val MidnightMonoPalette = ColorThemePalette(
    theme = AppColorTheme.MIDNIGHT_MONO,
    primaryYouTubeDark = Color(0xFFF2F4F8),
    primaryMusicDark = Color(0xFFE2E6F0),
    onPrimaryDark = Color(0xFF0F1117),
    primaryYouTubeLight = Color(0xFF181A20),
    primaryMusicLight = Color(0xFF2B2F3A),
    onPrimaryLight = Color.White,
    primaryContainerDark = Color(0xFF272B36),
    onPrimaryContainerDark = Color(0xFFFFFFFF),
    primaryContainerLight = Color(0xFFE1E4EC),
    onPrimaryContainerLight = Color(0xFF111318),
    secondary = Color(0xFF9CA3AF),
    darkBg = Color(0xFF000000),
    darkSurface = Color(0xFF101216),
    darkSurfaceVariant = Color(0xFF1A1D24),
    darkOutline = Color(0xFF2C313D),
    lightBg = Color(0xFFFAFAFC),
    lightSurface = Color(0xFFFFFFFF),
    lightSurfaceVariant = Color(0xFFEDEEF3),
    lightOutline = Color(0xFFD2D6E0),
    previewStart = Color(0xFF111318),
    previewEnd = Color(0xFF8B92A5)
)

fun paletteFor(theme: AppColorTheme): ColorThemePalette = when (theme) {
    AppColorTheme.CRIMSON_PULSE -> CrimsonPulsePalette
    AppColorTheme.AMETHYST_VIBE -> AmethystVibePalette
    AppColorTheme.OCEAN_NEON -> OceanNeonPalette
    AppColorTheme.EMERALD_GROOVE -> EmeraldGroovePalette
    AppColorTheme.SUNSET_AMBER -> SunsetAmberPalette
    AppColorTheme.ROSE_VELVET -> RoseVelvetPalette
    AppColorTheme.MIDNIGHT_MONO -> MidnightMonoPalette
}
