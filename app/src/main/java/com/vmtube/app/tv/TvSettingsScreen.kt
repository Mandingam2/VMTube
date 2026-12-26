@file:OptIn(ExperimentalLayoutApi::class)

package com.vmtube.app.tv

import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.vmtube.app.core.model.SponsorBlockSkipMode
import com.vmtube.app.core.model.ThemePreference
import com.vmtube.app.core.model.VMTubeSyncUiState
import com.vmtube.app.core.model.VideoContainer
import com.vmtube.app.core.storage.StorageManager
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.data.network.AppUpdateStatus
import com.vmtube.app.data.network.AppUpdateUiState
import com.vmtube.app.data.network.VMTubeAccountManager
import com.vmtube.app.ui.theme.SuccessGreen
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private enum class TvSettingsTab {
    APPEARANCE,
    PLAYER,
    DOWNLOADS,
    ACCOUNTS,
    SYSTEM
}

@Composable
fun TvSettingsScreen(
    settings: AppSettings,
    engineState: EngineState,
    updateState: AppUpdateUiState,
    discordState: DiscordRpcUiState,
    vmtubeSyncState: VMTubeSyncUiState,
    storageVolumes: List<StorageManager.DownloadStorageVolumeOption>,
    remoteEndpoint: String,
    remoteConnectedCount: Int,
    accountManager: VMTubeAccountManager,
    onLanguageChange: (String) -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onColorThemeChange: (AppColorTheme) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAdaptiveThemeChange: (Boolean) -> Unit,
    onAnimatedBackgroundChange: (Boolean) -> Unit,
    onAutoplayChange: (Boolean) -> Unit,
    onPreviewVideoQualityChange: (String) -> Unit,
    onPreviewAudioQualityChange: (String) -> Unit,
    onPreloadNextSecondsChange: (Int) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit,
    onSponsorBlockEnabledChange: (Boolean) -> Unit,
    onSponsorBlockSkipModeChange: (SponsorBlockSkipMode) -> Unit,
    onSponsorBlockAccurateCutChange: (Boolean) -> Unit,
    onToggleSponsorCategory: (SponsorBlockCategory) -> Unit,
    onMusixmatchKeySave: (String?) -> Unit,
    onSelectStorageVolume: (StorageManager.DownloadStorageVolumeOption) -> Unit,
    onPickSafFolder: () -> Unit,
    onAskLocationChange: (Boolean) -> Unit,
    onAskFormatQualityChange: (Boolean) -> Unit,
    onProtectedAudioChange: (Boolean) -> Unit,
    onProtectedVideoChange: (Boolean) -> Unit,
    onSaveDefaultFormats: (DownloadMode, VideoContainer, Int, AudioFormat, String) -> Unit,
    onMaxConcurrentChange: (Int) -> Unit,
    onConcurrentFragmentsChange: (Int) -> Unit,
    onVMTubeSignIn: (String, String) -> Unit,
    onVMTubeSignUp: (String, String) -> Unit,
    onVMTubeSignOut: () -> Unit,
    onVMTubeSyncNow: () -> Unit,
    onVMTubeSessionSyncChange: (Boolean) -> Unit,
    onSignInGoogleTv: () -> Unit,
    onPairGoogleQr: () -> Unit = {},
    onSignOutGoogle: () -> Unit,
    onSyncGoogleNow: () -> Unit,
    onHistorySyncModeChange: (HistorySyncMode) -> Unit,
    onRecommendationModeChange: (RecommendationMode) -> Unit,
    onPrivateBrowsingChange: (Boolean) -> Unit,
    onConnectDiscordTv: () -> Unit,
    onPairDiscordQr: () -> Unit = {},
    onDisconnectDiscord: () -> Unit,
    onDiscordRpcEnabledChange: (Boolean) -> Unit,
    onDiscordRpcInPrivateModeChange: (Boolean) -> Unit,
    onAutoCheckUpdatesChange: (Boolean) -> Unit,
    onCheckUpdatesNow: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onUpdateYtDlp: () -> Unit,
    onOpenLogs: () -> Unit,
    onTvRemoteControlEnabledChange: (Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var activeTab by rememberSaveable { mutableStateOf(TvSettingsTab.APPEARANCE) }

    val categories: List<Triple<TvSettingsTab, ImageVector, String>> = listOf(
        Triple(TvSettingsTab.APPEARANCE, Icons.Rounded.Palette, strings.settingsCatAppearanceTitle),
        Triple(TvSettingsTab.PLAYER, Icons.Rounded.PlayCircleOutline, strings.settingsCatPlayerTitle),
        Triple(TvSettingsTab.DOWNLOADS, Icons.Rounded.Download, strings.settingsCatDownloadsTitle),
        Triple(TvSettingsTab.ACCOUNTS, Icons.Rounded.ManageAccounts, strings.settingsCatAccountsTitle),
        Triple(TvSettingsTab.SYSTEM, Icons.Rounded.SystemUpdate, strings.settingsCatSystemTitle)
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Column(
            modifier = Modifier
                .width(280.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            categories.forEach { (tab, icon, title) ->
                TvFocusableButton(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(icon, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            when (activeTab) {
                TvSettingsTab.APPEARANCE -> {
                    item {
                        TvSettingsSection(strings.settingsAppearanceSection) {
                            Text(strings.languageLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TvFocusableButton(selected = settings.language == "fr", onClick = { onLanguageChange("fr") }) {
                                    Text(strings.languageFr)
                                }
                                TvFocusableButton(selected = settings.language == "en", onClick = { onLanguageChange("en") }) {
                                    Text(strings.languageEn)
                                }
                            }

                            Text(strings.themeLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    ThemePreference.SYSTEM to strings.themeSystem,
                                    ThemePreference.DARK to strings.themeDark,
                                    ThemePreference.LIGHT to strings.themeLight
                                ).forEach { (pref, label) ->
                                    TvFocusableButton(selected = settings.theme == pref, onClick = { onThemeChange(pref) }) {
                                        Text(label)
                                    }
                                }
                            }

                            TvSettingsSwitchRow(strings.adaptiveThemeLabel, settings.adaptiveThemeEnabled, onAdaptiveThemeChange)
                            TvSettingsSwitchRow(strings.animatedPlayerBgLabel, settings.animatedPlayerBackground, onAnimatedBackgroundChange)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                TvSettingsSwitchRow(strings.dynamicColorLabel, settings.dynamicColor, onDynamicColorChange)
                            }

                            Text(strings.colorThemeLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                AppColorTheme.entries.forEach { theme ->
                                    TvFocusableButton(
                                        selected = settings.colorTheme == theme && !settings.dynamicColor && !settings.adaptiveThemeEnabled,
                                        onClick = { onColorThemeChange(theme) }
                                    ) {
                                        Text(theme.name.replace('_', ' '))
                                    }
                                }
                            }
                        }
                    }
                }

                TvSettingsTab.PLAYER -> {
                    item {
                        TvSettingsSection(strings.settingsPlayerPlaybackSection) {
                            TvSettingsSwitchRow(strings.settingsAutoplayLabel, settings.autoplayEnabled, onAutoplayChange)

                            Text(strings.previewVideoQualityLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("best", "2160", "1440", "1080", "720", "480", "360").forEach { q ->
                                    TvFocusableButton(
                                        selected = settings.previewVideoQuality == q,
                                        onClick = { onPreviewVideoQualityChange(q) }
                                    ) {
                                        Text(if (q == "best") strings.qualityBest else "${q}p")
                                    }
                                }
                            }

                            Text(strings.previewAudioQualityLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("best" to strings.qualityBest, "high" to strings.qualityMedium, "medium" to strings.qualityLow).forEach { (q, lbl) ->
                                    TvFocusableButton(
                                        selected = settings.previewAudioQuality == q,
                                        onClick = { onPreviewAudioQualityChange(q) }
                                    ) {
                                        Text(lbl)
                                    }
                                }
                            }

                            Text(strings.preloadNextLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AppSettings.PRELOAD_NEXT_OPTIONS.forEach { sec ->
                                    TvFocusableButton(
                                        selected = settings.preloadNextSeconds == sec,
                                        onClick = { onPreloadNextSecondsChange(sec) }
                                    ) {
                                        Text(if (sec == 0) strings.preloadNextOff else "${sec}s")
                                    }
                                }
                            }

                            Text("${strings.crossfadeLabel} (${settings.crossfadeSeconds}s)", style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(0, 3, 5, 8, 12).forEach { sec ->
                                    TvFocusableButton(
                                        selected = settings.crossfadeSeconds == sec,
                                        onClick = { onCrossfadeSecondsChange(sec) }
                                    ) {
                                        Text(if (sec == 0) strings.crossfadeOff else "${sec}s")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        TvSettingsSection(strings.settingsSponsorBlockSection) {
                            TvSettingsSwitchRow(strings.sponsorBlockEnableLabel, settings.sponsorBlockEnabled, onSponsorBlockEnabledChange)
                            if (settings.sponsorBlockEnabled) {
                                Text(strings.sponsorBlockSkipModeLabel, style = MaterialTheme.typography.titleSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TvFocusableButton(
                                        selected = settings.sponsorBlockSkipMode == SponsorBlockSkipMode.AUTO,
                                        onClick = { onSponsorBlockSkipModeChange(SponsorBlockSkipMode.AUTO) }
                                    ) {
                                        Text(strings.sponsorBlockSkipModeAuto)
                                    }
                                    TvFocusableButton(
                                        selected = settings.sponsorBlockSkipMode == SponsorBlockSkipMode.MANUAL_PROMPT,
                                        onClick = { onSponsorBlockSkipModeChange(SponsorBlockSkipMode.MANUAL_PROMPT) }
                                    ) {
                                        Text(strings.sponsorBlockSkipModePrompt)
                                    }
                                }

                                TvSettingsSwitchRow(strings.sponsorBlockAccurateCutLabel, settings.sponsorBlockAccurateCut, onSponsorBlockAccurateCutChange)
                                Text(strings.sponsorBlockCategoriesLabel, style = MaterialTheme.typography.titleSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SponsorBlockCategory.entries.forEach { cat ->
                                        TvFocusableButton(
                                            selected = cat in settings.sponsorBlockCategories,
                                            onClick = { onToggleSponsorCategory(cat) }
                                        ) {
                                            Text(strings.sponsorCategoryLabel(cat))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        var apiDraft by remember(settings.musixmatchApiKey) { mutableStateOf(settings.musixmatchApiKey.orEmpty()) }
                        TvSettingsSection(strings.settingsLyricsSection) {
                            Text(strings.musixmatchApiKeyDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedTextField(
                                value = apiDraft,
                                onValueChange = { apiDraft = it },
                                label = { Text(strings.musixmatchApiKeyLabel) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            TvFocusableButton(onClick = { onMusixmatchKeySave(apiDraft.trim().ifBlank { null }) }) {
                                Text(strings.saveBtn)
                            }
                        }
                    }
                }

                TvSettingsTab.DOWNLOADS -> {
                    item {
                        TvSettingsSection(strings.settingsDownloadLocationSection) {
                            Text(strings.storageChooseVolumeLabel, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${strings.currentFolderLabel} : ${settings.downloadFolderName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                storageVolumes.forEach { vol ->
                                    val selected = settings.downloadTreeUri == vol.uriString
                                    val freeFormatted = Formatter.formatShortFileSize(context, vol.freeSpaceBytes)
                                    val title = if (vol.isRemovable) {
                                        "${strings.storageRemovableLabel}: ${vol.label}"
                                    } else {
                                        strings.storageInternalLabel
                                    }
                                    TvFocusableButton(
                                        selected = selected,
                                        onClick = { onSelectStorageVolume(vol) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            if (vol.isRemovable) Icons.Rounded.Usb else Icons.Rounded.Storage,
                                            null,
                                            Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(title, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = strings.storageFreeSpaceFormat(freeFormatted),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (selected) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (selected) {
                                            Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                            TvFocusableButton(onClick = onPickSafFolder) {
                                Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(strings.chooseFolderBtn)
                            }
                            HorizontalDivider()
                            TvSettingsSwitchRow(strings.askLocationEveryTime, settings.askDownloadLocation, onAskLocationChange)
                            TvSettingsSwitchRow(strings.askFormatQualityEveryTime, settings.askFormatQuality, onAskFormatQualityChange)
                            TvSettingsSwitchRow(strings.downloadProtectionMusicLabel, settings.protectedAudioDownloads, onProtectedAudioChange)
                            TvSettingsSwitchRow(strings.downloadProtectionVideoLabel, settings.protectedVideoDownloads, onProtectedVideoChange)
                        }
                    }

                    item {
                        TvSettingsSection(strings.defaultDownloadPrefsTitle) {
                            Text(strings.defaultDownloadModeLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    DownloadMode.VIDEO to strings.downloadModeVideo,
                                    DownloadMode.AUDIO to strings.downloadModeAudio,
                                    DownloadMode.BOTH to strings.downloadModeBoth
                                ).forEach { (mode, lbl) ->
                                    TvFocusableButton(
                                        selected = settings.defaultDownloadMode == mode,
                                        onClick = {
                                            onSaveDefaultFormats(
                                                mode,
                                                settings.defaultVideoContainer,
                                                settings.defaultVideoQuality,
                                                settings.defaultAudioFormat,
                                                settings.defaultAudioBitrate
                                            )
                                        }
                                    ) {
                                        Text(lbl)
                                    }
                                }
                            }
                            Text(strings.resolutionLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(2160, 1440, 1080, 720, 480).forEach { q ->
                                    TvFocusableButton(
                                        selected = settings.defaultVideoQuality == q,
                                        onClick = {
                                            onSaveDefaultFormats(
                                                settings.defaultDownloadMode,
                                                settings.defaultVideoContainer,
                                                q,
                                                settings.defaultAudioFormat,
                                                settings.defaultAudioBitrate
                                            )
                                        }
                                    ) {
                                        Text("${q}p")
                                    }
                                }
                            }
                            Text(strings.audioFormatLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AudioFormat.entries.forEach { fmt ->
                                    TvFocusableButton(
                                        selected = settings.defaultAudioFormat == fmt,
                                        onClick = {
                                            onSaveDefaultFormats(
                                                settings.defaultDownloadMode,
                                                settings.defaultVideoContainer,
                                                settings.defaultVideoQuality,
                                                fmt,
                                                settings.defaultAudioBitrate
                                            )
                                        }
                                    ) {
                                        Text(fmt.ext.uppercase())
                                    }
                                }
                            }
                            Text(strings.maxConcurrentDownloadsLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(1, 2, 3).forEach { c ->
                                    TvFocusableButton(selected = settings.maxConcurrentDownloads == c, onClick = { onMaxConcurrentChange(c) }) {
                                        Text("$c")
                                    }
                                }
                            }
                            Text(strings.concurrentFragmentsLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(1, 2, 4, 8).forEach { f ->
                                    TvFocusableButton(selected = settings.concurrentFragments == f, onClick = { onConcurrentFragmentsChange(f) }) {
                                        Text("$f")
                                    }
                                }
                            }
                        }
                    }
                }

                TvSettingsTab.ACCOUNTS -> {
                    item {
                        TvVMTubeAccountCard(
                            syncState = vmtubeSyncState,
                            accountManager = accountManager,
                            onSignIn = onVMTubeSignIn,
                            onSignUp = onVMTubeSignUp,
                            onSignOut = onVMTubeSignOut,
                            onSyncNow = onVMTubeSyncNow,
                            onSessionSyncChange = onVMTubeSessionSyncChange
                        )
                    }

                    item {
                        TvSettingsSection(strings.settingsGoogleSection) {
                            if (settings.isGoogleSignedIn) {
                                Text(strings.googleSignedInAs(settings.googleAccountName ?: "Google"), style = MaterialTheme.typography.titleSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TvFocusableButton(onClick = onSyncGoogleNow) {
                                        Icon(Icons.Rounded.Sync, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.googleSyncNowBtn)
                                    }
                                    TvFocusableButton(onClick = onSignOutGoogle) {
                                        Icon(Icons.AutoMirrored.Rounded.Logout, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.googleSignOutBtn)
                                    }
                                }
                            } else {
                                Text(strings.googleLocalModeDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    TvFocusableButton(onClick = onPairGoogleQr) {
                                        Icon(Icons.Rounded.QrCode2, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.tvPairWithPhoneQrBtn)
                                    }
                                    TvFocusableButton(onClick = onSignInGoogleTv) {
                                        Icon(Icons.AutoMirrored.Rounded.Login, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.tvManualWebViewLoginBtn)
                                    }
                                }
                            }
                            Text(strings.historySyncModeLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    HistorySyncMode.BOTH to strings.historySyncBoth,
                                    HistorySyncMode.GOOGLE_ONLY to strings.historySyncGoogle,
                                    HistorySyncMode.LOCAL_ONLY to strings.historySyncLocal
                                ).forEach { (m, l) ->
                                    TvFocusableButton(selected = settings.historySyncMode == m, onClick = { onHistorySyncModeChange(m) }) {
                                        Text(l)
                                    }
                                }
                            }
                            Text(strings.recoModeLabel, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    RecommendationMode.BOTH to strings.recoModeBoth,
                                    RecommendationMode.ONLINE_GOOGLE to strings.recoModeOnline,
                                    RecommendationMode.LOCAL_OFFLINE to strings.recoModeLocal
                                ).forEach { (m, l) ->
                                    TvFocusableButton(selected = settings.recommendationMode == m, onClick = { onRecommendationModeChange(m) }) {
                                        Text(l)
                                    }
                                }
                            }
                            TvSettingsSwitchRow(strings.privateBrowsingLabel, settings.privateBrowsingEnabled, onPrivateBrowsingChange)
                        }
                    }

                    item {
                        TvSettingsSection(strings.settingsDiscordSection) {
                            val connected = discordState.isConnected || settings.discordConnected
                            if (connected) {
                                val name = discordState.displayName ?: settings.discordDisplayName ?: discordState.username ?: "Discord"
                                Text(strings.discordConnectedAs(name), style = MaterialTheme.typography.titleSmall)
                                TvSettingsSwitchRow(strings.discordRpcEnableLabel, settings.discordRpcEnabled, onDiscordRpcEnabledChange)
                                TvSettingsSwitchRow(strings.discordRpcInPrivateLabel, settings.discordRpcInPrivateMode, onDiscordRpcInPrivateModeChange)
                                TvFocusableButton(onClick = onDisconnectDiscord) {
                                    Icon(Icons.AutoMirrored.Rounded.Logout, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.discordDisconnectBtn)
                                }
                            } else {
                                Text(strings.discordNotConnectedDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    TvFocusableButton(onClick = onPairDiscordQr) {
                                        Icon(Icons.Rounded.QrCode2, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.tvPairWithPhoneQrBtn)
                                    }
                                    TvFocusableButton(onClick = onConnectDiscordTv) {
                                        Icon(Icons.AutoMirrored.Rounded.Login, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.tvManualWebViewLoginBtn)
                                    }
                                }
                            }
                        }
                    }
                }

                TvSettingsTab.SYSTEM -> {
                    item {
                        TvSettingsSection(strings.tvRemoteControlSection) {
                            TvSettingsSwitchRow(
                                label = strings.tvRemoteControlEnableLabel,
                                checked = settings.tvRemoteControlEnabled,
                                onCheckedChange = onTvRemoteControlEnabledChange
                            )
                            Text(
                                text = strings.tvRemoteControlDesc(remoteEndpoint.ifBlank { "---" }),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (remoteConnectedCount > 0) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    item {
                        TvSettingsSection(strings.settingsUpdatesSection) {
                            Text(
                                text = "${strings.currentVersionLabel} : ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.bodySmall
                            )
                            TvSettingsSwitchRow(strings.autoCheckUpdatesLabel, settings.autoCheckUpdates, onAutoCheckUpdatesChange)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TvFocusableButton(
                                    onClick = onCheckUpdatesNow,
                                    enabled = updateState.status != AppUpdateStatus.CHECKING
                                ) {
                                    Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.checkUpdatesNowBtn)
                                }
                                if (updateState.status == AppUpdateStatus.UPDATE_AVAILABLE || updateState.status == AppUpdateStatus.READY_TO_INSTALL) {
                                    TvFocusableButton(onClick = onOpenUpdateDialog) {
                                        Text(strings.settingsUpdateBadge)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        TvSettingsSection(strings.settingsMaintenanceSection) {
                            Text(
                                text = "${strings.ytdlpStatusLabel}: ${engineState.ytDlpVersion ?: "..."} • ${strings.ffmpegStatusLabel}: ${if (engineState.ffmpegAvailable) "OK" else "Off"}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TvFocusableButton(onClick = onUpdateYtDlp, enabled = !engineState.isUpdating) {
                                    Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.updateYtdlpBtn)
                                }
                                TvFocusableButton(onClick = onOpenLogs) {
                                    Icon(Icons.Rounded.Description, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.viewLogsBtn)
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
private fun TvVMTubeAccountCard(
    syncState: VMTubeSyncUiState,
    accountManager: VMTubeAccountManager,
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String) -> Unit,
    onSignOut: () -> Unit,
    onSyncNow: () -> Unit,
    onSessionSyncChange: (Boolean) -> Unit
) {
    val strings = LocalAppStrings.current
    var tvSession by remember { mutableStateOf<VMTubeAccountManager.TvDeviceStartSession?>(null) }
    var remainingSeconds by remember { mutableIntStateOf(0) }
    var qrError by remember { mutableStateOf<String?>(null) }
    var codeNonce by remember { mutableIntStateOf(0) }
    var emailDraft by rememberSaveable { mutableStateOf("") }
    var passwordDraft by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(syncState.isConnected, codeNonce) {
        if (syncState.isConnected) {
            tvSession = null
            return@LaunchedEffect
        }
        qrError = null
        val started = accountManager.startTvDeviceAuth().getOrElse { err ->
            qrError = err.message
            return@LaunchedEffect
        }
        tvSession = started
        remainingSeconds = started.expiresInSeconds
        while (!syncState.isConnected && remainingSeconds > 0) {
            delay(3_000L)
            remainingSeconds = (remainingSeconds - 3).coerceAtLeast(0)
            when (val res = accountManager.pollTvDeviceAuthOnce(started.code)) {
                VMTubeAccountManager.TvDevicePollResult.Approved -> break
                VMTubeAccountManager.TvDevicePollResult.Expired,
                VMTubeAccountManager.TvDevicePollResult.Invalid -> {
                    codeNonce++
                    break
                }
                is VMTubeAccountManager.TvDevicePollResult.Error -> {
                    qrError = res.message
                }
                VMTubeAccountManager.TvDevicePollResult.Pending -> Unit
            }
        }
    }

    TvSettingsSection(strings.settingsVMTubeAccountSection) {
        if (syncState.isConnected) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.AccountCircle, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(strings.vmtubeAccountSignedInAs(syncState.email ?: "VMTube"), style = MaterialTheme.typography.titleSmall)
                    val lastSyncText = remember(syncState.lastSyncedAtMs) {
                        if (syncState.lastSyncedAtMs > 0L) {
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(syncState.lastSyncedAtMs))
                        } else {
                            strings.vmtubeAccountNeverSynced
                        }
                    }
                    Text(strings.vmtubeAccountLastSyncLabel(lastSyncText), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvFocusableButton(onClick = onSyncNow, enabled = !syncState.isSyncing) {
                    if (syncState.isSyncing) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Sync, null, Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(if (syncState.isSyncing) strings.vmtubeAccountSyncingLabel else strings.vmtubeAccountSyncNowBtn)
                }
                TvFocusableButton(onClick = onSignOut) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.vmtubeAccountSignOutBtn)
                }
            }
            TvSettingsSwitchRow(strings.vmtubeAccountSessionSyncLabel, syncState.syncPlaybackSessionEnabled, onSessionSyncChange)
        } else {
            val activeSession = tvSession
            val qrBitmap = remember(activeSession?.approveUri) {
                activeSession?.approveUri?.let { QrCodeBitmapGenerator.generate(it, sizePx = 280) }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (qrBitmap != null) {
                    Surface(color = Color.White, shape = RoundedCornerShape(12.dp)) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "QR",
                            modifier = Modifier
                                .padding(8.dp)
                                .size(144.dp)
                        )
                    }
                } else {
                    Box(Modifier.size(144.dp), contentAlignment = Alignment.Center) {
                        if (qrError != null) Icon(Icons.Rounded.QrCode2, null, Modifier.size(48.dp))
                        else CircularProgressIndicator()
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(strings.tvQrScanHint, style = MaterialTheme.typography.bodySmall)
                    if (activeSession != null) {
                        Text(
                            text = activeSession.code,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = strings.tvCodeExpireIn(UrlParser.formatDuration(remainingSeconds.toLong())),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (!qrError.isNullOrBlank()) {
                        Text(qrError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    TvFocusableButton(onClick = { codeNonce++ }) {
                        Icon(Icons.Rounded.Tv, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.tvRegenerateCodeBtn)
                    }
                }
            }

            HorizontalDivider()
            Text(strings.tvEmailLoginSection, style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = emailDraft,
                    onValueChange = { emailDraft = it },
                    label = { Text(strings.vmtubeAccountEmailLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = passwordDraft,
                    onValueChange = { passwordDraft = it },
                    label = { Text(strings.vmtubeAccountPasswordLabel) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.weight(1f)
                )
            }
            if (!syncState.lastError.isNullOrBlank()) {
                Text(syncState.lastError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvFocusableButton(
                    onClick = { onSignIn(emailDraft, passwordDraft) },
                    enabled = !syncState.isAuthenticating && emailDraft.isNotBlank() && passwordDraft.isNotBlank()
                ) {
                    Text(strings.vmtubeAccountSignInBtn)
                }
                TvFocusableButton(
                    onClick = { onSignUp(emailDraft, passwordDraft) },
                    enabled = !syncState.isAuthenticating && emailDraft.isNotBlank() && passwordDraft.length >= 6
                ) {
                    Text(strings.vmtubeAccountSignUpBtn)
                }
            }
        }
        Text(strings.vmtubeAccountLocalOnlyNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TvSettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
private fun TvSettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    TvFocusableButton(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
fun TvAccountPairingOverlay(
    pairScope: TvPairScope,
    onCredentialsReceived: (TvGoogleSessionPayload?, TvDiscordSessionPayload?) -> Unit,
    onClose: () -> Unit
) {
    val strings = LocalAppStrings.current
    var sessionNonce by remember { mutableIntStateOf(0) }
    var activeSession by remember { mutableStateOf<TvAccountPairingSession?>(null) }
    var serverError by remember { mutableStateOf<String?>(null) }
    var remainingSeconds by remember { mutableLongStateOf(0L) }
    val closeFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(70L)
        runCatching { closeFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            color = Color.Black.copy(alpha = 0.82f),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth(0.76f)
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Text(
                            text = strings.tvPairOverlayTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = strings.tvPairOverlayHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val session = activeSession
                        val qrBitmap = remember(session?.qrUrl) {
                            session?.qrUrl?.let { QrCodeBitmapGenerator.generate(it, sizePx = 360) }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (qrBitmap != null) {
                                Surface(color = Color.White, shape = RoundedCornerShape(16.dp)) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "QR",
                                        modifier = Modifier
                                            .padding(12.dp)
                                            .size(210.dp)
                                    )
                                }
                            } else {
                                Box(Modifier.size(210.dp), contentAlignment = Alignment.Center) {
                                    if (serverError != null) Icon(Icons.Rounded.QrCode2, null, Modifier.size(64.dp))
                                    else CircularProgressIndicator()
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (session != null) {
                                    Text(
                                        text = "${strings.tvPairPinLabel} :",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = session.pin,
                                        style = MaterialTheme.typography.displaySmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${strings.tvPairAddressLabel} : ${session.host}:${session.port}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = strings.tvCodeExpireIn(UrlParser.formatDuration(remainingSeconds)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else if (!serverError.isNullOrBlank()) {
                                    Text(
                                        text = serverError!!,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                Text(
                                    text = strings.tvPairLocalOnlySecurityNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)
                        ) {
                            TvFocusableButton(onClick = { sessionNonce++ }) {
                                Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.tvRegenerateCodeBtn)
                            }
                            TvFocusableButton(
                                onClick = onClose,
                                modifier = Modifier.focusRequester(closeFocus)
                            ) {
                                Text(strings.tvWebViewBackBtn)
                            }
                        }
                    }
                }
            }
        }
    }
    DisposableEffect(pairScope, sessionNonce) {
        serverError = null
        val server = TvAccountPairingServer { google, discord ->
            onCredentialsReceived(google, discord)
        }
        val started = server.start(pairScope)
        started.onSuccess { s ->
            activeSession = s
            remainingSeconds = ((s.expiresAtMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
        }.onFailure { err ->
            activeSession = null
            serverError = err.message ?: strings.tvPairNoLanError
        }
        onDispose {
            server.stop()
        }
    }

    LaunchedEffect(activeSession?.expiresAtMs) {
        val exp = activeSession?.expiresAtMs ?: return@LaunchedEffect
        while (true) {
            val rem = ((exp - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
            remainingSeconds = rem
            if (rem <= 0L) break
            delay(1_000L)
        }
    }

    LaunchedEffect(Unit) {
        delay(70L)
        runCatching { closeFocus.requestFocus() }
    }
}
