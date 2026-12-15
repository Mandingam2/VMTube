@file:OptIn(UnstableApi::class)

package com.vmtube.app.player

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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
import com.vmtube.app.core.util.QueueEditor
import com.vmtube.app.core.util.SubtitleParser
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
    val availableVideoQualities: List<VideoQualityOption> = emptyList(),
    val selectedVideoHeight: Int? = null,
    val availableAudioTracks: List<AudioTrackOption> = emptyList(),
    val selectedAudioLanguage: String? = null,
    val sponsorSegments: List<SponsorBlockSegment> = emptyList(),
    val lastSkippedSponsor: SkippedSponsorNotice? = null,
    val displayThumbnailUrl: String = "",
    val isResolvingCounterpart: Boolean = false,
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

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _currentMediaMetadata = MutableStateFlow(MediaMetadata.EMPTY)
    val currentMediaMetadata: StateFlow<MediaMetadata> = _currentMediaMetadata.asStateFlow()

    private var mediaControllerFutureStarted = false
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var metadataPublishJob: Job? = null
    private val artworkCacheLock = Any()
    private val artworkBytesCache = object : LinkedHashMap<String, ByteArray>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean = size > 20
    }
    private var loadJob: Job? = null
    private var sponsorJob: Job? = null
    private var counterpartJob: Job? = null
    private var lyricsJob: Job? = null
    private var lyricsCandidatesJob: Job? = null
    private var likeStatusJob: Job? = null
    private var subtitleJob: Job? = null
    private var watchHistorySyncJob: Job? = null
    private var suggestionsJob: Job? = null
    @Volatile
    private var activeSubtitleCues: List<SubtitleCue> = emptyList()
    private val skippedSegmentIds = hashSetOf<String>()
    private val suppressedSegmentIds = hashSetOf<String>()

    private var cachedAudioInfo: ResolvedMediaInfo? = null
    private var cachedVideoInfo: ResolvedMediaInfo? = null
    private var streamRetryCount = 0
    private val playGeneration = AtomicLong(0L)
    private var lastSessionSavedMs = 0L
    private var restoredInitialSession = false

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    streamRetryCount = 0
                } else {
                    persistCurrentSessionNow()
                }
                _uiState.update {
                    it.copy(
                        isPlaying = isPlaying,
                        hasUserStartedPlayback = it.hasUserStartedPlayback || isPlaying
                    )
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val dur = exoPlayer.duration.takeIf { it > 0 && it != C.TIME_UNSET }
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
                val state = _uiState.value
                val item = state.currentItem
                if (!state.isOffline && item != null && streamRetryCount < 2) {
                    streamRetryCount += 1
                    val attempt = streamRetryCount
                    val resumePos = exoPlayer.currentPosition.coerceAtLeast(state.positionMs)
                    val shouldPlay = exoPlayer.playWhenReady || state.isPlaying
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

        // Ticker for progress bar, live subtitles & SponsorBlock skip
        scope.launch {
            while (isActive) {
                val state = _uiState.value
                val item = state.currentItem
                if (item != null) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val bufPos = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.takeIf { it > 0 && it != C.TIME_UNSET }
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
                    }
                }
                delay(if (state.isPlaying) 80L else 350L)
            }
        }

        scope.launch {
            settingsRepository.settingsFlow
                .map { it.autoplayEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    _uiState.update { it.copy(autoplayEnabled = enabled) }
                }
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
        val isSignedIn = settings.isGoogleSignedIn

        // If signed in with Google and user hasn't chosen their history sync preference yet,
        // wait for the first-watch dialog choice before syncing to Google/local.
        if (isSignedIn && !settings.hasChosenHistorySyncMode) {
            return
        }

        val saveLocal = !isSignedIn ||
            settings.historySyncMode == HistorySyncMode.LOCAL_ONLY ||
            settings.historySyncMode == HistorySyncMode.BOTH
        val syncGoogle = isSignedIn && (
            settings.historySyncMode == HistorySyncMode.GOOGLE_ONLY ||
                settings.historySyncMode == HistorySyncMode.BOTH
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
                queueOrigins = saved.queueOrigins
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
        queueOrigins: List<QueueOrigin>? = null
    ) {
        val token = playGeneration.incrementAndGet()
        ensureServiceConnected()
        loadJob?.cancel()
        sponsorJob?.cancel()
        counterpartJob?.cancel()
        lyricsJob?.cancel()
        lyricsCandidatesJob?.cancel()
        likeStatusJob?.cancel()
        subtitleJob?.cancel()
        suggestionsJob?.cancel()
        activeSubtitleCues = emptyList()
        skippedSegmentIds.clear()
        suppressedSegmentIds.clear()
        cachedAudioInfo = null
        cachedVideoInfo = null
        streamRetryCount = 0

        val normalizedItem = item.copy(
            thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(item.thumbnailUrl, item.id),
            counterpartAudioThumbnailUrl = item.counterpartAudioThumbnailUrl?.let {
                CounterpartMatcher.normalizeHighResThumbnail(it, item.counterpartAudioId ?: item.id)
            },
            counterpartVideoThumbnailUrl = item.counterpartVideoThumbnailUrl?.let {
                CounterpartMatcher.normalizeHighResThumbnail(it, item.counterpartVideoId ?: item.id)
            }
        )
        val normalizedQueue = (if (queue.isEmpty()) listOf(normalizedItem) else queue).map { q ->
            if (q.id == normalizedItem.id) normalizedItem
            else q.copy(thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(q.thumbnailUrl, q.id))
        }

        val downloaded = database.getDownloadedMediaSync(normalizedItem.id)
        val hasLocalVideo = downloaded?.hasVideo == true && storageManager.exists(downloaded.videoUri)
        val hasLocalAudio = downloaded?.hasAudio == true && storageManager.exists(downloaded.audioUri)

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
        val resolvedQueueIndex = startIndex.coerceIn(0, (normalizedQueue.size - 1).coerceAtLeast(0))
        val resolvedOrigins = QueueEditor.normalizeOrigins(normalizedQueue.size, queueOrigins ?: emptyList())

        _uiState.update {
            it.copy(
                currentItem = normalizedItem,
                resolvedInfo = null,
                queue = normalizedQueue,
                queueOrigins = resolvedOrigins,
                queueIndex = resolvedQueueIndex,
                playbackMode = resolvedInitialMode,
                isOffline = false,
                hasLocalVideo = hasLocalVideo,
                hasLocalAudio = hasLocalAudio,
                isLoadingStream = true,
                positionMs = startPositionMs.coerceAtLeast(0L),
                durationMs = (normalizedItem.durationSeconds ?: 0L) * 1000L,
                availableVideoQualities = emptyList(),
                selectedVideoHeight = null,
                availableAudioTracks = emptyList(),
                selectedAudioLanguage = null,
                sponsorSegments = emptyList(),
                lastSkippedSponsor = null,
                displayThumbnailUrl = initialThumb,
                isResolvingCounterpart = !normalizedItem.isPlaylist,
                suggestions = emptyList(),
                isLoadingSuggestions = !normalizedItem.isPlaylist,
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
                val cookie = settings.googleCookieHeader ?: return@launch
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
                val match = runCatching {
                    innertubeClient.resolveCounterparts(normalizedItem, settings.language, settings.googleCookieHeader)
                }.getOrNull()

                _uiState.update { cur ->
                    val active = cur.currentItem
                    if (active == null || active.id != normalizedItem.id) {
                        cur
                    } else if (match == null) {
                        cur.copy(isResolvingCounterpart = false)
                    } else {
                        val enriched = active.copy(
                            counterpartAudioId = active.counterpartAudioId ?: match.audioId,
                            counterpartAudioThumbnailUrl = active.counterpartAudioThumbnailUrl ?: match.audioThumbnailUrl,
                            counterpartVideoId = active.counterpartVideoId ?: match.videoId,
                            counterpartVideoThumbnailUrl = active.counterpartVideoThumbnailUrl ?: match.videoThumbnailUrl
                        )
                        val updatedQueue = if (cur.queueIndex in cur.queue.indices && cur.queue[cur.queueIndex].id == enriched.id) {
                            cur.queue.toMutableList().apply { this[cur.queueIndex] = enriched }
                        } else {
                            cur.queue
                        }
                        cur.copy(
                            currentItem = enriched,
                            queue = updatedQueue,
                            displayThumbnailUrl = computeDisplayThumbnail(enriched, cur.playbackMode),
                            isResolvingCounterpart = false
                        )
                    }
                }
                val updatedState = _uiState.value
                val updatedCur = updatedState.currentItem
                if (token == playGeneration.get() && updatedCur != null && updatedCur.id == normalizedItem.id) {
                    publishMediaMetadata(updatedCur, updatedState.displayThumbnailUrl, token)
                }
            }
        }

        loadJob = scope.launch {
            try {
                recordWatchAccordingToSettings(normalizedItem, resolvedInitialMode)
                startSponsorBlockFetch(normalizedItem.id)

                val localUri = when (resolvedInitialMode) {
                    PlaybackMode.VIDEO -> downloaded?.videoUri?.takeIf { hasLocalVideo }
                    PlaybackMode.AUDIO -> downloaded?.audioUri?.takeIf { hasLocalAudio }
                }

                if (!localUri.isNullOrBlank()) {
                    prepareLocalUri(
                        item = normalizedItem,
                        uri = Uri.parse(localUri),
                        startPositionMs = startPositionMs.coerceAtLeast(0L),
                        autoPlay = autoPlay,
                        displayThumb = initialThumb
                    )
                    _uiState.update { cur ->
                        if (token != playGeneration.get() || cur.currentItem?.id != normalizedItem.id) cur
                        else cur.copy(isOffline = true, isLoadingStream = false)
                    }
                    persistCurrentSessionNow(positionOverrideMs = startPositionMs.coerceAtLeast(0L))
                    return@launch
                }

                loadOnlineAndPlay(
                    item = normalizedItem,
                    mode = resolvedInitialMode,
                    startPositionMs = startPositionMs.coerceAtLeast(0L),
                    autoPlay = autoPlay,
                    requestedHeight = null,
                    requestedAudioLang = null,
                    expectedPlayToken = token
                )
                persistCurrentSessionNow(positionOverrideMs = startPositionMs.coerceAtLeast(0L))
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

    fun switchPlaybackMode(targetMode: PlaybackMode) {
        val state = _uiState.value
        val item = state.currentItem ?: return
        if (state.playbackMode == targetMode && !state.isLoadingStream) return

        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val shouldPlay = exoPlayer.playWhenReady || state.isPlaying

        val downloaded = database.getDownloadedMediaSync(item.id)
        val hasLocalVideo = downloaded?.hasVideo == true && storageManager.exists(downloaded.videoUri)
        val hasLocalAudio = downloaded?.hasAudio == true && storageManager.exists(downloaded.audioUri)

        val localUri = when (targetMode) {
            PlaybackMode.VIDEO -> downloaded?.videoUri?.takeIf { hasLocalVideo }
            PlaybackMode.AUDIO -> downloaded?.audioUri?.takeIf { hasLocalAudio }
        }

        loadJob?.cancel()
        streamRetryCount = 0
        val switchToken = playGeneration.get()
        val previewThumb = computeDisplayThumbnail(item, targetMode)
        _uiState.update {
            it.copy(
                playbackMode = targetMode,
                hasLocalVideo = hasLocalVideo,
                hasLocalAudio = hasLocalAudio,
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
                var workingItem = _uiState.value.currentItem?.takeIf { it.id == item.id } ?: item
                val missingRequestedSide = (targetMode == PlaybackMode.VIDEO && workingItem.counterpartVideoId == null) ||
                    (targetMode == PlaybackMode.AUDIO && workingItem.counterpartAudioId == null)
                if (missingRequestedSide && !workingItem.isPlaylist) {
                    val settings = settingsRepository.current()
                    val match = runCatching {
                        innertubeClient.resolveCounterparts(workingItem, settings.language, settings.googleCookieHeader)
                    }.getOrNull()
                    if (match != null) {
                        workingItem = workingItem.copy(
                            counterpartAudioId = workingItem.counterpartAudioId ?: match.audioId,
                            counterpartAudioThumbnailUrl = workingItem.counterpartAudioThumbnailUrl ?: match.audioThumbnailUrl,
                            counterpartVideoId = workingItem.counterpartVideoId ?: match.videoId,
                            counterpartVideoThumbnailUrl = workingItem.counterpartVideoThumbnailUrl ?: match.videoThumbnailUrl
                        )
                    }
                }

                val resolvedThumb = computeDisplayThumbnail(workingItem, targetMode)
                if (switchToken != playGeneration.get()) return@launch
                _uiState.update { cur ->
                    if (switchToken != playGeneration.get() || cur.currentItem?.id != item.id) {
                        cur
                    } else {
                        cur.copy(
                            currentItem = workingItem,
                            displayThumbnailUrl = resolvedThumb,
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
                mode = PlaybackMode.VIDEO,
                requestedHeight = height,
                defaultPref = "best",
                requestedAudioLang = state.selectedAudioLanguage
            )
            _uiState.update { it.copy(selectedVideoHeight = height) }
            return
        }

        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val shouldPlay = exoPlayer.playWhenReady || state.isPlaying

        loadJob?.cancel()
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
                mode = state.playbackMode,
                requestedHeight = state.selectedVideoHeight,
                defaultPref = "best",
                requestedAudioLang = language
            )
            _uiState.update { it.copy(selectedAudioLanguage = language) }
            return
        }

        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val shouldPlay = exoPlayer.playWhenReady || state.isPlaying

        loadJob?.cancel()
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
            queueOrigins = state.queueOrigins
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
        persistCurrentSessionNow()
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
            persistCurrentSessionNow()
            maybeTopUpAutoplayFromSuggestions()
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
        persistCurrentSessionNow()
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
        persistCurrentSessionNow()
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
        val snapshot = _uiState.value
        val needsAutoplayTopUp = snapshot.autoplayEnabled &&
            (snapshot.queue.lastIndex - snapshot.queueIndex) <= 3
        _uiState.update { cur ->
            if (cur.currentItem?.id != item.id) cur
            else cur.copy(
                isLoadingSuggestions = true,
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
                val cookieForMode = when (settings.recommendationMode) {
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
                    if (!rel.isPlaylist && rel.id.isNotBlank() && seen.add(rel.id)) {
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
                        if (!rel.isPlaylist && rel.id.isNotBlank() && seen.add(rel.id)) {
                            results.add(rel)
                        }
                    }
                }

                if (settings.recommendationMode == RecommendationMode.BOTH && results.size < 10) {
                    val localSeed = database.history.value
                        .firstOrNull { it.contentMode == targetContentMode && it.mediaId !in seen }
                        ?: database.history.value.firstOrNull { it.mediaId !in seen }
                    if (localSeed != null) {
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
                            if (!rel.isPlaylist && rel.id.isNotBlank() && seen.add(rel.id)) {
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
                            if (hist.id.isNotBlank() && seen.add(hist.id)) {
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
                }
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                logger.warn("PlayerController", "Failed to load suggestions for ${item.id}", t)
                _uiState.update { cur ->
                    if (cur.currentItem?.id == item.id) {
                        cur.copy(isLoadingSuggestions = false, isLoadingAutoplay = false)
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
        mode: PlaybackMode,
        requestedHeight: Int?,
        defaultPref: String,
        requestedAudioLang: String?
    ) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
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
        exoPlayer.trackSelectionParameters = builder.build()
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
        val cookieFile = settingsRepository.getActiveCookieFileOrNull(settings.googleCookieHeader)

        val latestItem = _uiState.value.currentItem?.takeIf { it.id == item.id } ?: item
        val cpAudioId = latestItem.counterpartAudioId ?: item.counterpartAudioId
        val cpVideoId = latestItem.counterpartVideoId ?: item.counterpartVideoId

        val targetId = when (mode) {
            PlaybackMode.AUDIO -> cpAudioId ?: latestItem.id
            PlaybackMode.VIDEO -> cpVideoId ?: latestItem.id
        }
        val targetUrl = MediaItem.buildWatchUrl(targetId, latestItem.contentMode)

        val info = when {
            !forceRefresh && !useFallbackClients && !forceYtDlp && mode == PlaybackMode.AUDIO && cachedAudioInfo?.id == targetId -> cachedAudioInfo!!
            !forceRefresh && !useFallbackClients && !forceYtDlp && mode == PlaybackMode.VIDEO && cachedVideoInfo?.id == targetId -> cachedVideoInfo!!
            !forceYtDlp && !useFallbackClients -> {
                innertubeClient.fetchPlayerStreamsFast(
                    videoId = targetId,
                    language = settings.language,
                    contentMode = latestItem.contentMode,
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
        }.also { resolved ->
            if (mode == PlaybackMode.AUDIO) cachedAudioInfo = resolved else cachedVideoInfo = resolved
        }

        val freshStateItem = _uiState.value.currentItem?.takeIf { it.id == item.id } ?: latestItem
        val updatedItem = freshStateItem.copy(
            title = if (freshStateItem.title.isBlank() || freshStateItem.title == freshStateItem.id) info.title.ifBlank { freshStateItem.title } else freshStateItem.title,
            author = freshStateItem.author.ifBlank { info.author },
            album = freshStateItem.album ?: info.album,
            durationSeconds = freshStateItem.durationSeconds ?: info.durationSeconds,
            thumbnailUrl = pickHigherResThumb(freshStateItem.thumbnailUrl, info.thumbnailUrl, freshStateItem.id),
            counterpartAudioId = freshStateItem.counterpartAudioId ?: cpAudioId,
            counterpartVideoId = freshStateItem.counterpartVideoId ?: cpVideoId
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

        // If item originally lacked real title/author (pasted link), now fetch lyrics with resolved title/author
        if (!updatedItem.isPlaylist && _uiState.value.lyrics == null &&
            (freshStateItem.title.isBlank() || freshStateItem.title == freshStateItem.id)
        ) {
            startLyricsFetch(updatedItem)
        }

        if (expectedPlayToken != playGeneration.get()) return
        val infoDurMs = (info.durationSeconds ?: 0L) * 1000L
        val safeStartPositionMs = if (infoDurMs > 2500L && startPositionMs >= infoDurMs - 1500L) {
            (infoDurMs - 2000L).coerceAtLeast(0L)
        } else {
            startPositionMs.coerceAtLeast(0L)
        }

        val useFastHls = !forceYtDlp && !info.hlsManifestUrl.isNullOrBlank()
        if (useFastHls) {
            val hlsUrl = info.hlsManifestUrl!!
            logger.info(
                "PlayerController",
                "Playing HLS $mode id=$targetId height=${requestedHeight ?: settings.previewVideoQuality} subs=${info.subtitleTracks.size}"
            )
            val source = buildHttpMediaSource(hlsUrl, "m3u8_native", info.hlsHeaders, metadata)
            withContext(Dispatchers.Main.immediate) {
                if (expectedPlayToken != playGeneration.get()) return@withContext
                applyHlsTrackConstraints(
                    mode = mode,
                    requestedHeight = requestedHeight,
                    defaultPref = settings.previewVideoQuality,
                    requestedAudioLang = requestedAudioLang
                )
                exoPlayer.setMediaSource(source, safeStartPositionMs)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = autoPlay
            }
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

            logger.info(
                "PlayerController",
                "Playing AUDIO id=${audioOpt.id} protocol=${audioOpt.protocol} ext=${audioOpt.ext} abr=${audioOpt.abrKbps}"
            )
            val source = buildHttpMediaSource(audioOpt.url, audioOpt.protocol, audioOpt.headers, metadata)
            withContext(Dispatchers.Main.immediate) {
                if (expectedPlayToken != playGeneration.get()) return@withContext
                applyHlsTrackConstraints(PlaybackMode.VIDEO, null, "best", null)
                exoPlayer.setMediaSource(source, safeStartPositionMs)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = autoPlay
            }
        } else {
            val pickedVideo = pickVideoStream(
                videoOnly = info.videoOptions,
                progressive = info.progressiveVideoOptions,
                requestedHeight = requestedHeight,
                defaultPref = settings.previewVideoQuality,
                preferProgressive = preferProgressiveFallback
            ) ?: throw IllegalStateException("No video stream available")

            logger.info(
                "PlayerController",
                "Playing VIDEO id=${pickedVideo.id} protocol=${pickedVideo.protocol} ext=${pickedVideo.ext} height=${pickedVideo.height} hasAudio=${pickedVideo.hasAudio} audioId=${pickedAudio?.id}"
            )
            val mediaSource: MediaSource = if (!pickedVideo.hasAudio && pickedAudio != null) {
                val videoSrc = buildHttpMediaSource(pickedVideo.url, pickedVideo.protocol, pickedVideo.headers, metadata)
                val audioSrc = buildHttpMediaSource(pickedAudio.url, pickedAudio.protocol, pickedAudio.headers, metadata)
                MergingMediaSource(videoSrc, audioSrc)
            } else {
                buildHttpMediaSource(pickedVideo.url, pickedVideo.protocol, pickedVideo.headers, metadata)
            }

            withContext(Dispatchers.Main.immediate) {
                if (expectedPlayToken != playGeneration.get()) return@withContext
                applyHlsTrackConstraints(PlaybackMode.VIDEO, null, "best", null)
                exoPlayer.setMediaSource(mediaSource, safeStartPositionMs)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = autoPlay
            }
        }

        if (expectedPlayToken != playGeneration.get()) return

        val qualities = info.distinctVideoQualities()
        val activeHeight = requestedHeight
            ?: settings.previewVideoQuality.toIntOrNull()
            ?: qualities.firstOrNull { it.height <= 1080 }?.height
            ?: qualities.firstOrNull()?.height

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
                album = latestCur.album?.takeIf { it.isNotBlank() } ?: updatedItem.album,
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
                availableVideoQualities = qualities,
                selectedVideoHeight = activeHeight,
                availableAudioTracks = info.audioTracks,
                selectedAudioLanguage = pickedAudio?.language ?: requestedAudioLang,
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
        applyHlsTrackConstraints(PlaybackMode.VIDEO, null, "best", null)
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
        exoPlayer.setMediaSource(source, startPositionMs)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = autoPlay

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
        val resolvedAlbum = item.album?.takeIf { it.isNotBlank() }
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
        exoPlayer.seekTo(notice.previousPositionMs)
        _uiState.update { it.copy(lastSkippedSponsor = null) }
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        exoPlayer.seekTo(clamped)
        _uiState.update { it.copy(positionMs = clamped) }
        persistCurrentSessionNow(positionOverrideMs = clamped)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2.5f)
        exoPlayer.setPlaybackSpeed(clamped)
        _uiState.update { it.copy(playbackSpeed = clamped) }
    }

    fun toggleShuffle() {
        _uiState.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        val next = when (_uiState.value.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        exoPlayer.repeatMode = next
        _uiState.update { it.copy(repeatMode = next) }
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
        val nextIdx = if (state.shuffleEnabled && state.queue.size > 1) {
            val candidates = state.queue.indices.filter { it != state.queueIndex }
            candidates.random()
        } else {
            val candidate = state.queueIndex + 1
            if (candidate < state.queue.size) candidate
            else if (state.repeatMode == Player.REPEAT_MODE_ALL) 0
            else return
        }
        playItem(
            item = state.queue[nextIdx],
            preferredMode = state.playbackMode,
            queue = state.queue,
            startIndex = nextIdx,
            queueOrigins = state.queueOrigins
        )
    }

    fun skipPrevious() {
        val state = _uiState.value
        if (exoPlayer.currentPosition > 3500L || state.queue.isEmpty()) {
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
                queueOrigins = state.queueOrigins
            )
        }
    }

    private fun handlePlaybackEnded() {
        val state = _uiState.value
        if (state.repeatMode == Player.REPEAT_MODE_ONE) {
            exoPlayer.seekTo(0L)
            exoPlayer.play()
            return
        }
        val hasNext = state.queueIndex + 1 < state.queue.size || state.repeatMode == Player.REPEAT_MODE_ALL || state.shuffleEnabled
        if (hasNext && state.queue.size > 1) {
            skipNext()
        } else if (!hasNext && state.autoplayEnabled && state.suggestions.isNotEmpty()) {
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
            }
        }
    }

    fun stopAndClear() {
        playGeneration.incrementAndGet()
        loadJob?.cancel()
        sponsorJob?.cancel()
        counterpartJob?.cancel()
        lyricsJob?.cancel()
        lyricsCandidatesJob?.cancel()
        likeStatusJob?.cancel()
        subtitleJob?.cancel()
        suggestionsJob?.cancel()
        metadataPublishJob?.cancel()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _currentMediaMetadata.value = MediaMetadata.EMPTY
        _uiState.value = PlayerUiState()
        scope.launch(Dispatchers.IO) {
            runCatching { settingsRepository.saveLastPlaybackSession(null) }
        }
    }
}
