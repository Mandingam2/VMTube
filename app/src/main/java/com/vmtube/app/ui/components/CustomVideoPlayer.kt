package com.vmtube.app.ui.components

import android.app.Activity
import android.content.Context
import android.graphics.Outline
import android.media.AudioManager
import android.provider.Settings
import android.view.View
import android.view.ViewOutlineProvider
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.LikeRating
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.QueueOrigin
import com.vmtube.app.core.model.SponsorBlockCategory
import com.vmtube.app.core.model.SponsorBlockSegment
import com.vmtube.app.core.util.PlayerGestureMath
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.player.PlayerUiState
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private val YouTubeAccentRed = Color(0xFFFF0033)

private enum class VerticalHudKind {
    BRIGHTNESS,
    VOLUME
}

private enum class VideoDragMode {
    NONE,
    BRIGHTNESS,
    VOLUME,
    HORIZONTAL_SKIP
}

/**
 * Modern YouTube-style custom Jetpack Compose video player built over ExoPlayer's
 * hardware video surface (`useController = false`).
 *
 * Supports:
 * - Auto-hiding clean gradient overlay synchronized with immersive system bars
 * - Double-tap left/right accumulating ±10s seek with animated side ripple
 * - Long-press temporary 2x playback speed boost
 * - Fullscreen vertical slide gestures for brightness (left) and volume (right)
 * - Fullscreen pinch-to-zoom (Fit ↔ Zoom to fill) + toggle button
 * - Screen lock (anti-accidental touch)
 * - Custom YouTube-style seekbar with buffer track, SponsorBlock markers & scrub preview bubble
 * - Integrated Quality, Speed, Audio Track, Subtitles, PiP, Audio↔Video switch & Fullscreen buttons
 */
@OptIn(UnstableApi::class)
@Composable
fun CustomVideoPlayer(
    state: PlayerUiState,
    exoPlayer: ExoPlayer,
    isFullscreen: Boolean,
    controlsVisible: Boolean,
    pauseAutoHide: Boolean,
    showSuggestionsPanel: Boolean = false,
    onToggleSuggestionsPanel: (Boolean) -> Unit = {},
    onControlsVisibleChange: (Boolean) -> Unit,
    onToggleFullscreen: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSwitchToAudio: () -> Unit,
    onOpenQualitySheet: () -> Unit,
    onOpenSpeedSheet: () -> Unit,
    onOpenAudioTrackSheet: () -> Unit,
    onOpenSubtitlesSheet: () -> Unit,
    onRateVideo: (LikeRating) -> Unit = {},
    onAddToPlaylistClick: (MediaItem) -> Unit = {},
    onPlaySuggestion: (MediaItem) -> Unit = {},
    onPlayQueueIndex: (Int) -> Unit = {},
    onPlayNext: (MediaItem) -> Unit = {},
    onAddToQueue: (MediaItem) -> Unit = {},
    onRefreshSuggestions: () -> Unit = {},
    onEnterPip: () -> Unit,
    onUndoSponsorSkip: () -> Unit,
    onConfirmSponsorSkip: () -> Unit = {},
    onDismissSponsorPrompt: () -> Unit = {},
    onAcceptResumePrompt: () -> Unit = {},
    onDismissResumePrompt: () -> Unit = {},
    onHorizontalSwipePreview: (direction: Int, armed: Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val activity = context as? Activity
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var isZoomedToFill by remember { mutableStateOf(false) }
    var isScreenLocked by remember { mutableStateOf(false) }
    var lockPromptVisible by remember { mutableStateOf(false) }
    var showRemainingTime by remember { mutableStateOf(false) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var scrubStartMs by remember { mutableLongStateOf(0L) }

    var interactionNonce by remember { mutableIntStateOf(0) }

    // Double-tap accumulating seek feedback
    var seekOverlaySide by remember { mutableIntStateOf(0) } // -1 = left, +1 = right, 0 = hidden
    var seekAccumSeconds by remember { mutableIntStateOf(0) }
    var seekFeedbackNonce by remember { mutableIntStateOf(0) }
    var lastDoubleTapMs by remember { mutableLongStateOf(0L) }

    // Long-press 2x speed boost
    var isBoost2xActive by remember { mutableStateOf(false) }

    // Brightness / Volume vertical drag HUD
    var activeHudKind by remember { mutableStateOf<VerticalHudKind?>(null) }
    var activeHudFraction by remember { mutableFloatStateOf(0.5f) }
    var hudHideNonce by remember { mutableIntStateOf(0) }

    // Zoom status pill toast
    var zoomBannerText by remember { mutableStateOf<String?>(null) }
    var zoomBannerNonce by remember { mutableIntStateOf(0) }

    // Horizontal swipe-to-skip tracking (released past threshold -> Next / Previous)
    var videoSwipeOffsetX by remember { mutableFloatStateOf(0f) }
    var videoSwipeArmed by remember { mutableStateOf(false) }

    val latestState by rememberUpdatedState(state)
    val latestExoPlayer by rememberUpdatedState(exoPlayer)
    val latestControlsVisible by rememberUpdatedState(controlsVisible)
    val latestLocked by rememberUpdatedState(isScreenLocked)
    val latestIsFullscreen by rememberUpdatedState(isFullscreen)
    val latestBoost2x by rememberUpdatedState(isBoost2xActive)
    val latestZoomed by rememberUpdatedState(isZoomedToFill)

    // Restore playback speed cleanly if player leaves composition during 2x hold
    DisposableEffect(Unit) {
        onDispose {
            if (isBoost2xActive) {
                latestExoPlayer.setPlaybackSpeed(latestState.playbackSpeed)
            }
        }
    }

    // Unlock screen & restore auto brightness cleanly when leaving fullscreen
    DisposableEffect(isFullscreen) {
        if (!isFullscreen) {
            isScreenLocked = false
            lockPromptVisible = false
            isZoomedToFill = false
        }
        onDispose {
            if (isFullscreen) {
                resetWindowBrightness(activity)
            }
        }
    }

    // Auto-hide controls after 3.5s while playing
    LaunchedEffect(controlsVisible, state.isPlaying, isScrubbing, pauseAutoHide, isScreenLocked, interactionNonce) {
        if (controlsVisible && state.isPlaying && !isScrubbing && !pauseAutoHide && !isScreenLocked) {
            delay(3500L)
            onControlsVisibleChange(false)
        }
    }

    // Auto-hide lock prompt pill
    LaunchedEffect(lockPromptVisible, isScreenLocked) {
        if (lockPromptVisible && isScreenLocked) {
            delay(2500L)
            lockPromptVisible = false
        }
    }

    // Auto-hide double-tap seek indicator
    LaunchedEffect(seekFeedbackNonce) {
        if (seekOverlaySide != 0) {
            delay(750L)
            seekOverlaySide = 0
            seekAccumSeconds = 0
        }
    }

    // Auto-hide brightness/volume HUD shortly after drag release
    LaunchedEffect(hudHideNonce) {
        if (activeHudKind != null) {
            delay(850L)
            activeHudKind = null
        }
    }

    // Auto-hide zoom banner
    LaunchedEffect(zoomBannerNonce) {
        if (zoomBannerText != null) {
            delay(1100L)
            zoomBannerText = null
        }
    }

    val durMs = state.durationMs.coerceAtLeast(1L)
    val currentFraction = if (isScrubbing) {
        scrubFraction
    } else {
        (state.positionMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
    }
    val bufferedFraction = (state.bufferedPositionMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)

    val nextPreviewIdx = PlayerGestureMath.resolveSwipeNextIndex(
        queueSize = state.queue.size,
        currentIndex = state.queueIndex,
        repeatAll = state.repeatMode == Player.REPEAT_MODE_ALL,
        repeatOne = state.repeatMode == Player.REPEAT_MODE_ONE,
        shuffleEnabled = state.shuffleEnabled
    )
    val prevPreviewIdx = PlayerGestureMath.resolveSwipePreviousIndex(
        queueSize = state.queue.size,
        currentIndex = state.queueIndex,
        positionMs = state.positionMs
    )
    val nextPreviewItem = nextPreviewIdx?.let { state.queue.getOrNull(it) }
    val prevPreviewItem = prevPreviewIdx?.let { state.queue.getOrNull(it) }
    val canSkipPrevious = prevPreviewItem != null
    val canSkipNext = nextPreviewItem != null
    val latestCanSkipNext by rememberUpdatedState(canSkipNext)
    val latestCanSkipPrevious by rememberUpdatedState(canSkipPrevious)
    val latestOnSkipNext by rememberUpdatedState(onSkipNext)
    val latestOnSkipPrevious by rememberUpdatedState(onSkipPrevious)
    val latestOnPlayQueueIndex by rememberUpdatedState(onPlayQueueIndex)
    val latestOnSwipePreview by rememberUpdatedState(onHorizontalSwipePreview)

    val cornerRadiusDp = if (isFullscreen) 0.dp else 18.dp
    val cornerRadiusPx = with(density) { cornerRadiusDp.toPx() }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadiusDp))
            .background(Color.Black)
    ) {
        // 1. Hardware Video Surface (ExoPlayer, no Media3 XML controls)
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = if (isZoomedToFill) {
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    } else {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                        }
                    }
                    clipToOutline = !isFullscreen
                    player = exoPlayer
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) view.player = exoPlayer
                val targetResize = if (isZoomedToFill) {
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                } else {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
                if (view.resizeMode != targetResize) {
                    view.resizeMode = targetResize
                }
                view.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(v: View, outline: Outline) {
                        outline.setRoundRect(0, 0, v.width, v.height, cornerRadiusPx)
                    }
                }
                view.clipToOutline = !isFullscreen
            },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Gesture Layer: Tap, Double-Tap ±10s, Long-Press 2x, Fullscreen Brightness/Volume & Pinch-to-Zoom
        val edgeExclusionPx = with(density) { 44.dp.toPx() }
        val touchSlopPx = with(density) { 14.dp.toPx() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                // Tap / Double-Tap / Long-Press 2x speed
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            try {
                                tryAwaitRelease()
                            } finally {
                                if (isBoost2xActive) {
                                    isBoost2xActive = false
                                    latestExoPlayer.setPlaybackSpeed(latestState.playbackSpeed)
                                }
                            }
                        },
                        onLongPress = {
                            if (!latestLocked && latestState.isPlaying && !latestState.isLoadingStream) {
                                isBoost2xActive = true
                                latestExoPlayer.setPlaybackSpeed(2.0f)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        },
                        onTap = {
                            if (latestLocked) {
                                lockPromptVisible = !lockPromptVisible
                            } else {
                                val next = !latestControlsVisible
                                onControlsVisibleChange(next)
                                if (next) interactionNonce++
                            }
                        },
                        onDoubleTap = { offset ->
                            if (latestLocked) {
                                lockPromptVisible = true
                                return@detectTapGestures
                            }
                            val width = size.width.toFloat().coerceAtLeast(1f)
                            val now = System.currentTimeMillis()
                            when {
                                offset.x < width * 0.38f -> {
                                    val newPos = (latestState.positionMs - 10_000L).coerceAtLeast(0L)
                                    onSeekTo(newPos)
                                    val stack = seekOverlaySide == -1 && (now - lastDoubleTapMs) < 850L
                                    seekAccumSeconds = if (stack) seekAccumSeconds + 10 else 10
                                    seekOverlaySide = -1
                                    lastDoubleTapMs = now
                                    seekFeedbackNonce++
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                offset.x > width * 0.62f -> {
                                    val maxPos = latestState.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                                    val newPos = (latestState.positionMs + 10_000L).coerceAtMost(maxPos)
                                    onSeekTo(newPos)
                                    val stack = seekOverlaySide == 1 && (now - lastDoubleTapMs) < 850L
                                    seekAccumSeconds = if (stack) seekAccumSeconds + 10 else 10
                                    seekOverlaySide = 1
                                    lastDoubleTapMs = now
                                    seekFeedbackNonce++
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                else -> {
                                    onTogglePlayPause()
                                    onControlsVisibleChange(true)
                                    interactionNonce++
                                }
                            }
                        }
                    )
                }
                // Fullscreen vertical brightness/volume drag & pinch-to-zoom + horizontal swipe-to-skip
                .pointerInput(isFullscreen, isScreenLocked) {
                    if (isScreenLocked) return@pointerInput
                    val audioManager = if (isFullscreen) {
                        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    } else {
                        null
                    }
                    val minSkipThresholdPx = with(density) { 64.dp.toPx() }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.isConsumed) return@awaitEachGesture
                        val startPos = down.position
                        val totalWidth = size.width.toFloat().coerceAtLeast(1f)
                        val totalHeight = size.height.toFloat().coerceAtLeast(1f)
                        val skipThresholdPx = PlayerGestureMath.computeHorizontalThresholdPx(
                            containerWidthPx = totalWidth,
                            thresholdFraction = PlayerGestureMath.DEFAULT_SKIP_THRESHOLD_FRACTION,
                            minThresholdPx = minSkipThresholdPx
                        )
                        val maxSkipDragPx = (totalWidth * 0.42f).coerceAtLeast(skipThresholdPx)

                        // Leave top/bottom edge untouched for Android system bars swipe in fullscreen
                        val inSystemEdge = latestIsFullscreen &&
                            (startPos.y < edgeExclusionPx || startPos.y > totalHeight - edgeExclusionPx)

                        var dragMode = VideoDragMode.NONE
                        var cumulativeZoom = 1f
                        var zoomToggledThisGesture = false
                        var startBrightness = 0.5f
                        var startVolumeFrac = 0.5f
                        var totalDx = 0f
                        var totalDy = 0f

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val activeChanges = event.changes.filter { it.pressed }
                                if (activeChanges.isEmpty()) break

                                // 2-finger pinch-to-zoom (fullscreen only)
                                if (activeChanges.size >= 2) {
                                    if (latestIsFullscreen) {
                                        val zoomChange = event.calculateZoom()
                                        if (zoomChange != 1f) {
                                            cumulativeZoom *= zoomChange
                                            activeChanges.forEach { it.consume() }
                                            if (!zoomToggledThisGesture) {
                                                if (cumulativeZoom > 1.15f && !latestZoomed) {
                                                    isZoomedToFill = true
                                                    zoomToggledThisGesture = true
                                                    zoomBannerText = strings.playerZoomFill
                                                    zoomBannerNonce++
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                } else if (cumulativeZoom < 0.87f && latestZoomed) {
                                                    isZoomedToFill = false
                                                    zoomToggledThisGesture = true
                                                    zoomBannerText = strings.playerZoomFit
                                                    zoomBannerNonce++
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            }
                                        }
                                    }
                                    continue
                                }

                                if (zoomToggledThisGesture || latestBoost2x) continue

                                val change = activeChanges.first()
                                if (dragMode == VideoDragMode.NONE && change.isConsumed) break
                                val delta = change.position - change.previousPosition
                                totalDx += delta.x
                                totalDy += delta.y

                                if (dragMode == VideoDragMode.NONE) {
                                    if (abs(totalDx) > touchSlopPx && abs(totalDx) > abs(totalDy) * 1.25f) {
                                        dragMode = VideoDragMode.HORIZONTAL_SKIP
                                    } else if (
                                        latestIsFullscreen &&
                                        !inSystemEdge &&
                                        abs(totalDy) > touchSlopPx &&
                                        abs(totalDy) > abs(totalDx) * 1.35f
                                    ) {
                                        dragMode = if (startPos.x < totalWidth / 2f) {
                                            VideoDragMode.BRIGHTNESS
                                        } else {
                                            VideoDragMode.VOLUME
                                        }
                                        if (dragMode == VideoDragMode.BRIGHTNESS) {
                                            startBrightness = readCurrentBrightness(activity, context)
                                            activeHudFraction = startBrightness
                                            activeHudKind = VerticalHudKind.BRIGHTNESS
                                        } else {
                                            val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                                ?.coerceAtLeast(1) ?: 15
                                            val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                                            startVolumeFrac = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
                                            activeHudFraction = startVolumeFrac
                                            activeHudKind = VerticalHudKind.VOLUME
                                        }
                                    }
                                }

                                when (dragMode) {
                                    VideoDragMode.HORIZONTAL_SKIP -> {
                                        change.consume()
                                        val rubber = PlayerGestureMath.applyHorizontalRubberBand(
                                            rawOffsetX = totalDx,
                                            canSkipNext = latestCanSkipNext,
                                            canSkipPrevious = latestCanSkipPrevious,
                                            maxDragPx = maxSkipDragPx
                                        )
                                        videoSwipeOffsetX = rubber
                                        val armedNow = PlayerGestureMath.evaluateHorizontalSkipRelease(
                                            offsetX = rubber,
                                            containerWidthPx = totalWidth,
                                            canSkipNext = latestCanSkipNext,
                                            canSkipPrevious = latestCanSkipPrevious,
                                            minThresholdPx = minSkipThresholdPx
                                        ) != 0
                                        if (armedNow && !videoSwipeArmed) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        videoSwipeArmed = armedNow
                                        val previewDir = when {
                                            abs(rubber) <= touchSlopPx -> 0
                                            rubber < 0f && latestCanSkipNext -> 1
                                            rubber > 0f && latestCanSkipPrevious -> -1
                                            else -> 0
                                        }
                                        latestOnSwipePreview(previewDir, armedNow)
                                    }

                                    VideoDragMode.BRIGHTNESS, VideoDragMode.VOLUME -> {
                                        if (delta.y != 0f) {
                                            change.consume()
                                            // Full height drag = 100% range (slightly sensitive for thumb reach: 65% of height)
                                            val fracDelta = -(totalDy / (totalHeight * 0.65f))
                                            if (dragMode == VideoDragMode.BRIGHTNESS) {
                                                val target = (startBrightness + fracDelta).coerceIn(0.02f, 1f)
                                                activeHudFraction = target
                                                applyWindowBrightness(activity, target)
                                            } else if (audioManager != null) {
                                                val target = (startVolumeFrac + fracDelta).coerceIn(0f, 1f)
                                                activeHudFraction = target
                                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                                val newStep = (target * maxVol).roundToInt().coerceIn(0, maxVol)
                                                if (newStep != audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newStep, 0)
                                                }
                                            }
                                        }
                                    }

                                    VideoDragMode.NONE -> Unit
                                }
                            }

                            if (dragMode == VideoDragMode.HORIZONTAL_SKIP) {
                                val action = PlayerGestureMath.evaluateHorizontalSkipRelease(
                                    offsetX = videoSwipeOffsetX,
                                    containerWidthPx = totalWidth,
                                    canSkipNext = latestCanSkipNext,
                                    canSkipPrevious = latestCanSkipPrevious,
                                    minThresholdPx = minSkipThresholdPx
                                )
                                if (action > 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    latestOnSkipNext()
                                } else if (action < 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (latestState.queueIndex > 0) {
                                        latestOnPlayQueueIndex(latestState.queueIndex - 1)
                                    } else {
                                        latestOnSkipPrevious()
                                    }
                                }
                            }
                        } finally {
                            if (dragMode == VideoDragMode.BRIGHTNESS || dragMode == VideoDragMode.VOLUME) {
                                hudHideNonce++
                            }
                            videoSwipeOffsetX = 0f
                            videoSwipeArmed = false
                            latestOnSwipePreview(0, false)
                        }
                    }
                }
        )

        // 3. Double-tap ±10s Side Ripple Feedback
        AnimatedVisibility(
            visible = seekOverlaySide == -1,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(0.38f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.24f),
                                Color.Transparent
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.FastRewind,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "-${seekAccumSeconds} s",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = seekOverlaySide == 1,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(0.38f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.24f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "+${seekAccumSeconds} s",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 4. Long-press 2x Speed Pill (YouTube style at top-center)
        AnimatedVisibility(
            visible = isBoost2xActive,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .then(if (isFullscreen) Modifier.statusBarsPadding() else Modifier)
                .padding(top = 14.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = strings.playerSpeed2xBadge,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // 4b. Horizontal Swipe Track Preview Pill (Fullscreen Video Next / Previous)
        AnimatedVisibility(
            visible = isFullscreen && abs(videoSwipeOffsetX) > touchSlopPx,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.92f),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 14.dp)
        ) {
            val isNextSwipe = videoSwipeOffsetX < 0f
            val targetItem = if (isNextSwipe) nextPreviewItem else prevPreviewItem
            val labelText = when {
                isNextSwipe && targetItem != null -> targetItem.title.ifBlank { strings.swipeNextHint }
                !isNextSwipe && targetItem != null -> targetItem.title.ifBlank { strings.swipePreviousHint }
                isNextSwipe -> strings.swipeNextHint
                else -> strings.swipePreviousHint
            }
            Surface(
                color = if (videoSwipeArmed) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
                } else {
                    Color.Black.copy(alpha = 0.78f)
                },
                shape = RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (targetItem != null && targetItem.thumbnailUrl.isNotBlank()) {
                        AsyncImage(
                            model = targetItem.thumbnailUrl,
                            contentDescription = targetItem.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Icon(
                        imageVector = if (isNextSwipe) Icons.Rounded.SkipNext else Icons.Rounded.SkipPrevious,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = labelText,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 190.dp)
                    )
                }
            }
        }

        // 5. Brightness / Volume Vertical Slide Pill HUD (Fullscreen)
        AnimatedVisibility(
            visible = activeHudKind != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .then(if (isFullscreen) Modifier.statusBarsPadding() else Modifier)
                .padding(top = 18.dp)
        ) {
            val kind = activeHudKind
            if (kind != null) {
                val pct = (activeHudFraction * 100f).roundToInt().coerceIn(0, 100)
                val icon = when {
                    kind == VerticalHudKind.BRIGHTNESS -> Icons.Rounded.Brightness6
                    pct == 0 -> Icons.AutoMirrored.Rounded.VolumeOff
                    else -> Icons.AutoMirrored.Rounded.VolumeUp
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Box(
                            modifier = Modifier
                                .width(110.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.28f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(activeHudFraction.coerceIn(0f, 1f))
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White)
                            )
                        }
                        Text(
                            text = "$pct%",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // 6. Pinch-to-Zoom Status Banner
        AnimatedVisibility(
            visible = zoomBannerText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .then(if (isFullscreen) Modifier.statusBarsPadding() else Modifier)
                .padding(top = 18.dp)
        ) {
            zoomBannerText?.let { banner ->
                Surface(
                    color = Color.Black.copy(alpha = 0.76f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = banner,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // 7. Live Subtitles Pill (rises smoothly when overlay controls are visible)
        val subtitleBottomPad by animateDpAsState(
            targetValue = when {
                isFullscreen && controlsVisible && !isScreenLocked && !showSuggestionsPanel -> 118.dp
                isFullscreen -> 22.dp
                controlsVisible -> 58.dp
                else -> 12.dp
            },
            label = "subPad"
        )
        if (!state.currentSubtitleText.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = if (isFullscreen) 40.dp else 14.dp)
                    .padding(bottom = subtitleBottomPad),
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = state.currentSubtitleText,
                    color = Color.White,
                    style = if (isFullscreen) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        // 7b. Deferred Video Resume Pill (bottom-left)
        val resumePromptBottomPad by animateDpAsState(
            targetValue = when {
                isFullscreen && controlsVisible && !isScreenLocked && !showSuggestionsPanel -> 110.dp
                isFullscreen -> 16.dp
                controlsVisible -> 56.dp
                else -> 10.dp
            },
            label = "resumePromptPad"
        )
        AnimatedVisibility(
            visible = state.resumePromptPositionMs != null && !isScreenLocked && !(isFullscreen && showSuggestionsPanel),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = if (isFullscreen) 18.dp else 10.dp,
                    bottom = resumePromptBottomPad
                )
        ) {
            state.resumePromptPositionMs?.let { resumePos ->
                VideoResumePromptPill(
                    positionMs = resumePos,
                    onResume = onAcceptResumePrompt,
                    onDismiss = onDismissResumePrompt
                )
            }
        }

        // 8. Buffering Spinner (visible even when controls are hidden)
        if ((state.isLoadingStream || state.isBuffering) && !controlsVisible) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 3.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(40.dp)
            )
        }

        // 9. Modern YouTube Controls Overlay
        AnimatedVisibility(
            visible = controlsVisible && !isScreenLocked && !(isFullscreen && showSuggestionsPanel),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.72f),
                            0.28f to Color.Black.copy(alpha = 0.26f),
                            0.72f to Color.Black.copy(alpha = 0.28f),
                            1f to Color.Black.copy(alpha = 0.80f)
                        )
                    )
            ) {
                // TOP BAR
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .then(if (isFullscreen) Modifier.statusBarsPadding() else Modifier)
                        .padding(
                            horizontal = if (isFullscreen) 14.dp else 8.dp,
                            vertical = if (isFullscreen) 8.dp else 4.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (isFullscreen) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = {
                                    interactionNonce++
                                    onToggleFullscreen()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.currentItem?.title.orEmpty(),
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val author = state.currentItem?.author.orEmpty()
                                if (author.isNotBlank()) {
                                    Text(
                                        text = author,
                                        color = Color.White.copy(alpha = 0.75f),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // Quick Audio mode switch in fullscreen
                        if (isFullscreen) {
                            Surface(
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        interactionNonce++
                                        onToggleFullscreen()
                                        onSwitchToAudio()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Audiotrack,
                                        contentDescription = strings.playerAudioMode,
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = strings.playerAudioMode,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                        }

                        // Compact Suggestions button inside inline portrait video player
                        if (!isFullscreen) {
                            IconButton(
                                onClick = {
                                    interactionNonce++
                                    onToggleSuggestionsPanel(true)
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = strings.playerSuggestionsBtn,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        // Subtitles CC button with active indicator
                        IconButton(
                            onClick = {
                                interactionNonce++
                                onOpenSubtitlesSheet()
                            },
                            modifier = Modifier.size(if (isFullscreen) 40.dp else 36.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.Subtitles,
                                    contentDescription = strings.playerSubtitlesBtn,
                                    tint = if (state.selectedSubtitleLang != null) YouTubeAccentRed else Color.White,
                                    modifier = Modifier.size(if (isFullscreen) 22.dp else 20.dp)
                                )
                                if (state.selectedSubtitleLang != null) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 1.dp)
                                            .size(width = 14.dp, height = 2.dp)
                                            .background(YouTubeAccentRed, RoundedCornerShape(50))
                                    )
                                }
                            }
                        }

                        // Quality button/pill (online video with qualities)
                        if (!state.isOffline && state.availableVideoQualities.isNotEmpty()) {
                            Surface(
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        interactionNonce++
                                        onOpenQualitySheet()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.HighQuality,
                                        contentDescription = strings.playerQualityBtn,
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = state.selectedVideoHeight?.let { "${it}p" } ?: "Auto",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        // Speed pill in fullscreen
                        if (isFullscreen) {
                            Spacer(Modifier.width(2.dp))
                            Surface(
                                color = if (state.playbackSpeed != 1.0f) {
                                    YouTubeAccentRed.copy(alpha = 0.85f)
                                } else {
                                    Color.White.copy(alpha = 0.16f)
                                },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        interactionNonce++
                                        onOpenSpeedSheet()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Speed,
                                        contentDescription = strings.playerSpeedBtn,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "${state.playbackSpeed}x",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        // Multi-audio track button in fullscreen
                        if (isFullscreen && !state.isOffline && state.availableAudioTracks.size > 1) {
                            IconButton(
                                onClick = {
                                    interactionNonce++
                                    onOpenAudioTrackSheet()
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Translate,
                                    contentDescription = strings.playerAudioTrackBtn,
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }

                        // Screen Lock in fullscreen
                        if (isFullscreen) {
                            IconButton(
                                onClick = {
                                    isScreenLocked = true
                                    lockPromptVisible = true
                                    onControlsVisibleChange(false)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LockOpen,
                                    contentDescription = strings.playerLockScreenDesc,
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }

                        // PiP button
                        IconButton(
                            onClick = {
                                interactionNonce++
                                onEnterPip()
                            },
                            modifier = Modifier.size(if (isFullscreen) 40.dp else 36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = strings.pipBtnDesc,
                                tint = Color.White,
                                modifier = Modifier.size(if (isFullscreen) 21.dp else 19.dp)
                            )
                        }
                    }
                }

                // CENTER TRANSPORT CLUSTER (Prev / Play-Pause / Next)
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 42.dp else 26.dp)
                ) {
                    IconButton(
                        onClick = {
                            interactionNonce++
                            onSkipPrevious()
                        },
                        enabled = canSkipPrevious,
                        modifier = Modifier
                            .size(if (isFullscreen) 48.dp else 40.dp)
                            .background(Color.Black.copy(alpha = 0.42f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = if (canSkipPrevious) 1f else 0.35f),
                            modifier = Modifier.size(if (isFullscreen) 30.dp else 24.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(if (isFullscreen) 64.dp else 54.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.52f))
                            .clickable(enabled = !state.isLoadingStream) {
                                interactionNonce++
                                onTogglePlayPause()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isLoadingStream || state.isBuffering) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(if (isFullscreen) 34.dp else 28.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(if (isFullscreen) 38.dp else 32.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            interactionNonce++
                            onSkipNext()
                        },
                        enabled = canSkipNext,
                        modifier = Modifier
                            .size(if (isFullscreen) 48.dp else 40.dp)
                            .background(Color.Black.copy(alpha = 0.42f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = if (canSkipNext) 1f else 0.35f),
                            modifier = Modifier.size(if (isFullscreen) 30.dp else 24.dp)
                        )
                    }
                }

                // BOTTOM AREA: SponsorBlock undo chip (fullscreen) + Timestamps + Custom YouTube Seekbar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(
                            start = if (isFullscreen) 18.dp else 10.dp,
                            end = if (isFullscreen) 18.dp else 10.dp,
                            bottom = if (isFullscreen) 14.dp else 6.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (isFullscreen) {
                        state.activeSponsorPrompt?.let { prompt ->
                            Surface(
                                color = Color.Black.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    TextButton(
                                        onClick = {
                                            interactionNonce++
                                            onConfirmSponsorSkip()
                                        }
                                    ) {
                                        Text(
                                            strings.sponsorBlockSkipNowBtn(strings.sponsorCategoryLabel(prompt.category)),
                                            color = YouTubeAccentRed,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            interactionNonce++
                                            onDismissSponsorPrompt()
                                        }
                                    ) {
                                        Text(
                                            strings.sponsorBlockDismissPromptBtn,
                                            color = Color.White.copy(alpha = 0.8f),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                        state.lastSkippedSponsor?.let { skipped ->
                            Surface(
                                color = Color.Black.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = strings.playerSponsorSkippedMsg(
                                            strings.sponsorCategoryLabel(skipped.category)
                                        ),
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    TextButton(
                                        onClick = {
                                            interactionNonce++
                                            onUndoSponsorSkip()
                                        }
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.Undo,
                                            contentDescription = null,
                                            tint = YouTubeAccentRed,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            strings.playerUndoSkipBtn,
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Time & Right Action Icons Row (YouTube places time + fullscreen just above/aligned with bar)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val displayPosMs = if (isScrubbing) (scrubFraction * durMs).toLong() else state.positionMs
                        val timeText = if (showRemainingTime && state.durationMs > 0L) {
                            val remainingSec = ((state.durationMs - displayPosMs).coerceAtLeast(0L)) / 1000L
                            "-${UrlParser.formatDuration(remainingSec)} / ${UrlParser.formatDuration(state.durationMs / 1000L)}"
                        } else {
                            "${UrlParser.formatDuration(displayPosMs / 1000L)} / ${UrlParser.formatDuration(state.durationMs / 1000L)}"
                        }
                        Text(
                            text = timeText,
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    showRemainingTime = !showRemainingTime
                                    interactionNonce++
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (isFullscreen) {
                                IconButton(
                                    onClick = {
                                        isZoomedToFill = !isZoomedToFill
                                        zoomBannerText = if (isZoomedToFill) strings.playerZoomFill else strings.playerZoomFit
                                        zoomBannerNonce++
                                        interactionNonce++
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isZoomedToFill) Icons.Rounded.FitScreen else Icons.Rounded.ZoomOutMap,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    interactionNonce++
                                    onToggleFullscreen()
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }

                    // Custom Modern YouTube Seekbar
                    YouTubeSeekBar(
                        progress = currentFraction,
                        buffered = bufferedFraction,
                        durationMs = state.durationMs,
                        sponsorSegments = state.sponsorSegments,
                        isScrubbing = isScrubbing,
                        scrubStartMs = scrubStartMs,
                        onScrubStart = { frac ->
                            isScrubbing = true
                            scrubStartMs = state.positionMs
                            scrubFraction = frac
                            interactionNonce++
                        },
                        onScrubMove = { frac ->
                            scrubFraction = frac
                        },
                        onScrubEnd = { frac ->
                            isScrubbing = false
                            onSeekTo((frac * durMs).toLong())
                            interactionNonce++
                        }
                    )

                    // Fullscreen YouTube-style Quick Actions & Suggestions row
                    if (isFullscreen) {
                        val activeVideo = state.currentItem
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (activeVideo != null && !activeVideo.isPlaylist) {
                                    val isLiked = state.likeRating == LikeRating.LIKE
                                    val isDisliked = state.likeRating == LikeRating.DISLIKE
                                    Surface(
                                        color = if (isLiked) YouTubeAccentRed.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable(enabled = !state.isUpdatingLike) {
                                                interactionNonce++
                                                onRateVideo(LikeRating.LIKE)
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isLiked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                                                contentDescription = strings.likeBtn,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = strings.likeBtn,
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    Surface(
                                        color = if (isDisliked) Color.White.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable(enabled = !state.isUpdatingLike) {
                                                interactionNonce++
                                                onRateVideo(LikeRating.DISLIKE)
                                            }
                                    ) {
                                        Icon(
                                            imageVector = if (isDisliked) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownOffAlt,
                                            contentDescription = strings.dislikeBtn,
                                            tint = Color.White,
                                            modifier = Modifier
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                                .size(16.dp)
                                        )
                                    }

                                    Surface(
                                        color = Color.White.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                interactionNonce++
                                                onAddToPlaylistClick(activeVideo)
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                                contentDescription = strings.addToPlaylistTitle,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = strings.addToPlaylistTitle,
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            Surface(
                                color = Color.White.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        interactionNonce++
                                        onToggleSuggestionsPanel(true)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = strings.playerSuggestionsBtn,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = strings.playerSuggestionsBtn,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 10. Fullscreen Side Suggestions & Up Next Panel
        AnimatedVisibility(
            visible = isFullscreen && showSuggestionsPanel,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.48f))
                        .clickable { onToggleSuggestionsPanel(false) }
                )
                Surface(
                    color = Color(0xF0121216),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(356.dp)
                        .fillMaxHeight()
                        .pointerInput(Unit) { detectTapGestures { } }
                ) {
                    FullscreenSuggestionsDrawer(
                        state = state,
                        onClose = { onToggleSuggestionsPanel(false) },
                        onRateVideo = onRateVideo,
                        onAddToPlaylistClick = onAddToPlaylistClick,
                        onPlaySuggestion = {
                            onToggleSuggestionsPanel(false)
                            onPlaySuggestion(it)
                        },
                        onPlayQueueIndex = {
                            onToggleSuggestionsPanel(false)
                            onPlayQueueIndex(it)
                        },
                        onPlayNext = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPlayNext(it)
                        },
                        onAddToQueue = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onAddToQueue(it)
                        },
                        onRefreshSuggestions = onRefreshSuggestions
                    )
                }
            }
        }

        // 10. Screen Lock Unlock Pill (only UI shown when locked and user taps)
        AnimatedVisibility(
            visible = isScreenLocked && lockPromptVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.82f),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable {
                        isScreenLocked = false
                        lockPromptVisible = false
                        onControlsVisibleChange(true)
                        interactionNonce++
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${strings.playerScreenLocked} • ${strings.playerUnlockScreen}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun YouTubeSeekBar(
    progress: Float,
    buffered: Float,
    durationMs: Long,
    sponsorSegments: List<SponsorBlockSegment>,
    isScrubbing: Boolean,
    scrubStartMs: Long,
    onScrubStart: (Float) -> Unit,
    onScrubMove: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit
) {
    val thumbRadius by animateFloatAsState(if (isScrubbing) 8.5f else 6f, label = "ytThumb")
    val trackHeight by animateFloatAsState(if (isScrubbing) 5f else 3f, label = "ytTrack")
    val latestOnStart by rememberUpdatedState(onScrubStart)
    val latestOnMove by rememberUpdatedState(onScrubMove)
    val latestOnEnd by rememberUpdatedState(onScrubEnd)

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth()
    ) {
        val barWidthPx = with(LocalDensity.current) { maxWidth.toPx().coerceAtLeast(1f) }
        var liveDragFraction by remember { mutableFloatStateOf(progress) }

        // Floating Timestamp Preview Bubble while scrubbing
        if (isScrubbing && durationMs > 0L) {
            val previewMs = (progress * durationMs).toLong().coerceIn(0L, durationMs)
            val deltaSec = ((previewMs - scrubStartMs) / 1000L)
            val deltaText = when {
                deltaSec > 0L -> " (+${deltaSec}s)"
                deltaSec < 0L -> " (${deltaSec}s)"
                else -> ""
            }
            val pillWidthPx = with(LocalDensity.current) { 104.dp.toPx() }
            val centerX = (progress * barWidthPx - pillWidthPx / 2f)
                .coerceIn(0f, (barWidthPx - pillWidthPx).coerceAtLeast(0f))
            Surface(
                color = Color.Black.copy(alpha = 0.86f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .offset { IntOffset(centerX.roundToInt(), (-36).dp.roundToPx()) }
            ) {
                Text(
                    text = "${UrlParser.formatDuration(previewMs / 1000L)}$deltaText",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        latestOnEnd(frac)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            liveDragFraction = frac
                            latestOnStart(frac)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val frac = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            liveDragFraction = frac
                            latestOnMove(frac)
                        },
                        onDragEnd = {
                            latestOnEnd(liveDragFraction)
                        },
                        onDragCancel = {
                            latestOnEnd(liveDragFraction)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val centerY = size.height / 2f
                val trackH = trackHeight.dp.toPx()
                val radiusPx = thumbRadius.dp.toPx()
                val usableW = size.width

                // 1. Background rail
                drawLine(
                    color = Color.White.copy(alpha = 0.28f),
                    start = Offset(0f, centerY),
                    end = Offset(usableW, centerY),
                    strokeWidth = trackH,
                    cap = StrokeCap.Round
                )

                // 2. Buffered rail
                val bufX = (buffered.coerceIn(0f, 1f) * usableW)
                if (bufX > 0f) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.50f),
                        start = Offset(0f, centerY),
                        end = Offset(bufX, centerY),
                        strokeWidth = trackH,
                        cap = StrokeCap.Round
                    )
                }

                // 3. Active YouTube Red progress rail
                val progX = (progress.coerceIn(0f, 1f) * usableW)
                if (progX > 0f) {
                    drawLine(
                        color = YouTubeAccentRed,
                        start = Offset(0f, centerY),
                        end = Offset(progX, centerY),
                        strokeWidth = trackH,
                        cap = StrokeCap.Round
                    )
                }

                // 4. SponsorBlock segment overlays
                if (sponsorSegments.isNotEmpty() && durationMs > 0L) {
                    val totalSec = durationMs / 1000.0
                    sponsorSegments.filter { it.enabled }.forEach { seg ->
                        val startFrac = (seg.startSec / totalSec).toFloat().coerceIn(0f, 1f)
                        val endFrac = (seg.endSec / totalSec).toFloat().coerceIn(startFrac, 1f)
                        val x = startFrac * usableW
                        val w = ((endFrac - startFrac) * usableW).coerceAtLeast(3f)
                        drawRoundRect(
                            color = sponsorCategoryColor(seg.category),
                            topLeft = Offset(x, centerY - trackH / 2f),
                            size = Size(w, trackH),
                            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                        )
                    }
                }

                // 5. Scrubbing halo & thumb
                if (isScrubbing) {
                    drawCircle(
                        color = YouTubeAccentRed.copy(alpha = 0.30f),
                        radius = radiusPx * 1.75f,
                        center = Offset(progX, centerY)
                    )
                }
                drawCircle(
                    color = YouTubeAccentRed,
                    radius = radiusPx,
                    center = Offset(progX, centerY)
                )
            }
        }
    }
}

private fun readCurrentBrightness(activity: Activity?, context: Context): Float {
    val winBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
    if (winBrightness in 0f..1f) return winBrightness
    val sys = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
    }.getOrDefault(128)
    return (sys / 255f).coerceIn(0.05f, 1f)
}

private fun applyWindowBrightness(activity: Activity?, fraction: Float) {
    val window = activity?.window ?: return
    val params = window.attributes
    params.screenBrightness = fraction.coerceIn(0.02f, 1f)
    window.attributes = params
}

private fun resetWindowBrightness(activity: Activity?) {
    val window = activity?.window ?: return
    val params = window.attributes
    if (params.screenBrightness >= 0f) {
        params.screenBrightness = -1f
        window.attributes = params
    }
}

internal fun sponsorCategoryColor(cat: SponsorBlockCategory): Color = when (cat) {
    SponsorBlockCategory.SPONSOR -> Color(0xFF00D400)
    SponsorBlockCategory.MUSIC_OFFTOPIC -> Color(0xFFFF9900)
    SponsorBlockCategory.INTRO -> Color(0xFF00D9E8)
    SponsorBlockCategory.OUTRO -> Color(0xFF3B82F6)
    SponsorBlockCategory.SELFPROMO -> Color(0xFFEAB308)
    SponsorBlockCategory.INTERACTION -> Color(0xFFC026D3)
}

@Composable
private fun FullscreenSuggestionsDrawer(
    state: PlayerUiState,
    onClose: () -> Unit,
    onRateVideo: (LikeRating) -> Unit,
    onAddToPlaylistClick: (MediaItem) -> Unit,
    onPlaySuggestion: (MediaItem) -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onPlayNext: (MediaItem) -> Unit,
    onAddToQueue: (MediaItem) -> Unit,
    onRefreshSuggestions: () -> Unit
) {
    val strings = LocalAppStrings.current
    val currentItem = state.currentItem
    val upcomingIndices = ((state.queueIndex + 1)..state.queue.lastIndex).take(3)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = YouTubeAccentRed,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = strings.suggestionsTitle,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onRefreshSuggestions, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = strings.suggestionsRefreshDesc,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (currentItem != null && !currentItem.isPlaylist) {
            val isLiked = state.likeRating == LikeRating.LIKE
            val isDisliked = state.likeRating == LikeRating.DISLIKE
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (isLiked) YouTubeAccentRed.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = !state.isUpdatingLike) { onRateVideo(LikeRating.LIKE) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                            contentDescription = strings.likeBtn,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = strings.likeBtn,
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Surface(
                    color = if (isDisliked) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = !state.isUpdatingLike) { onRateVideo(LikeRating.DISLIKE) }
                ) {
                    Icon(
                        imageVector = if (isDisliked) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownOffAlt,
                        contentDescription = strings.dislikeBtn,
                        tint = Color.White,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .size(15.dp)
                    )
                }
                Surface(
                    color = Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            onClose()
                            onAddToPlaylistClick(currentItem)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = strings.addToPlaylistTitle,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = strings.addToPlaylistTitle,
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (upcomingIndices.isNotEmpty()) {
                item(key = "fs_up_next_hdr") {
                    Text(
                        text = strings.suggestionsUpNextHeader,
                        color = YouTubeAccentRed,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(upcomingIndices, key = { idx -> "up_$idx" }) { idx ->
                    val upItem = state.queue[idx]
                    val origin = state.queueOrigins.getOrElse(idx) { QueueOrigin.CONTEXT }
                    val isSquare = upItem.contentMode == ContentMode.YOUTUBE_MUSIC || upItem.mediaKind == MediaKind.SONG
                    Surface(
                        color = Color.White.copy(alpha = 0.09f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPlayQueueIndex(idx) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = if (isSquare) 44.dp else 72.dp, height = 44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White.copy(alpha = 0.1f))
                            ) {
                                AsyncImage(
                                    model = upItem.thumbnailUrl,
                                    contentDescription = upItem.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (!isSquare) {
                                    VideoWatchProgressBar(
                                        item = upItem,
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                        barHeight = 3.dp
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = upItem.title,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = listOfNotNull(
                                    upItem.author.takeIf { it.isNotBlank() },
                                    upItem.durationText.takeIf { it.isNotBlank() }
                                        ?: upItem.durationSeconds?.let { UrlParser.formatDuration(it) }
                                ).joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        color = Color.White.copy(alpha = 0.68f),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (origin == QueueOrigin.USER_QUEUED) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAddCheck,
                                    contentDescription = strings.queueUserAddedBadge,
                                    tint = YouTubeAccentRed,
                                    modifier = Modifier
                                        .padding(start = 4.dp)
                                        .size(16.dp)
                                )
                            } else if (origin == QueueOrigin.AUTOPLAY) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = strings.queueAutoAddedBadge,
                                    tint = Color.White.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .padding(start = 4.dp)
                                        .size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            item(key = "fs_suggestions_hdr") {
                Text(
                    text = strings.suggestionsForYouHeader,
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (state.isLoadingSuggestions && state.suggestions.isEmpty()) {
                item(key = "fs_suggestions_loading") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.suggestionsLoading,
                            color = Color.White.copy(alpha = 0.75f),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            } else if (state.suggestions.isEmpty()) {
                item(key = "fs_suggestions_empty") {
                    Text(
                        text = strings.suggestionsEmpty,
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            } else {
                items(state.suggestions, key = { "fs_sug_${it.id}" }) { suggested ->
                    val isSquare = suggested.contentMode == ContentMode.YOUTUBE_MUSIC ||
                        suggested.mediaKind == MediaKind.SONG
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPlaySuggestion(suggested) }
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = if (isSquare) 46.dp else 76.dp, height = 46.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.1f))
                        ) {
                            AsyncImage(
                                model = suggested.thumbnailUrl,
                                contentDescription = suggested.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (!isSquare) {
                                VideoWatchProgressBar(
                                    item = suggested,
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                    barHeight = 3.dp
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = suggested.title,
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = listOfNotNull(
                                suggested.author.takeIf { it.isNotBlank() },
                                suggested.durationText.takeIf { it.isNotBlank() }
                                    ?: suggested.durationSeconds?.let { UrlParser.formatDuration(it) }
                            ).joinToString(" • ")
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    color = Color.White.copy(alpha = 0.68f),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = { onPlayNext(suggested) },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QueuePlayNext,
                                contentDescription = strings.playNextBtn,
                                tint = YouTubeAccentRed,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                onClose()
                                onAddToPlaylistClick(suggested)
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = strings.addToPlaylistTitle,
                                tint = Color.White.copy(alpha = 0.8f),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun VideoResumePromptPill(
    positionMs: Long,
    onResume: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val formatted = UrlParser.formatDuration((positionMs / 1000L).coerceAtLeast(0L))
    Surface(
        color = Color.Black.copy(alpha = 0.84f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onResume)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Replay,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = strings.resumeAtLabel(formatted),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = strings.cancelBtn,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
