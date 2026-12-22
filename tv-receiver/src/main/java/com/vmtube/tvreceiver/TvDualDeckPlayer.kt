@file:OptIn(UnstableApi::class)

package com.vmtube.tvreceiver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes as AndroidAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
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
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.vmtube.cast.protocol.CAST_DEFAULT_PORT
import com.vmtube.cast.protocol.CastCommand
import com.vmtube.cast.protocol.CastEvent
import com.vmtube.cast.protocol.CastLyricsPayload
import com.vmtube.cast.protocol.CastPaletteColors
import com.vmtube.cast.protocol.CastPaletteExtractor
import com.vmtube.cast.protocol.CastTrackPayload
import com.vmtube.cast.protocol.CastTransitionMath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import androidx.media3.common.MediaItem as Media3Item

data class TvReceiverUiState(
    val isIdle: Boolean = true,
    val isClientConnected: Boolean = false,
    val deviceName: String = "VMTube TV",
    val localIpAddress: String = "",
    val port: Int = CAST_DEFAULT_PORT,
    val currentTrack: CastTrackPayload? = null,
    val playbackMode: String = "AUDIO",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val masterVolume: Float = 1.0f,
    val showLyricsOnTv: Boolean = true,
    val showRomaji: Boolean = true,
    val lyrics: CastLyricsPayload? = null,
    val activeLyricIndex: Int = -1,
    val subtitlesEnabled: Boolean = false,
    val currentSubtitleText: String? = null,
    val palette: CastPaletteColors = CastPaletteExtractor.DEFAULT_PALETTE,
    val upNextTitle: String? = null,
    val upNextAuthor: String? = null,
    val upNextArtworkUrl: String? = null,
    val showUpNextBadge: Boolean = false,
    val isCrossfading: Boolean = false,
    val preloadNextSeconds: Int = 15,
    val crossfadeSeconds: Int = 0,
    val videoSessionKey: Long = 0L,
    val hudTriggerTick: Long = 0L,
    val errorMessage: String? = null
)

class TvDualDeckPlayer(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    deviceName: String,
    localIpAddress: String,
    private val emitEvent: (CastEvent) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val androidAudioAttributes = AndroidAudioAttributes.Builder()
        .setUsage(AndroidAudioAttributes.USAGE_MEDIA)
        .setContentType(AndroidAudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    private var duckVolumeMultiplier = 1.0f

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        scope.launch(Dispatchers.Main.immediate) {
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    hasAudioFocus = false
                    resumeOnFocusGain = false
                    activeDeck.playWhenReady = false
                    activeDeck.pause()
                    outgoingFadingDeck?.let {
                        it.playWhenReady = false
                        it.pause()
                    }
                    emitStatusSnapshot(force = true)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    resumeOnFocusGain = activeDeck.playWhenReady || activeDeck.isPlaying
                    activeDeck.playWhenReady = false
                    activeDeck.pause()
                    outgoingFadingDeck?.let {
                        it.playWhenReady = false
                        it.pause()
                    }
                    emitStatusSnapshot(force = true)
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
                        activeDeck.playWhenReady = true
                        activeDeck.play()
                        outgoingFadingDeck?.let {
                            it.playWhenReady = true
                            it.play()
                        }
                        emitStatusSnapshot(force = true)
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

    private val defaultTvMaxHeightPx: Int = context.resources.displayMetrics.let { metrics ->
        minOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1080)
    }

    private val sharedBandwidthMeter = DefaultBandwidthMeter.Builder(context)
        .setInitialBitrateEstimate(25_000_000L)
        .build()

    private val tvMediaCodecSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        val decoders = MediaCodecSelector.DEFAULT.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder
        )
        if (!MimeTypes.isVideo(mimeType)) {
            decoders
        } else {
            TvVideoCodecPolicy.filterVideoDecoders(
                mimeType = mimeType,
                decoders = decoders,
                nameOf = { it.name },
                isHardware = { it.hardwareAccelerated },
                isSoftwareOnly = { it.softwareOnly }
            )
        }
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

    private val deckSelectors = IdentityHashMap<ExoPlayer, DefaultTrackSelector>()

    private fun createDeck(trackSelector: DefaultTrackSelector): ExoPlayer {
        val renderersFactory = DefaultRenderersFactory(context)
            .setMediaCodecSelector(tvMediaCodecSelector)
            .setEnableDecoderFallback(true)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(20_000, 60_000, 1_500, 3_000)
            .build()
        return ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setBandwidthMeter(sharedBandwidthMeter)
            .setAudioAttributes(audioAttributes, false)
            .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
            .build()
    }

    private fun allocateDeck(): ExoPlayer {
        val selector = DefaultTrackSelector(context)
        val deck = createDeck(selector)
        deckSelectors[deck] = selector
        attachDeckListener(deck)
        return deck
    }

    private fun selectorFor(deck: ExoPlayer): DefaultTrackSelector =
        deckSelectors[deck] ?: DefaultTrackSelector(context)

    private var activeDeck: ExoPlayer = allocateDeck()
    private var standbyDeck: ExoPlayer = allocateDeck()
    private var outgoingFadingDeck: ExoPlayer? = null
    private var activeDeckUsedVideo: Boolean = false
    private var pendingVideoPrepareDeck: ExoPlayer? = null
    private var pendingVideoPrepareRequestedAtMs: Long = 0L
    private var pendingVideoPrepareJob: Job? = null

    private val _activePlayer = MutableStateFlow(activeDeck)
    val activePlayer: StateFlow<ExoPlayer> = _activePlayer.asStateFlow()

    private val _uiState = MutableStateFlow(
        TvReceiverUiState(
            deviceName = deviceName,
            localIpAddress = localIpAddress,
            port = CAST_DEFAULT_PORT
        )
    )
    val uiState: StateFlow<TvReceiverUiState> = _uiState.asStateFlow()

    private data class TvPreloadedTrack(
        val payload: CastTrackPayload,
        val deck: ExoPlayer?,
        var isReady: Boolean = false
    )

    private val playGeneration = AtomicLong(0L)
    private var crossfadeJob: Job? = null
    private var paletteJob: Job? = null
    @Volatile
    private var preloadedTrack: TvPreloadedTrack? = null
    private val skippedSponsorIds = hashSetOf<String>()
    private var currentFadeOutGain = 0f
    private var currentFadeInGain = 1f
    private var lastStatusEmittedMs = 0L

    private val paletteCacheLock = Any()
    private val paletteCache = object : LinkedHashMap<String, CastPaletteColors>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CastPaletteColors>?): Boolean =
            size > 24
    }

    init {
        scope.launch {
            while (isActive) {
                tickPlaybackLoop()
                delay(if (_uiState.value.isPlaying) 80L else 350L)
            }
        }
    }

    fun updateNetworkInfo(deviceName: String, ipAddress: String) {
        scope.launch(Dispatchers.Main.immediate) {
            _uiState.update { it.copy(deviceName = deviceName, localIpAddress = ipAddress) }
        }
    }

    fun setClientConnected(connected: Boolean) {
        scope.launch(Dispatchers.Main.immediate) {
            _uiState.update { it.copy(isClientConnected = connected) }
            if (connected) {
                emitStatusSnapshot(force = true)
            }
        }
    }

    fun handleCommand(cmd: CastCommand) {
        scope.launch(Dispatchers.Main.immediate) {
            when (cmd) {
                is CastCommand.LoadTrack -> loadTrackInternal(cmd.track)
                is CastCommand.PreloadNext -> preloadNextInternal(cmd.track)
                is CastCommand.ClearPreload -> clearPreloadInternal(clearUpNextLabels = true)
                is CastCommand.Play -> {
                    if (requestAudioFocusIfNeeded()) {
                        activeDeck.playWhenReady = true
                        activeDeck.play()
                        outgoingFadingDeck?.let {
                            it.playWhenReady = true
                            it.play()
                        }
                    }
                    bumpHud()
                    emitStatusSnapshot(force = true)
                }
                is CastCommand.Pause -> {
                    resumeOnFocusGain = false
                    activeDeck.playWhenReady = false
                    activeDeck.pause()
                    outgoingFadingDeck?.let {
                        it.playWhenReady = false
                        it.pause()
                    }
                    bumpHud()
                    emitStatusSnapshot(force = true)
                }
                is CastCommand.Stop -> stopToIdle()
                is CastCommand.Ping -> emitEvent(CastEvent.Pong)
                is CastCommand.Seek -> {
                    finishOutgoingFadeImmediately()
                    val clamped = cmd.positionMs.coerceAtLeast(0L)
                    activeDeck.seekTo(clamped)
                    _uiState.update { cur ->
                        cur.copy(
                            positionMs = clamped,
                            activeLyricIndex = CastTransitionMath.findActiveLyricLineIndex(
                                cur.lyrics?.lines.orEmpty(),
                                clamped
                            ),
                            currentSubtitleText = if (cur.subtitlesEnabled) {
                                CastTransitionMath.findActiveSubtitleText(
                                    cur.currentTrack?.subtitles.orEmpty(),
                                    clamped
                                )
                            } else {
                                null
                            }
                        )
                    }
                    bumpHud()
                    emitStatusSnapshot(force = true)
                }
                is CastCommand.SetSpeed -> {
                    val speed = cmd.speed.coerceIn(0.25f, 2.5f)
                    activeDeck.setPlaybackSpeed(speed)
                    preloadedTrack?.deck?.let { deck ->
                        if (deck !== outgoingFadingDeck) deck.setPlaybackSpeed(speed)
                    }
                    _uiState.update { cur ->
                        cur.copy(currentTrack = cur.currentTrack?.copy(playbackSpeed = speed))
                    }
                }
                is CastCommand.SetVolume -> {
                    val vol = cmd.volume.coerceIn(0f, 1f)
                    _uiState.update { it.copy(masterVolume = vol) }
                    applyDeckVolumes()
                    emitStatusSnapshot(force = true)
                }
                is CastCommand.UpdateLyrics -> {
                    _uiState.update { cur ->
                        if (cur.currentTrack?.trackId != cmd.trackId) return@update cur
                        val pos = activeDeck.currentPosition.coerceAtLeast(0L)
                        cur.copy(
                            showLyricsOnTv = cmd.showOnTv,
                            showRomaji = cmd.showRomaji,
                            lyrics = cmd.lyrics,
                            activeLyricIndex = CastTransitionMath.findActiveLyricLineIndex(
                                cmd.lyrics?.lines.orEmpty(),
                                pos
                            ),
                            currentTrack = cur.currentTrack.copy(
                                showLyricsOnTv = cmd.showOnTv,
                                showRomaji = cmd.showRomaji,
                                lyrics = cmd.lyrics
                            )
                        )
                    }
                    emitStatusSnapshot(force = true)
                }
                is CastCommand.UpdateSubtitles -> {
                    _uiState.update { cur ->
                        if (cur.currentTrack?.trackId != cmd.trackId) return@update cur
                        val pos = activeDeck.currentPosition.coerceAtLeast(0L)
                        cur.copy(
                            subtitlesEnabled = cmd.enabled,
                            currentSubtitleText = if (cmd.enabled) {
                                CastTransitionMath.findActiveSubtitleText(cmd.cues, pos)
                            } else {
                                null
                            },
                            currentTrack = cur.currentTrack.copy(
                                subtitlesEnabled = cmd.enabled,
                                subtitles = cmd.cues
                            )
                        )
                    }
                }
                is CastCommand.UpdateTransitionConfig -> {
                    val preloadSec = CastTransitionMath.normalizePreloadSeconds(cmd.preloadNextSeconds)
                    val crossSec = CastTransitionMath.normalizeCrossfadeSeconds(cmd.crossfadeSeconds)
                    _uiState.update { cur ->
                        cur.copy(
                            preloadNextSeconds = preloadSec,
                            crossfadeSeconds = crossSec,
                            currentTrack = cur.currentTrack?.copy(
                                preloadNextSeconds = preloadSec,
                                crossfadeSeconds = crossSec
                            )
                        )
                    }
                }
                is CastCommand.UpdateUpNext -> {
                    _uiState.update {
                        it.copy(
                            upNextTitle = cmd.title,
                            upNextAuthor = cmd.author,
                            upNextArtworkUrl = cmd.artworkUrl
                        )
                    }
                }
                is CastCommand.UpdateMetadata -> {
                    val cachedPalette = synchronized(paletteCacheLock) { paletteCache[cmd.artworkUrl] }
                    _uiState.update { cur ->
                        if (cur.currentTrack?.trackId != cmd.trackId) return@update cur
                        val nextPalette = cmd.palette.takeIf { it.hasRichMesh() }
                            ?: cachedPalette.takeIf { it.hasRichMesh() }
                            ?: cmd.palette
                            ?: cachedPalette
                            ?: cur.palette
                        cur.copy(
                            palette = nextPalette,
                            currentTrack = cur.currentTrack.copy(
                                title = cmd.title,
                                author = cmd.author,
                                album = cmd.album,
                                artworkUrl = cmd.artworkUrl,
                                palette = cmd.palette
                            )
                        )
                    }
                    if (!cmd.palette.hasRichMesh() && !cachedPalette.hasRichMesh() && cmd.artworkUrl.isNotBlank()) {
                        launchPaletteFetch(cmd.artworkUrl, cmd.trackId)
                    }
                }
                is CastCommand.UpdateSponsorSegments -> {
                    _uiState.update { cur ->
                        if (cur.currentTrack?.trackId != cmd.trackId) return@update cur
                        cur.copy(currentTrack = cur.currentTrack.copy(sponsorSegments = cmd.segments))
                    }
                }
            }
        }
    }

    fun triggerRemoteAction(action: String, deltaMs: Long = 0L) {
        scope.launch(Dispatchers.Main.immediate) {
            bumpHud()
            when (action) {
                "TOGGLE" -> {
                    if (!_uiState.value.isIdle) {
                        if (activeDeck.isPlaying || activeDeck.playWhenReady) {
                            resumeOnFocusGain = false
                            activeDeck.playWhenReady = false
                            activeDeck.pause()
                            outgoingFadingDeck?.let {
                                it.playWhenReady = false
                                it.pause()
                            }
                        } else if (requestAudioFocusIfNeeded()) {
                            activeDeck.playWhenReady = true
                            activeDeck.play()
                            outgoingFadingDeck?.let {
                                it.playWhenReady = true
                                it.play()
                            }
                        }
                        emitStatusSnapshot(force = true)
                        emitEvent(CastEvent.RemoteControl(if (activeDeck.playWhenReady) "PLAY" else "PAUSE"))
                    }
                }
                "PLAY" -> {
                    if (!_uiState.value.isIdle && requestAudioFocusIfNeeded()) {
                        activeDeck.playWhenReady = true
                        activeDeck.play()
                        outgoingFadingDeck?.let {
                            it.playWhenReady = true
                            it.play()
                        }
                        emitStatusSnapshot(force = true)
                        emitEvent(CastEvent.RemoteControl("PLAY"))
                    }
                }
                "PAUSE" -> {
                    if (!_uiState.value.isIdle) {
                        resumeOnFocusGain = false
                        activeDeck.playWhenReady = false
                        activeDeck.pause()
                        outgoingFadingDeck?.let {
                            it.playWhenReady = false
                            it.pause()
                        }
                        emitStatusSnapshot(force = true)
                        emitEvent(CastEvent.RemoteControl("PAUSE"))
                    }
                }
                "SEEK_BY" -> {
                    if (!_uiState.value.isIdle) {
                        val dur = activeDeck.duration.takeIf { it > 0 && it != C.TIME_UNSET }
                            ?: _uiState.value.durationMs
                        val nextPos = (activeDeck.currentPosition + deltaMs)
                            .coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE)
                        activeDeck.seekTo(nextPos)
                        _uiState.update { it.copy(positionMs = nextPos) }
                        emitStatusSnapshot(force = true)
                        emitEvent(CastEvent.RemoteControl("SEEK_BY", deltaMs))
                    }
                }
                "NEXT", "PREVIOUS" -> emitEvent(CastEvent.RemoteControl(action))
            }
        }
    }

    private fun loadTrackInternal(track: CastTrackPayload) {
        android.util.Log.i(
            "TvDualDeckPlayer",
            "LoadTrack id=${track.trackId} stream=${track.streamId} mode=${track.playbackMode} nonce=${track.loadNonce}"
        )
        val gen = playGeneration.incrementAndGet()
        cancelPendingVideoPrepare()
        finishOutgoingFadeImmediately()
        clearPreloadInternal(clearUpNextLabels = false)
        skippedSponsorIds.clear()
        paletteJob?.cancel()

        val recreated = if (TvVideoCodecPolicy.shouldRecreateActiveDeck(activeDeckUsedVideo)) {
            recreateActiveDeck("load_${track.playbackMode}")
            true
        } else {
            false
        }
        val isVideo = track.playbackMode.equals("VIDEO", ignoreCase = true)

        currentFadeOutGain = 0f
        currentFadeInGain = 1f
        applyDeckVolumes()

        val cachedPalette = synchronized(paletteCacheLock) { paletteCache[track.artworkUrl] }
        val initialPalette = track.palette.takeIf { it.hasRichMesh() }
            ?: cachedPalette.takeIf { it.hasRichMesh() }
            ?: track.palette
            ?: cachedPalette
            ?: CastPaletteExtractor.DEFAULT_PALETTE
        val allowPlay = if (track.autoPlay) requestAudioFocusIfNeeded() else false

        _uiState.update { cur ->
            cur.copy(
                isIdle = false,
                currentTrack = track,
                playbackMode = track.playbackMode,
                isPlaying = allowPlay,
                isBuffering = true,
                positionMs = track.startPositionMs.coerceAtLeast(0L),
                durationMs = track.durationMs.coerceAtLeast(0L),
                showLyricsOnTv = track.showLyricsOnTv,
                showRomaji = track.showRomaji,
                lyrics = track.lyrics,
                activeLyricIndex = CastTransitionMath.findActiveLyricLineIndex(
                    track.lyrics?.lines.orEmpty(),
                    track.startPositionMs
                ),
                subtitlesEnabled = track.subtitlesEnabled,
                currentSubtitleText = if (track.subtitlesEnabled) {
                    CastTransitionMath.findActiveSubtitleText(track.subtitles, track.startPositionMs)
                } else {
                    null
                },
                palette = initialPalette,
                upNextTitle = track.upNextTitle,
                upNextAuthor = track.upNextAuthor,
                upNextArtworkUrl = track.upNextArtworkUrl,
                showUpNextBadge = false,
                isCrossfading = false,
                preloadNextSeconds = CastTransitionMath.normalizePreloadSeconds(track.preloadNextSeconds),
                crossfadeSeconds = CastTransitionMath.normalizeCrossfadeSeconds(track.crossfadeSeconds),
                videoSessionKey = if (isVideo) cur.videoSessionKey + 1L else cur.videoSessionKey,
                hudTriggerTick = cur.hudTriggerTick + 1L,
                errorMessage = null
            )
        }

        if (!track.palette.hasRichMesh() && !cachedPalette.hasRichMesh() && track.artworkUrl.isNotBlank()) {
            launchPaletteFetch(track.artworkUrl, track.trackId)
        }

        runCatching {
            val source = buildMediaSource(track)
            if (!recreated) {
                activeDeck.stop()
                activeDeck.clearMediaItems()
            }
            applyTrackSelection(activeDeck, track.playbackMode, track.maxVideoHeight)
            activeDeck.setPlaybackSpeed(track.playbackSpeed.coerceIn(0.25f, 2.5f))
            activeDeck.repeatMode = Player.REPEAT_MODE_OFF
            activeDeck.playWhenReady = allowPlay
            activeDeck.setMediaSource(source, track.startPositionMs.coerceAtLeast(0L))
            activeDeckUsedVideo = isVideo
            if (isVideo) {
                prepareActiveVideoWhenSurfaceReady(activeDeck, gen)
            } else {
                activeDeck.prepare()
            }
        }.onFailure { err ->
            if (gen == playGeneration.get()) {
                _uiState.update { it.copy(isBuffering = false, isPlaying = false, errorMessage = err.message) }
                emitEvent(CastEvent.PlaybackError(track.trackId, err.message ?: "Load failed"))
            }
        }
        emitStatusSnapshot(force = true)
    }

    private fun preloadNextInternal(track: CastTrackPayload) {
        if (outgoingFadingDeck === standbyDeck) return
        clearPreloadInternal(clearUpNextLabels = false)

        if (!track.palette.hasRichMesh() && track.artworkUrl.isNotBlank()) {
            launchPaletteFetch(track.artworkUrl, trackIdForUi = null)
        }

        if (!TvVideoCodecPolicy.shouldPrepareStandbyDeck(track.playbackMode)) {
            preloadedTrack = TvPreloadedTrack(
                payload = track,
                deck = null,
                isReady = true
            )
            _uiState.update {
                it.copy(
                    upNextTitle = track.title,
                    upNextAuthor = track.author,
                    upNextArtworkUrl = track.artworkUrl
                )
            }
            android.util.Log.i("TvDualDeckPlayer", "Stored deferred VIDEO preload id=${track.trackId}")
            return
        }

        runCatching {
            val source = buildMediaSource(track)
            applyTrackSelection(standbyDeck, track.playbackMode, track.maxVideoHeight)
            standbyDeck.volume = 0f
            standbyDeck.setPlaybackSpeed(track.playbackSpeed.coerceIn(0.25f, 2.5f))
            standbyDeck.repeatMode = Player.REPEAT_MODE_OFF
            standbyDeck.playWhenReady = false
            standbyDeck.setMediaSource(source, track.startPositionMs.coerceAtLeast(0L))
            standbyDeck.prepare()
            preloadedTrack = TvPreloadedTrack(
                payload = track,
                deck = standbyDeck,
                isReady = standbyDeck.playbackState == Player.STATE_READY
            )
            _uiState.update {
                it.copy(
                    upNextTitle = track.title,
                    upNextAuthor = track.author,
                    upNextArtworkUrl = track.artworkUrl
                )
            }
        }
    }

    private fun buildMediaSource(track: CastTrackPayload): MediaSource {
        val primary = buildSingleSource(track.streamUrl, track.streamProtocol, track.streamHeaders)
        val secUrl = track.secondaryAudioUrl?.takeIf { it.isNotBlank() }
        return if (secUrl != null && track.playbackMode == "VIDEO") {
            val audioSrc = buildSingleSource(secUrl, "https", track.secondaryAudioHeaders)
            MergingMediaSource(primary, audioSrc)
        } else {
            primary
        }
    }

    private fun buildSingleSource(
        url: String,
        protocol: String,
        headers: Map<String, String>
    ): MediaSource {
        val safeHeaders = headers.filterKeys { k ->
            val lower = k.lowercase()
            lower != "host" &&
                lower != "range" &&
                lower != "connection" &&
                lower != "accept-encoding" &&
                lower != "content-length" &&
                lower != "transfer-encoding"
        }
        val httpFactory = OkHttpDataSource.Factory(okHttpClient).apply {
            if (safeHeaders.isNotEmpty()) {
                setDefaultRequestProperties(safeHeaders)
            }
        }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val mediaItem = Media3Item.fromUri(url)
        val isHls = protocol.contains("m3u8", ignoreCase = true) ||
            url.contains(".m3u8", ignoreCase = true) ||
            url.contains("hls_playlist", ignoreCase = true)
        return if (isHls) {
            HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(mediaItem)
        } else {
            ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
        }
    }

    private fun applyTrackSelection(deck: ExoPlayer, mode: String, maxHeight: Int?) {
        val selector = selectorFor(deck)
        val builder = selector.buildUponParameters()
        if (mode == "AUDIO") {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            builder.clearVideoSizeConstraints()
        } else {
            val effectiveMaxH = TvVideoCodecPolicy.resolveEffectiveTvMaxHeight(maxHeight, defaultTvMaxHeightPx)
            builder.setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
            builder.setMaxVideoSize(Int.MAX_VALUE, effectiveMaxH)
            builder.setExceedVideoConstraintsIfNecessary(true)
            builder.setExceedRendererCapabilitiesIfNecessary(true)
            builder.setForceHighestSupportedBitrate(false)
        }
        selector.setParameters(builder)
    }

    private fun tickPlaybackLoop() {
        val cur = _uiState.value
        val track = cur.currentTrack
        if (cur.isIdle || track == null) return

        val pos = activeDeck.currentPosition.coerceAtLeast(0L)
        val dur = activeDeck.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: cur.durationMs
        val isPlaying = activeDeck.isPlaying
        val isBuffering = activeDeck.playbackState == Player.STATE_BUFFERING

        val lyricIdx = CastTransitionMath.findActiveLyricLineIndex(cur.lyrics?.lines.orEmpty(), pos)
        val subText = if (cur.subtitlesEnabled) {
            CastTransitionMath.findActiveSubtitleText(track.subtitles, pos)
        } else {
            null
        }

        val effectiveCrossfadeMs = CastTransitionMath.computeEffectiveCrossfadeMs(
            configuredCrossfadeSec = cur.crossfadeSeconds,
            isAudioMode = cur.playbackMode == "AUDIO",
            currentDurationMs = dur,
            nextDurationMs = preloadedTrack?.payload?.durationMs
        )
        val remainingMs = if (dur > 0L) (dur - pos).coerceAtLeast(0L) else Long.MAX_VALUE
        val upNextWindowMs = max(12_000L, effectiveCrossfadeMs + 4_000L)
        val showUpNext = !cur.upNextTitle.isNullOrBlank() && dur > 18_000L && remainingMs <= upNextWindowMs

        _uiState.update { state ->
            state.copy(
                positionMs = pos,
                durationMs = dur,
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                activeLyricIndex = lyricIdx,
                currentSubtitleText = subText,
                showUpNextBadge = showUpNext
            )
        }

        // SponsorBlock skip on TV
        if (isPlaying && track.sponsorSegments.isNotEmpty()) {
            val posSec = pos / 1000.0
            val match = track.sponsorSegments.firstOrNull { seg ->
                seg.id !in skippedSponsorIds && posSec >= seg.startSec && posSec < seg.endSec - 0.5
            }
            if (match != null) {
                skippedSponsorIds.add(match.id)
                val targetMs = (match.endSec * 1000.0).toLong().coerceAtLeast(pos + 250L)
                activeDeck.seekTo(targetMs)
                emitEvent(CastEvent.SponsorSkipped(match.id, match.category, match.endSec))
            }
        }

        // Trigger smooth equal-power crossfade when preloaded next track is ready
        if (isPlaying &&
            effectiveCrossfadeMs > 0L &&
            crossfadeJob?.isActive != true &&
            outgoingFadingDeck == null &&
            CastTransitionMath.shouldStartCrossfade(pos, dur, effectiveCrossfadeMs)
        ) {
            val ready = preloadedTrack
            val readyDeck = ready?.deck
            if (ready != null && readyDeck != null && (ready.isReady || readyDeck.playbackState == Player.STATE_READY)) {
                startCrossfadeTransition(
                    preloaded = ready,
                    remainingMediaMs = remainingMs,
                    effectiveCrossfadeMs = effectiveCrossfadeMs
                )
            }
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastStatusEmittedMs >= 500L) {
            emitStatusSnapshot(force = false)
        }
    }

    private fun startCrossfadeTransition(
        preloaded: TvPreloadedTrack,
        remainingMediaMs: Long,
        effectiveCrossfadeMs: Long
    ) {
        if (crossfadeJob?.isActive == true || outgoingFadingDeck != null) return
        val outgoing = activeDeck
        val incoming = preloaded.deck ?: return
        if (outgoing === incoming) return

        val currentSpeed = _uiState.value.currentTrack?.playbackSpeed ?: 1.0f
        val fadeRealMs = CastTransitionMath.computeCrossfadeRealDurationMs(
            remainingMediaMs = remainingMediaMs,
            effectiveCrossfadeMs = effectiveCrossfadeMs,
            playbackSpeed = currentSpeed
        )

        preloadedTrack = null
        activeDeck = incoming
        standbyDeck = outgoing
        outgoingFadingDeck = outgoing

        currentFadeOutGain = 1f
        currentFadeInGain = 0f
        outgoing.playWhenReady = true
        outgoing.play()
        incoming.volume = 0f
        incoming.setPlaybackSpeed(preloaded.payload.playbackSpeed.coerceIn(0.25f, 2.5f))
        incoming.repeatMode = Player.REPEAT_MODE_OFF
        incoming.playWhenReady = true
        incoming.play()
        applyDeckVolumes()

        promotePreloadedPayloadToUi(preloaded.payload, crossfading = true)
        _activePlayer.value = incoming
        emitEvent(CastEvent.TrackPromoted(preloaded.payload.trackId))
        emitStatusSnapshot(force = true)

        crossfadeJob = scope.launch {
            try {
                var elapsedMs = 0L
                var lastWallMs = SystemClock.elapsedRealtime()
                while (isActive) {
                    val nowWall = SystemClock.elapsedRealtime()
                    val delta = (nowWall - lastWallMs).coerceIn(0L, 120L)
                    lastWallMs = nowWall
                    if (outgoing.playbackState == Player.STATE_ENDED || outgoing.playbackState == Player.STATE_IDLE) {
                        break
                    }
                    if (!activeDeck.playWhenReady) {
                        delay(40L)
                        continue
                    }
                    elapsedMs += delta
                    val progress = (elapsedMs.toFloat() / fadeRealMs.toFloat()).coerceIn(0f, 1f)
                    val (outGain, inGain) = CastTransitionMath.computeCrossfadeVolumes(progress)
                    currentFadeOutGain = outGain
                    currentFadeInGain = inGain
                    applyDeckVolumes()
                    if (progress >= 1f) break
                    delay(25L)
                }
            } catch (_: CancellationException) {
            } finally {
                if (outgoingFadingDeck === outgoing) {
                    finishOutgoingFadeImmediately()
                }
            }
        }
    }

    private fun promotePreloadedPayloadToUi(next: CastTrackPayload, crossfading: Boolean) {
        playGeneration.incrementAndGet()
        skippedSponsorIds.clear()
        paletteJob?.cancel()
        val cachedPalette = synchronized(paletteCacheLock) { paletteCache[next.artworkUrl] }
        val palette = next.palette.takeIf { it.hasRichMesh() }
            ?: cachedPalette.takeIf { it.hasRichMesh() }
            ?: next.palette
            ?: cachedPalette
            ?: CastPaletteExtractor.DEFAULT_PALETTE

        _uiState.update { cur ->
            cur.copy(
                isIdle = false,
                currentTrack = next,
                playbackMode = next.playbackMode,
                isPlaying = true,
                isBuffering = false,
                positionMs = activeDeck.currentPosition.coerceAtLeast(0L),
                durationMs = activeDeck.duration.takeIf { it > 0 && it != C.TIME_UNSET }
                    ?: next.durationMs.coerceAtLeast(0L),
                showLyricsOnTv = next.showLyricsOnTv,
                showRomaji = next.showRomaji,
                lyrics = next.lyrics,
                activeLyricIndex = CastTransitionMath.findActiveLyricLineIndex(
                    next.lyrics?.lines.orEmpty(),
                    activeDeck.currentPosition.coerceAtLeast(0L)
                ),
                subtitlesEnabled = next.subtitlesEnabled,
                currentSubtitleText = if (next.subtitlesEnabled) {
                    CastTransitionMath.findActiveSubtitleText(next.subtitles, 0L)
                } else {
                    null
                },
                palette = palette,
                upNextTitle = next.upNextTitle,
                upNextAuthor = next.upNextAuthor,
                upNextArtworkUrl = next.upNextArtworkUrl,
                showUpNextBadge = false,
                isCrossfading = crossfading,
                preloadNextSeconds = CastTransitionMath.normalizePreloadSeconds(next.preloadNextSeconds),
                crossfadeSeconds = CastTransitionMath.normalizeCrossfadeSeconds(next.crossfadeSeconds),
                hudTriggerTick = cur.hudTriggerTick + 1L,
                errorMessage = null
            )
        }
        if (!next.palette.hasRichMesh() && !cachedPalette.hasRichMesh() && next.artworkUrl.isNotBlank()) {
            launchPaletteFetch(next.artworkUrl, next.trackId)
        }
        activeDeckUsedVideo = next.playbackMode.equals("VIDEO", ignoreCase = true)
    }

    private fun finishOutgoingFadeImmediately() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        outgoingFadingDeck?.let { out ->
            out.playWhenReady = false
            out.stop()
            out.clearMediaItems()
            out.volume = 0f
        }
        outgoingFadingDeck = null
        currentFadeOutGain = 0f
        currentFadeInGain = 1f
        applyDeckVolumes()
        _uiState.update { it.copy(isCrossfading = false) }
    }

    private fun clearPreloadInternal(clearUpNextLabels: Boolean) {
        val prev = preloadedTrack
        preloadedTrack = null
        val prevDeck = prev?.deck
        if (prevDeck != null && prevDeck !== activeDeck && prevDeck !== outgoingFadingDeck) {
            prevDeck.playWhenReady = false
            prevDeck.stop()
            prevDeck.clearMediaItems()
            prevDeck.volume = 0f
        }
        if (clearUpNextLabels) {
            _uiState.update {
                it.copy(upNextTitle = null, upNextAuthor = null, upNextArtworkUrl = null, showUpNextBadge = false)
            }
        }
    }

    private fun applyDeckVolumes() {
        val master = _uiState.value.masterVolume.coerceIn(0f, 1f)
        activeDeck.volume = (master * currentFadeInGain * duckVolumeMultiplier).coerceIn(0f, 1f)
        outgoingFadingDeck?.let { out ->
            if (out !== activeDeck) {
                out.volume = (master * currentFadeOutGain * duckVolumeMultiplier).coerceIn(0f, 1f)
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
                    android.util.Log.i(
                        "TvDualDeckPlayer",
                        "Video surface ready (${width}x${height}) in ${elapsed}ms -> prepare()"
                    )
                    deck.prepare()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (deck !== activeDeck) {
                    if (preloadedTrack?.deck === deck && playbackState == Player.STATE_READY) {
                        preloadedTrack?.isReady = true
                    }
                    return
                }
                if (playbackState == Player.STATE_ENDED) {
                    handlePlaybackEnded()
                } else {
                    _uiState.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (deck !== activeDeck) return
                _uiState.update { it.copy(isPlaying = isPlaying) }
                emitStatusSnapshot(force = true)
            }

            override fun onPlayerError(error: PlaybackException) {
                if (deck !== activeDeck) return
                val trackId = _uiState.value.currentTrack?.trackId
                val msg = error.localizedMessage ?: "ExoPlayer error"
                android.util.Log.w(
                    "TvDualDeckPlayer",
                    "Playback error trackId=$trackId mode=${_uiState.value.playbackMode}: $msg",
                    error
                )
                _uiState.update { it.copy(isBuffering = false, isPlaying = false, errorMessage = msg) }
                emitEvent(CastEvent.PlaybackError(trackId, msg))
            }
        })
    }

    private fun handlePlaybackEnded() {
        val preloaded = preloadedTrack
        if (preloaded != null &&
            preloaded.deck == null &&
            preloaded.payload.playbackMode.equals("VIDEO", ignoreCase = true)
        ) {
            preloadedTrack = null
            loadTrackInternal(preloaded.payload)
            emitEvent(CastEvent.TrackPromoted(preloaded.payload.trackId))
            emitStatusSnapshot(force = true)
            return
        }
        val preloadedDeck = preloaded?.deck
        if (preloaded != null && preloadedDeck != null && (preloaded.isReady || preloadedDeck.playbackState == Player.STATE_READY)) {
            val outgoing = activeDeck
            val incoming = preloadedDeck
            preloadedTrack = null
            activeDeck = incoming
            standbyDeck = outgoing
            currentFadeOutGain = 0f
            currentFadeInGain = 1f
            outgoing.playWhenReady = false
            outgoing.stop()
            outgoing.clearMediaItems()
            outgoing.volume = 0f
            applyDeckVolumes()
            incoming.setPlaybackSpeed(preloaded.payload.playbackSpeed.coerceIn(0.25f, 2.5f))
            incoming.playWhenReady = true
            incoming.play()
            promotePreloadedPayloadToUi(preloaded.payload, crossfading = false)
            _activePlayer.value = incoming
            emitEvent(CastEvent.TrackPromoted(preloaded.payload.trackId))
            emitStatusSnapshot(force = true)
            return
        }

        _uiState.update { it.copy(isPlaying = false, isBuffering = false) }
        val trackId = _uiState.value.currentTrack?.trackId ?: return
        emitEvent(CastEvent.TrackEnded(trackId))
        emitStatusSnapshot(force = true)
    }

    private fun stopToIdle() {
        playGeneration.incrementAndGet()
        cancelPendingVideoPrepare()
        finishOutgoingFadeImmediately()
        clearPreloadInternal(clearUpNextLabels = true)
        skippedSponsorIds.clear()
        paletteJob?.cancel()
        abandonAudioFocus()
        if (activeDeckUsedVideo) {
            recreateActiveDeck("stop_to_idle")
        } else {
            activeDeck.playWhenReady = false
            activeDeck.stop()
            activeDeck.clearMediaItems()
        }
        standbyDeck.playWhenReady = false
        standbyDeck.stop()
        standbyDeck.clearMediaItems()
        _uiState.update { cur ->
            TvReceiverUiState(
                isIdle = true,
                isClientConnected = cur.isClientConnected,
                deviceName = cur.deviceName,
                localIpAddress = cur.localIpAddress,
                port = cur.port,
                masterVolume = cur.masterVolume,
                preloadNextSeconds = cur.preloadNextSeconds,
                crossfadeSeconds = cur.crossfadeSeconds
            )
        }
        emitStatusSnapshot(force = true)
    }

    private fun bumpHud() {
        _uiState.update { it.copy(hudTriggerTick = it.hudTriggerTick + 1L) }
    }

    fun buildHelloEvent(deviceName: String, appVersion: String): CastEvent.Hello {
        val state = _uiState.value
        val track = state.currentTrack
        val preId = preloadedTrack?.payload?.trackId
        if (state.isIdle || track == null) {
            return CastEvent.Hello(
                deviceName = deviceName,
                protocolVersion = com.vmtube.cast.protocol.CAST_PROTOCOL_VERSION,
                appVersion = appVersion,
                isIdle = true,
                activeVolume = state.masterVolume,
                activeShowLyricsOnTv = state.showLyricsOnTv,
                activeShowRomaji = state.showRomaji
            )
        }
        return CastEvent.Hello(
            deviceName = deviceName,
            protocolVersion = com.vmtube.cast.protocol.CAST_PROTOCOL_VERSION,
            appVersion = appVersion,
            isIdle = false,
            activeTrackId = track.trackId,
            activeTitle = track.title,
            activeAuthor = track.author,
            activeAlbum = track.album,
            activeArtworkUrl = track.artworkUrl,
            activePlaybackMode = state.playbackMode,
            activePositionMs = state.positionMs.coerceAtLeast(0L),
            activeDurationMs = state.durationMs.coerceAtLeast(0L),
            activeIsPlaying = state.isPlaying,
            activeIsBuffering = state.isBuffering,
            activePlaybackSpeed = track.playbackSpeed.coerceIn(0.25f, 2.5f),
            activeVolume = state.masterVolume,
            activeShowLyricsOnTv = state.showLyricsOnTv,
            activeShowRomaji = state.showRomaji,
            activePreloadedTrackId = preId,
            activeStreamId = track.streamId,
            activeLoadNonce = track.loadNonce
        )
    }

    private fun emitStatusSnapshot(force: Boolean) {
        val state = _uiState.value
        if (!force && !state.isClientConnected) return
        lastStatusEmittedMs = SystemClock.elapsedRealtime()
        val pre = preloadedTrack
        emitEvent(
            CastEvent.Status(
                isIdle = state.isIdle,
                trackId = state.currentTrack?.trackId,
                playbackMode = state.playbackMode,
                isPlaying = state.isPlaying,
                isBuffering = state.isBuffering,
                positionMs = activeDeck.currentPosition.coerceAtLeast(0L),
                durationMs = activeDeck.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: state.durationMs,
                volume = state.masterVolume,
                preloadedTrackId = pre?.payload?.trackId,
                preloadedReady = pre?.let { it.isReady || it.deck?.playbackState == Player.STATE_READY } == true,
                isCrossfading = state.isCrossfading,
                showLyricsOnTv = state.showLyricsOnTv,
                showRomaji = state.showRomaji,
                streamId = state.currentTrack?.streamId,
                loadNonce = state.currentTrack?.loadNonce ?: 0L
            )
        )
    }

    private fun CastPaletteColors?.hasRichMesh(): Boolean =
        (this?.meshColorsArgb?.size ?: 0) >= 4

    private fun launchPaletteFetch(url: String, trackIdForUi: String?) {
        paletteJob = scope.launch {
            val extracted = withContext(Dispatchers.IO) { fetchPaletteForUrl(url) } ?: return@launch
            if (trackIdForUi != null) {
                _uiState.update { cur ->
                    if (cur.currentTrack?.trackId == trackIdForUi) cur.copy(palette = extracted) else cur
                }
            }
        }
    }

    private fun fetchPaletteForUrl(url: String): CastPaletteColors? {
        if (url.isBlank()) return null
        synchronized(paletteCacheLock) {
            paletteCache[url]?.let { return it }
        }
        return runCatching {
            val bytes = okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.bytes()
            } ?: return@runCatching null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxDim <= 0) return@runCatching null

            var sample = 1
            while (maxDim / sample > 96) sample *= 2
            val decoded = BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            ) ?: return@runCatching null

            try {
                val tw = decoded.width.coerceIn(1, 48)
                val th = decoded.height.coerceIn(1, 48)
                val scaled = if (decoded.width != tw || decoded.height != th) {
                    Bitmap.createScaledBitmap(decoded, tw, th, true)
                } else {
                    decoded
                }
                try {
                    val pixels = IntArray(tw * th)
                    scaled.getPixels(pixels, 0, tw, 0, 0, tw, th)
                    val palette = CastPaletteExtractor.extractFromPixels(pixels)
                    synchronized(paletteCacheLock) {
                        paletteCache[url] = palette
                    }
                    palette
                } finally {
                    if (scaled !== decoded) scaled.recycle()
                }
            } finally {
                decoded.recycle()
            }
        }.getOrNull()
    }

    private fun cancelPendingVideoPrepare() {
        pendingVideoPrepareJob?.cancel()
        pendingVideoPrepareJob = null
        pendingVideoPrepareDeck = null
    }

    private fun recreateActiveDeck(reason: String) {
        cancelPendingVideoPrepare()
        val old = activeDeck
        android.util.Log.i("TvDualDeckPlayer", "Recreating active video deck ($reason)")
        runCatching {
            old.playWhenReady = false
            old.clearVideoSurface()
            old.stop()
            old.release()
        }
        deckSelectors.remove(old)
        val fresh = allocateDeck()
        activeDeck = fresh
        activeDeckUsedVideo = false
        _activePlayer.value = fresh
    }

    private fun prepareActiveVideoWhenSurfaceReady(deck: ExoPlayer, expectedGen: Long) {
        cancelPendingVideoPrepare()
        pendingVideoPrepareDeck = deck
        pendingVideoPrepareRequestedAtMs = SystemClock.elapsedRealtime()
        pendingVideoPrepareJob = scope.launch {
            delay(250L)
            if (pendingVideoPrepareDeck === deck && expectedGen == playGeneration.get()) {
                pendingVideoPrepareDeck = null
                pendingVideoPrepareJob = null
                android.util.Log.w(
                    "TvDualDeckPlayer",
                    "Video prepare fallback after 250ms waiting for surface"
                )
                deck.prepare()
            }
        }
    }

    fun release() {
        cancelPendingVideoPrepare()
        crossfadeJob?.cancel()
        paletteJob?.cancel()
        abandonAudioFocus()
        scope.cancel()
        val allDecks = setOfNotNull(activeDeck, standbyDeck, outgoingFadingDeck)
        allDecks.forEach { d ->
            runCatching {
                d.clearVideoSurface()
                d.release()
            }
        }
        deckSelectors.clear()
    }
}
