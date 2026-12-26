@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.vmtube.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vmtube.app.BuildConfig
import com.vmtube.app.core.i18n.AppStrings
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.AppColorTheme
import com.vmtube.app.core.model.AppSettings
import com.vmtube.app.core.model.AudioFormat
import com.vmtube.app.core.model.DiscordRpcUiState
import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.EngineState
import com.vmtube.app.core.model.HistorySyncMode
import com.vmtube.app.core.model.RecommendationMode
import com.vmtube.app.core.model.SponsorBlockCategory
import com.vmtube.app.core.model.SponsorBlockSkipMode
import com.vmtube.app.core.model.ThemePreference
import com.vmtube.app.core.model.VMTubeSyncUiState
import com.vmtube.app.core.model.VideoContainer
import com.vmtube.app.data.network.AppUpdateStatus
import com.vmtube.app.data.network.AppUpdateUiState
import com.vmtube.app.tv.TvAccountPairingServer
import com.vmtube.app.tv.TvPairDeepLink
import com.vmtube.app.tv.TvPairScope
import com.vmtube.app.ui.components.TvCastInstallGuide
import com.vmtube.app.ui.theme.LocalThemePalette
import com.vmtube.app.ui.theme.SuccessGreen
import com.vmtube.app.ui.theme.paletteFor
import java.text.DateFormat
import java.text.Normalizer
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class SettingsCategory {
    APPEARANCE,
    PLAYER,
    DOWNLOADS,
    ACCOUNTS,
    CAST_TV,
    SYSTEM
}

internal data class SettingsSearchEntry(
    val category: SettingsCategory,
    val title: String,
    val subtitle: String,
    val keywords: String
)

private val COMBINING_MARKS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

internal fun normalizeSettingsQuery(text: String): String {
    val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
    return COMBINING_MARKS_REGEX.replace(decomposed, "")
        .lowercase(Locale.ROOT)
        .trim()
}

internal fun filterSettingsSearchEntries(
    query: String,
    entries: List<SettingsSearchEntry>
): List<SettingsSearchEntry> {
    val tokens = normalizeSettingsQuery(query)
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return emptyList()
    return entries.filter { entry ->
        val haystack = normalizeSettingsQuery("${entry.title} ${entry.subtitle} ${entry.keywords}")
        tokens.all { token -> haystack.contains(token) }
    }
}

internal fun buildSettingsSearchEntries(strings: AppStrings): List<SettingsSearchEntry> = listOf(
    SettingsSearchEntry(
        category = SettingsCategory.APPEARANCE,
        title = strings.languageLabel,
        subtitle = "${strings.languageFr} • ${strings.languageEn}",
        keywords = "langue language francais english fr en"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.APPEARANCE,
        title = strings.themeLabel,
        subtitle = "${strings.themeSystem} • ${strings.themeDark} • ${strings.themeLight}",
        keywords = "theme sombre clair systeme dark light mode"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.APPEARANCE,
        title = strings.colorThemeLabel,
        subtitle = strings.colorThemeHint,
        keywords = "couleurs color palette crimson amethyst ocean emerald sunset rose midnight theme"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.APPEARANCE,
        title = strings.adaptiveThemeLabel,
        subtitle = strings.adaptiveThemeDesc,
        keywords = "adaptatif adaptive pochette miniature artwork cover couleur theme"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.APPEARANCE,
        title = strings.animatedPlayerBgLabel,
        subtitle = strings.animatedPlayerBgDesc,
        keywords = "fond anime animated background apple music degrade player"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.APPEARANCE,
        title = strings.dynamicColorLabel,
        subtitle = strings.settingsAppearanceSection,
        keywords = "dynamic color material you couleurs dynamiques wallpaper"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.PLAYER,
        title = strings.settingsAutoplayLabel,
        subtitle = strings.settingsAutoplayDesc,
        keywords = "autoplay lecture auto file similaire queue suggestions"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.PLAYER,
        title = strings.previewVideoQualityLabel,
        subtitle = strings.settingsPlayerPlaybackSection,
        keywords = "qualite video streaming lecteur 2160 1440 1080 720 480 360"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.PLAYER,
        title = strings.previewAudioQualityLabel,
        subtitle = strings.settingsPlayerPlaybackSection,
        keywords = "qualite audio streaming musique lecteur"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.PLAYER,
        title = strings.preloadNextLabel,
        subtitle = strings.settingsPlayerPlaybackSection,
        keywords = "prechargement preload buffer suivant next"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.PLAYER,
        title = strings.crossfadeLabel,
        subtitle = strings.crossfadeHint,
        keywords = "crossfade fondu transition fluide audio"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.PLAYER,
        title = strings.settingsSponsorBlockSection,
        subtitle = strings.sponsorBlockEnableLabel,
        keywords = "sponsorblock sponsor intro outro auto-promo interaction"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.PLAYER,
        title = strings.settingsLyricsSection,
        subtitle = strings.musixmatchApiKeyDesc,
        keywords = "paroles lyrics musixmatch api richsync lrc"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.DOWNLOADS,
        title = strings.currentFolderLabel,
        subtitle = strings.defaultPublicFoldersLabel,
        keywords = "dossier folder stockage storage emplacement telechargement"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.DOWNLOADS,
        title = strings.askLocationEveryTime,
        subtitle = strings.askFormatQualityEveryTime,
        keywords = "toujours demander ask location format quality telechargement"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.DOWNLOADS,
        title = strings.allowMobileDataDownloadsLabel,
        subtitle = strings.allowMobileDataDownloadsDesc,
        keywords = "donnees mobiles mobile data 4g 5g wifi telechargement"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.DOWNLOADS,
        title = strings.downloadProtectionTitle,
        subtitle = "${strings.downloadProtectionMusicLabel} • ${strings.downloadProtectionVideoLabel}",
        keywords = "protege protected protection musique video album galerie masque hidden"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.DOWNLOADS,
        title = strings.defaultDownloadPrefsTitle,
        subtitle = "${strings.defaultDownloadModeLabel} • ${strings.containerLabel} • ${strings.audioFormatLabel}",
        keywords = "formats resolution container bitrate mp3 mp4 flac opus m4a webm metadata thumbnail subs paroles telechargement"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.DOWNLOADS,
        title = strings.settingsDownloadSpeedSection,
        subtitle = "${strings.maxConcurrentDownloadsLabel} • ${strings.concurrentFragmentsLabel}",
        keywords = "vitesse speed simultanes concurrent fragments 429 telechargement"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.ACCOUNTS,
        title = strings.settingsVMTubeAccountSection,
        subtitle = strings.vmtubeAccountSubtitleDisconnected,
        keywords = "vmtube compte cloud sync supabase tv appareils handoff"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.ACCOUNTS,
        title = strings.settingsGoogleSection,
        subtitle = strings.googleLocalModeDesc,
        keywords = "google compte account connexion sync playlists"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.ACCOUNTS,
        title = "${strings.historySyncModeLabel} • ${strings.recoModeLabel}",
        subtitle = strings.historySyncBothDesc,
        keywords = "historique history recommandations feed sync"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.ACCOUNTS,
        title = strings.privateBrowsingLabel,
        subtitle = strings.privateBrowsingDesc,
        keywords = "navigation privee private browsing incognito"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.ACCOUNTS,
        title = strings.settingsDiscordSection,
        subtitle = strings.discordRpcInPrivateDesc,
        keywords = "discord rpc rich presence activite statut prive private"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.CAST_TV,
        title = strings.castTvInstallSection,
        subtitle = strings.castTvInstallSubtitle,
        keywords = "cast tv chromecast android google fire downloader aftvnews 3565918 apk"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.SYSTEM,
        title = strings.settingsUpdatesSection,
        subtitle = strings.updateSourceDesc,
        keywords = "mise a jour update version github izzyondroid codeberg apk"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.SYSTEM,
        title = "${strings.ytdlpStatusLabel} & ${strings.ffmpegStatusLabel}",
        subtitle = strings.settingsMaintenanceSection,
        keywords = "yt-dlp ytdlp ffmpeg moteur engine cache maintenance"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.SYSTEM,
        title = strings.viewLogsBtn,
        subtitle = strings.settingsMaintenanceSection,
        keywords = "journaux logs crashs diagnostics"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.SYSTEM,
        title = strings.defaultLinksTitle,
        subtitle = strings.defaultLinksDesc,
        keywords = "liens par defaut default links ouvrir youtube youtu.be"
    ),
    SettingsSearchEntry(
        category = SettingsCategory.SYSTEM,
        title = strings.backgroundLoadingTitle,
        subtitle = strings.backgroundLoadingDesc,
        keywords = "arriere-plan background batterie battery miui hyperos optimisation chargement veille"
    )
)

private fun categoryIcon(category: SettingsCategory): ImageVector = when (category) {
    SettingsCategory.APPEARANCE -> Icons.Rounded.Palette
    SettingsCategory.PLAYER -> Icons.Rounded.PlayCircleOutline
    SettingsCategory.DOWNLOADS -> Icons.Rounded.Download
    SettingsCategory.ACCOUNTS -> Icons.Rounded.ManageAccounts
    SettingsCategory.CAST_TV -> Icons.Rounded.Cast
    SettingsCategory.SYSTEM -> Icons.Rounded.SystemUpdate
}

private fun categoryTitle(category: SettingsCategory, strings: AppStrings): String = when (category) {
    SettingsCategory.APPEARANCE -> strings.settingsCatAppearanceTitle
    SettingsCategory.PLAYER -> strings.settingsCatPlayerTitle
    SettingsCategory.DOWNLOADS -> strings.settingsCatDownloadsTitle
    SettingsCategory.ACCOUNTS -> strings.settingsCatAccountsTitle
    SettingsCategory.CAST_TV -> strings.settingsCatCastTvTitle
    SettingsCategory.SYSTEM -> strings.settingsCatSystemTitle
}

private fun categorySubtitle(category: SettingsCategory, strings: AppStrings): String = when (category) {
    SettingsCategory.APPEARANCE -> strings.settingsCatAppearanceSubtitle
    SettingsCategory.PLAYER -> strings.settingsCatPlayerSubtitle
    SettingsCategory.DOWNLOADS -> strings.settingsCatDownloadsSubtitle
    SettingsCategory.ACCOUNTS -> strings.settingsCatAccountsSubtitle
    SettingsCategory.CAST_TV -> strings.settingsCatCastTvSubtitle
    SettingsCategory.SYSTEM -> strings.settingsCatSystemSubtitle
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    engineState: EngineState,
    updateState: AppUpdateUiState,
    discordState: DiscordRpcUiState = DiscordRpcUiState(),
    vmtubeSyncState: VMTubeSyncUiState = VMTubeSyncUiState(),
    bottomPadding: Dp,
    onVMTubeSignIn: (String, String) -> Unit = { _, _ -> },
    onVMTubeSignUp: (String, String) -> Unit = { _, _ -> },
    onVMTubeSignOut: () -> Unit = {},
    onVMTubeSyncNow: () -> Unit = {},
    onVMTubeSessionSyncEnabledChange: (Boolean) -> Unit = {},
    onVMTubeAdoptCloudSession: () -> Unit = {},
    onVMTubeOpenTvApproveDialog: () -> Unit = {},
    onOpenTvAccountTransferDialog: () -> Unit = {},
    onSignInGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit,
    onSyncGoogleNow: () -> Unit,
    onHistorySyncModeChange: (HistorySyncMode) -> Unit,
    onRecommendationModeChange: (RecommendationMode) -> Unit,
    onAutoplayChange: (Boolean) -> Unit,
    onPrivateBrowsingChange: (Boolean) -> Unit = {},
    onConnectDiscord: () -> Unit = {},
    onDisconnectDiscord: () -> Unit = {},
    onDiscordRpcEnabledChange: (Boolean) -> Unit = {},
    onDiscordRpcInPrivateModeChange: (Boolean) -> Unit = {},
    onPickDownloadFolder: () -> Unit,
    onResetDownloadFolder: () -> Unit = {},
    onAskLocationChange: (Boolean) -> Unit,
    onAskFormatQualityChange: (Boolean) -> Unit,
    onAllowMobileDataDownloadsChange: (Boolean) -> Unit = {},
    onProtectedAudioDownloadsChange: (Boolean) -> Unit = {},
    onProtectedVideoDownloadsChange: (Boolean) -> Unit = {},
    onUpdateDefaultFormats: (
        mode: DownloadMode,
        videoContainer: VideoContainer,
        videoQuality: Int,
        audioFormat: AudioFormat,
        audioBitrate: String,
        embedMetadata: Boolean,
        embedThumbnail: Boolean,
        embedSubs: Boolean
    ) -> Unit,
    onDefaultDownloadLyricsChange: (Boolean) -> Unit,
    onLanguageChange: (String) -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onColorThemeChange: (AppColorTheme) -> Unit,
    onAdaptiveThemeChange: (Boolean) -> Unit = {},
    onAnimatedPlayerBackgroundChange: (Boolean) -> Unit = {},
    onDynamicColorChange: (Boolean) -> Unit,
    onMaxConcurrentDownloadsChange: (Int) -> Unit,
    onConcurrentFragmentsChange: (Int) -> Unit,
    onPreviewVideoQualityChange: (String) -> Unit,
    onPreviewAudioQualityChange: (String) -> Unit,
    onPreloadNextSecondsChange: (Int) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit,
    onSponsorBlockEnabledChange: (Boolean) -> Unit,
    onSponsorBlockSkipModeChange: (SponsorBlockSkipMode) -> Unit = {},
    onSponsorBlockAccurateCutChange: (Boolean) -> Unit,
    onToggleSponsorCategory: (SponsorBlockCategory) -> Unit,
    onMusixmatchApiKeyChange: (String?) -> Unit,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    onUpdateSourceUrlChange: (String) -> Unit,
    onCheckUpdatesNow: (String?) -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onUpdateYtDlp: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenDefaultLinksSettings: () -> Unit = {},
    isIgnoringBatteryOptimizations: Boolean = false,
    onOpenBatteryOptimizationSettings: () -> Unit = {}
) {
    val strings = LocalAppStrings.current
    var activeCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    BackHandler(enabled = isSearching || activeCategory != null) {
        if (isSearching) {
            isSearching = false
            searchQuery = ""
        } else {
            activeCategory = null
        }
    }

    val hasAppUpdate = updateState.status == AppUpdateStatus.UPDATE_AVAILABLE ||
        updateState.status == AppUpdateStatus.READY_TO_INSTALL

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                if (isSearching || activeCategory != null) {
                    IconButton(
                        onClick = {
                            if (isSearching) {
                                isSearching = false
                                searchQuery = ""
                            } else {
                                activeCategory = null
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                    }
                }
            },
            title = {
                when {
                    isSearching -> {
                        val focusRequester = remember { FocusRequester() }
                        LaunchedEffect(Unit) {
                            runCatching { focusRequester.requestFocus() }
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                            decorationBox = { inner ->
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = strings.settingsSearchHint,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        )
                    }
                    activeCategory != null -> {
                        Text(
                            text = categoryTitle(activeCategory!!, strings),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    else -> {
                        Text(strings.settingsTitle)
                    }
                }
            },
            actions = {
                if (isSearching) {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = null)
                        }
                    }
                } else {
                    IconButton(onClick = { isSearching = true }) {
                        Icon(Icons.Rounded.Search, contentDescription = strings.settingsSearchHint)
                    }
                }
            }
        )

        if (isSearching && searchQuery.isNotBlank()) {
            val allEntries = remember(strings) { buildSettingsSearchEntries(strings) }
            val matches = remember(searchQuery, allEntries) {
                filterSettingsSearchEntries(searchQuery, allEntries)
            }
            if (matches.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 48.dp, start = 24.dp, end = 24.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Text(
                        text = strings.settingsSearchEmpty,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + 20.dp)
                ) {
                    items(
                        items = matches,
                        key = { "${it.category.name}:${it.title}" }
                    ) { entry ->
                        SettingsSearchResultRow(
                            entry = entry,
                            categoryLabel = categoryTitle(entry.category, strings),
                            onClick = {
                                activeCategory = entry.category
                                isSearching = false
                                searchQuery = ""
                            }
                        )
                    }
                }
            }
        } else {
            AnimatedContent(
                targetState = activeCategory,
                label = "settingsNavigation",
                transitionSpec = {
                    when {
                        targetState != null && initialState == null ->
                            (slideInHorizontally(tween(180)) { it / 4 } + fadeIn(tween(180)))
                                .togetherWith(slideOutHorizontally(tween(180)) { -it / 5 } + fadeOut(tween(140)))
                        targetState == null && initialState != null ->
                            (slideInHorizontally(tween(180)) { -it / 4 } + fadeIn(tween(180)))
                                .togetherWith(slideOutHorizontally(tween(180)) { it / 5 } + fadeOut(tween(140)))
                        else ->
                            fadeIn(tween(150)).togetherWith(fadeOut(tween(120)))
                    }
                }
            ) { target ->
                if (target == null) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + 24.dp)
                    ) {
                        items(SettingsCategory.entries, key = { it.name }) { category ->
                            SettingsCategoryRow(
                                icon = categoryIcon(category),
                                title = categoryTitle(category, strings),
                                subtitle = categorySubtitle(category, strings),
                                badgeText = if (category == SettingsCategory.SYSTEM && hasAppUpdate) {
                                    strings.settingsUpdateBadge
                                } else {
                                    null
                                },
                                onClick = { activeCategory = category }
                            )
                        }
                        item {
                            Text(
                                text = "VMTube v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.padding(top = 16.dp)
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 6.dp,
                            bottom = bottomPadding + 20.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        when (target) {
                            SettingsCategory.APPEARANCE -> {
                                item {
                                    AppearanceSettingsCard(
                                        settings = settings,
                                        onLanguageChange = onLanguageChange,
                                        onThemeChange = onThemeChange,
                                        onColorThemeChange = onColorThemeChange,
                                        onAdaptiveThemeChange = onAdaptiveThemeChange,
                                        onAnimatedPlayerBackgroundChange = onAnimatedPlayerBackgroundChange,
                                        onDynamicColorChange = onDynamicColorChange
                                    )
                                }
                            }
                            SettingsCategory.PLAYER -> {
                                item {
                                    PlayerPlaybackSettingsCard(
                                        settings = settings,
                                        onAutoplayChange = onAutoplayChange,
                                        onPreviewVideoQualityChange = onPreviewVideoQualityChange,
                                        onPreviewAudioQualityChange = onPreviewAudioQualityChange,
                                        onPreloadNextSecondsChange = onPreloadNextSecondsChange,
                                        onCrossfadeSecondsChange = onCrossfadeSecondsChange
                                    )
                                }
                                item {
                                    SponsorBlockSettingsCard(
                                        settings = settings,
                                        onSponsorBlockEnabledChange = onSponsorBlockEnabledChange,
                                        onSponsorBlockSkipModeChange = onSponsorBlockSkipModeChange,
                                        onSponsorBlockAccurateCutChange = onSponsorBlockAccurateCutChange,
                                        onToggleSponsorCategory = onToggleSponsorCategory
                                    )
                                }
                                item {
                                    LyricsSettingsCard(
                                        settings = settings,
                                        onMusixmatchApiKeyChange = onMusixmatchApiKeyChange
                                    )
                                }
                            }
                            SettingsCategory.DOWNLOADS -> {
                                item {
                                    DownloadsStorageSettingsCard(
                                        settings = settings,
                                        onPickDownloadFolder = onPickDownloadFolder,
                                        onResetDownloadFolder = onResetDownloadFolder,
                                        onAskLocationChange = onAskLocationChange,
                                        onAskFormatQualityChange = onAskFormatQualityChange,
                                        onAllowMobileDataDownloadsChange = onAllowMobileDataDownloadsChange,
                                        onProtectedAudioDownloadsChange = onProtectedAudioDownloadsChange,
                                        onProtectedVideoDownloadsChange = onProtectedVideoDownloadsChange,
                                        onUpdateDefaultFormats = onUpdateDefaultFormats,
                                        onDefaultDownloadLyricsChange = onDefaultDownloadLyricsChange
                                    )
                                }
                                item {
                                    DownloadsSpeedSettingsCard(
                                        settings = settings,
                                        onMaxConcurrentDownloadsChange = onMaxConcurrentDownloadsChange,
                                        onConcurrentFragmentsChange = onConcurrentFragmentsChange
                                    )
                                }
                            }
                            SettingsCategory.ACCOUNTS -> {
                                item {
                                    VMTubeAccountSettingsCard(
                                        syncState = vmtubeSyncState,
                                        onSignIn = onVMTubeSignIn,
                                        onSignUp = onVMTubeSignUp,
                                        onSignOut = onVMTubeSignOut,
                                        onSyncNow = onVMTubeSyncNow,
                                        onSessionSyncEnabledChange = onVMTubeSessionSyncEnabledChange,
                                        onAdoptCloudSession = onVMTubeAdoptCloudSession,
                                        onOpenTvApproveDialog = onVMTubeOpenTvApproveDialog
                                    )
                                }
                                item {
                                    GoogleAccountSettingsCard(
                                        settings = settings,
                                        onSignInGoogle = onSignInGoogle,
                                        onSignOutGoogle = onSignOutGoogle,
                                        onSyncGoogleNow = onSyncGoogleNow,
                                        onHistorySyncModeChange = onHistorySyncModeChange,
                                        onRecommendationModeChange = onRecommendationModeChange,
                                        onPrivateBrowsingChange = onPrivateBrowsingChange
                                    )
                                }
                                item {
                                    DiscordSettingsCard(
                                        settings = settings,
                                        discordState = discordState,
                                        onConnectDiscord = onConnectDiscord,
                                        onDisconnectDiscord = onDisconnectDiscord,
                                        onDiscordRpcEnabledChange = onDiscordRpcEnabledChange,
                                        onDiscordRpcInPrivateModeChange = onDiscordRpcInPrivateModeChange
                                    )
                                }
                                item {
                                    SettingsCard(title = strings.mobileTvTransferDialogTitle) {
                                        Text(
                                            text = strings.tvPairLocalOnlySecurityNote,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        OutlinedButton(onClick = onOpenTvAccountTransferDialog) {
                                            Icon(Icons.Rounded.QrCode2, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(strings.mobileSendAccountsToTvBtn)
                                        }
                                    }
                                }
                            }
                            SettingsCategory.CAST_TV -> {
                                item {
                                    SettingsCard(title = strings.castTvInstallSection) {
                                        TvCastInstallGuide()
                                    }
                                }
                            }
                            SettingsCategory.SYSTEM -> {
                                item {
                                    UpdatesSettingsCard(
                                        settings = settings,
                                        updateState = updateState,
                                        onAutoCheckUpdatesChange = onAutoCheckUpdatesChange,
                                        onUpdateSourceUrlChange = onUpdateSourceUrlChange,
                                        onCheckUpdatesNow = onCheckUpdatesNow,
                                        onOpenUpdateDialog = onOpenUpdateDialog
                                    )
                                }
                                item {
                                    MaintenanceSettingsCard(
                                        engineState = engineState,
                                        onUpdateYtDlp = onUpdateYtDlp,
                                        onOpenLogs = onOpenLogs,
                                        onOpenDefaultLinksSettings = onOpenDefaultLinksSettings,
                                        isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                                        onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(20.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!badgeText.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsSearchResultRow(
    entry: SettingsSearchEntry,
    categoryLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = categoryIcon(entry.category),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(16.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$categoryLabel • ${entry.subtitle}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AppearanceSettingsCard(
    settings: AppSettings,
    onLanguageChange: (String) -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onColorThemeChange: (AppColorTheme) -> Unit,
    onAdaptiveThemeChange: (Boolean) -> Unit,
    onAnimatedPlayerBackgroundChange: (Boolean) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    SettingsCard(title = strings.settingsAppearanceSection) {
        Text(strings.languageLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = settings.language == "fr",
                onClick = { onLanguageChange("fr") },
                label = { Text(strings.languageFr) }
            )
            FilterChip(
                selected = settings.language == "en",
                onClick = { onLanguageChange("en") },
                label = { Text(strings.languageEn) }
            )
        }

        Text(strings.themeLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                ThemePreference.SYSTEM to strings.themeSystem,
                ThemePreference.DARK to strings.themeDark,
                ThemePreference.LIGHT to strings.themeLight
            ).forEach { (theme, lbl) ->
                FilterChip(
                    selected = settings.theme == theme,
                    onClick = { onThemeChange(theme) },
                    label = { Text(lbl) }
                )
            }
        }

        Text(strings.colorThemeLabel, style = MaterialTheme.typography.bodySmall)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(AppColorTheme.entries, key = { it.name }) { theme ->
                val pal = paletteFor(theme)
                val isSelected = !settings.dynamicColor && !settings.adaptiveThemeEnabled && settings.colorTheme == theme
                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    },
                    animationSpec = tween(220),
                    label = "swatchBorder"
                )
                Column(
                    modifier = Modifier
                        .width(104.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = borderColor,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onColorThemeChange(theme) }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(pal.previewStart, pal.previewEnd)
                                )
                            )
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.92f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = pal.previewStart,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = strings.colorThemeName(theme),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                    )
                }
            }
        }
        Text(
            text = strings.colorThemeHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val livePalette = LocalThemePalette.current
        Surface(
            color = if (settings.adaptiveThemeEnabled) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = strings.adaptiveThemeLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Switch(
                        checked = settings.adaptiveThemeEnabled,
                        onCheckedChange = onAdaptiveThemeChange
                    )
                }
                Text(
                    text = strings.adaptiveThemeDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (settings.adaptiveThemeEnabled) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(livePalette.previewStart, livePalette.previewEnd)
                                )
                            )
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SettingsSwitchRow(
                label = strings.animatedPlayerBgLabel,
                checked = settings.animatedPlayerBackground,
                onCheckedChange = onAnimatedPlayerBackgroundChange
            )
            Text(
                text = strings.animatedPlayerBgDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsSwitchRow(
            label = strings.dynamicColorLabel,
            checked = settings.dynamicColor,
            onCheckedChange = onDynamicColorChange
        )
    }
}

@Composable
private fun PlayerPlaybackSettingsCard(
    settings: AppSettings,
    onAutoplayChange: (Boolean) -> Unit,
    onPreviewVideoQualityChange: (String) -> Unit,
    onPreviewAudioQualityChange: (String) -> Unit,
    onPreloadNextSecondsChange: (Int) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit
) {
    val strings = LocalAppStrings.current
    SettingsCard(title = strings.settingsPlayerPlaybackSection) {
        SettingsSwitchRow(
            label = strings.settingsAutoplayLabel,
            checked = settings.autoplayEnabled,
            onCheckedChange = onAutoplayChange
        )
        Text(
            text = strings.settingsAutoplayDesc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()

        Text(strings.previewVideoQualityLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("best", "2160", "1440", "1080", "720", "480", "360").forEach { q ->
                FilterChip(
                    selected = settings.previewVideoQuality == q,
                    onClick = { onPreviewVideoQualityChange(q) },
                    label = { Text(if (q == "best") strings.qualityBest else "${q}p") }
                )
            }
        }

        Text(strings.previewAudioQualityLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "best" to strings.qualityBest,
                "medium" to strings.qualityMedium,
                "low" to strings.qualityLow
            ).forEach { (q, lbl) ->
                FilterChip(
                    selected = settings.previewAudioQuality == q,
                    onClick = { onPreviewAudioQualityChange(q) },
                    label = { Text(lbl) }
                )
            }
        }

        HorizontalDivider()

        Text(strings.preloadNextLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppSettings.PRELOAD_NEXT_OPTIONS.forEach { sec ->
                val lbl = when (sec) {
                    0 -> strings.preloadNextOff
                    60 -> strings.preloadNextMinute
                    else -> "${sec}s"
                }
                FilterChip(
                    selected = settings.preloadNextSeconds == sec,
                    onClick = { onPreloadNextSecondsChange(sec) },
                    label = { Text(lbl) }
                )
            }
        }
        Text(
            text = strings.preloadNextHint(settings.preloadNextSeconds, settings.crossfadeSeconds),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.crossfadeLabel, style = MaterialTheme.typography.bodySmall)
            Text(
                text = if (settings.crossfadeSeconds <= 0) {
                    strings.crossfadeOff
                } else {
                    strings.crossfadeSecondsValue(settings.crossfadeSeconds)
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = settings.crossfadeSeconds.toFloat(),
            onValueChange = { onCrossfadeSecondsChange(it.roundToInt()) },
            valueRange = 0f..15f,
            steps = 14,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("0s", "5s", "10s", "15s").forEach { tick ->
                Text(
                    text = tick,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            text = strings.crossfadeHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SponsorBlockSettingsCard(
    settings: AppSettings,
    onSponsorBlockEnabledChange: (Boolean) -> Unit,
    onSponsorBlockSkipModeChange: (SponsorBlockSkipMode) -> Unit,
    onSponsorBlockAccurateCutChange: (Boolean) -> Unit,
    onToggleSponsorCategory: (SponsorBlockCategory) -> Unit
) {
    val strings = LocalAppStrings.current
    SettingsCard(title = strings.settingsSponsorBlockSection) {
        SettingsSwitchRow(
            label = strings.sponsorBlockEnableLabel,
            checked = settings.sponsorBlockEnabled,
            onCheckedChange = onSponsorBlockEnabledChange
        )
        if (settings.sponsorBlockEnabled) {
            Text(
                text = strings.sponsorBlockSkipModeLabel,
                style = MaterialTheme.typography.bodySmall
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = settings.sponsorBlockSkipMode == SponsorBlockSkipMode.AUTO,
                    onClick = { onSponsorBlockSkipModeChange(SponsorBlockSkipMode.AUTO) },
                    label = { Text(strings.sponsorBlockSkipModeAuto) }
                )
                FilterChip(
                    selected = settings.sponsorBlockSkipMode == SponsorBlockSkipMode.MANUAL_PROMPT,
                    onClick = { onSponsorBlockSkipModeChange(SponsorBlockSkipMode.MANUAL_PROMPT) },
                    label = { Text(strings.sponsorBlockSkipModePrompt) }
                )
            }
            SettingsSwitchRow(
                label = strings.sponsorBlockAccurateCutLabel,
                checked = settings.sponsorBlockAccurateCut,
                onCheckedChange = onSponsorBlockAccurateCutChange
            )
            Text(
                text = strings.sponsorBlockCategoriesLabel,
                style = MaterialTheme.typography.bodySmall
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SponsorBlockCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = cat in settings.sponsorBlockCategories,
                        onClick = { onToggleSponsorCategory(cat) },
                        label = { Text(strings.sponsorCategoryLabel(cat)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsSettingsCard(
    settings: AppSettings,
    onMusixmatchApiKeyChange: (String?) -> Unit
) {
    val strings = LocalAppStrings.current
    var apiKeyDraft by remember(settings.musixmatchApiKey) {
        mutableStateOf(settings.musixmatchApiKey.orEmpty())
    }
    SettingsCard(title = strings.settingsLyricsSection) {
        Text(
            text = strings.musixmatchApiKeyDesc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = apiKeyDraft,
            onValueChange = { apiKeyDraft = it },
            label = { Text(strings.musixmatchApiKeyLabel) },
            placeholder = { Text(strings.musixmatchApiKeyHint) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onMusixmatchApiKeyChange(apiKeyDraft.trim()) },
                enabled = apiKeyDraft.trim() != settings.musixmatchApiKey.orEmpty()
            ) {
                Text(strings.saveBtn, maxLines = 1, softWrap = false)
            }
            if (!settings.musixmatchApiKey.isNullOrBlank()) {
                OutlinedButton(
                    onClick = {
                        apiKeyDraft = ""
                        onMusixmatchApiKeyChange(null)
                    }
                ) {
                    Text(strings.clearBtn, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun DownloadsStorageSettingsCard(
    settings: AppSettings,
    onPickDownloadFolder: () -> Unit,
    onResetDownloadFolder: () -> Unit,
    onAskLocationChange: (Boolean) -> Unit,
    onAskFormatQualityChange: (Boolean) -> Unit,
    onAllowMobileDataDownloadsChange: (Boolean) -> Unit,
    onProtectedAudioDownloadsChange: (Boolean) -> Unit,
    onProtectedVideoDownloadsChange: (Boolean) -> Unit,
    onUpdateDefaultFormats: (
        mode: DownloadMode,
        videoContainer: VideoContainer,
        videoQuality: Int,
        audioFormat: AudioFormat,
        audioBitrate: String,
        embedMetadata: Boolean,
        embedThumbnail: Boolean,
        embedSubs: Boolean
    ) -> Unit,
    onDefaultDownloadLyricsChange: (Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    SettingsCard(title = strings.settingsDownloadLocationSection) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column {
                Text(
                    text = strings.currentFolderLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (settings.downloadTreeUri.isNullOrBlank()) {
                        strings.defaultPublicFoldersLabel
                    } else {
                        settings.downloadFolderName
                    },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!settings.downloadTreeUri.isNullOrBlank()) {
                    TextButton(onClick = onResetDownloadFolder) {
                        Text(strings.resetDefaultFolderBtn, maxLines = 1, softWrap = false)
                    }
                }
                OutlinedButton(onClick = onPickDownloadFolder) {
                    Icon(Icons.Rounded.FolderOpen, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.chooseFolderBtn, maxLines = 1, softWrap = false)
                }
            }
        }

        SettingsSwitchRow(
            label = strings.askLocationEveryTime,
            checked = settings.askDownloadLocation,
            onCheckedChange = onAskLocationChange
        )
        SettingsSwitchRow(
            label = strings.askFormatQualityEveryTime,
            checked = settings.askFormatQuality,
            onCheckedChange = onAskFormatQualityChange
        )
        SettingsSwitchRow(
            label = strings.allowMobileDataDownloadsLabel,
            checked = settings.allowMobileDataDownloads,
            onCheckedChange = onAllowMobileDataDownloadsChange
        )
        Text(
            text = strings.allowMobileDataDownloadsDesc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()
        Text(
            text = strings.downloadProtectionTitle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                Icons.Rounded.Audiotrack,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = strings.downloadProtectionMusicLabel,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = !settings.protectedAudioDownloads,
                onClick = { onProtectedAudioDownloadsChange(false) },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                icon = { Icon(Icons.Rounded.LockOpen, null, Modifier.size(16.dp)) }
            ) {
                Text(strings.downloadModeUnprotected, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
            SegmentedButton(
                selected = settings.protectedAudioDownloads,
                onClick = { onProtectedAudioDownloadsChange(true) },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                icon = { Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp)) }
            ) {
                Text(strings.downloadModeProtected, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            text = if (settings.protectedAudioDownloads) {
                strings.protectedAudioDescOn
            } else {
                strings.protectedAudioDescOff
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(2.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                Icons.Rounded.Videocam,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = strings.downloadProtectionVideoLabel,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = !settings.protectedVideoDownloads,
                onClick = { onProtectedVideoDownloadsChange(false) },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                icon = { Icon(Icons.Rounded.LockOpen, null, Modifier.size(16.dp)) }
            ) {
                Text(strings.downloadModeUnprotected, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
            SegmentedButton(
                selected = settings.protectedVideoDownloads,
                onClick = { onProtectedVideoDownloadsChange(true) },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                icon = { Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp)) }
            ) {
                Text(strings.downloadModeProtected, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            text = if (settings.protectedVideoDownloads) {
                strings.protectedVideoDescOn
            } else {
                strings.protectedVideoDescOff
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()
        Text(
            text = strings.defaultDownloadPrefsTitle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )

        Text(strings.defaultDownloadModeLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                DownloadMode.VIDEO to strings.downloadModeVideo,
                DownloadMode.AUDIO to strings.downloadModeAudio,
                DownloadMode.BOTH to strings.downloadModeBoth
            ).forEach { (mode, label) ->
                FilterChip(
                    selected = settings.defaultDownloadMode == mode,
                    onClick = {
                        onUpdateDefaultFormats(
                            mode,
                            settings.defaultVideoContainer,
                            settings.defaultVideoQuality,
                            settings.defaultAudioFormat,
                            settings.defaultAudioBitrate,
                            settings.defaultEmbedMetadata,
                            settings.defaultEmbedThumbnail,
                            settings.defaultEmbedSubs
                        )
                    },
                    label = { Text(label) }
                )
            }
        }

        Text(strings.resolutionLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2160, 1440, 1080, 720, 480, 360).forEach { h ->
                FilterChip(
                    selected = settings.defaultVideoQuality == h,
                    onClick = {
                        onUpdateDefaultFormats(
                            settings.defaultDownloadMode,
                            settings.defaultVideoContainer,
                            h,
                            settings.defaultAudioFormat,
                            settings.defaultAudioBitrate,
                            settings.defaultEmbedMetadata,
                            settings.defaultEmbedThumbnail,
                            settings.defaultEmbedSubs
                        )
                    },
                    label = { Text("${h}p") }
                )
            }
        }

        Text(strings.containerLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VideoContainer.entries.forEach { cont ->
                FilterChip(
                    selected = settings.defaultVideoContainer == cont,
                    onClick = {
                        onUpdateDefaultFormats(
                            settings.defaultDownloadMode,
                            cont,
                            settings.defaultVideoQuality,
                            settings.defaultAudioFormat,
                            settings.defaultAudioBitrate,
                            settings.defaultEmbedMetadata,
                            settings.defaultEmbedThumbnail,
                            settings.defaultEmbedSubs
                        )
                    },
                    label = { Text(cont.ext.uppercase()) }
                )
            }
        }

        Text(strings.audioFormatLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AudioFormat.entries.forEach { fmt ->
                FilterChip(
                    selected = settings.defaultAudioFormat == fmt,
                    onClick = {
                        onUpdateDefaultFormats(
                            settings.defaultDownloadMode,
                            settings.defaultVideoContainer,
                            settings.defaultVideoQuality,
                            fmt,
                            settings.defaultAudioBitrate,
                            settings.defaultEmbedMetadata,
                            settings.defaultEmbedThumbnail,
                            settings.defaultEmbedSubs
                        )
                    },
                    label = { Text(fmt.ext.uppercase()) }
                )
            }
        }

        if (settings.defaultAudioFormat.supportsBitrate) {
            Text(strings.audioBitrateLabel, style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("320", "256", "192", "128").forEach { br ->
                    FilterChip(
                        selected = settings.defaultAudioBitrate == br,
                        onClick = {
                            onUpdateDefaultFormats(
                                settings.defaultDownloadMode,
                                settings.defaultVideoContainer,
                                settings.defaultVideoQuality,
                                settings.defaultAudioFormat,
                                br,
                                settings.defaultEmbedMetadata,
                                settings.defaultEmbedThumbnail,
                                settings.defaultEmbedSubs
                            )
                        },
                        label = { Text("${br}k") }
                    )
                }
            }
        }

        SettingsSwitchRow(
            label = strings.embedMetadataLabel,
            checked = settings.defaultEmbedMetadata,
            onCheckedChange = { v ->
                onUpdateDefaultFormats(
                    settings.defaultDownloadMode,
                    settings.defaultVideoContainer,
                    settings.defaultVideoQuality,
                    settings.defaultAudioFormat,
                    settings.defaultAudioBitrate,
                    v,
                    settings.defaultEmbedThumbnail,
                    settings.defaultEmbedSubs
                )
            }
        )
        SettingsSwitchRow(
            label = strings.embedThumbnailLabel,
            checked = settings.defaultEmbedThumbnail,
            onCheckedChange = { v ->
                onUpdateDefaultFormats(
                    settings.defaultDownloadMode,
                    settings.defaultVideoContainer,
                    settings.defaultVideoQuality,
                    settings.defaultAudioFormat,
                    settings.defaultAudioBitrate,
                    settings.defaultEmbedMetadata,
                    v,
                    settings.defaultEmbedSubs
                )
            }
        )
        SettingsSwitchRow(
            label = strings.embedSubsLabel,
            checked = settings.defaultEmbedSubs,
            onCheckedChange = { v ->
                onUpdateDefaultFormats(
                    settings.defaultDownloadMode,
                    settings.defaultVideoContainer,
                    settings.defaultVideoQuality,
                    settings.defaultAudioFormat,
                    settings.defaultAudioBitrate,
                    settings.defaultEmbedMetadata,
                    settings.defaultEmbedThumbnail,
                    v
                )
            }
        )
        SettingsSwitchRow(
            label = strings.downloadLyricsLabel,
            checked = settings.defaultDownloadLyrics,
            onCheckedChange = onDefaultDownloadLyricsChange
        )
    }
}

@Composable
private fun DownloadsSpeedSettingsCard(
    settings: AppSettings,
    onMaxConcurrentDownloadsChange: (Int) -> Unit,
    onConcurrentFragmentsChange: (Int) -> Unit
) {
    val strings = LocalAppStrings.current
    SettingsCard(title = strings.settingsDownloadSpeedSection) {
        Text(strings.maxConcurrentDownloadsLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2, 3).forEach { n ->
                FilterChip(
                    selected = settings.maxConcurrentDownloads == n,
                    onClick = { onMaxConcurrentDownloadsChange(n) },
                    label = { Text("$n") }
                )
            }
        }

        Text(strings.concurrentFragmentsLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2, 4, 8, 16).forEach { f ->
                FilterChip(
                    selected = settings.concurrentFragments == f,
                    onClick = { onConcurrentFragmentsChange(f) },
                    label = { Text("$f") }
                )
            }
        }
        Text(
            text = strings.concurrentFragmentsHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun VMTubeAccountSettingsCard(
    syncState: VMTubeSyncUiState,
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String) -> Unit,
    onSignOut: () -> Unit,
    onSyncNow: () -> Unit,
    onSessionSyncEnabledChange: (Boolean) -> Unit,
    onAdoptCloudSession: () -> Unit,
    onOpenTvApproveDialog: () -> Unit
) {
    val strings = LocalAppStrings.current
    var emailInput by rememberSaveable { mutableStateOf("") }
    var passwordInput by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    SettingsCard(title = strings.settingsVMTubeAccountSection) {
        if (syncState.isConnected) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.vmtubeAccountSignedInAs(syncState.email ?: "VMTube"),
                        style = MaterialTheme.typography.titleSmall
                    )
                    val formattedSync = remember(syncState.lastSyncedAtMs) {
                        if (syncState.lastSyncedAtMs > 0L) {
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                .format(Date(syncState.lastSyncedAtMs))
                        } else {
                            null
                        }
                    }
                    Text(
                        text = strings.vmtubeAccountLastSyncLabel(
                            formattedSync ?: strings.vmtubeAccountNeverSynced
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!syncState.lastError.isNullOrBlank()) {
                Text(
                    text = syncState.lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSyncNow,
                    enabled = !syncState.isSyncing
                ) {
                    if (syncState.isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Rounded.Sync, null, Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (syncState.isSyncing) strings.vmtubeAccountSyncingLabel
                        else strings.vmtubeAccountSyncNowBtn
                    )
                }
                OutlinedButton(onClick = onOpenTvApproveDialog) {
                    Icon(Icons.Rounded.Tv, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.vmtubeAccountLinkTvBtn)
                }
                OutlinedButton(onClick = onSignOut) {
                    Icon(Icons.Rounded.Logout, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.vmtubeAccountSignOutBtn)
                }
            }

            if (syncState.hasRemotePlaybackSessionAvailable) {
                OutlinedButton(onClick = onAdoptCloudSession) {
                    Icon(Icons.Rounded.PlayCircleOutline, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.vmtubeAccountResumeCloudSessionBtn)
                }
            }

            HorizontalDivider()
            SettingsSwitchRow(
                label = strings.vmtubeAccountSessionSyncLabel,
                checked = syncState.syncPlaybackSessionEnabled,
                onCheckedChange = onSessionSyncEnabledChange
            )
            Text(
                text = strings.vmtubeAccountSessionSyncDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                text = strings.vmtubeAccountSubtitleDisconnected,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = emailInput,
                onValueChange = { emailInput = it },
                label = { Text(strings.vmtubeAccountEmailLabel) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = passwordInput,
                onValueChange = { passwordInput = it },
                label = { Text(strings.vmtubeAccountPasswordLabel) },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            if (!syncState.lastError.isNullOrBlank()) {
                Text(
                    text = syncState.lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else if (!syncState.lastSuccessMessage.isNullOrBlank()) {
                Text(
                    text = syncState.lastSuccessMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = SuccessGreen
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onSignIn(emailInput, passwordInput) },
                    enabled = !syncState.isAuthenticating && emailInput.isNotBlank() && passwordInput.isNotBlank()
                ) {
                    if (syncState.isAuthenticating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Rounded.Login, null, Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(strings.vmtubeAccountSignInBtn)
                }
                OutlinedButton(
                    onClick = { onSignUp(emailInput, passwordInput) },
                    enabled = !syncState.isAuthenticating && emailInput.isNotBlank() && passwordInput.length >= 6
                ) {
                    Text(strings.vmtubeAccountSignUpBtn)
                }
            }
        }
        Text(
            text = strings.vmtubeAccountLocalOnlyNote,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun TvDeviceApproveDialog(
    initialCode: String,
    isSignedIn: Boolean,
    isSubmitting: Boolean,
    errorMessage: String?,
    onConfirmCode: (String) -> Unit,
    onGoToAccountsSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var codeText by rememberSaveable(initialCode) { mutableStateOf(initialCode.uppercase()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.vmtubeTvApproveDialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isSignedIn) strings.vmtubeTvApproveDialogDesc else strings.vmtubeTvApproveNeedSignInMsg,
                    style = MaterialTheme.typography.bodySmall
                )
                if (isSignedIn) {
                    OutlinedTextField(
                        value = codeText,
                        onValueChange = { raw ->
                            codeText = raw.uppercase().filter { it.isLetterOrDigit() }.take(6)
                        },
                        label = { Text(strings.vmtubeTvApproveCodeLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!errorMessage.isNullOrBlank()) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (isSignedIn) {
                Button(
                    onClick = { onConfirmCode(codeText) },
                    enabled = !isSubmitting && codeText.length == 6
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(strings.vmtubeTvApproveConfirmBtn)
                }
            } else {
                Button(onClick = onGoToAccountsSettings) {
                    Text(strings.vmtubeAccountSignInBtn)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelBtn)
            }
        }
    )
}

@Composable
internal fun TvAccountTransferDialog(
    initialDeepLink: TvPairDeepLink?,
    discoveredTvHosts: List<Pair<String, String>>,
    settings: AppSettings,
    discordState: DiscordRpcUiState,
    isSubmitting: Boolean,
    errorMessage: String?,
    onConfirm: (host: String, port: Int, tokenOrPin: String, includeGoogle: Boolean, includeDiscord: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val isGoogleReady = settings.isGoogleSignedIn
    val isDiscordReady = discordState.isConnected || settings.discordConnected

    var hostInput by rememberSaveable(initialDeepLink) {
        mutableStateOf(initialDeepLink?.host ?: discoveredTvHosts.firstOrNull()?.second.orEmpty())
    }
    var pinInput by rememberSaveable(initialDeepLink) {
        mutableStateOf(initialDeepLink?.token.orEmpty())
    }
    var includeGoogle by rememberSaveable(initialDeepLink, isGoogleReady) {
        mutableStateOf(
            isGoogleReady && (
                initialDeepLink == null ||
                    initialDeepLink.scope == TvPairScope.GOOGLE ||
                    initialDeepLink.scope == TvPairScope.ALL
                )
        )
    }
    var includeDiscord by rememberSaveable(initialDeepLink, isDiscordReady) {
        mutableStateOf(
            isDiscordReady && (
                initialDeepLink == null ||
                    initialDeepLink.scope == TvPairScope.DISCORD ||
                    initialDeepLink.scope == TvPairScope.ALL
                )
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.mobileTvTransferDialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (initialDeepLink != null) {
                    Text(
                        text = "${strings.tvPairAddressLabel} : ${initialDeepLink.host}:${initialDeepLink.port}",
                        style = MaterialTheme.typography.titleSmall
                    )
                } else {
                    if (discoveredTvHosts.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            discoveredTvHosts.forEach { (name, host) ->
                                FilterChip(
                                    selected = hostInput.trim() == host,
                                    onClick = { hostInput = host },
                                    label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = hostInput,
                        onValueChange = { hostInput = it },
                        label = { Text(strings.mobileTvTransferHostLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { raw ->
                            pinInput = raw.filter { it.isDigit() }.take(6)
                        },
                        label = { Text(strings.mobileTvTransferPinLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text(strings.mobileTvTransferSelectLabel, style = MaterialTheme.typography.labelLarge)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = isGoogleReady) { includeGoogle = !includeGoogle },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = includeGoogle,
                        onCheckedChange = { includeGoogle = it },
                        enabled = isGoogleReady
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Google / YouTube", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = if (isGoogleReady) {
                                settings.googleAccountName ?: "Google"
                            } else {
                                strings.mobileTvTransferNotSignedInHint
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = isDiscordReady) { includeDiscord = !includeDiscord },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = includeDiscord,
                        onCheckedChange = { includeDiscord = it },
                        enabled = isDiscordReady
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Discord", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = if (isDiscordReady) {
                                discordState.displayName
                                    ?: settings.discordDisplayName
                                    ?: discordState.username
                                    ?: settings.discordUsername
                                    ?: "Discord"
                            } else {
                                strings.mobileTvTransferNotSignedInHint
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = strings.tvPairLocalOnlySecurityNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val targetHost: String
                    val targetPort: Int
                    if (initialDeepLink != null) {
                        targetHost = initialDeepLink.host
                        targetPort = initialDeepLink.port
                    } else {
                        val raw = hostInput.trim()
                        val colonIdx = raw.lastIndexOf(':')
                        val portPart = if (colonIdx > 0) raw.substring(colonIdx + 1).toIntOrNull() else null
                        if (portPart != null && portPart in 1..65535) {
                            targetHost = raw.substring(0, colonIdx).trim()
                            targetPort = portPart
                        } else {
                            targetHost = raw
                            targetPort = TvAccountPairingServer.TV_ACCOUNT_PAIRING_PORT
                        }
                    }
                    val tokenOrPin = initialDeepLink?.token ?: pinInput.trim()
                    onConfirm(targetHost, targetPort, tokenOrPin, includeGoogle, includeDiscord)
                },
                enabled = !isSubmitting &&
                    (includeGoogle || includeDiscord) &&
                    (initialDeepLink != null || (hostInput.isNotBlank() && pinInput.trim().length >= 6))
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(strings.mobileTvTransferConfirmBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelBtn)
            }
        }
    )
}

@Composable
private fun GoogleAccountSettingsCard(
    settings: AppSettings,
    onSignInGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit,
    onSyncGoogleNow: () -> Unit,
    onHistorySyncModeChange: (HistorySyncMode) -> Unit,
    onRecommendationModeChange: (RecommendationMode) -> Unit,
    onPrivateBrowsingChange: (Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    SettingsCard(title = strings.settingsGoogleSection) {
        if (settings.isGoogleSignedIn) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!settings.googleAccountAvatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = settings.googleAccountAvatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Icon(
                        Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        modifier = Modifier.size(46.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.googleSignedInAs(
                            settings.googleAccountName ?: "Google"
                        ),
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (!settings.googleAccountEmail.isNullOrBlank()) {
                        Text(
                            text = settings.googleAccountEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onSyncGoogleNow) {
                    Icon(Icons.Rounded.Sync, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.googleSyncNowBtn, maxLines = 1, softWrap = false)
                }
                OutlinedButton(onClick = onSignOutGoogle) {
                    Icon(Icons.Rounded.Logout, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.googleSignOutBtn, maxLines = 1, softWrap = false)
                }
            }
        } else {
            Text(
                text = strings.googleLocalModeTitle,
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = strings.googleLocalModeDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onSignInGoogle) {
                Icon(Icons.Rounded.Login, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.googleSignInBtn)
            }
        }

        HorizontalDivider()

        Text(strings.historySyncModeLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                HistorySyncMode.BOTH to strings.historySyncBoth,
                HistorySyncMode.GOOGLE_ONLY to strings.historySyncGoogle,
                HistorySyncMode.LOCAL_ONLY to strings.historySyncLocal
            ).forEach { (mode, lbl) ->
                FilterChip(
                    selected = settings.historySyncMode == mode,
                    onClick = { onHistorySyncModeChange(mode) },
                    label = { Text(lbl) }
                )
            }
        }
        Text(
            text = when (settings.historySyncMode) {
                HistorySyncMode.BOTH -> strings.historySyncBothDesc
                HistorySyncMode.GOOGLE_ONLY -> strings.historySyncGoogleDesc
                HistorySyncMode.LOCAL_ONLY -> strings.historySyncLocalDesc
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text(strings.recoModeLabel, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                RecommendationMode.BOTH to strings.recoModeBoth,
                RecommendationMode.ONLINE_GOOGLE to strings.recoModeOnline,
                RecommendationMode.LOCAL_OFFLINE to strings.recoModeLocal
            ).forEach { (rMode, lbl) ->
                FilterChip(
                    selected = settings.recommendationMode == rMode,
                    onClick = { onRecommendationModeChange(rMode) },
                    label = { Text(lbl) }
                )
            }
        }

        HorizontalDivider()
        SettingsSwitchRow(
            label = strings.privateBrowsingLabel,
            checked = settings.privateBrowsingEnabled,
            onCheckedChange = onPrivateBrowsingChange
        )
        Text(
            text = strings.privateBrowsingDesc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DiscordSettingsCard(
    settings: AppSettings,
    discordState: DiscordRpcUiState,
    onConnectDiscord: () -> Unit,
    onDisconnectDiscord: () -> Unit,
    onDiscordRpcEnabledChange: (Boolean) -> Unit,
    onDiscordRpcInPrivateModeChange: (Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    val connected = discordState.isConnected || settings.discordConnected
    val displayName = discordState.displayName
        ?: settings.discordDisplayName
        ?: discordState.username
        ?: settings.discordUsername
        ?: "Discord"
    val avatarUrl = discordState.avatarUrl ?: settings.discordAvatarUrl

    SettingsCard(title = strings.settingsDiscordSection) {
        if (connected) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Icon(
                        Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.discordConnectedAs(displayName),
                        style = MaterialTheme.typography.titleSmall
                    )
                    val statusLabel = when {
                        !settings.discordRpcEnabled -> strings.discordStatusDisabled
                        settings.privateBrowsingEnabled && !settings.discordRpcInPrivateMode ->
                            strings.discordStatusHiddenPrivate
                        discordState.isPresenceActive && !discordState.activeSummary.isNullOrBlank() ->
                            "${strings.discordStatusActive} • ${discordState.activeSummary}"
                        discordState.isPresenceActive -> strings.discordStatusIdle
                        else -> strings.discordStatusIdle
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (discordState.isPresenceActive) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(onClick = onDisconnectDiscord) {
                Icon(Icons.Rounded.Logout, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.discordDisconnectBtn)
            }
        } else {
            Text(
                text = strings.discordNotConnectedDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onConnectDiscord,
                enabled = !discordState.isAuthenticating
            ) {
                if (discordState.isAuthenticating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(strings.discordConnectingMsg)
                } else {
                    Icon(Icons.Rounded.Login, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.discordConnectBtn)
                }
            }
        }

        if (!discordState.lastError.isNullOrBlank()) {
            Text(
                text = discordState.lastError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        HorizontalDivider()
        SettingsSwitchRow(
            label = strings.discordRpcEnableLabel,
            checked = settings.discordRpcEnabled,
            onCheckedChange = onDiscordRpcEnabledChange
        )
        SettingsSwitchRow(
            label = strings.discordRpcInPrivateLabel,
            checked = settings.discordRpcInPrivateMode,
            onCheckedChange = {
                if (settings.discordRpcEnabled) {
                    onDiscordRpcInPrivateModeChange(it)
                }
            }
        )
        Text(
            text = strings.discordRpcInPrivateDesc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun UpdatesSettingsCard(
    settings: AppSettings,
    updateState: AppUpdateUiState,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    onUpdateSourceUrlChange: (String) -> Unit,
    onCheckUpdatesNow: (String?) -> Unit,
    onOpenUpdateDialog: () -> Unit
) {
    val strings = LocalAppStrings.current
    var sourceDraft by remember(settings.updateSourceUrl) {
        mutableStateOf(settings.updateSourceUrl)
    }
    val isChecking = updateState.status == AppUpdateStatus.CHECKING
    SettingsCard(title = strings.settingsUpdatesSection) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.currentVersionLabel, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }

        SettingsSwitchRow(
            label = strings.autoCheckUpdatesLabel,
            checked = settings.autoCheckUpdates,
            onCheckedChange = onAutoCheckUpdatesChange
        )

        Text(
            text = strings.updateSourceDesc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = sourceDraft.contains("github.com", ignoreCase = true),
                onClick = {
                    sourceDraft = AppSettings.GITHUB_REPO_URL
                    onUpdateSourceUrlChange(sourceDraft)
                },
                label = { Text("GitHub") }
            )
            FilterChip(
                selected = sourceDraft.contains("izzysoft.de", ignoreCase = true),
                onClick = {
                    sourceDraft = AppSettings.IZZY_ON_DROID_REPO_URL
                    onUpdateSourceUrlChange(sourceDraft)
                },
                label = { Text("IzzyOnDroid") }
            )
            FilterChip(
                selected = sourceDraft.contains("codeberg.org", ignoreCase = true),
                onClick = {
                    sourceDraft = AppSettings.CODEBERG_REPO_URL
                    onUpdateSourceUrlChange(sourceDraft)
                },
                label = { Text("Codeberg") }
            )
        }

        OutlinedTextField(
            value = sourceDraft,
            onValueChange = { sourceDraft = it },
            label = { Text(strings.updateSourceUrlLabel) },
            placeholder = { Text(strings.updateSourceUrlHint) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    val trimmed = sourceDraft.trim()
                    if (trimmed != settings.updateSourceUrl) {
                        onUpdateSourceUrlChange(trimmed)
                    }
                    onCheckUpdatesNow(trimmed)
                },
                enabled = !isChecking
            ) {
                if (isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(if (isChecking) strings.checkingUpdatesMsg else strings.checkUpdatesNowBtn, maxLines = 1, softWrap = false)
            }

            if (sourceDraft.trim() != settings.updateSourceUrl) {
                OutlinedButton(
                    onClick = { onUpdateSourceUrlChange(sourceDraft.trim()) }
                ) {
                    Text(strings.saveBtn, maxLines = 1, softWrap = false)
                }
            }
        }

        when (updateState.status) {
            AppUpdateStatus.UP_TO_DATE -> {
                Text(
                    text = strings.appUpToDateMsg,
                    style = MaterialTheme.typography.labelMedium,
                    color = SuccessGreen
                )
            }
            AppUpdateStatus.UPDATE_AVAILABLE,
            AppUpdateStatus.READY_TO_INSTALL -> {
                updateState.availableUpdate?.let { info ->
                    OutlinedButton(onClick = onOpenUpdateDialog) {
                        Text(strings.updateAvailableBanner(info.versionName))
                    }
                }
            }
            AppUpdateStatus.ERROR -> {
                updateState.errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun MaintenanceSettingsCard(
    engineState: EngineState,
    onUpdateYtDlp: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenDefaultLinksSettings: () -> Unit,
    isIgnoringBatteryOptimizations: Boolean,
    onOpenBatteryOptimizationSettings: () -> Unit
) {
    val strings = LocalAppStrings.current
    SettingsCard(title = strings.settingsMaintenanceSection) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.ytdlpStatusLabel, style = MaterialTheme.typography.bodyMedium)
            val ytStatus = when {
                engineState.isInitializing -> strings.statusInitializing
                engineState.isReady -> "${strings.statusReady} ${engineState.ytDlpVersion.orEmpty()}".trim()
                else -> strings.statusUnavailable
            }
            Text(
                text = ytStatus,
                style = MaterialTheme.typography.labelMedium,
                color = if (engineState.isReady) SuccessGreen else MaterialTheme.colorScheme.error
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.ffmpegStatusLabel, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = if (engineState.ffmpegAvailable) strings.statusReady else strings.statusUnavailable,
                style = MaterialTheme.typography.labelMedium,
                color = if (engineState.ffmpegAvailable) SuccessGreen else MaterialTheme.colorScheme.error
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onUpdateYtDlp,
                enabled = engineState.isReady && !engineState.isUpdating
            ) {
                if (engineState.isUpdating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (engineState.isUpdating) strings.updatingYtdlpMsg else strings.updateYtdlpBtn,
                    maxLines = 1,
                    softWrap = false
                )
            }

            OutlinedButton(onClick = onOpenLogs) {
                Icon(Icons.Rounded.Description, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.viewLogsBtn, maxLines = 1, softWrap = false)
            }
        }

        HorizontalDivider()
        Text(
            text = strings.defaultLinksTitle,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = strings.defaultLinksDesc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = onOpenDefaultLinksSettings) {
            Icon(Icons.Rounded.OpenInNew, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(strings.defaultLinksBtn)
        }

        HorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.backgroundLoadingTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            )
            Text(
                text = if (isIgnoringBatteryOptimizations) {
                    strings.backgroundLoadingUnrestricted
                } else {
                    strings.backgroundLoadingOptimized
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (isIgnoringBatteryOptimizations) SuccessGreen else MaterialTheme.colorScheme.error
            )
        }
        Text(
            text = strings.backgroundLoadingDesc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = onOpenBatteryOptimizationSettings) {
            Icon(Icons.Rounded.OpenInNew, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (isIgnoringBatteryOptimizations) {
                    strings.backgroundLoadingSettingsBtn
                } else {
                    strings.backgroundLoadingAllowBtn
                }
            )
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
