@file:OptIn(ExperimentalMaterial3Api::class)

package com.vmtube.app.ui.components

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material.icons.rounded.Translate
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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.player.PlayerUiState
import com.vmtube.app.ui.theme.SuccessGreen

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun FullPlayerSheet(
    state: PlayerUiState,
    exoPlayer: ExoPlayer,
    isExternalModalOpen: Boolean = false,
    onCollapse: () -> Unit,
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
    onDownloadClick: (MediaItem) -> Unit,
    onAddToPlaylistClick: (MediaItem) -> Unit,
    onPlaySuggestion: (MediaItem) -> Unit,
    onPlayNext: (MediaItem) -> Unit,
    onAddToQueue: (MediaItem) -> Unit,
    onMoreActions: (MediaItem) -> Unit,
    onRefreshSuggestions: () -> Unit,
    onToggleRomaji: () -> Unit,
    onSaveLyricsOffline: () -> Unit,
    onDeleteLyricsOffline: () -> Unit,
    onRetryLyrics: () -> Unit,
    onLoadLyricsCandidates: (String?) -> Unit,
    onSelectLyricsCandidate: (LyricsCandidate) -> Unit,
    onRateVideo: (LikeRating) -> Unit,
    onSelectSubtitle: (String?) -> Unit,
    onEnterPip: () -> Unit
) {
    val item = state.currentItem ?: return
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val activity = context as? Activity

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

    val anyOverlaySheetOpen = showQualitySheet ||
        showAudioTrackSheet ||
        showSpeedSheet ||
        showSubtitlesSheet ||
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
            modifier = Modifier.fillMaxSize()
        )
    } else {

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Bar with Collapse + Audio/Video Switch + Status badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onCollapse) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    SingleChoiceSegmentedButtonRow {
                        SegmentedButton(
                            selected = state.playbackMode == PlaybackMode.AUDIO,
                            onClick = { onSwitchMode(PlaybackMode.AUDIO) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            icon = {
                                Icon(
                                    Icons.Rounded.Audiotrack,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        ) {
                            Text(strings.playerAudioMode)
                        }
                        SegmentedButton(
                            selected = state.playbackMode == PlaybackMode.VIDEO,
                            onClick = { onSwitchMode(PlaybackMode.VIDEO) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            icon = {
                                Icon(
                                    Icons.Rounded.Videocam,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        ) {
                            Text(strings.playerVideoMode)
                        }
                    }

                    Surface(
                        color = if (state.isOffline) {
                            SuccessGreen.copy(alpha = 0.2f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = if (state.isOffline) strings.playerOfflineBadge else strings.playerOnlineBadge,
                            color = if (state.isOffline) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                // Center Stage: Synchronized Lyrics, Video Player OR Elevated Artwork
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    if (showLyrics) {
                        LyricsPanel(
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
                    } else if (state.playbackMode == PlaybackMode.VIDEO) {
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(270.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = state.displayThumbnailUrl.ifBlank { item.thumbnailUrl },
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (state.isLoadingStream || state.isBuffering) {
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
                }

                // Info, SponsorBlock banner, Seekbar, Transport & Action chips
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.errorMessage != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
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

                    state.lastSkippedSponsor?.let { skipped ->
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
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
                                    style = MaterialTheme.typography.labelMedium
                                )
                                TextButton(onClick = onUndoSponsorSkip) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.Undo,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.playerUndoSkipBtn)
                                }
                            }
                        }
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = listOfNotNull(
                                    item.author.takeIf { it.isNotBlank() },
                                    item.album?.takeIf { it.isNotBlank() }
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
                            if (!item.isPlaylist) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onRateVideo(LikeRating.LIKE) },
                                        enabled = !state.isUpdatingLike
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
                                        enabled = !state.isUpdatingLike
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

                    // Seekbar with SponsorBlock visual markers
                    val durMs = state.durationMs.coerceAtLeast(1L)
                    var isDragging by remember { mutableStateOf(false) }
                    var dragFraction by remember { mutableFloatStateOf(0f) }
                    val currentFraction = if (isDragging) {
                        dragFraction
                    } else {
                        (state.positionMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                    }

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

                    // Transport Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                        IconButton(onClick = onSkipPrevious, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = null,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        FilledIconButton(
                            onClick = onTogglePlayPause,
                            modifier = Modifier.size(64.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        IconButton(onClick = onSkipNext, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = null,
                                modifier = Modifier.size(34.dp)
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

                    // Action Chips Row
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        item {
                            AssistChip(
                                onClick = { showLyrics = !showLyrics },
                                label = { Text(strings.playerLyricsBtn) },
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
                        if (state.playbackMode == PlaybackMode.VIDEO) {
                            item {
                                val subLabel = state.selectedSubtitleLang?.uppercase() ?: strings.playerSubtitlesBtn
                                AssistChip(
                                    onClick = { showSubtitlesSheet = true },
                                    label = { Text(subLabel) },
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
                                label = { Text(strings.playerDownloadBtn) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Download, null, Modifier.size(16.dp))
                                }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { onAddToPlaylistClick(item) },
                                label = { Text(strings.addToPlaylistTitle) },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(16.dp))
                                }
                            )
                        }
                        if (state.playbackMode == PlaybackMode.VIDEO && !state.isOffline && state.availableVideoQualities.isNotEmpty()) {
                            item {
                                val qLabel = state.selectedVideoHeight?.let { "${it}p" } ?: strings.playerQualityBtn
                                AssistChip(
                                    onClick = { showQualitySheet = true },
                                    label = { Text(qLabel) },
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
                                    label = { Text(state.selectedAudioLanguage ?: strings.playerAudioTrackBtn) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Translate, null, Modifier.size(16.dp))
                                    }
                                )
                            }
                        }
                        item {
                            AssistChip(
                                onClick = { showSpeedSheet = true },
                                label = { Text("${state.playbackSpeed}x") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Speed, null, Modifier.size(16.dp))
                                }
                            )
                        }
                    }

                    // Bottom bar in Portrait Full Player: Queue & Suggestions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { showQueueSheet = true },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${strings.playerQueueBtn} (${state.queue.size})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                suggestionsSheetShowQuickActions = false
                                showSuggestionsSheet = true
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = strings.playerSuggestionsBtn,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
            onRefreshSuggestions = onRefreshSuggestions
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
}

private fun sponsorColor(cat: SponsorBlockCategory): Color = sponsorCategoryColor(cat)
