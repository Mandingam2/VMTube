package com.vmtube.app.tv

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.i18n.stringsForLanguage
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.LikeRating
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.ui.VMTubeViewModel
import com.vmtube.app.ui.components.UpdateDialog
import com.vmtube.app.ui.screens.LogsScreen
import com.vmtube.app.ui.theme.ArtworkThemeExtractor
import com.vmtube.app.ui.theme.ColorThemePalette
import com.vmtube.app.ui.theme.SuccessGreen
import com.vmtube.app.ui.theme.VMTubeTheme
import com.vmtube.cast.protocol.CastPaletteColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TvAppRoot(
    incomingSharedText: String?,
    onSharedTextConsumed: () -> Unit,
    remoteOpenPlayerTrigger: Int,
    remoteEndpoint: String,
    remoteConnectedCount: Int,
    remoteShowLyrics: Boolean? = null,
    remoteLyricsTrigger: Int = 0,
    vm: VMTubeViewModel = viewModel()
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val contentMode by vm.contentMode.collectAsStateWithLifecycle()
    val homeState by vm.homeState.collectAsStateWithLifecycle()
    val searchState by vm.searchState.collectAsStateWithLifecycle()
    val playlistState by vm.playlistState.collectAsStateWithLifecycle()
    val googleSync by vm.googleSync.collectAsStateWithLifecycle()
    val remotePickerPlaylists by vm.remotePickerPlaylists.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val jobs by vm.jobs.collectAsStateWithLifecycle()
    val isDownloadQueuePaused by vm.isDownloadQueuePaused.collectAsStateWithLifecycle()
    val localHistory by vm.localHistory.collectAsStateWithLifecycle()
    val localPlaylists by vm.localPlaylists.collectAsStateWithLifecycle()
    val watchProgressMap by vm.watchProgress.collectAsStateWithLifecycle()
    val playerState by vm.playerState.collectAsStateWithLifecycle()
    val activeExoPlayer by vm.activePlayer.collectAsStateWithLifecycle()
    val engineState by vm.engineState.collectAsStateWithLifecycle()
    val updateState by vm.updateState.collectAsStateWithLifecycle()
    val discordState by vm.discordState.collectAsStateWithLifecycle()
    val vmtubeSyncState by vm.vmtubeSyncState.collectAsStateWithLifecycle()

    val strings = stringsForLanguage(settings.language)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0=Home, 1=Search, 2=Library, 3=Settings
    var isPlayerOpen by rememberSaveable { mutableStateOf(false) }
    var showTvAudioLyrics by rememberSaveable { mutableStateOf(false) }
    var navRailFocused by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }

    var pendingActionItem by remember { mutableStateOf<MediaItem?>(null) }
    var pendingDownloadItem by remember { mutableStateOf<MediaItem?>(null) }
    var pendingPlaylistItem by remember { mutableStateOf<MediaItem?>(null) }
    var pendingDeleteDownload by remember { mutableStateOf<DownloadedMedia?>(null) }

    var showSettingsDrawer by remember { mutableStateOf(false) }
    var showLyricsDrawer by remember { mutableStateOf(false) }
    var showCounterpartDrawer by remember { mutableStateOf(false) }
    var counterpartMode by remember { mutableStateOf(PlaybackMode.VIDEO) }

    var webViewAuthKind by remember { mutableStateOf<TvWebViewAuthKind?>(null) }
    var webViewAuthUrl by remember { mutableStateOf("") }
    var accountPairScope by remember { mutableStateOf<TvPairScope?>(null) }

    var storageVolumes by remember {
        mutableStateOf(vm.storageManager.listAvailableDownloadVolumes())
    }

    LaunchedEffect(activeTab) {
        if (activeTab == 3) {
            storageVolumes = vm.storageManager.listAvailableDownloadVolumes()
        }
    }

    LaunchedEffect(remoteOpenPlayerTrigger) {
        if (remoteOpenPlayerTrigger > 0 && playerState.hasActiveSession) {
            isPlayerOpen = true
        }
    }

    LaunchedEffect(remoteLyricsTrigger) {
        if (remoteLyricsTrigger > 0 && remoteShowLyrics != null) {
            showTvAudioLyrics = remoteShowLyrics
        }
    }

    LaunchedEffect(incomingSharedText) {
        val raw = incomingSharedText?.trim().orEmpty()
        if (raw.isEmpty()) return@LaunchedEffect
        onSharedTextConsumed()
        when (val parsed = UrlParser.parse(raw, contentMode)) {
            is com.vmtube.app.core.util.ParsedInput.Video -> {
                val targetMode = if (parsed.contentMode == ContentMode.YOUTUBE_MUSIC) PlaybackMode.AUDIO else PlaybackMode.VIDEO
                vm.setContentMode(parsed.contentMode)
                vm.openParsedVideo(parsed, preferredMode = targetMode)
                isPlayerOpen = true
            }
            is com.vmtube.app.core.util.ParsedInput.PlaylistOrMix -> {
                vm.setContentMode(parsed.contentMode)
                vm.openPlaylistOrMix(parsed.playlistId, parsed.seedVideoId, parsed.contentMode, parsed.normalizedUrl)
            }
            is com.vmtube.app.core.util.ParsedInput.SearchQuery -> {
                activeTab = 1
                vm.updateSearchQuery(parsed.query)
                vm.submitSearchOrUrl(parsed.query)
            }
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            vm.onFolderPicked(uri)
            storageVolumes = vm.storageManager.listAvailableDownloadVolumes()
        }
    }

    fun showToast(msg: String) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    fun openAndPlay(item: MediaItem, queue: List<MediaItem> = listOf(item)) {
        if (UrlParser.isPlaylistMediaItem(item)) {
            vm.openPlaylistItem(item)
        } else {
            vm.openOrPlayItem(item, queue = queue)
            isPlayerOpen = true
        }
    }

    fun startSingleDownload(item: MediaItem, mode: DownloadMode) {
        val cfg = vm.buildDefaultDownloadConfig(item, modeOverride = mode)
        scope.launch {
            val res = vm.executeDownload(cfg, batchItems = null, dontAskLocationAgain = false, dontAskFormatQualityAgain = false)
            showToast(
                if (res.enqueuedJobs > 0) strings.downloadQueuedToast
                else strings.downloadAlreadyDownloadedToast
            )
        }
    }

    val activeArtworkUrl = if (!playerState.hasActiveSession) "" else {
        playerState.displayThumbnailUrl.ifBlank { playerState.currentItem?.thumbnailUrl.orEmpty() }
    }
    var adaptivePalette by remember { mutableStateOf<ColorThemePalette?>(null) }
    var meshPalette by remember { mutableStateOf<CastPaletteColors?>(null) }

    LaunchedEffect(activeArtworkUrl, settings.adaptiveThemeEnabled) {
        if (activeArtworkUrl.isBlank()) {
            adaptivePalette = null
            meshPalette = null
            return@LaunchedEffect
        }
        val cachedMesh = vm.playerController.getCachedArtworkMeshPalette(activeArtworkUrl)
        if (cachedMesh != null) meshPalette = cachedMesh
        else {
            meshPalette = withContext(Dispatchers.IO) {
                vm.playerController.getArtworkMeshPalette(activeArtworkUrl)
            }
        }
        if (settings.adaptiveThemeEnabled) {
            val cached = ArtworkThemeExtractor.getCached(activeArtworkUrl)
            adaptivePalette = cached ?: withContext(Dispatchers.IO) {
                vm.playerController.getArtworkBytes(activeArtworkUrl)?.let { bytes ->
                    ArtworkThemeExtractor.extractPaletteFromBytes(bytes)
                        ?.also { ArtworkThemeExtractor.putCached(activeArtworkUrl, it) }
                }
            }
        } else {
            adaptivePalette = null
        }
    }

    VMTubeTheme(
        themePreference = settings.theme,
        colorTheme = settings.colorTheme,
        dynamicColor = settings.dynamicColor,
        adaptivePalette = adaptivePalette
    ) {
        CompositionLocalProvider(LocalAppStrings provides strings) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize()
            ) {
                val railWidth by animateDpAsState(if (navRailFocused) 224.dp else 78.dp, label = "tv_rail_w")

                if (!isPlayerOpen && !playlistState.isOpen) {
                    Row(modifier = Modifier.fillMaxSize()) {
                    // Left collapsible TV Navigation Rail
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .width(railWidth)
                            .fillMaxHeight()
                            .onFocusChanged { navRailFocused = it.hasFocus }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val navItems: List<Triple<Int, ImageVector, String>> = listOf(
                                Triple(0, Icons.Rounded.Home, strings.navHome),
                                Triple(1, Icons.Rounded.Search, strings.navSearch),
                                Triple(2, Icons.Rounded.LibraryMusic, strings.navLibrary),
                                Triple(3, Icons.Rounded.Settings, strings.navSettings)
                            )
                            navItems.forEach { (tabIdx, icon, label) ->
                                TvFocusableButton(
                                    selected = activeTab == tabIdx,
                                    onClick = { activeTab = tabIdx },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(icon, label, Modifier.size(22.dp))
                                    if (navRailFocused) {
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Main Content Column (Top Header + Browse Screen)
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TvLogoHeader()
                            Spacer(Modifier.weight(1f))

                            if (remoteConnectedCount > 0) {
                                Surface(
                                    color = SuccessGreen.copy(alpha = 0.20f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = strings.tvRemoteConnectedBadge(remoteConnectedCount),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SuccessGreen,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            if (playerState.hasActiveSession) {
                                TvFocusableButton(onClick = { isPlayerOpen = true }) {
                                    Icon(Icons.Rounded.PlayCircleOutline, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.tvNowPlayingBtn, maxLines = 1)
                                }
                            }

                            TvFocusableButton(
                                selected = contentMode == ContentMode.YOUTUBE,
                                onClick = { vm.setContentMode(ContentMode.YOUTUBE) }
                            ) {
                                Text(strings.modeYouTube)
                            }
                            TvFocusableButton(
                                selected = contentMode == ContentMode.YOUTUBE_MUSIC,
                                onClick = { vm.setContentMode(ContentMode.YOUTUBE_MUSIC) }
                            ) {
                                Text(strings.modeYouTubeMusic)
                            }

                            TvFocusableButton(
                                selected = settings.privateBrowsingEnabled,
                                onClick = {
                                    val next = !settings.privateBrowsingEnabled
                                    vm.setPrivateBrowsing(next)
                                    showToast(if (next) strings.privateBrowsingEnabledToast else strings.privateBrowsingDisabledToast)
                                }
                            ) {
                                Icon(Icons.Rounded.VisibilityOff, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.tvPrivateModeShort)
                            }

                            TvFocusableIconButton(
                                icon = Icons.Rounded.Search,
                                contentDescription = strings.navSearch,
                                selected = activeTab == 1,
                                onClick = { activeTab = 1 },
                                size = 44.dp,
                                iconSize = 22.dp,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = settings.privateBrowsingEnabled) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${strings.privateBrowsingBannerTitle} — ${strings.privateBrowsingBannerSubtitle}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            when (activeTab) {
                                0 -> TvHomeScreen(
                                    homeState = homeState,
                                    contentMode = contentMode,
                                    watchProgressMap = watchProgressMap,
                                    onOpenItem = { item, list -> openAndPlay(item, list) },
                                    onOpenItemActions = { pendingActionItem = it },
                                    onRefresh = { vm.loadHomeFeed(force = true, userInitiated = true) },
                                    onLoadMore = { vm.loadMoreHomeFeed() }
                                )
                                1 -> TvSearchScreen(
                                    searchState = searchState,
                                    contentMode = contentMode,
                                    recentSearches = settings.recentSearches,
                                    watchProgressMap = watchProgressMap,
                                    onQueryChange = { vm.updateSearchQuery(it) },
                                    onSubmit = { vm.submitSearchOrUrl(it) },
                                    onSelectSuggestion = { vm.selectSearchSuggestion(it) },
                                    onClearQuery = { vm.clearSearchQuery() },
                                    onFilterChange = { vm.setMusicSearchFilter(it) },
                                    onLoadMore = { vm.loadMoreSearchResults() },
                                    onOpenItem = { item, list -> openAndPlay(item, list) },
                                    onOpenItemActions = { pendingActionItem = it }
                                )
                                2 -> TvLibraryScreen(
                                    downloads = downloads,
                                    jobs = jobs,
                                    isQueuePaused = isDownloadQueuePaused,
                                    localHistory = localHistory,
                                    localPlaylists = localPlaylists,
                                    googleSync = googleSync,
                                    isGoogleSignedIn = settings.isGoogleSignedIn,
                                    watchProgressMap = watchProgressMap,
                                    onPlayDownloaded = { dl ->
                                        val mode = if (dl.hasVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO
                                        vm.playerController.playItem(
                                            item = dl.toMediaItem(),
                                            preferredMode = mode,
                                            queue = downloads.map { it.toMediaItem() },
                                            startIndex = downloads.indexOfFirst { it.mediaId == dl.mediaId }.coerceAtLeast(0)
                                        )
                                        isPlayerOpen = true
                                    },
                                    onDeleteDownloadedClick = { pendingDeleteDownload = it },
                                    onCancelJob = { vm.downloadManager.cancelJob(it) },
                                    onRetryJob = { vm.downloadManager.retryJob(it) },
                                    onTogglePauseDownloads = { vm.downloadManager.toggleQueuePaused() },
                                    onClearCompletedJobs = { vm.downloadManager.clearCompleted() },
                                    onPlayHistoryItem = { item, list -> openAndPlay(item, list) },
                                    onClearLocalHistory = { vm.clearLocalWatchHistory() },
                                    onRefreshGoogleSync = { vm.refreshGoogleSync() },
                                    onCreateLocalPlaylist = { name ->
                                        scope.launch {
                                            vm.database.createPlaylist(name)
                                            showToast(strings.playlistCreatedToast(name))
                                        }
                                    },
                                    onOpenLocalPlaylist = { vm.openLocalPlaylist(it) },
                                    onOpenGooglePlaylist = { pl ->
                                        vm.openPlaylistOrMix(pl.id, null, contentMode)
                                    },
                                    onOpenActions = { pendingActionItem = it }
                                )
                                else -> TvSettingsScreen(
                                    settings = settings,
                                    engineState = engineState,
                                    updateState = updateState,
                                    discordState = discordState,
                                    vmtubeSyncState = vmtubeSyncState,
                                    storageVolumes = storageVolumes,
                                    remoteEndpoint = remoteEndpoint,
                                    remoteConnectedCount = remoteConnectedCount,
                                    accountManager = vm.vmTubeAccountManager,
                                    onLanguageChange = { l -> scope.launch { vm.settingsRepo.setLanguage(l) } },
                                    onThemeChange = { t -> scope.launch { vm.settingsRepo.setTheme(t) } },
                                    onColorThemeChange = { ct -> scope.launch { vm.settingsRepo.setColorTheme(ct) } },
                                    onDynamicColorChange = { en -> scope.launch { vm.settingsRepo.setDynamicColor(en) } },
                                    onAdaptiveThemeChange = { en -> scope.launch { vm.settingsRepo.setAdaptiveThemeEnabled(en) } },
                                    onAnimatedBackgroundChange = { en -> scope.launch { vm.settingsRepo.setAnimatedPlayerBackground(en) } },
                                    onAutoplayChange = { en -> vm.playerController.setAutoplayEnabled(en) },
                                    onPreviewVideoQualityChange = { q -> scope.launch { vm.settingsRepo.setPreviewVideoQuality(q) } },
                                    onPreviewAudioQualityChange = { q -> scope.launch { vm.settingsRepo.setPreviewAudioQuality(q) } },
                                    onPreloadNextSecondsChange = { sec -> scope.launch { vm.settingsRepo.setPreloadNextSeconds(sec) } },
                                    onCrossfadeSecondsChange = { sec -> scope.launch { vm.settingsRepo.setCrossfadeSeconds(sec) } },
                                    onSponsorBlockEnabledChange = { en -> scope.launch { vm.settingsRepo.setSponsorBlockEnabled(en) } },
                                    onSponsorBlockSkipModeChange = { m -> scope.launch { vm.settingsRepo.setSponsorBlockSkipMode(m) } },
                                    onSponsorBlockAccurateCutChange = { acc -> scope.launch { vm.settingsRepo.setSponsorBlockAccurateCut(acc) } },
                                    onToggleSponsorCategory = { cat -> scope.launch { vm.settingsRepo.toggleSponsorBlockCategory(cat) } },
                                    onMusixmatchKeySave = { key ->
                                        scope.launch {
                                            vm.settingsRepo.setMusixmatchApiKey(key)
                                            if (!key.isNullOrBlank()) showToast(strings.musixmatchApiKeySaved)
                                        }
                                    },
                                    onSelectStorageVolume = { vol ->
                                        scope.launch {
                                            val lbl = if (vol.isRemovable) "${strings.storageRemovableLabel}: ${vol.label}" else vol.label
                                            vm.settingsRepo.setDownloadLocation(vol.uriString, lbl)
                                            showToast(lbl)
                                        }
                                    },
                                    onPickSafFolder = {
                                        runCatching { folderPickerLauncher.launch(null) }
                                            .onFailure { showToast(strings.playlistAddFailedToast) }
                                    },
                                    onAskLocationChange = { ask -> scope.launch { vm.settingsRepo.setAskDownloadLocation(ask) } },
                                    onAskFormatQualityChange = { ask -> scope.launch { vm.settingsRepo.setAskFormatQuality(ask) } },
                                    onProtectedAudioChange = { p -> scope.launch { vm.settingsRepo.setProtectedAudioDownloads(p) } },
                                    onProtectedVideoChange = { p -> scope.launch { vm.settingsRepo.setProtectedVideoDownloads(p) } },
                                    onSaveDefaultFormats = { mode, vCont, vQ, aFmt, aBr ->
                                        scope.launch {
                                            vm.settingsRepo.saveDefaultFormats(
                                                mode, vCont, vQ, aFmt, aBr,
                                                settings.defaultEmbedMetadata, settings.defaultEmbedThumbnail,
                                                settings.defaultEmbedSubs, settings.defaultDownloadLyrics
                                            )
                                        }
                                    },
                                    onMaxConcurrentChange = { c -> scope.launch { vm.settingsRepo.setMaxConcurrentDownloads(c) } },
                                    onConcurrentFragmentsChange = { f -> scope.launch { vm.settingsRepo.setConcurrentFragments(f) } },
                                    onVMTubeSignIn = { email, pwd ->
                                        scope.launch {
                                            if (vm.vmTubeAccountManager.signIn(email, pwd).isSuccess) {
                                                showToast(strings.vmtubeAccountSyncSuccessToast)
                                            }
                                        }
                                    },
                                    onVMTubeSignUp = { email, pwd ->
                                        scope.launch {
                                            val res = vm.vmTubeAccountManager.signUp(email, pwd)
                                            res.onSuccess { out ->
                                                showToast(
                                                    if (out == com.vmtube.app.data.network.VMTubeAccountManager.SignUpOutcome.EmailConfirmationRequired)
                                                        strings.vmtubeAccountEmailConfirmSent
                                                    else strings.vmtubeAccountSyncSuccessToast
                                                )
                                            }
                                        }
                                    },
                                    onVMTubeSignOut = { scope.launch { vm.vmTubeAccountManager.signOut() } },
                                    onVMTubeSyncNow = {
                                        scope.launch {
                                            if (vm.vmTubeAccountManager.syncNow("tv_manual", true)) {
                                                showToast(strings.vmtubeAccountSyncSuccessToast)
                                            }
                                        }
                                    },
                                    onVMTubeSessionSyncChange = { en -> vm.vmTubeAccountManager.setSyncPlaybackSessionEnabled(en) },
                                    onSignInGoogleTv = {
                                        webViewAuthUrl = "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"
                                        webViewAuthKind = TvWebViewAuthKind.GOOGLE
                                    },
                                    onPairGoogleQr = { accountPairScope = TvPairScope.GOOGLE },
                                    onSignOutGoogle = { vm.signOutGoogle() },
                                    onSyncGoogleNow = { vm.refreshGoogleSync() },
                                    onHistorySyncModeChange = { m -> vm.chooseHistorySyncMode(m) },
                                    onRecommendationModeChange = { m -> vm.setRecommendationMode(m) },
                                    onPrivateBrowsingChange = { en -> vm.setPrivateBrowsing(en) },
                                    onConnectDiscordTv = {
                                        scope.launch {
                                            webViewAuthUrl = vm.discordRpcManager.prepareOAuthAuthorizeUrl()
                                            webViewAuthKind = TvWebViewAuthKind.DISCORD
                                        }
                                    },
                                    onPairDiscordQr = { accountPairScope = TvPairScope.DISCORD },
                                    onDisconnectDiscord = { vm.discordRpcManager.disconnect() },
                                    onDiscordRpcEnabledChange = { en -> scope.launch { vm.settingsRepo.setDiscordRpcEnabled(en) } },
                                    onDiscordRpcInPrivateModeChange = { en -> scope.launch { vm.settingsRepo.setDiscordRpcInPrivateMode(en) } },
                                    onAutoCheckUpdatesChange = { en -> scope.launch { vm.settingsRepo.setAutoCheckUpdates(en) } },
                                    onCheckUpdatesNow = { vm.appUpdateManager.checkForUpdates(manual = true) },
                                    onOpenUpdateDialog = { vm.appUpdateManager.openUpdateDialogIfAvailable() },
                                    onUpdateYtDlp = { scope.launch { vm.ytDlpEngine.updateYtDlp() } },
                                    onOpenLogs = { showLogs = true },
                                    onTvRemoteControlEnabledChange = { en -> scope.launch { vm.settingsRepo.setTvRemoteControlEnabled(en) } }
                                )
                            }
                        }
                    }
                }
                }

                if (playlistState.isOpen && !isPlayerOpen) {
                    TvPlaylistScreen(
                        state = playlistState,
                        watchProgressMap = watchProgressMap,
                        onBack = { vm.closePlaylistScreen() },
                        onPlayAll = { shuffled ->
                            val items = playlistState.details?.items.orEmpty()
                            vm.playOpenPlaylist(items, 0, shuffled)
                            isPlayerOpen = true
                        },
                        onDownloadAll = { tracks ->
                            val first = tracks.firstOrNull() ?: return@TvPlaylistScreen
                            val cfg = vm.buildDefaultDownloadConfig(first)
                            scope.launch {
                                val res = vm.executeDownload(cfg, batchItems = tracks, false, false)
                                showToast(
                                    if (res.enqueuedJobs > 0) strings.downloadQueuedToast
                                    else strings.downloadAlreadyDownloadedToast
                                )
                            }
                        },
                        onPlayTrack = { track, idx ->
                            val list = playlistState.details?.items ?: listOf(track)
                            vm.playerController.playItem(
                                item = track,
                                preferredMode = if (track.contentMode == ContentMode.YOUTUBE_MUSIC) PlaybackMode.AUDIO else PlaybackMode.VIDEO,
                                queue = list,
                                startIndex = idx
                            )
                            isPlayerOpen = true
                        },
                        onOpenActions = { pendingActionItem = it },
                        onLoadMore = { vm.loadMorePlaylistItems() }
                    )
                }

                if (isPlayerOpen && playerState.hasActiveSession) {
                    val hasAnyPlayerOverlay = pendingActionItem != null ||
                        showSettingsDrawer ||
                        showCounterpartDrawer ||
                        showLyricsDrawer ||
                        pendingDownloadItem != null ||
                        pendingPlaylistItem != null ||
                        pendingDeleteDownload != null ||
                        webViewAuthKind != null ||
                        accountPairScope != null ||
                        showLogs ||
                        (updateState.showUpdateDialog && updateState.availableUpdate != null)
                    val cycleSpeedAction = {
                        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                        val curIdx = speeds.indexOfFirst { kotlin.math.abs(it - playerState.playbackSpeed) < 0.05f }
                        val nextSpd = speeds[(curIdx + 1) % speeds.size]
                        vm.playerController.setPlaybackSpeed(nextSpd)
                    }
                    val likeAction = {
                        vm.playerController.setLikeRating(
                            if (playerState.likeRating == LikeRating.LIKE) LikeRating.INDIFFERENT else LikeRating.LIKE
                        ) { ok, applied, needsSignIn ->
                            showToast(
                                when {
                                    needsSignIn -> strings.signInToRateToast
                                    !ok -> strings.playlistAddFailedToast
                                    applied == LikeRating.LIKE -> strings.likedAddedToast
                                    else -> strings.likedRemovedToast
                                }
                            )
                        }
                    }

                    if (playerState.playbackMode == PlaybackMode.AUDIO) {
                        TvAudioPlayerScreen(
                            state = playerState,
                            showLyrics = showTvAudioLyrics,
                            onToggleLyrics = { showTvAudioLyrics = !showTvAudioLyrics },
                            meshPalette = meshPalette,
                            animatedBackgroundEnabled = settings.animatedPlayerBackground,
                            watchProgressMap = watchProgressMap,
                            hasOpenOverlay = hasAnyPlayerOverlay,
                            onTogglePlayPause = { vm.playerController.togglePlayPause() },
                            onSeekTo = { vm.playerController.seekTo(it) },
                            onSkipNext = { vm.playerController.skipNext() },
                            onSkipPrevious = { vm.playerController.skipPrevious() },
                            onToggleShuffle = { vm.playerController.toggleShuffle() },
                            onCycleRepeat = { vm.playerController.cycleRepeatMode() },
                            onCycleSpeed = cycleSpeedAction,
                            onSwitchToVideo = { vm.playerController.switchPlaybackMode(PlaybackMode.VIDEO) },
                            onOpenSettingsDrawer = { showSettingsDrawer = true },
                            onOpenLyricsProvidersDrawer = {
                                showLyricsDrawer = true
                                vm.playerController.loadLyricsCandidates(null)
                            },
                            onOpenCounterpartDrawer = {
                                counterpartMode = PlaybackMode.AUDIO
                                showCounterpartDrawer = true
                                vm.playerController.loadCounterpartCandidates(PlaybackMode.AUDIO, null)
                            },
                            onDownloadCurrent = { pendingDownloadItem = playerState.currentItem },
                            onAddCurrentToPlaylist = { pendingPlaylistItem = playerState.currentItem },
                            onLikeCurrent = likeAction,
                            onConfirmSponsorSkip = { vm.playerController.confirmActiveSponsorSkip() },
                            onDismissSponsorPrompt = { vm.playerController.dismissActiveSponsorPrompt() },
                            onUndoSponsorSkip = { vm.playerController.undoLastSponsorSkip() },
                            onPlayQueueIndex = { idx -> vm.playerController.playQueueIndex(idx) },
                            onPlaySuggestion = { target ->
                                vm.playerController.playItem(target, preferredMode = PlaybackMode.AUDIO)
                            },
                            onLongPressItem = { pendingActionItem = it },
                            onLoadMoreSuggestions = { vm.playerController.loadMoreSuggestions() },
                            onRetryPlayback = { vm.playerController.retryCurrentPlayback() },
                            onClose = { isPlayerOpen = false }
                        )
                    } else {
                        TvVideoPlayerScreen(
                            state = playerState,
                            activePlayer = activeExoPlayer,
                            watchProgressMap = watchProgressMap,
                            hasOpenOverlay = hasAnyPlayerOverlay,
                            onTogglePlayPause = { vm.playerController.togglePlayPause() },
                            onSeekTo = { vm.playerController.seekTo(it) },
                            onSkipNext = { vm.playerController.skipNext() },
                            onSkipPrevious = { vm.playerController.skipPrevious() },
                            onToggleShuffle = { vm.playerController.toggleShuffle() },
                            onCycleRepeat = { vm.playerController.cycleRepeatMode() },
                            onCycleSpeed = cycleSpeedAction,
                            onToggleSubtitlesQuick = {
                                val nextSub = if (playerState.selectedSubtitleLang != null) {
                                    null
                                } else {
                                    playerState.availableSubtitles.firstOrNull {
                                        it.languageCode.startsWith(settings.language, ignoreCase = true)
                                    }?.languageCode ?: playerState.availableSubtitles.firstOrNull()?.languageCode
                                }
                                vm.playerController.selectSubtitleTrack(nextSub)
                            },
                            onSwitchToAudio = { vm.playerController.switchPlaybackMode(PlaybackMode.AUDIO) },
                            onOpenSettingsDrawer = { showSettingsDrawer = true },
                            onOpenCounterpartDrawer = {
                                counterpartMode = PlaybackMode.VIDEO
                                showCounterpartDrawer = true
                                vm.playerController.loadCounterpartCandidates(PlaybackMode.VIDEO, null)
                            },
                            onDownloadCurrent = { pendingDownloadItem = playerState.currentItem },
                            onAddCurrentToPlaylist = { pendingPlaylistItem = playerState.currentItem },
                            onLikeCurrent = likeAction,
                            onAcceptResumePrompt = { vm.playerController.acceptResumePrompt() },
                            onDismissResumePrompt = { vm.playerController.dismissResumePrompt() },
                            onConfirmSponsorSkip = { vm.playerController.confirmActiveSponsorSkip() },
                            onDismissSponsorPrompt = { vm.playerController.dismissActiveSponsorPrompt() },
                            onUndoSponsorSkip = { vm.playerController.undoLastSponsorSkip() },
                            onPlayQueueIndex = { idx -> vm.playerController.playQueueIndex(idx) },
                            onPlaySuggestion = { target ->
                                vm.playerController.playItem(target, preferredMode = PlaybackMode.VIDEO)
                            },
                            onLongPressItem = { pendingActionItem = it },
                            onLoadMoreSuggestions = { vm.playerController.loadMoreSuggestions() },
                            onRetryPlayback = { vm.playerController.retryCurrentPlayback() },
                            onClose = { isPlayerOpen = false }
                        )
                    }
                }

                // Right-side Drawers (work cleanly over both browse & players)
                TvMediaActionDrawer(
                    item = pendingActionItem,
                    onDismiss = { pendingActionItem = null },
                    onPlayNow = { openAndPlay(it) },
                    onPlayNext = { target ->
                        vm.playerController.playNextInQueue(listOf(target))
                        showToast(strings.addedToQueueNextToast)
                    },
                    onAddToQueue = { target ->
                        vm.playerController.addToQueue(listOf(target))
                        showToast(strings.addedToQueueEndToast)
                    },
                    onLike = { target ->
                        scope.launch {
                            val ok = vm.quickLikeItem(target)
                            showToast(if (ok) strings.likedAddedToast else strings.signInToRateToast)
                        }
                    },
                    onAddToPlaylist = { pendingPlaylistItem = it },
                    onDownload = { pendingDownloadItem = it },
                    onChangeCounterpart = { target, mode ->
                        if (playerState.currentItem?.id != target.id) {
                            vm.playerController.playItem(target, preferredMode = mode)
                        }
                        isPlayerOpen = true
                        counterpartMode = mode
                        showCounterpartDrawer = true
                        vm.playerController.loadCounterpartCandidates(mode, null)
                    }
                )

                TvPlayerSettingsDrawer(
                    visible = showSettingsDrawer,
                    playerState = playerState,
                    showLyrics = showTvAudioLyrics,
                    onSelectVideoQuality = { vm.playerController.selectVideoQuality(it) },
                    onSelectAudioTrack = { vm.playerController.selectAudioTrack(it) },
                    onSelectSubtitle = { vm.playerController.selectSubtitleTrack(it) },
                    onSetSpeed = { vm.playerController.setPlaybackSpeed(it) },
                    onToggleLyrics = {
                        showTvAudioLyrics = !showTvAudioLyrics
                        showSettingsDrawer = false
                    },
                    onOpenLyricsProviders = {
                        showLyricsDrawer = true
                        vm.playerController.loadLyricsCandidates(null)
                    },
                    onOpenCounterpartPicker = {
                        counterpartMode = playerState.playbackMode
                        showCounterpartDrawer = true
                        vm.playerController.loadCounterpartCandidates(playerState.playbackMode, null)
                    },
                    onSwitchMode = { vm.playerController.switchPlaybackMode(it) },
                    onDownload = { pendingDownloadItem = playerState.currentItem },
                    onAddToPlaylist = { pendingPlaylistItem = playerState.currentItem },
                    onDismiss = { showSettingsDrawer = false }
                )

                TvCounterpartPickerDrawer(
                    visible = showCounterpartDrawer,
                    targetMode = counterpartMode,
                    itemTitle = playerState.currentItem?.title.orEmpty(),
                    candidates = playerState.counterpartCandidates,
                    isLoading = playerState.isLoadingCounterpartCandidates,
                    hasOverride = if (counterpartMode == PlaybackMode.AUDIO) playerState.hasManualAudioCounterpart else playerState.hasManualVideoCounterpart,
                    onSearch = { q -> vm.playerController.loadCounterpartCandidates(counterpartMode, q) },
                    onSelectCandidate = { cand -> vm.playerController.selectManualCounterpart(counterpartMode, cand) },
                    onResetOverride = { vm.playerController.resetManualCounterpart(counterpartMode) },
                    onDismiss = { showCounterpartDrawer = false }
                )

                TvLyricsProviderDrawer(
                    visible = showLyricsDrawer,
                    candidates = playerState.lyricsCandidates,
                    isLoading = playerState.isLoadingLyricsCandidates,
                    showRomaji = playerState.showRomaji,
                    activeSource = playerState.lyrics?.source,
                    onToggleRomaji = { vm.playerController.toggleRomaji() },
                    onSearchCandidates = { q -> vm.playerController.loadLyricsCandidates(q) },
                    onSelectCandidate = { vm.playerController.selectLyricsCandidate(it) },
                    onRetryLyrics = { vm.playerController.retryLyrics() },
                    onDismiss = { showLyricsDrawer = false }
                )

                TvDownloadDrawer(
                    item = pendingDownloadItem,
                    onStartDownload = { item, mode -> startSingleDownload(item, mode) },
                    onDismiss = { pendingDownloadItem = null }
                )

                TvPlaylistPickerDrawer(
                    targetItem = pendingPlaylistItem,
                    localPlaylists = localPlaylists,
                    remoteState = remotePickerPlaylists,
                    isGoogleSignedIn = settings.isGoogleSignedIn,
                    contentMode = contentMode,
                    onAddToLocal = { pl, item ->
                        scope.launch {
                            vm.database.addTrackToPlaylist(pl.id, item)
                            showToast(strings.addedToPlaylistMsg(pl.title))
                        }
                    },
                    onCreateLocalAndAdd = { name, item ->
                        scope.launch {
                            val created = vm.database.createPlaylist(name)
                            vm.database.addTrackToPlaylist(created.id, item)
                            showToast(strings.addedToPlaylistMsg(created.title))
                        }
                    },
                    onAddToRemote = { pl, mode, item ->
                        scope.launch {
                            val ok = vm.addItemToRemotePlaylist(item, pl, mode)
                            showToast(if (ok) strings.addedToPlaylistMsg(pl.title) else strings.playlistAddFailedToast)
                        }
                    },
                    onRefreshRemote = { mode -> vm.refreshWritableRemotePlaylists(mode) },
                    onDismiss = { pendingPlaylistItem = null }
                )

                TvDeleteDownloadDrawer(
                    media = pendingDeleteDownload,
                    onDelete = { dl, mode -> vm.deleteDownloadedMedia(dl, mode) },
                    onDismiss = { pendingDeleteDownload = null }
                )

                webViewAuthKind?.let { kind ->
                    TvWebViewLoginOverlay(
                        kind = kind,
                        initialUrl = webViewAuthUrl,
                        onGoogleCookiesCaptured = { cookies ->
                            vm.handleGoogleCookiesCaptured(cookies)
                            webViewAuthKind = null
                            showToast(strings.googleSignedInAs("Google"))
                        },
                        onDiscordCallbackUri = { uri ->
                            vm.discordRpcManager.handleOAuthCallback(uri)
                            webViewAuthKind = null
                        },
                        onClose = { webViewAuthKind = null }
                    )
                }

                accountPairScope?.let { pairScope ->
                    TvAccountPairingOverlay(
                        pairScope = pairScope,
                        onCredentialsReceived = { google, discord ->
                            google?.let { vm.applyTransferredGoogleSession(it) }
                            discord?.let { vm.applyTransferredDiscordSession(it) }
                            accountPairScope = null
                            showToast(strings.tvPairSuccessToast)
                        },
                        onClose = { accountPairScope = null }
                    )
                }

                if (showLogs) {
                    LogsScreen(logger = vm.logger, onBack = { showLogs = false })
                }

                if (updateState.showUpdateDialog && updateState.availableUpdate != null) {
                    UpdateDialog(
                        updateState = updateState,
                        onDownloadAndInstall = { vm.appUpdateManager.downloadAndInstall() },
                        onCancelDownload = { vm.appUpdateManager.cancelDownload() },
                        onDismiss = { vm.appUpdateManager.dismissDialog() },
                        onIgnoreVersion = { vm.appUpdateManager.ignoreCurrentAvailableUpdate() }
                    )
                }
            }
        }
    }
}
