@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.vmtube.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vmtube.app.BuildConfig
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
import com.vmtube.app.core.model.ThemePreference
import com.vmtube.app.core.model.VideoContainer
import com.vmtube.app.data.network.AppUpdateStatus
import com.vmtube.app.data.network.AppUpdateUiState
import com.vmtube.app.ui.components.TvCastInstallGuide
import com.vmtube.app.ui.theme.LocalThemePalette
import com.vmtube.app.ui.theme.SuccessGreen
import com.vmtube.app.ui.theme.paletteFor

@Composable
fun SettingsScreen(
    settings: AppSettings,
    engineState: EngineState,
    updateState: AppUpdateUiState,
    discordState: DiscordRpcUiState = DiscordRpcUiState(),
    bottomPadding: Dp,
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
    onSponsorBlockAccurateCutChange: (Boolean) -> Unit,
    onToggleSponsorCategory: (SponsorBlockCategory) -> Unit,
    onMusixmatchApiKeyChange: (String?) -> Unit,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    onUpdateSourceUrlChange: (String) -> Unit,
    onCheckUpdatesNow: (String?) -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onUpdateYtDlp: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenDefaultLinksSettings: () -> Unit = {}
) {
    val strings = LocalAppStrings.current

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(strings.settingsTitle) })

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
            // 1. Google Account & Sync
            item {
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

            // 1.5 Discord Rich Presence (OAuth2)
            item {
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

            // 2. Download Location, "Always Ask" toggles & Defaults
            item {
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

            // 3. Appearance & Language
            item {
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

            // 4. Engine & Streaming Player
            item {
                SettingsCard(title = strings.settingsEngineSection) {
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

            // 5. SponsorBlock
            item {
                SettingsCard(title = strings.settingsSponsorBlockSection) {
                    SettingsSwitchRow(
                        label = strings.sponsorBlockEnableLabel,
                        checked = settings.sponsorBlockEnabled,
                        onCheckedChange = onSponsorBlockEnabledChange
                    )
                    if (settings.sponsorBlockEnabled) {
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

            // 5.5 Lyrics & Official Musixmatch API
            item {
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

            // 5.8 App Updates (IzzyOnDroid / Codeberg / GitHub / Custom JSON)
            item {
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

                    // Quick source preset chips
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

            // 5.9 Android TV Companion App (VMTube Cast)
            item {
                SettingsCard(title = strings.castTvInstallSection) {
                    TvCastInstallGuide()
                }
            }

            // 6. Maintenance: yt-dlp, FFmpeg, Logs
            item {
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
                }
            }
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
