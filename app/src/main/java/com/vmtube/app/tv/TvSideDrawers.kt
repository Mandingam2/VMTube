package com.vmtube.app.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.LocalPlaylist
import com.vmtube.app.core.model.LyricsCandidate
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.PlaylistDetails
import com.vmtube.app.core.util.DownloadDeletionPolicy
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.player.PlayerUiState
import com.vmtube.app.ui.RemotePlaylistsPickerState
import kotlinx.coroutines.delay

@Composable
fun TvRightDrawerContainer(
    visible: Boolean,
    title: String,
    subtitle: String? = null,
    initialFocusRequester: FocusRequester? = null,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    if (!visible) return

    val closeButtonFocus = remember { FocusRequester() }
    LaunchedEffect(visible) {
        delay(70L)
        val focused = initialFocusRequester?.let {
            runCatching { it.requestFocus(); true }.getOrDefault(false)
        } ?: false
        if (!focused) {
            runCatching { closeButtonFocus.requestFocus() }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .pointerInput(Unit) {
                        detectTapGestures { onDismiss() }
                    }
            )
            Surface(
                color = Color(0xFF15171F),
                contentColor = Color.White,
                shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                tonalElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(420.dp)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        TvFocusableIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = null,
                            onClick = onDismiss,
                            size = 40.dp,
                            iconSize = 20.dp,
                            modifier = Modifier.focusRequester(closeButtonFocus)
                        )
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                    Box(modifier = Modifier.weight(1f)) {
                        content()
                    }
                }
            }
        }
    }
}

@Composable
private fun TvDrawerMenuRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TvFocusableButton(
        onClick = onClick,
        selected = selected,
        containerColor = Color.White.copy(alpha = 0.08f),
        contentColor = Color.White,
        modifier = modifier.fillMaxWidth()
    ) {
        Icon(icon, null, Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
        }
    }
}

@Composable
fun TvMediaActionDrawer(
    item: MediaItem?,
    onDismiss: () -> Unit,
    onPlayNow: (MediaItem) -> Unit,
    onPlayNext: (MediaItem) -> Unit,
    onAddToQueue: (MediaItem) -> Unit,
    onLike: (MediaItem) -> Unit,
    onAddToPlaylist: (MediaItem) -> Unit,
    onDownload: (MediaItem) -> Unit,
    onChangeCounterpart: (MediaItem, PlaybackMode) -> Unit
) {
    val strings = LocalAppStrings.current
    val current = item
    val firstFocus = remember { FocusRequester() }
    TvRightDrawerContainer(
        visible = current != null,
        title = current?.title.orEmpty(),
        subtitle = current?.author,
        initialFocusRequester = firstFocus,
        onDismiss = onDismiss
    ) {
        if (current != null) {
            val isPlaylist = UrlParser.isPlaylistMediaItem(current)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    TvDrawerMenuRow(
                        icon = Icons.Rounded.PlayArrow,
                        label = strings.tvPlayNowBtn,
                        onClick = {
                            onDismiss()
                            onPlayNow(current)
                        },
                        modifier = Modifier.focusRequester(firstFocus)
                    )
                }
                item {
                    TvDrawerMenuRow(
                        icon = Icons.Rounded.PlaylistPlay,
                        label = strings.playNextBtn,
                        onClick = {
                            onDismiss()
                            onPlayNext(current)
                        }
                    )
                }
                item {
                    TvDrawerMenuRow(
                        icon = Icons.Rounded.QueueMusic,
                        label = strings.addToQueueBtn,
                        onClick = {
                            onDismiss()
                            onAddToQueue(current)
                        }
                    )
                }
                if (!isPlaylist) {
                    item {
                        TvDrawerMenuRow(
                            icon = Icons.Rounded.ThumbUp,
                            label = strings.likeBtn,
                            onClick = {
                                onDismiss()
                                onLike(current)
                            }
                        )
                    }
                }
                item {
                    TvDrawerMenuRow(
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        label = strings.addToPlaylistTitle,
                        onClick = {
                            onDismiss()
                            onAddToPlaylist(current)
                        }
                    )
                }
                item {
                    TvDrawerMenuRow(
                        icon = Icons.Rounded.Download,
                        label = strings.playerDownloadBtn,
                        onClick = {
                            onDismiss()
                            onDownload(current)
                        }
                    )
                }
                if (!isPlaylist) {
                    item {
                        TvDrawerMenuRow(
                            icon = Icons.Rounded.Videocam,
                            label = strings.tvChangeVideoBtn,
                            onClick = {
                                onDismiss()
                                onChangeCounterpart(current, PlaybackMode.VIDEO)
                            }
                        )
                    }
                    item {
                        TvDrawerMenuRow(
                            icon = Icons.Rounded.Audiotrack,
                            label = strings.tvChangeAudioBtn,
                            onClick = {
                                onDismiss()
                                onChangeCounterpart(current, PlaybackMode.AUDIO)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TvCounterpartPickerDrawer(
    visible: Boolean,
    targetMode: PlaybackMode,
    itemTitle: String,
    candidates: List<MediaItem>,
    isLoading: Boolean,
    hasOverride: Boolean,
    onSearch: (String?) -> Unit,
    onSelectCandidate: (MediaItem) -> Unit,
    onResetOverride: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var query by remember(visible, itemTitle, targetMode) { mutableStateOf("") }
    TvRightDrawerContainer(
        visible = visible,
        title = if (targetMode == PlaybackMode.VIDEO) strings.tvChangeVideoBtn else strings.tvChangeAudioBtn,
        subtitle = itemTitle,
        onDismiss = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(strings.counterpartSearchHint) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvFocusableButton(
                    onClick = { onSearch(query.trim().ifBlank { null }) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.searchBtn, maxLines = 1)
                }
                if (hasOverride) {
                    TvFocusableButton(onClick = {
                        onResetOverride()
                        onDismiss()
                    }) {
                        Text(strings.counterpartResetAutoBtn, maxLines = 1)
                    }
                }
            }
            if (isLoading) {
                Box(modifier = Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(candidates, key = { "${it.contentMode.name}_${it.id}" }) { cand ->
                        TvFocusableCard(
                            onClick = {
                                onSelectCandidate(cand)
                                onDismiss()
                            },
                            containerColor = Color.White.copy(alpha = 0.08f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AsyncImage(
                                    model = cand.thumbnailUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 80.dp, height = 50.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cand.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            cand.author.takeIf { it.isNotBlank() },
                                            cand.durationText.takeIf { it.isNotBlank() }
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.7f),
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
    }
}

@Composable
fun TvLyricsProviderDrawer(
    visible: Boolean,
    candidates: List<LyricsCandidate>,
    isLoading: Boolean,
    showRomaji: Boolean,
    activeSource: String?,
    onToggleRomaji: () -> Unit,
    onSearchCandidates: (String?) -> Unit,
    onSelectCandidate: (LyricsCandidate) -> Unit,
    onRetryLyrics: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var query by remember(visible) { mutableStateOf("") }
    TvRightDrawerContainer(
        visible = visible,
        title = strings.tvLyricsProviderBtn,
        subtitle = activeSource,
        onDismiss = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(strings.lyricsSearchHint) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvFocusableButton(
                    onClick = { onSearchCandidates(query.trim().ifBlank { null }) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.searchBtn, maxLines = 1)
                }
                TvFocusableButton(onClick = onRetryLyrics) {
                    Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                }
            }
            TvDrawerMenuRow(
                icon = Icons.Rounded.Lyrics,
                label = strings.lyricsRomajiToggle,
                selected = showRomaji,
                onClick = onToggleRomaji
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            if (isLoading) {
                Box(modifier = Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (candidates.isEmpty()) {
                Text(
                    text = strings.lyricsUnavailable,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f)
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(candidates, key = { it.id }) { cand ->
                        val title = cand.matchedTitle.ifBlank { cand.provider }
                        val dur = cand.durationSec?.let { UrlParser.formatDuration(it) }.orEmpty()
                        TvDrawerMenuRow(
                            icon = Icons.Rounded.Lyrics,
                            label = "$title (${cand.provider})",
                            subtitle = listOfNotNull(
                                cand.matchedArtist.takeIf { it.isNotBlank() },
                                dur.takeIf { it.isNotBlank() }
                            ).joinToString(" • "),
                            onClick = {
                                onSelectCandidate(cand)
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvPlayerSettingsDrawer(
    visible: Boolean,
    playerState: PlayerUiState,
    showLyrics: Boolean,
    onSelectVideoQuality: (Int) -> Unit,
    onSelectAudioTrack: (String) -> Unit,
    onSelectSubtitle: (String?) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onToggleLyrics: () -> Unit,
    onOpenLyricsProviders: () -> Unit,
    onOpenCounterpartPicker: () -> Unit,
    onSwitchMode: (PlaybackMode) -> Unit,
    onDownload: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    val firstOptionFocus = remember { FocusRequester() }
    val hasVideoQualities = playerState.playbackMode == PlaybackMode.VIDEO && playerState.availableVideoQualities.isNotEmpty()
    val hasAudioTracks = playerState.availableAudioTracks.isNotEmpty()
    val hasSubtitlesSection = playerState.playbackMode == PlaybackMode.VIDEO

    TvRightDrawerContainer(
        visible = visible,
        title = strings.tvSettingsGearBtn,
        subtitle = playerState.currentItem?.title,
        initialFocusRequester = firstOptionFocus,
        onDismiss = onDismiss
    ) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (hasVideoQualities) {
                item {
                    Text(strings.resolutionLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        playerState.availableVideoQualities.forEachIndexed { idx, q ->
                            TvFocusableButton(
                                selected = playerState.selectedVideoHeight == q.height,
                                onClick = { onSelectVideoQuality(q.height) },
                                modifier = if (idx == 0) Modifier.focusRequester(firstOptionFocus) else Modifier
                            ) {
                                Text(q.label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
            if (hasAudioTracks) {
                item {
                    Text(strings.playerAudioTrackBtn, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        playerState.availableAudioTracks.forEachIndexed { idx, tr ->
                            TvFocusableButton(
                                selected = playerState.selectedAudioLanguage == tr.language,
                                onClick = { onSelectAudioTrack(tr.language) },
                                modifier = if (!hasVideoQualities && idx == 0) Modifier.focusRequester(firstOptionFocus) else Modifier
                            ) {
                                Text(tr.label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
            if (hasSubtitlesSection) {
                item {
                    Text(strings.tvSubtitlesToggleBtn, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvFocusableButton(
                            selected = playerState.selectedSubtitleLang == null,
                            onClick = { onSelectSubtitle(null) },
                            modifier = if (!hasVideoQualities && !hasAudioTracks) Modifier.focusRequester(firstOptionFocus) else Modifier
                        ) {
                            Text(strings.tvSubtitlesOffLabel, style = MaterialTheme.typography.labelMedium)
                        }
                        playerState.availableSubtitles.take(8).forEach { sub ->
                            TvFocusableButton(
                                selected = playerState.selectedSubtitleLang == sub.languageCode,
                                onClick = { onSelectSubtitle(sub.languageCode) }
                            ) {
                                Text(sub.label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
            item {
                Text(strings.playerSpeedBtn, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    speeds.forEachIndexed { idx, spd ->
                        val active = kotlin.math.abs(playerState.playbackSpeed - spd) < 0.05f
                        TvFocusableButton(
                            selected = active,
                            onClick = { onSetSpeed(spd) },
                            modifier = if (!hasVideoQualities && !hasAudioTracks && !hasSubtitlesSection && idx == 0) {
                                Modifier.focusRequester(firstOptionFocus)
                            } else {
                                Modifier
                            }
                        ) {
                            Text("${spd}x", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            item { HorizontalDivider(color = Color.White.copy(alpha = 0.12f)) }
            item {
                TvDrawerMenuRow(
                    icon = Icons.Rounded.SwapHoriz,
                    label = if (playerState.playbackMode == PlaybackMode.AUDIO) {
                        strings.tvSwitchToVideoBtn
                    } else {
                        strings.tvSwitchToAudioBtn
                    },
                    onClick = {
                        val next = if (playerState.playbackMode == PlaybackMode.AUDIO) PlaybackMode.VIDEO else PlaybackMode.AUDIO
                        onSwitchMode(next)
                        onDismiss()
                    }
                )
            }
            item {
                TvDrawerMenuRow(
                    icon = if (playerState.playbackMode == PlaybackMode.AUDIO) Icons.Rounded.Audiotrack else Icons.Rounded.Videocam,
                    label = if (playerState.playbackMode == PlaybackMode.AUDIO) strings.tvChangeAudioBtn else strings.tvChangeVideoBtn,
                    onClick = {
                        onDismiss()
                        onOpenCounterpartPicker()
                    }
                )
            }
            if (playerState.playbackMode == PlaybackMode.AUDIO) {
                item {
                    TvDrawerMenuRow(
                        icon = Icons.Rounded.Lyrics,
                        label = strings.tvLyricsToggleBtn,
                        selected = showLyrics,
                        onClick = onToggleLyrics
                    )
                }
                item {
                    TvDrawerMenuRow(
                        icon = Icons.Rounded.Search,
                        label = strings.tvLyricsProviderBtn,
                        onClick = {
                            onDismiss()
                            onOpenLyricsProviders()
                        }
                    )
                }
            }
            item {
                TvDrawerMenuRow(
                    icon = Icons.Rounded.Download,
                    label = strings.playerDownloadBtn,
                    onClick = {
                        onDismiss()
                        onDownload()
                    }
                )
            }
            item {
                TvDrawerMenuRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    label = strings.addToPlaylistTitle,
                    onClick = {
                        onDismiss()
                        onAddToPlaylist()
                    }
                )
            }
        }
    }
}

@Composable
fun TvDownloadDrawer(
    item: MediaItem?,
    onStartDownload: (MediaItem, DownloadMode) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val current = item
    TvRightDrawerContainer(
        visible = current != null,
        title = strings.playerDownloadBtn,
        subtitle = current?.title,
        onDismiss = onDismiss
    ) {
        if (current != null) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TvDrawerMenuRow(
                    icon = Icons.Rounded.Videocam,
                    label = strings.downloadModeVideo,
                    onClick = {
                        onStartDownload(current, DownloadMode.VIDEO)
                        onDismiss()
                    }
                )
                TvDrawerMenuRow(
                    icon = Icons.Rounded.Audiotrack,
                    label = strings.downloadModeAudio,
                    onClick = {
                        onStartDownload(current, DownloadMode.AUDIO)
                        onDismiss()
                    }
                )
                TvDrawerMenuRow(
                    icon = Icons.Rounded.Download,
                    label = strings.downloadModeBoth,
                    onClick = {
                        onStartDownload(current, DownloadMode.BOTH)
                        onDismiss()
                    }
                )
            }
        }
    }
}

@Composable
fun TvPlaylistPickerDrawer(
    targetItem: MediaItem?,
    localPlaylists: List<LocalPlaylist>,
    remoteState: RemotePlaylistsPickerState,
    isGoogleSignedIn: Boolean,
    contentMode: ContentMode,
    onAddToLocal: (LocalPlaylist, MediaItem) -> Unit,
    onCreateLocalAndAdd: (String, MediaItem) -> Unit,
    onAddToRemote: (PlaylistDetails, ContentMode, MediaItem) -> Unit,
    onRefreshRemote: (ContentMode) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val item = targetItem
    var newPlaylistName by remember(targetItem?.id) { mutableStateOf("") }
    LaunchedEffect(targetItem?.id, isGoogleSignedIn, contentMode) {
        if (targetItem != null && isGoogleSignedIn) {
            onRefreshRemote(contentMode)
        }
    }
    TvRightDrawerContainer(
        visible = item != null,
        title = strings.addToPlaylistTitle,
        subtitle = item?.title,
        onDismiss = onDismiss
    ) {
        if (item != null) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        placeholder = { Text(strings.playlistNameHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    TvFocusableButton(
                        onClick = {
                            val clean = newPlaylistName.trim()
                            if (clean.isNotEmpty()) {
                                onCreateLocalAndAdd(clean, item)
                                onDismiss()
                            }
                        },
                        enabled = newPlaylistName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.createBtn)
                    }
                }
                item {
                    Text(strings.playlistsLocalHeader, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                items(localPlaylists, key = { it.id }) { pl ->
                    TvDrawerMenuRow(
                        icon = Icons.Rounded.QueueMusic,
                        label = pl.title,
                        subtitle = strings.trackCountFormat(pl.itemCount),
                        onClick = {
                            onAddToLocal(pl, item)
                            onDismiss()
                        }
                    )
                }
                if (isGoogleSignedIn) {
                    val remoteList = if (contentMode == ContentMode.YOUTUBE_MUSIC) {
                        remoteState.ytMusicPlaylists
                    } else {
                        remoteState.youtubePlaylists
                    }
                    if (remoteList.isNotEmpty()) {
                        item {
                            Text(strings.playlistsGoogleHeader, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    items(remoteList, key = { it.id }) { pl ->
                        TvDrawerMenuRow(
                            icon = Icons.Rounded.PlaylistPlay,
                            label = pl.title,
                            onClick = {
                                onAddToRemote(pl, contentMode, item)
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TvDeleteDownloadDrawer(
    media: DownloadedMedia?,
    onDelete: (DownloadedMedia, DownloadMode) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val current = media
    TvRightDrawerContainer(
        visible = current != null,
        title = strings.deleteChoiceTitle,
        subtitle = current?.title,
        onDismiss = onDismiss
    ) {
        if (current != null) {
            val modes = remember(current) { DownloadDeletionPolicy.availableDeletionModes(current) }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                modes.forEach { mode ->
                    val label = when (mode) {
                        DownloadMode.VIDEO -> strings.deleteVideoBtn
                        DownloadMode.AUDIO -> strings.deleteAudioBtn
                        DownloadMode.BOTH -> strings.deleteBothBtn
                    }
                    TvDrawerMenuRow(
                        icon = Icons.Rounded.Delete,
                        label = label,
                        onClick = {
                            onDelete(current, mode)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}
