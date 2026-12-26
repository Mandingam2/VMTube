package com.vmtube.app.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vmtube.app.VMTubeApplication
import com.vmtube.app.ui.components.CastDeviceSheet
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.i18n.stringsForLanguage
import com.vmtube.app.core.model.AppSettings
import com.vmtube.app.core.model.AudioFormat
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.DownloadRequestConfig
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.FeedShelf
import com.vmtube.app.core.model.HistorySyncMode
import com.vmtube.app.core.model.HomeFeedPage
import com.vmtube.app.core.model.LikeRating
import com.vmtube.app.core.model.LocalPlaylist
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.MediaSearchPage
import com.vmtube.app.core.model.MusicSearchFilter
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.PlaylistDetails
import com.vmtube.app.core.model.RecommendationMode
import com.vmtube.app.core.model.ResolvedMediaInfo
import com.vmtube.app.core.model.SponsorBlockCategory
import com.vmtube.app.core.model.ThemePreference
import com.vmtube.app.core.model.VideoContainer
import com.vmtube.app.core.util.DownloadDeletionPlan
import com.vmtube.app.core.util.DownloadDeletionPolicy
import com.vmtube.app.core.util.ParsedInput
import com.vmtube.app.core.util.PlayerGestureMath
import com.vmtube.app.core.util.PrivacyPolicy
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.core.util.YouTubeCookieSanitizer
import com.vmtube.app.data.network.InnertubeAuthException
import com.vmtube.app.download.DownloadEnqueueResult
import com.vmtube.app.tv.TvAccountPairingClient
import com.vmtube.app.tv.TvDiscordSessionPayload
import com.vmtube.app.tv.TvGoogleSessionPayload
import com.vmtube.app.tv.TvPairDeepLink
import com.vmtube.app.ui.components.AnimatedNavigationBar
import com.vmtube.app.ui.components.DownloadSheet
import com.vmtube.app.ui.components.FullPlayerSheet
import com.vmtube.app.ui.components.HistorySyncChoiceDialog
import com.vmtube.app.ui.components.LocalWatchProgressMap
import com.vmtube.app.ui.components.MediaActionSheet
import com.vmtube.app.ui.components.MiniPlayerBar
import com.vmtube.app.ui.components.NavBarTabItem
import com.vmtube.app.ui.components.PlaylistPickerDialog
import com.vmtube.app.ui.components.UpdateDialog
import com.vmtube.app.ui.screens.GoogleLoginScreen
import com.vmtube.app.ui.screens.extractYouTubeCookiesFromWebView
import com.vmtube.app.ui.screens.HomeScreen
import com.vmtube.app.ui.screens.LibraryScreen
import com.vmtube.app.ui.screens.LogsScreen
import com.vmtube.app.ui.screens.PlaylistScreen
import com.vmtube.app.ui.screens.SearchScreen
import com.vmtube.app.ui.screens.SettingsScreen
import com.vmtube.app.ui.screens.TvAccountTransferDialog
import com.vmtube.app.ui.theme.ArtworkThemeExtractor
import com.vmtube.app.ui.theme.ColorThemePalette
import com.vmtube.app.ui.theme.VMTubeTheme
import com.vmtube.app.ui.theme.paletteFor
import com.vmtube.cast.protocol.CastPaletteColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong

data class HomeUiState(
    val shelves: List<FeedShelf> = emptyList(),
    val isLoading: Boolean = true,
    val isManualRefreshing: Boolean = false,
    val isOfflineFallback: Boolean = false,
    val continuationToken: String? = null,
    val isLoadingMore: Boolean = false,
    val canLoadMore: Boolean = true,
    val errorMessage: String? = null
)

data class SearchUiState(
    val query: String = "",
    val musicSearchFilter: MusicSearchFilter = MusicSearchFilter.ALL,
    val results: List<MediaItem> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val continuationToken: String? = null,
    val suggestions: List<String> = emptyList(),
    val isLoadingSuggestions: Boolean = false,
    val showSuggestions: Boolean = false,
    val errorMessage: String? = null,
    val hasSearched: Boolean = false
) {
    val canLoadMore: Boolean get() = !continuationToken.isNullOrBlank()
}

data class PlaylistUiState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val details: PlaylistDetails? = null,
    val contentMode: ContentMode = ContentMode.YOUTUBE,
    val errorMessage: String? = null
) {
    val canLoadMore: Boolean
        get() = details?.let { !it.isLocal && !it.continuationToken.isNullOrBlank() } == true
}

data class GoogleSyncState(
    val isSyncing: Boolean = false,
    val syncedHistory: List<MediaItem> = emptyList(),
    val syncedPlaylists: List<PlaylistDetails> = emptyList()
)

data class RemotePlaylistsPickerState(
    val isLoading: Boolean = false,
    val youtubePlaylists: List<PlaylistDetails> = emptyList(),
    val ytMusicPlaylists: List<PlaylistDetails> = emptyList()
)

data class PendingDownloadSheet(
    val item: MediaItem,
    val batchItems: List<MediaItem>? = null,
    val initialModeOverride: DownloadMode? = null,
    val locationOnlyMode: Boolean = false
)

data class PlaylistPickerTarget(
    val singleItem: MediaItem? = null,
    val communityPlaylist: PlaylistDetails? = null
)

class VMTubeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = VMTubeApplication.from(application)
    val settingsRepo = app.settingsRepository
    val database = app.database
    val storageManager = app.storageManager
    val playerController = app.playerController
    val downloadManager = app.downloadManager
    val ytDlpEngine = app.ytDlpEngine
    val appUpdateManager = app.appUpdateManager
    val discordRpcManager = app.discordRpcManager
    val castManager = app.castManager
    val logger = app.appLogger

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val downloads = database.downloads
    val localHistory = database.history
    val localPlaylists = database.playlists
    val watchProgress = database.watchProgress
    val jobs = downloadManager.jobs
    val isDownloadQueuePaused = downloadManager.isQueuePaused
    val isWaitingForWifi = downloadManager.isWaitingForWifi
    val playerState = playerController.uiState
    val activePlayer = playerController.activePlayer
    val engineState = ytDlpEngine.state
    val updateState = appUpdateManager.state
    val discordState = discordRpcManager.state
    val vmTubeAccountManager = app.vmTubeAccountManager
    val vmtubeSyncState = vmTubeAccountManager.uiState
    val castState = castManager.state

    private val _contentMode = MutableStateFlow(ContentMode.YOUTUBE)
    val contentMode: StateFlow<ContentMode> = _contentMode.asStateFlow()

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _playlistState = MutableStateFlow(PlaylistUiState())
    val playlistState: StateFlow<PlaylistUiState> = _playlistState.asStateFlow()

    private val _googleSync = MutableStateFlow(GoogleSyncState())
    val googleSync: StateFlow<GoogleSyncState> = _googleSync.asStateFlow()

    private val _remotePickerPlaylists = MutableStateFlow(RemotePlaylistsPickerState())
    val remotePickerPlaylists: StateFlow<RemotePlaylistsPickerState> = _remotePickerPlaylists.asStateFlow()

    private var initialModeLoaded = false
    private var homeLoadJob: Job? = null
    private var homeMoreJob: Job? = null
    private val homeLoadGeneration = AtomicLong(0L)
    private val homeExtraSeedsTried = hashSetOf<String>()
    private var searchJob: Job? = null
    private var searchMoreJob: Job? = null
    private val searchGeneration = AtomicLong(0L)
    private var searchSuggestionsJob: Job? = null
    private val searchSuggestionsGeneration = AtomicLong(0L)
    private var playlistJob: Job? = null
    private var playlistMoreJob: Job? = null
    private val playlistGeneration = AtomicLong(0L)
    private var activePlaylistQueueTag: String? = null
    private var activePlaylistQueueShuffled: Boolean = false

    init {
        viewModelScope.launch {
            val initial = settingsRepo.current()
            if (!initialModeLoaded) {
                initialModeLoaded = true
                _contentMode.value = initial.lastContentMode
                discordRpcManager.setActiveContentMode(initial.lastContentMode)
            }
            // Start home feed immediately (RAM/disk cache first) before secondary network tasks
            loadHomeFeed(force = true, userInitiated = false)
            if (initial.isGoogleSignedIn) {
                launch {
                    if (healGoogleCookiesFromWebViewIfNeeded(forceCheck = false)) {
                        loadHomeFeed(force = true, userInitiated = false)
                    }
                }
            }
            launch {
                delay(600L)
                playerController.restoreLastPlaybackSessionIfNeeded()
            }
            launch {
                delay(1_200L)
                if (settingsRepo.current().isGoogleSignedIn) {
                    refreshGoogleSync()
                }
            }
            launch {
                delay(2_000L)
                appUpdateManager.checkForUpdates(manual = false)
            }
        }
    }

    private inline fun <T> withBackgroundLoadTracking(label: String, block: () -> T): T {
        val token = app.beginBackgroundContentLoad(label)
        return try {
            block()
        } finally {
            app.endBackgroundContentLoad(token)
        }
    }

    fun resumeInterruptedContentLoads() {
        val curPlaylist = _playlistState.value
        val openDetails = curPlaylist.details
        if (curPlaylist.isOpen &&
            !curPlaylist.isLoading &&
            !curPlaylist.isLoadingMore &&
            openDetails != null &&
            !openDetails.isLocal &&
            !openDetails.continuationToken.isNullOrBlank()
        ) {
            loadMorePlaylistItems()
        }
        val curHome = _homeState.value
        if (curHome.shelves.isEmpty() && !curHome.isLoading && !curHome.errorMessage.isNullOrBlank()) {
            loadHomeFeed(force = true, userInitiated = false)
        }
    }

    /**
     * Automatically repairs sessions captured by earlier builds that mixed `.google.com`
     * / `accounts.google.com` cookies into YouTube's cookie header by extracting clean
     * YouTube-only cookies directly from Android WebView's CookieManager.
     */
    private suspend fun healGoogleCookiesFromWebViewIfNeeded(forceCheck: Boolean): Boolean {
        val cur = settingsRepo.current()
        val stored = cur.googleCookieHeader ?: return false
        val needsHeal = forceCheck ||
            YouTubeCookieSanitizer.hasPollutedGoogleCookies(stored) ||
            !YouTubeCookieSanitizer.hasValidYouTubeAuth(stored)
        if (!needsHeal) return false

        val webViewYt = runCatching { extractYouTubeCookiesFromWebView() }.getOrDefault("")
        val candidate = when {
            YouTubeCookieSanitizer.hasValidYouTubeAuth(webViewYt) -> webViewYt
            else -> YouTubeCookieSanitizer.sanitize(stored)
        }
        if (candidate.isBlank() || candidate == stored) return false

        val account = app.innertubeClient.fetchAccountInfo(candidate)
        settingsRepo.saveGoogleSession(
            cookieHeader = candidate,
            accountName = account?.name ?: cur.googleAccountName ?: "Google",
            accountEmail = account?.email?.ifBlank { cur.googleAccountEmail.orEmpty() } ?: cur.googleAccountEmail.orEmpty(),
            avatarUrl = account?.avatarUrl?.ifBlank { cur.googleAccountAvatarUrl.orEmpty() } ?: cur.googleAccountAvatarUrl.orEmpty()
        )
        logger.info("GoogleSync", "Auto-healed YouTube-only cookies (accountVerified=${account != null})")
        return true
    }

    fun setContentMode(mode: ContentMode) {
        if (_contentMode.value == mode) return
        _contentMode.value = mode
        discordRpcManager.setActiveContentMode(mode)
        viewModelScope.launch {
            settingsRepo.setLastContentMode(mode)
        }
        if (mode == ContentMode.YOUTUBE &&
            _searchState.value.musicSearchFilter != MusicSearchFilter.ALL &&
            _searchState.value.musicSearchFilter != MusicSearchFilter.PLAYLISTS
        ) {
            _searchState.update { it.copy(musicSearchFilter = MusicSearchFilter.ALL) }
        }
        loadHomeFeed(force = false, userInitiated = false)
        if (_searchState.value.showSuggestions && _searchState.value.query.isNotBlank()) {
            requestSearchSuggestions(_searchState.value.query)
        } else if (_searchState.value.hasSearched && _searchState.value.query.isNotBlank()) {
            submitSearchOrUrl(_searchState.value.query)
        }
        if (settings.value.isGoogleSignedIn) {
            refreshGoogleSync()
        }
    }

    fun setPrivateBrowsing(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setPrivateBrowsingEnabled(enabled)
            loadHomeFeed(force = true, userInitiated = false)
            if (_searchState.value.hasSearched && _searchState.value.query.isNotBlank()) {
                submitSearchOrUrl(_searchState.value.query)
            }
        }
    }

    fun setRecommendationMode(mode: RecommendationMode) {
        viewModelScope.launch {
            settingsRepo.setRecommendationMode(mode)
            loadHomeFeed(force = false, userInitiated = false)
        }
    }

    fun chooseHistorySyncMode(mode: HistorySyncMode) {
        viewModelScope.launch {
            settingsRepo.setHistorySyncMode(mode, markChosen = true)
            playerController.applyHistorySyncForCurrentItem()
        }
    }

    private fun normalizePlaylistFlag(item: MediaItem): MediaItem {
        if (!UrlParser.isPlaylistMediaItem(item)) return item
        val target = UrlParser.resolvePlaylistOpenTarget(item)
        val resolvedPlId = target.first.ifBlank { item.playlistId ?: item.id.removePrefix("VL") }
        return if (item.isPlaylist && item.playlistId == resolvedPlId) {
            item
        } else {
            item.copy(
                isPlaylist = true,
                playlistId = resolvedPlId
            )
        }
    }

    private fun normalizeShelfItems(shelves: List<FeedShelf>): List<FeedShelf> {
        return shelves.map { shelf ->
            shelf.copy(items = shelf.items.map(::normalizePlaylistFlag))
        }
    }

    private fun collectHomeExpansionSeeds(
        mode: ContentMode,
        shelves: List<FeedShelf>
    ): List<String> {
        val fromHistorySame = database.history.value
            .filter { it.contentMode == mode }
            .map { it.mediaId }
        val fromHistoryOther = database.history.value.map { it.mediaId }
        val fromFeed = shelves.asReversed()
            .flatMap { it.items.asReversed() }
            .filterNot { UrlParser.isPlaylistMediaItem(it) }
            .map { it.id }
        return (fromHistorySame + fromFeed + fromHistoryOther)
            .distinct()
            .filter { it.isNotBlank() && it !in homeExtraSeedsTried && !UrlParser.isProbablePlaylistId(it) }
    }

    fun openOrPlayItem(
        item: MediaItem,
        preferredMode: PlaybackMode? = null,
        queue: List<MediaItem> = listOf(item)
    ) {
        val normalized = normalizePlaylistFlag(item)
        if (normalized.isPlaylist) {
            val target = UrlParser.resolvePlaylistOpenTarget(normalized)
            openPlaylistOrMix(
                playlistId = target.first,
                seedVideoId = target.second,
                mode = normalized.contentMode,
                fallbackUrl = normalized.url.takeIf { it.isNotBlank() }
            )
        } else {
            val cleanQueue = queue.map(::normalizePlaylistFlag)
                .filterNot { it.isPlaylist }
                .ifEmpty { listOf(normalized) }
            val startIdx = cleanQueue.indexOfFirst { it.id == normalized.id }.coerceAtLeast(0)
            playerController.playItem(
                item = normalized,
                preferredMode = preferredMode,
                queue = cleanQueue,
                startIndex = startIdx
            )
        }
    }

    fun openPlaylistItem(item: MediaItem) {
        val target = UrlParser.resolvePlaylistOpenTarget(item)
        if (target.first.isBlank()) return
        openPlaylistOrMix(
            playlistId = target.first,
            seedVideoId = target.second,
            mode = item.contentMode,
            fallbackUrl = item.url.takeIf { it.isNotBlank() }
        )
    }

    fun loadHomeFeed(force: Boolean = false, userInitiated: Boolean = false) {
        homeLoadJob?.cancel()
        homeMoreJob?.cancel()
        homeExtraSeedsTried.clear()
        val token = homeLoadGeneration.incrementAndGet()
        val mode = _contentMode.value

        fun publishShelves(
            shelves: List<FeedShelf>,
            isOffline: Boolean,
            stillRefreshing: Boolean,
            continuationToken: String? = null
        ) {
            if (token != homeLoadGeneration.get()) return
            val normalizedShelves = normalizeShelfItems(shelves)
            val canMore = !isOffline && (
                !continuationToken.isNullOrBlank() ||
                    collectHomeExpansionSeeds(mode, normalizedShelves).isNotEmpty()
                )
            _homeState.value = HomeUiState(
                shelves = normalizedShelves,
                isLoading = false,
                isManualRefreshing = stillRefreshing,
                isOfflineFallback = isOffline,
                continuationToken = continuationToken,
                isLoadingMore = false,
                canLoadMore = canMore,
                errorMessage = null
            )
        }

        homeLoadJob = viewModelScope.launch {
            val curSettings = settingsRepo.current()
            val strs = stringsForLanguage(curSettings.language)
            withBackgroundLoadTracking(strs.backgroundContentLoadingNotif) {
            val isPrivate = curSettings.privateBrowsingEnabled
            val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(curSettings.googleCookieHeader, isPrivate)
            val recoMode = curSettings.recommendationMode
            val isSignedIn = !effectiveCookie.isNullOrBlank()

            if (isPrivate) {
                if (!userInitiated) {
                    _homeState.update {
                        it.copy(
                            isLoading = it.shelves.isEmpty(),
                            isManualRefreshing = false,
                            errorMessage = null
                        )
                    }
                }
                val guestPage = runCatching {
                    app.innertubeClient.fetchHomeFeedPage(
                        mode = mode,
                        language = curSettings.language,
                        cookieHeader = null
                    )
                }.getOrDefault(HomeFeedPage())
                if (token != homeLoadGeneration.get()) return@launch
                if (guestPage.shelves.isNotEmpty()) {
                    publishShelves(
                        shelves = guestPage.shelves,
                        isOffline = false,
                        stillRefreshing = false,
                        continuationToken = guestPage.continuationToken
                    )
                } else {
                    val offline = buildOfflineHomeShelves(mode, strs)
                    if (offline.isNotEmpty()) {
                        publishShelves(offline, isOffline = true, stillRefreshing = false)
                    } else {
                        _homeState.value = HomeUiState(
                            shelves = emptyList(),
                            isLoading = false,
                            isManualRefreshing = false,
                            isOfflineFallback = false,
                            canLoadMore = false,
                            errorMessage = "No content found"
                        )
                    }
                }
                return@launch
            }

            val cached = app.homeFeedCache.getMemory(mode, recoMode, isSignedIn)
                ?: app.homeFeedCache.getOrReadDisk(mode, recoMode, isSignedIn)

            if (cached != null && cached.shelves.isNotEmpty()) {
                publishShelves(
                    shelves = cached.shelves,
                    isOffline = false,
                    stillRefreshing = userInitiated,
                    continuationToken = cached.continuationToken
                )
                if (!force && !userInitiated && app.homeFeedCache.isFresh(cached)) {
                    return@launch
                }
            } else {
                _homeState.update {
                    it.copy(
                        shelves = emptyList(),
                        isLoading = true,
                        isManualRefreshing = userInitiated,
                        continuationToken = null,
                        isLoadingMore = false,
                        errorMessage = null
                    )
                }
            }

            try {
                when (recoMode) {
                    RecommendationMode.ONLINE_GOOGLE -> {
                        val onlinePage = runCatching {
                            app.innertubeClient.fetchHomeFeedPage(
                                mode = mode,
                                language = curSettings.language,
                                cookieHeader = effectiveCookie
                            )
                        }.getOrDefault(HomeFeedPage())
                        if (token != homeLoadGeneration.get()) return@launch
                        if (onlinePage.shelves.isNotEmpty()) {
                            app.homeFeedCache.put(
                                mode = mode,
                                recoMode = recoMode,
                                isSignedIn = isSignedIn,
                                shelves = onlinePage.shelves,
                                continuationToken = onlinePage.continuationToken
                            )
                            publishShelves(
                                shelves = onlinePage.shelves,
                                isOffline = false,
                                stillRefreshing = false,
                                continuationToken = onlinePage.continuationToken
                            )
                        } else if (cached != null && cached.shelves.isNotEmpty()) {
                            publishShelves(
                                shelves = cached.shelves,
                                isOffline = false,
                                stillRefreshing = false,
                                continuationToken = cached.continuationToken
                            )
                        } else {
                            val offline = buildOfflineHomeShelves(mode, strs)
                            if (offline.isNotEmpty()) {
                                publishShelves(offline, isOffline = true, stillRefreshing = false)
                            } else {
                                _homeState.value = HomeUiState(
                                    shelves = emptyList(),
                                    isLoading = false,
                                    isManualRefreshing = false,
                                    isOfflineFallback = true,
                                    canLoadMore = false,
                                    errorMessage = "No content found"
                                )
                            }
                        }
                    }
                    RecommendationMode.LOCAL_OFFLINE -> {
                        val localReco = withTimeoutOrNull(5_000L) {
                            runCatching {
                                buildLocalHistoryShelves(mode, curSettings.language, strs, maxSeeds = 2)
                            }.getOrDefault(emptyList())
                        }.orEmpty()
                        if (token != homeLoadGeneration.get()) return@launch
                        if (localReco.isNotEmpty()) {
                            app.homeFeedCache.put(mode, recoMode, isSignedIn, localReco, null)
                            publishShelves(localReco, isOffline = false, stillRefreshing = false)
                        } else {
                            val offline = buildOfflineHomeShelves(mode, strs)
                            if (offline.isNotEmpty()) {
                                publishShelves(offline, isOffline = true, stillRefreshing = false)
                            } else {
                                val guestPage = runCatching {
                                    app.innertubeClient.fetchHomeFeedPage(mode, curSettings.language, null)
                                }.getOrDefault(HomeFeedPage())
                                if (token != homeLoadGeneration.get()) return@launch
                                if (guestPage.shelves.isNotEmpty()) {
                                    app.homeFeedCache.put(
                                        mode = mode,
                                        recoMode = recoMode,
                                        isSignedIn = isSignedIn,
                                        shelves = guestPage.shelves,
                                        continuationToken = guestPage.continuationToken
                                    )
                                    publishShelves(
                                        shelves = guestPage.shelves,
                                        isOffline = false,
                                        stillRefreshing = false,
                                        continuationToken = guestPage.continuationToken
                                    )
                                } else if (cached != null && cached.shelves.isNotEmpty()) {
                                    publishShelves(
                                        shelves = cached.shelves,
                                        isOffline = false,
                                        stillRefreshing = false,
                                        continuationToken = cached.continuationToken
                                    )
                                } else {
                                    _homeState.value = HomeUiState(
                                        shelves = emptyList(),
                                        isLoading = false,
                                        isManualRefreshing = false,
                                        isOfflineFallback = false,
                                        canLoadMore = false,
                                        errorMessage = "No content found"
                                    )
                                }
                            }
                        }
                    }
                    RecommendationMode.BOTH -> {
                        val onlineDeferred = async {
                            runCatching {
                                app.innertubeClient.fetchHomeFeedPage(
                                    mode = mode,
                                    language = curSettings.language,
                                    cookieHeader = effectiveCookie
                                )
                            }.getOrDefault(HomeFeedPage())
                        }
                        val localDeferred = async {
                            withTimeoutOrNull(4_500L) {
                                runCatching {
                                    buildLocalHistoryShelves(mode, curSettings.language, strs, maxSeeds = 1)
                                }.getOrDefault(emptyList())
                            }.orEmpty()
                        }

                        // Publish primary online feed immediately without waiting for local history seeds
                        val onlinePage = onlineDeferred.await()
                        if (token != homeLoadGeneration.get()) return@launch
                        if (onlinePage.shelves.isNotEmpty()) {
                            app.homeFeedCache.put(
                                mode = mode,
                                recoMode = recoMode,
                                isSignedIn = isSignedIn,
                                shelves = onlinePage.shelves,
                                continuationToken = onlinePage.continuationToken
                            )
                            publishShelves(
                                shelves = onlinePage.shelves,
                                isOffline = false,
                                stillRefreshing = false,
                                continuationToken = onlinePage.continuationToken
                            )

                            val local = localDeferred.await()
                            if (token != homeLoadGeneration.get()) return@launch
                            val onlineIds = onlinePage.shelves.flatMap { it.items }.map { it.id }.toHashSet()
                            val dedupedLocal = local.mapNotNull { shelf ->
                                val fresh = shelf.items.filterNot { it.id in onlineIds }
                                if (fresh.isNotEmpty()) shelf.copy(items = fresh) else null
                            }
                            if (dedupedLocal.isNotEmpty()) {
                                val combined = listOf(onlinePage.shelves.first()) +
                                    dedupedLocal.take(1) +
                                    onlinePage.shelves.drop(1)
                                app.homeFeedCache.put(
                                    mode = mode,
                                    recoMode = recoMode,
                                    isSignedIn = isSignedIn,
                                    shelves = combined,
                                    continuationToken = onlinePage.continuationToken
                                )
                                publishShelves(
                                    shelves = combined,
                                    isOffline = false,
                                    stillRefreshing = false,
                                    continuationToken = onlinePage.continuationToken
                                )
                            }
                        } else {
                            val local = localDeferred.await()
                            if (token != homeLoadGeneration.get()) return@launch
                            if (local.isNotEmpty()) {
                                app.homeFeedCache.put(mode, recoMode, isSignedIn, local, null)
                                publishShelves(local, isOffline = false, stillRefreshing = false)
                            } else if (cached != null && cached.shelves.isNotEmpty()) {
                                publishShelves(
                                    shelves = cached.shelves,
                                    isOffline = false,
                                    stillRefreshing = false,
                                    continuationToken = cached.continuationToken
                                )
                            } else {
                                val offline = buildOfflineHomeShelves(mode, strs)
                                if (offline.isNotEmpty()) {
                                    publishShelves(offline, isOffline = true, stillRefreshing = false)
                                } else {
                                    _homeState.value = HomeUiState(
                                        shelves = emptyList(),
                                        isLoading = false,
                                        isManualRefreshing = false,
                                        isOfflineFallback = false,
                                        canLoadMore = false,
                                        errorMessage = "No content found"
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Replaced by newer mode switch or refresh
            } catch (err: Throwable) {
                if (token != homeLoadGeneration.get()) return@launch
                logger.warn("HomeFeed", "Failed to load home feed", err)
                if (cached != null && cached.shelves.isNotEmpty()) {
                    publishShelves(
                        shelves = cached.shelves,
                        isOffline = false,
                        stillRefreshing = false,
                        continuationToken = cached.continuationToken
                    )
                } else {
                    val offline = buildOfflineHomeShelves(mode, strs)
                    if (offline.isNotEmpty()) {
                        publishShelves(offline, isOffline = true, stillRefreshing = false)
                    } else {
                        _homeState.update {
                            it.copy(
                                isLoading = false,
                                isManualRefreshing = false,
                                isOfflineFallback = false,
                                isLoadingMore = false,
                                canLoadMore = false,
                                errorMessage = err.message ?: "Network error"
                            )
                        }
                    }
                }
            }
            }
        }
    }

    fun loadMoreHomeFeed() {
        val cur = _homeState.value
        if (cur.isLoading || cur.isLoadingMore || !cur.canLoadMore || cur.isOfflineFallback) return
        val token = homeLoadGeneration.get()
        val mode = _contentMode.value

        _homeState.update { it.copy(isLoadingMore = true) }
        homeMoreJob?.cancel()
        homeMoreJob = viewModelScope.launch {
            val curSettings = settingsRepo.current()
            val strs = stringsForLanguage(curSettings.language)
            withBackgroundLoadTracking(strs.backgroundContentLoadingNotif) {
            try {
                val isPrivate = curSettings.privateBrowsingEnabled
                val recoMode = curSettings.recommendationMode
                val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(curSettings.googleCookieHeader, isPrivate)

                val existingIds = _homeState.value.shelves.flatMap { it.items }.map { it.id }.toHashSet()
                val contToken = _homeState.value.continuationToken
                val useServerContinuation = !contToken.isNullOrBlank() &&
                    (isPrivate || recoMode != RecommendationMode.LOCAL_OFFLINE)

                if (useServerContinuation) {
                    val page = app.innertubeClient.fetchHomeFeedContinuation(
                        continuationToken = contToken!!,
                        mode = mode,
                        language = curSettings.language,
                        cookieHeader = effectiveCookie
                    )
                    if (token != homeLoadGeneration.get()) return@launch
                    val freshShelves = normalizeShelfItems(page.shelves).mapNotNull { shelf ->
                        val uniqueItems = shelf.items.filter { existingIds.add(it.id) }
                        if (uniqueItems.isNotEmpty()) shelf.copy(items = uniqueItems) else null
                    }
                    val nextToken = page.continuationToken?.takeIf { it.isNotBlank() && it != contToken }
                    _homeState.update { state ->
                        if (token != homeLoadGeneration.get()) return@update state
                        val merged = mergeAppendedHomeShelves(state.shelves, freshShelves)
                        val stillCanMore = !nextToken.isNullOrBlank() ||
                            collectHomeExpansionSeeds(mode, merged).isNotEmpty()
                        state.copy(
                            shelves = merged,
                            continuationToken = nextToken,
                            isLoadingMore = false,
                            canLoadMore = stillCanMore
                        )
                    }
                    return@launch
                }

                // Fallback seed-based discovery continuation (LOCAL_OFFLINE or end of server continuation)
                val seeds = collectHomeExpansionSeeds(mode, _homeState.value.shelves)
                if (seeds.isEmpty()) {
                    _homeState.update { state ->
                        if (token != homeLoadGeneration.get()) state
                        else state.copy(isLoadingMore = false, canLoadMore = false)
                    }
                    return@launch
                }

                val cookieForSeeds = if (recoMode == RecommendationMode.LOCAL_OFFLINE) null else effectiveCookie
                val freshItems = mutableListOf<MediaItem>()
                var attempts = 0
                val seedQueue = ArrayDeque(seeds)
                while (seedQueue.isNotEmpty() && attempts < 2 && freshItems.size < 16) {
                    val seed = seedQueue.removeFirst()
                    if (!homeExtraSeedsTried.add(seed)) continue
                    attempts++
                    val rel = runCatching {
                        app.innertubeClient.fetchRelatedItems(
                            videoId = seed,
                            mode = mode,
                            language = curSettings.language,
                            cookieHeader = cookieForSeeds,
                            limit = 16
                        )
                    }.getOrDefault(emptyList())
                    normalizeShelfItems(listOf(FeedShelf("tmp", "", rel))).first().items.forEach { item ->
                        if (item.id.isNotBlank() && existingIds.add(item.id)) {
                            freshItems.add(item)
                        }
                    }
                }

                if (token != homeLoadGeneration.get()) return@launch
                _homeState.update { state ->
                    if (token != homeLoadGeneration.get()) return@update state
                    val merged = if (freshItems.isEmpty()) {
                        state.shelves
                    } else {
                        val last = state.shelves.lastOrNull()
                        if (last != null && last.id == "home_more_reco") {
                            state.shelves.dropLast(1) + last.copy(items = last.items + freshItems)
                        } else {
                            state.shelves + FeedShelf(
                                id = "home_more_reco",
                                title = strs.homeRecommendedTitle,
                                items = freshItems,
                                isHorizontal = false
                            )
                        }
                    }
                    val stillHasSeeds = collectHomeExpansionSeeds(mode, merged).isNotEmpty()
                    state.copy(
                        shelves = merged,
                        continuationToken = null,
                        isLoadingMore = false,
                        canLoadMore = stillHasSeeds && (freshItems.isNotEmpty() || attempts > 0)
                    )
                }
            } catch (_: CancellationException) {
            } catch (err: Throwable) {
                if (token != homeLoadGeneration.get()) return@launch
                logger.warn("HomeFeed", "Failed to load more home feed", err)
                _homeState.update { state ->
                    if (token != homeLoadGeneration.get()) state
                    else state.copy(isLoadingMore = false, canLoadMore = false)
                }
            }
            }
        }
    }

    private fun mergeAppendedHomeShelves(
        existing: List<FeedShelf>,
        appended: List<FeedShelf>
    ): List<FeedShelf> {
        if (appended.isEmpty()) return existing
        val result = existing.toMutableList()
        for (incoming in appended) {
            if (!incoming.isHorizontal) {
                val mergeIdx = result.indexOfLast {
                    !it.isHorizontal && (it.id == incoming.id || (it.title == incoming.title && incoming.title.isNotBlank()))
                }
                if (mergeIdx >= 0) {
                    val target = result[mergeIdx]
                    val targetIds = target.items.mapTo(HashSet()) { it.id }
                    val unique = incoming.items.filter { targetIds.add(it.id) }
                    result[mergeIdx] = target.copy(items = target.items + unique)
                    continue
                }
            }
            val safeId = if (result.any { it.id == incoming.id }) {
                "${incoming.id}_${result.size}"
            } else {
                incoming.id
            }
            result.add(incoming.copy(id = safeId))
        }
        return result
    }

    private suspend fun buildLocalHistoryShelves(
        mode: ContentMode,
        language: String,
        strs: com.vmtube.app.core.i18n.AppStrings,
        maxSeeds: Int
    ): List<FeedShelf> = kotlinx.coroutines.coroutineScope {
        val historyEntries = database.history.value
        val modeFiltered = historyEntries.filter { it.contentMode == mode }
        val seedPool = (modeFiltered + historyEntries)
            .distinctBy { it.mediaId }
            .take(maxSeeds)
        if (seedPool.isEmpty()) return@coroutineScope emptyList()

        val watchedIds = historyEntries.map { it.mediaId }.toHashSet()
        val relatedPerSeed = seedPool.map { entry ->
            async {
                val related = app.innertubeClient.fetchRelatedItems(
                    videoId = entry.mediaId,
                    mode = mode,
                    language = language,
                    cookieHeader = null,
                    limit = 12
                ).filterNot { it.id in watchedIds }
                entry to related
            }
        }.map { it.await() }

        val out = mutableListOf<FeedShelf>()
        val seen = hashSetOf<String>()
        val aggregated = mutableListOf<MediaItem>()
        for ((_, rel) in relatedPerSeed) {
            for (item in rel) {
                if (seen.add(item.id)) aggregated.add(item)
            }
        }
        if (aggregated.isNotEmpty()) {
            out.add(
                FeedShelf(
                    id = "local_history_reco",
                    title = strs.homeLocalShelfTitle,
                    items = aggregated.take(16),
                    isHorizontal = true
                )
            )
        }
        val offlineDownloads = buildOfflineHomeShelves(mode, strs)
            .firstOrNull { it.id == "offline_downloads" }
        if (offlineDownloads != null && maxSeeds >= 3) {
            out.add(offlineDownloads)
        }
        out
    }

    private fun buildOfflineHomeShelves(
        mode: ContentMode,
        strs: com.vmtube.app.core.i18n.AppStrings
    ): List<FeedShelf> {
        val shelves = mutableListOf<FeedShelf>()
        val dlItems = database.downloads.value
            .sortedByDescending { it.downloadedAt }
            .filter {
                if (mode == ContentMode.YOUTUBE_MUSIC) it.hasAudio else (it.hasVideo || it.hasAudio)
            }
            .map { it.toMediaItem() }
        if (dlItems.isNotEmpty()) {
            shelves.add(
                FeedShelf(
                    id = "offline_downloads",
                    title = strs.homeDownloadsShelfTitle,
                    items = dlItems.take(20),
                    isHorizontal = false
                )
            )
        }

        val dlIds = dlItems.map { it.id }.toHashSet()
        val recentOffline = database.history.value
            .filter { it.mediaId in dlIds || dlItems.isEmpty() }
            .distinctBy { it.mediaId }
            .take(12)
            .map { it.toMediaItem() }
        if (recentOffline.isNotEmpty() && dlItems.isEmpty()) {
            shelves.add(
                FeedShelf(
                    id = "offline_history",
                    title = strs.homeRecentHistoryShelfTitle,
                    items = recentOffline,
                    isHorizontal = false
                )
            )
        }
        return shelves
    }

    fun updateSearchQuery(query: String) {
        _searchState.update { it.copy(query = query) }
        requestSearchSuggestions(query)
    }

    private fun requestSearchSuggestions(query: String) {
        searchSuggestionsJob?.cancel()
        val gen = searchSuggestionsGeneration.incrementAndGet()
        val trimmed = query.trim()
        if (trimmed.isEmpty() || UrlParser.parse(trimmed, _contentMode.value) !is ParsedInput.SearchQuery) {
            _searchState.update {
                it.copy(
                    suggestions = emptyList(),
                    isLoadingSuggestions = false,
                    showSuggestions = false
                )
            }
            return
        }
        _searchState.update { it.copy(showSuggestions = true, isLoadingSuggestions = true) }
        searchSuggestionsJob = viewModelScope.launch {
            delay(180L)
            val curSettings = settingsRepo.current()
            val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                curSettings.googleCookieHeader,
                curSettings.privateBrowsingEnabled
            )
            val fetched = app.innertubeClient.fetchSearchSuggestions(
                query = trimmed,
                mode = _contentMode.value,
                language = curSettings.language,
                cookieHeader = effectiveCookie
            )
            if (gen != searchSuggestionsGeneration.get()) return@launch
            _searchState.update { state ->
                if (gen != searchSuggestionsGeneration.get() || state.query.trim() != trimmed) {
                    state
                } else {
                    state.copy(
                        suggestions = fetched,
                        isLoadingSuggestions = false
                    )
                }
            }
        }
    }

    fun dismissSearchSuggestions() {
        searchSuggestionsJob?.cancel()
        searchSuggestionsGeneration.incrementAndGet()
        _searchState.update { it.copy(showSuggestions = false, isLoadingSuggestions = false) }
    }

    fun clearSearchQuery() {
        searchJob?.cancel()
        searchMoreJob?.cancel()
        searchSuggestionsJob?.cancel()
        searchGeneration.incrementAndGet()
        searchSuggestionsGeneration.incrementAndGet()
        _searchState.update {
            it.copy(
                query = "",
                results = emptyList(),
                continuationToken = null,
                suggestions = emptyList(),
                isLoading = false,
                isLoadingMore = false,
                isLoadingSuggestions = false,
                showSuggestions = false,
                errorMessage = null,
                hasSearched = false
            )
        }
    }

    fun selectSearchSuggestion(suggestion: String) {
        _searchState.update { it.copy(query = suggestion) }
        dismissSearchSuggestions()
        submitSearchOrUrl(suggestion)
    }

    fun setMusicSearchFilter(filter: MusicSearchFilter) {
        val effectiveFilter = if (_contentMode.value == ContentMode.YOUTUBE &&
            filter != MusicSearchFilter.PLAYLISTS
        ) {
            MusicSearchFilter.ALL
        } else {
            filter
        }
        if (_searchState.value.musicSearchFilter == effectiveFilter) return
        _searchState.update { it.copy(musicSearchFilter = effectiveFilter) }
        val q = _searchState.value.query.trim()
        if (_searchState.value.hasSearched && q.isNotBlank()) {
            submitSearchOrUrl(q)
        }
    }

    fun submitSearchOrUrl(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        searchSuggestionsJob?.cancel()
        searchSuggestionsGeneration.incrementAndGet()
        when (val parsed = UrlParser.parse(trimmed, _contentMode.value)) {
            is ParsedInput.Video -> openParsedVideo(parsed)
            is ParsedInput.PlaylistOrMix -> openPlaylistOrMix(
                playlistId = parsed.playlistId,
                seedVideoId = parsed.seedVideoId,
                mode = parsed.contentMode,
                fallbackUrl = parsed.normalizedUrl
            )
            is ParsedInput.SearchQuery -> {
                searchJob?.cancel()
                searchMoreJob?.cancel()
                val token = searchGeneration.incrementAndGet()
                val mode = _contentMode.value
                val rawFilter = _searchState.value.musicSearchFilter
                val effectiveFilter = if (mode == ContentMode.YOUTUBE &&
                    rawFilter != MusicSearchFilter.PLAYLISTS
                ) {
                    MusicSearchFilter.ALL
                } else {
                    rawFilter
                }
                val curSettings = settings.value
                searchJob = viewModelScope.launch {
                    withBackgroundLoadTracking(stringsForLanguage(curSettings.language).backgroundContentLoadingNotif) {
                    _searchState.update {
                        it.copy(
                            query = trimmed,
                            isLoading = true,
                            isLoadingMore = false,
                            isLoadingSuggestions = false,
                            showSuggestions = false,
                            continuationToken = null,
                            errorMessage = null,
                            hasSearched = true
                        )
                    }
                    if (PrivacyPolicy.shouldSaveSearchHistory(curSettings.privateBrowsingEnabled)) {
                        settingsRepo.addRecentSearch(trimmed)
                    }
                    val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                        curSettings.googleCookieHeader,
                        curSettings.privateBrowsingEnabled
                    )
                    runCatching {
                        app.innertubeClient.searchPage(
                            query = trimmed,
                            mode = mode,
                            language = curSettings.language,
                            cookieHeader = effectiveCookie,
                            musicFilter = effectiveFilter
                        )
                    }.onSuccess { page ->
                        if (token != searchGeneration.get()) return@onSuccess
                        val normalizedItems = page.items.map(::normalizePlaylistFlag).distinctBy { it.id }
                        _searchState.update {
                            it.copy(
                                results = normalizedItems,
                                continuationToken = page.continuationToken,
                                isLoading = false,
                                isLoadingMore = false,
                                errorMessage = null,
                                hasSearched = true
                            )
                        }
                    }.onFailure { err ->
                        if (token != searchGeneration.get() || err is CancellationException) return@onFailure
                        logger.warn("Search", "Search failed for '$trimmed'", err)
                        _searchState.update {
                            it.copy(
                                isLoading = false,
                                isLoadingMore = false,
                                errorMessage = err.message ?: "Search failed"
                            )
                        }
                    }
                    }
                }
            }
        }
    }

    fun loadMoreSearchResults() {
        val cur = _searchState.value
        val startToken = cur.continuationToken
        if (cur.isLoading || cur.isLoadingMore || startToken.isNullOrBlank()) return
        val generation = searchGeneration.get()
        val mode = _contentMode.value

        _searchState.update { it.copy(isLoadingMore = true) }
        searchMoreJob?.cancel()
        searchMoreJob = viewModelScope.launch {
            val curSettings = settingsRepo.current()
            withBackgroundLoadTracking(stringsForLanguage(curSettings.language).backgroundContentLoadingNotif) {
            val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                curSettings.googleCookieHeader,
                curSettings.privateBrowsingEnabled
            )
            val rawFilter = cur.musicSearchFilter
            val effectiveFilter = if (mode == ContentMode.YOUTUBE && rawFilter != MusicSearchFilter.PLAYLISTS) {
                MusicSearchFilter.ALL
            } else {
                rawFilter
            }
            val existingIds = _searchState.value.results.mapTo(HashSet()) { it.id }
            val freshItems = mutableListOf<MediaItem>()
            var nextToken: String? = startToken
            val seenTokens = hashSetOf<String>()
            var hops = 0
            var failed = false

            while (!nextToken.isNullOrBlank() &&
                seenTokens.add(nextToken) &&
                freshItems.isEmpty() &&
                hops < 2
            ) {
                hops++
                val pageResult = runCatching {
                    app.innertubeClient.searchContinuation(
                        continuationToken = nextToken!!,
                        mode = mode,
                        language = curSettings.language,
                        cookieHeader = effectiveCookie,
                        musicFilter = effectiveFilter
                    )
                }
                if (pageResult.isFailure) {
                    val err = pageResult.exceptionOrNull()
                    if (err is CancellationException) return@launch
                    logger.warn("Search", "Search continuation failed", err)
                    failed = true
                    break
                }
                val page = pageResult.getOrThrow()
                page.items.map(::normalizePlaylistFlag).forEach { item ->
                    if (item.id.isNotBlank() && existingIds.add(item.id)) {
                        freshItems.add(item)
                    }
                }
                nextToken = page.continuationToken?.takeIf { it.isNotBlank() }
            }

            if (generation != searchGeneration.get()) return@launch
            _searchState.update { state ->
                if (generation != searchGeneration.get()) return@update state
                val merged = if (freshItems.isEmpty()) {
                    state.results
                } else {
                    val curSeen = state.results.mapTo(HashSet()) { it.id }
                    state.results + freshItems.filter { curSeen.add(it.id) }
                }
                state.copy(
                    results = merged,
                    continuationToken = if (failed) null else nextToken,
                    isLoadingMore = false
                )
            }
            }
        }
    }

    fun openParsedVideo(parsed: ParsedInput.Video, preferredMode: PlaybackMode? = null) {
        val item = MediaItem(
            id = parsed.videoId,
            title = parsed.videoId,
            author = "",
            thumbnailUrl = "https://i.ytimg.com/vi/${parsed.videoId}/hqdefault.jpg",
            contentMode = parsed.contentMode,
            mediaKind = if (parsed.contentMode == ContentMode.YOUTUBE_MUSIC) MediaKind.SONG else MediaKind.VIDEO,
            url = parsed.normalizedUrl
        )
        val startMs = (parsed.startSeconds ?: 0L).coerceAtLeast(0L) * 1000L
        playerController.playItem(
            item = item,
            preferredMode = preferredMode,
            startPositionMs = startMs,
            useSavedProgress = (parsed.startSeconds == null)
        )
    }

    fun openPlaylistOrMix(
        playlistId: String,
        seedVideoId: String?,
        mode: ContentMode,
        fallbackUrl: String? = null
    ) {
        playlistJob?.cancel()
        playlistMoreJob?.cancel()
        val generation = playlistGeneration.incrementAndGet()
        val curSettings = settings.value
        playlistJob = viewModelScope.launch {
            withBackgroundLoadTracking(stringsForLanguage(curSettings.language).backgroundPlaylistLoadingNotif) {
            _playlistState.value = PlaylistUiState(isOpen = true, isLoading = true, contentMode = mode)
            val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                curSettings.googleCookieHeader,
                curSettings.privateBrowsingEnabled
            )
            runCatching {
                val primary = app.innertubeClient.fetchPlaylistOrMix(
                    playlistId = playlistId,
                    seedVideoId = seedVideoId,
                    mode = mode,
                    language = curSettings.language,
                    cookieHeader = effectiveCookie
                )
                if (primary.items.isNotEmpty()) {
                    primary
                } else {
                    val cookieFile = settingsRepo.getActiveCookieFileOrNull(effectiveCookie)
                    val targetUrl = fallbackUrl ?: "https://www.youtube.com/playlist?list=${playlistId.removePrefix("VL")}"
                    ytDlpEngine.extractPlaylistFlat(targetUrl, cookieFile)
                }
            }.onSuccess { details ->
                if (generation != playlistGeneration.get()) return@onSuccess
                val hasMorePages = !details.isLocal && !details.isMix && !details.continuationToken.isNullOrBlank()
                _playlistState.value = PlaylistUiState(
                    isOpen = true,
                    isLoading = false,
                    isLoadingMore = hasMorePages,
                    details = details,
                    contentMode = mode,
                    errorMessage = if (details.items.isEmpty()) "Playlist vide ou inaccessible" else null
                )
                if (hasMorePages) {
                    startAutoLoadRemainingPlaylistPages(generation, mode, details)
                }
            }.onFailure { err ->
                if (generation != playlistGeneration.get() || err is CancellationException) return@onFailure
                logger.warn("Playlist", "Failed to load playlist $playlistId", err)
                _playlistState.value = PlaylistUiState(
                    isOpen = true,
                    isLoading = false,
                    isLoadingMore = false,
                    contentMode = mode,
                    errorMessage = err.message ?: "Playlist error"
                )
            }
            }
        }
    }

    private fun startAutoLoadRemainingPlaylistPages(
        generation: Long,
        mode: ContentMode,
        initialDetails: PlaylistDetails
    ) {
        val initialToken = initialDetails.continuationToken?.takeIf { it.isNotBlank() } ?: return
        playlistMoreJob?.cancel()
        playlistMoreJob = viewModelScope.launch {
            val notifLabel = stringsForLanguage(settingsRepo.current().language).backgroundPlaylistLoadingNotif
            withBackgroundLoadTracking(notifLabel) {
            val tagForThisPlaylist = "playlist:${initialDetails.id}:$generation"
            val seenIds = initialDetails.items.mapTo(HashSet()) { it.id }
            val seenTokens = hashSetOf<String>()
            val accumulated = initialDetails.items.toMutableList()
            var nextToken: String? = initialToken
            var pageCount = 1
            try {
                while (
                    generation == playlistGeneration.get() &&
                    nextToken != null &&
                    pageCount < 50 &&
                    seenTokens.add(nextToken)
                ) {
                    val curSettings = settingsRepo.current()
                    val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                        curSettings.googleCookieHeader,
                        curSettings.privateBrowsingEnabled
                    )
                    var page: MediaSearchPage? = null
                    var lastErr: Throwable? = null
                    for (attempt in 0..2) {
                        if (generation != playlistGeneration.get()) return@launch
                        if (attempt > 0) {
                            delay(if (attempt == 1) 1_200L else 2_500L)
                            if (generation != playlistGeneration.get()) return@launch
                        }
                        val res = runCatching {
                            app.innertubeClient.fetchPlaylistContinuation(
                                continuationToken = nextToken!!,
                                mode = mode,
                                language = curSettings.language,
                                cookieHeader = effectiveCookie
                            )
                        }
                        if (res.isSuccess) {
                            page = res.getOrThrow()
                            lastErr = null
                            break
                        }
                        val err = res.exceptionOrNull()
                        if (err is CancellationException) throw err
                        lastErr = err
                    }
                    if (page == null) {
                        logger.warn(
                            "Playlist",
                            "Auto-pagination paused at page $pageCount for ${initialDetails.id}",
                            lastErr
                        )
                        if (generation == playlistGeneration.get()) {
                            _playlistState.update { state ->
                                if (generation != playlistGeneration.get()) state
                                else state.copy(isLoadingMore = false)
                            }
                        }
                        return@launch
                    }
                    if (generation != playlistGeneration.get()) return@launch
                    pageCount++
                    val added = page.items.filter { it.id.isNotBlank() && seenIds.add(it.id) }
                    if (added.isEmpty()) {
                        nextToken = null
                        break
                    }
                    accumulated.addAll(added)
                    nextToken = page.continuationToken?.takeIf { it.isNotBlank() && it !in seenTokens }
                    val snapshotItems = accumulated.toList()
                    val hasMore = nextToken != null && pageCount < 50
                    _playlistState.update { state ->
                        val openDetails = state.details
                        if (generation != playlistGeneration.get() || !state.isOpen || openDetails?.id != initialDetails.id) {
                            return@update state
                        }
                        state.copy(
                            isLoadingMore = hasMore,
                            details = openDetails.copy(
                                items = snapshotItems,
                                continuationToken = if (hasMore) nextToken else null
                            )
                        )
                    }
                    if (activePlaylistQueueTag == tagForThisPlaylist) {
                        playerController.appendTracksToQueueSource(
                            sourceTag = tagForThisPlaylist,
                            newItems = added,
                            shuffleInserted = activePlaylistQueueShuffled
                        )
                    }
                }
                if (generation == playlistGeneration.get()) {
                    val finalItems = accumulated.toList()
                    _playlistState.update { state ->
                        val openDetails = state.details
                        if (generation != playlistGeneration.get() || !state.isOpen || openDetails?.id != initialDetails.id) {
                            return@update state.copy(isLoadingMore = false)
                        }
                        state.copy(
                            isLoadingMore = false,
                            details = openDetails.copy(
                                items = finalItems,
                                continuationToken = null
                            )
                        )
                    }
                }
            } finally {
                if (generation == playlistGeneration.get()) {
                    _playlistState.update { state ->
                        if (state.isLoadingMore) state.copy(isLoadingMore = false) else state
                    }
                }
            }
            }
        }
    }

    fun loadMorePlaylistItems() {
        val cur = _playlistState.value
        val details = cur.details ?: return
        val cont = details.continuationToken
        if (!cur.isOpen || cur.isLoading || cur.isLoadingMore || details.isLocal || cont.isNullOrBlank()) {
            return
        }
        val generation = playlistGeneration.get()
        _playlistState.update { it.copy(isLoadingMore = true) }
        startAutoLoadRemainingPlaylistPages(generation, cur.contentMode, details)
    }

    fun playOpenPlaylist(
        tracks: List<MediaItem>,
        startIndex: Int,
        shuffle: Boolean
    ) {
        val list = if (shuffle) tracks.shuffled() else tracks
        val targetIdx = if (shuffle) 0 else startIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        val lead = list.getOrNull(targetIdx) ?: return
        val curDetails = _playlistState.value.details
        val tag = curDetails?.takeIf { !it.isLocal }?.let {
            "playlist:${it.id}:${playlistGeneration.get()}"
        }
        activePlaylistQueueTag = tag
        activePlaylistQueueShuffled = shuffle
        playerController.playItem(
            item = lead,
            queue = list,
            startIndex = targetIdx,
            queueSourceTag = tag
        )
    }

    suspend fun awaitOpenPlaylistDetails(): PlaylistDetails? {
        playlistMoreJob?.join()
        return _playlistState.value.details
    }

    fun openLocalPlaylist(playlist: LocalPlaylist) {
        playlistJob?.cancel()
        playlistMoreJob?.cancel()
        val generation = playlistGeneration.incrementAndGet()
        playlistJob = viewModelScope.launch {
            _playlistState.value = PlaylistUiState(isOpen = true, isLoading = true)
            val tracks = database.getPlaylistTracks(playlist.id)
            if (generation != playlistGeneration.get()) return@launch
            _playlistState.value = PlaylistUiState(
                isOpen = true,
                isLoading = false,
                isLoadingMore = false,
                details = PlaylistDetails(
                    id = playlist.id,
                    title = playlist.title,
                    author = "",
                    thumbnailUrl = playlist.thumbnailUrl,
                    isMix = false,
                    isLocal = true,
                    items = tracks
                )
            )
        }
    }

    fun closePlaylistScreen() {
        val cur = _playlistState.value
        val curDetails = cur.details
        val curGen = playlistGeneration.get()
        val keepQueueStream = playlistMoreJob?.isActive == true &&
            curDetails != null &&
            activePlaylistQueueTag == "playlist:${curDetails.id}:$curGen"
        if (!keepQueueStream) {
            playlistJob?.cancel()
            playlistMoreJob?.cancel()
            playlistGeneration.incrementAndGet()
        }
        _playlistState.value = PlaylistUiState(isOpen = false)
    }

    fun refreshLocalPlaylistIfOpen(playlistId: String) {
        val open = _playlistState.value.details
        if (_playlistState.value.isOpen && open?.isLocal == true && open.id == playlistId) {
            viewModelScope.launch {
                val tracks = database.getPlaylistTracks(playlistId)
                val latestMeta = database.playlists.value.firstOrNull { it.id == playlistId }
                _playlistState.update {
                    it.copy(
                        details = open.copy(
                            title = latestMeta?.title ?: open.title,
                            items = tracks
                        )
                    )
                }
            }
        }
    }

    suspend fun resolveMediaInfoForSheet(item: MediaItem): ResolvedMediaInfo? {
        val curSettings = settings.value
        val fast = if (!item.isPlaylist) {
            app.innertubeClient.fetchPlayerStreamsFast(
                videoId = item.id,
                language = curSettings.language,
                contentMode = item.contentMode
            )
        } else null
        if (fast != null) return fast
        val cookieFile = settingsRepo.getActiveCookieFileOrNull(
            PrivacyPolicy.effectiveGoogleCookie(curSettings.googleCookieHeader, curSettings.privateBrowsingEnabled)
        )
        return ytDlpEngine.resolveMediaInfo(item.url, cookieFile)
    }

    fun buildDefaultDownloadConfig(
        item: MediaItem,
        modeOverride: DownloadMode? = null
    ): DownloadRequestConfig {
        val s = settings.value
        val mode = modeOverride ?: s.defaultDownloadMode
        return DownloadRequestConfig(
            item = item,
            mode = mode,
            videoContainer = s.defaultVideoContainer,
            videoHeight = s.defaultVideoQuality,
            audioFormat = s.defaultAudioFormat,
            audioBitrate = s.defaultAudioBitrate,
            embedMetadata = s.defaultEmbedMetadata,
            embedThumbnail = s.defaultEmbedThumbnail,
            embedSubs = s.defaultEmbedSubs,
            sponsorBlockEnabled = s.sponsorBlockEnabled,
            sponsorBlockCategories = s.sponsorBlockCategories,
            sponsorBlockAccurateCut = s.sponsorBlockAccurateCut,
            treeUri = s.downloadTreeUri,
            folderDisplayName = s.downloadFolderName,
            concurrentFragments = s.concurrentFragments,
            downloadLyrics = s.defaultDownloadLyrics,
            protectVideo = s.protectedVideoDownloads,
            protectAudio = s.protectedAudioDownloads
        )
    }

    suspend fun executeDownload(
        config: DownloadRequestConfig,
        batchItems: List<MediaItem>?,
        dontAskLocationAgain: Boolean,
        dontAskFormatQualityAgain: Boolean
    ): DownloadEnqueueResult {
        viewModelScope.launch {
            if (dontAskLocationAgain) {
                settingsRepo.setAskDownloadLocation(false)
            }
            if (dontAskFormatQualityAgain) {
                settingsRepo.setAskFormatQuality(false)
                settingsRepo.saveDefaultFormats(
                    mode = config.mode,
                    videoContainer = config.videoContainer,
                    videoQuality = config.videoHeight,
                    audioFormat = config.audioFormat,
                    audioBitrate = config.audioBitrate,
                    embedMetadata = config.embedMetadata,
                    embedThumbnail = config.embedThumbnail,
                    embedSubs = config.embedSubs,
                    downloadLyrics = config.downloadLyrics
                )
                settingsRepo.setProtectedVideoDownloads(config.protectVideo)
                settingsRepo.setProtectedAudioDownloads(config.protectAudio)
            }
        }
        return if (!batchItems.isNullOrEmpty()) {
            downloadManager.enqueueBatch(batchItems, config)
        } else {
            downloadManager.enqueue(config)
        }
    }

    fun deleteDownloadedMedia(
        media: DownloadedMedia,
        mode: DownloadMode = DownloadMode.BOTH
    ): DownloadDeletionPlan {
        val plan = DownloadDeletionPolicy.planDeletion(media, mode)
        if (plan.isNoOp) return plan
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (plan.deleteVideoFile) {
                    storageManager.delete(media.videoUri)
                }
                if (plan.deleteAudioFile) {
                    storageManager.delete(media.audioUri)
                }
            }
            when {
                plan.removeDatabaseRow -> database.deleteDownloadedMedia(media.mediaId)
                plan.deleteVideoFile -> database.removeDownloadedVersion(media.mediaId, isVideo = true)
                plan.deleteAudioFile -> database.removeDownloadedVersion(media.mediaId, isVideo = false)
            }
            if (plan.deleteSavedLyrics) {
                database.deleteSavedLyrics(media.mediaId)
            }
            if (plan.deleteSavedSubtitles) {
                database.deleteSavedSubtitles(media.mediaId)
            }
            playerController.refreshLocalAvailabilityFor(media.mediaId)
        }
        return plan
    }

    fun handleGoogleCookiesCaptured(cookieHeader: String) {
        viewModelScope.launch {
            val account = app.innertubeClient.fetchAccountInfo(cookieHeader)
            settingsRepo.saveGoogleSession(
                cookieHeader = cookieHeader,
                accountName = account?.name ?: "Google",
                accountEmail = account?.email.orEmpty(),
                avatarUrl = account?.avatarUrl.orEmpty()
            )
            app.homeFeedCache.clearAll()
            loadHomeFeed(force = true, userInitiated = false)
            refreshGoogleSync()
        }
    }

    fun applyTransferredGoogleSession(payload: TvGoogleSessionPayload) {
        viewModelScope.launch {
            settingsRepo.saveGoogleSession(
                cookieHeader = payload.cookieHeader,
                accountName = payload.accountName.ifBlank { "Google" },
                accountEmail = payload.accountEmail,
                avatarUrl = payload.avatarUrl
            )
            app.homeFeedCache.clearAll()
            loadHomeFeed(force = true, userInitiated = false)
            refreshGoogleSync()
        }
    }

    fun applyTransferredDiscordSession(payload: TvDiscordSessionPayload) {
        viewModelScope.launch {
            settingsRepo.saveDiscordSession(
                accessToken = payload.accessToken,
                refreshToken = payload.refreshToken,
                expiresAtMs = payload.expiresAtMs,
                username = payload.username,
                displayName = payload.displayName,
                avatarUrl = payload.avatarUrl
            )
        }
    }

    fun signOutGoogle() {
        viewModelScope.launch {
            settingsRepo.clearGoogleSession()
            _googleSync.value = GoogleSyncState()
            _remotePickerPlaylists.value = RemotePlaylistsPickerState()
            app.homeFeedCache.clearAll()
            loadHomeFeed(force = true, userInitiated = false)
        }
    }

    fun refreshWritableRemotePlaylists(mode: ContentMode) {
        viewModelScope.launch {
            val curSettings = settingsRepo.current()
            val cookie = curSettings.googleCookieHeader ?: return@launch
            _remotePickerPlaylists.update { it.copy(isLoading = true) }
            val list = runCatching {
                app.innertubeClient.fetchWritablePlaylists(mode, curSettings.language, cookie)
            }.getOrDefault(emptyList())
            _remotePickerPlaylists.update { cur ->
                if (mode == ContentMode.YOUTUBE_MUSIC) {
                    cur.copy(isLoading = false, ytMusicPlaylists = list)
                } else {
                    cur.copy(isLoading = false, youtubePlaylists = list)
                }
            }
        }
    }

    suspend fun addItemToRemotePlaylist(
        item: MediaItem,
        playlist: PlaylistDetails,
        mode: ContentMode
    ): Boolean {
        val cookie = settingsRepo.current().googleCookieHeader ?: return false
        val targetVid = if (mode == ContentMode.YOUTUBE_MUSIC) {
            item.counterpartAudioId ?: item.id
        } else {
            item.counterpartVideoId ?: item.id
        }
        return app.innertubeClient.addVideoToRemotePlaylist(playlist.id, targetVid, mode, cookie)
    }

    suspend fun createRemotePlaylistAndAdd(
        item: MediaItem,
        title: String,
        mode: ContentMode
    ): PlaylistDetails? {
        val cookie = settingsRepo.current().googleCookieHeader ?: return null
        val targetVid = if (mode == ContentMode.YOUTUBE_MUSIC) {
            item.counterpartAudioId ?: item.id
        } else {
            item.counterpartVideoId ?: item.id
        }
        val created = app.innertubeClient.createRemotePlaylist(title, targetVid, mode, cookie)
        if (created != null) {
            refreshWritableRemotePlaylists(mode)
            refreshGoogleSync()
        }
        return created
    }

    suspend fun createStandaloneRemotePlaylist(
        title: String,
        mode: ContentMode
    ): PlaylistDetails? {
        val cookie = settingsRepo.current().googleCookieHeader ?: return null
        val created = app.innertubeClient.createRemotePlaylist(
            title = title,
            firstVideoId = null,
            mode = mode,
            cookieHeader = cookie
        )
        if (created != null) {
            refreshWritableRemotePlaylists(mode)
            refreshGoogleSync()
        }
        return created
    }

    suspend fun saveCommunityPlaylistToGoogleLibrary(
        playlistId: String,
        mode: ContentMode
    ): Boolean {
        val cookie = settingsRepo.current().googleCookieHeader ?: return false
        val ok = app.innertubeClient.saveCommunityPlaylistToLibrary(playlistId, mode, cookie)
        if (ok) {
            refreshGoogleSync()
        }
        return ok
    }

    suspend fun importTracksToLocalPlaylist(
        playlistId: String,
        tracks: List<MediaItem>
    ): Int = database.addTracksToPlaylist(playlistId, tracks)

    suspend fun addTracksToRemotePlaylist(
        tracks: List<MediaItem>,
        playlist: PlaylistDetails,
        mode: ContentMode
    ): Int {
        val cookie = settingsRepo.current().googleCookieHeader ?: return 0
        val ids = tracks
            .filter { !it.isPlaylist && it.id.isNotBlank() }
            .map {
                if (mode == ContentMode.YOUTUBE_MUSIC) {
                    it.counterpartAudioId ?: it.id
                } else {
                    it.counterpartVideoId ?: it.id
                }
            }
            .distinct()
        val added = app.innertubeClient.addVideosToRemotePlaylist(playlist.id, ids, mode, cookie)
        if (added > 0) {
            refreshGoogleSync()
        }
        return added
    }

    suspend fun createRemotePlaylistWithTracks(
        tracks: List<MediaItem>,
        title: String,
        mode: ContentMode
    ): PlaylistDetails? {
        val cookie = settingsRepo.current().googleCookieHeader ?: return null
        val ids = tracks
            .filter { !it.isPlaylist && it.id.isNotBlank() }
            .map {
                if (mode == ContentMode.YOUTUBE_MUSIC) {
                    it.counterpartAudioId ?: it.id
                } else {
                    it.counterpartVideoId ?: it.id
                }
            }
            .distinct()
        val created = app.innertubeClient.createRemotePlaylist(
            title = title,
            firstVideoId = null,
            mode = mode,
            cookieHeader = cookie,
            initialVideoIds = ids
        )
        if (created != null) {
            refreshWritableRemotePlaylists(mode)
            refreshGoogleSync()
        }
        return created
    }

    suspend fun quickLikeItem(item: MediaItem): Boolean {
        val cookie = settingsRepo.current().googleCookieHeader ?: return false
        val targetVid = if (item.contentMode == ContentMode.YOUTUBE_MUSIC) {
            item.counterpartAudioId ?: item.id
        } else {
            item.id
        }
        return app.innertubeClient.rateVideo(targetVid, LikeRating.LIKE, item.contentMode, cookie)
    }

    suspend fun resolvePlaylistTracks(playlistItem: MediaItem): List<MediaItem> {
        val resolvedTarget = UrlParser.resolvePlaylistOpenTarget(playlistItem)
        val plId = resolvedTarget.first.ifBlank { playlistItem.playlistId ?: playlistItem.id }
        if (plId.startsWith("local_")) {
            return database.getPlaylistTracks(plId)
        }
        val curSettings = settingsRepo.current()
        val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
            curSettings.googleCookieHeader,
            curSettings.privateBrowsingEnabled
        )
        return runCatching {
            app.innertubeClient.fetchFullPlaylistOrMix(
                playlistId = plId,
                seedVideoId = resolvedTarget.second,
                mode = playlistItem.contentMode,
                language = curSettings.language,
                cookieHeader = effectiveCookie
            ).items
        }.getOrDefault(emptyList())
    }

    fun refreshGoogleSync(allowHealRetry: Boolean = true) {
        val mode = _contentMode.value
        viewModelScope.launch {
            val curSettings = settingsRepo.current()
            val cookie = curSettings.googleCookieHeader ?: return@launch
            withBackgroundLoadTracking(stringsForLanguage(curSettings.language).backgroundContentLoadingNotif) {
            _googleSync.update { it.copy(isSyncing = true) }
            var sawAuthError = false
            val histDeferred = async {
                runCatching {
                    app.innertubeClient.fetchSyncedHistory(mode, curSettings.language, cookie)
                }.onFailure { err ->
                    if (err is InnertubeAuthException) sawAuthError = true
                    logger.warn("GoogleSync", "Failed synced history for $mode", err)
                }.getOrDefault(emptyList())
            }
            val plDeferred = async {
                runCatching {
                    app.innertubeClient.fetchSyncedPlaylists(mode, curSettings.language, cookie)
                }.onFailure { err ->
                    if (err is InnertubeAuthException) sawAuthError = true
                    logger.warn("GoogleSync", "Failed synced playlists for $mode", err)
                }.getOrDefault(emptyList())
            }
            val syncedHistory = histDeferred.await()
            val syncedPlaylists = plDeferred.await()
            val hasCustomPlaylists = syncedPlaylists.any { it.id !in setOf("LL", "WL", "LM") }

            if (allowHealRetry && (sawAuthError || (syncedHistory.isEmpty() && !hasCustomPlaylists))) {
                val healed = healGoogleCookiesFromWebViewIfNeeded(forceCheck = true)
                if (healed) {
                    loadHomeFeed(force = true)
                    refreshGoogleSync(allowHealRetry = false)
                    return@launch
                }
            }

            _googleSync.value = GoogleSyncState(
                isSyncing = false,
                syncedHistory = syncedHistory,
                syncedPlaylists = syncedPlaylists
            )
            }
        }
    }

    fun onFolderPicked(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            resolver.takePersistableUriPermission(uri, flags)
        }
        val displayName = storageManager.getFolderDisplayName(uri)
        viewModelScope.launch {
            settingsRepo.setDownloadLocation(uri.toString(), displayName)
        }
    }

    fun resetDownloadFolder() {
        val defaultName = stringsForLanguage(settings.value.language).defaultPublicFoldersLabel
        viewModelScope.launch {
            settingsRepo.setDownloadLocation(null, defaultName)
        }
    }

    fun clearLocalWatchHistory() {
        viewModelScope.launch {
            vmTubeAccountManager.clearLocalWatchHistoryAndSync()
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VMTubeApp(
    incomingSharedText: String?,
    onSharedTextConsumed: () -> Unit,
    incomingTvLoginCode: String? = null,
    onTvLoginCodeConsumed: () -> Unit = {},
    incomingTvPairRequest: TvPairDeepLink? = null,
    onTvPairRequestConsumed: () -> Unit = {},
    isInPipMode: Boolean = false,
    onEnterPip: () -> Unit = {},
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
    val isWaitingForWifi by vm.isWaitingForWifi.collectAsStateWithLifecycle()
    val localHistory by vm.localHistory.collectAsStateWithLifecycle()
    val localPlaylists by vm.localPlaylists.collectAsStateWithLifecycle()
    val watchProgressMap by vm.watchProgress.collectAsStateWithLifecycle()
    val playerState by vm.playerState.collectAsStateWithLifecycle()
    val activeExoPlayer by vm.activePlayer.collectAsStateWithLifecycle()
    val engineState by vm.engineState.collectAsStateWithLifecycle()
    val updateState by vm.updateState.collectAsStateWithLifecycle()
    val discordState by vm.discordState.collectAsStateWithLifecycle()
    val vmtubeSyncState by vm.vmtubeSyncState.collectAsStateWithLifecycle()
    val castState by vm.castState.collectAsStateWithLifecycle()

    val downloadedMap = remember(downloads) { downloads.associateBy { it.mediaId } }
    val strings = stringsForLanguage(settings.language)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var isIgnoringBatteryOptimizations by remember {
        mutableStateOf(
            context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var handledInitialLifecycleStart by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (handledInitialLifecycleStart) {
                        vm.resumeInterruptedContentLoads()
                    } else {
                        handledInitialLifecycleStart = true
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    isIgnoringBatteryOptimizations = context.getSystemService(PowerManager::class.java)
                        ?.isIgnoringBatteryOptimizations(context.packageName) == true
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var activeTab by remember { mutableIntStateOf(0) } // 0=Home, 1=Search, 2=Library, 3=Settings
    val playerExpandProgress = remember { Animatable(0f) }
    var playerTargetExpanded by remember { mutableStateOf(false) }
    val playerExpandSpring = remember {
        spring<Float>(dampingRatio = 0.86f, stiffness = 380f)
    }

    fun expandPlayer() {
        playerTargetExpanded = true
        scope.launch {
            playerExpandProgress.animateTo(1f, animationSpec = playerExpandSpring)
        }
    }

    fun collapsePlayer() {
        playerTargetExpanded = false
        scope.launch {
            playerExpandProgress.animateTo(0f, animationSpec = playerExpandSpring)
        }
    }

    LaunchedEffect(playerState.hasActiveSession) {
        if (!playerState.hasActiveSession) {
            playerTargetExpanded = false
            playerExpandProgress.snapTo(0f)
        }
    }

    var showGoogleLogin by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var showCastSheet by remember { mutableStateOf(false) }
    var pendingDownloadSheet by remember { mutableStateOf<PendingDownloadSheet?>(null) }
    var pendingPlaylistPickerTarget by remember { mutableStateOf<PlaylistPickerTarget?>(null) }
    var pendingActionItem by remember { mutableStateOf<MediaItem?>(null) }
    var pendingTvApproveInitialCode by remember { mutableStateOf<String?>(null) }
    var isSubmittingTvApprove by remember { mutableStateOf(false) }
    var tvApproveError by remember { mutableStateOf<String?>(null) }
    var showTvAccountTransferDialog by remember { mutableStateOf(false) }
    var pendingTvPairDeepLink by remember { mutableStateOf<TvPairDeepLink?>(null) }
    var isSubmittingTvTransfer by remember { mutableStateOf(false) }
    var tvTransferError by remember { mutableStateOf<String?>(null) }
    var lastNotifiedDiscordAuth by remember { mutableStateOf(discordState.isAuthenticating) }

    LaunchedEffect(discordState.isAuthenticating, discordState.isConnected, discordState.lastError) {
        if (lastNotifiedDiscordAuth && !discordState.isAuthenticating) {
            if (discordState.isConnected) {
                val name = discordState.displayName ?: discordState.username ?: "Discord"
                Toast.makeText(context, strings.discordLoginSuccessToast(name), Toast.LENGTH_SHORT).show()
            } else if (!discordState.lastError.isNullOrBlank()) {
                Toast.makeText(context, strings.discordLoginFailedToast, Toast.LENGTH_LONG).show()
            }
        }
        lastNotifiedDiscordAuth = discordState.isAuthenticating
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            vm.onFolderPicked(uri)
        }
    }

    // Handle incoming vmtube://tv-login?code=XXXXXX deep link
    LaunchedEffect(incomingTvLoginCode) {
        val code = incomingTvLoginCode?.trim().orEmpty()
        if (code.isEmpty()) return@LaunchedEffect
        onTvLoginCodeConsumed()
        tvApproveError = null
        pendingTvApproveInitialCode = code
    }

    LaunchedEffect(incomingTvPairRequest) {
        val req = incomingTvPairRequest ?: return@LaunchedEffect
        onTvPairRequestConsumed()
        tvTransferError = null
        pendingTvPairDeepLink = req
        showTvAccountTransferDialog = true
    }

    // Handle external shared YouTube / YT Music link
    LaunchedEffect(incomingSharedText) {
        val raw = incomingSharedText?.trim().orEmpty()
        if (raw.isEmpty()) return@LaunchedEffect
        onSharedTextConsumed()
        when (val parsed = UrlParser.parse(raw, contentMode)) {
            is ParsedInput.Video -> {
                val targetMode = if (parsed.contentMode == ContentMode.YOUTUBE_MUSIC) {
                    PlaybackMode.AUDIO
                } else {
                    PlaybackMode.VIDEO
                }
                vm.setContentMode(parsed.contentMode)
                vm.openParsedVideo(parsed, preferredMode = targetMode)
                expandPlayer()
            }
            is ParsedInput.PlaylistOrMix -> {
                vm.setContentMode(parsed.contentMode)
                vm.openPlaylistOrMix(
                    playlistId = parsed.playlistId,
                    seedVideoId = parsed.seedVideoId,
                    mode = parsed.contentMode,
                    fallbackUrl = parsed.normalizedUrl
                )
            }
            is ParsedInput.SearchQuery -> {
                activeTab = 1
                vm.updateSearchQuery(parsed.query)
                vm.submitSearchOrUrl(parsed.query)
            }
        }
    }

    fun showFeedback(message: String) {
        if (playerTargetExpanded || playerExpandProgress.value > 0.05f || pendingPlaylistPickerTarget != null || pendingDownloadSheet != null || pendingActionItem != null) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    fun togglePrivateBrowsingWithFeedback() {
        val next = !settings.privateBrowsingEnabled
        vm.setPrivateBrowsing(next)
        showFeedback(
            if (next) strings.privateBrowsingEnabledToast else strings.privateBrowsingDisabledToast
        )
    }

    fun openPlaylistPickerForMediaItem(target: MediaItem) {
        pendingPlaylistPickerTarget = if (UrlParser.isPlaylistMediaItem(target)) {
            val playlistTarget = UrlParser.resolvePlaylistOpenTarget(target)
            val resolvedId = playlistTarget.first.ifBlank { target.playlistId ?: target.id }
            PlaylistPickerTarget(
                communityPlaylist = PlaylistDetails(
                    id = resolvedId,
                    title = target.title,
                    author = target.author,
                    thumbnailUrl = target.thumbnailUrl,
                    isMix = resolvedId.removePrefix("VL").startsWith("RD"),
                    isLocal = false,
                    items = emptyList()
                )
            )
        } else {
            PlaylistPickerTarget(singleItem = target)
        }
    }

    fun formatDownloadResultToast(res: DownloadEnqueueResult, isBatch: Boolean): String = when {
        res.enqueuedJobs == 0 && res.skippedAlreadyDownloaded > 0 ->
            if (isBatch) strings.downloadAllAlreadyDownloadedToast else strings.downloadAlreadyDownloadedToast
        res.enqueuedJobs == 0 && res.skippedAlreadyQueued > 0 ->
            strings.downloadAlreadyQueuedToast
        res.enqueuedJobs > 0 && res.skippedAlreadyDownloaded > 0 ->
            strings.downloadQueuedSkippedFormat(res.enqueuedJobs, res.skippedAlreadyDownloaded)
        res.enqueuedJobs > 0 && res.waitingForWifi ->
            strings.downloadWaitingWifiToast
        res.enqueuedJobs > 0 && res.isPaused ->
            strings.downloadAddedWhilePausedToast
        else -> strings.downloadQueuedToast
    }

    fun triggerDownloadRequest(
        item: MediaItem,
        batchItems: List<MediaItem>? = null,
        modeOverride: DownloadMode? = null
    ) {
        val curSettings = vm.settings.value
        if (modeOverride == null && !curSettings.askFormatQuality && !curSettings.askDownloadLocation) {
            val cfg = vm.buildDefaultDownloadConfig(item)
            scope.launch {
                val res = vm.executeDownload(cfg, batchItems, dontAskLocationAgain = false, dontAskFormatQualityAgain = false)
                showFeedback(formatDownloadResultToast(res, isBatch = !batchItems.isNullOrEmpty()))
            }
            return
        }
        val locationOnly = (modeOverride == null && !curSettings.askFormatQuality && curSettings.askDownloadLocation)
        pendingDownloadSheet = PendingDownloadSheet(
            item = item,
            batchItems = batchItems,
            initialModeOverride = modeOverride,
            locationOnlyMode = locationOnly
        )
    }

    fun handleEnqueue(item: MediaItem, playNext: Boolean) {
        if (!UrlParser.isPlaylistMediaItem(item)) {
            if (playNext) {
                vm.playerController.playNextInQueue(listOf(item))
            } else {
                vm.playerController.addToQueue(listOf(item))
            }
            showFeedback(if (playNext) strings.addedToQueueNextToast else strings.addedToQueueEndToast)
        } else {
            scope.launch {
                val tracks = vm.resolvePlaylistTracks(item)
                if (tracks.isNotEmpty()) {
                    if (playNext) vm.playerController.playNextInQueue(tracks)
                    else vm.playerController.addToQueue(tracks)
                    showFeedback(strings.playlistAddedToQueueToast(tracks.size))
                }
            }
        }
    }

    fun handleCopyLink(url: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("VMTube", url))
        showFeedback(strings.linkCopiedToast)
    }

    fun handleShareUrl(title: String, url: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TITLE, title)
            putExtra(Intent.EXTRA_TEXT, url)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, strings.shareLinkBtn))
        }
    }

    fun handleShareItem(item: MediaItem) {
        val mode = if (item.contentMode == ContentMode.YOUTUBE_MUSIC) PlaybackMode.AUDIO else PlaybackMode.VIDEO
        val shareUrl = UrlParser.buildShareUrl(item, mode)
        handleShareUrl(item.title, shareUrl)
    }

    val activeArtworkUrl = if (!playerState.hasActiveSession) {
        ""
    } else {
        playerState.displayThumbnailUrl.ifBlank {
            playerState.currentItem?.thumbnailUrl.orEmpty()
        }
    }
    var adaptivePalette by remember { mutableStateOf<ColorThemePalette?>(null) }
    val fallbackPalette = remember(settings.colorTheme) { paletteFor(settings.colorTheme) }

    LaunchedEffect(settings.adaptiveThemeEnabled, activeArtworkUrl, settings.colorTheme) {
        if (!settings.adaptiveThemeEnabled || activeArtworkUrl.isBlank()) {
            adaptivePalette = null
            return@LaunchedEffect
        }
        val cached = ArtworkThemeExtractor.getCached(activeArtworkUrl)
        if (cached != null) {
            adaptivePalette = cached
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            val bytes = vm.playerController.getArtworkBytes(activeArtworkUrl)
            if (bytes != null) {
                ArtworkThemeExtractor.extractPaletteFromBytes(bytes, fallbackPalette)
            } else {
                null
            }
        }
        if (extracted != null) {
            ArtworkThemeExtractor.putCached(activeArtworkUrl, extracted)
        }
        adaptivePalette = extracted
    }

    var artworkMeshPalette by remember { mutableStateOf<CastPaletteColors?>(null) }
    LaunchedEffect(settings.animatedPlayerBackground, activeArtworkUrl) {
        if (!settings.animatedPlayerBackground || activeArtworkUrl.isBlank()) {
            artworkMeshPalette = null
            return@LaunchedEffect
        }
        val cached = vm.playerController.getCachedArtworkMeshPalette(activeArtworkUrl)
        if (cached != null) {
            artworkMeshPalette = cached
            return@LaunchedEffect
        }
        artworkMeshPalette = vm.playerController.getArtworkMeshPalette(activeArtworkUrl)
    }

    CompositionLocalProvider(
        LocalAppStrings provides strings,
        LocalWatchProgressMap provides watchProgressMap
    ) {
        VMTubeTheme(
            themePreference = settings.theme,
            colorTheme = settings.colorTheme,
            dynamicColor = settings.dynamicColor,
            adaptivePalette = if (settings.adaptiveThemeEnabled) adaptivePalette else null,
            contentMode = contentMode
        ) {
            if (isInPipMode && playerState.hasActiveSession) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                player = activeExoPlayer
                            }
                        },
                        update = { view ->
                            if (view.player !== activeExoPlayer) {
                                view.player = activeExoPlayer
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (!playerState.currentSubtitleText.isNullOrBlank()) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.76f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = playerState.currentSubtitleText.orEmpty(),
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                return@VMTubeTheme
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val sheetTravelPx = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)
                val expandP = playerExpandProgress.value.coerceIn(0f, 1f)

                fun handlePlayerVerticalDragDelta(deltaY: Float) {
                    val next = (playerExpandProgress.value - (deltaY / sheetTravelPx)).coerceIn(0f, 1f)
                    scope.launch {
                        playerExpandProgress.snapTo(next)
                    }
                }

                fun handlePlayerVerticalDragEnd(velocityY: Float, startedExpanded: Boolean) {
                    val shouldExpand = PlayerGestureMath.shouldExpandAfterVerticalDrag(
                        progress = playerExpandProgress.value,
                        velocityY = velocityY,
                        startedExpanded = startedExpanded
                    )
                    if (shouldExpand) {
                        expandPlayer()
                    } else {
                        collapsePlayer()
                    }
                }

                val navItems = remember(strings) {
                    listOf(
                        NavBarTabItem(strings.navHome, Icons.Rounded.Home),
                        NavBarTabItem(strings.navSearch, Icons.Rounded.Search),
                        NavBarTabItem(strings.navLibrary, Icons.Rounded.LibraryMusic),
                        NavBarTabItem(strings.navSettings, Icons.Rounded.Settings)
                    )
                }

                Scaffold(
                    modifier = Modifier.graphicsLayer {
                        val scale = 1f - (expandP * 0.045f)
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - (expandP * 0.18f)
                        shape = RoundedCornerShape((expandP * 20f).dp)
                        clip = expandP > 0.01f
                    },
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!playlistState.isOpen && !showGoogleLogin && !showLogs) {
                            Column {
                                if (playerState.hasActiveSession) {
                                    MiniPlayerBar(
                                        state = playerState,
                                        onExpand = { expandPlayer() },
                                        onTogglePlayPause = { vm.playerController.togglePlayPause() },
                                        onNext = { vm.playerController.skipNext() },
                                        onPrevious = { vm.playerController.skipPrevious() },
                                        onClose = { vm.playerController.stopAndClear() },
                                        onVerticalDragDelta = { handlePlayerVerticalDragDelta(it) },
                                        onVerticalDragEnd = { handlePlayerVerticalDragEnd(it, startedExpanded = false) },
                                        modifier = Modifier.graphicsLayer {
                                            alpha = (1f - expandP * 1.8f).coerceIn(0f, 1f)
                                            translationY = -(expandP * 28f)
                                        }
                                    )
                                }
                                AnimatedNavigationBar(
                                    selectedIndex = activeTab,
                                    items = navItems,
                                    onSelect = { activeTab = it }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    val bottomPad = innerPadding.calculateBottomPadding()
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (playlistState.isOpen) {
                            PlaylistScreen(
                                playlist = playlistState.details,
                                isLoading = playlistState.isLoading,
                                isLoadingMore = playlistState.isLoadingMore,
                                canLoadMore = playlistState.canLoadMore,
                                errorMessage = playlistState.errorMessage,
                                downloadedMap = downloadedMap,
                                bottomPadding = if (playerState.hasActiveSession) 80.dp else 0.dp,
                                onBack = { vm.closePlaylistScreen() },
                                onLoadMore = { vm.loadMorePlaylistItems() },
                                onPlayAll = { tracks, shuffle ->
                                    vm.playOpenPlaylist(tracks, startIndex = 0, shuffle = shuffle)
                                    expandPlayer()
                                },
                                    onPlayTrack = { track, all ->
                                        val startIdx = all.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                                        vm.playOpenPlaylist(all, startIndex = startIdx, shuffle = false)
                                    },
                                    onBatchDownload = { selected ->
                                        scope.launch {
                                            val curDetails = playlistState.details
                                            val effective = if (
                                                playlistState.isLoadingMore &&
                                                curDetails != null &&
                                                selected.size == curDetails.items.size
                                            ) {
                                                vm.awaitOpenPlaylistDetails()?.items ?: selected
                                            } else {
                                                selected
                                            }
                                            val lead = effective.firstOrNull() ?: return@launch
                                            triggerDownloadRequest(lead, batchItems = effective)
                                        }
                                    },
                                    onRenameLocalPlaylist = { plId, title ->
                                        scope.launch {
                                            vm.database.renamePlaylist(plId, title)
                                            vm.refreshLocalPlaylistIfOpen(plId)
                                        }
                                    },
                                    onDeleteLocalPlaylist = { plId ->
                                        scope.launch { vm.database.deletePlaylist(plId) }
                                    },
                                    onRemoveFromLocalPlaylist = { plId, mediaId ->
                                        scope.launch {
                                            vm.database.removeTrackFromPlaylist(plId, mediaId)
                                            vm.refreshLocalPlaylistIfOpen(plId)
                                        }
                                    },
                                    onSaveCommunityPlaylist = { pl ->
                                        scope.launch {
                                            val full = if (playlistState.isLoadingMore) {
                                                vm.awaitOpenPlaylistDetails() ?: pl
                                            } else {
                                                pl
                                            }
                                            pendingPlaylistPickerTarget = PlaylistPickerTarget(communityPlaylist = full)
                                        }
                                    },
                                    onOpenActions = { pendingActionItem = it },
                                    onSwipeToQueue = { handleEnqueue(it, playNext = true) }
                                )
                        } else {
                            AnimatedContent(
                                targetState = activeTab,
                                transitionSpec = {
                                    val forward = targetState > initialState
                                    val enter = slideInHorizontally(
                                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                                    ) { width ->
                                        if (forward) (width * 0.14f).toInt() else -(width * 0.14f).toInt()
                                    } + fadeIn(animationSpec = tween(durationMillis = 220))
                                    val exit = slideOutHorizontally(
                                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                                    ) { width ->
                                        if (forward) -(width * 0.10f).toInt() else (width * 0.10f).toInt()
                                    } + fadeOut(animationSpec = tween(durationMillis = 160))
                                    enter togetherWith exit
                                },
                                label = "mainTabTransition"
                            ) { tab ->
                                when (tab) {
                                    0 -> {
                                        HomeScreen(
                                    contentMode = contentMode,
                                    shelves = homeState.shelves,
                                    isLoading = homeState.isLoading,
                                    isManualRefreshing = homeState.isManualRefreshing,
                                    errorMessage = homeState.errorMessage,
                                    isSignedIn = settings.isGoogleSignedIn,
                                    accountName = settings.googleAccountName,
                                    recommendationMode = settings.recommendationMode,
                                    isOfflineFallback = homeState.isOfflineFallback,
                                    isPrivateBrowsing = settings.privateBrowsingEnabled,
                                    isLoadingMore = homeState.isLoadingMore,
                                    canLoadMore = homeState.canLoadMore,
                                    isCastConnected = castState.connectedDevice != null,
                                    downloadedMap = downloadedMap,
                                    bottomPadding = bottomPad,
                                    onContentModeChange = { vm.setContentMode(it) },
                                    onTogglePrivateBrowsing = { togglePrivateBrowsingWithFeedback() },
                                    onRecommendationModeChange = { vm.setRecommendationMode(it) },
                                    onRefresh = { vm.loadHomeFeed(force = true, userInitiated = true) },
                                    onLoadMore = { vm.loadMoreHomeFeed() },
                                    onOpenSearch = { activeTab = 1 },
                                    onOpenCastSheet = {
                                        vm.castManager.startDiscovery()
                                        showCastSheet = true
                                    },
                                    onOpenGoogleSignIn = { showGoogleLogin = true },
                                    onPlayItem = { item, mode, queue ->
                                        vm.openOrPlayItem(item, preferredMode = mode, queue = queue)
                                    },
                                    onOpenPlaylist = { plItem ->
                                        vm.openPlaylistItem(plItem)
                                    },
                                    onDownloadItem = { triggerDownloadRequest(it) },
                                    onAddToPlaylist = { openPlaylistPickerForMediaItem(it) },
                                    onOpenActions = { pendingActionItem = it },
                                    onSwipeToQueue = { handleEnqueue(it, playNext = true) }
                                )
                            }
                            1 -> {
                                SearchScreen(
                                    query = searchState.query,
                                    contentMode = contentMode,
                                    musicSearchFilter = searchState.musicSearchFilter,
                                    results = searchState.results,
                                    recentSearches = settings.recentSearches,
                                    suggestions = searchState.suggestions,
                                    isLoadingSuggestions = searchState.isLoadingSuggestions,
                                    showSuggestions = searchState.showSuggestions,
                                    isLoading = searchState.isLoading,
                                    isLoadingMore = searchState.isLoadingMore,
                                    canLoadMore = searchState.canLoadMore,
                                    errorMessage = searchState.errorMessage,
                                    hasSearched = searchState.hasSearched,
                                    isPrivateBrowsing = settings.privateBrowsingEnabled,
                                    downloadedMap = downloadedMap,
                                    bottomPadding = bottomPad,
                                    onQueryChange = { vm.updateSearchQuery(it) },
                                    onClearQuery = { vm.clearSearchQuery() },
                                    onSelectSuggestion = { vm.selectSearchSuggestion(it) },
                                    onFillSuggestion = { vm.updateSearchQuery(it) },
                                    onDismissSuggestions = { vm.dismissSearchSuggestions() },
                                    onContentModeChange = { vm.setContentMode(it) },
                                    onTogglePrivateBrowsing = { togglePrivateBrowsingWithFeedback() },
                                    onMusicSearchFilterChange = { vm.setMusicSearchFilter(it) },
                                    onSubmit = { vm.submitSearchOrUrl(it) },
                                    onLoadMore = { vm.loadMoreSearchResults() },
                                    onOpenDirectLink = { parsed ->
                                        when (parsed) {
                                            is ParsedInput.Video -> {
                                                vm.openParsedVideo(parsed)
                                                expandPlayer()
                                            }
                                            is ParsedInput.PlaylistOrMix -> {
                                                vm.openPlaylistOrMix(
                                                    playlistId = parsed.playlistId,
                                                    seedVideoId = parsed.seedVideoId,
                                                    mode = parsed.contentMode,
                                                    fallbackUrl = parsed.normalizedUrl
                                                )
                                            }
                                            is ParsedInput.SearchQuery -> vm.submitSearchOrUrl(parsed.query)
                                        }
                                    },
                                    onDownloadDirectVideo = { parsed ->
                                        val item = MediaItem(
                                            id = parsed.videoId,
                                            title = parsed.videoId,
                                            author = "",
                                            thumbnailUrl = "https://i.ytimg.com/vi/${parsed.videoId}/hqdefault.jpg",
                                            contentMode = parsed.contentMode,
                                            url = parsed.normalizedUrl
                                        )
                                        triggerDownloadRequest(item)
                                    },
                                    onClearRecentSearches = {
                                        scope.launch { vm.settingsRepo.clearRecentSearches() }
                                    },
                                    onPlayItem = { item, mode, queue ->
                                        vm.openOrPlayItem(item, preferredMode = mode, queue = queue)
                                    },
                                    onOpenPlaylist = { plItem ->
                                        vm.openPlaylistItem(plItem)
                                    },
                                    onDownloadItem = { triggerDownloadRequest(it) },
                                    onAddToPlaylist = { openPlaylistPickerForMediaItem(it) },
                                    onOpenActions = { pendingActionItem = it },
                                    onSwipeToQueue = { handleEnqueue(it, playNext = true) }
                                )
                            }
                            2 -> {
                                LibraryScreen(
                                    contentMode = contentMode,
                                    downloads = downloads,
                                    jobs = jobs,
                                    isDownloadQueuePaused = isDownloadQueuePaused,
                                    isWaitingForWifi = isWaitingForWifi,
                                    isPrivateBrowsing = settings.privateBrowsingEnabled,
                                    localHistory = localHistory,
                                    googleHistory = googleSync.syncedHistory,
                                    localPlaylists = localPlaylists,
                                    googlePlaylists = googleSync.syncedPlaylists,
                                    isGoogleSignedIn = settings.isGoogleSignedIn,
                                    isSyncingGoogle = googleSync.isSyncing,
                                    bottomPadding = bottomPad,
                                    onContentModeChange = { vm.setContentMode(it) },
                                    onTogglePrivateBrowsing = { togglePrivateBrowsingWithFeedback() },
                                    onPlayDownloaded = { dl, mode ->
                                        vm.playerController.playItem(
                                            item = dl.toMediaItem(),
                                            preferredMode = mode,
                                            queue = downloads.map { it.toMediaItem() },
                                            startIndex = downloads.indexOfFirst { it.mediaId == dl.mediaId }.coerceAtLeast(0)
                                        )
                                        expandPlayer()
                                    },
                                    onDownloadMissingVersion = { dl, missingMode ->
                                        triggerDownloadRequest(dl.toMediaItem(), modeOverride = missingMode)
                                    },
                                    onDeleteDownloaded = { media, mode ->
                                        val plan = vm.deleteDownloadedMedia(media, mode)
                                        if (!plan.isNoOp) {
                                            val msg = when {
                                                plan.removeDatabaseRow -> strings.deletedDownloadToast
                                                plan.deleteVideoFile -> strings.deletedVideoOnlyToast
                                                plan.deleteAudioFile -> strings.deletedAudioOnlyToast
                                                else -> strings.deletedDownloadToast
                                            }
                                            showFeedback(msg)
                                        }
                                    },
                                    onCancelJob = { vm.downloadManager.cancelJob(it) },
                                    onRetryJob = { vm.downloadManager.retryJob(it) },
                                    onClearCompletedJobs = { vm.downloadManager.clearCompleted() },
                                    onTogglePauseDownloads = { vm.downloadManager.toggleQueuePaused() },
                                    onPlayHistoryItem = { item, list ->
                                        vm.openOrPlayItem(item, queue = list)
                                    },
                                    onDownloadItem = { triggerDownloadRequest(it) },
                                    onAddToPlaylist = { openPlaylistPickerForMediaItem(it) },
                                    onClearLocalHistory = {
                                        vm.clearLocalWatchHistory()
                                    },
                                    onRefreshGoogleSync = { vm.refreshGoogleSync() },
                                    onCreateLocalPlaylist = { name ->
                                        scope.launch {
                                            vm.database.createPlaylist(name)
                                            showFeedback(strings.playlistCreatedToast(name))
                                        }
                                    },
                                    onCreateRemotePlaylist = { name, mode ->
                                        scope.launch {
                                            val created = vm.createStandaloneRemotePlaylist(name, mode)
                                            showFeedback(
                                                if (created != null) strings.playlistCreatedToast(created.title)
                                                else strings.playlistCreateFailedToast
                                            )
                                        }
                                    },
                                    onOpenLocalPlaylist = { vm.openLocalPlaylist(it) },
                                    onOpenGooglePlaylist = { pl ->
                                        vm.openPlaylistOrMix(
                                            playlistId = pl.id,
                                            seedVideoId = null,
                                            mode = contentMode
                                        )
                                    },
                                    onOpenActions = { pendingActionItem = it },
                                    onSwipeToQueue = { handleEnqueue(it, playNext = true) }
                                )
                            }
                            else -> {
                                SettingsScreen(
                                    settings = settings,
                                    engineState = engineState,
                                    updateState = updateState,
                                    discordState = discordState,
                                    vmtubeSyncState = vmtubeSyncState,
                                    bottomPadding = bottomPad,
                                    onVMTubeSignIn = { email, password ->
                                        scope.launch {
                                            val res = vm.vmTubeAccountManager.signIn(email, password)
                                            if (res.isSuccess) {
                                                showFeedback(strings.vmtubeAccountSyncSuccessToast)
                                            }
                                        }
                                    },
                                    onVMTubeSignUp = { email, password ->
                                        scope.launch {
                                            val res = vm.vmTubeAccountManager.signUp(email, password)
                                            res.onSuccess { outcome ->
                                                if (outcome == com.vmtube.app.data.network.VMTubeAccountManager.SignUpOutcome.EmailConfirmationRequired) {
                                                    showFeedback(strings.vmtubeAccountEmailConfirmSent)
                                                } else {
                                                    showFeedback(strings.vmtubeAccountSyncSuccessToast)
                                                }
                                            }
                                        }
                                    },
                                    onVMTubeSignOut = {
                                        scope.launch { vm.vmTubeAccountManager.signOut() }
                                    },
                                    onVMTubeSyncNow = {
                                        scope.launch {
                                            val ok = vm.vmTubeAccountManager.syncNow(reason = "manual", includePlaybackHandoff = true)
                                            if (ok) showFeedback(strings.vmtubeAccountSyncSuccessToast)
                                        }
                                    },
                                    onVMTubeSessionSyncEnabledChange = { enabled ->
                                        vm.vmTubeAccountManager.setSyncPlaybackSessionEnabled(enabled)
                                    },
                                    onVMTubeAdoptCloudSession = {
                                        scope.launch {
                                            vm.vmTubeAccountManager.adoptPendingRemotePlaybackSessionNow()
                                        }
                                    },
                                    onVMTubeOpenTvApproveDialog = {
                                        tvApproveError = null
                                        pendingTvApproveInitialCode = ""
                                    },
                                    onOpenTvAccountTransferDialog = {
                                        pendingTvPairDeepLink = null
                                        tvTransferError = null
                                        showTvAccountTransferDialog = true
                                    },
                                    onSignInGoogle = { showGoogleLogin = true },
                                    onSignOutGoogle = { vm.signOutGoogle() },
                                    onSyncGoogleNow = { vm.refreshGoogleSync() },
                                    onHistorySyncModeChange = { mode -> vm.chooseHistorySyncMode(mode) },
                                    onRecommendationModeChange = { mode -> vm.setRecommendationMode(mode) },
                                    onAutoplayChange = { enabled -> vm.playerController.setAutoplayEnabled(enabled) },
                                    onPrivateBrowsingChange = { enabled -> vm.setPrivateBrowsing(enabled) },
                                    onConnectDiscord = { vm.discordRpcManager.startOAuthLogin(context) },
                                    onDisconnectDiscord = { vm.discordRpcManager.disconnect() },
                                    onDiscordRpcEnabledChange = { enabled ->
                                        scope.launch { vm.settingsRepo.setDiscordRpcEnabled(enabled) }
                                    },
                                    onDiscordRpcInPrivateModeChange = { enabled ->
                                        scope.launch { vm.settingsRepo.setDiscordRpcInPrivateMode(enabled) }
                                    },
                                    onPickDownloadFolder = { folderPickerLauncher.launch(null) },
                                    onResetDownloadFolder = { vm.resetDownloadFolder() },
                                    onAskLocationChange = { ask ->
                                        scope.launch { vm.settingsRepo.setAskDownloadLocation(ask) }
                                    },
                                    onAskFormatQualityChange = { ask ->
                                        scope.launch { vm.settingsRepo.setAskFormatQuality(ask) }
                                    },
                                    onAllowMobileDataDownloadsChange = { allow ->
                                        scope.launch { vm.settingsRepo.setAllowMobileDataDownloads(allow) }
                                    },
                                    onProtectedAudioDownloadsChange = { enabled ->
                                        scope.launch { vm.settingsRepo.setProtectedAudioDownloads(enabled) }
                                    },
                                    onProtectedVideoDownloadsChange = { enabled ->
                                        scope.launch { vm.settingsRepo.setProtectedVideoDownloads(enabled) }
                                    },
                                    onUpdateDefaultFormats = { mode, vCont, vQ, aFmt, aBr, eMeta, eThumb, eSubs ->
                                        scope.launch {
                                            vm.settingsRepo.saveDefaultFormats(
                                                mode, vCont, vQ, aFmt, aBr, eMeta, eThumb, eSubs, settings.defaultDownloadLyrics
                                            )
                                        }
                                    },
                                    onDefaultDownloadLyricsChange = { v ->
                                        scope.launch { vm.settingsRepo.setDefaultDownloadLyrics(v) }
                                    },
                                    onLanguageChange = { lang ->
                                        scope.launch { vm.settingsRepo.setLanguage(lang) }
                                    },
                                    onThemeChange = { theme ->
                                        scope.launch { vm.settingsRepo.setTheme(theme) }
                                    },
                                    onColorThemeChange = { theme ->
                                        scope.launch { vm.settingsRepo.setColorTheme(theme) }
                                    },
                                    onAdaptiveThemeChange = { enabled ->
                                        scope.launch { vm.settingsRepo.setAdaptiveThemeEnabled(enabled) }
                                    },
                                    onAnimatedPlayerBackgroundChange = { enabled ->
                                        scope.launch { vm.settingsRepo.setAnimatedPlayerBackground(enabled) }
                                    },
                                    onDynamicColorChange = { enabled ->
                                        scope.launch { vm.settingsRepo.setDynamicColor(enabled) }
                                    },
                                    onMaxConcurrentDownloadsChange = { count ->
                                        scope.launch { vm.settingsRepo.setMaxConcurrentDownloads(count) }
                                    },
                                    onConcurrentFragmentsChange = { count ->
                                        scope.launch { vm.settingsRepo.setConcurrentFragments(count) }
                                    },
                                    onPreviewVideoQualityChange = { q ->
                                        scope.launch { vm.settingsRepo.setPreviewVideoQuality(q) }
                                    },
                                    onPreviewAudioQualityChange = { q ->
                                        scope.launch { vm.settingsRepo.setPreviewAudioQuality(q) }
                                    },
                                    onPreloadNextSecondsChange = { sec ->
                                        scope.launch { vm.settingsRepo.setPreloadNextSeconds(sec) }
                                    },
                                    onCrossfadeSecondsChange = { sec ->
                                        scope.launch { vm.settingsRepo.setCrossfadeSeconds(sec) }
                                    },
                                    onSponsorBlockEnabledChange = { en ->
                                        scope.launch { vm.settingsRepo.setSponsorBlockEnabled(en) }
                                    },
                                    onSponsorBlockSkipModeChange = { mode ->
                                        scope.launch { vm.settingsRepo.setSponsorBlockSkipMode(mode) }
                                    },
                                    onSponsorBlockAccurateCutChange = { acc ->
                                        scope.launch { vm.settingsRepo.setSponsorBlockAccurateCut(acc) }
                                    },
                                    onToggleSponsorCategory = { cat ->
                                        scope.launch { vm.settingsRepo.toggleSponsorBlockCategory(cat) }
                                    },
                                    onMusixmatchApiKeyChange = { key ->
                                        scope.launch {
                                            vm.settingsRepo.setMusixmatchApiKey(key)
                                            if (!key.isNullOrBlank()) {
                                                snackbarHostState.showSnackbar(strings.musixmatchApiKeySaved)
                                            }
                                        }
                                    },
                                    onAutoCheckUpdatesChange = { enabled ->
                                        scope.launch { vm.settingsRepo.setAutoCheckUpdates(enabled) }
                                    },
                                    onUpdateSourceUrlChange = { url ->
                                        scope.launch {
                                            vm.settingsRepo.setUpdateSourceUrl(url)
                                            snackbarHostState.showSnackbar(strings.updateSourceSavedToast)
                                        }
                                    },
                                    onCheckUpdatesNow = { sourceUrl ->
                                        vm.appUpdateManager.checkForUpdates(manual = true, sourceOverride = sourceUrl)
                                    },
                                    onOpenUpdateDialog = {
                                        vm.appUpdateManager.openUpdateDialogIfAvailable()
                                    },
                                    onUpdateYtDlp = {
                                        scope.launch {
                                            runCatching { vm.ytDlpEngine.updateYtDlp() }
                                                .onSuccess { status ->
                                                    Toast.makeText(
                                                        context,
                                                        "yt-dlp: $status",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                                .onFailure { err ->
                                                    Toast.makeText(
                                                        context,
                                                        err.message ?: "Update failed",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                        }
                                    },
                                    onOpenLogs = { showLogs = true },
                                    onOpenDefaultLinksSettings = {
                                        val pkgUri = Uri.parse("package:${context.packageName}")
                                        val defaultLinksIntent = Intent(
                                            Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                                            pkgUri
                                        )
                                        val opened = runCatching {
                                            context.startActivity(defaultLinksIntent)
                                        }.isSuccess
                                        if (!opened) {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                                                )
                                            }
                                        }
                                    },
                                    isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                                    onOpenBatteryOptimizationSettings = {
                                        val pkgUri = Uri.parse("package:${context.packageName}")
                                        val opened = if (!isIgnoringBatteryOptimizations) {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)
                                                )
                                            }.isSuccess
                                        } else {
                                            false
                                        }
                                        if (!opened) {
                                            val fallback = runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                                )
                                            }.isSuccess
                                            if (!fallback) {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                )
                                    }
                                }
                            }
                        }

                        if (playlistState.isOpen && playerState.hasActiveSession) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(bottom = 8.dp),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                MiniPlayerBar(
                                    state = playerState,
                                    onExpand = { expandPlayer() },
                                    onTogglePlayPause = { vm.playerController.togglePlayPause() },
                                    onNext = { vm.playerController.skipNext() },
                                    onPrevious = { vm.playerController.skipPrevious() },
                                    onClose = { vm.playerController.stopAndClear() },
                                    onVerticalDragDelta = { handlePlayerVerticalDragDelta(it) },
                                    onVerticalDragEnd = { handlePlayerVerticalDragEnd(it, startedExpanded = false) },
                                    modifier = Modifier.graphicsLayer {
                                        alpha = (1f - expandP * 1.8f).coerceIn(0f, 1f)
                                        translationY = -(expandP * 28f)
                                    }
                                )
                            }
                        }
                    }
                }

                // Expandable Full-Screen Player Overlay (Deezer-style interactive morph)
                if (playerState.hasActiveSession && (expandP > 0.001f || playerTargetExpanded)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = expandP * 0.55f))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationY = (1f - expandP) * sheetTravelPx
                                val s = 0.94f + (expandP * 0.06f)
                                scaleX = s
                                scaleY = s
                                alpha = (expandP * 4f).coerceIn(0f, 1f)
                                val topCorner = ((1f - expandP) * 24f).dp
                                shape = RoundedCornerShape(topStart = topCorner, topEnd = topCorner)
                                clip = expandP < 0.995f
                            }
                    ) {
                        FullPlayerSheet(
                            state = playerState,
                            exoPlayer = activeExoPlayer,
                            isExternalModalOpen = pendingPlaylistPickerTarget != null ||
                                pendingDownloadSheet != null ||
                                pendingActionItem != null,
                            onCollapse = { collapsePlayer() },
                            onVerticalDragDelta = { handlePlayerVerticalDragDelta(it) },
                            onVerticalDragEnd = { handlePlayerVerticalDragEnd(it, startedExpanded = true) },
                            onSwitchMode = { vm.playerController.switchPlaybackMode(it) },
                            onTogglePlayPause = { vm.playerController.togglePlayPause() },
                            onSeekTo = { vm.playerController.seekTo(it) },
                            onSkipNext = { vm.playerController.skipNext() },
                            onSkipPrevious = { vm.playerController.skipPrevious() },
                            onToggleShuffle = { vm.playerController.toggleShuffle() },
                            onCycleRepeat = { vm.playerController.cycleRepeatMode() },
                            onSelectVideoQuality = { vm.playerController.selectVideoQuality(it) },
                            onSelectAudioTrack = { vm.playerController.selectAudioTrack(it) },
                            onSetSpeed = { vm.playerController.setPlaybackSpeed(it) },
                            onPlayQueueIndex = { idx -> vm.playerController.playQueueIndex(idx) },
                            onToggleQueueLock = { vm.playerController.toggleQueueLock() },
                            onToggleAutoplay = { vm.playerController.toggleAutoplay() },
                            onMoveQueueItem = { from, to -> vm.playerController.moveQueueItem(from, to) },
                            onRemoveQueueItem = { idx -> vm.playerController.removeQueueItem(idx) },
                            onUndoSponsorSkip = { vm.playerController.undoLastSponsorSkip() },
                            onConfirmSponsorSkip = { vm.playerController.confirmActiveSponsorSkip() },
                            onDismissSponsorPrompt = { vm.playerController.dismissActiveSponsorPrompt() },
                            onDownloadClick = { triggerDownloadRequest(it) },
                            onAddToPlaylistClick = { openPlaylistPickerForMediaItem(it) },
                            onPlaySuggestion = { target ->
                                vm.playerController.playItem(target, preferredMode = playerState.playbackMode)
                            },
                            onPlayNext = { handleEnqueue(it, playNext = true) },
                            onAddToQueue = { handleEnqueue(it, playNext = false) },
                            onMoreActions = { pendingActionItem = it },
                            onRefreshSuggestions = { vm.playerController.refreshSuggestions() },
                            onLoadMoreSuggestions = { vm.playerController.loadMoreSuggestions() },
                            onToggleRomaji = { vm.playerController.toggleRomaji() },
                            onSaveLyricsOffline = { vm.playerController.saveCurrentLyricsOffline() },
                            onDeleteLyricsOffline = { vm.playerController.deleteCurrentLyricsOffline() },
                            onRetryLyrics = { vm.playerController.retryLyrics() },
                            onLoadLyricsCandidates = { vm.playerController.loadLyricsCandidates(it) },
                            onSelectLyricsCandidate = { vm.playerController.selectLyricsCandidate(it) },
                            onRateVideo = { rating ->
                                vm.playerController.setLikeRating(rating) { ok, applied, needsSignIn ->
                                    val msg = when {
                                        needsSignIn -> strings.signInToRateToast
                                        !ok -> strings.playlistAddFailedToast
                                        applied == LikeRating.LIKE -> strings.likedAddedToast
                                        applied == LikeRating.DISLIKE -> strings.dislikedToast
                                        else -> strings.likedRemovedToast
                                    }
                                    showFeedback(msg)
                                }
                            },
                            onSelectSubtitle = { vm.playerController.selectSubtitleTrack(it) },
                            onEnterPip = onEnterPip,
                            onAcceptResumePrompt = { vm.playerController.acceptResumePrompt() },
                            onDismissResumePrompt = { vm.playerController.dismissResumePrompt() },
                            onCopyLink = { handleCopyLink(it) },
                            onShareExternal = { target, url -> handleShareUrl(target.title, url) },
                            onLoadCounterpartCandidates = { mode, query ->
                                vm.playerController.loadCounterpartCandidates(mode, query)
                            },
                            onSelectManualCounterpart = { mode, candidate ->
                                vm.playerController.selectManualCounterpart(mode, candidate)
                                showFeedback(
                                    if (mode == PlaybackMode.VIDEO) strings.counterpartVideoUpdatedToast
                                    else strings.counterpartAudioUpdatedToast
                                )
                            },
                            onResetManualCounterpart = { mode ->
                                vm.playerController.resetManualCounterpart(mode)
                                showFeedback(strings.counterpartResetToast)
                            },
                            castConnectedDeviceName = castState.connectedDevice?.name,
                            castShowLyricsOnTv = castState.showLyricsOnTv,
                            animatedPlayerBackgroundEnabled = settings.animatedPlayerBackground,
                            artworkMeshPalette = artworkMeshPalette,
                            onOpenCastSheet = {
                                vm.castManager.startDiscovery()
                                showCastSheet = true
                            },
                            onToggleCastShowLyricsOnTv = {
                                vm.playerController.setCastShowLyricsOnTv(it)
                            }
                        )
                    }
                }

                pendingActionItem?.let { actionTarget ->
                    MediaActionSheet(
                        item = actionTarget,
                        isGoogleSignedIn = settings.isGoogleSignedIn,
                        onDismiss = { pendingActionItem = null },
                        onPlay = { target, mode ->
                            if (UrlParser.isPlaylistMediaItem(target)) {
                                scope.launch {
                                    val tracks = vm.resolvePlaylistTracks(target)
                                    tracks.firstOrNull()?.let { first ->
                                        vm.playerController.playItem(first, queue = tracks, startIndex = 0)
                                        expandPlayer()
                                    }
                                }
                            } else {
                                vm.playerController.playItem(target, preferredMode = mode)
                            }
                        },
                        onPlayNext = { handleEnqueue(it, playNext = true) },
                        onAddToQueue = { handleEnqueue(it, playNext = false) },
                        onDownload = { target ->
                            if (UrlParser.isPlaylistMediaItem(target)) {
                                scope.launch {
                                    val tracks = vm.resolvePlaylistTracks(target)
                                    val lead = tracks.firstOrNull() ?: return@launch
                                    triggerDownloadRequest(lead, batchItems = tracks)
                                }
                            } else {
                                triggerDownloadRequest(target)
                            }
                        },
                        onAddToPlaylist = { openPlaylistPickerForMediaItem(it) },
                        onQuickLike = { target ->
                            scope.launch {
                                val ok = vm.quickLikeItem(target)
                                showFeedback(
                                    if (ok) strings.likedAddedToast else strings.playlistAddFailedToast
                                )
                            }
                        },
                        onShare = { handleShareItem(it) }
                    )
                }

                if (showGoogleLogin) {
                    GoogleLoginScreen(
                        onCookiesCaptured = { cookies ->
                            showGoogleLogin = false
                            vm.handleGoogleCookiesCaptured(cookies)
                        },
                        onBack = { showGoogleLogin = false }
                    )
                }

                if (settings.isGoogleSignedIn &&
                    !settings.hasChosenHistorySyncMode &&
                    !settings.privateBrowsingEnabled &&
                    playerState.currentItem != null &&
                    playerState.hasUserStartedPlayback
                ) {
                    HistorySyncChoiceDialog(
                        onSelectMode = { chosen ->
                            vm.chooseHistorySyncMode(chosen)
                        }
                    )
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

                if (showLogs) {
                    LogsScreen(
                        logger = vm.logger,
                        onBack = { showLogs = false }
                    )
                }

                pendingDownloadSheet?.let { req ->
                    DownloadSheet(
                        item = req.item,
                        batchItems = req.batchItems,
                        settings = settings,
                        initialModeOverride = req.initialModeOverride,
                        locationOnlyMode = req.locationOnlyMode,
                        onResolveInfo = { vm.resolveMediaInfoForSheet(it) },
                        onPickFolder = { folderPickerLauncher.launch(null) },
                        onConfirm = { config, dontAskLoc, dontAskFmt ->
                            val batch = req.batchItems
                            pendingDownloadSheet = null
                            scope.launch {
                                val res = vm.executeDownload(config, batch, dontAskLoc, dontAskFmt)
                                showFeedback(formatDownloadResultToast(res, isBatch = !batch.isNullOrEmpty()))
                            }
                        },
                        onDismiss = { pendingDownloadSheet = null }
                    )
                }

                pendingPlaylistPickerTarget?.let { pickerTarget ->
                    val communityPl = pickerTarget.communityPlaylist
                    val singleTarget = pickerTarget.singleItem
                    val canSaveDirect = communityPl != null &&
                        !communityPl.isLocal &&
                        !communityPl.isMix &&
                        !communityPl.id.removePrefix("VL").startsWith("RD")

                    suspend fun resolveTargetTracks(pl: PlaylistDetails): List<MediaItem> {
                        if (pl.items.isNotEmpty()) return pl.items
                        return vm.resolvePlaylistTracks(
                            MediaItem(
                                id = pl.id,
                                title = pl.title,
                                author = pl.author,
                                thumbnailUrl = pl.thumbnailUrl,
                                contentMode = contentMode,
                                isPlaylist = true,
                                playlistId = pl.id
                            )
                        )
                    }

                    PlaylistPickerDialog(
                        localPlaylists = localPlaylists,
                        youtubePlaylists = remotePickerPlaylists.youtubePlaylists,
                        ytMusicPlaylists = remotePickerPlaylists.ytMusicPlaylists,
                        isGoogleSignedIn = settings.isGoogleSignedIn,
                        isLoadingRemote = remotePickerPlaylists.isLoading,
                        initialTab = when {
                            !settings.isGoogleSignedIn -> 0
                            contentMode == ContentMode.YOUTUBE_MUSIC -> 2
                            else -> 0
                        },
                        targetIsPlaylist = communityPl != null,
                        communityPlaylistTitle = communityPl?.title,
                        canSaveDirectlyToGoogleLibrary = canSaveDirect,
                        onSaveCommunityToGoogleLibrary = if (canSaveDirect && communityPl != null) {
                            { targetMode ->
                                scope.launch {
                                    val ok = vm.saveCommunityPlaylistToGoogleLibrary(communityPl.id, targetMode)
                                    showFeedback(
                                        if (ok) strings.playlistSavedToLibraryToast else strings.playlistAddFailedToast
                                    )
                                }
                            }
                        } else null,
                        onRefreshRemote = { mode -> vm.refreshWritableRemotePlaylists(mode) },
                        onSelectLocalPlaylist = { pl ->
                            scope.launch {
                                if (communityPl != null) {
                                    val tracks = resolveTargetTracks(communityPl)
                                    val added = vm.importTracksToLocalPlaylist(pl.id, tracks)
                                    showFeedback(
                                        if (added > 0) strings.playlistImportedTracksToast(added, pl.title)
                                        else strings.playlistAddFailedToast
                                    )
                                } else if (singleTarget != null) {
                                    vm.database.addTrackToPlaylist(pl.id, singleTarget)
                                    showFeedback(strings.addedToPlaylistMsg(pl.title))
                                }
                            }
                        },
                        onCreateLocalAndAdd = { name ->
                            scope.launch {
                                if (communityPl != null) {
                                    val tracks = resolveTargetTracks(communityPl)
                                    val created = vm.database.createPlaylist(name)
                                    val added = vm.importTracksToLocalPlaylist(created.id, tracks)
                                    showFeedback(strings.playlistImportedTracksToast(added, created.title))
                                } else if (singleTarget != null) {
                                    val created = vm.database.createPlaylist(name)
                                    vm.database.addTrackToPlaylist(created.id, singleTarget)
                                    showFeedback(strings.addedToPlaylistMsg(created.title))
                                }
                            }
                        },
                        onSelectRemotePlaylist = { pl, mode ->
                            scope.launch {
                                if (communityPl != null) {
                                    val tracks = resolveTargetTracks(communityPl)
                                    val added = vm.addTracksToRemotePlaylist(tracks, pl, mode)
                                    showFeedback(
                                        if (added > 0) strings.playlistImportedTracksToast(added, pl.title)
                                        else strings.playlistAddFailedToast
                                    )
                                } else if (singleTarget != null) {
                                    val ok = vm.addItemToRemotePlaylist(singleTarget, pl, mode)
                                    showFeedback(
                                        if (ok) strings.addedToPlaylistMsg(pl.title) else strings.playlistAddFailedToast
                                    )
                                }
                            }
                        },
                        onCreateRemoteAndAdd = { name, mode ->
                            scope.launch {
                                if (communityPl != null) {
                                    val tracks = resolveTargetTracks(communityPl)
                                    val created = vm.createRemotePlaylistWithTracks(tracks, name, mode)
                                    showFeedback(
                                        if (created != null) strings.playlistImportedTracksToast(tracks.size, created.title)
                                        else strings.playlistCreateFailedToast
                                    )
                                } else if (singleTarget != null) {
                                    val created = vm.createRemotePlaylistAndAdd(singleTarget, name, mode)
                                    showFeedback(
                                        if (created != null) strings.addedToPlaylistMsg(created.title)
                                        else strings.playlistAddFailedToast
                                    )
                                }
                            }
                        },
                        onSignInGoogle = { showGoogleLogin = true },
                        onDismiss = { pendingPlaylistPickerTarget = null }
                    )
                }

                if (showCastSheet) {
                    CastDeviceSheet(
                        castState = castState,
                        onDismiss = {
                            vm.castManager.stopDiscovery()
                            showCastSheet = false
                        },
                        onRescan = { vm.castManager.startDiscovery() },
                        onConnectDevice = { device ->
                            vm.castManager.clearError()
                            vm.castManager.connect(device)
                        },
                        onConnectManualIp = { hostInput ->
                            vm.castManager.clearError()
                            vm.castManager.connectManual(hostInput)
                        },
                        onDisconnect = { vm.castManager.disconnect(sendStop = true) },
                        onVolumeChange = { vol -> vm.castManager.setTvVolume(vol) },
                        onToggleShowLyricsOnTv = { enabled ->
                            vm.playerController.setCastShowLyricsOnTv(enabled)
                        }
                    )
                }

                pendingTvApproveInitialCode?.let { initialCode ->
                    com.vmtube.app.ui.screens.TvDeviceApproveDialog(
                        initialCode = initialCode,
                        isSignedIn = vmtubeSyncState.isConnected,
                        isSubmitting = isSubmittingTvApprove,
                        errorMessage = tvApproveError,
                        onConfirmCode = { code ->
                            isSubmittingTvApprove = true
                            tvApproveError = null
                            scope.launch {
                                val res = vm.vmTubeAccountManager.approveTvDeviceCode(code)
                                isSubmittingTvApprove = false
                                res.onSuccess { deviceName ->
                                    pendingTvApproveInitialCode = null
                                    showFeedback(strings.vmtubeTvApproveSuccessToast(deviceName))
                                }.onFailure { err ->
                                    tvApproveError = err.message ?: "Error"
                                }
                            }
                        },
                        onGoToAccountsSettings = {
                            pendingTvApproveInitialCode = null
                            activeTab = 3
                        },
                        onDismiss = {
                            if (!isSubmittingTvApprove) {
                                pendingTvApproveInitialCode = null
                            }
                        }
                    )
                }

                if (showTvAccountTransferDialog) {
                    val discoveredTvHosts = remember(castState.discoveredDevices) {
                        castState.discoveredDevices
                            .sortedByDescending { it.name.startsWith("VMTube TV", ignoreCase = true) }
                            .map { it.name to it.host }
                            .distinctBy { it.second }
                    }
                    TvAccountTransferDialog(
                        initialDeepLink = pendingTvPairDeepLink,
                        discoveredTvHosts = discoveredTvHosts,
                        settings = settings,
                        discordState = discordState,
                        isSubmitting = isSubmittingTvTransfer,
                        errorMessage = tvTransferError,
                        onConfirm = { host, port, tokenOrPin, includeGoogle, includeDiscord ->
                            isSubmittingTvTransfer = true
                            tvTransferError = null
                            scope.launch {
                                val googlePayload = if (includeGoogle) {
                                    settings.googleCookieHeader?.takeIf { it.isNotBlank() }?.let { cookie ->
                                        TvGoogleSessionPayload(
                                            cookieHeader = cookie,
                                            accountName = settings.googleAccountName ?: "Google",
                                            accountEmail = settings.googleAccountEmail.orEmpty(),
                                            avatarUrl = settings.googleAccountAvatarUrl.orEmpty()
                                        )
                                    }
                                } else null

                                val discordPayload = if (includeDiscord) {
                                    vm.settingsRepo.getDiscordTokens()?.let { tokens ->
                                        TvDiscordSessionPayload(
                                            accessToken = tokens.accessToken,
                                            refreshToken = tokens.refreshToken,
                                            expiresAtMs = tokens.expiresAtMs,
                                            username = discordState.username ?: settings.discordUsername.orEmpty(),
                                            displayName = discordState.displayName
                                                ?: settings.discordDisplayName
                                                ?: "Discord",
                                            avatarUrl = discordState.avatarUrl ?: settings.discordAvatarUrl
                                        )
                                    }
                                } else null

                                if (googlePayload == null && discordPayload == null) {
                                    isSubmittingTvTransfer = false
                                    tvTransferError = strings.mobileTvTransferNothingSelectedError
                                    return@launch
                                }

                                val res = TvAccountPairingClient.sendCredentials(
                                    host = host,
                                    port = port,
                                    tokenOrPin = tokenOrPin,
                                    google = googlePayload,
                                    discord = discordPayload
                                )
                                isSubmittingTvTransfer = false
                                res.onSuccess {
                                    showTvAccountTransferDialog = false
                                    pendingTvPairDeepLink = null
                                    showFeedback(strings.mobileTvTransferSuccessToast)
                                }.onFailure { err ->
                                    tvTransferError = err.message ?: "Error"
                                }
                            }
                        },
                        onDismiss = {
                            if (!isSubmittingTvTransfer) {
                                showTvAccountTransferDialog = false
                                pendingTvPairDeepLink = null
                            }
                        }
                    )
                }
            }
        }
    }
}
