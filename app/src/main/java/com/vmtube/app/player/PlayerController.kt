@file:OptIn(UnstableApi::class)

package com.vmtube.app.player

import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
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
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.vmtube.app.cast.CastManager
import com.vmtube.app.core.log.AppLogger
import com.vmtube.cast.protocol.CastCommand
import com.vmtube.cast.protocol.CastEvent
import com.vmtube.cast.protocol.CastLyricLine
import com.vmtube.cast.protocol.CastLyricSyllable
import com.vmtube.cast.protocol.CastLyricsPayload
import com.vmtube.cast.protocol.CastPaletteColors
import com.vmtube.cast.protocol.CastPaletteExtractor
import com.vmtube.cast.protocol.CastSponsorSegment
import com.vmtube.cast.protocol.CastSubtitleCue
import com.vmtube.cast.protocol.CastTrackPayload
import com.vmtube.cast.protocol.CastTransitionMath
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
import com.vmtube.app.core.model.SponsorBlockSkipMode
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
    val isAutoPlayPending: Boolean = false,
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
    val activeSponsorPrompt: SponsorBlockSegment? = null,
    val resumePromptPositionMs: Long? = null,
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
    val videoSessionKey: Long = 0L,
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
    private val castManager: CastManager,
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

    private val isTelevisionDevice: Boolean = runCatching {
        val uiMode = context.getSystemService(UiModeManager::class.java)
        uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }.getOrDefault(false)

    private fun isSoftwareVideoCodecName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.startsWith("omx.google.") ||
            lower.startsWith("c2.android.") ||
            ".sw." in lower
    }

    private val tvMediaCodecSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        val decoders = MediaCodecSelector.DEFAULT.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder
        )
        if (!MimeTypes.isVideo(mimeType)) {
            decoders
        } else {
            val hardware = decoders.filter {
                it.hardwareAccelerated && !it.softwareOnly && !isSoftwareVideoCodecName(it.name)
            }
            when {
                hardware.isNotEmpty() -> hardware
                // Block CPU software AV1 on Android TV so ExoPlayer falls back to hardware H.264/VP9/HEVC
                mimeType.equals("video/av01", ignoreCase = true) -> emptyList()
                else -> decoders
            }
        }
    }

    private fun createDeck(): ExoPlayer = if (isTelevisionDevice) {
        val renderersFactory = DefaultRenderersFactory(context)
            .setMediaCodecSelector(tvMediaCodecSelector)
            .setEnableDecoderFallback(true)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(20_000, 60_000, 1_500, 3_000)
            .build()
        ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(mediaAudioAttributes, false)
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
            .build()
    } else {
        ExoPlayer.Builder(context)
            .setAudioAttributes(mediaAudioAttributes, false)
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
    }

    private val deckA: ExoPlayer = createDeck()
    private val deckB: ExoPlayer = createDeck()

    private var activeDeck: ExoPlayer = deckA
    private var standbyDeck: ExoPlayer = deckB
    private var outgoingFadingDeck: ExoPlayer? = null
    private var activeDeckUsedVideo: Boolean = false
    private var pendingVideoPrepareDeck: ExoPlayer? = null
    private var pendingVideoPrepareRequestedAtMs: Long = 0L
    private var pendingVideoPrepareJob: Job? = null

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
    @Volatile
    private var sponsorBlockSkipMode: SponsorBlockSkipMode = SponsorBlockSkipMode.AUTO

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
        val loadedStreamId: String? = null,
        val deferredResumePositionMs: Long? = null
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
        val selectedAudioLanguage: String?,
        val streamUrl: String,
        val streamProtocol: String,
        val streamHeaders: Map<String, String> = emptyMap(),
        val secondaryAudioUrl: String? = null,
        val secondaryAudioHeaders: Map<String, String> = emptyMap()
    )

    private data class CastStreamSnapshot(
        val trackId: String,
        val item: MediaItem,
        val mode: PlaybackMode,
        val isOffline: Boolean,
        val hasLocalVideo: Boolean,
        val hasLocalAudio: Boolean,
        val displayThumbnailUrl: String,
        val streamUrl: String,
        val streamProtocol: String,
        val streamHeaders: Map<String, String> = emptyMap(),
        val secondaryAudioUrl: String? = null,
        val secondaryAudioHeaders: Map<String, String> = emptyMap(),
        val resolvedInfo: ResolvedMediaInfo? = null,
        val qualities: List<VideoQualityOption> = emptyList(),
        val selectedVideoHeight: Int? = null,
        val selectedAudioLanguage: String? = null,
        val loadedStreamId: String? = null,
        val localContentUri: Uri? = null
    )

    private data class CastPreparedTrack(
        val key: PreloadKey,
        val targetItem: MediaItem,
        val stream: CastStreamSnapshot,
        val manualOverride: com.vmtube.app.core.model.CounterpartOverride?,
        val startPositionMs: Long,
        val lyrics: SyncedLyrics? = null,
        val sponsorSegments: List<SponsorBlockSegment> = emptyList(),
        val palette: CastPaletteColors? = null,
        val deferredResumePositionMs: Long? = null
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

    private val castPaletteLock = Any()
    private val castPaletteCache = object : LinkedHashMap<String, CastPaletteColors>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CastPaletteColors>?): Boolean = size > 24
    }
    private var activeCastStream: CastStreamSnapshot? = null
    private var castPreloadJob: Job? = null
    private var castPreloadingKey: PreloadKey? = null
    private var castPreloadedTrack: CastPreparedTrack? = null
    private var castFailedPreloadKey: PreloadKey? = null
    private var castSyncedConnectionId: String? = null
    private val castLoadNonceGen = AtomicLong(0L)
    private var pendingCastLoadNonce: Long = 0L
    private var pendingCastLoadCommand: CastCommand.LoadTrack? = null
    private var lastTvConfirmedTrackId: String? = null
    private var lastTvConfirmedPlaybackMode: PlaybackMode? = null
    private var lastTvConfirmedStreamId: String? = null

    private fun beginPendingCastLoad(): Long {
        val nonce = castLoadNonceGen.incrementAndGet()
        pendingCastLoadNonce = nonce
        pendingCastLoadCommand = null
        return nonce
    }

    private fun clearPendingCastLoad(expectedNonce: Long? = null) {
        if (expectedNonce == null || (expectedNonce > 0L && pendingCastLoadNonce == expectedNonce)) {
            pendingCastLoadNonce = 0L
            pendingCastLoadCommand = null
        }
    }

    private fun clearConfirmedTvTrack() {
        lastTvConfirmedTrackId = null
        lastTvConfirmedPlaybackMode = null
        lastTvConfirmedStreamId = null
    }

    private fun parseCastPlaybackMode(raw: String?): PlaybackMode? = when {
        raw.equals("VIDEO", ignoreCase = true) -> PlaybackMode.VIDEO
        raw.equals("AUDIO", ignoreCase = true) -> PlaybackMode.AUDIO
        else -> null
    }

    private fun applyCastLoadFailureToUi(
        expectedToken: Long,
        expectedItemId: String,
        requestedMode: PlaybackMode?,
        message: String?
    ) {
        val rollbackMode = if (
            castManager.isConnected &&
            requestedMode != null &&
            lastTvConfirmedTrackId == expectedItemId &&
            lastTvConfirmedPlaybackMode != null &&
            lastTvConfirmedPlaybackMode != requestedMode
        ) {
            lastTvConfirmedPlaybackMode
        } else {
            null
        }
        _uiState.update { cur ->
            val active = cur.currentItem
            if (expectedToken != playGeneration.get() || active == null || active.id != expectedItemId) {
                cur
            } else if (rollbackMode != null) {
                cur.copy(
                    playbackMode = rollbackMode,
                    displayThumbnailUrl = computeDisplayThumbnail(active, rollbackMode),
                    isLoadingStream = false,
                    isAutoPlayPending = false,
                    isBuffering = false,
                    isResolvingCounterpart = false,
                    errorMessage = message
                )
            } else {
                cur.copy(
                    isLoadingStream = false,
                    isAutoPlayPending = false,
                    isBuffering = false,
                    isResolvingCounterpart = false,
                    errorMessage = message
                )
            }
        }
    }

    private fun currentPositionMsForControl(): Long {
        val state = _uiState.value
        return if (castManager.isConnected || state.isLoadingStream) {
            state.positionMs.coerceAtLeast(0L)
        } else {
            activeDeck.currentPosition.coerceAtLeast(0L)
        }
    }

    private fun isPlayingForControl(): Boolean =
        if (castManager.isConnected) _uiState.value.isPlaying
        else (activeDeck.isPlaying || activeDeck.playWhenReady)

    @Volatile
    private var activeSubtitleCues: List<SubtitleCue> = emptyList()
    private val skippedSegmentIds = hashSetOf<String>()
    private val suppressedSegmentIds = hashSetOf<String>()

    private var cachedAudioInfo: ResolvedMediaInfo? = null
    private var cachedVideoInfo: ResolvedMediaInfo? = null
    private var streamRetryCount = 0
    @Volatile
    private var lastOnlineStreamLoadedAtMs: Long = 0L
    @Volatile
    private var activeLoadedStreamId: String? = null
    @Volatile
    private var activeQueueSourceTag: String? = null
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
                if (item != null && !castManager.isConnected) {
                    val deck = activeDeck
                    val pos = deck.currentPosition.coerceAtLeast(0L)
                    val bufPos = deck.bufferedPosition.coerceAtLeast(0L)
                    val dur = deck.duration.takeIf { it > 0 && it != C.TIME_UNSET }
                        ?: state.durationMs
                    val effectivePos = if (state.isLoadingStream) state.positionMs else pos
                    val effectiveBuf = if (state.isLoadingStream) 0L else bufPos
                    val effectiveDur = if (state.isLoadingStream) state.durationMs else dur
                    val subText = SubtitleParser.findActiveCueText(activeSubtitleCues, effectivePos)
                    _uiState.update {
                        val clearPrompt = !it.isLoadingStream &&
                            it.resumePromptPositionMs != null &&
                            effectivePos >= it.resumePromptPositionMs
                        it.copy(
                            positionMs = effectivePos,
                            bufferedPositionMs = effectiveBuf,
                            durationMs = effectiveDur,
                            currentSubtitleText = subText,
                            resumePromptPositionMs = if (clearPrompt) null else it.resumePromptPositionMs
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
                        evaluatePreloadAndCrossfade(latestState, effectivePos, effectiveDur)
                    }
                }
                delay(if (_uiState.value.isPlaying) 80L else 350L)
            }
        }

        scope.launch {
            settingsRepository.settingsFlow
                .map {
                    listOf(
                        it.autoplayEnabled,
                        it.preloadNextSeconds,
                        it.crossfadeSeconds,
                        it.sponsorBlockSkipMode
                    )
                }
                .distinctUntilChanged()
                .collect { values ->
                    val autoplay = values[0] as Boolean
                    val preloadSec = values[1] as Int
                    val crossSec = values[2] as Int
                    val skipMode = values[3] as SponsorBlockSkipMode
                    val prevPreload = preloadNextSeconds
                    val prevCrossfade = crossfadeSeconds
                    preloadNextSeconds = PlaybackTransitionEngine.normalizePreloadSeconds(preloadSec)
                    crossfadeSeconds = PlaybackTransitionEngine.normalizeCrossfadeSeconds(crossSec)
                    sponsorBlockSkipMode = skipMode
                    _uiState.update {
                        it.copy(
                            autoplayEnabled = autoplay,
                            activeSponsorPrompt = if (skipMode == SponsorBlockSkipMode.AUTO) null else it.activeSponsorPrompt
                        )
                    }
                    if (castManager.isConnected && (prevPreload != preloadNextSeconds || prevCrossfade != crossfadeSeconds)) {
                        castManager.sendCommand(
                            CastCommand.UpdateTransitionConfig(preloadNextSeconds, crossfadeSeconds)
                        )
                    }
                    if (preloadNextSeconds == 0 && crossfadeSeconds == 0) {
                        clearPreload(stopStandbyDeck = true)
                    } else if (prevPreload != preloadNextSeconds || prevCrossfade != crossfadeSeconds) {
                        invalidatePreloadIfUpcomingChanged()
                    }
                }
        }

        scope.launch {
            var prevConnectedId: String? = null
            castManager.state
                .map { it.connectedDevice?.id }
                .distinctUntilChanged()
                .collect { connectedId ->
                    withContext(Dispatchers.Main.immediate) {
                        if (connectedId != null) {
                            castSyncedConnectionId = null
                            handleCastAttached()
                        } else if (prevConnectedId != null) {
                            castAttachedForCurrentConnection = false
                            castSyncedConnectionId = null
                            handleCastDisconnected()
                        }
                        prevConnectedId = connectedId
                    }
                }
        }

        scope.launch {
            castManager.events.collect { event ->
                withContext(Dispatchers.Main.immediate) {
                    handleCastEvent(event)
                }
            }
        }
    }

    private fun cancelPendingVideoPrepare() {
        pendingVideoPrepareJob?.cancel()
        pendingVideoPrepareJob = null
        pendingVideoPrepareDeck = null
    }

    private fun recreateActiveDeckForTv(reason: String) {
        cancelPendingVideoPrepare()
        val old = activeDeck
        logger.info("PlayerController", "Recreating active TV deck ($reason)")
        runCatching {
            old.playWhenReady = false
            old.clearVideoSurface()
            old.stop()
            old.release()
        }
        val fresh = createDeck()
        attachDeckListener(fresh)
        activeDeck = fresh
        activeDeckUsedVideo = false
        _activePlayer.value = fresh
    }

    private fun prepareActiveVideoWhenSurfaceReady(deck: ExoPlayer, expectedToken: Long) {
        cancelPendingVideoPrepare()
        pendingVideoPrepareDeck = deck
        pendingVideoPrepareRequestedAtMs = SystemClock.elapsedRealtime()
        pendingVideoPrepareJob = scope.launch {
            delay(250L)
            if (pendingVideoPrepareDeck === deck && expectedToken == playGeneration.get()) {
                pendingVideoPrepareDeck = null
                pendingVideoPrepareJob = null
                logger.warn("PlayerController", "TV video prepare fallback after 250ms waiting for surface")
                deck.prepare()
            }
        }
    }

    private fun attachDeckListener(deck: ExoPlayer) {
        deck.addListener(object : Player.Listener {
            override fun onSurfaceSizeChanged(width: Int, height: Int) {
                if (deck === pendingVideoPrepareDeck && width > 0 && height > 0) {
                    val elapsed = (SystemClock.elapsedRealtime() - pendingVideoPrepareRequestedAtMs).coerceAtLeast(0L)
                    pendingVideoPrepareDeck = null
                    pendingVideoPrepareJob?.cancel()
                    pendingVideoPrepareJob = null
                    logger.info("PlayerController", "TV video surface ready (${width}x${height}) in ${elapsed}ms -> prepare()")
                    deck.prepare()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (deck !== activeDeck || castManager.isConnected) return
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
                    if (!castManager.isConnected && playbackState == Player.STATE_READY && preloadedTrack?.deck === deck) {
                        preloadedTrack = preloadedTrack?.copy(isReady = true)
                    }
                    return
                }
                if (castManager.isConnected) return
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
                if (castManager.isConnected) return

                val state = _uiState.value
                val item = state.currentItem
                if (!state.isOffline && item != null && streamRetryCount < 2) {
                    evictStreamCachesFor(item)
                    streamRetryCount += 1
                    val attempt = streamRetryCount
                    val freshStreamFailed = lastOnlineStreamLoadedAtMs > 0L &&
                        (System.currentTimeMillis() - lastOnlineStreamLoadedAtMs) < 15_000L
                    val escalateToYtDlp = attempt >= 2 || freshStreamFailed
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
                    _uiState.update {
                        it.copy(
                            isLoadingStream = true,
                            isAutoPlayPending = shouldPlay,
                            isBuffering = false,
                            errorMessage = null
                        )
                    }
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
                                useFallbackClients = escalateToYtDlp,
                                preferProgressiveFallback = false,
                                forceYtDlp = escalateToYtDlp
                            )
                        } catch (_: CancellationException) {
                        } catch (t: Throwable) {
                            logger.error("PlayerController", "Recovery retry #$attempt failed", t)
                            _uiState.update {
                                it.copy(
                                    isLoadingStream = false,
                                    isAutoPlayPending = false,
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
                        isAutoPlayPending = false,
                        errorMessage = error.localizedMessage ?: "Playback error"
                    )
                }
            }
        })
    }

    private fun evictStreamCachesFor(item: MediaItem) {
        innertubeClient.evictFastPlayerCache(item.id)
        item.counterpartAudioId?.let { innertubeClient.evictFastPlayerCache(it) }
        item.counterpartVideoId?.let { innertubeClient.evictFastPlayerCache(it) }
        activeLoadedStreamId?.let { innertubeClient.evictFastPlayerCache(it) }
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

    fun ensureServiceConnected() {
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
            if (castManager.isConnected || state.isLoadingStream) {
                state.positionMs.coerceAtLeast(0L)
            } else {
                activeDeck.currentPosition.coerceAtLeast(0L)
            }
        }
        val liveDur = (if (castManager.isConnected || state.isLoadingStream) null else activeDeck.duration.takeIf { it > 0L && it != C.TIME_UNSET })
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
            if (castManager.isConnected || state.isLoadingStream) {
                state.positionMs.coerceAtLeast(0L)
            } else {
                exoPlayer.currentPosition.coerceAtLeast(0L)
            }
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

    suspend fun adoptSyncedPlaybackSessionIfIdle(
        session: SavedPlaybackSession,
        force: Boolean = false
    ): Boolean {
        if (session.currentItem.id.isBlank()) return false
        return withContext(Dispatchers.Main.immediate) {
            val cur = _uiState.value
            if (!force && (cur.isPlaying || cur.hasUserStartedPlayback || castManager.isConnected)) {
                return@withContext false
            }
            val queue = session.queue.ifEmpty { listOf(session.currentItem) }
            val safeIdx = session.queueIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0))
            playItem(
                item = session.currentItem,
                preferredMode = session.playbackMode,
                queue = queue,
                startIndex = safeIdx,
                startPositionMs = session.positionMs.coerceAtLeast(0L),
                autoPlay = false,
                queueOrigins = session.queueOrigins,
                useSavedProgress = false
            )
            true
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
        useSavedProgress: Boolean = true,
        queueSourceTag: String? = null,
        deferSavedProgressToPrompt: Boolean = false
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
        activeCastStream = null
        clearPendingCastLoad()
        castFailedPreloadKey = null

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
        val resumeDecision = WatchProgressPolicy.resolveStartAndPromptPosition(
            local = savedProgress,
            remoteWatchedPercentHint = normalizedItem.watchedPercentHint,
            itemDurationSeconds = normalizedItem.durationSeconds,
            explicitStartPositionMs = startPositionMs.coerceAtLeast(0L),
            isVideoEligible = isVideoEligible,
            useSavedProgress = useSavedProgress,
            deferSavedProgressToPrompt = deferSavedProgressToPrompt && resolvedInitialMode == PlaybackMode.VIDEO
        )
        val effectiveStartPositionMs = resumeDecision.startPositionMs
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
        activeQueueSourceTag = when {
            queueSourceTag != null -> queueSourceTag
            queue === _uiState.value.queue -> activeQueueSourceTag
            else -> null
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
                isAutoPlayPending = autoPlay,
                hasUserStartedPlayback = it.hasUserStartedPlayback || autoPlay,
                positionMs = effectiveStartPositionMs,
                durationMs = (normalizedItem.durationSeconds ?: 0L) * 1000L,
                availableVideoQualities = emptyList(),
                selectedVideoHeight = null,
                availableAudioTracks = emptyList(),
                selectedAudioLanguage = null,
                sponsorSegments = emptyList(),
                lastSkippedSponsor = null,
                activeSponsorPrompt = null,
                resumePromptPositionMs = resumeDecision.resumePromptPositionMs,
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
                    if (castManager.isConnected) {
                        sendCastMetadataUpdate(updatedCur, updatedState.displayThumbnailUrl)
                    }
                    if (CounterpartOverridePolicy.shouldAllowAutoAudioUpgrade(liveOverride)) {
                        maybeUpgradePlayingAudioStream(
                            activeItemId = normalizedItem.id,
                            discoveredAudioId = match?.audioId,
                            expectedToken = token
                        )
                    }
                    if (CounterpartOverridePolicy.shouldAllowAutoVideoUpgrade(liveOverride)) {
                        maybeUpgradePlayingVideoStream(
                            activeItemId = normalizedItem.id,
                            discoveredVideoId = match?.videoId,
                            expectedToken = token
                        )
                    }
                }
            }
        }

        val playCastNonce = if (castManager.isConnected) beginPendingCastLoad() else 0L
        loadJob = scope.launch {
            try {
                recordWatchAccordingToSettings(normalizedItem, resolvedInitialMode)
                startSponsorBlockFetch(normalizedItem.id)

                val localUri = when (resolvedInitialMode) {
                    PlaybackMode.VIDEO -> downloadedVideo?.videoUri?.takeIf { hasLocalVideo }
                    PlaybackMode.AUDIO -> downloadedAudio?.audioUri?.takeIf { hasLocalAudio }
                }

                if (!localUri.isNullOrBlank()) {
                    val localMediaId = if (resolvedInitialMode == PlaybackMode.VIDEO) {
                        localVideoMediaId
                    } else {
                        localAudioMediaId
                    }
                    if (castManager.isConnected) {
                        loadLocalForCast(
                            item = normalizedItem,
                            mode = resolvedInitialMode,
                            uri = Uri.parse(localUri),
                            startPositionMs = effectiveStartPositionMs,
                            autoPlay = autoPlay,
                            displayThumb = initialThumb,
                            hasLocalVideo = hasLocalVideo,
                            hasLocalAudio = hasLocalAudio,
                            expectedPlayToken = token,
                            localMediaId = localMediaId,
                            castLoadNonce = playCastNonce
                        )
                    } else {
                        prepareLocalUri(
                            item = normalizedItem,
                            uri = Uri.parse(localUri),
                            startPositionMs = effectiveStartPositionMs,
                            autoPlay = autoPlay,
                            displayThumb = initialThumb
                        )
                        _uiState.update { cur ->
                            if (token != playGeneration.get() || cur.currentItem?.id != normalizedItem.id) cur
                            else cur.copy(isOffline = true, isLoadingStream = false, isAutoPlayPending = false)
                        }
                    }
                    persistCurrentSessionNow(positionOverrideMs = effectiveStartPositionMs)
                    return@launch
                }

                val needsInitialCounterpart = when (resolvedInitialMode) {
                    PlaybackMode.AUDIO -> CounterpartMatcher.needsAudioCounterpartResolution(normalizedItem)
                    PlaybackMode.VIDEO -> CounterpartMatcher.needsVideoCounterpartResolution(normalizedItem)
                }
                if (needsInitialCounterpart) {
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
                    expectedPlayToken = token,
                    castLoadNonce = playCastNonce
                )
                persistCurrentSessionNow(positionOverrideMs = effectiveStartPositionMs)
            } catch (_: CancellationException) {
                // Normal cancellation when user picks another item
            } catch (t: Throwable) {
                clearPendingCastLoad(playCastNonce)
                logger.error("PlayerController", "Failed to start playback for ${normalizedItem.id}", t)
                _uiState.update {
                    it.copy(
                        isLoadingStream = false,
                        isAutoPlayPending = false,
                        isBuffering = false,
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
        if (CastModeSyncPolicy.shouldSkipModeSwitch(
                currentUiMode = state.playbackMode,
                targetMode = targetMode,
                isLoadingStream = state.isLoadingStream,
                isCastConnected = castManager.isConnected,
                lastTvConfirmedMode = if (lastTvConfirmedTrackId == rawItem.id) lastTvConfirmedPlaybackMode else null,
                hasPendingCastLoad = pendingCastLoadCommand != null || pendingCastLoadNonce != 0L,
                hasError = !state.errorMessage.isNullOrBlank()
            )
        ) {
            return
        }

        val liveOverride = database.getCounterpartOverrideSync(rawItem.id)
        val item = CounterpartOverridePolicy.applyOverride(rawItem, liveOverride)

        val resumePos = currentPositionMsForControl()
        if (state.playbackMode == PlaybackMode.VIDEO) {
            saveCurrentVideoWatchProgress(positionOverrideMs = resumePos)
        }
        val shouldPlay = isPlayingForControl()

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
        ensureServiceConnected()
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        activeCastStream = null
        val castNonce = if (castManager.isConnected) beginPendingCastLoad() else 0L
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
                resumePromptPositionMs = null,
                errorMessage = null
            )
        }
        publishMediaMetadata(item, previewThumb, switchToken)

        if (!localUri.isNullOrBlank()) {
            val localMediaId = if (targetMode == PlaybackMode.VIDEO) localVideoMediaId else localAudioMediaId
            if (castManager.isConnected) {
                _uiState.update { it.copy(isOffline = true, isLoadingStream = true, isAutoPlayPending = shouldPlay) }
                loadJob = scope.launch {
                    try {
                        loadLocalForCast(
                            item = item,
                            mode = targetMode,
                            uri = Uri.parse(localUri),
                            startPositionMs = resumePos,
                            autoPlay = shouldPlay,
                            displayThumb = previewThumb,
                            hasLocalVideo = hasLocalVideo,
                            hasLocalAudio = hasLocalAudio,
                            expectedPlayToken = switchToken,
                            localMediaId = localMediaId,
                            castLoadNonce = castNonce
                        )
                        persistCurrentSessionNow(positionOverrideMs = resumePos)
                    } catch (_: CancellationException) {
                    } catch (t: Throwable) {
                        clearPendingCastLoad(castNonce)
                        logger.error("PlayerController", "Local Cast mode switch failed", t)
                        applyCastLoadFailureToUi(switchToken, item.id, targetMode, t.message ?: "Mode switch failed")
                    }
                }
            } else {
                prepareLocalUri(
                    item = item,
                    uri = Uri.parse(localUri),
                    startPositionMs = resumePos,
                    autoPlay = shouldPlay,
                    displayThumb = previewThumb
                )
                _uiState.update { it.copy(isOffline = true, isLoadingStream = false, isAutoPlayPending = false) }
            }
            return
        }

        // Switch online (resolving official YT Music Song <-> Music Video counterpart when available)
        val needsCounterpartResolve = (targetMode == PlaybackMode.VIDEO && item.counterpartVideoId == null) ||
            (targetMode == PlaybackMode.AUDIO && item.counterpartAudioId == null)

        _uiState.update {
            it.copy(
                isLoadingStream = true,
                isAutoPlayPending = shouldPlay,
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
                    expectedPlayToken = switchToken,
                    castLoadNonce = castNonce
                )
                persistCurrentSessionNow(positionOverrideMs = resumePos)
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                clearPendingCastLoad(castNonce)
                logger.error("PlayerController", "Mode switch failed", t)
                applyCastLoadFailureToUi(switchToken, item.id, targetMode, t.message ?: "Mode switch failed")
            }
        }
    }

    fun selectVideoQuality(height: Int) {
        val state = _uiState.value
        val item = state.currentItem ?: return
        if (state.isOffline || state.playbackMode != PlaybackMode.VIDEO) return

        // Seamless instant track switch on active HLS streams (local player only; TV reloads with constraint)
        if (!castManager.isConnected && state.resolvedInfo?.hlsManifestUrl != null) {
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

        val resumePos = currentPositionMsForControl()
        if (state.playbackMode == PlaybackMode.VIDEO) {
            saveCurrentVideoWatchProgress(positionOverrideMs = resumePos)
        }
        val shouldPlay = isPlayingForControl()

        loadJob?.cancel()
        ensureServiceConnected()
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        failedPreloadKey = null
        pendingShuffleNextIndex = null
        streamRetryCount = 0
        _uiState.update {
            it.copy(
                selectedVideoHeight = height,
                isLoadingStream = true,
                isAutoPlayPending = shouldPlay,
                errorMessage = null
            )
        }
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
                _uiState.update { it.copy(isLoadingStream = false, isAutoPlayPending = false, errorMessage = t.message) }
            }
        }
    }

    fun selectAudioTrack(language: String) {
        val state = _uiState.value
        val item = state.currentItem ?: return
        if (state.isOffline) return

        if (!castManager.isConnected && state.resolvedInfo?.hlsManifestUrl != null) {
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

        val resumePos = currentPositionMsForControl()
        if (state.playbackMode == PlaybackMode.VIDEO) {
            saveCurrentVideoWatchProgress(positionOverrideMs = resumePos)
        }
        val shouldPlay = isPlayingForControl()

        loadJob?.cancel()
        ensureServiceConnected()
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        failedPreloadKey = null
        pendingShuffleNextIndex = null
        streamRetryCount = 0
        _uiState.update {
            it.copy(
                selectedAudioLanguage = language,
                isLoadingStream = true,
                isAutoPlayPending = shouldPlay,
                errorMessage = null
            )
        }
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
                _uiState.update { it.copy(isLoadingStream = false, isAutoPlayPending = false, errorMessage = t.message) }
            }
        }
    }

    fun toggleRomaji() {
        _uiState.update { it.copy(showRomaji = !it.showRomaji) }
        sendCastLyricsUpdateIfConnected()
    }

    fun setCastShowLyricsOnTv(enabled: Boolean) {
        castManager.setShowLyricsOnTv(enabled)
        sendCastLyricsUpdateIfConnected()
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
            transitionDirection = if (index < state.queueIndex) -1 else 1,
            deferSavedProgressToPrompt = true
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

    fun retryCurrentPlayback() {
        val cur = _uiState.value
        val item = cur.currentItem ?: return
        evictStreamCachesFor(item)
        streamRetryCount = 0
        playItem(
            item = item,
            preferredMode = cur.playbackMode,
            queue = cur.queue.ifEmpty { listOf(item) },
            startIndex = cur.queueIndex.coerceIn(0, (cur.queue.size - 1).coerceAtLeast(0)),
            startPositionMs = cur.positionMs.coerceAtLeast(0L),
            autoPlay = true,
            useSavedProgress = false
        )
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
            sendCastLyricsUpdateIfConnected()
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
        val resumePos = currentPositionMsForControl()
        if (state.playbackMode == PlaybackMode.VIDEO) {
            saveCurrentVideoWatchProgress(positionOverrideMs = resumePos)
        }
        val shouldPlay = isPlayingForControl()

        loadJob?.cancel()
        counterpartJob?.cancel()
        ensureServiceConnected()
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        activeCastStream = null
        val castNonce = if (castManager.isConnected) beginPendingCastLoad() else 0L
        failedPreloadKey = null
        pendingShuffleNextIndex = null
        streamRetryCount = 0

        _uiState.update { cur ->
            if (cur.currentItem?.id != item.id) cur
            else cur.copy(
                isLoadingStream = true,
                isAutoPlayPending = shouldPlay,
                isResolvingCounterpart = false,
                errorMessage = null
            )
        }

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
                        val nextLoading = castManager.isConnected || localUri.isNullOrBlank()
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
                            isBuffering = if (castManager.isConnected) true else cur.isBuffering,
                            isLoadingStream = nextLoading,
                            isAutoPlayPending = if (nextLoading) shouldPlay else false,
                            errorMessage = null
                        )
                    }
                }
                if (token != playGeneration.get()) return@launch

                publishMediaMetadata(updatedItem, nextThumb, token)
                if (!localUri.isNullOrBlank()) {
                    val localMediaId = if (targetMode == PlaybackMode.VIDEO) localVideoId else localAudioId
                    if (castManager.isConnected) {
                        loadLocalForCast(
                            item = updatedItem,
                            mode = targetMode,
                            uri = Uri.parse(localUri),
                            startPositionMs = resumePos,
                            autoPlay = shouldPlay,
                            displayThumb = nextThumb,
                            hasLocalVideo = hasLocalVideo,
                            hasLocalAudio = hasLocalAudio,
                            expectedPlayToken = token,
                            localMediaId = localMediaId,
                            castLoadNonce = castNonce
                        )
                    } else {
                        prepareLocalUri(
                            item = updatedItem,
                            uri = Uri.parse(localUri),
                            startPositionMs = resumePos,
                            autoPlay = shouldPlay,
                            displayThumb = nextThumb
                        )
                        _uiState.update { cur ->
                            if (token != playGeneration.get() || cur.currentItem?.id != item.id) cur
                            else cur.copy(isOffline = true, isLoadingStream = false, isAutoPlayPending = false)
                        }
                    }
                } else {
                    loadOnlineAndPlay(
                        item = updatedItem,
                        mode = targetMode,
                        startPositionMs = resumePos,
                        autoPlay = shouldPlay,
                        requestedHeight = state.selectedVideoHeight,
                        requestedAudioLang = state.selectedAudioLanguage,
                        expectedPlayToken = token,
                        castLoadNonce = castNonce
                    )
                }
                persistCurrentSessionNow(positionOverrideMs = resumePos)
                logger.info("PlayerController", "Manual $targetMode counterpart linked for ${item.id} -> ${candidate.id}")
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                clearPendingCastLoad(castNonce)
                logger.error("PlayerController", "Manual counterpart selection failed for ${item.id}", t)
                applyCastLoadFailureToUi(token, item.id, targetMode, t.message ?: "Failed to switch counterpart")
            }
        }
    }

    fun resetManualCounterpart(targetMode: PlaybackMode) {
        val state = _uiState.value
        val item = state.currentItem ?: return
        val token = playGeneration.get()
        val resumePos = currentPositionMsForControl()
        if (state.playbackMode == PlaybackMode.VIDEO) {
            saveCurrentVideoWatchProgress(positionOverrideMs = resumePos)
        }
        val shouldPlay = isPlayingForControl()
        val reloadActiveStream = state.playbackMode == targetMode

        loadJob?.cancel()
        counterpartJob?.cancel()
        if (reloadActiveStream || activeCastStream?.mode == targetMode) {
            activeCastStream = null
        }
        val castNonce = if (reloadActiveStream && castManager.isConnected) beginPendingCastLoad() else 0L
        if (reloadActiveStream) {
            ensureServiceConnected()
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
                isAutoPlayPending = if (reloadActiveStream) shouldPlay else cur.isAutoPlayPending,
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
                        val localMediaId = if (targetMode == PlaybackMode.VIDEO) localVideoId else localAudioId
                        if (castManager.isConnected) {
                            loadLocalForCast(
                                item = resolvedItem,
                                mode = targetMode,
                                uri = Uri.parse(localUri),
                                startPositionMs = resumePos,
                                autoPlay = shouldPlay,
                                displayThumb = activeThumb,
                                hasLocalVideo = hasLocalVideo,
                                hasLocalAudio = hasLocalAudio,
                                expectedPlayToken = token,
                                localMediaId = localMediaId,
                                castLoadNonce = castNonce
                            )
                        } else {
                            prepareLocalUri(
                                item = resolvedItem,
                                uri = Uri.parse(localUri),
                                startPositionMs = resumePos,
                                autoPlay = shouldPlay,
                                displayThumb = activeThumb
                            )
                            _uiState.update { cur ->
                                if (token != playGeneration.get() || cur.currentItem?.id != item.id) cur
                                else cur.copy(isOffline = true, isLoadingStream = false, isAutoPlayPending = false)
                            }
                        }
                    } else {
                        loadOnlineAndPlay(
                            item = resolvedItem,
                            mode = targetMode,
                            startPositionMs = resumePos,
                            autoPlay = shouldPlay,
                            requestedHeight = state.selectedVideoHeight,
                            requestedAudioLang = state.selectedAudioLanguage,
                            expectedPlayToken = token,
                            castLoadNonce = castNonce
                        )
                    }
                    persistCurrentSessionNow(positionOverrideMs = resumePos)
                }
                logger.info("PlayerController", "Reset manual $targetMode counterpart for ${item.id}")
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                clearPendingCastLoad(castNonce)
                logger.error("PlayerController", "Reset manual counterpart failed for ${item.id}", t)
                applyCastLoadFailureToUi(
                    expectedToken = token,
                    expectedItemId = item.id,
                    requestedMode = if (reloadActiveStream) targetMode else null,
                    message = t.message ?: "Failed to reset counterpart"
                )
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

    fun appendTracksToQueueSource(
        sourceTag: String,
        newItems: List<MediaItem>,
        shuffleInserted: Boolean = false
    ) {
        if (sourceTag.isBlank() || activeQueueSourceTag != sourceTag || newItems.isEmpty()) return
        val cleaned = newItems.filter { it.id.isNotBlank() && !it.isPlaylist }.map { m ->
            m.copy(thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(m.thumbnailUrl, m.id))
        }
        if (cleaned.isEmpty()) return
        var addedAny = false
        _uiState.update { cur ->
            if (activeQueueSourceTag != sourceTag || cur.queue.isEmpty()) return@update cur
            val seen = cur.queue.mapTo(HashSet()) { it.id }
            val unique = cleaned.filter { seen.add(it.id) }
            if (unique.isEmpty()) return@update cur
            addedAny = true
            val toAppend = if (shuffleInserted) unique.shuffled() else unique
            val baseOrigins = QueueEditor.normalizeOrigins(cur.queue.size, cur.queueOrigins)
            cur.copy(
                queue = cur.queue + toAppend,
                queueOrigins = baseOrigins + List(toAppend.size) { QueueOrigin.CONTEXT }
            )
        }
        if (addedAny) {
            persistCurrentSessionNow()
            invalidatePreloadIfUpcomingChanged()
        }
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
            if (castManager.isConnected) {
                invalidatePreloadIfUpcomingChanged()
            }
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
            sendCastSubtitlesUpdateIfConnected(item.id, false, emptyList())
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
                val pos = currentPositionMsForControl()
                _uiState.update {
                    it.copy(currentSubtitleText = SubtitleParser.findActiveCueText(cues, pos))
                }
                sendCastSubtitlesUpdateIfConnected(item.id, true, cues)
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
            if (fetched != null && _uiState.value.currentItem?.id == item.id) {
                sendCastLyricsUpdateIfConnected()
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
        val targetContentMode = CastModeSyncPolicy.resolveTargetContentMode(
            itemContentMode = item.contentMode,
            targetPlaybackMode = mode,
            hasCounterpartAudioId = !cpAudioId.isNullOrBlank()
        )
        val targetUrl = MediaItem.buildWatchUrl(targetId, targetContentMode)

        val info = when {
            !forceRefresh && !useFallbackClients && !forceYtDlp && cachedInfoOverride?.id == targetId -> cachedInfoOverride
            !forceYtDlp && !useFallbackClients -> {
                innertubeClient.fetchPlayerStreamsFast(
                    videoId = targetId,
                    language = settings.language,
                    contentMode = targetContentMode,
                    forceRefresh = forceRefresh,
                    cookieHeader = effectiveCookie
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
        val resolvedStreamUrl: String
        val resolvedStreamProtocol: String
        val resolvedStreamHeaders: Map<String, String>
        var resolvedSecondaryAudioUrl: String? = null
        var resolvedSecondaryAudioHeaders: Map<String, String> = emptyMap()
        val mediaSource: MediaSource = if (useFastHls) {
            val hlsUrl = info.hlsManifestUrl!!
            resolvedStreamUrl = hlsUrl
            resolvedStreamProtocol = "m3u8_native"
            resolvedStreamHeaders = info.hlsHeaders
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

            resolvedStreamUrl = audioOpt.url
            resolvedStreamProtocol = audioOpt.protocol
            resolvedStreamHeaders = audioOpt.headers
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

            resolvedStreamUrl = pickedVideo.url
            resolvedStreamProtocol = pickedVideo.protocol
            resolvedStreamHeaders = pickedVideo.headers
            if (logStreamChoice) {
                logger.info(
                    "PlayerController",
                    "Playing VIDEO id=${pickedVideo.id} protocol=${pickedVideo.protocol} ext=${pickedVideo.ext} height=${pickedVideo.height} hasAudio=${pickedVideo.hasAudio} audioId=${pickedAudio?.id}"
                )
            }
            if (!pickedVideo.hasAudio && pickedAudio != null) {
                resolvedSecondaryAudioUrl = pickedAudio.url
                resolvedSecondaryAudioHeaders = pickedAudio.headers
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
            selectedAudioLanguage = pickedAudio?.language ?: requestedAudioLang,
            streamUrl = resolvedStreamUrl,
            streamProtocol = resolvedStreamProtocol,
            streamHeaders = resolvedStreamHeaders,
            secondaryAudioUrl = resolvedSecondaryAudioUrl,
            secondaryAudioHeaders = resolvedSecondaryAudioHeaders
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
        cachedInfoOverride: ResolvedMediaInfo? = null,
        expectedPlayToken: Long = playGeneration.get(),
        castLoadNonce: Long = 0L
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
            cachedInfoOverride = cachedInfoOverride ?: cacheOverride,
            logStreamChoice = true
        )
        if (expectedPlayToken != playGeneration.get()) return
        lastOnlineStreamLoadedAtMs = System.currentTimeMillis()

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

        val castConnected = castManager.isConnected
        if (!castConnected) {
            withContext(Dispatchers.Main.immediate) {
                if (expectedPlayToken != playGeneration.get()) return@withContext
                if (isTelevisionDevice) {
                    if (activeDeckUsedVideo) {
                        recreateActiveDeckForTv("load_$mode")
                    } else {
                        cancelPendingVideoPrepare()
                        activeDeck.stop()
                        activeDeck.clearMediaItems()
                    }
                }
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
                activeLoadedStreamId = prepared.targetId
                if (isTelevisionDevice && mode == PlaybackMode.VIDEO) {
                    activeDeckUsedVideo = true
                    deck.playWhenReady = allowPlay
                    deck.setMediaSource(prepared.mediaSource, safeStartPositionMs)
                    _uiState.update { it.copy(videoSessionKey = it.videoSessionKey + 1L) }
                    prepareActiveVideoWhenSurfaceReady(deck, expectedPlayToken)
                } else {
                    if (isTelevisionDevice) {
                        activeDeckUsedVideo = false
                    }
                    deck.setMediaSource(prepared.mediaSource, safeStartPositionMs)
                    deck.prepare()
                    deck.playWhenReady = allowPlay
                }
            }
        } else {
            activeLoadedStreamId = prepared.targetId
        }

        if (expectedPlayToken != playGeneration.get()) return

        _uiState.update { cur ->
            // Critical guard: never overwrite UI state if the user/queue moved to another track or mode
            if (expectedPlayToken != playGeneration.get() || cur.currentItem?.id != item.id || cur.playbackMode != mode) {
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
            val mergedThumb = computeDisplayThumbnail(mergedItem, mode)
            cur.copy(
                currentItem = mergedItem,
                resolvedInfo = info,
                isOffline = false,
                isLoadingStream = false,
                isAutoPlayPending = false,
                isBuffering = if (castConnected) true else cur.isBuffering,
                isPlaying = if (castConnected) autoPlay else cur.isPlaying,
                hasUserStartedPlayback = cur.hasUserStartedPlayback || (castConnected && autoPlay),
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
        if (expectedPlayToken == playGeneration.get() &&
            postItem != null &&
            postItem.id == item.id &&
            postState.playbackMode == mode
        ) {
            publishMediaMetadata(postItem, postState.displayThumbnailUrl, expectedPlayToken)
            if (castConnected && castManager.isConnected) {
                val effectiveNonce = if (castLoadNonce > 0L) castLoadNonce else beginPendingCastLoad()
                val snapshot = CastStreamSnapshot(
                    trackId = postItem.id,
                    item = postItem,
                    mode = mode,
                    isOffline = false,
                    hasLocalVideo = postState.hasLocalVideo,
                    hasLocalAudio = postState.hasLocalAudio,
                    displayThumbnailUrl = postState.displayThumbnailUrl,
                    streamUrl = prepared.streamUrl,
                    streamProtocol = prepared.streamProtocol,
                    streamHeaders = prepared.streamHeaders,
                    secondaryAudioUrl = prepared.secondaryAudioUrl,
                    secondaryAudioHeaders = prepared.secondaryAudioHeaders,
                    resolvedInfo = info,
                    qualities = prepared.qualities,
                    selectedVideoHeight = if (prepared.useFastHls) {
                        requestedHeight ?: settings.previewVideoQuality.toIntOrNull()
                    } else {
                        prepared.activeHeight
                    },
                    selectedAudioLanguage = prepared.selectedAudioLanguage,
                    loadedStreamId = prepared.targetId
                )
                activeCastStream = snapshot
                sendCastTrackPayloadForCurrent(
                    snapshot = snapshot,
                    startPositionMs = safeStartPositionMs,
                    autoPlay = autoPlay,
                    expectedToken = expectedPlayToken,
                    loadNonce = effectiveNonce
                )
            }
        }
    }

    private fun prepareLocalUri(
        item: MediaItem,
        uri: Uri,
        startPositionMs: Long,
        autoPlay: Boolean,
        displayThumb: String = computeDisplayThumbnail(item, _uiState.value.playbackMode)
    ) {
        val isVideo = _uiState.value.playbackMode == PlaybackMode.VIDEO
        if (isTelevisionDevice) {
            if (activeDeckUsedVideo) {
                recreateActiveDeckForTv("local_${_uiState.value.playbackMode}")
            } else {
                cancelPendingVideoPrepare()
                activeDeck.stop()
                activeDeck.clearMediaItems()
            }
        }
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
        if (isTelevisionDevice && isVideo) {
            activeDeckUsedVideo = true
            deck.playWhenReady = allowPlay
            deck.setMediaSource(source, startPositionMs)
            _uiState.update { it.copy(videoSessionKey = it.videoSessionKey + 1L) }
            prepareActiveVideoWhenSurfaceReady(deck, playGeneration.get())
        } else {
            if (isTelevisionDevice) {
                activeDeckUsedVideo = false
            }
            deck.setMediaSource(source, startPositionMs)
            deck.prepare()
            deck.playWhenReady = allowPlay
        }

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

    private fun videoCodecPriority(codec: String): Int {
        val lower = codec.lowercase()
        return when {
            lower.startsWith("avc1") || lower.contains("h264") -> 4
            lower.startsWith("vp9") || lower.startsWith("vp09") -> 3
            lower.startsWith("av01") -> 2
            else -> 1
        }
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
                        .thenByDescending { it.fps ?: 0 }
                        .thenByDescending { videoCodecPriority(it.codec) }
                        .thenBy { it.hasAudio }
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
                .thenBy { videoCodecPriority(it.codec) }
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
                if (castManager.isConnected && _uiState.value.currentItem?.id == videoId) {
                    sendCastSponsorSegmentsUpdate(videoId, emptyList())
                }
                return@launch
            }
            val segments = sponsorBlockClient.fetchSkipSegments(videoId, settings.sponsorBlockCategories)
            _uiState.update { it.copy(sponsorSegments = segments) }
            if (castManager.isConnected && _uiState.value.currentItem?.id == videoId) {
                sendCastSponsorSegmentsUpdate(videoId, segments)
            }
        }
    }

    private fun checkSponsorBlockAutoSkip(positionMs: Long) {
        val state = _uiState.value
        if (!state.isPlaying || state.sponsorSegments.isEmpty()) {
            if (state.activeSponsorPrompt != null) {
                _uiState.update { it.copy(activeSponsorPrompt = null) }
            }
            return
        }
        val posSec = positionMs / 1000.0
        val hit = state.sponsorSegments.firstOrNull { seg ->
            seg.enabled &&
                seg.id !in skippedSegmentIds &&
                seg.id !in suppressedSegmentIds &&
                posSec >= seg.startSec &&
                posSec < (seg.endSec - 0.35)
        }
        if (hit == null) {
            if (state.activeSponsorPrompt != null) {
                _uiState.update { it.copy(activeSponsorPrompt = null) }
            }
            return
        }

        if (sponsorBlockSkipMode == SponsorBlockSkipMode.MANUAL_PROMPT) {
            if (state.activeSponsorPrompt?.id != hit.id) {
                _uiState.update { it.copy(activeSponsorPrompt = hit) }
            }
            return
        }

        skippedSegmentIds.add(hit.id)
        val targetMs = (hit.endSec * 1000.0).toLong()
        if (castManager.isConnected) {
            castManager.sendCommand(CastCommand.Seek(targetMs))
        } else {
            exoPlayer.seekTo(targetMs)
        }
        _uiState.update {
            it.copy(
                activeSponsorPrompt = null,
                lastSkippedSponsor = SkippedSponsorNotice(
                    segmentId = hit.id,
                    category = hit.category,
                    previousPositionMs = positionMs
                )
            )
        }
    }

    fun confirmActiveSponsorSkip() {
        val state = _uiState.value
        val hit = state.activeSponsorPrompt ?: return
        skippedSegmentIds.add(hit.id)
        val targetMs = (hit.endSec * 1000.0).toLong()
        val prevPos = if (castManager.isConnected) state.positionMs else exoPlayer.currentPosition.coerceAtLeast(0L)
        if (castManager.isConnected) {
            castManager.sendCommand(CastCommand.Seek(targetMs))
        } else {
            exoPlayer.seekTo(targetMs)
        }
        _uiState.update {
            it.copy(
                activeSponsorPrompt = null,
                lastSkippedSponsor = SkippedSponsorNotice(
                    segmentId = hit.id,
                    category = hit.category,
                    previousPositionMs = prevPos
                )
            )
        }
    }

    fun dismissActiveSponsorPrompt() {
        val hit = _uiState.value.activeSponsorPrompt ?: return
        suppressedSegmentIds.add(hit.id)
        _uiState.update { it.copy(activeSponsorPrompt = null) }
    }

    fun undoLastSponsorSkip() {
        val notice = _uiState.value.lastSkippedSponsor ?: return
        suppressedSegmentIds.add(notice.segmentId)
        seekTo(notice.previousPositionMs)
        _uiState.update { it.copy(lastSkippedSponsor = null) }
    }

    private fun playInternal() {
        val state = _uiState.value
        if (state.currentItem == null) return
        ensureServiceConnected()
        if (castManager.isConnected) {
            if (state.durationMs > 0L && state.positionMs >= state.durationMs - 300L) {
                castManager.sendCommand(CastCommand.Seek(0L))
            }
            castManager.sendCommand(CastCommand.Play)
            _uiState.update {
                it.copy(
                    isPlaying = true,
                    hasUserStartedPlayback = true,
                    isAutoPlayPending = if (it.isLoadingStream) true else it.isAutoPlayPending
                )
            }
            return
        }
        if (state.isLoadingStream) {
            _uiState.update { it.copy(isAutoPlayPending = true, hasUserStartedPlayback = true) }
        }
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
        if (castManager.isConnected) {
            castManager.sendCommand(CastCommand.Pause)
            _uiState.update {
                if (it.isPlaying || it.isAutoPlayPending) it.copy(isPlaying = false, isAutoPlayPending = false) else it
            }
            return
        }
        activeDeck.pause()
        outgoingFadingDeck?.pause()
        unregisterNoisyReceiver()
        if (abandonFocus) {
            abandonAudioFocus()
        }
        _uiState.update {
            if (it.isPlaying || it.isAutoPlayPending) it.copy(isPlaying = false, isAutoPlayPending = false) else it
        }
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
        if (isPlayingForControl()) {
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
        if (castManager.isConnected) {
            castManager.sendCommand(CastCommand.Stop)
            _uiState.update { it.copy(isPlaying = false, isBuffering = false, isAutoPlayPending = false) }
            return
        }
        activeDeck.stop()
        unregisterNoisyReceiver()
        abandonAudioFocus()
        _uiState.update { it.copy(isPlaying = false, isBuffering = false, isAutoPlayPending = false) }
    }

    fun seekTo(positionMs: Long) {
        finishOutgoingFadeImmediately()
        val clamped = positionMs.coerceAtLeast(0L)
        if (castManager.isConnected) {
            castManager.sendCommand(CastCommand.Seek(clamped))
        } else {
            activeDeck.seekTo(clamped)
        }
        _uiState.update { it.copy(positionMs = clamped, resumePromptPositionMs = null) }
        persistCurrentSessionNow(positionOverrideMs = clamped)
        saveCurrentVideoWatchProgress(positionOverrideMs = clamped)
    }

    fun acceptResumePrompt() {
        val targetPos = _uiState.value.resumePromptPositionMs ?: return
        _uiState.update { it.copy(resumePromptPositionMs = null) }
        seekTo(targetPos)
    }

    fun dismissResumePrompt() {
        if (_uiState.value.resumePromptPositionMs != null) {
            _uiState.update { it.copy(resumePromptPositionMs = null) }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2.5f)
        if (castManager.isConnected) {
            castManager.sendCommand(CastCommand.SetSpeed(clamped))
        } else {
            activeDeck.setPlaybackSpeed(clamped)
            preloadedTrack?.deck?.let { deck ->
                if (deck !== outgoingFadingDeck) {
                    deck.setPlaybackSpeed(clamped)
                }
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
            transitionDirection = 1,
            deferSavedProgressToPrompt = true
        )
    }

    fun skipPrevious() {
        val state = _uiState.value
        if (currentPositionMsForControl() > 3500L || state.queue.isEmpty()) {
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
                transitionDirection = -1,
                deferSavedProgressToPrompt = true
            )
        }
    }

    private fun handlePlaybackEnded() {
        saveCurrentVideoWatchProgress(forceCompleted = true)
        val state = _uiState.value
        if (state.repeatMode == Player.REPEAT_MODE_ONE) {
            if (castManager.isConnected) {
                seekTo(0L)
                playInternal()
            } else {
                activeDeck.seekTo(0L)
                playInternal()
            }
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
        clearCastPreload(notifyCast = stopStandbyDeck)
        if (stopStandbyDeck && outgoingFadingDeck !== standbyDeck) {
            standbyDeck.volume = 0f
            standbyDeck.playWhenReady = false
            standbyDeck.stop()
            standbyDeck.clearMediaItems()
        }
    }

    private fun invalidatePreloadIfUpcomingChanged() {
        val state = _uiState.value
        if (castManager.isConnected) {
            invalidateCastPreloadIfUpcomingChanged()
            sendCastUpNextUpdate()
        }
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
        if (isTelevisionDevice && key.playbackMode == PlaybackMode.VIDEO) return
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

                    val offlineDeferredResumeMs = if (key.playbackMode == PlaybackMode.VIDEO) {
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
                        ).takeIf { it > 0L }
                    } else null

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
                        targetDeck.setMediaSource(source, 0L)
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
                            isReady = targetDeck.playbackState == Player.STATE_READY,
                            deferredResumePositionMs = offlineDeferredResumeMs
                        )
                        preloadingKey = null
                        logger.info("PlayerController", "Preloaded next ${normalizedNext.id} (mode=${key.playbackMode}, offline=true)")
                    }
                    return@launch
                }

                val settings = settingsRepository.current()
                val needsPreloadCounterpart = when (key.playbackMode) {
                    PlaybackMode.AUDIO -> CounterpartMatcher.needsAudioCounterpartResolution(normalizedNext)
                    PlaybackMode.VIDEO -> CounterpartMatcher.needsVideoCounterpartResolution(normalizedNext)
                }
                val preloadItem = if (needsPreloadCounterpart) {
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

                val onlineDeferredResumeMs = if (key.playbackMode == PlaybackMode.VIDEO) {
                    val isElig = WatchProgressPolicy.isVideoProgressEligible(prepared.updatedItem, key.playbackMode)
                    val saved = if (isElig) {
                        database.getWatchProgressSync(prepared.updatedItem.id)
                            ?: prepared.updatedItem.counterpartVideoId?.let { database.getWatchProgressSync(it) }
                    } else null
                    WatchProgressPolicy.resolveResumePositionMs(
                        local = saved,
                        remoteWatchedPercentHint = prepared.updatedItem.watchedPercentHint,
                        itemDurationSeconds = prepared.info.durationSeconds ?: prepared.updatedItem.durationSeconds,
                        explicitStartPositionMs = 0L,
                        isVideoEligible = isElig
                    ).takeIf { it > 0L }
                } else null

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
                    targetDeck.setMediaSource(prepared.mediaSource, 0L)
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
                        loadedStreamId = prepared.targetId,
                        deferredResumePositionMs = onlineDeferredResumeMs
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
                isAutoPlayPending = false,
                positionMs = activeDeck.currentPosition.coerceAtLeast(0L),
                bufferedPositionMs = activeDeck.bufferedPosition.coerceAtLeast(0L),
                durationMs = durMs,
                availableVideoQualities = preloaded.qualities,
                selectedVideoHeight = preloaded.selectedVideoHeight,
                availableAudioTracks = preloaded.resolvedInfo?.audioTracks.orEmpty(),
                selectedAudioLanguage = preloaded.selectedAudioLanguage,
                sponsorSegments = emptyList(),
                lastSkippedSponsor = null,
                resumePromptPositionMs = preloaded.deferredResumePositionMs,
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
                    if (CounterpartOverridePolicy.shouldAllowAutoVideoUpgrade(liveOverride)) {
                        maybeUpgradePlayingVideoStream(
                            activeItemId = item.id,
                            discoveredVideoId = match?.videoId,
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
            currentPositionMsForControl() to isPlayingForControl()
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

    private suspend fun maybeUpgradePlayingVideoStream(
        activeItemId: String,
        discoveredVideoId: String?,
        expectedToken: Long
    ) {
        val cleanVideoId = discoveredVideoId?.takeIf { it.isNotBlank() } ?: return
        val state = _uiState.value
        val updatedCur = state.currentItem
        if (expectedToken != playGeneration.get() ||
            updatedCur == null ||
            updatedCur.id != activeItemId ||
            state.playbackMode != PlaybackMode.VIDEO ||
            state.isOffline ||
            state.isLoadingStream
        ) {
            return
        }
        val loadedId = activeLoadedStreamId
        if (loadedId == null || loadedId == cleanVideoId) return
        if (!CounterpartMatcher.needsVideoCounterpartResolution(updatedCur.copy(counterpartVideoId = null))) {
            return
        }

        val (resumePos, shouldPlay) = withContext(Dispatchers.Main.immediate) {
            currentPositionMsForControl() to isPlayingForControl()
        }
        if (expectedToken != playGeneration.get()) return
        logger.info("PlayerController", "Upgrading video stream for $activeItemId from $loadedId -> $cleanVideoId")
        val castNonce = if (castManager.isConnected) beginPendingCastLoad() else 0L
        loadJob?.cancel()
        loadJob = scope.launch {
            try {
                loadOnlineAndPlay(
                    item = updatedCur,
                    mode = PlaybackMode.VIDEO,
                    startPositionMs = resumePos,
                    autoPlay = shouldPlay,
                    requestedHeight = _uiState.value.selectedVideoHeight,
                    requestedAudioLang = _uiState.value.selectedAudioLanguage,
                    expectedPlayToken = expectedToken,
                    castLoadNonce = castNonce
                )
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                clearPendingCastLoad(castNonce)
                logger.warn("PlayerController", "Auto video counterpart upgrade failed for $activeItemId", t)
            }
        }
    }

    private var castAttachedForCurrentConnection: Boolean = false
    private var castResumePositionOnConnect: Long = 0L
    private var castResumeShouldPlayOnConnect: Boolean = false

    private fun clearCastPreload(notifyCast: Boolean = true) {
        castPreloadJob?.cancel()
        castPreloadJob = null
        castPreloadingKey = null
        castPreloadedTrack = null
        castFailedPreloadKey = null
        if (notifyCast && castManager.isConnected) {
            castManager.sendCommand(CastCommand.ClearPreload)
        }
    }

    private fun invalidateCastPreloadIfUpcomingChanged() {
        val state = _uiState.value
        val activeTargetKey = castPreloadedTrack?.key ?: castPreloadingKey ?: return
        if (activeTargetKey.sourcePlayToken != playGeneration.get()) {
            clearCastPreload(notifyCast = true)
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
            clearCastPreload(notifyCast = true)
        }
    }

    private fun handleCastAttached() {
        if (castAttachedForCurrentConnection) return
        castAttachedForCurrentConnection = true
        val cur = _uiState.value
        castResumePositionOnConnect = activeDeck.currentPosition.coerceAtLeast(cur.positionMs).coerceAtLeast(0L)
        castResumeShouldPlayOnConnect = activeDeck.playWhenReady || activeDeck.isPlaying || cur.isPlaying
        resumeOnFocusGain = false
        finishOutgoingFadeImmediately()
        preloadJob?.cancel()
        preloadJob = null
        preloadingKey = null
        preloadedTrack = null
        failedPreloadKey = null
        activeDeck.pause()
        standbyDeck.playWhenReady = false
        standbyDeck.stop()
        standbyDeck.clearMediaItems()
        unregisterNoisyReceiver()
        abandonAudioFocus()
        ensureServiceConnected()
        if (cur.currentItem != null) {
            _uiState.update { it.copy(isBuffering = true) }
        }
    }

    private fun handleCastDisconnected() {
        castAttachedForCurrentConnection = false
        clearPendingCastLoad()
        clearConfirmedTvTrack()
        clearCastPreload(notifyCast = false)
        val state = _uiState.value
        val item = state.currentItem
        val snap = activeCastStream
        activeCastStream = null
        val resumePos = state.positionMs.coerceAtLeast(0L)

        _uiState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                isLoadingStream = false,
                isAutoPlayPending = false
            )
        }
        if (item == null || item.isPlaylist) return

        val token = playGeneration.get()
        loadJob?.cancel()
        loadJob = scope.launch {
            try {
                if (snap?.localContentUri != null && withContext(Dispatchers.IO) {
                        storageManager.exists(snap.localContentUri.toString())
                    }
                ) {
                    withContext(Dispatchers.Main.immediate) {
                        if (token != playGeneration.get() || castManager.isConnected) return@withContext
                        prepareLocalUri(
                            item = item,
                            uri = snap.localContentUri,
                            startPositionMs = resumePos,
                            autoPlay = false,
                            displayThumb = state.displayThumbnailUrl
                        )
                        _uiState.update { cur ->
                            if (cur.currentItem?.id == item.id) {
                                cur.copy(
                                    isOffline = true,
                                    isLoadingStream = false,
                                    isAutoPlayPending = false,
                                    isPlaying = false
                                )
                            } else cur
                        }
                    }
                } else {
                    loadOnlineAndPlay(
                        item = item,
                        mode = state.playbackMode,
                        startPositionMs = resumePos,
                        autoPlay = false,
                        requestedHeight = state.selectedVideoHeight,
                        requestedAudioLang = state.selectedAudioLanguage,
                        expectedPlayToken = token
                    )
                }
                persistCurrentSessionNow(positionOverrideMs = resumePos)
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                logger.warn("PlayerController", "Failed to restore local playback after Cast disconnect", t)
            }
        }
    }

    private fun syncCurrentTrackAfterCastConnect(hello: CastEvent.Hello) {
        val deviceId = castManager.state.value.connectedDevice?.id ?: return
        val helloMode = parseCastPlaybackMode(hello.activePlaybackMode)
        if (!hello.isIdle && !hello.activeTrackId.isNullOrBlank()) {
            lastTvConfirmedTrackId = hello.activeTrackId
            lastTvConfirmedPlaybackMode = helloMode
            lastTvConfirmedStreamId = hello.activeStreamId
        } else if (hello.isIdle) {
            clearConfirmedTvTrack()
        }

        if (castSyncedConnectionId == deviceId) {
            val pending = pendingCastLoadCommand
            if (CastModeSyncPolicy.shouldResendPendingLoadOnHello(hello, pending, _uiState.value.currentItem?.id)) {
                pending?.let { castManager.sendCommand(it) }
                return
            }
            if (pendingCastLoadNonce > 0L && hello.activeLoadNonce == pendingCastLoadNonce) {
                clearPendingCastLoad(pendingCastLoadNonce)
            }
            if (loadJob?.isActive == true) {
                return
            }
            if (!hello.isIdle && !hello.activeTrackId.isNullOrBlank()) {
                if (_uiState.value.currentItem?.id != hello.activeTrackId) {
                    adoptActiveTvSession(hello)
                } else {
                    val speed = hello.activePlaybackSpeed.coerceIn(0.25f, 2.5f)
                    val dur = hello.activeDurationMs.takeIf { it > 0L } ?: _uiState.value.durationMs
                    val pos = hello.activePositionMs.coerceAtLeast(0L)
                    _uiState.update { cur ->
                        val nextMode = if (pendingCastLoadNonce == 0L && helloMode != null && cur.playbackMode != helloMode) {
                            helloMode
                        } else {
                            cur.playbackMode
                        }
                        val nextThumb = if (nextMode != cur.playbackMode && cur.currentItem != null) {
                            computeDisplayThumbnail(cur.currentItem, nextMode)
                        } else {
                            cur.displayThumbnailUrl
                        }
                        cur.copy(
                            playbackMode = nextMode,
                            displayThumbnailUrl = nextThumb,
                            positionMs = pos,
                            durationMs = dur,
                            isPlaying = hello.activeIsPlaying,
                            isBuffering = hello.activeIsBuffering,
                            isLoadingStream = false,
                            isAutoPlayPending = false,
                            playbackSpeed = speed,
                            showRomaji = hello.activeShowRomaji,
                            errorMessage = null
                        )
                    }
                    persistCurrentSessionNow(positionOverrideMs = pos)
                }
            }
            return
        }
        castSyncedConnectionId = deviceId

        castManager.sendCommand(
            CastCommand.UpdateTransitionConfig(preloadNextSeconds, crossfadeSeconds)
        )

        val state = _uiState.value
        val item = state.currentItem
        val action = CastReconnectPolicy.decideOnHello(
            hello = hello,
            phoneHasTrack = item != null && !item.isPlaylist,
            phoneTrackId = item?.id,
            phoneWasLocallyPlaying = castResumeShouldPlayOnConnect
        )
        when (action) {
            CastConnectAction.ADOPT_TV_SESSION -> {
                castResumePositionOnConnect = 0L
                castResumeShouldPlayOnConnect = false
                adoptActiveTvSession(hello)
                return
            }
            CastConnectAction.STAY_IDLE -> {
                castResumePositionOnConnect = 0L
                castResumeShouldPlayOnConnect = false
                clearPendingCastLoad()
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isLoadingStream = false,
                        isAutoPlayPending = false
                    )
                }
                return
            }
            CastConnectAction.PUSH_PHONE_TRACK -> Unit
        }
        if (item == null || item.isPlaylist) return

        val token = playGeneration.get()
        val resumePos = castResumePositionOnConnect.coerceAtLeast(state.positionMs).coerceAtLeast(0L)
        val shouldPlay = castResumeShouldPlayOnConnect
        castResumePositionOnConnect = 0L
        castResumeShouldPlayOnConnect = false

        val pushNonce = beginPendingCastLoad()
        val existingSnap = activeCastStream?.takeIf {
            it.trackId == item.id && it.mode == state.playbackMode && !it.isOffline
        }
        if (existingSnap != null) {
            sendCastTrackPayloadForCurrent(
                snapshot = existingSnap,
                startPositionMs = resumePos,
                autoPlay = shouldPlay,
                expectedToken = token,
                loadNonce = pushNonce
            )
            return
        }

        loadJob?.cancel()
        loadJob = scope.launch {
            try {
                val liveOverride = withContext(Dispatchers.IO) { database.getCounterpartOverrideSync(item.id) }
                val effectiveItem = CounterpartOverridePolicy.applyOverride(item, liveOverride)
                val localVideoId = liveOverride?.videoId?.takeIf { it.isNotBlank() } ?: effectiveItem.id
                val localAudioId = liveOverride?.audioId?.takeIf { it.isNotBlank() } ?: effectiveItem.id
                val downloadedVideo = withContext(Dispatchers.IO) { database.getDownloadedMediaSync(localVideoId) }
                val downloadedAudio = if (localAudioId == localVideoId) downloadedVideo else withContext(Dispatchers.IO) {
                    database.getDownloadedMediaSync(localAudioId)
                }
                val hasLocalVideo = downloadedVideo?.hasVideo == true && withContext(Dispatchers.IO) {
                    storageManager.exists(downloadedVideo.videoUri)
                }
                val hasLocalAudio = downloadedAudio?.hasAudio == true && withContext(Dispatchers.IO) {
                    storageManager.exists(downloadedAudio.audioUri)
                }
                val localUri = when (state.playbackMode) {
                    PlaybackMode.VIDEO -> downloadedVideo?.videoUri?.takeIf { hasLocalVideo }
                    PlaybackMode.AUDIO -> downloadedAudio?.audioUri?.takeIf { hasLocalAudio }
                }
                if (!localUri.isNullOrBlank()) {
                    val localMediaId = if (state.playbackMode == PlaybackMode.VIDEO) localVideoId else localAudioId
                    loadLocalForCast(
                        item = effectiveItem,
                        mode = state.playbackMode,
                        uri = Uri.parse(localUri),
                        startPositionMs = resumePos,
                        autoPlay = shouldPlay,
                        displayThumb = state.displayThumbnailUrl.ifBlank { computeDisplayThumbnail(effectiveItem, state.playbackMode) },
                        hasLocalVideo = hasLocalVideo,
                        hasLocalAudio = hasLocalAudio,
                        expectedPlayToken = token,
                        localMediaId = localMediaId,
                        castLoadNonce = pushNonce
                    )
                } else {
                    loadOnlineAndPlay(
                        item = effectiveItem,
                        mode = state.playbackMode,
                        startPositionMs = resumePos,
                        autoPlay = shouldPlay,
                        requestedHeight = state.selectedVideoHeight,
                        requestedAudioLang = state.selectedAudioLanguage,
                        expectedPlayToken = token,
                        castLoadNonce = pushNonce
                    )
                }
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                clearPendingCastLoad(pushNonce)
                logger.warn("PlayerController", "Failed to transfer playback to Cast device", t)
                _uiState.update {
                    it.copy(
                        isLoadingStream = false,
                        isAutoPlayPending = false,
                        isBuffering = false,
                        errorMessage = t.message
                    )
                }
            }
        }
    }

    private fun handleCastEvent(event: CastEvent) {
        if (!castManager.isConnected && event !is CastEvent.Pong) return
        when (event) {
            is CastEvent.Hello -> {
                handleCastAttached()
                syncCurrentTrackAfterCastConnect(event)
            }
            is CastEvent.Status -> {
                val state = _uiState.value
                val item = state.currentItem
                if (event.isIdle) {
                    clearConfirmedTvTrack()
                    if (pendingCastLoadNonce == 0L && item != null && state.isPlaying) {
                        _uiState.update { it.copy(isPlaying = false, isBuffering = false, isAutoPlayPending = false) }
                    }
                    return
                }
                lastTvConfirmedTrackId = event.trackId
                lastTvConfirmedPlaybackMode = parseCastPlaybackMode(event.playbackMode)
                lastTvConfirmedStreamId = event.streamId

                if (!CastModeSyncPolicy.shouldAcceptCastStatus(
                        event = event,
                        currentItemId = item?.id,
                        expectedMode = state.playbackMode,
                        expectedLoadNonce = pendingCastLoadNonce,
                        isLoadingStream = state.isLoadingStream
                    )
                ) {
                    return
                }
                if (pendingCastLoadNonce > 0L &&
                    (event.loadNonce == pendingCastLoadNonce ||
                        (event.loadNonce == 0L && event.playbackMode.equals(state.playbackMode.name, ignoreCase = true)))
                ) {
                    clearPendingCastLoad(pendingCastLoadNonce)
                }
                if (item == null) return
                if (event.isPlaying) {
                    streamRetryCount = 0
                }
                if (event.trackId == item.id && event.isPlaying && mediaController == null) {
                    ensureServiceConnected()
                }
                val effDur = event.durationMs.takeIf { it > 0L } ?: state.durationMs
                val subText = SubtitleParser.findActiveCueText(activeSubtitleCues, event.positionMs)
                _uiState.update { cur ->
                    if (cur.currentItem?.id != item.id) cur
                    else {
                        val clearPrompt = (!cur.isLoadingStream || event.isPlaying) &&
                            cur.resumePromptPositionMs != null &&
                            event.positionMs >= cur.resumePromptPositionMs
                        val nextLoading = if (event.isPlaying || event.durationMs > 0L) false else cur.isLoadingStream
                        cur.copy(
                            positionMs = event.positionMs,
                            durationMs = effDur,
                            isPlaying = event.isPlaying,
                            isBuffering = event.isBuffering,
                            isLoadingStream = nextLoading,
                            isAutoPlayPending = if (nextLoading) cur.isAutoPlayPending else false,
                            currentSubtitleText = subText,
                            resumePromptPositionMs = if (clearPrompt) null else cur.resumePromptPositionMs
                        )
                    }
                }
                val nowMs = System.currentTimeMillis()
                if (event.isPlaying && nowMs - lastSessionSavedMs >= 5000L) {
                    lastSessionSavedMs = nowMs
                    persistCurrentSessionNow(positionOverrideMs = event.positionMs)
                    saveCurrentVideoWatchProgress(positionOverrideMs = event.positionMs)
                }
                val latestState = _uiState.value
                if (event.isPlaying && !item.isPlaylist) {
                    evaluateCastPreload(latestState, event.positionMs, effDur, event)
                }
            }
            is CastEvent.TrackPromoted -> {
                handleCastTrackPromoted(event.trackId)
            }
            is CastEvent.TrackEnded -> {
                val curId = _uiState.value.currentItem?.id
                if (curId == null || curId == event.trackId) {
                    handlePlaybackEnded()
                }
            }
            is CastEvent.RemoteControl -> {
                when (event.action) {
                    "NEXT" -> skipNext()
                    "PREVIOUS" -> skipPrevious()
                    "TOGGLE" -> togglePlayPause()
                    "PLAY", "PAUSE" -> persistCurrentSessionNow()
                    "SEEK_BY" -> {
                        val pos = _uiState.value.positionMs
                        persistCurrentSessionNow(positionOverrideMs = pos)
                        saveCurrentVideoWatchProgress(positionOverrideMs = pos)
                    }
                }
            }
            is CastEvent.SponsorSkipped -> {
                val cur = _uiState.value
                val seg = cur.sponsorSegments.firstOrNull { it.id == event.segmentId }
                if (seg != null && seg.id !in skippedSegmentIds) {
                    skippedSegmentIds.add(seg.id)
                    _uiState.update {
                        it.copy(
                            lastSkippedSponsor = SkippedSponsorNotice(
                                segmentId = seg.id,
                                category = seg.category,
                                previousPositionMs = cur.positionMs
                            )
                        )
                    }
                }
            }
            is CastEvent.PlaybackError -> {
                val state = _uiState.value
                val item = state.currentItem
                val curId = item?.id
                if (event.trackId != null && curId != null && event.trackId != curId) {
                    return
                }
                if (item != null && !state.isOffline && !item.isPlaylist && streamRetryCount < 2 && loadJob?.isActive != true) {
                    evictStreamCachesFor(item)
                    val attempt = ++streamRetryCount
                    val freshStreamFailed = lastOnlineStreamLoadedAtMs > 0L &&
                        (System.currentTimeMillis() - lastOnlineStreamLoadedAtMs) < 15_000L
                    val escalateToYtDlp = attempt >= 2 || freshStreamFailed
                    val token = playGeneration.get()
                    val mode = state.playbackMode
                    val resumePos = state.positionMs.coerceAtLeast(0L)
                    val shouldPlay = state.isPlaying
                    val reqHeight = state.selectedVideoHeight
                    val reqAudioLang = state.selectedAudioLanguage
                    logger.warn(
                        "PlayerController",
                        "Cast TV playback error (attempt $attempt/2) for ${item.id} ($mode): ${event.message}"
                    )
                    loadJob?.cancel()
                    cachedAudioInfo = null
                    cachedVideoInfo = null
                    activeCastStream = null
                    val retryNonce = beginPendingCastLoad()
                    _uiState.update {
                        it.copy(
                            isLoadingStream = true,
                            isAutoPlayPending = shouldPlay,
                            isBuffering = false,
                            errorMessage = null
                        )
                    }
                    loadJob = scope.launch {
                        try {
                            val liveOverride = withContext(Dispatchers.IO) {
                                database.getCounterpartOverrideSync(item.id)
                            }
                            val effectiveItem = CounterpartOverridePolicy.applyOverride(item, liveOverride)
                            loadOnlineAndPlay(
                                item = effectiveItem,
                                mode = mode,
                                startPositionMs = resumePos,
                                autoPlay = shouldPlay,
                                requestedHeight = reqHeight,
                                requestedAudioLang = reqAudioLang,
                                forceRefresh = true,
                                useFallbackClients = escalateToYtDlp,
                                preferProgressiveFallback = false,
                                forceYtDlp = escalateToYtDlp,
                                expectedPlayToken = token,
                                castLoadNonce = retryNonce
                            )
                        } catch (_: CancellationException) {
                        } catch (t: Throwable) {
                            clearPendingCastLoad(retryNonce)
                            logger.error("PlayerController", "Cast recovery retry #$attempt failed", t)
                            applyCastLoadFailureToUi(token, item.id, mode, t.message ?: event.message)
                        }
                    }
                    return
                }
                clearPendingCastLoad()
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isLoadingStream = false,
                        isAutoPlayPending = false,
                        errorMessage = event.message
                    )
                }
            }
            is CastEvent.Pong -> Unit
        }
    }

    private fun adoptActiveTvSession(hello: CastEvent.Hello) {
        val tvTrackId = hello.activeTrackId?.takeIf { it.isNotBlank() } ?: return
        val adoptedMode = if (hello.activePlaybackMode.equals("VIDEO", ignoreCase = true)) {
            PlaybackMode.VIDEO
        } else {
            PlaybackMode.AUDIO
        }

        val stateBefore = _uiState.value
        val sameTrack = stateBefore.currentItem?.id == tvTrackId

        loadJob?.cancel()
        preloadJob?.cancel()
        preloadJob = null
        preloadingKey = null
        preloadedTrack = null
        failedPreloadKey = null
        castPreloadJob?.cancel()
        castPreloadJob = null
        castPreloadingKey = null
        castPreloadedTrack = null
        castFailedPreloadKey = null
        activeCastStream = null
        clearPendingCastLoad()
        lastTvConfirmedTrackId = tvTrackId
        lastTvConfirmedPlaybackMode = adoptedMode
        lastTvConfirmedStreamId = hello.activeStreamId

        val manualOverride = database.getCounterpartOverrideSync(tvTrackId)
        val rawHelloThumb = hello.activeArtworkUrl.orEmpty()
        val existingIdx = stateBefore.queue.indexOfFirst { it.id == tvTrackId }

        val resolvedQueue: List<MediaItem>
        val resolvedQueueOrigins: List<QueueOrigin>
        val resolvedQueueIndex: Int
        val adoptedItem: MediaItem

        if (existingIdx >= 0) {
            val existing = stateBefore.queue[existingIdx]
            val mergedAlbum = CounterpartMatcher.sanitizeAlbumName(hello.activeAlbum)
                ?: CounterpartMatcher.sanitizeAlbumName(existing.album)
            val mergedThumb = when {
                rawHelloThumb.isNotBlank() -> CounterpartMatcher.normalizeHighResThumbnail(rawHelloThumb, tvTrackId)
                else -> CounterpartMatcher.normalizeHighResThumbnail(existing.thumbnailUrl, tvTrackId)
            }
            val mergedDurSec = existing.durationSeconds
                ?: (hello.activeDurationMs / 1000L).takeIf { it > 0L }
            val enriched = existing.copy(
                title = if (existing.title.isBlank() || existing.title == existing.id) {
                    hello.activeTitle?.takeIf { it.isNotBlank() } ?: existing.title
                } else {
                    existing.title
                },
                author = existing.author.ifBlank { hello.activeAuthor.orEmpty() },
                album = mergedAlbum,
                thumbnailUrl = mergedThumb,
                durationSeconds = mergedDurSec
            )
            adoptedItem = CounterpartOverridePolicy.applyOverride(enriched, manualOverride)
            resolvedQueue = stateBefore.queue.toMutableList().apply { this[existingIdx] = adoptedItem }
            resolvedQueueOrigins = QueueEditor.normalizeOrigins(resolvedQueue.size, stateBefore.queueOrigins)
            resolvedQueueIndex = existingIdx
        } else {
            val constructed = MediaItem(
                id = tvTrackId,
                title = hello.activeTitle?.takeIf { it.isNotBlank() } ?: tvTrackId,
                author = hello.activeAuthor.orEmpty(),
                album = CounterpartMatcher.sanitizeAlbumName(hello.activeAlbum),
                durationSeconds = (hello.activeDurationMs / 1000L).takeIf { it > 0L },
                thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(rawHelloThumb, tvTrackId),
                contentMode = if (adoptedMode == PlaybackMode.AUDIO) {
                    ContentMode.YOUTUBE_MUSIC
                } else {
                    ContentMode.YOUTUBE
                },
                mediaKind = if (adoptedMode == PlaybackMode.AUDIO) {
                    MediaKind.SONG
                } else {
                    MediaKind.VIDEO
                }
            )
            adoptedItem = CounterpartOverridePolicy.applyOverride(constructed, manualOverride)
            resolvedQueue = listOf(adoptedItem)
            resolvedQueueOrigins = listOf(QueueOrigin.CONTEXT)
            resolvedQueueIndex = 0
        }

        val token = if (!sameTrack) {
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
            playGeneration.incrementAndGet()
        } else {
            playGeneration.get()
        }

        val displayThumb = computeDisplayThumbnail(adoptedItem, adoptedMode)
        val posMs = hello.activePositionMs.coerceAtLeast(0L)
        val durMs = hello.activeDurationMs.takeIf { it > 0L }
            ?: ((adoptedItem.durationSeconds ?: 0L) * 1000L)
        val speed = hello.activePlaybackSpeed.coerceIn(0.25f, 2.5f)
        val shouldFetchLyrics = !sameTrack || stateBefore.lyrics == null
        val shouldFetchSponsors = !sameTrack || stateBefore.sponsorSegments.isEmpty()
        val shouldFetchSuggestions = !sameTrack || stateBefore.suggestions.isEmpty()

        _uiState.update { cur ->
            cur.copy(
                currentItem = adoptedItem,
                resolvedInfo = if (sameTrack) cur.resolvedInfo else null,
                queue = resolvedQueue,
                queueOrigins = resolvedQueueOrigins,
                queueIndex = resolvedQueueIndex,
                trackTransitionDirection = 1,
                playbackMode = adoptedMode,
                positionMs = posMs,
                durationMs = durMs,
                isPlaying = hello.activeIsPlaying,
                isBuffering = hello.activeIsBuffering,
                hasUserStartedPlayback = true,
                isLoadingStream = false,
                isAutoPlayPending = false,
                playbackSpeed = speed,
                showRomaji = hello.activeShowRomaji,
                availableVideoQualities = if (sameTrack) cur.availableVideoQualities else emptyList(),
                selectedVideoHeight = if (sameTrack) cur.selectedVideoHeight else null,
                availableAudioTracks = if (sameTrack) cur.availableAudioTracks else emptyList(),
                selectedAudioLanguage = if (sameTrack) cur.selectedAudioLanguage else null,
                sponsorSegments = if (sameTrack) cur.sponsorSegments else emptyList(),
                lastSkippedSponsor = if (sameTrack) cur.lastSkippedSponsor else null,
                displayThumbnailUrl = displayThumb,
                isResolvingCounterpart = false,
                counterpartCandidates = if (sameTrack) cur.counterpartCandidates else emptyList(),
                isLoadingCounterpartCandidates = false,
                counterpartSearchTargetMode = adoptedMode,
                hasManualVideoCounterpart = manualOverride?.hasVideoOverride == true,
                hasManualAudioCounterpart = manualOverride?.hasAudioOverride == true,
                suggestions = if (sameTrack) cur.suggestions else emptyList(),
                isLoadingSuggestions = shouldFetchSuggestions && !adoptedItem.isPlaylist,
                isLoadingMoreSuggestions = false,
                canLoadMoreSuggestions = !adoptedItem.isPlaylist,
                isLoadingAutoplay = false,
                lyrics = if (sameTrack) cur.lyrics else null,
                isLoadingLyrics = shouldFetchLyrics && !adoptedItem.isPlaylist,
                lyricsCandidates = if (sameTrack) cur.lyricsCandidates else emptyList(),
                isLoadingLyricsCandidates = false,
                likeRating = if (sameTrack) cur.likeRating else LikeRating.INDIFFERENT,
                isUpdatingLike = false,
                availableSubtitles = if (sameTrack) cur.availableSubtitles else emptyList(),
                selectedSubtitleLang = if (sameTrack) cur.selectedSubtitleLang else null,
                currentSubtitleText = if (sameTrack) cur.currentSubtitleText else null,
                errorMessage = null
            )
        }

        ensureServiceConnected()
        publishMediaMetadata(adoptedItem, displayThumb, token)
        sendCastUpNextUpdate()
        refreshLocalAvailabilityFor(adoptedItem.id)

        if (!adoptedItem.isPlaylist) {
            if (shouldFetchLyrics && adoptedItem.title.isNotBlank() && adoptedItem.title != adoptedItem.id) {
                startLyricsFetch(adoptedItem)
            }
            if (shouldFetchSponsors) {
                startSponsorBlockFetch(adoptedItem.id)
            }
            if (shouldFetchSuggestions) {
                startSuggestionsAndAutoplayFetch(adoptedItem, adoptedMode, token)
            }
            if (!sameTrack) {
                likeStatusJob = scope.launch {
                    val settings = settingsRepository.current()
                    val cookie = PrivacyPolicy.effectiveGoogleCookie(
                        settings.googleCookieHeader,
                        settings.privateBrowsingEnabled
                    ) ?: return@launch
                    val rating = runCatching {
                        innertubeClient.fetchLikeStatus(
                            videoId = adoptedItem.id,
                            mode = adoptedItem.contentMode,
                            language = settings.language,
                            cookieHeader = cookie
                        )
                    }.getOrDefault(LikeRating.INDIFFERENT)
                    _uiState.update { cur ->
                        if (token == playGeneration.get() && cur.currentItem?.id == adoptedItem.id) {
                            cur.copy(likeRating = rating)
                        } else cur
                    }
                }
            }
        }
        persistCurrentSessionNow(positionOverrideMs = posMs)
        logger.info("PlayerController", "Adopted active TV Cast session -> $tvTrackId (playing=${hello.activeIsPlaying}, pos=${posMs}ms)")
    }

    private fun handleCastTrackPromoted(trackId: String) {
        val preloaded = castPreloadedTrack ?: return
        if (preloaded.targetItem.id != trackId) {
            logger.warn("PlayerController", "Cast TrackPromoted mismatch: got=$trackId expected=${preloaded.targetItem.id}")
            return
        }
        saveCurrentVideoWatchProgress()
        val newToken = playGeneration.incrementAndGet()
        castPreloadJob?.cancel()
        castPreloadJob = null
        castPreloadingKey = null
        castPreloadedTrack = null
        castFailedPreloadKey = null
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
        streamRetryCount = 0

        activeCastStream = preloaded.stream
        activeLoadedStreamId = preloaded.stream.loadedStreamId
        clearPendingCastLoad()
        lastTvConfirmedTrackId = preloaded.targetItem.id
        lastTvConfirmedPlaybackMode = preloaded.key.playbackMode
        lastTvConfirmedStreamId = preloaded.stream.loadedStreamId
        if (preloaded.stream.resolvedInfo != null) {
            if (preloaded.key.playbackMode == PlaybackMode.AUDIO) {
                cachedAudioInfo = preloaded.stream.resolvedInfo
                cachedVideoInfo = null
            } else {
                cachedVideoInfo = preloaded.stream.resolvedInfo
                cachedAudioInfo = null
            }
        } else {
            cachedAudioInfo = null
            cachedVideoInfo = null
        }

        val manualOverride = database.getCounterpartOverrideSync(preloaded.targetItem.id) ?: preloaded.manualOverride
        val item = CounterpartOverridePolicy.applyOverride(preloaded.targetItem, manualOverride)
        val durMs = ((preloaded.stream.resolvedInfo?.durationSeconds ?: item.durationSeconds ?: 0L) * 1000L)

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
                resolvedInfo = preloaded.stream.resolvedInfo,
                queue = updatedQueue,
                queueIndex = preloaded.key.targetIndex.coerceIn(0, (updatedQueue.size - 1).coerceAtLeast(0)),
                trackTransitionDirection = 1,
                isOffline = preloaded.stream.isOffline,
                hasLocalVideo = preloaded.stream.hasLocalVideo,
                hasLocalAudio = preloaded.stream.hasLocalAudio,
                isPlaying = true,
                hasUserStartedPlayback = true,
                isBuffering = false,
                isLoadingStream = false,
                isAutoPlayPending = false,
                positionMs = preloaded.startPositionMs,
                bufferedPositionMs = 0L,
                durationMs = durMs,
                availableVideoQualities = preloaded.stream.qualities,
                selectedVideoHeight = preloaded.stream.selectedVideoHeight,
                availableAudioTracks = preloaded.stream.resolvedInfo?.audioTracks.orEmpty(),
                selectedAudioLanguage = preloaded.stream.selectedAudioLanguage,
                sponsorSegments = preloaded.sponsorSegments,
                lastSkippedSponsor = null,
                resumePromptPositionMs = preloaded.deferredResumePositionMs,
                displayThumbnailUrl = preloaded.stream.displayThumbnailUrl,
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
                lyrics = preloaded.lyrics,
                isLoadingLyrics = preloaded.lyrics == null && !item.isPlaylist,
                lyricsCandidates = emptyList(),
                isLoadingLyricsCandidates = false,
                likeRating = LikeRating.INDIFFERENT,
                isUpdatingLike = false,
                availableSubtitles = preloaded.stream.resolvedInfo?.subtitleTracks.orEmpty(),
                selectedSubtitleLang = null,
                currentSubtitleText = null,
                errorMessage = null
            )
        }

        publishMediaMetadata(item, preloaded.stream.displayThumbnailUrl, newToken)
        sendCastUpNextUpdate()

        val currentMode = _uiState.value.playbackMode
        if (!item.isPlaylist) {
            scope.launch { recordWatchAccordingToSettings(item, currentMode) }
            if (preloaded.lyrics == null && item.title.isNotBlank() && item.title != item.id) {
                startLyricsFetch(item)
            }
            if (preloaded.sponsorSegments.isEmpty()) {
                startSponsorBlockFetch(item.id)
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
                    if (castManager.isConnected) {
                        sendCastMetadataUpdate(updatedCur, updatedState.displayThumbnailUrl)
                    }
                    if (CounterpartOverridePolicy.shouldAllowAutoAudioUpgrade(liveOverride)) {
                        maybeUpgradePlayingAudioStream(
                            activeItemId = item.id,
                            discoveredAudioId = match?.audioId,
                            expectedToken = newToken
                        )
                    }
                    if (CounterpartOverridePolicy.shouldAllowAutoVideoUpgrade(liveOverride)) {
                        maybeUpgradePlayingVideoStream(
                            activeItemId = item.id,
                            discoveredVideoId = match?.videoId,
                            expectedToken = newToken
                        )
                    }
                }
            }
            persistCurrentSessionNow(positionOverrideMs = preloaded.startPositionMs)
        }
        logger.info("PlayerController", "Cast promoted preloaded track -> ${item.id}")
    }

    private suspend fun loadLocalForCast(
        item: MediaItem,
        mode: PlaybackMode,
        uri: Uri,
        startPositionMs: Long,
        autoPlay: Boolean,
        displayThumb: String,
        hasLocalVideo: Boolean,
        hasLocalAudio: Boolean,
        expectedPlayToken: Long,
        localMediaId: String = item.id,
        castLoadNonce: Long = 0L
    ) {
        val localKey = "${item.id}_${mode.name}_${localMediaId}_${uri.toString().hashCode().toUInt()}"
        val castUrl = withContext(Dispatchers.IO) {
            castManager.exposeLocalUri(localKey, uri, isVideo = mode == PlaybackMode.VIDEO)
        }
        if (expectedPlayToken != playGeneration.get()) return
        if (castUrl.isNullOrBlank()) {
            clearPendingCastLoad(castLoadNonce)
            _uiState.update { cur ->
                if (cur.currentItem?.id != item.id) cur
                else cur.copy(
                    isOffline = true,
                    isLoadingStream = false,
                    isAutoPlayPending = false,
                    isBuffering = false,
                    errorMessage = "Impossible d'exposer le média local sur le réseau Wi-Fi"
                )
            }
            return
        }
        val savedSubs = withContext(Dispatchers.IO) { database.getSavedSubtitleTracks(item.id) }
        if (expectedPlayToken != playGeneration.get()) return

        val effectiveNonce = if (castLoadNonce > 0L) castLoadNonce else beginPendingCastLoad()
        val snapshot = CastStreamSnapshot(
            trackId = item.id,
            item = item,
            mode = mode,
            isOffline = true,
            hasLocalVideo = hasLocalVideo,
            hasLocalAudio = hasLocalAudio,
            displayThumbnailUrl = displayThumb,
            streamUrl = castUrl,
            streamProtocol = "http",
            loadedStreamId = localMediaId,
            localContentUri = uri
        )
        activeCastStream = snapshot
        activeLoadedStreamId = localMediaId
        _uiState.update { cur ->
            if (cur.currentItem?.id != item.id) cur
            else cur.copy(
                isOffline = true,
                isLoadingStream = false,
                isAutoPlayPending = false,
                isBuffering = true,
                isPlaying = autoPlay,
                hasUserStartedPlayback = cur.hasUserStartedPlayback || autoPlay,
                availableSubtitles = if (savedSubs.isNotEmpty()) savedSubs else cur.availableSubtitles,
                errorMessage = null
            )
        }
        publishMediaMetadata(item, displayThumb, expectedPlayToken)
        sendCastTrackPayloadForCurrent(
            snapshot = snapshot,
            startPositionMs = startPositionMs,
            autoPlay = autoPlay,
            expectedToken = expectedPlayToken,
            loadNonce = effectiveNonce
        )
    }

    private fun evaluateCastPreload(
        state: PlayerUiState,
        positionMs: Long,
        durationMs: Long,
        status: CastEvent.Status
    ) {
        if (!castManager.isConnected || status.isCrossfading) return
        val nextIdx = resolveOrPickUpcomingIndex(state) ?: return
        val nextItem = state.queue.getOrNull(nextIdx) ?: return
        val token = playGeneration.get()
        val key = PreloadKey(
            sourcePlayToken = token,
            targetIndex = nextIdx,
            targetItemId = nextItem.id,
            playbackMode = state.playbackMode
        )

        if (castPreloadingKey == key ||
            castPreloadedTrack?.key == key ||
            castFailedPreloadKey == key ||
            status.preloadedTrackId == nextItem.id
        ) {
            return
        }

        val configuredPreloadSec = preloadNextSeconds
        val configuredCrossfadeSec = crossfadeSeconds
        if (configuredPreloadSec <= 0 && configuredCrossfadeSec <= 0) return

        val effectiveCrossfadeMs = CastTransitionMath.computeEffectiveCrossfadeMs(
            configuredCrossfadeSec = configuredCrossfadeSec,
            isAudioMode = state.playbackMode == PlaybackMode.AUDIO,
            currentDurationMs = durationMs
        )
        val preloadLeadMs = CastTransitionMath.computePreloadLeadMediaMs(
            configuredPreloadSec = configuredPreloadSec,
            effectiveCrossfadeMs = effectiveCrossfadeMs,
            currentDurationMs = durationMs,
            playbackSpeed = state.playbackSpeed
        )
        if (!CastTransitionMath.shouldTriggerPreload(positionMs, durationMs, preloadLeadMs)) return

        startCastPreloadNextTrack(key, nextItem, state)
    }

    private fun startCastPreloadNextTrack(
        key: PreloadKey,
        rawNextItem: MediaItem,
        currentState: PlayerUiState
    ) {
        castPreloadJob?.cancel()
        castPreloadingKey = key
        val normalizedBase = rawNextItem.copy(
            album = CounterpartMatcher.sanitizeAlbumName(rawNextItem.album),
            thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(rawNextItem.thumbnailUrl, rawNextItem.id),
            counterpartAudioThumbnailUrl = rawNextItem.counterpartAudioThumbnailUrl?.let {
                CounterpartMatcher.normalizeHighResThumbnail(it, rawNextItem.counterpartAudioId ?: rawNextItem.id)
            },
            counterpartVideoThumbnailUrl = rawNextItem.counterpartVideoThumbnailUrl?.let {
                CounterpartMatcher.normalizeHighResThumbnail(it, rawNextItem.counterpartVideoId ?: rawNextItem.id)
            }
        )
        castPreloadJob = scope.launch {
            try {
                if (key.sourcePlayToken != playGeneration.get() || !castManager.isConnected) return@launch
                val preloadOverride = withContext(Dispatchers.IO) {
                    database.getCounterpartOverrideSync(normalizedBase.id)
                }
                val normalizedNext = CounterpartOverridePolicy.applyOverride(normalizedBase, preloadOverride)

                val localVideoId = preloadOverride?.videoId?.takeIf { it.isNotBlank() } ?: normalizedNext.id
                val localAudioId = preloadOverride?.audioId?.takeIf { it.isNotBlank() } ?: normalizedNext.id
                val downloadedVideo = withContext(Dispatchers.IO) { database.getDownloadedMediaSync(localVideoId) }
                val downloadedAudio = if (localAudioId == localVideoId) downloadedVideo else withContext(Dispatchers.IO) {
                    database.getDownloadedMediaSync(localAudioId)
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

                val settings = settingsRepository.current()
                var finalItem = normalizedNext
                val streamSnapshot: CastStreamSnapshot
                val startPosMs = 0L
                val deferredResumeMs: Long?

                if (!localUri.isNullOrBlank()) {
                    val localMediaId = if (key.playbackMode == PlaybackMode.VIDEO) localVideoId else localAudioId
                    val localKey = "${normalizedNext.id}_${key.playbackMode.name}_${localMediaId}_${localUri.hashCode().toUInt()}"
                    val castUrl = withContext(Dispatchers.IO) {
                        castManager.exposeLocalUri(localKey, Uri.parse(localUri), isVideo = key.playbackMode == PlaybackMode.VIDEO)
                    } ?: throw IllegalStateException("Local Cast HTTP server unavailable")
                    val thumb = computeDisplayThumbnail(normalizedNext, key.playbackMode)
                    deferredResumeMs = computeResumePosForPreload(normalizedNext, key.playbackMode).takeIf { it > 0L }
                    streamSnapshot = CastStreamSnapshot(
                        trackId = normalizedNext.id,
                        item = normalizedNext,
                        mode = key.playbackMode,
                        isOffline = true,
                        hasLocalVideo = hasLocalVideo,
                        hasLocalAudio = hasLocalAudio,
                        displayThumbnailUrl = thumb,
                        streamUrl = castUrl,
                        streamProtocol = "http",
                        loadedStreamId = localMediaId,
                        localContentUri = Uri.parse(localUri)
                    )
                } else {
                    val needsCastPreloadCounterpart = when (key.playbackMode) {
                        PlaybackMode.AUDIO -> CounterpartMatcher.needsAudioCounterpartResolution(normalizedNext)
                        PlaybackMode.VIDEO -> CounterpartMatcher.needsVideoCounterpartResolution(normalizedNext)
                    }
                    if (needsCastPreloadCounterpart) {
                        val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                            settings.googleCookieHeader,
                            settings.privateBrowsingEnabled
                        )
                        val match = runCatching {
                            innertubeClient.resolveCounterparts(normalizedNext, settings.language, effectiveCookie)
                        }.getOrNull()
                        if (match != null) {
                            finalItem = CounterpartOverridePolicy.mergeAutomaticMatch(normalizedNext, match, preloadOverride)
                        }
                    }
                    if (key.sourcePlayToken != playGeneration.get() || castPreloadingKey != key || !castManager.isConnected) return@launch

                    val prepared = resolveOnlineMediaForPlayback(
                        item = finalItem,
                        mode = key.playbackMode,
                        requestedHeight = settings.previewVideoQuality.toIntOrNull(),
                        requestedAudioLang = currentState.selectedAudioLanguage,
                        logStreamChoice = false
                    )
                    finalItem = prepared.updatedItem
                    deferredResumeMs = computeResumePosForPreload(finalItem, key.playbackMode).takeIf { it > 0L }
                    streamSnapshot = CastStreamSnapshot(
                        trackId = finalItem.id,
                        item = finalItem,
                        mode = key.playbackMode,
                        isOffline = false,
                        hasLocalVideo = hasLocalVideo,
                        hasLocalAudio = hasLocalAudio,
                        displayThumbnailUrl = prepared.displayThumbnailUrl,
                        streamUrl = prepared.streamUrl,
                        streamProtocol = prepared.streamProtocol,
                        streamHeaders = prepared.streamHeaders,
                        secondaryAudioUrl = prepared.secondaryAudioUrl,
                        secondaryAudioHeaders = prepared.secondaryAudioHeaders,
                        resolvedInfo = prepared.info,
                        qualities = prepared.qualities,
                        selectedVideoHeight = if (prepared.useFastHls) {
                            settings.previewVideoQuality.toIntOrNull()
                        } else {
                            prepared.activeHeight
                        },
                        selectedAudioLanguage = prepared.selectedAudioLanguage,
                        loadedStreamId = prepared.targetId
                    )
                }

                if (key.sourcePlayToken != playGeneration.get() || castPreloadingKey != key || !castManager.isConnected) return@launch

                val palette = withTimeoutOrNull(2_000L) { getOrComputeCastPalette(streamSnapshot.displayThumbnailUrl) }
                val preLyrics = withTimeoutOrNull(2_500L) {
                    runCatching {
                        lyricsRepository.getLyrics(
                            item = finalItem,
                            language = settings.language,
                            cookieHeader = settings.googleCookieHeader,
                            forceRefresh = false,
                            musixmatchApiKey = settings.musixmatchApiKey
                        )
                    }.getOrNull()
                }
                val preSponsors = if (settings.sponsorBlockEnabled) {
                    withTimeoutOrNull(2_000L) {
                        runCatching {
                            sponsorBlockClient.fetchSkipSegments(finalItem.id, settings.sponsorBlockCategories)
                        }.getOrDefault(emptyList())
                    }.orEmpty()
                } else {
                    emptyList()
                }

                if (key.sourcePlayToken != playGeneration.get() || castPreloadingKey != key || !castManager.isConnected) return@launch

                val castState = castManager.state.value
                val payload = buildCastTrackPayload(
                    snapshot = streamSnapshot,
                    startPositionMs = startPosMs,
                    autoPlay = true,
                    playbackSpeed = _uiState.value.playbackSpeed,
                    showLyricsOnTv = castState.showLyricsOnTv,
                    showRomaji = _uiState.value.showRomaji,
                    lyrics = preLyrics,
                    subtitlesEnabled = false,
                    subtitles = emptyList(),
                    sponsorSegments = preSponsors,
                    palette = palette,
                    upNext = null
                )
                castPreloadedTrack = CastPreparedTrack(
                    key = key,
                    targetItem = finalItem,
                    stream = streamSnapshot,
                    manualOverride = preloadOverride,
                    startPositionMs = startPosMs,
                    lyrics = preLyrics,
                    sponsorSegments = preSponsors,
                    palette = palette,
                    deferredResumePositionMs = deferredResumeMs
                )
                castPreloadingKey = null
                castManager.sendCommand(CastCommand.PreloadNext(payload))
                logger.info("PlayerController", "Cast preloaded next -> ${finalItem.id}")
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                castPreloadingKey = null
                castFailedPreloadKey = key
                logger.warn("PlayerController", "Cast preload failed for ${rawNextItem.id}", t)
            }
        }
    }

    private suspend fun computeResumePosForPreload(item: MediaItem, mode: PlaybackMode): Long {
        if (mode != PlaybackMode.VIDEO) return 0L
        val isElig = WatchProgressPolicy.isVideoProgressEligible(item, mode)
        if (!isElig) return 0L
        val saved = withContext(Dispatchers.IO) {
            database.getWatchProgressSync(item.id)
                ?: item.counterpartVideoId?.let { database.getWatchProgressSync(it) }
        }
        return WatchProgressPolicy.resolveResumePositionMs(
            local = saved,
            remoteWatchedPercentHint = item.watchedPercentHint,
            itemDurationSeconds = item.durationSeconds,
            explicitStartPositionMs = 0L,
            isVideoEligible = true
        )
    }

    private fun sendCastTrackPayloadForCurrent(
        snapshot: CastStreamSnapshot,
        startPositionMs: Long,
        autoPlay: Boolean,
        expectedToken: Long,
        loadNonce: Long = 0L
    ) {
        if (!castManager.isConnected || expectedToken != playGeneration.get()) return
        val state = _uiState.value
        val castState = castManager.state.value
        val upNextIdx = resolveOrPickUpcomingIndex(state)
        val upNextItem = upNextIdx?.let { state.queue.getOrNull(it) }
        val cachedPalette = synchronized(castPaletteLock) {
            castPaletteCache[snapshot.displayThumbnailUrl]
        }
        val payload = buildCastTrackPayload(
            snapshot = snapshot,
            startPositionMs = startPositionMs,
            autoPlay = autoPlay,
            playbackSpeed = state.playbackSpeed,
            showLyricsOnTv = castState.showLyricsOnTv,
            showRomaji = state.showRomaji,
            lyrics = state.lyrics,
            subtitlesEnabled = !state.selectedSubtitleLang.isNullOrBlank(),
            subtitles = activeSubtitleCues,
            sponsorSegments = state.sponsorSegments,
            palette = cachedPalette,
            upNext = upNextItem?.let { up ->
                val upThumb = computeDisplayThumbnail(up, state.playbackMode).takeIf {
                    it.startsWith("http", ignoreCase = true)
                }
                Triple(up.title.ifBlank { up.id }, up.author, upThumb)
            },
            loadNonce = loadNonce
        )
        val cmd = CastCommand.LoadTrack(payload)
        if (loadNonce > 0L) {
            pendingCastLoadNonce = loadNonce
            pendingCastLoadCommand = cmd
        }
        castManager.sendCommand(cmd)

        if (cachedPalette == null && snapshot.displayThumbnailUrl.isNotBlank()) {
            scope.launch {
                val computed = getOrComputeCastPalette(snapshot.displayThumbnailUrl) ?: return@launch
                if (!castManager.isConnected || expectedToken != playGeneration.get()) return@launch
                val cur = _uiState.value.currentItem ?: return@launch
                if (cur.id != snapshot.trackId) return@launch
                sendCastMetadataUpdate(cur, snapshot.displayThumbnailUrl, computed)
            }
        }
    }

    private fun buildCastTrackPayload(
        snapshot: CastStreamSnapshot,
        startPositionMs: Long,
        autoPlay: Boolean,
        playbackSpeed: Float,
        showLyricsOnTv: Boolean,
        showRomaji: Boolean,
        lyrics: SyncedLyrics?,
        subtitlesEnabled: Boolean,
        subtitles: List<SubtitleCue>,
        sponsorSegments: List<SponsorBlockSegment>,
        palette: CastPaletteColors?,
        upNext: Triple<String, String, String?>?,
        loadNonce: Long = 0L
    ): CastTrackPayload {
        val item = snapshot.item
        val remoteThumb = snapshot.displayThumbnailUrl.takeIf { it.startsWith("http", ignoreCase = true) }.orEmpty()
        val durationMs = ((snapshot.resolvedInfo?.durationSeconds ?: item.durationSeconds ?: 0L) * 1000L)
            .coerceAtLeast(0L)
        return CastTrackPayload(
            trackId = item.id,
            title = item.title.takeIf { it.isNotBlank() && it != item.id } ?: "VMTube",
            author = item.author,
            album = CounterpartMatcher.sanitizeAlbumName(item.album),
            artworkUrl = remoteThumb,
            streamUrl = snapshot.streamUrl,
            streamProtocol = snapshot.streamProtocol,
            streamHeaders = snapshot.streamHeaders,
            secondaryAudioUrl = snapshot.secondaryAudioUrl,
            secondaryAudioHeaders = snapshot.secondaryAudioHeaders,
            playbackMode = snapshot.mode.name,
            startPositionMs = startPositionMs.coerceAtLeast(0L),
            durationMs = durationMs,
            autoPlay = autoPlay,
            playbackSpeed = playbackSpeed.coerceIn(0.25f, 2.5f),
            maxVideoHeight = snapshot.selectedVideoHeight,
            showLyricsOnTv = showLyricsOnTv,
            showRomaji = showRomaji,
            lyrics = lyrics?.toCastPayload(item.id),
            subtitlesEnabled = subtitlesEnabled,
            subtitles = subtitles.map { CastSubtitleCue(it.startMs, it.endMs, it.text) },
            sponsorSegments = sponsorSegments.filter { it.enabled }.map {
                CastSponsorSegment(it.id, it.category.name, it.startSec, it.endSec)
            },
            preloadNextSeconds = preloadNextSeconds,
            crossfadeSeconds = crossfadeSeconds,
            palette = palette,
            upNextTitle = upNext?.first,
            upNextAuthor = upNext?.second,
            upNextArtworkUrl = upNext?.third,
            streamId = snapshot.loadedStreamId ?: item.id,
            loadNonce = loadNonce
        )
    }

    private fun SyncedLyrics.toCastPayload(fallbackMediaId: String): CastLyricsPayload = CastLyricsPayload(
        mediaId = mediaId.ifBlank { fallbackMediaId },
        source = source,
        syncType = syncType.name,
        lines = lines.map { line ->
            CastLyricLine(
                startMs = line.startMs,
                endMs = line.endMs,
                text = line.text,
                romaji = line.romaji,
                syllables = line.syllables.map { syl ->
                    CastLyricSyllable(
                        startMs = syl.startMs,
                        endMs = syl.endMs,
                        text = syl.text,
                        romaji = syl.romaji
                    )
                },
                isBackground = line.isBackground
            )
        },
        hasJapanese = hasJapanese
    )

    private fun sendCastLyricsUpdateIfConnected() {
        if (!castManager.isConnected) return
        val state = _uiState.value
        val item = state.currentItem ?: return
        castManager.sendCommand(
            CastCommand.UpdateLyrics(
                trackId = item.id,
                showOnTv = castManager.state.value.showLyricsOnTv,
                showRomaji = state.showRomaji,
                lyrics = state.lyrics?.toCastPayload(item.id)
            )
        )
    }

    private fun sendCastSubtitlesUpdateIfConnected(trackId: String, enabled: Boolean, cues: List<SubtitleCue>) {
        if (!castManager.isConnected) return
        castManager.sendCommand(
            CastCommand.UpdateSubtitles(
                trackId = trackId,
                enabled = enabled,
                cues = cues.map { CastSubtitleCue(it.startMs, it.endMs, it.text) }
            )
        )
    }

    private fun sendCastSponsorSegmentsUpdate(trackId: String, segments: List<SponsorBlockSegment>) {
        if (!castManager.isConnected) return
        castManager.sendCommand(
            CastCommand.UpdateSponsorSegments(
                trackId = trackId,
                segments = segments.filter { it.enabled }.map {
                    CastSponsorSegment(it.id, it.category.name, it.startSec, it.endSec)
                }
            )
        )
    }

    private fun sendCastMetadataUpdate(
        item: MediaItem,
        displayThumb: String,
        paletteOverride: CastPaletteColors? = null
    ) {
        if (!castManager.isConnected) return
        val cachedPalette = paletteOverride ?: synchronized(castPaletteLock) { castPaletteCache[displayThumb] }
        val remoteThumb = displayThumb.takeIf { it.startsWith("http", ignoreCase = true) }.orEmpty()
        castManager.sendCommand(
            CastCommand.UpdateMetadata(
                trackId = item.id,
                title = item.title.takeIf { it.isNotBlank() && it != item.id } ?: "VMTube",
                author = item.author,
                album = CounterpartMatcher.sanitizeAlbumName(item.album),
                artworkUrl = remoteThumb,
                palette = cachedPalette
            )
        )
    }

    private fun sendCastUpNextUpdate() {
        if (!castManager.isConnected) return
        val state = _uiState.value
        val upNextIdx = resolveOrPickUpcomingIndex(state)
        val upNextItem = upNextIdx?.let { state.queue.getOrNull(it) }
        val thumb = upNextItem?.let {
            computeDisplayThumbnail(it, state.playbackMode).takeIf { u -> u.startsWith("http", ignoreCase = true) }
        }
        castManager.sendCommand(
            CastCommand.UpdateUpNext(
                title = upNextItem?.title?.takeIf { it.isNotBlank() },
                author = upNextItem?.author?.takeIf { it.isNotBlank() },
                artworkUrl = thumb
            )
        )
    }

    fun getCachedArtworkMeshPalette(artworkUrl: String): CastPaletteColors? {
        if (artworkUrl.isBlank()) return null
        return synchronized(castPaletteLock) {
            castPaletteCache[artworkUrl]
        }
    }

    suspend fun getArtworkMeshPalette(artworkUrl: String): CastPaletteColors? =
        getOrComputeCastPalette(artworkUrl)

    private suspend fun getOrComputeCastPalette(artworkUrl: String): CastPaletteColors? = withContext(Dispatchers.IO) {
        if (artworkUrl.isBlank()) return@withContext null
        synchronized(castPaletteLock) {
            castPaletteCache[artworkUrl]?.let { return@withContext it }
        }
        val bytes = fetchArtworkBytes(artworkUrl) ?: return@withContext null
        runCatching {
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
            try {
                val targetW = 64.coerceAtMost(bitmap.width.coerceAtLeast(1))
                val targetH = 64.coerceAtMost(bitmap.height.coerceAtLeast(1))
                val scaled = if (bitmap.width != targetW || bitmap.height != targetH) {
                    Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
                } else {
                    bitmap
                }
                try {
                    val pixels = IntArray(scaled.width * scaled.height)
                    scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
                    CastPaletteExtractor.extractFromPixels(pixels).also { palette ->
                        synchronized(castPaletteLock) {
                            castPaletteCache[artworkUrl] = palette
                        }
                    }
                } finally {
                    if (scaled !== bitmap) scaled.recycle()
                }
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
    }

    fun stopAndClear() {
        saveCurrentVideoWatchProgress()
        playGeneration.incrementAndGet()
        resumeOnFocusGain = false
        finishOutgoingFadeImmediately()
        clearPreload(stopStandbyDeck = true)
        activeCastStream = null
        clearPendingCastLoad()
        clearConfirmedTvTrack()
        if (castManager.isConnected) {
            castManager.sendCommand(CastCommand.Stop)
        }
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
        cancelPendingVideoPrepare()
        activeDeckUsedVideo = false
        activeDeck.stop()
        activeDeck.clearMediaItems()
        standbyDeck.stop()
        standbyDeck.clearMediaItems()
        unregisterNoisyReceiver()
        abandonAudioFocus()
        _currentMediaMetadata.value = MediaMetadata.EMPTY
        _uiState.value = PlayerUiState()
        scope.launch(Dispatchers.IO) {
            runCatching { settingsRepository.saveLastPlaybackSession(null) }
        }
    }
}
