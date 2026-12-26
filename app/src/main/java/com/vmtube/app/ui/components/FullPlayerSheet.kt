@file:OptIn(ExperimentalMaterial3Api::class)

package com.vmtube.app.ui.components

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.LikeRating
import com.vmtube.app.core.model.LyricsCandidate
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.SponsorBlockCategory
import com.vmtube.app.core.util.PlayerGestureMath
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.player.PlayerUiState
import com.vmtube.app.ui.theme.LocalAdaptiveThemeActive
import com.vmtube.app.ui.theme.SuccessGreen
import com.vmtube.cast.protocol.CastPaletteColors
import kotlin.math.abs

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun FullPlayerSheet(
    state: PlayerUiState,
    exoPlayer: ExoPlayer,
    isExternalModalOpen: Boolean = false,
    onCollapse: () -> Unit,
    onVerticalDragDelta: (Float) -> Unit = {},
    onVerticalDragEnd: (Float) -> Unit = {},
    onSwitchMode: (PlaybackMode) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectVideoQuality: (Int) -> Unit,
    onSelectAudioTrack: (String) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onToggleQueueLock: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onUndoSponsorSkip: () -> Unit,
    onConfirmSponsorSkip: () -> Unit = {},
    onDismissSponsorPrompt: () -> Unit = {},
    onDownloadClick: (MediaItem) -> Unit,
    onAddToPlaylistClick: (MediaItem) -> Unit,
    onPlaySuggestion: (MediaItem) -> Unit,
    onPlayNext: (MediaItem) -> Unit,
    onAddToQueue: (MediaItem) -> Unit,
    onMoreActions: (MediaItem) -> Unit,
    onRefreshSuggestions: () -> Unit,
    onLoadMoreSuggestions: () -> Unit = {},
    onToggleRomaji: () -> Unit,
    onSaveLyricsOffline: () -> Unit,
    onDeleteLyricsOffline: () -> Unit,
    onRetryLyrics: () -> Unit,
    onLoadLyricsCandidates: (String?) -> Unit,
    onSelectLyricsCandidate: (LyricsCandidate) -> Unit,
    onRateVideo: (LikeRating) -> Unit,
    onSelectSubtitle: (String?) -> Unit,
    onEnterPip: () -> Unit,
    onAcceptResumePrompt: () -> Unit = {},
    onDismissResumePrompt: () -> Unit = {},
    onCopyLink: (String) -> Unit = {},
    onShareExternal: (MediaItem, String) -> Unit = { _, _ -> },
    onLoadCounterpartCandidates: (PlaybackMode, String?) -> Unit = { _, _ -> },
    onSelectManualCounterpart: (PlaybackMode, MediaItem) -> Unit = { _, _ -> },
    onResetManualCounterpart: (PlaybackMode) -> Unit = {},
    castConnectedDeviceName: String? = null,
    castShowLyricsOnTv: Boolean = true,
    animatedPlayerBackgroundEnabled: Boolean = true,
    artworkMeshPalette: CastPaletteColors? = null,
    onOpenCastSheet: () -> Unit = {},
    onToggleCastShowLyricsOnTv: (Boolean) -> Unit = {}
) {
    val item = state.currentItem ?: return
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val activity = context as? Activity
    val density = LocalDensity.current
    val touchSlopPx = with(density) { 10.dp.toPx() }
    val minSkipThresholdPx = with(density) { 64.dp.toPx() }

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
    val handleSwipePrevious: () -> Unit = {
        if (state.queueIndex > 0) {
            onPlayQueueIndex(state.queueIndex - 1)
        } else {
            onSkipPrevious()
        }
    }

    var artworkDragOffsetX by remember { mutableFloatStateOf(0f) }
    var artworkIsDragging by remember { mutableStateOf(false) }
    var artworkArmed by remember { mutableStateOf(false) }
    var titleRawDragOffsetX by remember { mutableFloatStateOf(0f) }
    var titleDragOffsetX by remember { mutableFloatStateOf(0f) }
    var titleIsDragging by remember { mutableStateOf(false) }
    var titleArmed by remember { mutableStateOf(false) }
    var videoSwipePreviewDir by remember { mutableIntStateOf(0) }
    var videoSwipePreviewArmed by remember { mutableStateOf(false) }

    LaunchedEffect(item.id) {
        artworkDragOffsetX = 0f
        artworkIsDragging = false
        artworkArmed = false
        titleRawDragOffsetX = 0f
        titleDragOffsetX = 0f
        titleIsDragging = false
        titleArmed = false
        videoSwipePreviewDir = 0
        videoSwipePreviewArmed = false
    }

    val activePreviewDirection = when {
        artworkDragOffsetX < -touchSlopPx && canSkipNext -> 1
        artworkDragOffsetX > touchSlopPx && canSkipPrevious -> -1
        titleRawDragOffsetX < -touchSlopPx && canSkipNext -> 1
        titleRawDragOffsetX > touchSlopPx && canSkipPrevious -> -1
        videoSwipePreviewDir != 0 -> videoSwipePreviewDir
        else -> 0
    }
    val activePreviewArmed = when {
        abs(artworkDragOffsetX) > touchSlopPx -> artworkArmed
        abs(titleRawDragOffsetX) > touchSlopPx -> titleArmed
        videoSwipePreviewDir != 0 -> videoSwipePreviewArmed
        else -> false
    }
    val activePreviewItem = when {
        activePreviewDirection > 0 -> nextPreviewItem
        activePreviewDirection < 0 -> prevPreviewItem
        else -> null
    }
    var lastShownPreviewItem by remember { mutableStateOf<MediaItem?>(null) }
    var lastShownPreviewDir by remember { mutableIntStateOf(0) }
    if (activePreviewItem != null && activePreviewDirection != 0) {
        lastShownPreviewItem = activePreviewItem
        lastShownPreviewDir = activePreviewDirection
    }

    val displayedArtworkOffsetX by animateFloatAsState(
        targetValue = artworkDragOffsetX,
        animationSpec = if (artworkIsDragging) {
            spring(stiffness = 10_000f)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "fullPlayerArtworkSwipeOffset"
    )
    val displayedTitleOffsetX by animateFloatAsState(
        targetValue = titleDragOffsetX,
        animationSpec = if (titleIsDragging) {
            spring(stiffness = 10_000f)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "fullPlayerTitleSwipeOffset"
    )

    var isLandscapeFullscreen by remember { mutableStateOf(false) }
    var fullscreenControlsVisible by remember { mutableStateOf(true) }
    var portraitControlsVisible by remember { mutableStateOf(true) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showAudioTrackSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSuggestionsSheet by remember { mutableStateOf(false) }
    var suggestionsSheetShowQuickActions by remember { mutableStateOf(false) }
    var showFullscreenSuggestionsPanel by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showSubtitlesSheet by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showCounterpartSheet by remember { mutableStateOf(false) }

    val anyOverlaySheetOpen = showQualitySheet ||
        showAudioTrackSheet ||
        showSpeedSheet ||
        showSubtitlesSheet ||
        showShareSheet ||
        showCounterpartSheet ||
        showSuggestionsSheet ||
        showQueueSheet ||
        showFullscreenSuggestionsPanel ||
        isExternalModalOpen

    DisposableEffect(isLandscapeFullscreen) {
        val window = activity?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (isLandscapeFullscreen) {
            fullscreenControlsVisible = true
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            insetsController?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(isLandscapeFullscreen, fullscreenControlsVisible, anyOverlaySheetOpen) {
        val window = activity?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (isLandscapeFullscreen && state.playbackMode == PlaybackMode.VIDEO) {
            insetsController?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullscreenControlsVisible || anyOverlaySheetOpen) {
                insetsController?.show(WindowInsetsCompat.Type.systemBars())
            } else {
                insetsController?.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { }
    }

    BackHandler {
        if (isLandscapeFullscreen && showFullscreenSuggestionsPanel) {
            showFullscreenSuggestionsPanel = false
        } else if (isLandscapeFullscreen) {
            isLandscapeFullscreen = false
        } else {
            onCollapse()
        }
    }

    if (isLandscapeFullscreen && state.playbackMode == PlaybackMode.VIDEO) {
        CustomVideoPlayer(
            state = state,
            exoPlayer = exoPlayer,
            isFullscreen = true,
            controlsVisible = fullscreenControlsVisible,
            pauseAutoHide = anyOverlaySheetOpen,
            showSuggestionsPanel = showFullscreenSuggestionsPanel,
            onToggleSuggestionsPanel = { showFullscreenSuggestionsPanel = it },
            onControlsVisibleChange = { fullscreenControlsVisible = it },
            onToggleFullscreen = {
                showFullscreenSuggestionsPanel = false
                isLandscapeFullscreen = false
            },
            onTogglePlayPause = onTogglePlayPause,
            onSeekTo = onSeekTo,
            onSkipNext = onSkipNext,
            onSkipPrevious = onSkipPrevious,
            onSwitchToAudio = {
                showFullscreenSuggestionsPanel = false
                onSwitchMode(PlaybackMode.AUDIO)
            },
            onOpenQualitySheet = { showQualitySheet = true },
            onOpenSpeedSheet = { showSpeedSheet = true },
            onOpenAudioTrackSheet = { showAudioTrackSheet = true },
            onOpenSubtitlesSheet = { showSubtitlesSheet = true },
            onRateVideo = onRateVideo,
            onAddToPlaylistClick = onAddToPlaylistClick,
            onPlaySuggestion = onPlaySuggestion,
            onPlayQueueIndex = onPlayQueueIndex,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onRefreshSuggestions = onRefreshSuggestions,
            onEnterPip = {
                showFullscreenSuggestionsPanel = false
                isLandscapeFullscreen = false
                onEnterPip()
            },
            onUndoSponsorSkip = onUndoSponsorSkip,
            onConfirmSponsorSkip = onConfirmSponsorSkip,
            onDismissSponsorPrompt = onDismissSponsorPrompt,
            onAcceptResumePrompt = onAcceptResumePrompt,
            onDismissResumePrompt = onDismissResumePrompt,
            modifier = Modifier.fillMaxSize()
        )
    } else {

    val isAdaptiveTheme = LocalAdaptiveThemeActive.current
    val backdropColors = if (isAdaptiveTheme) {
        listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
            MaterialTheme.colorScheme.background
        )
    } else {
        listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.background
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        val scheme = MaterialTheme.colorScheme
        val isDarkBackdrop = scheme.background.luminance() < 0.5f
        val effectiveMeshPalette = remember(
            artworkMeshPalette,
            isDarkBackdrop,
            scheme.primary,
            scheme.secondary,
            scheme.primaryContainer,
            scheme.background
        ) {
            artworkMeshPalette ?: buildFallbackMeshPalette(
                primary = scheme.primary,
                secondary = scheme.secondary,
                primaryContainer = scheme.primaryContainer,
                background = scheme.background,
                isDark = isDarkBackdrop
            )
        }
        val boxBackgroundModifier = if (animatedPlayerBackgroundEnabled) {
            Modifier
        } else {
            Modifier.background(Brush.verticalGradient(colors = backdropColors))
        }
        Box(modifier = Modifier.fillMaxSize()) {
            if (animatedPlayerBackgroundEnabled) {
                AppleMusicMeshBackground(
                    palette = effectiveMeshPalette,
                    isPlaying = state.isPlaying,
                    isDarkMode = isDarkBackdrop,
                    baseBackground = scheme.background,
                    modifier = Modifier.fillMaxSize()
                )
            }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .then(boxBackgroundModifier)
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
            val metrics = rememberUiWindowMetrics(
                overrideWidthDp = maxWidth.value,
                overrideHeightDp = maxHeight.value
            )
            val sidePad = metrics.playerHorizontalPadding
            val sectionGap = metrics.playerVerticalGap
            val sheetContentModifier = if (metrics.playerMaxContentWidth != Dp.Unspecified) {
                Modifier.widthIn(max = metrics.playerMaxContentWidth).fillMaxSize()
            } else {
                Modifier.fillMaxSize()
            }
            val verticalBehaviorModifier = if (metrics.isShortScrollHeight) {
                Modifier.verticalScroll(rememberScrollState())
            } else {
                Modifier
            }
            val sectionPadModifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad)

            Column(
                modifier = sheetContentModifier
                    .then(verticalBehaviorModifier)
                    .padding(vertical = if (metrics.isCompactHeight) 6.dp else 8.dp),
                verticalArrangement = if (metrics.isShortScrollHeight) {
                    Arrangement.spacedBy(sectionGap)
                } else {
                    Arrangement.SpaceBetween
                }
            ) {
                // Top Drag Pill + Top Bar with Collapse + Audio/Video Switch + Status badge
                Column(
                    modifier = sectionPadModifier
                        .playerSheetDragGestures(
                            touchSlopPx = touchSlopPx,
                            minSkipThresholdPx = minSkipThresholdPx,
                            enableHorizontal = false,
                            enableVerticalCollapse = true,
                            canSkipNext = canSkipNext,
                            canSkipPrevious = canSkipPrevious,
                            onHorizontalOffset = { _, _, _ -> },
                            onSkipNext = onSkipNext,
                            onSkipPrevious = onSkipPrevious,
                            onVerticalDragDelta = onVerticalDragDelta,
                            onVerticalDragEnd = onVerticalDragEnd
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp, bottom = 4.dp)
                            .width(40.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f))
                    )
                    CenteredTopBarRow(
                        modifier = Modifier.fillMaxWidth(),
                        leading = {
                            IconButton(
                                onClick = onCollapse,
                                modifier = Modifier.size(if (metrics.isCompactWidth) 36.dp else 44.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(if (metrics.isCompactWidth) 26.dp else 30.dp)
                                )
                            }
                        },
                        center = {
                            PlaybackModePillToggle(
                                playbackMode = state.playbackMode,
                                audioLabel = strings.playerAudioMode,
                                videoLabel = strings.playerVideoMode,
                                compact = metrics.isCompactWidth,
                                showIcons = !metrics.isUltraCompactWidth,
                                onSelect = onSwitchMode
                            )
                        },
                        trailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompactWidth) 3.dp else 4.dp)
                            ) {
                                IconButton(
                                    onClick = onOpenCastSheet,
                                    modifier = Modifier.size(if (metrics.isCompactWidth) 32.dp else 34.dp)
                                ) {
                                    Icon(
                                        imageVector = if (castConnectedDeviceName != null) {
                                            Icons.Rounded.CastConnected
                                        } else {
                                            Icons.Rounded.Cast
                                        },
                                        contentDescription = strings.castBtnDesc,
                                        tint = if (castConnectedDeviceName != null) {
                                            SuccessGreen
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(if (metrics.isCompactWidth) 19.dp else 20.dp)
                                    )
                                }
                                Surface(
                                    color = if (state.isOffline) {
                                        SuccessGreen.copy(alpha = 0.2f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    shape = RoundedCornerShape(50)
                                ) {
                                    if (metrics.effectiveWidthDp >= 255f) {
                                        Text(
                                            text = if (state.isOffline) strings.playerOfflineBadge else strings.playerOnlineBadge,
                                            color = if (state.isOffline) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(
                                                horizontal = if (metrics.isCompactWidth) 7.dp else 8.dp,
                                                vertical = 4.dp
                                            )
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .padding(horizontal = 7.dp, vertical = 7.dp)
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(if (state.isOffline) SuccessGreen else MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                }
                            }
                        }
                    )
                }

                if (castConnectedDeviceName != null) {
                    Surface(
                        color = SuccessGreen.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = sectionPadModifier
                            .padding(vertical = 2.dp)
                            .clickable(onClick = onOpenCastSheet)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tv,
                                    contentDescription = null,
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = strings.castActiveOnDevice(castConnectedDeviceName),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SuccessGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = if (castShowLyricsOnTv) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.clickable {
                                    onToggleCastShowLyricsOnTv(!castShowLyricsOnTv)
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lyrics,
                                        contentDescription = strings.castShowLyricsOnTvLabel,
                                        tint = if (castShowLyricsOnTv) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "TV",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (castShowLyricsOnTv) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Center Stage: Synchronized Lyrics, Video Player OR Responsive Elevated Artwork
                val centerStageModifier = if (metrics.isShortScrollHeight) {
                    sectionPadModifier.height(
                        if (state.playbackMode == PlaybackMode.VIDEO && castConnectedDeviceName == null && !showLyrics) {
                            196.dp
                        } else {
                            172.dp
                        }
                    )
                } else {
                    sectionPadModifier.weight(1f)
                }
                Box(
                    modifier = centerStageModifier,
                    contentAlignment = Alignment.Center
                ) {
                    if (showLyrics) {
                        LyricsPanel(
                            trackId = item.id,
                            trackTitle = item.title,
                            trackAuthor = item.author,
                            lyrics = state.lyrics,
                            isLoading = state.isLoadingLyrics,
                            candidates = state.lyricsCandidates,
                            isLoadingCandidates = state.isLoadingLyricsCandidates,
                            showRomaji = state.showRomaji,
                            positionMs = state.positionMs,
                            onToggleRomaji = onToggleRomaji,
                            onSaveOffline = onSaveLyricsOffline,
                            onDeleteOffline = onDeleteLyricsOffline,
                            onRetry = onRetryLyrics,
                            onLoadCandidates = onLoadLyricsCandidates,
                            onSelectCandidate = onSelectLyricsCandidate,
                            onSeekTo = onSeekTo,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 4.dp)
                        )
                    } else if (state.playbackMode == PlaybackMode.VIDEO && castConnectedDeviceName == null) {
                        CustomVideoPlayer(
                            state = state,
                            exoPlayer = exoPlayer,
                            isFullscreen = false,
                            controlsVisible = portraitControlsVisible,
                            pauseAutoHide = anyOverlaySheetOpen,
                            showSuggestionsPanel = false,
                            onToggleSuggestionsPanel = {
                                suggestionsSheetShowQuickActions = true
                                showSuggestionsSheet = true
                            },
                            onControlsVisibleChange = { portraitControlsVisible = it },
                            onToggleFullscreen = {
                                showFullscreenSuggestionsPanel = false
                                isLandscapeFullscreen = true
                            },
                            onTogglePlayPause = onTogglePlayPause,
                            onSeekTo = onSeekTo,
                            onSkipNext = onSkipNext,
                            onSkipPrevious = onSkipPrevious,
                            onSwitchToAudio = { onSwitchMode(PlaybackMode.AUDIO) },
                            onOpenQualitySheet = { showQualitySheet = true },
                            onOpenSpeedSheet = { showSpeedSheet = true },
                            onOpenAudioTrackSheet = { showAudioTrackSheet = true },
                            onOpenSubtitlesSheet = { showSubtitlesSheet = true },
                            onRateVideo = onRateVideo,
                            onAddToPlaylistClick = onAddToPlaylistClick,
                            onPlaySuggestion = onPlaySuggestion,
                            onPlayQueueIndex = onPlayQueueIndex,
                            onPlayNext = onPlayNext,
                            onAddToQueue = onAddToQueue,
                            onRefreshSuggestions = onRefreshSuggestions,
                            onEnterPip = onEnterPip,
                            onUndoSponsorSkip = onUndoSponsorSkip,
                            onConfirmSponsorSkip = onConfirmSponsorSkip,
                            onDismissSponsorPrompt = onDismissSponsorPrompt,
                            onAcceptResumePrompt = onAcceptResumePrompt,
                            onDismissResumePrompt = onDismissResumePrompt,
                            onHorizontalSwipePreview = { dir, armed ->
                                videoSwipePreviewDir = dir
                                videoSwipePreviewArmed = armed
                            },
                            modifier = if (metrics.isShortScrollHeight) {
                                Modifier
                                    .widthIn(max = 348.dp)
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                            }
                        )
                    } else {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .playerSheetDragGestures(
                                    touchSlopPx = touchSlopPx,
                                    minSkipThresholdPx = minSkipThresholdPx,
                                    enableHorizontal = true,
                                    enableVerticalCollapse = true,
                                    canSkipNext = canSkipNext,
                                    canSkipPrevious = canSkipPrevious,
                                    onHorizontalOffset = { offsetPx, dragging, armed ->
                                        artworkDragOffsetX = offsetPx
                                        artworkIsDragging = dragging
                                        artworkArmed = armed
                                    },
                                    onSkipNext = onSkipNext,
                                    onSkipPrevious = handleSwipePrevious,
                                    onVerticalDragDelta = onVerticalDragDelta,
                                    onVerticalDragEnd = onVerticalDragEnd
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            val artSizeDp = ResponsiveLayoutMath.computeArtworkSizeDp(
                                availableWidthDp = maxWidth.value,
                                availableHeightDp = maxHeight.value,
                                isCompactHeight = metrics.isCompactHeight
                            ).dp
                            val artCornerDp = if (metrics.isCompactWidth || metrics.isCompactHeight) 20.dp else 24.dp

                            androidx.compose.animation.AnimatedVisibility(
                                visible = displayedArtworkOffsetX > touchSlopPx && canSkipPrevious,
                                enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.85f),
                                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.85f),
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (artworkArmed) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SkipPrevious,
                                        contentDescription = strings.swipePreviousHint,
                                        tint = if (artworkArmed) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier
                                            .padding(10.dp)
                                            .size(22.dp)
                                    )
                                }
                            }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = displayedArtworkOffsetX < -touchSlopPx && canSkipNext,
                                enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.85f),
                                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.85f),
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (artworkArmed) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SkipNext,
                                        contentDescription = strings.swipeNextHint,
                                        tint = if (artworkArmed) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier
                                            .padding(10.dp)
                                            .size(22.dp)
                                    )
                                }
                            }

                            val isCastVideoPreview = state.playbackMode == PlaybackMode.VIDEO && castConnectedDeviceName != null
                            val artworkFrameModifier = if (isCastVideoPreview) {
                                val maxW = (maxWidth - 24.dp).coerceAtLeast(180.dp)
                                val maxH = (maxHeight - 8.dp).coerceAtLeast(110.dp)
                                val targetW = minOf(maxW, maxH * (16f / 9f), 520.dp)
                                Modifier
                                    .width(targetW)
                                    .aspectRatio(16f / 9f)
                            } else {
                                Modifier.size(artSizeDp)
                            }
                            val frameCornerDp = if (isCastVideoPreview) 16.dp else artCornerDp

                            Box(
                                modifier = artworkFrameModifier
                                    .graphicsLayer {
                                        translationX = displayedArtworkOffsetX
                                        rotationZ = (displayedArtworkOffsetX / 45f).coerceIn(-4f, 4f)
                                    }
                                    .clip(RoundedCornerShape(frameCornerDp))
                                    .background(if (isCastVideoPreview) Color.Black else MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedContent(
                                    targetState = state,
                                    contentKey = { it.currentItem?.id ?: "" },
                                    transitionSpec = {
                                        trackDirectionalTransition(targetState.trackTransitionDirection)
                                    },
                                    label = "fullPlayerArtworkSlide"
                                ) { animatedState ->
                                    val animatedItem = animatedState.currentItem ?: item
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AsyncImage(
                                            model = animatedState.displayThumbnailUrl.ifBlank { animatedItem.thumbnailUrl },
                                            contentDescription = animatedItem.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (animatedState.isLoadingStream || animatedState.isBuffering) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = 0.45f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                CircularProgressIndicator(color = Color.White)
                                            }
                                        }
                                    }
                                }
                                if (isCastVideoPreview) {
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = state.resumePromptPositionMs != null,
                                        enter = fadeIn(tween(150)),
                                        exit = fadeOut(tween(150)),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(start = 10.dp, bottom = 10.dp)
                                    ) {
                                        state.resumePromptPositionMs?.let { resumePos ->
                                            VideoResumePromptPill(
                                                positionMs = resumePos,
                                                onResume = onAcceptResumePrompt,
                                                onDismiss = onDismissResumePrompt
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Info, SponsorBlock banner, Seekbar, Transport & Action chips
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(sectionGap)
                ) {
                    if (state.errorMessage != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = sectionPadModifier
                        ) {
                            Text(
                                text = state.errorMessage,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp),
                                maxLines = 3
                            )
                        }
                    }

                    state.activeSponsorPrompt?.let { prompt ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = sectionPadModifier
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                TextButton(onClick = onConfirmSponsorSkip) {
                                    Text(
                                        strings.sponsorBlockSkipNowBtn(strings.sponsorCategoryLabel(prompt.category)),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                TextButton(onClick = onDismissSponsorPrompt) {
                                    Text(strings.sponsorBlockDismissPromptBtn, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    state.lastSkippedSponsor?.let { skipped ->
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = sectionPadModifier
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = strings.playerSponsorSkippedMsg(
                                        strings.sponsorCategoryLabel(skipped.category)
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onUndoSponsorSkip) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.Undo,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.playerUndoSkipBtn, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    Column(modifier = sectionPadModifier) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .playerSheetDragGestures(
                                    touchSlopPx = touchSlopPx,
                                    minSkipThresholdPx = minSkipThresholdPx,
                                    enableHorizontal = true,
                                    enableVerticalCollapse = true,
                                    canSkipNext = canSkipNext,
                                    canSkipPrevious = canSkipPrevious,
                                    onHorizontalOffset = { offsetPx, dragging, armed ->
                                        titleRawDragOffsetX = offsetPx
                                        titleDragOffsetX = offsetPx * 0.45f
                                        titleIsDragging = dragging
                                        titleArmed = armed
                                    },
                                    onSkipNext = onSkipNext,
                                    onSkipPrevious = handleSwipePrevious,
                                    onVerticalDragDelta = onVerticalDragDelta,
                                    onVerticalDragEnd = onVerticalDragEnd
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AnimatedContent(
                                targetState = state,
                                contentKey = { it.currentItem?.id ?: "" },
                                transitionSpec = {
                                    trackDirectionalTransition(targetState.trackTransitionDirection)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .graphicsLayer {
                                        translationX = displayedTitleOffsetX
                                    },
                                label = "fullPlayerInfoSlide"
                            ) { animatedState ->
                                val animatedItem = animatedState.currentItem ?: item
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = animatedItem.title,
                                        style = if (metrics.isCompactHeight) {
                                            MaterialTheme.typography.titleMedium
                                        } else {
                                            MaterialTheme.typography.titleLarge
                                        },
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = listOfNotNull(
                                        animatedItem.author.takeIf { it.isNotBlank() },
                                        animatedItem.album?.takeIf { it.isNotBlank() }
                                    ).joinToString(" • ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (!item.isPlaylist) {
                                val rateBtnModifier = if (metrics.isCompactWidth) Modifier.size(38.dp) else Modifier
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onRateVideo(LikeRating.LIKE) },
                                        enabled = !state.isUpdatingLike,
                                        modifier = rateBtnModifier
                                    ) {
                                        val isLiked = state.likeRating == LikeRating.LIKE
                                        Icon(
                                            imageVector = if (isLiked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                                            contentDescription = strings.likeBtn,
                                            tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRateVideo(LikeRating.DISLIKE) },
                                        enabled = !state.isUpdatingLike,
                                        modifier = rateBtnModifier
                                    ) {
                                        val isDisliked = state.likeRating == LikeRating.DISLIKE
                                        Icon(
                                            imageVector = if (isDisliked) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownOffAlt,
                                            contentDescription = strings.dislikeBtn,
                                            tint = if (isDisliked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        if (state.isResolvingCounterpart) {
                            Spacer(Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = strings.playerSearchingCounterpart,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (state.isOffline && !state.canSwitchOfflineDual) {
                            Text(
                                text = strings.playerNoDualOfflineHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Seekbar with SponsorBlock visual markers + Swipe Preview Card directly above Next/Prev
                    val durMs = state.durationMs.coerceAtLeast(1L)
                    var isDragging by remember { mutableStateOf(false) }
                    var dragFraction by remember { mutableFloatStateOf(0f) }
                    val currentFraction = if (isDragging) {
                        dragFraction
                    } else {
                        (state.positionMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                    }

                    Box(modifier = sectionPadModifier) {
                        Column {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Slider(
                                    value = currentFraction,
                                    onValueChange = {
                                        isDragging = true
                                        dragFraction = it
                                    },
                                    onValueChangeFinished = {
                                        isDragging = false
                                        onSeekTo((dragFraction * durMs).toLong())
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (state.sponsorSegments.isNotEmpty() && state.durationMs > 0L) {
                                    val totalSec = state.durationMs / 1000.0
                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .align(Alignment.Center)
                                            .padding(horizontal = 10.dp)
                                    ) {
                                        state.sponsorSegments.filter { it.enabled }.forEach { seg ->
                                            val startFrac = (seg.startSec / totalSec).toFloat().coerceIn(0f, 1f)
                                            val endFrac = (seg.endSec / totalSec).toFloat().coerceIn(startFrac, 1f)
                                            val x = startFrac * size.width
                                            val w = ((endFrac - startFrac) * size.width).coerceAtLeast(3f)
                                            drawRect(
                                                color = sponsorColor(seg.category),
                                                topLeft = Offset(x, 0f),
                                                size = Size(w, size.height)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val displayPos = if (isDragging) (dragFraction * durMs).toLong() else state.positionMs
                                Text(
                                    text = UrlParser.formatDuration(displayPos / 1000L),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = UrlParser.formatDuration(state.durationMs / 1000L),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        val displayItem = activePreviewItem ?: lastShownPreviewItem
                        val displayDir = if (activePreviewDirection != 0) activePreviewDirection else lastShownPreviewDir
                        androidx.compose.animation.AnimatedVisibility(
                            visible = activePreviewDirection != 0 && activePreviewItem != null,
                            enter = fadeIn(tween(120)) + slideInVertically(tween(140)) { it / 3 },
                            exit = fadeOut(tween(120)) + slideOutVertically(tween(120)) { it / 3 },
                            modifier = Modifier
                                .align(if (displayDir < 0) Alignment.BottomStart else Alignment.BottomEnd)
                                .padding(bottom = 2.dp)
                        ) {
                            if (displayItem != null && displayDir != 0) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    tonalElevation = 8.dp,
                                    shadowElevation = 8.dp,
                                    color = if (activePreviewArmed) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (activePreviewArmed) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                        }
                                    ),
                                    modifier = Modifier.widthIn(
                                        min = 160.dp,
                                        max = minOf((metrics.widthDp * 0.74f).dp, 310.dp)
                                    )
                                ) {
                                    val isPrevPreview = displayDir < 0
                                    val eyebrowColor = if (activePreviewArmed) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    val titleColor = if (activePreviewArmed) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (isPrevPreview) {
                                            PreviewThumbBox(displayItem)
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f, fill = false),
                                            horizontalAlignment = if (isPrevPreview) Alignment.Start else Alignment.End
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                if (isPrevPreview) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.SkipPrevious,
                                                        contentDescription = null,
                                                        tint = eyebrowColor,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                                Text(
                                                    text = if (isPrevPreview) strings.swipePreviousHint else strings.swipeNextHint,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = eyebrowColor,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                                if (!isPrevPreview) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.SkipNext,
                                                        contentDescription = null,
                                                        tint = eyebrowColor,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = displayItem.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = titleColor,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (displayItem.author.isNotBlank()) {
                                                Text(
                                                    text = displayItem.author,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (!isPrevPreview) {
                                            PreviewThumbBox(displayItem)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Transport Controls
                    val skipBtnSize = if (metrics.isCompactHeight) 44.dp else 48.dp
                    val skipIconSize = if (metrics.isCompactHeight) 30.dp else 34.dp
                    val playBtnSize = if (metrics.isCompactHeight) 56.dp else 64.dp
                    val playIconSize = if (metrics.isCompactHeight) 32.dp else 36.dp
                    Row(
                        modifier = sectionPadModifier,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onToggleShuffle) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = null,
                                tint = if (state.shuffleEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        IconButton(onClick = onSkipPrevious, modifier = Modifier.size(skipBtnSize)) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = null,
                                modifier = Modifier.size(skipIconSize)
                            )
                        }
                        FilledIconButton(
                            onClick = onTogglePlayPause,
                            modifier = Modifier.size(playBtnSize),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(playIconSize)
                            )
                        }
                        IconButton(onClick = onSkipNext, modifier = Modifier.size(skipBtnSize)) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = null,
                                modifier = Modifier.size(skipIconSize)
                            )
                        }
                        IconButton(onClick = onCycleRepeat) {
                            Icon(
                                imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) {
                                    Icons.Rounded.RepeatOne
                                } else {
                                    Icons.Rounded.Repeat
                                },
                                contentDescription = null,
                                tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }

                    // Action Chips Row (full-bleed edge-to-edge scroll so chips never clip inside screen margins)
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = sidePad, vertical = 2.dp)
                    ) {
                        item {
                            AssistChip(
                                onClick = { showLyrics = !showLyrics },
                                label = { Text(strings.playerLyricsBtn, maxLines = 1, softWrap = false) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Lyrics,
                                        null,
                                        Modifier.size(16.dp),
                                        tint = if (showLyrics) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            )
                        }
                        if (!item.isPlaylist) {
                            item {
                                val isVideoMode = state.playbackMode == PlaybackMode.VIDEO
                                val hasManualActive = if (isVideoMode) {
                                    state.hasManualVideoCounterpart
                                } else {
                                    state.hasManualAudioCounterpart
                                }
                                AssistChip(
                                    onClick = { showCounterpartSheet = true },
                                    label = {
                                        Text(
                                            text = if (isVideoMode) strings.playerChangeVideoBtn else strings.playerChangeAudioBtn,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.SwapHoriz,
                                            null,
                                            Modifier.size(16.dp),
                                            tint = if (hasManualActive) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                )
                            }
                        }
                        if (state.playbackMode == PlaybackMode.VIDEO) {
                            item {
                                val subLabel = state.selectedSubtitleLang?.uppercase() ?: strings.playerSubtitlesBtn
                                AssistChip(
                                    onClick = { showSubtitlesSheet = true },
                                    label = { Text(subLabel, maxLines = 1, softWrap = false) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Subtitles,
                                            null,
                                            Modifier.size(16.dp),
                                            tint = if (state.selectedSubtitleLang != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                )
                            }
                        }
                        item {
                            AssistChip(
                                onClick = { onDownloadClick(item) },
                                label = { Text(strings.playerDownloadBtn, maxLines = 1, softWrap = false) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Download, null, Modifier.size(16.dp))
                                }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { onAddToPlaylistClick(item) },
                                label = { Text(strings.addToPlaylistTitle, maxLines = 1, softWrap = false) },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(16.dp))
                                }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { showShareSheet = true },
                                label = { Text(strings.playerShareBtn, maxLines = 1, softWrap = false) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Share, null, Modifier.size(16.dp))
                                }
                            )
                        }
                        if (state.playbackMode == PlaybackMode.VIDEO && !state.isOffline && state.availableVideoQualities.isNotEmpty()) {
                            item {
                                val qLabel = state.selectedVideoHeight?.let { "${it}p" } ?: strings.playerQualityBtn
                                AssistChip(
                                    onClick = { showQualitySheet = true },
                                    label = { Text(qLabel, maxLines = 1, softWrap = false) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.HighQuality, null, Modifier.size(16.dp))
                                    }
                                )
                            }
                        }
                        if (!state.isOffline && state.availableAudioTracks.size > 1) {
                            item {
                                AssistChip(
                                    onClick = { showAudioTrackSheet = true },
                                    label = { Text(state.selectedAudioLanguage ?: strings.playerAudioTrackBtn, maxLines = 1, softWrap = false) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Translate, null, Modifier.size(16.dp))
                                    }
                                )
                            }
                        }
                        item {
                            AssistChip(
                                onClick = { showSpeedSheet = true },
                                label = { Text("${state.playbackSpeed}x", maxLines = 1, softWrap = false) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Speed, null, Modifier.size(16.dp))
                                }
                            )
                        }
                    }

                    // Bottom bar in Portrait Full Player: Queue & Suggestions
                    Row(
                        modifier = sectionPadModifier,
                        horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompactWidth) 8.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { showQueueSheet = true },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(
                                horizontal = if (metrics.isCompactWidth) 8.dp else 12.dp,
                                vertical = 8.dp
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(if (metrics.isCompactWidth) 4.dp else 6.dp))
                            Text(
                                text = "${strings.playerQueueBtn} (${state.queue.size})",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                suggestionsSheetShowQuickActions = false
                                showSuggestionsSheet = true
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(
                                horizontal = if (metrics.isCompactWidth) 8.dp else 12.dp,
                                vertical = 8.dp
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(if (metrics.isCompactWidth) 4.dp else 6.dp))
                            Text(
                                text = strings.playerSuggestionsBtn,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        }
    }
    }

    if (showQualitySheet) {
        ModalBottomSheet(onDismissRequest = { showQualitySheet = false }) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(strings.playerSelectQualityTitle, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                state.availableVideoQualities.forEach { q ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showQualitySheet = false
                                onSelectVideoQuality(q.height)
                            }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(q.label, style = MaterialTheme.typography.bodyLarge)
                        if (state.selectedVideoHeight == q.height) {
                            Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showAudioTrackSheet) {
        ModalBottomSheet(onDismissRequest = { showAudioTrackSheet = false }) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(strings.playerSelectAudioTrackTitle, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                state.availableAudioTracks.forEach { tr ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showAudioTrackSheet = false
                                onSelectAudioTrack(tr.language)
                            }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(tr.label, style = MaterialTheme.typography.bodyLarge)
                        if (state.selectedAudioLanguage == tr.language) {
                            Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showSpeedSheet) {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(strings.playerSelectSpeedTitle, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                speeds.forEach { spd ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showSpeedSheet = false
                                onSetSpeed(spd)
                            }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${spd}x", style = MaterialTheme.typography.bodyLarge)
                        if (state.playbackSpeed == spd) {
                            Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showQueueSheet) {
        QueueBottomSheet(
            state = state,
            onDismiss = { showQueueSheet = false },
            onPlayQueueIndex = onPlayQueueIndex,
            onToggleQueueLock = onToggleQueueLock,
            onToggleAutoplay = onToggleAutoplay,
            onAddToPlaylist = onAddToPlaylistClick,
            onMoveQueueItem = onMoveQueueItem,
            onRemoveQueueItem = onRemoveQueueItem,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat
        )
    }

    if (showSuggestionsSheet) {
        SuggestionsBottomSheet(
            state = state,
            showCurrentQuickActions = suggestionsSheetShowQuickActions,
            onDismiss = { showSuggestionsSheet = false },
            onPlaySuggestion = onPlaySuggestion,
            onPlayQueueIndex = onPlayQueueIndex,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylistClick,
            onRateVideo = onRateVideo,
            onMoreActions = onMoreActions,
            onRefreshSuggestions = onRefreshSuggestions,
            onLoadMoreSuggestions = onLoadMoreSuggestions
        )
    }
    if (showSubtitlesSheet) {
        ModalBottomSheet(onDismissRequest = { showSubtitlesSheet = false }) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(strings.playerSubtitlesBtn, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showSubtitlesSheet = false
                            onSelectSubtitle(null)
                        }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.subtitlesOff, style = MaterialTheme.typography.bodyLarge)
                    if (state.selectedSubtitleLang == null) {
                        Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (state.availableSubtitles.isEmpty()) {
                    Text(
                        text = strings.subtitlesNoneAvailable,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    state.availableSubtitles.forEach { tr ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showSubtitlesSheet = false
                                    onSelectSubtitle(tr.languageCode)
                                }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val labelText = if (tr.isAutoGenerated) {
                                "${tr.label} ${strings.subtitlesAutoSuffix}"
                            } else {
                                tr.label
                            }
                            Text(labelText, style = MaterialTheme.typography.bodyLarge)
                            if (state.selectedSubtitleLang == tr.languageCode) {
                                Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showShareSheet) {
        val shareUrl = UrlParser.buildShareUrl(item, state.playbackMode)
        ModalBottomSheet(onDismissRequest = { showShareSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = strings.shareSheetTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.author.isNotBlank()) {
                        Text(
                            text = item.author,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showShareSheet = false
                            onCopyLink(shareUrl)
                        }
                ) {
                    Text(
                        text = shareUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showShareSheet = false
                            onCopyLink(shareUrl)
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = strings.copyLinkBtn,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showShareSheet = false
                            onShareExternal(item, shareUrl)
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = strings.shareOtherAppsBtn,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }

    if (showCounterpartSheet) {
        CounterpartPickerSheet(
            item = item,
            initialTargetMode = state.playbackMode,
            candidates = state.counterpartCandidates,
            isLoading = state.isLoadingCounterpartCandidates,
            hasManualAudio = state.hasManualAudioCounterpart,
            hasManualVideo = state.hasManualVideoCounterpart,
            onLoadCandidates = onLoadCounterpartCandidates,
            onSelectCandidate = onSelectManualCounterpart,
            onResetAuto = onResetManualCounterpart,
            onDismiss = { showCounterpartSheet = false }
        )
    }
}

private fun sponsorColor(cat: SponsorBlockCategory): Color = sponsorCategoryColor(cat)

@Composable
private fun PlaybackModePillToggle(
    playbackMode: PlaybackMode,
    audioLabel: String,
    videoLabel: String,
    compact: Boolean,
    showIcons: Boolean,
    onSelect: (PlaybackMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(if (compact) 2.dp else 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            listOf(
                Triple(PlaybackMode.AUDIO, audioLabel, Icons.Rounded.Audiotrack),
                Triple(PlaybackMode.VIDEO, videoLabel, Icons.Rounded.Videocam)
            ).forEach { (mode, label, icon) ->
                val selected = playbackMode == mode
                val bgColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    animationSpec = tween(durationMillis = 180),
                    label = "playerModeBg"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(durationMillis = 180),
                    label = "playerModeFg"
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(bgColor)
                        .clickable { onSelect(mode) }
                        .padding(
                            horizontal = if (compact || !showIcons) 9.dp else 12.dp,
                            vertical = if (compact) 5.dp else 6.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp)
                ) {
                    if (showIcons) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = fgColor,
                            modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                        )
                    }
                    Text(
                        text = label,
                        color = fgColor,
                        style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun trackDirectionalTransition(direction: Int): ContentTransform {
    val forward = direction >= 0
    val enter = slideInHorizontally(
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
    ) { width ->
        if (forward) (width * 0.35f).toInt() else -(width * 0.35f).toInt()
    } + fadeIn(animationSpec = tween(durationMillis = 220))
    val exit = slideOutHorizontally(
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
    ) { width ->
        if (forward) -(width * 0.35f).toInt() else (width * 0.35f).toInt()
    } + fadeOut(animationSpec = tween(durationMillis = 180))
    return enter togetherWith exit
}

/**
 * Shared gesture handler for FullPlayerSheet surfaces: supports release-only horizontal
 * swipe-to-skip with rubber-band resistance and vertical downward swipe-to-collapse.
 */
@Composable
private fun Modifier.playerSheetDragGestures(
    touchSlopPx: Float,
    minSkipThresholdPx: Float,
    enableHorizontal: Boolean,
    enableVerticalCollapse: Boolean,
    canSkipNext: Boolean,
    canSkipPrevious: Boolean,
    onHorizontalOffset: (Float, Boolean, Boolean) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onVerticalDragDelta: (Float) -> Unit,
    onVerticalDragEnd: (Float) -> Unit
): Modifier {
    val haptic = LocalHapticFeedback.current
    val latestCanNext by rememberUpdatedState(canSkipNext)
    val latestCanPrev by rememberUpdatedState(canSkipPrevious)
    val latestOnHOffset by rememberUpdatedState(onHorizontalOffset)
    val latestOnNext by rememberUpdatedState(onSkipNext)
    val latestOnPrev by rememberUpdatedState(onSkipPrevious)
    val latestOnVDelta by rememberUpdatedState(onVerticalDragDelta)
    val latestOnVEnd by rememberUpdatedState(onVerticalDragEnd)

    return this.pointerInput(enableHorizontal, enableVerticalCollapse) {
        if (!enableHorizontal && !enableVerticalCollapse) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
            if (down.isConsumed) return@awaitEachGesture

            val width = size.width.toFloat().coerceAtLeast(1f)
            val thresholdPx = PlayerGestureMath.computeHorizontalThresholdPx(
                containerWidthPx = width,
                thresholdFraction = PlayerGestureMath.DEFAULT_SKIP_THRESHOLD_FRACTION,
                minThresholdPx = minSkipThresholdPx
            )
            val maxDragPx = (width * 0.42f).coerceAtLeast(thresholdPx)
            val velocityTracker = VelocityTracker()
            velocityTracker.addPosition(down.uptimeMillis, down.position)

            var mode = 0 // 0 = undecided, 1 = horizontal, 2 = vertical
            var totalDx = 0f
            var totalDy = 0f
            var currentHOffset = 0f
            var wasArmed = false
            var verticalEnded = false
            var lastUpConsumed = false

            try {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Main)
                    val active = event.changes.filter { it.pressed }
                    if (active.isEmpty()) {
                        lastUpConsumed = event.changes.any { it.changedToUpIgnoreConsumed() && it.isConsumed }
                        break
                    }
                    val change = active.first()
                    if (mode == 0 && change.isConsumed) {
                        return@awaitEachGesture
                    }
                    val delta = change.position - change.previousPosition
                    totalDx += delta.x
                    totalDy += delta.y

                    if (mode == 0) {
                        if (enableHorizontal && abs(totalDx) > touchSlopPx && abs(totalDx) > abs(totalDy) * 1.15f) {
                            mode = 1
                        } else if (enableVerticalCollapse && totalDy > touchSlopPx && totalDy > abs(totalDx) * 1.2f) {
                            mode = 2
                        }
                    }

                    if (mode == 1) {
                        change.consume()
                        val rubber = PlayerGestureMath.applyHorizontalRubberBand(
                            rawOffsetX = totalDx,
                            canSkipNext = latestCanNext,
                            canSkipPrevious = latestCanPrev,
                            maxDragPx = maxDragPx
                        )
                        currentHOffset = rubber
                        val armedNow = PlayerGestureMath.evaluateHorizontalSkipRelease(
                            offsetX = rubber,
                            containerWidthPx = width,
                            canSkipNext = latestCanNext,
                            canSkipPrevious = latestCanPrev,
                            minThresholdPx = minSkipThresholdPx
                        ) != 0
                        if (armedNow && !wasArmed) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        wasArmed = armedNow
                        latestOnHOffset(rubber, true, armedNow)
                    } else if (mode == 2) {
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        if (delta.y != 0f) {
                            latestOnVDelta(delta.y)
                        }
                    }
                }

                if (mode == 1 && !lastUpConsumed) {
                    val action = PlayerGestureMath.evaluateHorizontalSkipRelease(
                        offsetX = currentHOffset,
                        containerWidthPx = width,
                        canSkipNext = latestCanNext,
                        canSkipPrevious = latestCanPrev,
                        minThresholdPx = minSkipThresholdPx
                    )
                    latestOnHOffset(0f, false, false)
                    if (action > 0) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnNext()
                    } else if (action < 0) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnPrev()
                    }
                } else if (mode == 2) {
                    val velY = velocityTracker.calculateVelocity().y
                    verticalEnded = true
                    latestOnVEnd(velY)
                }
            } finally {
                if (mode == 1) {
                    latestOnHOffset(0f, false, false)
                }
                if (mode == 2 && !verticalEnded) {
                    latestOnVEnd(0f)
                }
            }
        }
    }
}

@Composable
private fun PreviewThumbBox(item: MediaItem) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (item.thumbnailUrl.isNotBlank()) {
            AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private fun buildFallbackMeshPalette(
    primary: Color,
    secondary: Color,
    primaryContainer: Color,
    background: Color,
    isDark: Boolean
): CastPaletteColors {
    val c0 = if (isDark) lerp(background, primaryContainer, 0.75f) else lerp(primary, Color.White, 0.25f)
    val c1 = if (isDark) lerp(background, secondary, 0.45f) else lerp(secondary, Color.White, 0.25f)
    val c2 = if (isDark) lerp(background, primary, 0.42f) else lerp(primaryContainer, primary, 0.35f)
    val c3 = if (isDark) lerp(background, primaryContainer, 0.50f) else background
    fun colorToArgbLong(c: Color): Long = (c.toArgb().toLong() and 0xFFFFFFFFL) or 0xFF000000L
    return CastPaletteColors(
        accentArgb = colorToArgbLong(primary),
        bgStartArgb = colorToArgbLong(c0),
        bgMidArgb = colorToArgbLong(c2),
        bgEndArgb = colorToArgbLong(background),
        meshColorsArgb = listOf(c0, c1, c2, c3).map(::colorToArgbLong)
    )
}
