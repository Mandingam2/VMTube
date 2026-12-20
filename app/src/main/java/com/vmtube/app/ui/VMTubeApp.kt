package com.vmtube.app.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vmtube.app.VMTubeApplication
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
import com.vmtube.app.core.model.LikeRating
import com.vmtube.app.core.model.LocalPlaylist
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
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
import com.vmtube.app.ui.theme.ArtworkThemeExtractor
import com.vmtube.app.ui.theme.ColorThemePalette
import com.vmtube.app.ui.theme.VMTubeTheme
import com.vmtube.app.ui.theme.paletteFor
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
    val errorMessage: String? = null
)

data class SearchUiState(
    val query: String = "",
    val musicSearchFilter: MusicSearchFilter = MusicSearchFilter.ALL,
    val results: List<MediaItem> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val hasSearched: Boolean = false
)

data class PlaylistUiState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val details: PlaylistDetails? = null,
    val errorMessage: String? = null
)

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
    private val homeLoadGeneration = AtomicLong(0L)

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
        loadHomeFeed(force = false, userInitiated = false)
        if (_searchState.value.hasSearched && _searchState.value.query.isNotBlank()) {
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

    fun loadHomeFeed(force: Boolean = false, userInitiated: Boolean = false) {
        homeLoadJob?.cancel()
        val token = homeLoadGeneration.incrementAndGet()
        val mode = _contentMode.value

        fun publishShelves(
            shelves: List<FeedShelf>,
            isOffline: Boolean,
            stillRefreshing: Boolean
        ) {
            if (token != homeLoadGeneration.get()) return
            _homeState.value = HomeUiState(
                shelves = shelves,
                isLoading = false,
                isManualRefreshing = stillRefreshing,
                isOfflineFallback = isOffline,
                errorMessage = null
            )
        }

        homeLoadJob = viewModelScope.launch {
            val curSettings = settingsRepo.current()
            val strs = stringsForLanguage(curSettings.language)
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
                val guest = runCatching {
                    app.innertubeClient.fetchHomeFeed(
                        mode = mode,
                        language = curSettings.language,
                        cookieHeader = null
                    )
                }.getOrDefault(emptyList())
                if (token != homeLoadGeneration.get()) return@launch
                if (guest.isNotEmpty()) {
                    publishShelves(guest, isOffline = false, stillRefreshing = false)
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
                            errorMessage = "No content found"
                        )
                    }
                }
                return@launch
            }

            val cached = app.homeFeedCache.getMemory(mode, recoMode, isSignedIn)
                ?: app.homeFeedCache.getOrReadDisk(mode, recoMode, isSignedIn)

            if (cached != null && cached.shelves.isNotEmpty()) {
                publishShelves(cached.shelves, isOffline = false, stillRefreshing = userInitiated)
                if (!force && !userInitiated && app.homeFeedCache.isFresh(cached)) {
                    return@launch
                }
            } else {
                _homeState.update {
                    it.copy(
                        shelves = emptyList(),
                        isLoading = true,
                        isManualRefreshing = userInitiated,
                        errorMessage = null
                    )
                }
            }

            try {
                when (recoMode) {
                    RecommendationMode.ONLINE_GOOGLE -> {
                        val online = runCatching {
                            app.innertubeClient.fetchHomeFeed(
                                mode = mode,
                                language = curSettings.language,
                                cookieHeader = effectiveCookie
                            )
                        }.getOrDefault(emptyList())
                        if (token != homeLoadGeneration.get()) return@launch
                        if (online.isNotEmpty()) {
                            app.homeFeedCache.put(mode, recoMode, isSignedIn, online)
                            publishShelves(online, isOffline = false, stillRefreshing = false)
                        } else if (cached != null && cached.shelves.isNotEmpty()) {
                            publishShelves(cached.shelves, isOffline = false, stillRefreshing = false)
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
                            app.homeFeedCache.put(mode, recoMode, isSignedIn, localReco)
                            publishShelves(localReco, isOffline = false, stillRefreshing = false)
                        } else {
                            val offline = buildOfflineHomeShelves(mode, strs)
                            if (offline.isNotEmpty()) {
                                publishShelves(offline, isOffline = true, stillRefreshing = false)
                            } else {
                                val guest = runCatching {
                                    app.innertubeClient.fetchHomeFeed(mode, curSettings.language, null)
                                }.getOrDefault(emptyList())
                                if (token != homeLoadGeneration.get()) return@launch
                                if (guest.isNotEmpty()) {
                                    app.homeFeedCache.put(mode, recoMode, isSignedIn, guest)
                                    publishShelves(guest, isOffline = false, stillRefreshing = false)
                                } else if (cached != null && cached.shelves.isNotEmpty()) {
                                    publishShelves(cached.shelves, isOffline = false, stillRefreshing = false)
                                } else {
                                    _homeState.value = HomeUiState(
                                        shelves = emptyList(),
                                        isLoading = false,
                                        isManualRefreshing = false,
                                        isOfflineFallback = false,
                                        errorMessage = "No content found"
                                    )
                                }
                            }
                        }
                    }
                    RecommendationMode.BOTH -> {
                        val onlineDeferred = async {
                            runCatching {
                                app.innertubeClient.fetchHomeFeed(
                                    mode = mode,
                                    language = curSettings.language,
                                    cookieHeader = effectiveCookie
                                )
                            }.getOrDefault(emptyList())
                        }
                        val localDeferred = async {
                            withTimeoutOrNull(4_500L) {
                                runCatching {
                                    buildLocalHistoryShelves(mode, curSettings.language, strs, maxSeeds = 1)
                                }.getOrDefault(emptyList())
                            }.orEmpty()
                        }

                        // Publish primary online feed immediately without waiting for local history seeds
                        val online = onlineDeferred.await()
                        if (token != homeLoadGeneration.get()) return@launch
                        if (online.isNotEmpty()) {
                            app.homeFeedCache.put(mode, recoMode, isSignedIn, online)
                            publishShelves(online, isOffline = false, stillRefreshing = false)

                            val local = localDeferred.await()
                            if (token != homeLoadGeneration.get()) return@launch
                            val onlineIds = online.flatMap { it.items }.map { it.id }.toHashSet()
                            val dedupedLocal = local.mapNotNull { shelf ->
                                val fresh = shelf.items.filterNot { it.id in onlineIds }
                                if (fresh.isNotEmpty()) shelf.copy(items = fresh) else null
                            }
                            if (dedupedLocal.isNotEmpty()) {
                                val combined = listOf(online.first()) + dedupedLocal.take(1) + online.drop(1)
                                app.homeFeedCache.put(mode, recoMode, isSignedIn, combined)
                                publishShelves(combined, isOffline = false, stillRefreshing = false)
                            }
                        } else {
                            val local = localDeferred.await()
                            if (token != homeLoadGeneration.get()) return@launch
                            if (local.isNotEmpty()) {
                                app.homeFeedCache.put(mode, recoMode, isSignedIn, local)
                                publishShelves(local, isOffline = false, stillRefreshing = false)
                            } else if (cached != null && cached.shelves.isNotEmpty()) {
                                publishShelves(cached.shelves, isOffline = false, stillRefreshing = false)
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
                    publishShelves(cached.shelves, isOffline = false, stillRefreshing = false)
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
                                errorMessage = err.message ?: "Network error"
                            )
                        }
                    }
                }
            }
        }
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
    }

    fun setMusicSearchFilter(filter: MusicSearchFilter) {
        if (_searchState.value.musicSearchFilter == filter) return
        _searchState.update { it.copy(musicSearchFilter = filter) }
        val q = _searchState.value.query.trim()
        if (_searchState.value.hasSearched && q.isNotBlank() && _contentMode.value == ContentMode.YOUTUBE_MUSIC) {
            submitSearchOrUrl(q)
        }
    }

    fun submitSearchOrUrl(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        when (val parsed = UrlParser.parse(trimmed, _contentMode.value)) {
            is ParsedInput.Video -> openParsedVideo(parsed)
            is ParsedInput.PlaylistOrMix -> openPlaylistOrMix(
                playlistId = parsed.playlistId,
                seedVideoId = parsed.seedVideoId,
                mode = parsed.contentMode,
                fallbackUrl = parsed.normalizedUrl
            )
            is ParsedInput.SearchQuery -> {
                val mode = _contentMode.value
                val musicFilter = _searchState.value.musicSearchFilter
                val curSettings = settings.value
                viewModelScope.launch {
                    _searchState.update { it.copy(isLoading = true, errorMessage = null, hasSearched = true) }
                    if (PrivacyPolicy.shouldSaveSearchHistory(curSettings.privateBrowsingEnabled)) {
                        settingsRepo.addRecentSearch(trimmed)
                    }
                    val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                        curSettings.googleCookieHeader,
                        curSettings.privateBrowsingEnabled
                    )
                    runCatching {
                        app.innertubeClient.search(
                            query = trimmed,
                            mode = mode,
                            language = curSettings.language,
                            cookieHeader = effectiveCookie,
                            musicFilter = musicFilter
                        )
                    }.onSuccess { items ->
                        _searchState.update {
                            it.copy(results = items, isLoading = false, errorMessage = null, hasSearched = true)
                        }
                    }.onFailure { err ->
                        logger.warn("Search", "Search failed for '$trimmed'", err)
                        _searchState.update {
                            it.copy(isLoading = false, errorMessage = err.message ?: "Search failed")
                        }
                    }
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
        val curSettings = settings.value
        viewModelScope.launch {
            _playlistState.value = PlaylistUiState(isOpen = true, isLoading = true)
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
                    val targetUrl = fallbackUrl ?: "https://www.youtube.com/playlist?list=$playlistId"
                    ytDlpEngine.extractPlaylistFlat(targetUrl, cookieFile)
                }
            }.onSuccess { details ->
                _playlistState.value = PlaylistUiState(
                    isOpen = true,
                    isLoading = false,
                    details = details,
                    errorMessage = if (details.items.isEmpty()) "Playlist vide ou inaccessible" else null
                )
            }.onFailure { err ->
                logger.warn("Playlist", "Failed to load playlist $playlistId", err)
                _playlistState.value = PlaylistUiState(
                    isOpen = true,
                    isLoading = false,
                    errorMessage = err.message ?: "Playlist error"
                )
            }
        }
    }

    fun openLocalPlaylist(playlist: LocalPlaylist) {
        viewModelScope.launch {
            _playlistState.value = PlaylistUiState(isOpen = true, isLoading = true)
            val tracks = database.getPlaylistTracks(playlist.id)
            _playlistState.value = PlaylistUiState(
                isOpen = true,
                isLoading = false,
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
        val plId = playlistItem.playlistId ?: playlistItem.id
        if (plId.startsWith("local_")) {
            return database.getPlaylistTracks(plId)
        }
        val curSettings = settingsRepo.current()
        val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
            curSettings.googleCookieHeader,
            curSettings.privateBrowsingEnabled
        )
        return runCatching {
            app.innertubeClient.fetchPlaylistOrMix(
                playlistId = plId,
                seedVideoId = null,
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
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VMTubeApp(
    incomingSharedText: String?,
    onSharedTextConsumed: () -> Unit,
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

    val downloadedMap = remember(downloads) { downloads.associateBy { it.mediaId } }
    val strings = stringsForLanguage(settings.language)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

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
    var pendingDownloadSheet by remember { mutableStateOf<PendingDownloadSheet?>(null) }
    var pendingPlaylistPickerTarget by remember { mutableStateOf<PlaylistPickerTarget?>(null) }
    var pendingActionItem by remember { mutableStateOf<MediaItem?>(null) }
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
        pendingPlaylistPickerTarget = if (target.isPlaylist) {
            PlaylistPickerTarget(
                communityPlaylist = PlaylistDetails(
                    id = target.playlistId ?: target.id,
                    title = target.title,
                    author = target.author,
                    thumbnailUrl = target.thumbnailUrl,
                    isMix = (target.playlistId ?: target.id).startsWith("RD"),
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
        if (!item.isPlaylist) {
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
                                errorMessage = playlistState.errorMessage,
                                downloadedMap = downloadedMap,
                                bottomPadding = if (playerState.hasActiveSession) 80.dp else 0.dp,
                                onBack = { vm.closePlaylistScreen() },
                                onPlayAll = { tracks, shuffle ->
                                    val list = if (shuffle) tracks.shuffled() else tracks
                                    list.firstOrNull()?.let { first ->
                                        vm.playerController.playItem(
                                            item = first,
                                            queue = list,
                                            startIndex = 0
                                        )
                                        expandPlayer()
                                    }
                                },
                                    onPlayTrack = { track, all ->
                                        vm.playerController.playItem(
                                            item = track,
                                            queue = all,
                                            startIndex = all.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                                        )
                                    },
                                    onBatchDownload = { selected ->
                                        val lead = selected.firstOrNull() ?: return@PlaylistScreen
                                        triggerDownloadRequest(lead, batchItems = selected)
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
                                        pendingPlaylistPickerTarget = PlaylistPickerTarget(communityPlaylist = pl)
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
                                    downloadedMap = downloadedMap,
                                    bottomPadding = bottomPad,
                                    onContentModeChange = { vm.setContentMode(it) },
                                    onTogglePrivateBrowsing = { togglePrivateBrowsingWithFeedback() },
                                    onRecommendationModeChange = { vm.setRecommendationMode(it) },
                                    onRefresh = { vm.loadHomeFeed(force = true, userInitiated = true) },
                                    onOpenSearch = { activeTab = 1 },
                                    onOpenGoogleSignIn = { showGoogleLogin = true },
                                    onPlayItem = { item, mode, queue ->
                                        vm.playerController.playItem(
                                            item = item,
                                            preferredMode = mode,
                                            queue = queue,
                                            startIndex = queue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                        )
                                    },
                                    onOpenPlaylist = { plItem ->
                                        vm.openPlaylistOrMix(
                                            playlistId = plItem.playlistId ?: plItem.id,
                                            seedVideoId = null,
                                            mode = plItem.contentMode
                                        )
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
                                    isLoading = searchState.isLoading,
                                    errorMessage = searchState.errorMessage,
                                    hasSearched = searchState.hasSearched,
                                    isPrivateBrowsing = settings.privateBrowsingEnabled,
                                    downloadedMap = downloadedMap,
                                    bottomPadding = bottomPad,
                                    onQueryChange = { vm.updateSearchQuery(it) },
                                    onContentModeChange = { vm.setContentMode(it) },
                                    onTogglePrivateBrowsing = { togglePrivateBrowsingWithFeedback() },
                                    onMusicSearchFilterChange = { vm.setMusicSearchFilter(it) },
                                    onSubmit = { vm.submitSearchOrUrl(it) },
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
                                        vm.playerController.playItem(
                                            item = item,
                                            preferredMode = mode,
                                            queue = queue,
                                            startIndex = queue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                        )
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
                                        vm.playerController.playItem(
                                            item = item,
                                            queue = list,
                                            startIndex = list.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                        )
                                    },
                                    onDownloadItem = { triggerDownloadRequest(it) },
                                    onAddToPlaylist = { openPlaylistPickerForMediaItem(it) },
                                    onClearLocalHistory = {
                                        scope.launch { vm.database.clearWatchHistory() }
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
                                    bottomPadding = bottomPad,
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
                            onDownloadClick = { triggerDownloadRequest(it) },
                            onAddToPlaylistClick = { openPlaylistPickerForMediaItem(it) },
                            onPlaySuggestion = { target ->
                                vm.playerController.playItem(target, preferredMode = playerState.playbackMode)
                            },
                            onPlayNext = { handleEnqueue(it, playNext = true) },
                            onAddToQueue = { handleEnqueue(it, playNext = false) },
                            onMoreActions = { pendingActionItem = it },
                            onRefreshSuggestions = { vm.playerController.refreshSuggestions() },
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
                            if (target.isPlaylist) {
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
                            if (target.isPlaylist) {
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
            }
        }
    }
}
