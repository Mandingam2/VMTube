@file:OptIn(UnstableApi::class)

package com.vmtube.app.player

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.AppSettings
import com.vmtube.app.core.model.AudioStreamOption
import com.vmtube.app.core.model.AudioTrackOption
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.HistorySyncMode
import com.vmtube.app.core.model.LikeRating
import com.vmtube.app.core.model.LyricsCandidate
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.QueueOrigin
import com.vmtube.app.core.model.RecommendationMode
import com.vmtube.app.core.model.ResolvedMediaInfo
import com.vmtube.app.core.model.SavedPlaybackSession
import com.vmtube.app.core.model.SponsorBlockCategory
import com.vmtube.app.core.model.SponsorBlockSegment
import com.vmtube.app.core.model.SubtitleCue
import com.vmtube.app.core.model.SubtitleTrackOption
import com.vmtube.app.core.model.SyncedLyrics
import com.vmtube.app.core.model.VideoQualityOption
import com.vmtube.app.core.model.VideoStreamOption
import com.vmtube.app.core.storage.StorageManager
import com.vmtube.app.core.util.CounterpartMatcher
import com.vmtube.app.core.util.CounterpartOverridePolicy
import com.vmtube.app.core.util.PlaybackTransitionEngine
import com.vmtube.app.core.util.PrivacyPolicy
import com.vmtube.app.core.util.QueueEditor
import com.vmtube.app.core.util.SubtitleParser
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.core.util.WatchProgressPolicy
import com.vmtube.app.data.db.VmTubeDatabase
import com.vmtube.app.data.engine.YtDlpEngine
import com.vmtube.app.data.network.InnertubeClient
import com.vmtube.app.data.network.LyricsRepository
import com.vmtube.app.data.network.SponsorBlockClient
import com.vmtube.app.data.settings.SettingsRepository
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicLong
import androidx.media3.common.MediaItem as Media3Item

data class SkippedSponsorNotice(
    val segmentId: String,
    val category: SponsorBlockCategory,
    val previousPositionMs: Long
)

data class PlayerUiState(
    val currentItem: MediaItem? = null,
    val resolvedInfo: ResolvedMediaInfo? = null,
    val queue: List<MediaItem> = emptyList(),
    val queueOrigins: List<QueueOrigin> = emptyList(),
    val queueIndex: Int = -1,
    val isQueueLocked: Boolean = true,
    val autoplayEnabled: Boolean = true,
    val suggestions: List<MediaItem> = emptyList(),
    val isLoadingSuggestions: Boolean = false,
    val isLoadingMoreSuggestions: Boolean = false,
    val canLoadMoreSuggestions: Boolean = true,
    val isLoadingAutoplay: Boolean = false,
    val playbackMode: PlaybackMode = PlaybackMode.VIDEO,
    val isOffline: Boolean = false,
    val hasLocalVideo: Boolean = false,
    val hasLocalAudio: Boolean = false,
    val isPlaying: Boolean = false,
    val hasUserStartedPlayback: Boolean = false,
    val isBuffering: Boolean = false,
    val isLoadingStream: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleEnabled: Boolean = false,
    val trackTransitionDirection: Int = 1,
    val availableVideoQualities: List<VideoQualityOption> = emptyList(),
    val selectedVideoHeight: Int? = null,
    val availableAudioTracks: List<AudioTrackOption> = emptyList(),
    val selectedAudioLanguage: String? = null,
    val sponsorSegments: List<SponsorBlockSegment> = emptyList(),
    val lastSkippedSponsor: SkippedSponsorNotice? = null,
    val displayThumbnailUrl: String = "",
    val isResolvingCounterpart: Boolean = false,
    val counterpartCandidates: List<MediaItem> = emptyList(),
    val isLoadingCounterpartCandidates: Boolean = false,
    val counterpartSearchTargetMode: PlaybackMode = PlaybackMode.VIDEO,
    val hasManualVideoCounterpart: Boolean = false,
    val hasManualAudioCounterpart: Boolean = false,
    val lyrics: SyncedLyrics? = null,
    val isLoadingLyrics: Boolean = false,
    val lyricsCandidates: List<LyricsCandidate> = emptyList(),
    val isLoadingLyricsCandidates: Boolean = false,
    val showRomaji: Boolean = true,
    val likeRating: LikeRating = LikeRating.INDIFFERENT,
    val isUpdatingLike: Boolean = false,
    val availableSubtitles: List<SubtitleTrackOption> = emptyList(),
    val selectedSubtitleLang: String? = null,
    val currentSubtitleText: String? = null,
    val errorMessage: String? = null
) {
    val hasActiveSession: Boolean get() = currentItem != null
    val canSwitchOfflineDual: Boolean get() = hasLocalVideo && hasLocalAudio
}

class PlayerController(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val database: VmTubeDatabase,
    private val storageManager: StorageManager,
    private val settingsRepository: SettingsRepository,
    private val ytDlpEngine: YtDlpEngine,
    private val innertubeClient: InnertubeClient,
    private val lyricsRepository: LyricsRepository,
    private val sponsorBlockClient: SponsorBlockClient,
    private val logger: AppLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val androidAudioAttributes = android.media.AudioAttributes.Builder()
        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val mediaAudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private fun createDeck(): ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(mediaAudioAttributes, false)
        .setHandleAudioBecomingNoisy(false)
        .build()

    private val deckA: ExoPlayer = createDeck()
    private val deckB: ExoPlayer = createDeck()

    private var activeDeck: ExoPlayer = deckA
    private var standbyDeck: ExoPlayer = deckB
    private var outgoingFadingDeck: ExoPlayer? = null

    private val _activePlayer = MutableStateFlow(deckA)
    val activePlayer: StateFlow<ExoPlayer> = _activePlayer.asStateFlow()
    val exoPlayer: ExoPlayer get() = activeDeck

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _currentMediaMetadata = MutableStateFlow(MediaMetadata.EMPTY)
    val currentMediaMetadata: StateFlow<MediaMetadata> = _currentMediaMetadata.asStateFlow()

    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    private var duckVolumeMultiplier = 1.0f
    private var currentFadeOutGain = 0f
    private var currentFadeInGain = 1f
    private var noisyReceiverRegistered = false

    @Volatile
    private var preloadNextSeconds: Int = AppSettings.DEFAULT_PRELOAD_SECONDS
    @Volatile
    private var crossfadeSeconds: Int = AppSettings.DEFAULT_CROSSFADE_SECONDS

    private data class PreloadKey(
        val sourcePlayToken: Long,
        val targetIndex: Int,
        val targetItemId: String,
        val playbackMode: PlaybackMode
    )

    private data class PreloadedTrack(
        val key: PreloadKey,
        val targetItem: MediaItem,
        val isOffline: Boolean,
        val hasLocalVideo: Boolean,
        val hasLocalAudio: Boolean,
        val resolvedInfo: ResolvedMediaInfo?,
        val qualities: List<VideoQualityOption>,
        val selectedVideoHeight: Int?,
        val selectedAudioLanguage: String?,
        val displayThumbnailUrl: String,
        val deck: ExoPlayer,
        val isPrepared: Boolean,
        val isReady: Boolean,
        val loadedStreamId: String? = null
    )

    private data class PreparedOnlineMedia(
        val info: ResolvedMediaInfo,
        val updatedItem: MediaItem,
        val targetId: String,
        val mediaSource: MediaSource,
        val metadata: MediaMetadata,
        val displayThumbnailUrl: String,
        val useFastHls: Boolean,
        val qualities: List<VideoQualityOption>,
        val activeHeight: Int?,
        val selectedAudioLanguage: String?
    )

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                scope.launch(Dispatchers.Main.immediate) {
                    pause()
                }
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        scope.launch(Dispatchers.Main.immediate) {
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    hasAudioFocus = false
                    resumeOnFocusGain = false
                    pauseInternal(abandonFocus = false)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    resumeOnFocusGain = activeDeck.playWhenReady || _uiState.value.isPlaying
                    pauseInternal(abandonFocus = false)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    duckVolumeMultiplier = 0.25f
                    applyDeckVolumes()
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    hasAudioFocus = true
                    duckVolumeMultiplier = 1.0f
                    applyDeckVolumes()
                    if (resumeOnFocusGain) {
                        resumeOnFocusGain = false
                        playInternal()
                    }
                }
            }
        }
    }

    private val audioFocusRequest: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(androidAudioAttributes)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .build()
    }

    private var mediaControllerFutureStarted = false
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var metadataPublishJob: Job? = null
    private val artworkCacheLock = Any()
    private val artworkBytesCache = object : LinkedHashMap<String, ByteArray>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean = size > 20
    }
    private var loadJob: Job? = null
    private var preloadJob: Job? = null
    private var crossfadeJob: Job? = null
    private var sponsorJob: Job? = null
    private var counterpartJob: Job? = null
    private var counterpartCandidatesJob: Job? = null
    private var lyricsJob: Job? = null
    private var lyricsCandidatesJob: Job? = null
    private var likeStatusJob: Job? = null
    private var subtitleJob: Job? = null
    private var watchHistorySyncJob: Job? = null
    private var suggestionsJob: Job? = null
    private var suggestionsMoreJob: Job? = null
    private val triedSuggestionSeeds = hashSetOf<String>()
    private var preloadingKey: PreloadKey? = null
    private var preloadedTrack: PreloadedTrack? = null
    private var failedPreloadKey: PreloadKey? = null
    private var pendingShuffleNextIndex: Int? = null

    @Volatile
    private var activeSubtitleCues: List<SubtitleCue> = emptyList()
    private val skippedSegmentIds = hashSetOf<String>()
    private val suppressedSegmentIds = hashSetOf<String>()

    private var cachedAudioInfo: ResolvedMediaInfo? = null
    private var cachedVideoInfo: ResolvedMediaInfo? = null
    private var streamRetryCount = 0
    @Volatile
    private var activeLoadedStreamId: String? = null
    private val playGeneration = AtomicLong(0L)
    private var lastSessionSavedMs = 0L
    private var restoredInitialSession = false

    init {
        attachDeckListener(deckA)
        attachDeckListener(deckB)

        // Ticker for progress bar, live subtitles, SponsorBlock skip & preloading / crossfade
        scope.launch {
            while (isActive) {
                val state = _uiState.value
                val item = state.currentItem
                if (item != null) {
                    val deck = activeDeck
                    val pos = deck.currentPosition.coerceAtLeast(0L)
                    val bufPos = deck.bufferedPosition.coerceAtLeast(0L)
                    val dur = deck.duration.takeIf { it > 0 && it != C.TIME_UNSET }
                        ?: state.durationMs
                    val effectivePos = if (state.isLoadingStream && pos == 0L && state.positionMs > 0L) {
                        state.positionMs
                    } else {
                        pos
                    }
                    val subText = SubtitleParser.findActiveCueText(activeSubtitleCues, effectivePos)
                    _uiState.update {
                        it.copy(
                            positionMs = effectivePos,
                            bufferedPositionMs = bufPos,
                            durationMs = dur,
                            currentSubtitleText = subText
                        )
                    }
                    checkSponsorBlockAutoSkip(effectivePos)
                    val nowMs = System.currentTimeMillis()
                    if (state.isPlaying && !state.isLoadingStream && nowMs - lastSessionSavedMs >= 5000L) {
                        lastSessionSavedMs = nowMs
                        persistCurrentSessionNow(positionOverrideMs = effectivePos)
                        saveCurrentVideoWatchProgress(positionOverrideMs = effectivePos)
                    }
                    val latestState = _uiState.value
                    if (latestState.isPlaying && !latestState.isLoadingStream && !item.isPlaylist) {
                        evaluatePreloadAndCrossfade(latestState, effectivePos, dur)
                    }
                }
                delay(if (_uiState.value.isPlaying) 80L else 350L)
            }
        }

        scope.launch {
            settingsRepository.settingsFlow
                .map { Triple(it.autoplayEnabled, it.preloadNextSeconds, it.crossfadeSeconds) }
                .distinctUntilChanged()
                .collect { (autoplay, preloadSec, crossSec) ->
                    val prevPreload = preloadNextSeconds
                    val prevCrossfade = crossfadeSeconds
                    preloadNextSeconds = PlaybackTransitionEngine.normalizePreloadSeconds(preloadSec)
                    crossfadeSeconds = PlaybackTransitionEngine.normalizeCrossfadeSeconds(crossSec)
                    _uiState.update { it.copy(autoplayEnabled = autoplay) }
                    if (preloadNextSeconds == 0 && crossfadeSeconds == 0) {
                        clearPreload(stopStandbyDeck = true)
                    } else if (prevPreload != preloadNextSeconds || prevCrossfade != crossfadeSeconds) {
                        invalidatePreloadIfUpcomingChanged()
                    }
                }
        }
    }

    private fun attachDeckListener(deck: ExoPlayer) {
        deck.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (deck !== activeDeck) return
                if (isPlaying) {
                    streamRetryCount = 0
                } else {
                    persistCurrentSessionNow()
                    saveCurrentVideoWatchProgress()
                }
                _uiState.update {
                    it.copy(
                        isPlaying = isPlaying,
                        hasUserStartedPlayback = it.hasUserStartedPlayback || isPlaying
                    )
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (deck !== activeDeck) {
                    if (playbackState == Player.STATE_READY && preloadedTrack?.deck === deck) {
                        preloadedTrack = preloadedTrack?.copy(isReady = true)
                    }
                    return
                }
                val dur = deck.duration.takeIf { it > 0 && it != C.TIME_UNSET }
                    ?: _uiState.value.durationMs
                _uiState.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        durationMs = dur
                    )
                }
                if (playbackState == Player.STATE_READY) {
                    streamRetryCount = 0
                }
                if (playbackState == Player.STATE_ENDED) {
                    handlePlaybackEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (deck !== activeDeck) {
                    if (preloadedTrack?.deck === deck) {
                        val failedKey = preloadedTrack?.key
                        logger.warn("PlayerController", "Preloaded standby deck failed; clearing preload", error)
                        clearPreload(stopStandbyDeck = true)
                        failedPreloadKey = failedKey
                    } else if (outgoingFadingDeck === deck) {
                        logger.warn("PlayerController", "Outgoing fading deck error; completing fade", error)
                        finishOutgoingFadeImmediately()
                    }
                    return
                }

                val state = _uiState.value
                val item = state.currentItem
                if (!state.isOffline && item != null && streamRetryCount < 2) {
                    streamRetryCount += 1
                    val attempt = streamRetryCount
                    val resumePos = deck.currentPosition.coerceAtLeast(state.positionMs)
                    val shouldPlay = deck.playWhenReady || state.isPlaying
                    logger.warn(
                        "PlayerController",
                        "ExoPlayer playback error (attempt $attempt/2), retrying stream extraction for ${item.id}",
                        error
                    )
                    loadJob?.cancel()
                    cachedAudioInfo = null
                    cachedVideoInfo = null
                    _uiState.update { it.copy(isLoadingStream = true, isBuffering = false, errorMessage = null) }
                    loadJob = scope.launch {
                        try {
                            loadOnlineAndPlay(
                                item = item,
                                mode = state.playbackMode,
                                startPositionMs = resumePos,
                                autoPlay = shouldPlay,
                                requestedHeight = state.selectedVideoHeight,
                                requestedAudioLang = state.selectedAudioLanguage,
                                forceRefresh = true,
                                useFallbackClients = attempt >= 2,
                                preferProgressiveFallback = false,
                                forceYtDlp = attempt >= 2
                            )
                        } catch (_: CancellationException) {
                        } catch (t: Throwable) {
                            logger.error("PlayerController", "Recovery retry #$attempt failed", t)
                            _uiState.update {
                                it.copy(
                                    isLoadingStream = false,
                                    isBuffering = false,
                                    errorMessage = t.message ?: error.localizedMessage ?: "Playback error"
                                )
                            }
                        }
                    }
                    return
                }

                logger.error("PlayerController", "ExoPlayer playback error", error)
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isLoadingStream = false,
                        errorMessage = error.localizedMessage ?: "Playback error"
                    )
                }
            }
        })
    }

    private fun requestAudioFocusIfNeeded(): Boolean {
        if (hasAudioFocus) return true
        val res = runCatching { audioManager.requestAudioFocus(audioFocusRequest) }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        return when (res) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                hasAudioFocus = true
                true
            }
            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                resumeOnFocusGain = true
                false
            }
            else -> false
        }
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        runCatching { audioManager.abandonAudioFocusRequest(audioFocusRequest) }
        hasAudioFocus = false
        resumeOnFocusGain = false
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        runCatching {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            ContextCompat.registerReceiver(context, noisyReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { context.unregisterReceiver(noisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun applyDeckVolumes() {
        val fading = outgoingFadingDeck
        if (fading != null) {
            activeDeck.volume = (currentFadeInGain * duckVolumeMultiplier).coerceIn(0f, 1f)
            fading.volume = (currentFadeOutGain * duckVolumeMultiplier).coerceIn(0f, 1f)
        } else {
            activeDeck.volume = (1.0f * duckVolumeMultiplier).coerceIn(0f, 1f)
            standbyDeck.volume = 0f
        }
    }

    private fun ensureServiceConnected() {
        if (mediaController != null || mediaControllerFutureStarted) return
        mediaControllerFutureStarted = true
        runCatching {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            mediaControllerFuture = future
            future.addListener({
                runCatching {
                    mediaController = future.get()
                }.onFailure {
                    mediaControllerFutureStarted = false
                    mediaControllerFuture = null
                    logger.warn("PlayerController", "MediaController connection failed", it)
                }
            }, ContextCompat.getMainExecutor(context))
        }.onFailure {
            mediaControllerFutureStarted = false
            mediaControllerFuture = null
            logger.warn("PlayerController", "Failed to bind PlaybackService", it)
        }
    }

    /**
     * Applies the newly chosen [HistorySyncMode] immediately to the currently playing item
     * (used right after the first-watch prompt dialog when signed in with Google).
     */
    fun applyHistorySyncForCurrentItem() {
        val cur = _uiState.value
        val item = cur.currentItem ?: return
        scope.launch {
            recordWatchAccordingToSettings(item, cur.playbackMode)
        }
    }

    private suspend fun recordWatchAccordingToSettings(item: MediaItem, playbackMode: PlaybackMode) {
        if (item.id.isBlank() || item.isPlaylist) return
        val settings = settingsRepository.current()
        if (settings.privateBrowsingEnabled) {
            watchHistorySyncJob?.cancel()
            return
        }
        val isSignedIn = settings.isGoogleSignedIn

        // If signed in with Google and user hasn't chosen their history sync preference yet,
        // wait for the first-watch dialog choice before syncing to Google/local.
        if (isSignedIn && !settings.hasChosenHistorySyncMode) {
            return
        }

        val saveLocal = PrivacyPolicy.shouldRecordLocalHistory(
            privateBrowsing = false,
            isSignedIn = isSignedIn,
            historySyncMode = settings.historySyncMode
        )
        val syncGoogle = PrivacyPolicy.shouldSyncGoogleHistory(
            privateBrowsing = false,
            isSignedIn = isSignedIn,
            historySyncMode = settings.historySyncMode
        )

        if (saveLocal) {
            withContext(Dispatchers.IO) {
                database.recordWatch(item)
            }
        }

        watchHistorySyncJob?.cancel()
        if (syncGoogle) {
            val targetId = when (playbackMode) {
                PlaybackMode.AUDIO -> item.counterpartAudioId ?: item.id
                PlaybackMode.VIDEO -> item.counterpartVideoId ?: item.id
            }
            val targetContentMode = if (playbackMode == PlaybackMode.AUDIO && item.contentMode == ContentMode.YOUTUBE_MUSIC) {
                ContentMode.YOUTUBE_MUSIC
            } else {
                item.contentMode
            }
            watchHistorySyncJob = scope.launch(Dispatchers.IO) {
                // Report initial playback after 4s so accidental clicks don't pollute Google history
                delay(4_000L)
                val live = _uiState.value
                if (live.currentItem?.id != item.id) return@launch
                val watchedSec = (live.positionMs / 1000L).coerceAtLeast(10L)
                innertubeClient.reportWatchHistory(
                    videoId = targetId,
                    mode = targetContentMode,
                    language = settings.language,
                    cookieHeader = settings.googleCookieHeader,
                    watchedSeconds = watchedSec,
                    durationSeconds = item.durationSeconds
                )
                // Follow-up watchtime ping after 20s to strengthen YouTube recommendation signals
                delay(16_000L)
                val live2 = _uiState.value
                if (live2.currentItem?.id != item.id || !live2.isPlaying) return@launch
                val watchedSec2 = (live2.positionMs / 1000L).coerceAtLeast(25L)
                innertubeClient.reportWatchHistory(
                    videoId = targetId,
                    mode = targetContentMode,
                    language = settings.language,
                    cookieHeader = settings.googleCookieHeader,
                    watchedSeconds = watchedSec2,
                    durationSeconds = item.durationSeconds
                )
            }
        }
    }

    private fun saveCurrentVideoWatchProgress(
        positionOverrideMs: Long? = null,
        forceCompleted: Boolean = false
    ) {
        val state = _uiState.value
        val item = state.currentItem ?: return
        if (!WatchProgressPolicy.isVideoProgressEligible(item, state.playbackMode)) return
        val livePos = positionOverrideMs ?: run {
            val exoPos = activeDeck.currentPosition.coerceAtLeast(0L)
            if (state.isLoadingStream && exoPos == 0L) state.positionMs else exoPos
        }
        val liveDur = activeDeck.duration.takeIf { it > 0L && it != C.TIME_UNSET }
            ?: state.durationMs.takeIf { it > 0L }
            ?: ((item.durationSeconds ?: 0L) * 1000L)
        val record = WatchProgressPolicy.buildUpdatedRecord(
            mediaId = item.id,
            positionMs = livePos,
            durationMs = liveDur,
            forceCompleted = forceCompleted
        ) ?: return
        val counterpartVideoId = item.counterpartVideoId?.takeIf { it.isNotBlank() && it != item.id }
        scope.launch(Dispatchers.IO) {
            val s = runCatching { settingsRepository.current() }.getOrNull()
            if (s != null && !PrivacyPolicy.shouldRecordWatchProgress(s.privateBrowsingEnabled)) {
                return@launch
            }
            runCatching {
                database.upsertWatchProgress(record)
                if (counterpartVideoId != null) {
                    database.upsertWatchProgress(record.copy(mediaId = counterpartVideoId))
                }
            }
        }
    }

    fun persistCurrentSessionNow(positionOverrideMs: Long? = null) {
        val state = _uiState.value
        val item = state.currentItem ?: return
        if (item.isPlaylist) return
        val livePos = positionOverrideMs ?: run {
            val exoPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (state.isLoadingStream && exoPos == 0L) state.positionMs else exoPos
        }
        val savedQueue = state.queue.ifEmpty { listOf(item) }
        val savedOrigins = QueueEditor.normalizeOrigins(savedQueue.size, state.queueOrigins)
        val session = SavedPlaybackSession(
            currentItem = item,
            queue = savedQueue,
            queueOrigins = savedOrigins,
            queueIndex = state.queueIndex.coerceAtLeast(0),
            positionMs = livePos,
            playbackMode = state.playbackMode,
            savedAtMs = System.currentTimeMillis()
        )
        scope.launch(Dispatchers.IO) {
            val s = runCatching { settingsRepository.current() }.getOrNull()
            if (s != null && !PrivacyPolicy.shouldPersistPlaybackSession(s.privateBrowsingEnabled)) {
                return@launch
            }
            runCatching { settingsRepository.saveLastPlaybackSession(session) }
        }
    }

    suspend fun restoreLastPlaybackSessionIfNeeded() {
        if (restoredInitialSession || _uiState.value.currentItem != null) return
        restoredInitialSession = true
        val saved = runCatching { settingsRepository.getLastPlaybackSession() }.getOrNull() ?: return
        if (saved.currentItem.id.isBlank()) return
        withContext(Dispatchers.Main.immediate) {
            if (_uiState.value.currentItem != null) return@withContext
            val queue = saved.queue.ifEmpty { listOf(saved.currentItem) }
            val safeIdx = saved.queueIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
            playItem(
                item = saved.currentItem,
                preferredMode = saved.playbackMode,
                queue = queue,
                startIndex = safeIdx,
                startPositionMs = saved.positionMs.coerceAtLeast(0L),
                autoPlay = false,
                queueOrigins = saved.queueOrigins,
                useSavedProgress = false
            )
        }
    }

    fun playItem(
        item: MediaItem,
        preferredMode: PlaybackMode? = null,
        queue: List<MediaItem> = listOf(item),
        startIndex: Int = queue.indexOfFirst { it.id == item.id }.coerceAtLeast(0),
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true,
        queueOrigins: List<QueueOrigin>? = null,
        transitionDirection: Int? = null,
        useSavedProgress: Boolean = true
    ) {
        if (UrlParser.isPlaylistMediaItem(item)) {
            logger.warn("PlayerController", "Ignored direct playItem for playlist/mix id=${item.id}")
            return
        }
        saveCurrentVideoWatchProgress()
        val token = playGeneration.incrementAndGet()
        ensureServiceConnected()
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        failedPreloadKey = null
        pendingShuffleNextIndex = null
        loadJob?.cancel()
        sponsorJob?.cancel()
        counterpartJob?.cancel()
        counterpartCandidatesJob?.cancel()
        lyricsJob?.cancel()
        lyricsCandidatesJob?.cancel()
        likeStatusJob?.cancel()
        subtitleJob?.cancel()
        suggestionsJob?.cancel()
        suggestionsMoreJob?.cancel()
        triedSuggestionSeeds.clear()
        activeSubtitleCues = emptyList()
        skippedSegmentIds.clear()
        suppressedSegmentIds.clear()
        cachedAudioInfo = null
        cachedVideoInfo = null
        streamRetryCount = 0
        activeLoadedStreamId = null

        val normalizedBaseItem = item.copy(
            album = CounterpartMatcher.sanitizeAlbumName(item.album),
            thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(item.thumbnailUrl, item.id),
            counterpartAudioThumbnailUrl = item.counterpartAudioThumbnailUrl?.let {
                CounterpartMatcher.normalizeHighResThumbnail(it, item.counterpartAudioId ?: item.id)
            },
            counterpartVideoThumbnailUrl = item.counterpartVideoThumbnailUrl?.let {
                CounterpartMatcher.normalizeHighResThumbnail(it, item.counterpartVideoId ?: item.id)
            }
        )
        val manualOverride = database.getCounterpartOverrideSync(normalizedBaseItem.id)
        val normalizedItem = CounterpartOverridePolicy.applyOverride(normalizedBaseItem, manualOverride)
        val normalizedQueue = (if (queue.isEmpty()) listOf(normalizedItem) else queue).map { q ->
            if (q.id == normalizedItem.id) normalizedItem
            else q.copy(thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(q.thumbnailUrl, q.id))
        }

        val localVideoMediaId = manualOverride?.videoId?.takeIf { it.isNotBlank() } ?: normalizedItem.id
        val localAudioMediaId = manualOverride?.audioId?.takeIf { it.isNotBlank() } ?: normalizedItem.id
        val downloadedVideo = database.getDownloadedMediaSync(localVideoMediaId)
        val downloadedAudio = if (localAudioMediaId == localVideoMediaId) {
            downloadedVideo
        } else {
            database.getDownloadedMediaSync(localAudioMediaId)
        }
        val hasLocalVideo = downloadedVideo?.hasVideo == true && storageManager.exists(downloadedVideo.videoUri)
        val hasLocalAudio = downloadedAudio?.hasAudio == true && storageManager.exists(downloadedAudio.audioUri)

        val resolvedInitialMode = preferredMode ?: when {
            normalizedItem.mediaKind == MediaKind.SONG && !hasLocalVideo -> PlaybackMode.AUDIO
            normalizedItem.mediaKind == MediaKind.VIDEO -> PlaybackMode.VIDEO
            normalizedItem.contentMode == ContentMode.YOUTUBE_MUSIC && hasLocalAudio -> PlaybackMode.AUDIO
            normalizedItem.contentMode == ContentMode.YOUTUBE_MUSIC && !hasLocalVideo -> PlaybackMode.AUDIO
            hasLocalVideo -> PlaybackMode.VIDEO
            hasLocalAudio -> PlaybackMode.AUDIO
            else -> PlaybackMode.VIDEO
        }

        val initialThumb = computeDisplayThumbnail(normalizedItem, resolvedInitialMode)
        val isVideoEligible = WatchProgressPolicy.isVideoProgressEligible(normalizedItem, resolvedInitialMode)
        val savedProgress = if (useSavedProgress && isVideoEligible) {
            database.getWatchProgressSync(normalizedItem.id)
                ?: normalizedItem.counterpartVideoId?.let { database.getWatchProgressSync(it) }
        } else {
            null
        }
        val effectiveStartPositionMs = if (useSavedProgress) {
            WatchProgressPolicy.resolveResumePositionMs(
                local = savedProgress,
                remoteWatchedPercentHint = normalizedItem.watchedPercentHint,
                itemDurationSeconds = normalizedItem.durationSeconds,
                explicitStartPositionMs = startPositionMs.coerceAtLeast(0L),
                isVideoEligible = isVideoEligible
            )
        } else {
            startPositionMs.coerceAtLeast(0L)
        }
        val resolvedQueueIndex = startIndex.coerceIn(0, (normalizedQueue.size - 1).coerceAtLeast(0))
        val resolvedOrigins = QueueEditor.normalizeOrigins(normalizedQueue.size, queueOrigins ?: emptyList())
        val resolvedDirection = transitionDirection ?: run {
            val prev = _uiState.value
            when {
                prev.currentItem == null -> 1
                resolvedQueueIndex < prev.queueIndex -> -1
                else -> 1
            }
        }

        _uiState.update {
            it.copy(
                currentItem = normalizedItem,
                resolvedInfo = null,
                queue = normalizedQueue,
                queueOrigins = resolvedOrigins,
                queueIndex = resolvedQueueIndex,
                trackTransitionDirection = resolvedDirection,
                playbackMode = resolvedInitialMode,
                isOffline = false,
                hasLocalVideo = hasLocalVideo,
                hasLocalAudio = hasLocalAudio,
                isLoadingStream = true,
                positionMs = effectiveStartPositionMs,
                durationMs = (normalizedItem.durationSeconds ?: 0L) * 1000L,
                availableVideoQualities = emptyList(),
                selectedVideoHeight = null,
                availableAudioTracks = emptyList(),
                selectedAudioLanguage = null,
                sponsorSegments = emptyList(),
                lastSkippedSponsor = null,
                displayThumbnailUrl = initialThumb,
                isResolvingCounterpart = !normalizedItem.isPlaylist,
                counterpartCandidates = emptyList(),
                isLoadingCounterpartCandidates = false,
                counterpartSearchTargetMode = resolvedInitialMode,
                hasManualVideoCounterpart = manualOverride?.hasVideoOverride == true,
                hasManualAudioCounterpart = manualOverride?.hasAudioOverride == true,
                suggestions = emptyList(),
                isLoadingSuggestions = !normalizedItem.isPlaylist,
                isLoadingMoreSuggestions = false,
                canLoadMoreSuggestions = !normalizedItem.isPlaylist,
                isLoadingAutoplay = false,
                lyrics = null,
                isLoadingLyrics = !normalizedItem.isPlaylist,
                lyricsCandidates = emptyList(),
                isLoadingLyricsCandidates = false,
                likeRating = LikeRating.INDIFFERENT,
                isUpdatingLike = false,
                availableSubtitles = emptyList(),
                selectedSubtitleLang = null,
                currentSubtitleText = null,
                errorMessage = null
            )
        }
        publishMediaMetadata(normalizedItem, initialThumb, token)

        if (!normalizedItem.isPlaylist) {
            if (normalizedItem.title.isNotBlank() && normalizedItem.title != normalizedItem.id) {
                startLyricsFetch(normalizedItem)
            }
            startSuggestionsAndAutoplayFetch(normalizedItem, resolvedInitialMode, token)
            likeStatusJob = scope.launch {
                val settings = settingsRepository.current()
                val cookie = PrivacyPolicy.effectiveGoogleCookie(
                    settings.googleCookieHeader,
                    settings.privateBrowsingEnabled
                ) ?: return@launch
                val rating = runCatching {
                    innertubeClient.fetchLikeStatus(
                        videoId = normalizedItem.id,
                        mode = normalizedItem.contentMode,
                        language = settings.language,
                        cookieHeader = cookie
                    )
                }.getOrDefault(LikeRating.INDIFFERENT)
                _uiState.update { cur ->
                    if (cur.currentItem?.id == normalizedItem.id) cur.copy(likeRating = rating) else cur
                }
            }
            counterpartJob = scope.launch {
                val settings = settingsRepository.current()
                val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                    settings.googleCookieHeader,
                    settings.privateBrowsingEnabled
                )
                val match = runCatching {
                    innertubeClient.resolveCounterparts(normalizedItem, settings.language, effectiveCookie)
                }.getOrNull()
                val liveOverride = database.getCounterpartOverrideSync(normalizedItem.id)

                _uiState.update { cur ->
                    val active = cur.currentItem
                    if (active == null || active.id != normalizedItem.id) {
                        cur
                    } else {
                        val enriched = CounterpartOverridePolicy.mergeAutomaticMatch(active, match, liveOverride)
                        val updatedQueue = if (cur.queueIndex in cur.queue.indices && cur.queue[cur.queueIndex].id == enriched.id) {
                            cur.queue.toMutableList().apply { this[cur.queueIndex] = enriched }
                        } else {
                            cur.queue
                        }
                        cur.copy(
                            currentItem = enriched,
                            queue = updatedQueue,
                            displayThumbnailUrl = computeDisplayThumbnail(enriched, cur.playbackMode),
                            hasManualVideoCounterpart = liveOverride?.hasVideoOverride == true,
                            hasManualAudioCounterpart = liveOverride?.hasAudioOverride == true,
                            isResolvingCounterpart = false
                        )
                    }
                }
                val updatedState = _uiState.value
                val updatedCur = updatedState.currentItem
                if (token == playGeneration.get() && updatedCur != null && updatedCur.id == normalizedItem.id) {
                    publishMediaMetadata(updatedCur, updatedState.displayThumbnailUrl, token)
                    if (CounterpartOverridePolicy.shouldAllowAutoAudioUpgrade(liveOverride)) {
                        maybeUpgradePlayingAudioStream(
                            activeItemId = normalizedItem.id,
                            discoveredAudioId = match?.audioId,
                            expectedToken = token
                        )
                    }
                }
            }
        }

        loadJob = scope.launch {
            try {
                recordWatchAccordingToSettings(normalizedItem, resolvedInitialMode)
                startSponsorBlockFetch(normalizedItem.id)

                val localUri = when (resolvedInitialMode) {
                    PlaybackMode.VIDEO -> downloadedVideo?.videoUri?.takeIf { hasLocalVideo }
                    PlaybackMode.AUDIO -> downloadedAudio?.audioUri?.takeIf { hasLocalAudio }
                }

                if (!localUri.isNullOrBlank()) {
                    prepareLocalUri(
                        item = normalizedItem,
                        uri = Uri.parse(localUri),
                        startPositionMs = effectiveStartPositionMs,
                        autoPlay = autoPlay,
                        displayThumb = initialThumb
                    )
                    _uiState.update { cur ->
                        if (token != playGeneration.get() || cur.currentItem?.id != normalizedItem.id) cur
                        else cur.copy(isOffline = true, isLoadingStream = false)
                    }
                    persistCurrentSessionNow(positionOverrideMs = effectiveStartPositionMs)
                    return@launch
                }

                if (resolvedInitialMode == PlaybackMode.AUDIO &&
                    CounterpartMatcher.needsAudioCounterpartResolution(normalizedItem)
                ) {
                    withTimeoutOrNull(2_200L) { counterpartJob?.join() }
                }
                val effectiveItem = _uiState.value.currentItem?.takeIf { it.id == normalizedItem.id } ?: normalizedItem

                loadOnlineAndPlay(
                    item = effectiveItem,
                    mode = resolvedInitialMode,
                    startPositionMs = effectiveStartPositionMs,
                    autoPlay = autoPlay,
                    requestedHeight = null,
                    requestedAudioLang = null,
                    expectedPlayToken = token
                )
                persistCurrentSessionNow(positionOverrideMs = effectiveStartPositionMs)
            } catch (_: CancellationException) {
                // Normal cancellation when user picks another item
            } catch (t: Throwable) {
                logger.error("PlayerController", "Failed to start playback for ${normalizedItem.id}", t)
                _uiState.update {
                    it.copy(
                        isLoadingStream = false,
                        errorMessage = t.message ?: "Unable to extract media stream"
                    )
                }
            }
        }
    }

    fun refreshLocalAvailabilityFor(mediaId: String) {
        if (mediaId.isBlank()) return
        val preloaded = preloadedTrack
        if (preloaded != null && preloaded.isOffline && (
                preloaded.key.targetItemId == mediaId ||
                    preloaded.targetItem.counterpartVideoId == mediaId ||
                    preloaded.targetItem.counterpartAudioId == mediaId
                )
        ) {
            clearPreload(stopStandbyDeck = true)
        }
        val cur = _uiState.value.currentItem ?: return
        if (cur.id != mediaId && cur.counterpartVideoId != mediaId && cur.counterpartAudioId != mediaId) {
            return
        }
        scope.launch {
            val (hasLocalVideo, hasLocalAudio) = withContext(Dispatchers.IO) {
                val liveOverride = database.getCounterpartOverrideSync(cur.id)
                val localVideoId = liveOverride?.videoId?.takeIf { it.isNotBlank() } ?: cur.id
                val localAudioId = liveOverride?.audioId?.takeIf { it.isNotBlank() } ?: cur.id
                val downloadedVideo = database.getDownloadedMediaSync(localVideoId)
                val downloadedAudio = if (localAudioId == localVideoId) {
                    downloadedVideo
                } else {
                    database.getDownloadedMediaSync(localAudioId)
                }
                val videoExists = downloadedVideo?.hasVideo == true && storageManager.exists(downloadedVideo.videoUri)
                val audioExists = downloadedAudio?.hasAudio == true && storageManager.exists(downloadedAudio.audioUri)
                videoExists to audioExists
            }
            _uiState.update { state ->
                if (state.currentItem?.id != cur.id) state
                else state.copy(
                    hasLocalVideo = hasLocalVideo,
                    hasLocalAudio = hasLocalAudio
                )
            }
        }
    }

    fun switchPlaybackMode(targetMode: PlaybackMode) {
        val state = _uiState.value
        val rawItem = state.currentItem ?: return
        if (state.playbackMode == targetMode && !state.isLoadingStream) return

        val liveOverride = database.getCounterpartOverrideSync(rawItem.id)
        val item = CounterpartOverridePolicy.applyOverride(rawItem, liveOverride)

        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (state.playbackMode == PlaybackMode.VIDEO) {
            saveCurrentVideoWatchProgress(positionOverrideMs = resumePos)
        }
        val shouldPlay = exoPlayer.playWhenReady || state.isPlaying

        val localVideoMediaId = liveOverride?.videoId?.takeIf { it.isNotBlank() } ?: item.id
        val localAudioMediaId = liveOverride?.audioId?.takeIf { it.isNotBlank() } ?: item.id
        val downloadedVideo = database.getDownloadedMediaSync(localVideoMediaId)
        val downloadedAudio = if (localAudioMediaId == localVideoMediaId) {
            downloadedVideo
        } else {
            database.getDownloadedMediaSync(localAudioMediaId)
        }
        val hasLocalVideo = downloadedVideo?.hasVideo == true && storageManager.exists(downloadedVideo.videoUri)
        val hasLocalAudio = downloadedAudio?.hasAudio == true && storageManager.exists(downloadedAudio.audioUri)

        val localUri = when (targetMode) {
            PlaybackMode.VIDEO -> downloadedVideo?.videoUri?.takeIf { hasLocalVideo }
            PlaybackMode.AUDIO -> downloadedAudio?.audioUri?.takeIf { hasLocalAudio }
        }

        loadJob?.cancel()
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        failedPreloadKey = null
        pendingShuffleNextIndex = null
        streamRetryCount = 0
        val switchToken = playGeneration.get()
        val previewThumb = computeDisplayThumbnail(item, targetMode)
        _uiState.update {
            it.copy(
                currentItem = item,
                playbackMode = targetMode,
                hasLocalVideo = hasLocalVideo,
                hasLocalAudio = hasLocalAudio,
                hasManualVideoCounterpart = liveOverride?.hasVideoOverride == true,
                hasManualAudioCounterpart = liveOverride?.hasAudioOverride == true,
                displayThumbnailUrl = previewThumb,
                errorMessage = null
            )
        }
        publishMediaMetadata(item, previewThumb, switchToken)

        if (!localUri.isNullOrBlank()) {
            prepareLocalUri(
                item = item,
                uri = Uri.parse(localUri),
                startPositionMs = resumePos,
                autoPlay = shouldPlay,
                displayThumb = previewThumb
            )
            _uiState.update { it.copy(isOffline = true, isLoadingStream = false) }
            return
        }

        // Switch online (resolving official YT Music Song <-> Music Video counterpart when available)
        val needsCounterpartResolve = (targetMode == PlaybackMode.VIDEO && item.counterpartVideoId == null) ||
            (targetMode == PlaybackMode.AUDIO && item.counterpartAudioId == null)

        _uiState.update {
            it.copy(
                isLoadingStream = true,
                isResolvingCounterpart = needsCounterpartResolve,
                isOffline = false
            )
        }
        loadJob = scope.launch {
            try {
                // Reuse in-flight background lookup from playItem before making a fresh query
                if (counterpartJob?.isActive == true) {
                    counterpartJob?.join()
                }
                val latestOverride = database.getCounterpartOverrideSync(item.id)
                var workingItem = CounterpartOverridePolicy.applyOverride(
                    _uiState.value.currentItem?.takeIf { it.id == item.id } ?: item,
                    latestOverride
                )
                val missingRequestedSide = (targetMode == PlaybackMode.VIDEO && workingItem.counterpartVideoId == null) ||
                    (targetMode == PlaybackMode.AUDIO && workingItem.counterpartAudioId == null)
                if (missingRequestedSide && !workingItem.isPlaylist) {
                    val settings = settingsRepository.current()
                    val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                        settings.googleCookieHeader,
                        settings.privateBrowsingEnabled
                    )
                    val match = runCatching {
                        innertubeClient.resolveCounterparts(workingItem, settings.language, effectiveCookie)
                    }.getOrNull()
                    if (match != null) {
                        workingItem = CounterpartOverridePolicy.mergeAutomaticMatch(workingItem, match, latestOverride)
                    }
                }

                val resolvedThumb = computeDisplayThumbnail(workingItem, targetMode)
                if (switchToken != playGeneration.get()) return@launch
                _uiState.update { cur ->
                    if (switchToken != playGeneration.get() || cur.currentItem?.id != item.id) {
                        cur
                    } else {
                        val updatedQueue = if (cur.queueIndex in cur.queue.indices && cur.queue[cur.queueIndex].id == workingItem.id) {
                            cur.queue.toMutableList().apply { this[cur.queueIndex] = workingItem }
                        } else {
                            cur.queue
                        }
                        cur.copy(
                            currentItem = workingItem,
                            queue = updatedQueue,
                            displayThumbnailUrl = resolvedThumb,
                            hasManualVideoCounterpart = latestOverride?.hasVideoOverride == true,
                            hasManualAudioCounterpart = latestOverride?.hasAudioOverride == true,
                            isResolvingCounterpart = false
                        )
                    }
                }
                if (switchToken == playGeneration.get() && _uiState.value.currentItem?.id == item.id) {
                    publishMediaMetadata(workingItem, resolvedThumb, switchToken)
                    val prevContentMode = resolveSuggestionContentMode(item, state.playbackMode)
                    val nextContentMode = resolveSuggestionContentMode(workingItem, targetMode)
                    if (prevContentMode != nextContentMode || _uiState.value.suggestions.isEmpty()) {
                        startSuggestionsAndAutoplayFetch(workingItem, targetMode, switchToken)
                    }
                }

                loadOnlineAndPlay(
                    item = workingItem,
                    mode = targetMode,
                    startPositionMs = resumePos,
                    autoPlay = shouldPlay,
                    requestedHeight = state.selectedVideoHeight,
                    requestedAudioLang = state.selectedAudioLanguage,
                    expectedPlayToken = switchToken
                )
                persistCurrentSessionNow(positionOverrideMs = resumePos)
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                logger.error("PlayerController", "Mode switch failed", t)
                _uiState.update {
                    it.copy(
                        isLoadingStream = false,
                        isResolvingCounterpart = false,
                        errorMessage = t.message ?: "Mode switch failed"
                    )
                }
            }
        }
    }

    fun selectVideoQuality(height: Int) {
        val state = _uiState.value
        val item = state.currentItem ?: return
        if (state.isOffline || state.playbackMode != PlaybackMode.VIDEO) return

        // Seamless instant track switch on active HLS streams
        if (state.resolvedInfo?.hlsManifestUrl != null) {
            applyHlsTrackConstraints(
                deck = activeDeck,
                mode = PlaybackMode.VIDEO,
                requestedHeight = height,
                defaultPref = "best",
                requestedAudioLang = state.selectedAudioLanguage
            )
            _uiState.update { it.copy(selectedVideoHeight = height) }
            return
        }

        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (state.playbackMode == PlaybackMode.VIDEO) {
            saveCurrentVideoWatchProgress(positionOverrideMs = resumePos)
        }
        val shouldPlay = exoPlayer.playWhenReady || state.isPlaying

        loadJob?.cancel()
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        failedPreloadKey = null
        pendingShuffleNextIndex = null
        streamRetryCount = 0
        _uiState.update { it.copy(selectedVideoHeight = height, isLoadingStream = true, errorMessage = null) }
        loadJob = scope.launch {
            try {
                loadOnlineAndPlay(
                    item = item,
                    mode = PlaybackMode.VIDEO,
                    startPositionMs = resumePos,
                    autoPlay = shouldPlay,
                    requestedHeight = height,
                    requestedAudioLang = state.selectedAudioLanguage
                )
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                _uiState.update { it.copy(isLoadingStream = false, errorMessage = t.message) }
            }
        }
    }

    fun selectAudioTrack(language: String) {
        val state = _uiState.value
        val item = state.currentItem ?: return
        if (state.isOffline) return

        if (state.resolvedInfo?.hlsManifestUrl != null) {
            applyHlsTrackConstraints(
                deck = activeDeck,
                mode = state.playbackMode,
                requestedHeight = state.selectedVideoHeight,
                defaultPref = "best",
                requestedAudioLang = language
            )
            _uiState.update { it.copy(selectedAudioLanguage = language) }
            return
        }

        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (state.playbackMode == PlaybackMode.VIDEO) {
            saveCurrentVideoWatchProgress(positionOverrideMs = resumePos)
        }
        val shouldPlay = exoPlayer.playWhenReady || state.isPlaying

        loadJob?.cancel()
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        failedPreloadKey = null
        pendingShuffleNextIndex = null
        streamRetryCount = 0
        _uiState.update { it.copy(selectedAudioLanguage = language, isLoadingStream = true, errorMessage = null) }
        loadJob = scope.launch {
            try {
                loadOnlineAndPlay(
                    item = item,
                    mode = state.playbackMode,
                    startPositionMs = resumePos,
                    autoPlay = shouldPlay,
                    requestedHeight = state.selectedVideoHeight,
                    requestedAudioLang = language
                )
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                _uiState.update { it.copy(isLoadingStream = false, errorMessage = t.message) }
            }
        }
    }

    fun toggleRomaji() {
        _uiState.update { it.copy(showRomaji = !it.showRomaji) }
    }

    fun saveCurrentLyricsOffline() {
        val item = _uiState.value.currentItem ?: return
        val currentLyrics = _uiState.value.lyrics ?: return
        scope.launch {
            val saved = runCatching {
                lyricsRepository.saveLyricsOffline(item.id, currentLyrics)
            }.getOrNull() ?: return@launch
            _uiState.update { cur ->
                if (cur.currentItem?.id == item.id) cur.copy(lyrics = saved) else cur
            }
        }
    }

    fun deleteCurrentLyricsOffline() {
        val item = _uiState.value.currentItem ?: return
        scope.launch {
            runCatching {
                lyricsRepository.deleteLyricsOffline(item.id, item.counterpartAudioId)
            }
            _uiState.update { cur ->
                if (cur.currentItem?.id == item.id) {
                    cur.copy(lyrics = cur.lyrics?.copy(isOfflineSaved = false))
                } else {
                    cur
                }
            }
        }
    }

    fun toggleQueueLock() {
        _uiState.update { it.copy(isQueueLocked = !it.isQueueLocked) }
    }

    fun toggleAutoplay() {
        setAutoplayEnabled(!_uiState.value.autoplayEnabled)
    }

    fun setAutoplayEnabled(enabled: Boolean) {
        scope.launch {
            settingsRepository.setAutoplayEnabled(enabled)
        }
        _uiState.update { cur ->
            if (!enabled) {
                val stripped = QueueEditor.removeUpcomingAutoplay(cur.queue, cur.queueIndex, cur.queueOrigins)
                cur.copy(
                    autoplayEnabled = false,
                    isLoadingAutoplay = false,
                    queue = stripped.queue,
                    queueIndex = stripped.queueIndex,
                    queueOrigins = stripped.origins
                )
            } else {
                cur.copy(autoplayEnabled = true)
            }
        }
        persistCurrentSessionNow()
        if (enabled) {
            maybeTopUpAutoplayFromSuggestions()
        }
        invalidatePreloadIfUpcomingChanged()
    }

    fun refreshSuggestions() {
        val state = _uiState.value
        val item = state.currentItem ?: return
        if (item.isPlaylist) return
        startSuggestionsAndAutoplayFetch(item, state.playbackMode, playGeneration.get())
    }

    fun playQueueIndex(index: Int) {
        val state = _uiState.value
        val target = state.queue.getOrNull(index) ?: return
        playItem(
            item = target,
            preferredMode = state.playbackMode,
            queue = state.queue,
            startIndex = index,
            queueOrigins = state.queueOrigins,
            transitionDirection = if (index < state.queueIndex) -1 else 1
        )
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val state = _uiState.value
        if (state.isQueueLocked) return
        val result = QueueEditor.moveItem(
            queue = state.queue,
            currentIndex = state.queueIndex,
            fromIndex = fromIndex,
            toIndex = toIndex,
            origins = state.queueOrigins
        ) ?: return
        _uiState.update {
            it.copy(
                queue = result.queue,
                queueIndex = result.queueIndex,
                queueOrigins = result.origins
            )
        }
        pendingShuffleNextIndex = null
        persistCurrentSessionNow()
        invalidatePreloadIfUpcomingChanged()
    }

    fun removeQueueItem(index: Int) {
        val state = _uiState.value
        if (state.isQueueLocked) return
        val result = QueueEditor.removeItem(
            queue = state.queue,
            currentIndex = state.queueIndex,
            removeIndex = index,
            origins = state.queueOrigins
        ) ?: return
        if (result.activeItemChanged) {
            val nextTarget = result.queue.getOrNull(result.queueIndex) ?: return
            playItem(
                item = nextTarget,
                preferredMode = state.playbackMode,
                queue = result.queue,
                startIndex = result.queueIndex,
                queueOrigins = result.origins
            )
        } else {
            _uiState.update {
                it.copy(
                    queue = result.queue,
                    queueIndex = result.queueIndex,
                    queueOrigins = result.origins
                )
            }
            pendingShuffleNextIndex = null
            persistCurrentSessionNow()
            maybeTopUpAutoplayFromSuggestions()
            invalidatePreloadIfUpcomingChanged()
        }
    }

    fun retryLyrics() {
        val item = _uiState.value.currentItem ?: return
        startLyricsFetch(item, forceRefresh = true)
    }

    fun loadLyricsCandidates(customQuery: String? = null) {
        val item = _uiState.value.currentItem ?: return
        lyricsCandidatesJob?.cancel()
        _uiState.update { it.copy(isLoadingLyricsCandidates = true) }
        lyricsCandidatesJob = scope.launch {
            val settings = settingsRepository.current()
            val list = runCatching {
                lyricsRepository.fetchAllLyricsCandidates(
                    item = item,
                    language = settings.language,
                    cookieHeader = settings.googleCookieHeader,
                    customQuery = customQuery?.trim()?.takeIf { it.isNotEmpty() },
                    maxPerProvider = 4,
                    musixmatchApiKey = settings.musixmatchApiKey
                )
            }.getOrDefault(emptyList())
            _uiState.update { cur ->
                if (cur.currentItem?.id == item.id) {
                    cur.copy(lyricsCandidates = list, isLoadingLyricsCandidates = false)
                } else cur
            }
        }
    }

    fun selectLyricsCandidate(candidate: LyricsCandidate) {
        val item = _uiState.value.currentItem ?: return
        scope.launch {
            val chosen = runCatching {
                lyricsRepository.selectLyricsCandidate(item.id, candidate)
            }.getOrNull() ?: return@launch
            _uiState.update { cur ->
                if (cur.currentItem?.id == item.id) {
                    cur.copy(lyrics = chosen, isLoadingLyrics = false)
                } else cur
            }
        }
    }

    fun loadCounterpartCandidates(targetMode: PlaybackMode, customQuery: String? = null) {
        val item = _uiState.value.currentItem ?: return
        counterpartCandidatesJob?.cancel()
        _uiState.update { cur ->
            if (cur.currentItem?.id == item.id) {
                cur.copy(
                    counterpartSearchTargetMode = targetMode,
                    isLoadingCounterpartCandidates = true,
                    counterpartCandidates = emptyList()
                )
            } else {
                cur
            }
        }
        counterpartCandidatesJob = scope.launch {
            val settings = settingsRepository.current()
            val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                settings.googleCookieHeader,
                settings.privateBrowsingEnabled
            )
            val query = customQuery?.trim()?.takeIf { it.isNotEmpty() }
                ?: CounterpartOverridePolicy.buildManualSearchQuery(item, targetMode)
            val candidates = runCatching {
                innertubeClient.searchCounterpartCandidates(
                    query = query,
                    targetMode = targetMode,
                    language = settings.language,
                    cookieHeader = effectiveCookie
                )
            }.getOrDefault(emptyList())
            _uiState.update { cur ->
                if (cur.currentItem?.id == item.id && cur.counterpartSearchTargetMode == targetMode) {
                    cur.copy(
                        counterpartCandidates = candidates,
                        isLoadingCounterpartCandidates = false
                    )
                } else {
                    cur
                }
            }
        }
    }

    fun selectManualCounterpart(targetMode: PlaybackMode, candidate: MediaItem) {
        if (candidate.id.isBlank() || candidate.isPlaylist) return
        val state = _uiState.value
        val item = state.currentItem ?: return
        val token = playGeneration.get()
        val resumePos = activeDeck.currentPosition.coerceAtLeast(0L)
        if (state.playbackMode == PlaybackMode.VIDEO) {
            saveCurrentVideoWatchProgress(positionOverrideMs = resumePos)
        }
        val shouldPlay = activeDeck.playWhenReady || state.isPlaying

        loadJob?.cancel()
        counterpartJob?.cancel()
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        failedPreloadKey = null
        pendingShuffleNextIndex = null
        streamRetryCount = 0

        loadJob = scope.launch {
            try {
                val existingOverride = withContext(Dispatchers.IO) {
                    database.getCounterpartOverrideSync(item.id)
                }
                val updatedOverride = CounterpartOverridePolicy.buildUpdatedOverride(
                    existing = existingOverride,
                    mediaId = item.id,
                    targetMode = targetMode,
                    candidate = candidate
                )
                withContext(Dispatchers.IO) {
                    database.upsertCounterpartOverride(updatedOverride)
                    val existingOnCandidate = database.getCounterpartOverrideSync(candidate.id)
                    CounterpartOverridePolicy.buildReciprocalOverrideIfEligible(
                        sourceItem = item,
                        targetMode = targetMode,
                        candidate = candidate,
                        existingOnCandidate = existingOnCandidate
                    )?.let { reciprocal ->
                        database.upsertCounterpartOverride(reciprocal)
                    }
                }
                if (token != playGeneration.get()) return@launch

                val updatedItem = CounterpartOverridePolicy.applyOverride(item, updatedOverride)
                if (targetMode == PlaybackMode.AUDIO) {
                    cachedAudioInfo = null
                } else {
                    cachedVideoInfo = null
                }

                val localVideoId = updatedOverride.videoId?.takeIf { it.isNotBlank() } ?: updatedItem.id
                val localAudioId = updatedOverride.audioId?.takeIf { it.isNotBlank() } ?: updatedItem.id
                val downloadedVideo = withContext(Dispatchers.IO) { database.getDownloadedMediaSync(localVideoId) }
                val downloadedAudio = if (localAudioId == localVideoId) {
                    downloadedVideo
                } else {
                    withContext(Dispatchers.IO) { database.getDownloadedMediaSync(localAudioId) }
                }
                val hasLocalVideo = downloadedVideo?.hasVideo == true && withContext(Dispatchers.IO) {
                    storageManager.exists(downloadedVideo.videoUri)
                }
                val hasLocalAudio = downloadedAudio?.hasAudio == true && withContext(Dispatchers.IO) {
                    storageManager.exists(downloadedAudio.audioUri)
                }
                val localUri = when (targetMode) {
                    PlaybackMode.VIDEO -> downloadedVideo?.videoUri?.takeIf { hasLocalVideo }
                    PlaybackMode.AUDIO -> downloadedAudio?.audioUri?.takeIf { hasLocalAudio }
                }

                val nextThumb = computeDisplayThumbnail(updatedItem, targetMode)
                _uiState.update { cur ->
                    if (token != playGeneration.get() || cur.currentItem?.id != item.id) {
                        cur
                    } else {
                        val updatedQueue = if (cur.queueIndex in cur.queue.indices && cur.queue[cur.queueIndex].id == updatedItem.id) {
                            cur.queue.toMutableList().apply { this[cur.queueIndex] = updatedItem }
                        } else {
                            cur.queue
                        }
                        cur.copy(
                            currentItem = updatedItem,
                            queue = updatedQueue,
                            playbackMode = targetMode,
                            hasLocalVideo = hasLocalVideo,
                            hasLocalAudio = hasLocalAudio,
                            hasManualVideoCounterpart = updatedOverride.hasVideoOverride,
                            hasManualAudioCounterpart = updatedOverride.hasAudioOverride,
                            displayThumbnailUrl = nextThumb,
                            isResolvingCounterpart = false,
                            isOffline = !localUri.isNullOrBlank(),
                            isLoadingStream = localUri.isNullOrBlank(),
                            errorMessage = null
                        )
                    }
                }
                if (token != playGeneration.get()) return@launch

                publishMediaMetadata(updatedItem, nextThumb, token)
                if (!localUri.isNullOrBlank()) {
                    prepareLocalUri(
                        item = updatedItem,
                        uri = Uri.parse(localUri),
                        startPositionMs = resumePos,
                        autoPlay = shouldPlay,
                        displayThumb = nextThumb
                    )
                    _uiState.update { cur ->
                        if (token != playGeneration.get() || cur.currentItem?.id != item.id) cur
                        else cur.copy(isOffline = true, isLoadingStream = false)
                    }
                } else {
                    loadOnlineAndPlay(
                        item = updatedItem,
                        mode = targetMode,
                        startPositionMs = resumePos,
                        autoPlay = shouldPlay,
                        requestedHeight = state.selectedVideoHeight,
                        requestedAudioLang = state.selectedAudioLanguage,
                        expectedPlayToken = token
                    )
                }
                persistCurrentSessionNow(positionOverrideMs = resumePos)
                logger.info("PlayerController", "Manual $targetMode counterpart linked for ${item.id} -> ${candidate.id}")
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                logger.error("PlayerController", "Manual counterpart selection failed for ${item.id}", t)
                _uiState.update { cur ->
                    if (token != playGeneration.get() || cur.currentItem?.id != item.id) cur
                    else cur.copy(
                        isLoadingStream = false,
                        isResolvingCounterpart = false,
                        errorMessage = t.message ?: "Failed to switch counterpart"
                    )
                }
            }
        }
    }

    fun resetManualCounterpart(targetMode: PlaybackMode) {
        val state = _uiState.value
        val item = state.currentItem ?: return
        val token = playGeneration.get()
        val resumePos = activeDeck.currentPosition.coerceAtLeast(0L)
        if (state.playbackMode == PlaybackMode.VIDEO) {
            saveCurrentVideoWatchProgress(positionOverrideMs = resumePos)
        }
        val shouldPlay = activeDeck.playWhenReady || state.isPlaying
        val reloadActiveStream = state.playbackMode == targetMode

        loadJob?.cancel()
        counterpartJob?.cancel()
        if (reloadActiveStream) {
            finishOutgoingFadeImmediately()
            clearPreload(stopStandbyDeck = true)
            failedPreloadKey = null
            pendingShuffleNextIndex = null
            streamRetryCount = 0
        }

        _uiState.update { cur ->
            if (cur.currentItem?.id != item.id) cur
            else cur.copy(
                isResolvingCounterpart = true,
                isLoadingStream = reloadActiveStream || cur.isLoadingStream,
                errorMessage = null
            )
        }

        loadJob = scope.launch {
            try {
                val settings = settingsRepository.current()
                val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                    settings.googleCookieHeader,
                    settings.privateBrowsingEnabled
                )
                withContext(Dispatchers.IO) {
                    val oldOverride = database.getCounterpartOverrideSync(item.id)
                    database.clearCounterpartOverride(item.id, targetMode)
                    val oldPairedId = if (targetMode == PlaybackMode.AUDIO) oldOverride?.audioId else oldOverride?.videoId
                    if (!oldPairedId.isNullOrBlank()) {
                        val reciprocalExisting = database.getCounterpartOverrideSync(oldPairedId)
                        val oppositeSide = if (targetMode == PlaybackMode.AUDIO) PlaybackMode.VIDEO else PlaybackMode.AUDIO
                        val reciprocalMatchesSource = if (oppositeSide == PlaybackMode.VIDEO) {
                            reciprocalExisting?.videoId == item.id
                        } else {
                            reciprocalExisting?.audioId == item.id
                        }
                        if (reciprocalMatchesSource) {
                            database.clearCounterpartOverride(oldPairedId, oppositeSide)
                        }
                    }
                    innertubeClient.clearCounterpartCache(item.id)
                    if (!oldPairedId.isNullOrBlank()) {
                        innertubeClient.clearCounterpartCache(oldPairedId)
                    }
                }
                if (token != playGeneration.get()) return@launch

                if (targetMode == PlaybackMode.AUDIO) {
                    cachedAudioInfo = null
                } else {
                    cachedVideoInfo = null
                }

                val clearedItem = CounterpartOverridePolicy.clearItemSideForReset(item, targetMode)
                val match = runCatching {
                    innertubeClient.resolveCounterparts(clearedItem, settings.language, effectiveCookie)
                }.getOrNull()
                val remainingOverride = withContext(Dispatchers.IO) {
                    database.getCounterpartOverrideSync(item.id)
                }
                val resolvedItem = CounterpartOverridePolicy.mergeAutomaticMatch(clearedItem, match, remainingOverride)
                if (token != playGeneration.get()) return@launch

                val localVideoId = remainingOverride?.videoId?.takeIf { it.isNotBlank() } ?: resolvedItem.id
                val localAudioId = remainingOverride?.audioId?.takeIf { it.isNotBlank() } ?: resolvedItem.id
                val downloadedVideo = withContext(Dispatchers.IO) { database.getDownloadedMediaSync(localVideoId) }
                val downloadedAudio = if (localAudioId == localVideoId) {
                    downloadedVideo
                } else {
                    withContext(Dispatchers.IO) { database.getDownloadedMediaSync(localAudioId) }
                }
                val hasLocalVideo = downloadedVideo?.hasVideo == true && withContext(Dispatchers.IO) {
                    storageManager.exists(downloadedVideo.videoUri)
                }
                val hasLocalAudio = downloadedAudio?.hasAudio == true && withContext(Dispatchers.IO) {
                    storageManager.exists(downloadedAudio.audioUri)
                }
                val activeThumb = computeDisplayThumbnail(resolvedItem, state.playbackMode)

                _uiState.update { cur ->
                    if (token != playGeneration.get() || cur.currentItem?.id != item.id) {
                        cur
                    } else {
                        val updatedQueue = if (cur.queueIndex in cur.queue.indices && cur.queue[cur.queueIndex].id == resolvedItem.id) {
                            cur.queue.toMutableList().apply { this[cur.queueIndex] = resolvedItem }
                        } else {
                            cur.queue
                        }
                        cur.copy(
                            currentItem = resolvedItem,
                            queue = updatedQueue,
                            hasLocalVideo = hasLocalVideo,
                            hasLocalAudio = hasLocalAudio,
                            hasManualVideoCounterpart = remainingOverride?.hasVideoOverride == true,
                            hasManualAudioCounterpart = remainingOverride?.hasAudioOverride == true,
                            displayThumbnailUrl = activeThumb,
                            isResolvingCounterpart = false
                        )
                    }
                }
                publishMediaMetadata(resolvedItem, activeThumb, token)

                if (reloadActiveStream) {
                    val localUri = when (targetMode) {
                        PlaybackMode.VIDEO -> downloadedVideo?.videoUri?.takeIf { hasLocalVideo }
                        PlaybackMode.AUDIO -> downloadedAudio?.audioUri?.takeIf { hasLocalAudio }
                    }
                    if (!localUri.isNullOrBlank()) {
                        prepareLocalUri(
                            item = resolvedItem,
                            uri = Uri.parse(localUri),
                            startPositionMs = resumePos,
                            autoPlay = shouldPlay,
                            displayThumb = activeThumb
                        )
                        _uiState.update { cur ->
                            if (token != playGeneration.get() || cur.currentItem?.id != item.id) cur
                            else cur.copy(isOffline = true, isLoadingStream = false)
                        }
                    } else {
                        loadOnlineAndPlay(
                            item = resolvedItem,
                            mode = targetMode,
                            startPositionMs = resumePos,
                            autoPlay = shouldPlay,
                            requestedHeight = state.selectedVideoHeight,
                            requestedAudioLang = state.selectedAudioLanguage,
                            expectedPlayToken = token
                        )
                    }
                    persistCurrentSessionNow(positionOverrideMs = resumePos)
                }
                logger.info("PlayerController", "Reset manual $targetMode counterpart for ${item.id}")
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                logger.error("PlayerController", "Reset manual counterpart failed for ${item.id}", t)
                _uiState.update { cur ->
                    if (token != playGeneration.get() || cur.currentItem?.id != item.id) cur
                    else cur.copy(
                        isLoadingStream = false,
                        isResolvingCounterpart = false,
                        errorMessage = t.message ?: "Failed to reset counterpart"
                    )
                }
            }
        }
    }

    fun setLikeRating(
        requested: LikeRating,
        onResult: (ok: Boolean, applied: LikeRating, needsSignIn: Boolean) -> Unit = { _, _, _ -> }
    ) {
        val state = _uiState.value
        val item = state.currentItem ?: return
        val previous = state.likeRating
        val nextRating = if (previous == requested) LikeRating.INDIFFERENT else requested
        scope.launch {
            val settings = settingsRepository.current()
            val cookie = settings.googleCookieHeader
            if (cookie.isNullOrBlank()) {
                onResult(false, previous, true)
                return@launch
            }
            _uiState.update { it.copy(likeRating = nextRating, isUpdatingLike = true) }
            val targetId = if (state.playbackMode == PlaybackMode.AUDIO) {
                item.counterpartAudioId ?: item.id
            } else {
                item.counterpartVideoId ?: item.id
            }
            val ok = innertubeClient.rateVideo(
                videoId = targetId,
                rating = nextRating,
                mode = item.contentMode,
                cookieHeader = cookie
            )
            _uiState.update { cur ->
                if (cur.currentItem?.id == item.id) {
                    cur.copy(
                        likeRating = if (ok) nextRating else previous,
                        isUpdatingLike = false
                    )
                } else cur
            }
            onResult(ok, if (ok) nextRating else previous, false)
        }
    }

    fun playNextInQueue(items: List<MediaItem>) {
        val normalized = items.filter { it.id.isNotBlank() && !it.isPlaylist }.map { m ->
            m.copy(thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(m.thumbnailUrl, m.id))
        }
        if (normalized.isEmpty()) return
        val state = _uiState.value
        if (state.currentItem == null || state.queue.isEmpty()) {
            playItem(
                item = normalized.first(),
                queue = normalized,
                startIndex = 0,
                queueOrigins = List(normalized.size) { QueueOrigin.USER_QUEUED }
            )
            return
        }
        val res = QueueEditor.insertNext(
            queue = state.queue,
            currentIndex = state.queueIndex,
            itemsToInsert = normalized,
            origins = state.queueOrigins,
            addedOrigin = QueueOrigin.USER_QUEUED
        )
        _uiState.update {
            it.copy(
                queue = res.queue,
                queueIndex = res.queueIndex,
                queueOrigins = res.origins
            )
        }
        pendingShuffleNextIndex = null
        persistCurrentSessionNow()
        invalidatePreloadIfUpcomingChanged()
    }

    fun addToQueue(items: List<MediaItem>) {
        val normalized = items.filter { it.id.isNotBlank() && !it.isPlaylist }.map { m ->
            m.copy(thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(m.thumbnailUrl, m.id))
        }
        if (normalized.isEmpty()) return
        val state = _uiState.value
        if (state.currentItem == null || state.queue.isEmpty()) {
            playItem(
                item = normalized.first(),
                queue = normalized,
                startIndex = 0,
                queueOrigins = List(normalized.size) { QueueOrigin.USER_QUEUED }
            )
            return
        }
        val res = QueueEditor.insertUserQueued(
            queue = state.queue,
            currentIndex = state.queueIndex,
            itemsToInsert = normalized,
            origins = state.queueOrigins
        )
        _uiState.update {
            it.copy(
                queue = res.queue,
                queueIndex = res.queueIndex,
                queueOrigins = res.origins
            )
        }
        pendingShuffleNextIndex = null
        persistCurrentSessionNow()
        invalidatePreloadIfUpcomingChanged()
    }

    private fun resolveSuggestionContentMode(item: MediaItem, mode: PlaybackMode): ContentMode {
        return if (
            item.contentMode == ContentMode.YOUTUBE_MUSIC ||
            item.mediaKind == MediaKind.SONG ||
            (mode == PlaybackMode.AUDIO && !item.counterpartAudioId.isNullOrBlank())
        ) {
            ContentMode.YOUTUBE_MUSIC
        } else {
            ContentMode.YOUTUBE
        }
    }

    private fun maybeTopUpAutoplayFromSuggestions() {
        val state = _uiState.value
        val curItem = state.currentItem
        if (!state.autoplayEnabled || curItem == null || curItem.isPlaylist || state.queue.isEmpty()) return
        val remainingAfter = state.queue.lastIndex - state.queueIndex
        if (remainingAfter > 3) return
        if (state.suggestions.isEmpty()) {
            refreshSuggestions()
            return
        }
        val appended = QueueEditor.appendAutoplay(
            queue = state.queue,
            currentIndex = state.queueIndex,
            candidates = state.suggestions,
            origins = state.queueOrigins,
            maxToAdd = 8
        )
        if (appended.queue.size > state.queue.size) {
            _uiState.update { cur ->
                if (cur.currentItem?.id != curItem.id) cur
                else cur.copy(
                    queue = appended.queue,
                    queueIndex = appended.queueIndex,
                    queueOrigins = appended.origins
                )
            }
            persistCurrentSessionNow()
        }
    }

    private fun startSuggestionsAndAutoplayFetch(
        item: MediaItem,
        mode: PlaybackMode,
        playToken: Long
    ) {
        suggestionsJob?.cancel()
        suggestionsMoreJob?.cancel()
        triedSuggestionSeeds.clear()
        val snapshot = _uiState.value
        val needsAutoplayTopUp = snapshot.autoplayEnabled &&
            (snapshot.queue.lastIndex - snapshot.queueIndex) <= 3
        _uiState.update { cur ->
            if (cur.currentItem?.id != item.id) cur
            else cur.copy(
                isLoadingSuggestions = true,
                isLoadingMoreSuggestions = false,
                canLoadMoreSuggestions = true,
                isLoadingAutoplay = needsAutoplayTopUp
            )
        }

        suggestionsJob = scope.launch {
            try {
                val settings = settingsRepository.current()
                val targetContentMode = resolveSuggestionContentMode(item, mode)
                val seedId = if (targetContentMode == ContentMode.YOUTUBE_MUSIC) {
                    item.counterpartAudioId ?: item.id
                } else {
                    item.counterpartVideoId ?: item.id
                }
                triedSuggestionSeeds.add(item.id)
                triedSuggestionSeeds.add(seedId)
                val cookieForMode = if (settings.privateBrowsingEnabled) {
                    null
                } else when (settings.recommendationMode) {
                    RecommendationMode.LOCAL_OFFLINE -> null
                    RecommendationMode.ONLINE_GOOGLE, RecommendationMode.BOTH -> settings.googleCookieHeader
                }

                val results = mutableListOf<MediaItem>()
                val seen = hashSetOf(item.id, seedId)

                val primary = runCatching {
                    innertubeClient.fetchRelatedItems(
                        videoId = seedId,
                        mode = targetContentMode,
                        language = settings.language,
                        cookieHeader = cookieForMode,
                        limit = 18
                    )
                }.getOrDefault(emptyList())
                primary.forEach { rel ->
                    if (!UrlParser.isPlaylistMediaItem(rel) && rel.id.isNotBlank() && seen.add(rel.id)) {
                        results.add(rel)
                    }
                }

                if (results.isEmpty() && targetContentMode == ContentMode.YOUTUBE_MUSIC) {
                    val fallbackYt = runCatching {
                        innertubeClient.fetchRelatedItems(
                            videoId = item.id,
                            mode = ContentMode.YOUTUBE,
                            language = settings.language,
                            cookieHeader = cookieForMode,
                            limit = 16
                        )
                    }.getOrDefault(emptyList())
                    fallbackYt.forEach { rel ->
                        if (!UrlParser.isPlaylistMediaItem(rel) && rel.id.isNotBlank() && seen.add(rel.id)) {
                            results.add(rel)
                        }
                    }
                }

                if (settings.recommendationMode == RecommendationMode.BOTH && results.size < 10) {
                    val localSeed = database.history.value
                        .firstOrNull { it.contentMode == targetContentMode && it.mediaId !in seen && !UrlParser.isProbablePlaylistId(it.mediaId) }
                        ?: database.history.value.firstOrNull { it.mediaId !in seen && !UrlParser.isProbablePlaylistId(it.mediaId) }
                    if (localSeed != null) {
                        triedSuggestionSeeds.add(localSeed.mediaId)
                        val historyRelated = runCatching {
                            innertubeClient.fetchRelatedItems(
                                videoId = localSeed.mediaId,
                                mode = targetContentMode,
                                language = settings.language,
                                cookieHeader = null,
                                limit = 10
                            )
                        }.getOrDefault(emptyList())
                        historyRelated.forEach { rel ->
                            if (!UrlParser.isPlaylistMediaItem(rel) && rel.id.isNotBlank() && seen.add(rel.id)) {
                                results.add(rel)
                            }
                        }
                    }
                }

                if (results.isEmpty()) {
                    database.downloads.value
                        .sortedByDescending { it.downloadedAt }
                        .filter {
                            if (targetContentMode == ContentMode.YOUTUBE_MUSIC) it.hasAudio else (it.hasVideo || it.hasAudio)
                        }
                        .map { it.toMediaItem() }
                        .forEach { dl ->
                            if (dl.id.isNotBlank() && seen.add(dl.id)) {
                                results.add(dl)
                            }
                        }
                    database.history.value
                        .filter { it.contentMode == targetContentMode }
                        .map { it.toMediaItem() }
                        .forEach { hist ->
                            if (!UrlParser.isPlaylistMediaItem(hist) && hist.id.isNotBlank() && seen.add(hist.id)) {
                                results.add(hist)
                            }
                        }
                }

                val normalizedSuggestions = results.map { rel ->
                    rel.copy(thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(rel.thumbnailUrl, rel.id))
                }.take(20)

                if (playToken != playGeneration.get()) return@launch

                var appendedToQueue = false
                _uiState.update { cur ->
                    if (playToken != playGeneration.get() || cur.currentItem?.id != item.id) {
                        return@update cur
                    }
                    val remainingAfter = cur.queue.lastIndex - cur.queueIndex
                    val shouldAutoAppend = cur.autoplayEnabled && remainingAfter <= 3 && normalizedSuggestions.isNotEmpty()
                    val base = cur.copy(
                        suggestions = normalizedSuggestions,
                        isLoadingSuggestions = false,
                        isLoadingMoreSuggestions = false,
                        canLoadMoreSuggestions = normalizedSuggestions.isNotEmpty() || database.history.value.any {
                            it.mediaId !in triedSuggestionSeeds && !UrlParser.isProbablePlaylistId(it.mediaId)
                        },
                        isLoadingAutoplay = false
                    )
                    if (shouldAutoAppend) {
                        val res = QueueEditor.appendAutoplay(
                            queue = cur.queue,
                            currentIndex = cur.queueIndex,
                            candidates = normalizedSuggestions,
                            origins = cur.queueOrigins,
                            maxToAdd = 8
                        )
                        if (res.queue.size > cur.queue.size) {
                            appendedToQueue = true
                            base.copy(
                                queue = res.queue,
                                queueIndex = res.queueIndex,
                                queueOrigins = res.origins
                            )
                        } else {
                            base
                        }
                    } else {
                        base
                    }
                }
                if (appendedToQueue) {
                    persistCurrentSessionNow()
                    invalidatePreloadIfUpcomingChanged()
                }
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                logger.warn("PlayerController", "Failed to load suggestions for ${item.id}", t)
                _uiState.update { cur ->
                    if (cur.currentItem?.id == item.id) {
                        cur.copy(isLoadingSuggestions = false, isLoadingMoreSuggestions = false, isLoadingAutoplay = false)
                    } else {
                        cur
                    }
                }
            }
        }
    }

    fun loadMoreSuggestions() {
        val snapshot = _uiState.value
        val item = snapshot.currentItem ?: return
        if (UrlParser.isPlaylistMediaItem(item) ||
            snapshot.isLoadingSuggestions ||
            snapshot.isLoadingMoreSuggestions ||
            !snapshot.canLoadMoreSuggestions
        ) {
            return
        }
        val playToken = playGeneration.get()
        val targetContentMode = resolveSuggestionContentMode(item, snapshot.playbackMode)

        fun collectCandidateSeeds(suggestions: List<MediaItem>): List<String> {
            val fromSuggestions = suggestions.asReversed().map { it.id }
            val fromHistorySameMode = database.history.value
                .filter { it.contentMode == targetContentMode }
                .map { it.mediaId }
            val fromHistoryOther = database.history.value.map { it.mediaId }
            return (fromSuggestions + fromHistorySameMode + fromHistoryOther)
                .distinct()
                .filter { it.isNotBlank() && it !in triedSuggestionSeeds && !UrlParser.isProbablePlaylistId(it) }
        }

        val initialSeeds = collectCandidateSeeds(snapshot.suggestions)
        if (initialSeeds.isEmpty()) {
            _uiState.update { cur ->
                if (cur.currentItem?.id == item.id) cur.copy(canLoadMoreSuggestions = false) else cur
            }
            return
        }

        _uiState.update { cur ->
            if (cur.currentItem?.id != item.id) cur
            else cur.copy(isLoadingMoreSuggestions = true)
        }

        suggestionsMoreJob?.cancel()
        suggestionsMoreJob = scope.launch {
            try {
                val settings = settingsRepository.current()
                val cookieForMode = if (settings.privateBrowsingEnabled) {
                    null
                } else when (settings.recommendationMode) {
                    RecommendationMode.LOCAL_OFFLINE -> null
                    RecommendationMode.ONLINE_GOOGLE, RecommendationMode.BOTH -> settings.googleCookieHeader
                }

                val existingIds = (_uiState.value.suggestions.map { it.id } + item.id).toHashSet()
                val appended = mutableListOf<MediaItem>()
                var attempts = 0
                val seedsQueue = ArrayDeque(initialSeeds)
                while (seedsQueue.isNotEmpty() && attempts < 3 && appended.size < 18) {
                    val seed = seedsQueue.removeFirst()
                    if (!triedSuggestionSeeds.add(seed)) continue
                    attempts++
                    val fetched = runCatching {
                        innertubeClient.fetchRelatedItems(
                            videoId = seed,
                            mode = targetContentMode,
                            language = settings.language,
                            cookieHeader = cookieForMode,
                            limit = 18
                        )
                    }.getOrDefault(emptyList())
                    fetched.forEach { rel ->
                        if (!UrlParser.isPlaylistMediaItem(rel) &&
                            rel.id.isNotBlank() &&
                            existingIds.add(rel.id)
                        ) {
                            appended.add(
                                rel.copy(
                                    thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(rel.thumbnailUrl, rel.id)
                                )
                            )
                        }
                    }
                }

                if (playToken != playGeneration.get()) return@launch
                var appendedToQueue = false
                _uiState.update { cur ->
                    if (playToken != playGeneration.get() || cur.currentItem?.id != item.id) {
                        return@update cur
                    }
                    val merged = if (appended.isEmpty()) {
                        cur.suggestions
                    } else {
                        val curSeen = cur.suggestions.mapTo(HashSet()) { it.id }
                        cur.suggestions + appended.filter { curSeen.add(it.id) }
                    }
                    val stillHasSeeds = collectCandidateSeeds(merged).isNotEmpty()
                    val base = cur.copy(
                        suggestions = merged,
                        isLoadingMoreSuggestions = false,
                        canLoadMoreSuggestions = stillHasSeeds
                    )
                    val remainingAfter = cur.queue.lastIndex - cur.queueIndex
                    if (cur.autoplayEnabled && remainingAfter <= 3 && appended.isNotEmpty()) {
                        val res = QueueEditor.appendAutoplay(
                            queue = cur.queue,
                            currentIndex = cur.queueIndex,
                            candidates = appended,
                            origins = cur.queueOrigins,
                            maxToAdd = 8
                        )
                        if (res.queue.size > cur.queue.size) {
                            appendedToQueue = true
                            base.copy(
                                queue = res.queue,
                                queueIndex = res.queueIndex,
                                queueOrigins = res.origins
                            )
                        } else {
                            base
                        }
                    } else {
                        base
                    }
                }
                if (appendedToQueue) {
                    persistCurrentSessionNow()
                    invalidatePreloadIfUpcomingChanged()
                }
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                logger.warn("PlayerController", "Failed to load more suggestions for ${item.id}", t)
                _uiState.update { cur ->
                    if (cur.currentItem?.id == item.id) {
                        cur.copy(isLoadingMoreSuggestions = false)
                    } else {
                        cur
                    }
                }
            }
        }
    }

    fun selectSubtitleTrack(languageCode: String?) {
        val item = _uiState.value.currentItem ?: return
        subtitleJob?.cancel()
        if (languageCode.isNullOrBlank()) {
            activeSubtitleCues = emptyList()
            _uiState.update {
                it.copy(selectedSubtitleLang = null, currentSubtitleText = null)
            }
            return
        }

        _uiState.update { it.copy(selectedSubtitleLang = languageCode, currentSubtitleText = null) }
        subtitleJob = scope.launch {
            val offlineCues = database.getSavedSubtitleCues(item.id, languageCode)
            val cues = if (offlineCues.isNotEmpty()) {
                offlineCues
            } else {
                val track = _uiState.value.availableSubtitles
                    .firstOrNull { it.languageCode == languageCode }
                    ?: return@launch
                innertubeClient.fetchSubtitleCues(track)
            }
            if (_uiState.value.currentItem?.id == item.id && _uiState.value.selectedSubtitleLang == languageCode) {
                activeSubtitleCues = cues
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                _uiState.update {
                    it.copy(currentSubtitleText = SubtitleParser.findActiveCueText(cues, pos))
                }
            }
        }
    }

    private fun startLyricsFetch(item: MediaItem, forceRefresh: Boolean = false) {
        lyricsJob?.cancel()
        _uiState.update {
            if (it.currentItem?.id == item.id) it.copy(isLoadingLyrics = true) else it
        }
        lyricsJob = scope.launch {
            val settings = settingsRepository.current()
            val fetched = runCatching {
                lyricsRepository.getLyrics(
                    item = item,
                    language = settings.language,
                    cookieHeader = settings.googleCookieHeader,
                    forceRefresh = forceRefresh,
                    musixmatchApiKey = settings.musixmatchApiKey
                )
            }.getOrNull()
            _uiState.update { cur ->
                if (cur.currentItem?.id == item.id) {
                    cur.copy(lyrics = fetched, isLoadingLyrics = false)
                } else {
                    cur
                }
            }
        }
    }

    private fun applyHlsTrackConstraints(
        deck: ExoPlayer = activeDeck,
        mode: PlaybackMode,
        requestedHeight: Int?,
        defaultPref: String,
        requestedAudioLang: String?
    ) {
        val builder = deck.trackSelectionParameters.buildUpon()
        if (mode == PlaybackMode.AUDIO) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            builder.clearVideoSizeConstraints()
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
            val targetHeight = requestedHeight ?: defaultPref.toIntOrNull()
            if (targetHeight != null) {
                builder.setMaxVideoSize(Int.MAX_VALUE, targetHeight)
            } else if (defaultPref == "best") {
                builder.setMaxVideoSize(Int.MAX_VALUE, 1080)
            } else {
                builder.clearVideoSizeConstraints()
            }
        }
        builder.setPreferredAudioLanguage(requestedAudioLang)
        deck.trackSelectionParameters = builder.build()
    }

    private suspend fun resolveOnlineMediaForPlayback(
        item: MediaItem,
        mode: PlaybackMode,
        requestedHeight: Int?,
        requestedAudioLang: String?,
        forceRefresh: Boolean = false,
        useFallbackClients: Boolean = false,
        preferProgressiveFallback: Boolean = false,
        forceYtDlp: Boolean = false,
        cachedInfoOverride: ResolvedMediaInfo? = null,
        logStreamChoice: Boolean = true
    ): PreparedOnlineMedia {
        val settings = settingsRepository.current()
        val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
            settings.googleCookieHeader,
            settings.privateBrowsingEnabled
        )
        val cookieFile = settingsRepository.getActiveCookieFileOrNull(effectiveCookie)

        val cpAudioId = item.counterpartAudioId
        val cpVideoId = item.counterpartVideoId
        val targetId = when (mode) {
            PlaybackMode.AUDIO -> cpAudioId ?: item.id
            PlaybackMode.VIDEO -> cpVideoId ?: item.id
        }
        val targetUrl = MediaItem.buildWatchUrl(targetId, item.contentMode)

        val info = when {
            !forceRefresh && !useFallbackClients && !forceYtDlp && cachedInfoOverride?.id == targetId -> cachedInfoOverride
            !forceYtDlp && !useFallbackClients -> {
                innertubeClient.fetchPlayerStreamsFast(
                    videoId = targetId,
                    language = settings.language,
                    contentMode = item.contentMode,
                    forceRefresh = forceRefresh
                ) ?: ytDlpEngine.resolveMediaInfo(
                    url = targetUrl,
                    cookieFile = cookieFile,
                    forceRefresh = forceRefresh,
                    useFallbackClients = useFallbackClients
                )
            }
            else -> ytDlpEngine.resolveMediaInfo(
                url = targetUrl,
                cookieFile = cookieFile,
                forceRefresh = forceRefresh,
                useFallbackClients = useFallbackClients
            )
        }

        val updatedItem = item.copy(
            title = if (item.title.isBlank() || item.title == item.id) info.title.ifBlank { item.title } else item.title,
            author = item.author.ifBlank { info.author },
            album = CounterpartMatcher.sanitizeAlbumName(item.album) ?: CounterpartMatcher.sanitizeAlbumName(info.album),
            durationSeconds = item.durationSeconds ?: info.durationSeconds,
            thumbnailUrl = pickHigherResThumb(item.thumbnailUrl, info.thumbnailUrl, item.id),
            counterpartAudioId = item.counterpartAudioId ?: cpAudioId,
            counterpartVideoId = item.counterpartVideoId ?: cpVideoId
        )

        val pickedAudio = pickAudioStream(
            options = info.audioOptions,
            qualityPref = settings.previewAudioQuality,
            requestedLanguage = requestedAudioLang
        )

        val displayThumb = computeDisplayThumbnail(updatedItem, mode)
        val cachedThumbBytes = if (displayThumb.isNotBlank()) {
            synchronized(artworkCacheLock) { artworkBytesCache[displayThumb] }
        } else {
            null
        }
        val metadata = buildMediaMetadata(updatedItem, displayThumb, cachedThumbBytes)

        val useFastHls = !forceYtDlp && !info.hlsManifestUrl.isNullOrBlank()
        val mediaSource: MediaSource = if (useFastHls) {
            val hlsUrl = info.hlsManifestUrl!!
            if (logStreamChoice) {
                logger.info(
                    "PlayerController",
                    "Playing HLS $mode id=$targetId height=${requestedHeight ?: settings.previewVideoQuality} subs=${info.subtitleTracks.size}"
                )
            }
            buildHttpMediaSource(hlsUrl, "m3u8_native", info.hlsHeaders, metadata)
        } else if (mode == PlaybackMode.AUDIO) {
            val audioOpt = pickedAudio ?: info.progressiveVideoOptions.firstOrNull()?.let {
                AudioStreamOption(
                    id = it.id,
                    abrKbps = null,
                    codec = it.codec,
                    ext = it.ext,
                    protocol = it.protocol,
                    label = it.label,
                    url = it.url,
                    headers = it.headers
                )
            } ?: throw IllegalStateException("No audio stream available")

            if (logStreamChoice) {
                logger.info(
                    "PlayerController",
                    "Playing AUDIO id=${audioOpt.id} protocol=${audioOpt.protocol} ext=${audioOpt.ext} abr=${audioOpt.abrKbps}"
                )
            }
            buildHttpMediaSource(audioOpt.url, audioOpt.protocol, audioOpt.headers, metadata)
        } else {
            val pickedVideo = pickVideoStream(
                videoOnly = info.videoOptions,
                progressive = info.progressiveVideoOptions,
                requestedHeight = requestedHeight,
                defaultPref = settings.previewVideoQuality,
                preferProgressive = preferProgressiveFallback
            ) ?: throw IllegalStateException("No video stream available")

            if (logStreamChoice) {
                logger.info(
                    "PlayerController",
                    "Playing VIDEO id=${pickedVideo.id} protocol=${pickedVideo.protocol} ext=${pickedVideo.ext} height=${pickedVideo.height} hasAudio=${pickedVideo.hasAudio} audioId=${pickedAudio?.id}"
                )
            }
            if (!pickedVideo.hasAudio && pickedAudio != null) {
                val videoSrc = buildHttpMediaSource(pickedVideo.url, pickedVideo.protocol, pickedVideo.headers, metadata)
                val audioSrc = buildHttpMediaSource(pickedAudio.url, pickedAudio.protocol, pickedAudio.headers, metadata)
                MergingMediaSource(videoSrc, audioSrc)
            } else {
                buildHttpMediaSource(pickedVideo.url, pickedVideo.protocol, pickedVideo.headers, metadata)
            }
        }

        val qualities = info.distinctVideoQualities()
        val activeHeight = requestedHeight
            ?: settings.previewVideoQuality.toIntOrNull()
            ?: qualities.firstOrNull { it.height <= 1080 }?.height
            ?: qualities.firstOrNull()?.height

        return PreparedOnlineMedia(
            info = info,
            updatedItem = updatedItem,
            targetId = targetId,
            mediaSource = mediaSource,
            metadata = metadata,
            displayThumbnailUrl = displayThumb,
            useFastHls = useFastHls,
            qualities = qualities,
            activeHeight = activeHeight,
            selectedAudioLanguage = pickedAudio?.language ?: requestedAudioLang
        )
    }

    private suspend fun loadOnlineAndPlay(
        item: MediaItem,
        mode: PlaybackMode,
        startPositionMs: Long,
        autoPlay: Boolean,
        requestedHeight: Int?,
        requestedAudioLang: String?,
        forceRefresh: Boolean = false,
        useFallbackClients: Boolean = false,
        preferProgressiveFallback: Boolean = false,
        forceYtDlp: Boolean = false,
        expectedPlayToken: Long = playGeneration.get()
    ) {
        if (expectedPlayToken != playGeneration.get()) return
        val settings = settingsRepository.current()
        val latestItem = _uiState.value.currentItem?.takeIf { it.id == item.id } ?: item
        val targetIdForCache = when (mode) {
            PlaybackMode.AUDIO -> latestItem.counterpartAudioId ?: latestItem.id
            PlaybackMode.VIDEO -> latestItem.counterpartVideoId ?: latestItem.id
        }
        val cacheOverride = when {
            !forceRefresh && !useFallbackClients && !forceYtDlp && mode == PlaybackMode.AUDIO && cachedAudioInfo?.id == targetIdForCache -> cachedAudioInfo
            !forceRefresh && !useFallbackClients && !forceYtDlp && mode == PlaybackMode.VIDEO && cachedVideoInfo?.id == targetIdForCache -> cachedVideoInfo
            else -> null
        }

        val prepared = resolveOnlineMediaForPlayback(
            item = latestItem,
            mode = mode,
            requestedHeight = requestedHeight,
            requestedAudioLang = requestedAudioLang,
            forceRefresh = forceRefresh,
            useFallbackClients = useFallbackClients,
            preferProgressiveFallback = preferProgressiveFallback,
            forceYtDlp = forceYtDlp,
            cachedInfoOverride = cacheOverride,
            logStreamChoice = true
        )
        if (expectedPlayToken != playGeneration.get()) return

        if (mode == PlaybackMode.AUDIO) cachedAudioInfo = prepared.info else cachedVideoInfo = prepared.info

        val info = prepared.info
        val updatedItem = prepared.updatedItem

        // If item originally lacked real title/author (pasted link), now fetch lyrics with resolved title/author
        if (!updatedItem.isPlaylist && _uiState.value.lyrics == null &&
            (latestItem.title.isBlank() || latestItem.title == latestItem.id)
        ) {
            startLyricsFetch(updatedItem)
        }

        val infoDurMs = (info.durationSeconds ?: 0L) * 1000L
        val safeStartPositionMs = if (infoDurMs > 2500L && startPositionMs >= infoDurMs - 1500L) {
            (infoDurMs - 2000L).coerceAtLeast(0L)
        } else {
            startPositionMs.coerceAtLeast(0L)
        }

        withContext(Dispatchers.Main.immediate) {
            if (expectedPlayToken != playGeneration.get()) return@withContext
            val deck = activeDeck
            if (prepared.useFastHls) {
                applyHlsTrackConstraints(
                    deck = deck,
                    mode = mode,
                    requestedHeight = requestedHeight,
                    defaultPref = settings.previewVideoQuality,
                    requestedAudioLang = requestedAudioLang
                )
            } else {
                applyHlsTrackConstraints(deck, PlaybackMode.VIDEO, null, "best", null)
            }
            val allowPlay = if (autoPlay) requestAudioFocusIfNeeded() else false
            if (allowPlay) {
                registerNoisyReceiver()
            } else {
                unregisterNoisyReceiver()
            }
            deck.volume = (1.0f * duckVolumeMultiplier).coerceIn(0f, 1f)
            deck.setPlaybackSpeed(_uiState.value.playbackSpeed)
            deck.repeatMode = exoDeckRepeatMode(_uiState.value.repeatMode)
            deck.setMediaSource(prepared.mediaSource, safeStartPositionMs)
            activeLoadedStreamId = prepared.targetId
            deck.prepare()
            deck.playWhenReady = allowPlay
        }

        if (expectedPlayToken != playGeneration.get()) return

        _uiState.update { cur ->
            // Critical guard: never overwrite UI state if the user/queue moved to another track
            if (expectedPlayToken != playGeneration.get() || cur.currentItem?.id != item.id) {
                return@update cur
            }
            val keepSubLang = cur.selectedSubtitleLang?.takeIf { sel ->
                info.subtitleTracks.any { it.languageCode == sel }
            }
            if (keepSubLang == null && cur.selectedSubtitleLang != null) {
                activeSubtitleCues = emptyList()
            }
            // Merge with latest cur.currentItem so concurrent counterpartJob results are never overwritten
            val latestCur = cur.currentItem
            val mergedItem = latestCur.copy(
                title = if (latestCur.title.isBlank() || latestCur.title == latestCur.id) updatedItem.title else latestCur.title,
                author = latestCur.author.ifBlank { updatedItem.author },
                album = CounterpartMatcher.sanitizeAlbumName(latestCur.album) ?: CounterpartMatcher.sanitizeAlbumName(updatedItem.album),
                durationSeconds = latestCur.durationSeconds ?: updatedItem.durationSeconds,
                thumbnailUrl = pickHigherResThumb(latestCur.thumbnailUrl, info.thumbnailUrl, latestCur.id),
                counterpartAudioId = latestCur.counterpartAudioId ?: updatedItem.counterpartAudioId,
                counterpartAudioThumbnailUrl = latestCur.counterpartAudioThumbnailUrl ?: updatedItem.counterpartAudioThumbnailUrl,
                counterpartVideoId = latestCur.counterpartVideoId ?: updatedItem.counterpartVideoId,
                counterpartVideoThumbnailUrl = latestCur.counterpartVideoThumbnailUrl ?: updatedItem.counterpartVideoThumbnailUrl
            )
            val mergedThumb = computeDisplayThumbnail(mergedItem, cur.playbackMode)
            cur.copy(
                currentItem = mergedItem,
                resolvedInfo = info,
                isOffline = false,
                isLoadingStream = false,
                durationMs = (info.durationSeconds ?: mergedItem.durationSeconds ?: 0L) * 1000L,
                availableVideoQualities = prepared.qualities,
                selectedVideoHeight = prepared.activeHeight,
                availableAudioTracks = info.audioTracks,
                selectedAudioLanguage = prepared.selectedAudioLanguage,
                availableSubtitles = info.subtitleTracks,
                selectedSubtitleLang = keepSubLang,
                currentSubtitleText = if (keepSubLang != null) cur.currentSubtitleText else null,
                displayThumbnailUrl = mergedThumb,
                errorMessage = null
            )
        }
        val postState = _uiState.value
        val postItem = postState.currentItem
        if (expectedPlayToken == playGeneration.get() && postItem != null && postItem.id == item.id) {
            publishMediaMetadata(postItem, postState.displayThumbnailUrl, expectedPlayToken)
        }
    }

    private fun prepareLocalUri(
        item: MediaItem,
        uri: Uri,
        startPositionMs: Long,
        autoPlay: Boolean,
        displayThumb: String = computeDisplayThumbnail(item, _uiState.value.playbackMode)
    ) {
        val deck = activeDeck
        applyHlsTrackConstraints(deck, PlaybackMode.VIDEO, null, "best", null)
        val cachedThumbBytes = if (displayThumb.isNotBlank()) {
            synchronized(artworkCacheLock) { artworkBytesCache[displayThumb] }
        } else {
            null
        }
        val metadata = buildMediaMetadata(item, displayThumb, cachedThumbBytes)
        publishMediaMetadata(item, displayThumb)
        val mediaItem = Media3Item.Builder()
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
        val factory = DefaultDataSource.Factory(context)
        val source = ProgressiveMediaSource.Factory(factory).createMediaSource(mediaItem)
        val allowPlay = if (autoPlay) requestAudioFocusIfNeeded() else false
        if (allowPlay) {
            registerNoisyReceiver()
        } else {
            unregisterNoisyReceiver()
        }
        deck.volume = (1.0f * duckVolumeMultiplier).coerceIn(0f, 1f)
        deck.setPlaybackSpeed(_uiState.value.playbackSpeed)
        deck.repeatMode = exoDeckRepeatMode(_uiState.value.repeatMode)
        deck.setMediaSource(source, startPositionMs)
        deck.prepare()
        deck.playWhenReady = allowPlay

        scope.launch {
            val savedSubs = database.getSavedSubtitleTracks(item.id)
            if (savedSubs.isNotEmpty()) {
                _uiState.update { cur ->
                    if (cur.currentItem?.id == item.id) cur.copy(availableSubtitles = savedSubs) else cur
                }
            }
        }
    }

    private fun pickHigherResThumb(currentThumb: String, infoThumb: String, videoId: String): String {
        val normCurrent = CounterpartMatcher.normalizeHighResThumbnail(currentThumb, "")
        val normInfo = CounterpartMatcher.normalizeHighResThumbnail(infoThumb, videoId)
        val lowerCurrent = normCurrent.lowercase()
        // Never overwrite Google square album art with standard 16:9 YouTube thumbnails
        if ("googleusercontent.com" in lowerCurrent || "ggpht.com" in lowerCurrent) {
            return normCurrent
        }
        return normCurrent.ifBlank { normInfo }
    }

    private fun computeDisplayThumbnail(item: MediaItem, mode: PlaybackMode): String {
        return when (mode) {
            PlaybackMode.AUDIO -> {
                val art = item.counterpartAudioThumbnailUrl?.takeIf { it.isNotBlank() }
                    ?: item.thumbnailUrl
                CounterpartMatcher.normalizeHighResThumbnail(art, item.counterpartAudioId ?: item.id)
            }
            PlaybackMode.VIDEO -> {
                val art = item.counterpartVideoThumbnailUrl?.takeIf { it.isNotBlank() }
                    ?: item.thumbnailUrl
                CounterpartMatcher.normalizeHighResThumbnail(art, item.counterpartVideoId ?: item.id)
            }
        }
    }

    private fun buildHttpMediaSource(
        url: String,
        protocol: String,
        headers: Map<String, String>,
        metadata: MediaMetadata
    ): MediaSource {
        val safeHeaders = headers.filterKeys { key ->
            key.lowercase() !in IGNORED_HTTP_HEADERS
        }
        val httpFactory = OkHttpDataSource.Factory(okHttpClient).apply {
            if (safeHeaders.isNotEmpty()) {
                setDefaultRequestProperties(safeHeaders)
            }
        }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val mediaItem = Media3Item.Builder()
            .setUri(url)
            .setMediaMetadata(metadata)
            .build()
        val isHlsStream = protocol.contains("m3u8", ignoreCase = true) ||
            url.contains(".m3u8", ignoreCase = true) ||
            url.contains("hls_playlist", ignoreCase = true)
        return if (isHlsStream) {
            HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(mediaItem)
        } else {
            ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
        }
    }

    private fun publishMediaMetadata(
        item: MediaItem,
        displayThumb: String,
        playToken: Long = playGeneration.get()
    ) {
        val cachedBytes = if (displayThumb.isNotBlank()) {
            synchronized(artworkCacheLock) { artworkBytesCache[displayThumb] }
        } else {
            null
        }
        _currentMediaMetadata.value = buildMediaMetadata(item, displayThumb, cachedBytes)

        metadataPublishJob?.cancel()
        if (displayThumb.isBlank() || cachedBytes != null) return

        metadataPublishJob = scope.launch {
            val downloadedBytes = fetchArtworkBytes(displayThumb) ?: return@launch
            if (playToken != playGeneration.get()) return@launch
            val curState = _uiState.value
            val latestItem = curState.currentItem?.takeIf { it.id == item.id } ?: return@launch
            val latestThumb = curState.displayThumbnailUrl.ifBlank { displayThumb }
            if (latestThumb != displayThumb) return@launch
            _currentMediaMetadata.value = buildMediaMetadata(latestItem, displayThumb, downloadedBytes)
        }
    }

    suspend fun getArtworkBytes(url: String): ByteArray? = fetchArtworkBytes(url)

    private suspend fun fetchArtworkBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        synchronized(artworkCacheLock) {
            artworkBytesCache[url]?.let { return@withContext it }
        }
        runCatching {
            val rawBytes: ByteArray? = if (url.startsWith("http://", ignoreCase = true) ||
                url.startsWith("https://", ignoreCase = true)
            ) {
                val request = Request.Builder().url(url).build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.bytes()
                }
            } else {
                val uri = Uri.parse(url)
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            if (rawBytes == null || rawBytes.isEmpty()) return@runCatching null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > 1024) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@runCatching null
            try {
                val w = decoded.width
                val h = decoded.height
                val largest = maxOf(w, h)
                val scaled: Bitmap = if (largest > 512) {
                    val ratio = 512f / largest.toFloat()
                    Bitmap.createScaledBitmap(
                        decoded,
                        (w * ratio).toInt().coerceAtLeast(1),
                        (h * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    decoded
                }
                try {
                    ByteArrayOutputStream().use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                        out.toByteArray()
                    }
                } finally {
                    if (scaled !== decoded) {
                        scaled.recycle()
                    }
                }
            } finally {
                decoded.recycle()
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() }?.also { encoded ->
            synchronized(artworkCacheLock) {
                artworkBytesCache[url] = encoded
            }
        }
    }

    private fun buildMediaMetadata(
        item: MediaItem,
        displayThumb: String = item.thumbnailUrl,
        artworkBytes: ByteArray? = null
    ): MediaMetadata {
        val resolvedTitle = item.title.takeIf { it.isNotBlank() && it != item.id } ?: "VMTube"
        val resolvedArtist = item.author.takeIf { it.isNotBlank() }
        val isMusic = item.contentMode == ContentMode.YOUTUBE_MUSIC ||
            item.mediaKind == MediaKind.SONG ||
            (_uiState.value.playbackMode == PlaybackMode.AUDIO && !item.counterpartAudioId.isNullOrBlank())
        val resolvedAlbum = CounterpartMatcher.sanitizeAlbumName(item.album)
            ?: if (isMusic) resolvedArtist else null
        return MediaMetadata.Builder()
            .setTitle(resolvedTitle)
            .setDisplayTitle(resolvedTitle)
            .setArtist(resolvedArtist)
            .setAlbumArtist(resolvedArtist)
            .setSubtitle(resolvedArtist)
            .setAlbumTitle(resolvedAlbum)
            .setArtworkUri(displayThumb.takeIf { it.isNotBlank() }?.let(Uri::parse))
            .apply {
                if (artworkBytes != null && artworkBytes.isNotEmpty()) {
                    setArtworkData(artworkBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
            }
            .setMediaType(if (isMusic) MediaMetadata.MEDIA_TYPE_MUSIC else MediaMetadata.MEDIA_TYPE_VIDEO)
            .setIsPlayable(true)
            .build()
    }

    private fun pickVideoStream(
        videoOnly: List<VideoStreamOption>,
        progressive: List<VideoStreamOption>,
        requestedHeight: Int?,
        defaultPref: String,
        preferProgressive: Boolean = false
    ): VideoStreamOption? {
        val targetHeight = requestedHeight ?: defaultPref.toIntOrNull()
        val allCombined = (videoOnly + progressive).filter { it.height > 0 }
        if (allCombined.isEmpty()) return progressive.firstOrNull() ?: videoOnly.firstOrNull()

        if (preferProgressive) {
            val progDirect = progressive.filter { it.height > 0 && it.isDirectHttp }
            if (progDirect.isNotEmpty()) {
                return progDirect.maxByOrNull { it.height }
            }
            val hlsFallback = allCombined.filter { it.isHls }
            if (hlsFallback.isNotEmpty()) {
                return hlsFallback.firstOrNull { it.height <= (targetHeight ?: 1080) }
                    ?: hlsFallback.first()
            }
        }

        val directCombined = allCombined.filter { it.isDirectHttp }
        val pool = directCombined.ifEmpty { allCombined }

        if (targetHeight != null) {
            val matching = pool
                .filter { it.height <= targetHeight }
                .sortedWith(
                    compareByDescending<VideoStreamOption> { it.isDirectHttp }
                        .thenByDescending { it.height }
                        .thenBy { it.hasAudio }
                        .thenByDescending { it.fps ?: 0 }
                )
            if (matching.isNotEmpty()) return matching.first()
        }

        // Default "best": cap at 1080p for smooth mobile playback unless user specifically picked 4K/2K
        val bestPool = if (requestedHeight == null && defaultPref == "best") {
            pool.filter { it.height <= 1080 }.ifEmpty { pool }
        } else {
            pool
        }
        return bestPool.maxWithOrNull(
            compareBy<VideoStreamOption> { it.isDirectHttp }
                .thenBy { it.height }
                .thenBy { it.fps ?: 0 }
        )
    }

    private fun pickAudioStream(
        options: List<AudioStreamOption>,
        qualityPref: String,
        requestedLanguage: String?
    ): AudioStreamOption? {
        if (options.isEmpty()) return null
        val directPool = options.filter { it.isDirectHttp }.ifEmpty { options }
        val langPool = if (!requestedLanguage.isNullOrBlank()) {
            directPool.filter {
                it.language.equals(requestedLanguage, ignoreCase = true) ||
                    it.language?.startsWith(requestedLanguage, ignoreCase = true) == true
            }.ifEmpty { directPool }
        } else {
            val defaultLang = directPool.filter { it.isDefaultAudio }
            defaultLang.ifEmpty { directPool }
        }
        val sorted = langPool.sortedByDescending { it.abrKbps ?: 0 }
        return when (qualityPref.lowercase()) {
            "low" -> sorted.lastOrNull()
            "medium" -> sorted[sorted.size / 2]
            else -> sorted.firstOrNull()
        }
    }

    companion object {
        private val IGNORED_HTTP_HEADERS = setOf(
            "host",
            "range",
            "connection",
            "accept-encoding",
            "content-length",
            "transfer-encoding"
        )
    }

    private fun startSponsorBlockFetch(videoId: String) {
        sponsorJob = scope.launch {
            val settings = settingsRepository.current()
            if (!settings.sponsorBlockEnabled) {
                _uiState.update { it.copy(sponsorSegments = emptyList()) }
                return@launch
            }
            val segments = sponsorBlockClient.fetchSkipSegments(videoId, settings.sponsorBlockCategories)
            _uiState.update { it.copy(sponsorSegments = segments) }
        }
    }

    private fun checkSponsorBlockAutoSkip(positionMs: Long) {
        val state = _uiState.value
        if (!state.isPlaying || state.sponsorSegments.isEmpty()) return
        val posSec = positionMs / 1000.0
        val hit = state.sponsorSegments.firstOrNull { seg ->
            seg.enabled &&
                seg.id !in skippedSegmentIds &&
                seg.id !in suppressedSegmentIds &&
                posSec >= seg.startSec &&
                posSec < (seg.endSec - 0.35)
        } ?: return

        skippedSegmentIds.add(hit.id)
        val targetMs = (hit.endSec * 1000.0).toLong()
        exoPlayer.seekTo(targetMs)
        _uiState.update {
            it.copy(
                lastSkippedSponsor = SkippedSponsorNotice(
                    segmentId = hit.id,
                    category = hit.category,
                    previousPositionMs = positionMs
                )
            )
        }
    }

    fun undoLastSponsorSkip() {
        val notice = _uiState.value.lastSkippedSponsor ?: return
        suppressedSegmentIds.add(notice.segmentId)
        activeDeck.seekTo(notice.previousPositionMs)
        _uiState.update { it.copy(lastSkippedSponsor = null) }
    }

    private fun playInternal() {
        val state = _uiState.value
        if (state.currentItem == null) return
        if (activeDeck.playbackState == Player.STATE_ENDED) {
            activeDeck.seekTo(0L)
        }
        val granted = requestAudioFocusIfNeeded()
        if (!granted) return
        registerNoisyReceiver()
        applyDeckVolumes()
        outgoingFadingDeck?.play()
        activeDeck.play()
    }

    private fun pauseInternal(abandonFocus: Boolean) {
        activeDeck.pause()
        outgoingFadingDeck?.pause()
        unregisterNoisyReceiver()
        if (abandonFocus) {
            abandonAudioFocus()
        }
        _uiState.update { if (it.isPlaying) it.copy(isPlaying = false) else it }
    }

    fun play() {
        playInternal()
    }

    fun pause() {
        resumeOnFocusGain = false
        pauseInternal(abandonFocus = false)
    }

    fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) {
            play()
        } else {
            pause()
        }
    }

    fun togglePlayPause() {
        if (activeDeck.isPlaying || activeDeck.playWhenReady) {
            pause()
        } else {
            play()
        }
    }

    fun stopPlayback() {
        saveCurrentVideoWatchProgress()
        resumeOnFocusGain = false
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        activeDeck.stop()
        unregisterNoisyReceiver()
        abandonAudioFocus()
    }

    fun seekTo(positionMs: Long) {
        finishOutgoingFadeImmediately()
        val clamped = positionMs.coerceAtLeast(0L)
        activeDeck.seekTo(clamped)
        _uiState.update { it.copy(positionMs = clamped) }
        persistCurrentSessionNow(positionOverrideMs = clamped)
        saveCurrentVideoWatchProgress(positionOverrideMs = clamped)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2.5f)
        activeDeck.setPlaybackSpeed(clamped)
        preloadedTrack?.deck?.let { deck ->
            if (deck !== outgoingFadingDeck) {
                deck.setPlaybackSpeed(clamped)
            }
        }
        _uiState.update { it.copy(playbackSpeed = clamped) }
    }

    fun toggleShuffle() {
        _uiState.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
        pendingShuffleNextIndex = null
        invalidatePreloadIfUpcomingChanged()
    }

    private fun exoDeckRepeatMode(queueRepeatMode: Int): Int =
        if (queueRepeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF

    fun cycleRepeatMode() {
        val next = when (_uiState.value.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        activeDeck.repeatMode = exoDeckRepeatMode(next)
        _uiState.update { it.copy(repeatMode = next) }
        pendingShuffleNextIndex = null
        invalidatePreloadIfUpcomingChanged()
    }

    fun canSkipNext(): Boolean {
        val state = _uiState.value
        return state.queue.isNotEmpty() && (
            (state.shuffleEnabled && state.queue.size > 1) ||
                state.queueIndex + 1 < state.queue.size ||
                state.repeatMode == Player.REPEAT_MODE_ALL
            )
    }

    fun canSkipPrevious(): Boolean = _uiState.value.queue.isNotEmpty()

    fun hasPreviousTrackItem(): Boolean = _uiState.value.queueIndex > 0

    fun skipNext() {
        val state = _uiState.value
        if (state.queue.isEmpty()) return
        val nextIdx = resolveOrPickUpcomingIndex(state) ?: return
        val target = state.queue.getOrNull(nextIdx) ?: return
        val preloaded = preloadedTrack
        if (preloaded != null &&
            preloaded.key.sourcePlayToken == playGeneration.get() &&
            preloaded.key.targetIndex == nextIdx &&
            preloaded.key.targetItemId == target.id &&
            preloaded.key.playbackMode == state.playbackMode &&
            preloaded.isPrepared
        ) {
            activatePreloadedTrackInstant(preloaded)
            return
        }
        playItem(
            item = target,
            preferredMode = state.playbackMode,
            queue = state.queue,
            startIndex = nextIdx,
            queueOrigins = state.queueOrigins,
            transitionDirection = 1
        )
    }

    fun skipPrevious() {
        val state = _uiState.value
        if (activeDeck.currentPosition > 3500L || state.queue.isEmpty()) {
            seekTo(0L)
            return
        }
        val prevIdx = (state.queueIndex - 1).coerceAtLeast(0)
        if (prevIdx == state.queueIndex) {
            seekTo(0L)
        } else {
            playItem(
                item = state.queue[prevIdx],
                preferredMode = state.playbackMode,
                queue = state.queue,
                startIndex = prevIdx,
                queueOrigins = state.queueOrigins,
                transitionDirection = -1
            )
        }
    }

    private fun handlePlaybackEnded() {
        saveCurrentVideoWatchProgress(forceCompleted = true)
        val state = _uiState.value
        if (state.repeatMode == Player.REPEAT_MODE_ONE) {
            activeDeck.seekTo(0L)
            playInternal()
            return
        }
        val nextIdx = resolveOrPickUpcomingIndex(state)
        if (nextIdx != null && nextIdx in state.queue.indices) {
            val nextItem = state.queue[nextIdx]
            val preloaded = preloadedTrack
            if (preloaded != null &&
                preloaded.key.sourcePlayToken == playGeneration.get() &&
                preloaded.key.targetIndex == nextIdx &&
                preloaded.key.targetItemId == nextItem.id &&
                preloaded.key.playbackMode == state.playbackMode &&
                preloaded.isPrepared
            ) {
                activatePreloadedTrackInstant(preloaded)
            } else {
                skipNext()
            }
            return
        }
        if (state.autoplayEnabled && state.suggestions.isNotEmpty()) {
            val appended = QueueEditor.appendAutoplay(
                queue = state.queue,
                currentIndex = state.queueIndex,
                candidates = state.suggestions,
                origins = state.queueOrigins,
                maxToAdd = 8
            )
            if (appended.queue.size > state.queue.size) {
                _uiState.update {
                    it.copy(
                        queue = appended.queue,
                        queueIndex = appended.queueIndex,
                        queueOrigins = appended.origins
                    )
                }
                skipNext()
                return
            }
        }
        unregisterNoisyReceiver()
        abandonAudioFocus()
    }

    private fun resolveOrPickUpcomingIndex(state: PlayerUiState): Int? {
        if (state.queue.isEmpty() || state.queueIndex !in state.queue.indices) return null
        if (state.repeatMode == Player.REPEAT_MODE_ONE) return null
        if (state.shuffleEnabled) {
            if (state.queue.size <= 1) return null
            val validExisting = pendingShuffleNextIndex?.takeIf {
                it in state.queue.indices && it != state.queueIndex
            }
            val picked = validExisting ?: state.queue.indices
                .filter { it != state.queueIndex }
                .random()
            pendingShuffleNextIndex = picked
            return PlaybackTransitionEngine.resolveNextQueueIndex(
                queueSize = state.queue.size,
                currentIndex = state.queueIndex,
                repeatMode = state.repeatMode,
                shuffleEnabled = true,
                pendingShuffleIndex = picked
            )
        }
        pendingShuffleNextIndex = null
        return PlaybackTransitionEngine.resolveNextQueueIndex(
            queueSize = state.queue.size,
            currentIndex = state.queueIndex,
            repeatMode = state.repeatMode,
            shuffleEnabled = false,
            pendingShuffleIndex = null
        )
    }

    private fun clearPreload(stopStandbyDeck: Boolean = true) {
        preloadJob?.cancel()
        preloadJob = null
        preloadingKey = null
        preloadedTrack = null
        failedPreloadKey = null
        if (stopStandbyDeck && outgoingFadingDeck !== standbyDeck) {
            standbyDeck.volume = 0f
            standbyDeck.playWhenReady = false
            standbyDeck.stop()
            standbyDeck.clearMediaItems()
        }
    }

    private fun invalidatePreloadIfUpcomingChanged() {
        val state = _uiState.value
        val activeTargetKey = preloadedTrack?.key ?: preloadingKey ?: return
        if (activeTargetKey.sourcePlayToken != playGeneration.get()) {
            clearPreload(stopStandbyDeck = true)
            return
        }
        val nextIdx = resolveOrPickUpcomingIndex(state)
        val nextItem = nextIdx?.let { state.queue.getOrNull(it) }
        val matches = nextIdx != null &&
            nextItem != null &&
            activeTargetKey.targetIndex == nextIdx &&
            activeTargetKey.targetItemId == nextItem.id &&
            activeTargetKey.playbackMode == state.playbackMode
        if (!matches) {
            clearPreload(stopStandbyDeck = true)
        }
    }

    private fun finishOutgoingFadeImmediately() {
        val activeFadeJob = crossfadeJob
        crossfadeJob = null
        activeFadeJob?.cancel()
        val outgoing = outgoingFadingDeck
        outgoingFadingDeck = null
        if (outgoing != null && outgoing !== activeDeck) {
            outgoing.volume = 0f
            outgoing.playWhenReady = false
            outgoing.stop()
            outgoing.clearMediaItems()
        }
        currentFadeOutGain = 0f
        currentFadeInGain = 1f
        applyDeckVolumes()
    }

    private fun evaluatePreloadAndCrossfade(
        state: PlayerUiState,
        positionMs: Long,
        durationMs: Long
    ) {
        if (durationMs <= 0L || crossfadeJob?.isActive == true || outgoingFadingDeck != null) return

        if ((state.queue.lastIndex - state.queueIndex) <= 3 &&
            state.autoplayEnabled &&
            state.suggestions.isNotEmpty()
        ) {
            maybeTopUpAutoplayFromSuggestions()
        }

        val workingState = _uiState.value
        val nextIdx = resolveOrPickUpcomingIndex(workingState) ?: return
        val nextItem = workingState.queue.getOrNull(nextIdx) ?: return
        if (nextItem.isPlaylist || nextItem.id.isBlank()) return

        val effectiveCrossfadeMs = PlaybackTransitionEngine.computeEffectiveCrossfadeMs(
            configuredCrossfadeSec = crossfadeSeconds,
            playbackMode = workingState.playbackMode,
            repeatMode = workingState.repeatMode,
            hasNextTrack = true,
            currentDurationMs = durationMs,
            nextDurationMs = nextItem.durationSeconds?.times(1000L)
        )
        val preloadLeadMediaMs = PlaybackTransitionEngine.computePreloadLeadMediaMs(
            configuredPreloadSec = preloadNextSeconds,
            effectiveCrossfadeMs = effectiveCrossfadeMs,
            currentDurationMs = durationMs,
            playbackSpeed = workingState.playbackSpeed
        )

        val expectedKey = PreloadKey(
            sourcePlayToken = playGeneration.get(),
            targetIndex = nextIdx,
            targetItemId = nextItem.id,
            playbackMode = workingState.playbackMode
        )

        if (PlaybackTransitionEngine.shouldTriggerPreload(positionMs, durationMs, preloadLeadMediaMs)) {
            val alreadyMatches = preloadedTrack?.key == expectedKey ||
                preloadingKey == expectedKey ||
                failedPreloadKey == expectedKey
            if (!alreadyMatches) {
                startPreloadNextTrack(expectedKey, nextItem, workingState)
            }
        }

        if (effectiveCrossfadeMs > 0L &&
            PlaybackTransitionEngine.shouldStartCrossfade(positionMs, durationMs, effectiveCrossfadeMs)
        ) {
            val ready = preloadedTrack
            if (ready != null &&
                ready.key == expectedKey &&
                ready.isPrepared &&
                (ready.isReady || ready.deck.playbackState == Player.STATE_READY)
            ) {
                startCrossfadeTransition(
                    preloaded = ready,
                    remainingMediaMs = (durationMs - positionMs).coerceAtLeast(0L),
                    effectiveCrossfadeMs = effectiveCrossfadeMs
                )
            }
        }
    }

    private fun startPreloadNextTrack(
        key: PreloadKey,
        rawNextItem: MediaItem,
        currentState: PlayerUiState
    ) {
        if (outgoingFadingDeck === standbyDeck) return
        clearPreload(stopStandbyDeck = true)
        preloadingKey = key
        val targetDeck = standbyDeck

        val normalizedBaseNext = rawNextItem.copy(
            thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(rawNextItem.thumbnailUrl, rawNextItem.id),
            counterpartAudioThumbnailUrl = rawNextItem.counterpartAudioThumbnailUrl?.let {
                CounterpartMatcher.normalizeHighResThumbnail(it, rawNextItem.counterpartAudioId ?: rawNextItem.id)
            },
            counterpartVideoThumbnailUrl = rawNextItem.counterpartVideoThumbnailUrl?.let {
                CounterpartMatcher.normalizeHighResThumbnail(it, rawNextItem.counterpartVideoId ?: rawNextItem.id)
            }
        )
        val preloadOverride = database.getCounterpartOverrideSync(normalizedBaseNext.id)
        val normalizedNext = CounterpartOverridePolicy.applyOverride(normalizedBaseNext, preloadOverride)

        preloadJob = scope.launch {
            try {
                if (key.sourcePlayToken != playGeneration.get()) return@launch
                val localVideoId = preloadOverride?.videoId?.takeIf { it.isNotBlank() } ?: normalizedNext.id
                val localAudioId = preloadOverride?.audioId?.takeIf { it.isNotBlank() } ?: normalizedNext.id
                val downloadedVideo = withContext(Dispatchers.IO) {
                    database.getDownloadedMediaSync(localVideoId)
                }
                val downloadedAudio = if (localAudioId == localVideoId) {
                    downloadedVideo
                } else {
                    withContext(Dispatchers.IO) { database.getDownloadedMediaSync(localAudioId) }
                }
                val hasLocalVideo = downloadedVideo?.hasVideo == true && withContext(Dispatchers.IO) {
                    storageManager.exists(downloadedVideo.videoUri)
                }
                val hasLocalAudio = downloadedAudio?.hasAudio == true && withContext(Dispatchers.IO) {
                    storageManager.exists(downloadedAudio.audioUri)
                }
                val localUri = when (key.playbackMode) {
                    PlaybackMode.VIDEO -> downloadedVideo?.videoUri?.takeIf { hasLocalVideo }
                    PlaybackMode.AUDIO -> downloadedAudio?.audioUri?.takeIf { hasLocalAudio }
                }

                if (!localUri.isNullOrBlank()) {
                    val displayThumb = computeDisplayThumbnail(normalizedNext, key.playbackMode)
                    if (displayThumb.isNotBlank()) {
                        launch(Dispatchers.IO) { fetchArtworkBytes(displayThumb) }
                    }
                    val cachedThumbBytes = if (displayThumb.isNotBlank()) {
                        synchronized(artworkCacheLock) { artworkBytesCache[displayThumb] }
                    } else {
                        null
                    }
                    val metadata = buildMediaMetadata(normalizedNext, displayThumb, cachedThumbBytes)
                    val mediaItem = Media3Item.Builder()
                        .setUri(Uri.parse(localUri))
                        .setMediaMetadata(metadata)
                        .build()
                    val source = ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context))
                        .createMediaSource(mediaItem)

                    val offlinePreloadStartMs = if (key.playbackMode == PlaybackMode.VIDEO) {
                        val isElig = WatchProgressPolicy.isVideoProgressEligible(normalizedNext, key.playbackMode)
                        val saved = if (isElig) {
                            database.getWatchProgressSync(normalizedNext.id)
                                ?: normalizedNext.counterpartVideoId?.let { database.getWatchProgressSync(it) }
                        } else null
                        WatchProgressPolicy.resolveResumePositionMs(
                            local = saved,
                            remoteWatchedPercentHint = normalizedNext.watchedPercentHint,
                            itemDurationSeconds = normalizedNext.durationSeconds,
                            explicitStartPositionMs = 0L,
                            isVideoEligible = isElig
                        )
                    } else 0L

                    withContext(Dispatchers.Main.immediate) {
                        if (key.sourcePlayToken != playGeneration.get() ||
                            preloadingKey != key ||
                            outgoingFadingDeck === targetDeck ||
                            targetDeck !== standbyDeck
                        ) {
                            return@withContext
                        }
                        applyHlsTrackConstraints(targetDeck, PlaybackMode.VIDEO, null, "best", null)
                        targetDeck.volume = 0f
                        targetDeck.setPlaybackSpeed(_uiState.value.playbackSpeed)
                        targetDeck.repeatMode = Player.REPEAT_MODE_OFF
                        targetDeck.playWhenReady = false
                        targetDeck.setMediaSource(source, offlinePreloadStartMs)
                        targetDeck.prepare()

                        preloadedTrack = PreloadedTrack(
                            key = key,
                            targetItem = normalizedNext,
                            isOffline = true,
                            hasLocalVideo = hasLocalVideo,
                            hasLocalAudio = hasLocalAudio,
                            resolvedInfo = null,
                            qualities = emptyList(),
                            selectedVideoHeight = null,
                            selectedAudioLanguage = null,
                            displayThumbnailUrl = displayThumb,
                            deck = targetDeck,
                            isPrepared = true,
                            isReady = targetDeck.playbackState == Player.STATE_READY
                        )
                        preloadingKey = null
                        logger.info("PlayerController", "Preloaded next ${normalizedNext.id} (mode=${key.playbackMode}, offline=true)")
                    }
                    return@launch
                }

                val settings = settingsRepository.current()
                val preloadItem = if (
                    key.playbackMode == PlaybackMode.AUDIO &&
                    CounterpartMatcher.needsAudioCounterpartResolution(normalizedNext)
                ) {
                    val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                        settings.googleCookieHeader,
                        settings.privateBrowsingEnabled
                    )
                    val match = runCatching {
                        innertubeClient.resolveCounterparts(normalizedNext, settings.language, effectiveCookie)
                    }.getOrNull()
                    if (match != null) {
                        val enriched = CounterpartOverridePolicy.mergeAutomaticMatch(
                            normalizedNext,
                            match,
                            preloadOverride
                        )
                        if (enriched != normalizedNext && key.sourcePlayToken == playGeneration.get()) {
                            _uiState.update { cur ->
                                if (key.targetIndex in cur.queue.indices && cur.queue[key.targetIndex].id == normalizedNext.id) {
                                    cur.copy(
                                        queue = cur.queue.toMutableList().apply { this[key.targetIndex] = enriched }
                                    )
                                } else {
                                    cur
                                }
                            }
                        }
                        enriched
                    } else {
                        normalizedNext
                    }
                } else {
                    normalizedNext
                }
                if (key.sourcePlayToken != playGeneration.get() || preloadingKey != key) return@launch

                val prepared = resolveOnlineMediaForPlayback(
                    item = preloadItem,
                    mode = key.playbackMode,
                    requestedHeight = null,
                    requestedAudioLang = null,
                    forceRefresh = false,
                    useFallbackClients = false,
                    preferProgressiveFallback = false,
                    forceYtDlp = false,
                    cachedInfoOverride = null,
                    logStreamChoice = false
                )

                if (prepared.displayThumbnailUrl.isNotBlank()) {
                    launch(Dispatchers.IO) { fetchArtworkBytes(prepared.displayThumbnailUrl) }
                }

                val onlinePreloadStartMs = if (key.playbackMode == PlaybackMode.VIDEO) {
                    val isElig = WatchProgressPolicy.isVideoProgressEligible(prepared.updatedItem, key.playbackMode)
                    val saved = if (isElig) {
                        database.getWatchProgressSync(prepared.updatedItem.id)
                            ?: prepared.updatedItem.counterpartVideoId?.let { database.getWatchProgressSync(it) }
                    } else null
                    val rawResume = WatchProgressPolicy.resolveResumePositionMs(
                        local = saved,
                        remoteWatchedPercentHint = prepared.updatedItem.watchedPercentHint,
                        itemDurationSeconds = prepared.info.durationSeconds ?: prepared.updatedItem.durationSeconds,
                        explicitStartPositionMs = 0L,
                        isVideoEligible = isElig
                    )
                    val durMs = (prepared.info.durationSeconds ?: prepared.updatedItem.durationSeconds ?: 0L) * 1000L
                    if (durMs > 2500L && rawResume >= durMs - 1500L) (durMs - 2000L).coerceAtLeast(0L) else rawResume
                } else 0L

                withContext(Dispatchers.Main.immediate) {
                    if (key.sourcePlayToken != playGeneration.get() ||
                        preloadingKey != key ||
                        outgoingFadingDeck === targetDeck ||
                        targetDeck !== standbyDeck
                    ) {
                        return@withContext
                    }
                    if (prepared.useFastHls) {
                        applyHlsTrackConstraints(
                            deck = targetDeck,
                            mode = key.playbackMode,
                            requestedHeight = null,
                            defaultPref = settings.previewVideoQuality,
                            requestedAudioLang = null
                        )
                    } else {
                        applyHlsTrackConstraints(targetDeck, PlaybackMode.VIDEO, null, "best", null)
                    }
                    targetDeck.volume = 0f
                    targetDeck.setPlaybackSpeed(_uiState.value.playbackSpeed)
                    targetDeck.repeatMode = Player.REPEAT_MODE_OFF
                    targetDeck.playWhenReady = false
                    targetDeck.setMediaSource(prepared.mediaSource, onlinePreloadStartMs)
                    targetDeck.prepare()

                    preloadedTrack = PreloadedTrack(
                        key = key,
                        targetItem = prepared.updatedItem,
                        isOffline = false,
                        hasLocalVideo = hasLocalVideo,
                        hasLocalAudio = hasLocalAudio,
                        resolvedInfo = prepared.info,
                        qualities = prepared.qualities,
                        selectedVideoHeight = prepared.activeHeight,
                        selectedAudioLanguage = prepared.selectedAudioLanguage,
                        displayThumbnailUrl = prepared.displayThumbnailUrl,
                        deck = targetDeck,
                        isPrepared = true,
                        isReady = targetDeck.playbackState == Player.STATE_READY,
                        loadedStreamId = prepared.targetId
                    )
                    preloadingKey = null
                    logger.info("PlayerController", "Preloaded next ${prepared.updatedItem.id} (mode=${key.playbackMode}, offline=false)")
                }
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                if (preloadingKey == key) {
                    preloadingKey = null
                }
                failedPreloadKey = key
                logger.warn("PlayerController", "Preload failed for ${rawNextItem.id}; will resolve normally at transition", t)
            }
        }
    }

    private fun startCrossfadeTransition(
        preloaded: PreloadedTrack,
        remainingMediaMs: Long,
        effectiveCrossfadeMs: Long
    ) {
        if (crossfadeJob?.isActive == true || outgoingFadingDeck != null) return
        saveCurrentVideoWatchProgress()
        val outgoing = activeDeck
        val incoming = preloaded.deck
        if (incoming === outgoing) return

        val currentSpeed = _uiState.value.playbackSpeed
        val currentRepeat = _uiState.value.repeatMode
        val fadeRealMs = PlaybackTransitionEngine.computeCrossfadeRealDurationMs(
            remainingMediaMs = remainingMediaMs,
            effectiveCrossfadeMs = effectiveCrossfadeMs,
            playbackSpeed = currentSpeed
        )

        preloadJob?.cancel()
        preloadJob = null
        preloadingKey = null
        preloadedTrack = null
        failedPreloadKey = null
        pendingShuffleNextIndex = null

        val allowPlay = requestAudioFocusIfNeeded()
        if (allowPlay) {
            registerNoisyReceiver()
        }

        // Promote incoming deck BEFORE touching outgoing state so listeners never emit spurious ended/paused states
        activeDeck = incoming
        standbyDeck = outgoing
        outgoingFadingDeck = outgoing

        currentFadeOutGain = 1f
        currentFadeInGain = 0f
        incoming.volume = 0f
        incoming.setPlaybackSpeed(currentSpeed)
        incoming.repeatMode = exoDeckRepeatMode(currentRepeat)
        incoming.playWhenReady = allowPlay
        if (allowPlay) {
            incoming.play()
        }
        applyDeckVolumes()

        val newToken = playGeneration.incrementAndGet()
        promotePreloadedTrackUiState(preloaded, newToken)
        _activePlayer.value = incoming

        logger.info(
            "PlayerController",
            "Crossfade transition started -> ${preloaded.targetItem.id} (${fadeRealMs}ms)"
        )

        crossfadeJob = scope.launch {
            try {
                var elapsedPlayingMs = 0L
                var lastWallMs = SystemClock.elapsedRealtime()
                while (isActive) {
                    val nowWallMs = SystemClock.elapsedRealtime()
                    val deltaMs = (nowWallMs - lastWallMs).coerceIn(0L, 120L)
                    lastWallMs = nowWallMs

                    if (outgoing.playbackState == Player.STATE_ENDED ||
                        outgoing.playbackState == Player.STATE_IDLE ||
                        outgoingFadingDeck !== outgoing
                    ) {
                        break
                    }

                    if (incoming.isPlaying) {
                        elapsedPlayingMs += deltaMs
                    }

                    val progress = (elapsedPlayingMs.toFloat() / fadeRealMs.toFloat()).coerceIn(0f, 1f)
                    val (outGain, inGain) = PlaybackTransitionEngine.computeCrossfadeVolumes(progress)
                    currentFadeOutGain = outGain
                    currentFadeInGain = inGain
                    applyDeckVolumes()

                    if (progress >= 1f) {
                        break
                    }
                    delay(32L)
                }
            } finally {
                if (outgoing !== activeDeck) {
                    outgoing.volume = 0f
                    outgoing.playWhenReady = false
                    outgoing.stop()
                    outgoing.clearMediaItems()
                }
                if (outgoingFadingDeck === outgoing) {
                    outgoingFadingDeck = null
                }
                currentFadeOutGain = 0f
                currentFadeInGain = 1f
                if (activeDeck === incoming) {
                    incoming.volume = (1.0f * duckVolumeMultiplier).coerceIn(0f, 1f)
                }
            }
        }
    }

    private fun activatePreloadedTrackInstant(preloaded: PreloadedTrack) {
        saveCurrentVideoWatchProgress()
        finishOutgoingFadeImmediately()
        val oldActive = activeDeck
        val incoming = preloaded.deck
        if (incoming === oldActive) return

        val currentSpeed = _uiState.value.playbackSpeed
        val currentRepeat = _uiState.value.repeatMode

        preloadJob?.cancel()
        preloadJob = null
        preloadingKey = null
        preloadedTrack = null
        failedPreloadKey = null
        pendingShuffleNextIndex = null

        val allowPlay = requestAudioFocusIfNeeded()
        if (allowPlay) {
            registerNoisyReceiver()
        }

        activeDeck = incoming
        standbyDeck = oldActive

        oldActive.volume = 0f
        oldActive.playWhenReady = false
        oldActive.stop()
        oldActive.clearMediaItems()

        currentFadeOutGain = 0f
        currentFadeInGain = 1f
        incoming.volume = (1.0f * duckVolumeMultiplier).coerceIn(0f, 1f)
        incoming.setPlaybackSpeed(currentSpeed)
        incoming.repeatMode = exoDeckRepeatMode(currentRepeat)
        incoming.playWhenReady = allowPlay
        if (allowPlay) {
            incoming.play()
        }

        val newToken = playGeneration.incrementAndGet()
        promotePreloadedTrackUiState(preloaded, newToken)
        _activePlayer.value = incoming

        logger.info("PlayerController", "Activated preloaded track -> ${preloaded.targetItem.id}")
    }

    private fun promotePreloadedTrackUiState(preloaded: PreloadedTrack, newToken: Long) {
        loadJob?.cancel()
        sponsorJob?.cancel()
        counterpartJob?.cancel()
        counterpartCandidatesJob?.cancel()
        lyricsJob?.cancel()
        lyricsCandidatesJob?.cancel()
        likeStatusJob?.cancel()
        subtitleJob?.cancel()
        suggestionsJob?.cancel()
        suggestionsMoreJob?.cancel()
        triedSuggestionSeeds.clear()
        streamRetryCount = 0
        activeLoadedStreamId = preloaded.loadedStreamId

        if (preloaded.resolvedInfo != null) {
            if (preloaded.key.playbackMode == PlaybackMode.AUDIO) {
                cachedAudioInfo = preloaded.resolvedInfo
                cachedVideoInfo = null
            } else {
                cachedVideoInfo = preloaded.resolvedInfo
                cachedAudioInfo = null
            }
        } else {
            cachedAudioInfo = null
            cachedVideoInfo = null
        }

        val manualOverride = database.getCounterpartOverrideSync(preloaded.targetItem.id)
        val item = CounterpartOverridePolicy.applyOverride(preloaded.targetItem, manualOverride)
        val durMs = activeDeck.duration.takeIf { it > 0 && it != C.TIME_UNSET }
            ?: ((preloaded.resolvedInfo?.durationSeconds ?: item.durationSeconds ?: 0L) * 1000L)

        _uiState.update { cur ->
            val updatedQueue = if (preloaded.key.targetIndex in cur.queue.indices &&
                cur.queue[preloaded.key.targetIndex].id == item.id
            ) {
                cur.queue.toMutableList().apply { this[preloaded.key.targetIndex] = item }
            } else {
                cur.queue
            }
            cur.copy(
                currentItem = item,
                resolvedInfo = preloaded.resolvedInfo,
                queue = updatedQueue,
                queueIndex = preloaded.key.targetIndex.coerceIn(0, (updatedQueue.size - 1).coerceAtLeast(0)),
                trackTransitionDirection = 1,
                isOffline = preloaded.isOffline,
                hasLocalVideo = preloaded.hasLocalVideo,
                hasLocalAudio = preloaded.hasLocalAudio,
                isPlaying = activeDeck.isPlaying || activeDeck.playWhenReady,
                hasUserStartedPlayback = true,
                isBuffering = activeDeck.playbackState == Player.STATE_BUFFERING,
                isLoadingStream = false,
                positionMs = activeDeck.currentPosition.coerceAtLeast(0L),
                bufferedPositionMs = activeDeck.bufferedPosition.coerceAtLeast(0L),
                durationMs = durMs,
                availableVideoQualities = preloaded.qualities,
                selectedVideoHeight = preloaded.selectedVideoHeight,
                availableAudioTracks = preloaded.resolvedInfo?.audioTracks.orEmpty(),
                selectedAudioLanguage = preloaded.selectedAudioLanguage,
                sponsorSegments = emptyList(),
                lastSkippedSponsor = null,
                displayThumbnailUrl = preloaded.displayThumbnailUrl,
                isResolvingCounterpart = !item.isPlaylist,
                counterpartCandidates = emptyList(),
                isLoadingCounterpartCandidates = false,
                counterpartSearchTargetMode = cur.playbackMode,
                hasManualVideoCounterpart = manualOverride?.hasVideoOverride == true,
                hasManualAudioCounterpart = manualOverride?.hasAudioOverride == true,
                suggestions = emptyList(),
                isLoadingSuggestions = !item.isPlaylist,
                isLoadingMoreSuggestions = false,
                canLoadMoreSuggestions = !item.isPlaylist,
                isLoadingAutoplay = false,
                lyrics = null,
                isLoadingLyrics = !item.isPlaylist,
                lyricsCandidates = emptyList(),
                isLoadingLyricsCandidates = false,
                likeRating = LikeRating.INDIFFERENT,
                isUpdatingLike = false,
                availableSubtitles = preloaded.resolvedInfo?.subtitleTracks.orEmpty(),
                selectedSubtitleLang = null,
                currentSubtitleText = null,
                errorMessage = null
            )
        }

        // Publish rich metadata & pre-warmed artwork BEFORE activePlayer switches in PlaybackService
        publishMediaMetadata(item, preloaded.displayThumbnailUrl, newToken)

        val currentMode = _uiState.value.playbackMode
        if (!item.isPlaylist) {
            if (item.title.isNotBlank() && item.title != item.id) {
                startLyricsFetch(item)
            }
            startSuggestionsAndAutoplayFetch(item, currentMode, newToken)
            likeStatusJob = scope.launch {
                val settings = settingsRepository.current()
                val cookie = PrivacyPolicy.effectiveGoogleCookie(
                    settings.googleCookieHeader,
                    settings.privateBrowsingEnabled
                ) ?: return@launch
                val rating = runCatching {
                    innertubeClient.fetchLikeStatus(
                        videoId = item.id,
                        mode = item.contentMode,
                        language = settings.language,
                        cookieHeader = cookie
                    )
                }.getOrDefault(LikeRating.INDIFFERENT)
                _uiState.update { cur ->
                    if (newToken == playGeneration.get() && cur.currentItem?.id == item.id) {
                        cur.copy(likeRating = rating)
                    } else cur
                }
            }
            counterpartJob = scope.launch {
                val settings = settingsRepository.current()
                val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                    settings.googleCookieHeader,
                    settings.privateBrowsingEnabled
                )
                val match = runCatching {
                    innertubeClient.resolveCounterparts(item, settings.language, effectiveCookie)
                }.getOrNull()
                val liveOverride = database.getCounterpartOverrideSync(item.id)

                _uiState.update { cur ->
                    val active = cur.currentItem
                    if (newToken != playGeneration.get() || active == null || active.id != item.id) {
                        cur
                    } else {
                        val enriched = CounterpartOverridePolicy.mergeAutomaticMatch(active, match, liveOverride)
                        val updatedQueue = if (cur.queueIndex in cur.queue.indices && cur.queue[cur.queueIndex].id == enriched.id) {
                            cur.queue.toMutableList().apply { this[cur.queueIndex] = enriched }
                        } else {
                            cur.queue
                        }
                        cur.copy(
                            currentItem = enriched,
                            queue = updatedQueue,
                            displayThumbnailUrl = computeDisplayThumbnail(enriched, cur.playbackMode),
                            hasManualVideoCounterpart = liveOverride?.hasVideoOverride == true,
                            hasManualAudioCounterpart = liveOverride?.hasAudioOverride == true,
                            isResolvingCounterpart = false
                        )
                    }
                }
                val updatedState = _uiState.value
                val updatedCur = updatedState.currentItem
                if (newToken == playGeneration.get() && updatedCur != null && updatedCur.id == item.id) {
                    publishMediaMetadata(updatedCur, updatedState.displayThumbnailUrl, newToken)
                    if (CounterpartOverridePolicy.shouldAllowAutoAudioUpgrade(liveOverride)) {
                        maybeUpgradePlayingAudioStream(
                            activeItemId = item.id,
                            discoveredAudioId = match?.audioId,
                            expectedToken = newToken
                        )
                    }
                }
            }
        }

        loadJob = scope.launch {
            runCatching { recordWatchAccordingToSettings(item, currentMode) }
            startSponsorBlockFetch(item.id)
            if (preloaded.isOffline) {
                val savedSubs = database.getSavedSubtitleTracks(item.id)
                if (savedSubs.isNotEmpty()) {
                    _uiState.update { cur ->
                        if (newToken == playGeneration.get() && cur.currentItem?.id == item.id) {
                            cur.copy(availableSubtitles = savedSubs)
                        } else cur
                    }
                }
            }
            persistCurrentSessionNow(positionOverrideMs = activeDeck.currentPosition.coerceAtLeast(0L))
        }
    }

    private suspend fun maybeUpgradePlayingAudioStream(
        activeItemId: String,
        discoveredAudioId: String?,
        expectedToken: Long
    ) {
        val cleanAudioId = discoveredAudioId?.takeIf { it.isNotBlank() } ?: return
        val state = _uiState.value
        val updatedCur = state.currentItem
        if (expectedToken != playGeneration.get() ||
            updatedCur == null ||
            updatedCur.id != activeItemId ||
            state.playbackMode != PlaybackMode.AUDIO ||
            state.isOffline ||
            state.isLoadingStream
        ) {
            return
        }
        val loadedId = activeLoadedStreamId
        if (loadedId == null || loadedId == cleanAudioId) return

        val (resumePos, shouldPlay) = withContext(Dispatchers.Main.immediate) {
            activeDeck.currentPosition.coerceAtLeast(0L) to (activeDeck.playWhenReady || _uiState.value.isPlaying)
        }
        if (expectedToken != playGeneration.get()) return
        logger.info("PlayerController", "Upgrading audio stream for $activeItemId from $loadedId -> $cleanAudioId")
        loadJob?.cancel()
        loadJob = scope.launch {
            try {
                loadOnlineAndPlay(
                    item = updatedCur,
                    mode = PlaybackMode.AUDIO,
                    startPositionMs = resumePos,
                    autoPlay = shouldPlay,
                    requestedHeight = null,
                    requestedAudioLang = _uiState.value.selectedAudioLanguage,
                    expectedPlayToken = expectedToken
                )
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                logger.warn("PlayerController", "Late audio upgrade failed for $activeItemId", t)
            }
        }
    }

    fun stopAndClear() {
        saveCurrentVideoWatchProgress()
        playGeneration.incrementAndGet()
        resumeOnFocusGain = false
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        failedPreloadKey = null
        pendingShuffleNextIndex = null
        activeLoadedStreamId = null
        loadJob?.cancel()
        sponsorJob?.cancel()
        counterpartJob?.cancel()
        counterpartCandidatesJob?.cancel()
        lyricsJob?.cancel()
        lyricsCandidatesJob?.cancel()
        likeStatusJob?.cancel()
        subtitleJob?.cancel()
        suggestionsJob?.cancel()
        suggestionsMoreJob?.cancel()
        triedSuggestionSeeds.clear()
        metadataPublishJob?.cancel()
        deckA.stop()
        deckA.clearMediaItems()
        deckB.stop()
        deckB.clearMediaItems()
        unregisterNoisyReceiver()
        abandonAudioFocus()
        _currentMediaMetadata.value = MediaMetadata.EMPTY
        _uiState.value = PlayerUiState()
        scope.launch(Dispatchers.IO) {
            runCatching { settingsRepository.saveLastPlaybackSession(null) }
        }
    }
}
