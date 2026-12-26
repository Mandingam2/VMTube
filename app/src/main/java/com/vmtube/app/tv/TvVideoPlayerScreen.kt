@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.vmtube.app.tv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.LikeRating
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.player.PlayerUiState
import com.vmtube.app.ui.theme.YouTubeRed
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvVideoPlayerScreen(
    state: PlayerUiState,
    activePlayer: ExoPlayer,
    watchProgressMap: Map<String, VideoWatchProgress>,
    hasOpenOverlay: Boolean = false,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleSubtitlesQuick: () -> Unit,
    onSwitchToAudio: () -> Unit,
    onOpenSettingsDrawer: () -> Unit,
    onOpenCounterpartDrawer: () -> Unit,
    onDownloadCurrent: () -> Unit,
    onAddCurrentToPlaylist: () -> Unit,
    onLikeCurrent: () -> Unit,
    onAcceptResumePrompt: () -> Unit,
    onDismissResumePrompt: () -> Unit,
    onConfirmSponsorSkip: () -> Unit,
    onDismissSponsorPrompt: () -> Unit,
    onUndoSponsorSkip: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onPlaySuggestion: (MediaItem) -> Unit,
    onLongPressItem: (MediaItem) -> Unit,
    onLoadMoreSuggestions: () -> Unit,
    onRetryPlayback: () -> Unit = {},
    onClose: () -> Unit
) {
    val item = state.currentItem ?: return
    val strings = LocalAppStrings.current

    var controlsVisible by remember { mutableStateOf(false) }
    var discoveryExpanded by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }

    val idleFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val discoveryCloseFocus = remember { FocusRequester() }
    val hasDiscovery = state.queue.size > 1 || state.suggestions.isNotEmpty()
    val activeThumb = state.displayThumbnailUrl.ifBlank { item.thumbnailUrl }

    LaunchedEffect(controlsVisible, state.currentItem?.id) {
        if (!controlsVisible) {
            discoveryExpanded = false
        }
    }

    LaunchedEffect(state.currentItem?.id) {
        discoveryExpanded = false
    }

    LaunchedEffect(controlsVisible, interactionNonce, state.isPlaying, hasOpenOverlay, discoveryExpanded) {
        if (controlsVisible && state.isPlaying && !hasOpenOverlay && !discoveryExpanded) {
            delay(5_500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(controlsVisible, hasOpenOverlay, discoveryExpanded) {
        if (hasOpenOverlay) return@LaunchedEffect
        if (controlsVisible) {
            delay(60L)
            runCatching {
                if (discoveryExpanded) discoveryCloseFocus.requestFocus()
                else playPauseFocusRequester.requestFocus()
            }
        } else {
            runCatching { idleFocusRequester.requestFocus() }
        }
    }

    BackHandler {
        when {
            discoveryExpanded -> discoveryExpanded = false
            controlsVisible -> controlsVisible = false
            else -> onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { ev ->
                if (hasOpenOverlay) return@onPreviewKeyEvent false
                val native = ev.nativeKeyEvent
                if (!controlsVisible && native.action == KeyEvent.ACTION_UP) {
                    when (native.keyCode) {
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_DPAD_UP,
                        KeyEvent.KEYCODE_DPAD_DOWN,
                        KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.KEYCODE_DPAD_RIGHT,
                        KeyEvent.KEYCODE_MENU -> {
                            controlsVisible = true
                            interactionNonce++
                            true
                        }
                        else -> false
                    }
                } else {
                    if (controlsVisible && native.action == KeyEvent.ACTION_DOWN) {
                        interactionNonce++
                    }
                    false
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true
                    isFocusable = false
                    isFocusableInTouchMode = false
                    player = activePlayer
                }
            },
            update = { pv ->
                if (pv.player !== activePlayer) {
                    pv.player = activePlayer
                }
            },
            onRelease = { pv ->
                pv.player = null
            },
            modifier = Modifier.fillMaxSize()
        )

        if (state.isBuffering || state.isLoadingStream) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (!controlsVisible) {
            Box(
                modifier = Modifier
                    .size(1.dp)
                    .focusRequester(idleFocusRequester)
                    .focusable()
            )
        }

        val subtitleText = state.currentSubtitleText?.trim().orEmpty()
        if (subtitleText.isNotEmpty() && !controlsVisible) {
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 64.dp, vertical = 34.dp)
            ) {
                Text(
                    text = subtitleText,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }
        }

        if (!controlsVisible && state.resumePromptPositionMs != null) {
            val resumeMs = state.resumePromptPositionMs
            TvFocusableButton(
                onClick = {
                    interactionNonce++
                    onAcceptResumePrompt()
                },
                containerColor = Color.Black.copy(alpha = 0.80f),
                contentColor = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 32.dp, bottom = 28.dp)
            ) {
                Text(
                    text = strings.resumeAtLabel(UrlParser.formatDuration(resumeMs / 1000L)),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (!controlsVisible && (state.activeSponsorPrompt != null || state.lastSkippedSponsor != null)) {
            TvSponsorBlockPromptRow(
                state = state,
                onConfirmSkip = {
                    interactionNonce++
                    onConfirmSponsorSkip()
                },
                onDismissPrompt = {
                    interactionNonce++
                    onDismissSponsorPrompt()
                },
                onUndoSkip = {
                    interactionNonce++
                    onUndoSponsorSkip()
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 32.dp, bottom = 28.dp)
            )
        }

        // Interactive YouTube TV-style HUD: strictly fixed/static until pressing DOWN below the bottom buttons
        AnimatedVisibility(
            visible = controlsVisible && !discoveryExpanded,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.58f),
                                Color.Black.copy(alpha = 0.08f),
                                Color.Black.copy(alpha = 0.25f),
                                Color.Black.copy(alpha = 0.88f)
                            )
                        )
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 48.dp, vertical = 20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TvFocusableButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.tvBackBtn)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.author.isNotBlank()) {
                                Text(
                                    text = item.author,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 1
                                )
                            }
                        }
                        TvFocusableIconButton(
                            icon = Icons.Rounded.Settings,
                            contentDescription = strings.tvSettingsGearBtn,
                            onClick = {
                                interactionNonce++
                                onOpenSettingsDrawer()
                            }
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (state.resumePromptPositionMs != null || state.activeSponsorPrompt != null || state.lastSkippedSponsor != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                state.resumePromptPositionMs?.let { rPos ->
                                    TvFocusableButton(
                                        onClick = {
                                            interactionNonce++
                                            onAcceptResumePrompt()
                                        }
                                    ) {
                                        Text(strings.resumeAtLabel(UrlParser.formatDuration(rPos / 1000L)))
                                    }
                                    TvFocusableButton(
                                        onClick = {
                                            interactionNonce++
                                            onDismissResumePrompt()
                                        }
                                    ) {
                                        Text(strings.sponsorBlockDismissPromptBtn)
                                    }
                                }
                                TvSponsorBlockPromptRow(
                                    state = state,
                                    onConfirmSkip = {
                                        interactionNonce++
                                        onConfirmSponsorSkip()
                                    },
                                    onDismissPrompt = {
                                        interactionNonce++
                                        onDismissSponsorPrompt()
                                    },
                                    onUndoSkip = {
                                        interactionNonce++
                                        onUndoSponsorSkip()
                                    }
                                )
                            }
                        }

                        // Seekbar with fixed-height Storyboard visual preview slot above the thumb
                        TvInteractiveSeekbar(
                            positionMs = state.positionMs,
                            durationMs = state.durationMs,
                            storyboardSpec = state.resolvedInfo?.storyboardSpec,
                            fallbackThumbnailUrl = activeThumb,
                            showThumbnailPreview = true,
                            accentColor = YouTubeRed,
                            onInteraction = { interactionNonce++ },
                            onSeekCommitted = {
                                interactionNonce++
                                onSeekTo(it)
                            }
                        )

                        // Primary playback controls anchored cleanly near the bottom
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TvFocusableIconButton(
                                icon = Icons.Rounded.Shuffle,
                                contentDescription = strings.tvShuffleBtn,
                                selected = state.shuffleEnabled,
                                onClick = {
                                    interactionNonce++
                                    onToggleShuffle()
                                }
                            )
                            TvFocusableIconButton(
                                icon = Icons.Rounded.SkipPrevious,
                                contentDescription = strings.tvPrevBtn,
                                onClick = {
                                    interactionNonce++
                                    onSkipPrevious()
                                }
                            )
                            TvFocusableIconButton(
                                icon = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) strings.tvPauseBtn else strings.tvPlayBtn,
                                prominent = true,
                                size = 64.dp,
                                iconSize = 34.dp,
                                onClick = {
                                    interactionNonce++
                                    onTogglePlayPause()
                                },
                                modifier = Modifier.focusRequester(playPauseFocusRequester)
                            )
                            TvFocusableIconButton(
                                icon = Icons.Rounded.SkipNext,
                                contentDescription = strings.tvNextBtn,
                                onClick = {
                                    interactionNonce++
                                    onSkipNext()
                                }
                            )
                            TvFocusableIconButton(
                                icon = if (state.repeatMode == Player.REPEAT_MODE_ONE) {
                                    Icons.Rounded.RepeatOne
                                } else {
                                    Icons.Rounded.Repeat
                                },
                                contentDescription = strings.tvRepeatBtn,
                                selected = state.repeatMode != Player.REPEAT_MODE_OFF,
                                onClick = {
                                    interactionNonce++
                                    onCycleRepeat()
                                }
                            )
                            TvFocusableIconButton(
                                icon = Icons.Rounded.Subtitles,
                                contentDescription = strings.tvSubtitlesToggleBtn,
                                selected = !state.selectedSubtitleLang.isNullOrBlank(),
                                onClick = {
                                    interactionNonce++
                                    onToggleSubtitlesQuick()
                                }
                            )
                            TvFocusableIconButton(
                                icon = Icons.Rounded.Audiotrack,
                                contentDescription = strings.tvSwitchToAudioBtn,
                                onClick = {
                                    interactionNonce++
                                    onSwitchToAudio()
                                }
                            )
                            TvFocusableIconButton(
                                icon = Icons.Rounded.Settings,
                                contentDescription = strings.tvSettingsGearBtn,
                                onClick = {
                                    interactionNonce++
                                    onOpenSettingsDrawer()
                                }
                            )
                        }

                        // Secondary quick actions: pressing DOWN opens the dedicated discovery panel
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.onPreviewKeyEvent { ev ->
                                    val native = ev.nativeKeyEvent
                                    if (native.keyCode == KeyEvent.KEYCODE_DPAD_DOWN &&
                                        native.action == KeyEvent.ACTION_DOWN &&
                                        hasDiscovery
                                    ) {
                                        discoveryExpanded = true
                                        interactionNonce++
                                        true
                                    } else {
                                        false
                                    }
                                }
                            ) {
                                TvFocusableButton(onClick = {
                                    interactionNonce++
                                    onOpenCounterpartDrawer()
                                }) {
                                    Icon(Icons.Rounded.Videocam, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.tvChangeVideoBtn)
                                }
                                TvFocusableButton(onClick = {
                                    interactionNonce++
                                    onDownloadCurrent()
                                }) {
                                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.playerDownloadBtn)
                                }
                                TvFocusableButton(onClick = {
                                    interactionNonce++
                                    onAddCurrentToPlaylist()
                                }) {
                                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.addToPlaylistTitle)
                                }
                                TvFocusableButton(onClick = {
                                    interactionNonce++
                                    onCycleSpeed()
                                }) {
                                    Icon(Icons.Rounded.Speed, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.tvSpeedBtn("${state.playbackSpeed}x"))
                                }
                                TvFocusableButton(
                                    selected = state.likeRating == LikeRating.LIKE,
                                    onClick = {
                                        interactionNonce++
                                        onLikeCurrent()
                                    }
                                ) {
                                    Icon(Icons.Rounded.ThumbUp, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.likeBtn)
                                }
                            }
                        }

                        if (hasDiscovery) {
                            Text(
                                text = "▼ ${strings.tvQueueAndUpNextSection} • ${strings.tvRecommendationsSection}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.58f),
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        }
                    }
                }
            }
        }

        // Dedicated full-screen discovery tray (only opened when pressing DOWN below the bottom buttons)
        AnimatedVisibility(
            visible = controlsVisible && discoveryExpanded,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.90f))
                    .padding(horizontal = 48.dp, vertical = 24.dp)
            ) {
                TvFocusableButton(
                    onClick = { discoveryExpanded = false },
                    modifier = Modifier
                        .focusRequester(discoveryCloseFocus)
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
                                ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                            ) {
                                discoveryExpanded = false
                                true
                            } else {
                                false
                            }
                        }
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.tvBackBtn)
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp)
                ) {
                    item {
                        TvPlaybackDiscoveryRows(
                            queue = state.queue,
                            queueIndex = state.queueIndex,
                            suggestions = state.suggestions,
                            isSquareCards = false,
                            watchProgressMap = watchProgressMap,
                            onPlayQueueIndex = { idx ->
                                interactionNonce++
                                onPlayQueueIndex(idx)
                            },
                            onPlaySuggestion = { target ->
                                interactionNonce++
                                onPlaySuggestion(target)
                            },
                            onLongPressItem = { target ->
                                interactionNonce++
                                onLongPressItem(target)
                            },
                            onLoadMoreSuggestions = onLoadMoreSuggestions
                        )
                    }
                }
            }
        }

        // Visible playback error card with Retry button
        val errMsg = state.errorMessage
        if (!errMsg.isNullOrBlank() && !state.isLoadingStream && !state.isBuffering && !discoveryExpanded) {
            Surface(
                color = Color.Black.copy(alpha = 0.86f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 48.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = errMsg,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    TvFocusableButton(
                        onClick = {
                            interactionNonce++
                            onRetryPlayback()
                        }
                    ) {
                        Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.retryBtn)
                    }
                }
            }
        }
    }
}
