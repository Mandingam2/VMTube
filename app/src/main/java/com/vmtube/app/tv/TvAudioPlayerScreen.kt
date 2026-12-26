@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.vmtube.app.tv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.LikeRating
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.player.PlayerUiState
import com.vmtube.cast.protocol.CastPaletteColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvAudioPlayerScreen(
    state: PlayerUiState,
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    meshPalette: CastPaletteColors?,
    animatedBackgroundEnabled: Boolean,
    watchProgressMap: Map<String, VideoWatchProgress>,
    hasOpenOverlay: Boolean = false,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleSpeed: () -> Unit,
    onSwitchToVideo: () -> Unit,
    onOpenSettingsDrawer: () -> Unit,
    onOpenLyricsProvidersDrawer: () -> Unit,
    onOpenCounterpartDrawer: () -> Unit,
    onDownloadCurrent: () -> Unit,
    onAddCurrentToPlaylist: () -> Unit,
    onLikeCurrent: () -> Unit,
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
    val fallbackPalette = remember {
        CastPaletteColors(
            accentArgb = 0xFFE53935L,
            bgStartArgb = 0xFF1A1118L,
            bgMidArgb = 0xFF141824L,
            bgEndArgb = 0xFF0E1015L,
            meshColorsArgb = listOf(0xFF421C2CL, 0xFF1F2740L, 0xFF33203CL, 0xFF141822L)
        )
    }

    LaunchedEffect(controlsVisible) {
        if (!controlsVisible) {
            discoveryExpanded = false
        }
    }

    LaunchedEffect(state.currentItem?.id) {
        discoveryExpanded = false
    }

    LaunchedEffect(controlsVisible, interactionNonce, state.isPlaying, hasOpenOverlay, discoveryExpanded) {
        if (controlsVisible && state.isPlaying && !hasOpenOverlay && !discoveryExpanded) {
            delay(6_000L)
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
        if (animatedBackgroundEnabled) {
            AppleMusicMeshBackgroundOrDark(
                palette = meshPalette ?: fallbackPalette,
                isPlaying = state.isPlaying
            )
        } else {
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0E1016)))
        }

        // Hidden idle focus catcher when controls overlay is hidden
        if (!controlsVisible) {
            Box(
                modifier = Modifier
                    .size(1.dp)
                    .focusRequester(idleFocusRequester)
                    .focusable()
            )
        }

        // Idle Apple Music Stage: center artwork/metadata OR left artwork + right lyrics
        val artworkSize by animateDpAsState(if (showLyrics) 236.dp else 296.dp, label = "art_sz")
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 56.dp, vertical = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (showLyrics) Arrangement.spacedBy(48.dp) else Arrangement.Center
        ) {
            Column(
                modifier = if (showLyrics) Modifier.weight(0.40f) else Modifier.fillMaxWidth(0.65f),
                horizontalAlignment = if (showLyrics) Alignment.Start else Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AsyncImage(
                    model = activeThumb,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(artworkSize)
                        .shadow(24.dp, RoundedCornerShape(24.dp))
                        .clip(RoundedCornerShape(24.dp))
                )
                Column(
                    horizontalAlignment = if (showLyrics) Alignment.Start else Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = if (showLyrics) TextAlign.Start else TextAlign.Center
                    )
                    Text(
                        text = listOfNotNull(
                            item.author.takeIf { it.isNotBlank() },
                            item.album?.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.80f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = if (showLyrics) TextAlign.Start else TextAlign.Center
                    )
                }
            }

            if (showLyrics) {
                TvSyncedLyricsStage(
                    lyrics = state.lyrics,
                    isLoading = state.isLoadingLyrics,
                    positionMs = state.positionMs,
                    showRomaji = state.showRomaji,
                    modifier = Modifier
                        .weight(0.60f)
                        .fillMaxHeight(0.86f)
                )
            }
        }

        // Subtle idle SponsorBlock prompt if prompt active while HUD closed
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
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp)
            )
        }

        // Interactive HUD: strictly fixed/static until pressing DOWN below the bottom buttons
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
                                Color.Black.copy(alpha = 0.60f),
                                Color.Black.copy(alpha = 0.25f),
                                Color.Black.copy(alpha = 0.55f),
                                Color.Black.copy(alpha = 0.88f)
                            )
                        )
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 56.dp, vertical = 24.dp)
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
                        Text(
                            text = "${item.title} — ${item.author}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 24.dp),
                            textAlign = TextAlign.Center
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

                    Spacer(modifier = Modifier.weight(1f))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (state.activeSponsorPrompt != null || state.lastSkippedSponsor != null) {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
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

                        TvInteractiveSeekbar(
                            positionMs = state.positionMs,
                            durationMs = state.durationMs,
                            storyboardSpec = state.resolvedInfo?.storyboardSpec,
                            fallbackThumbnailUrl = activeThumb,
                            showThumbnailPreview = false,
                            accentColor = Color(meshPalette?.accentArgb?.toInt() ?: 0xFFE53935.toInt()),
                            onInteraction = { interactionNonce++ },
                            onSeekCommitted = {
                                interactionNonce++
                                onSeekTo(it)
                            }
                        )

                        // Primary centered playback controls right under seekbar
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
                                size = 68.dp,
                                iconSize = 36.dp,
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
                                icon = Icons.Rounded.Videocam,
                                contentDescription = strings.tvSwitchToVideoBtn,
                                onClick = {
                                    interactionNonce++
                                    onSwitchToVideo()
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

                        // Secondary centered quick-actions: pressing DOWN opens dedicated discovery tray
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
                                TvFocusableButton(
                                    selected = showLyrics,
                                    onClick = {
                                        interactionNonce++
                                        onToggleLyrics()
                                    }
                                ) {
                                    Icon(Icons.Rounded.Lyrics, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.tvLyricsToggleBtn)
                                }
                                TvFocusableButton(onClick = {
                                    interactionNonce++
                                    onOpenLyricsProvidersDrawer()
                                }) {
                                    Icon(Icons.Rounded.Search, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.tvLyricsProviderBtn)
                                }
                                TvFocusableButton(onClick = {
                                    interactionNonce++
                                    onOpenCounterpartDrawer()
                                }) {
                                    Icon(Icons.Rounded.Audiotrack, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.tvChangeAudioBtn)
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
                    .padding(horizontal = 56.dp, vertical = 24.dp)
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
                            isSquareCards = true,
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

@Composable
private fun AppleMusicMeshBackgroundOrDark(
    palette: CastPaletteColors,
    isPlaying: Boolean
) {
    com.vmtube.app.ui.components.AppleMusicMeshBackground(
        palette = palette,
        isPlaying = isPlaying,
        isDarkMode = true,
        baseBackground = Color(0xFF0E1016),
        modifier = Modifier.fillMaxSize()
    )
}
