@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.vmtube.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.core.util.WatchProgressPolicy
import com.vmtube.app.ui.theme.SuccessGreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

val LocalWatchProgressMap = staticCompositionLocalOf<Map<String, VideoWatchProgress>> { emptyMap() }

@Composable
fun VideoWatchProgressBar(
    item: MediaItem,
    modifier: Modifier = Modifier,
    barHeight: Dp = 3.dp
) {
    val progressMap = LocalWatchProgressMap.current
    val local = progressMap[item.id]
        ?: item.counterpartVideoId?.let { progressMap[it] }
    val fraction = WatchProgressPolicy.resolveProgressBarFraction(
        local = local,
        remoteWatchedPercentHint = item.watchedPercentHint,
        isPlaylist = UrlParser.isPlaylistMediaItem(item)
    ) ?: return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .background(Color.Black.copy(alpha = 0.35f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White.copy(alpha = 0.28f))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(barHeight)
                .background(Color(0xFFFF0033))
        )
    }
}

/**
 * YouTube Music / Metrolist-style left-to-right quick swipe wrapper that triggers
 * [onSwipeToQueue] ONCE on pointer release ONLY when dragged past 25% of the row width,
 * and smoothly springs back without firing if released before 25% or cancelled.
 */
@Composable
fun SwipeToQueueContainer(
    onSwipeToQueue: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    if (!enabled) {
        Box(modifier = modifier) { content() }
        return
    }
    val strings = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestOnSwipe by rememberUpdatedState(onSwipeToQueue)

    val offsetX = remember { Animatable(0f) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    var crossedThreshold by remember { mutableStateOf(false) }

    val thresholdPx = (widthPx * 0.25f).coerceAtLeast(120f)
    val maxDragPx = (widthPx * 0.42f).coerceAtLeast(220f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { widthPx = it.width.toFloat() }
    ) {
        if (offsetX.value > 2f) {
            val ready = offsetX.value >= thresholdPx
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (ready) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                    )
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QueuePlayNext,
                        contentDescription = null,
                        tint = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = strings.swipeToQueueLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (ready) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            crossedThreshold = false
                        },
                        onDragEnd = {
                            val shouldTrigger = offsetX.value >= thresholdPx
                            crossedThreshold = false
                            if (shouldTrigger) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestOnSwipe()
                            }
                            scope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        },
                        onDragCancel = {
                            crossedThreshold = false
                            scope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            val cur = offsetX.value
                            if (cur <= 0f && dragAmount <= 0f) return@detectHorizontalDragGestures
                            change.consume()
                            val resistance = if (cur > thresholdPx && dragAmount > 0f) 0.45f else 1f
                            val next = (cur + dragAmount * resistance).coerceIn(0f, maxDragPx)
                            scope.launch { offsetX.snapTo(next) }
                            val nowCrossed = next >= thresholdPx
                            if (nowCrossed != crossedThreshold) {
                                crossedThreshold = nowCrossed
                                if (nowCrossed) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    )
                }
        ) {
            content()
        }
    }
}

@Composable
fun MediaVideoCard(
    item: MediaItem,
    downloaded: DownloadedMedia?,
    onPlay: (MediaItem, PlaybackMode?) -> Unit,
    onDownload: (MediaItem) -> Unit,
    onAddToPlaylist: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: ((MediaItem) -> Unit)? = null,
    onSwipeToQueue: ((MediaItem) -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }

    SwipeToQueueContainer(
        onSwipeToQueue = { onSwipeToQueue?.invoke(item) },
        enabled = onSwipeToQueue != null,
        modifier = modifier
    ) {
        val isPlaylist = UrlParser.isPlaylistMediaItem(item)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .combinedClickable(
                    onClick = { onPlay(item, null) },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (onLongPress != null) onLongPress(item) else menuExpanded = true
                    }
                ),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (isPlaylist) {
                    PlaylistOverlayBadge(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    )
                }
                if (downloaded != null) {
                    OfflineStatusBadge(
                        downloaded = downloaded,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    )
                }
                if (item.durationText.isNotBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 10.dp)
                    ) {
                        Text(
                            text = item.durationText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                VideoWatchProgressBar(
                    item = item,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    barHeight = 3.5.dp
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    val subParts = listOfNotNull(
                        item.author.takeIf { it.isNotBlank() },
                        item.viewsText.takeIf { it.isNotBlank() }
                    )
                    if (subParts.isNotEmpty()) {
                        Text(
                            text = subParts.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (!isPlaylist) {
                    IconButton(onClick = { onDownload(item) }) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = strings.inspectDownloadBtn,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = {
                            if (onLongPress != null) onLongPress(item) else menuExpanded = true
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (onLongPress == null) {
                        MediaItemDropdownMenu(
                            expanded = menuExpanded,
                            item = item,
                            onDismiss = { menuExpanded = false },
                            onPlay = onPlay,
                            onDownload = onDownload,
                            onAddToPlaylist = onAddToPlaylist
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
fun MediaMusicSquareCard(
    item: MediaItem,
    downloaded: DownloadedMedia?,
    onPlay: (MediaItem, PlaybackMode?) -> Unit,
    onDownload: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: ((MediaItem) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val isPlaylist = UrlParser.isPlaylistMediaItem(item)
    Column(
        modifier = modifier
            .width(152.dp)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = { onPlay(item, PlaybackMode.AUDIO) },
                onLongClick = {
                    if (onLongPress != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress(item)
                    }
                }
            )
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(144.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (isPlaylist) {
                PlaylistOverlayBadge(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                )
            }
            if (downloaded != null) {
                OfflineStatusBadge(
                    downloaded = downloaded,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                )
            }
            if (!isPlaylist) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clickable { onDownload(item) }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .padding(6.dp)
                            .size(16.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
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
}

@Composable
fun MediaCompactRow(
    item: MediaItem,
    downloaded: DownloadedMedia?,
    onPlay: (MediaItem, PlaybackMode?) -> Unit,
    onDownload: (MediaItem) -> Unit,
    onAddToPlaylist: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: ((MediaItem) -> Unit)? = null,
    onSwipeToQueue: ((MediaItem) -> Unit)? = null
) {
    val strings = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }

    SwipeToQueueContainer(
        onSwipeToQueue = { onSwipeToQueue?.invoke(item) },
        enabled = onSwipeToQueue != null,
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .combinedClickable(
                    onClick = { onPlay(item, null) },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (onLongPress != null) onLongPress(item) else menuExpanded = true
                    }
                ),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp)
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isPlaylist = UrlParser.isPlaylistMediaItem(item)
            val isSquareArt = isPlaylist || item.mediaKind == MediaKind.SONG ||
                ("googleusercontent.com" in item.thumbnailUrl.lowercase() || "ggpht.com" in item.thumbnailUrl.lowercase())

            Box(
                modifier = if (isSquareArt) {
                    Modifier.size(58.dp)
                } else {
                    Modifier.size(width = 96.dp, height = 54.dp)
                }
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (item.durationText.isNotBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 6.dp)
                    ) {
                        Text(
                            text = item.durationText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                if (!isSquareArt && !isPlaylist) {
                    VideoWatchProgressBar(
                        item = item,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        barHeight = 3.dp
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = listOfNotNull(
                    item.author.takeIf { it.isNotBlank() },
                    item.album?.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isPlaylist || item.mediaKind != MediaKind.UNKNOWN || downloaded != null) {
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isPlaylist) {
                            PlaylistPillBadge()
                        } else if (item.mediaKind == MediaKind.SONG || item.mediaKind == MediaKind.VIDEO) {
                            MediaKindPillBadge(mediaKind = item.mediaKind)
                        }
                        if (downloaded != null) {
                            OfflineStatusBadge(downloaded = downloaded)
                        }
                    }
                }
            }

            if (!isPlaylist) {
                IconButton(onClick = { onDownload(item) }) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = strings.inspectDownloadBtn,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Box {
                IconButton(
                    onClick = {
                        if (onLongPress != null) onLongPress(item) else menuExpanded = true
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onLongPress == null) {
                    MediaItemDropdownMenu(
                        expanded = menuExpanded,
                        item = item,
                        onDismiss = { menuExpanded = false },
                        onPlay = onPlay,
                        onDownload = onDownload,
                        onAddToPlaylist = onAddToPlaylist
                    )
                }
            }
        }
    }
    }
}

@Composable
fun MediaKindPillBadge(
    mediaKind: MediaKind,
    modifier: Modifier = Modifier
) {
    if (mediaKind == MediaKind.UNKNOWN) return
    val strings = LocalAppStrings.current
    val isSong = mediaKind == MediaKind.SONG
    val bgColor = if (isSong) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isSong) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        modifier = modifier,
        color = bgColor,
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = if (isSong) Icons.Rounded.Audiotrack else Icons.Rounded.Videocam,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = if (isSong) strings.badgeMusicSong else strings.badgeMusicVideo,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun OfflineStatusBadge(
    downloaded: DownloadedMedia,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val label = when {
        downloaded.hasBoth -> strings.badgeAudioAndVideo
        downloaded.hasVideo -> strings.badgeVideoOnly
        else -> strings.badgeAudioOnly
    }
    Surface(
        modifier = modifier,
        color = SuccessGreen.copy(alpha = 0.9f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.OfflinePin,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun MediaItemDropdownMenu(
    expanded: Boolean,
    item: MediaItem,
    onDismiss: () -> Unit,
    onPlay: (MediaItem, PlaybackMode?) -> Unit,
    onDownload: (MediaItem) -> Unit,
    onAddToPlaylist: (MediaItem) -> Unit
) {
    val strings = LocalAppStrings.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (!UrlParser.isPlaylistMediaItem(item)) {
            DropdownMenuItem(
                text = { Text(strings.playVideoBtn) },
                leadingIcon = { Icon(Icons.Rounded.Videocam, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onPlay(item, PlaybackMode.VIDEO)
                }
            )
            DropdownMenuItem(
                text = { Text(strings.playAudioBtn) },
                leadingIcon = { Icon(Icons.Rounded.Audiotrack, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onPlay(item, PlaybackMode.AUDIO)
                }
            )
            DropdownMenuItem(
                text = { Text(strings.inspectDownloadBtn) },
                leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onDownload(item)
                }
            )
            DropdownMenuItem(
                text = { Text(strings.addToPlaylistTitle) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onAddToPlaylist(item)
                }
            )
        } else {
            DropdownMenuItem(
                text = { Text(strings.openLinkDirectlyBtn) },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onPlay(item, null)
                }
            )
        }
    }
}

@Composable
private fun PlaylistOverlayBadge(modifier: Modifier = Modifier) {
    val strings = LocalAppStrings.current
    Surface(
        color = Color.Black.copy(alpha = 0.78f),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.PlaylistPlay,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = strings.playlistBadge,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun PlaylistPillBadge(modifier: Modifier = Modifier) {
    val strings = LocalAppStrings.current
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = strings.playlistBadge,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun LazyListInfiniteScrollHandler(
    listState: LazyListState,
    canLoadMore: Boolean,
    isLoadingMore: Boolean,
    bufferItems: Int = 4,
    onLoadMore: () -> Unit
) {
    val currentCanLoadMore by rememberUpdatedState(canLoadMore)
    val currentIsLoadingMore by rememberUpdatedState(isLoadingMore)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)

    LaunchedEffect(listState) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val totalCount = layoutInfo.totalItemsCount
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val nearEnd = totalCount > 0 && lastVisibleIndex >= (totalCount - 1 - bufferItems)
            nearEnd && currentCanLoadMore && !currentIsLoadingMore
        }
            .distinctUntilChanged()
            .collect { shouldTrigger ->
                if (shouldTrigger) {
                    currentOnLoadMore()
                }
            }
    }
}

@Composable
fun LoadMoreFooterRow(
    isLoadingMore: Boolean,
    modifier: Modifier = Modifier
) {
    if (!isLoadingMore) return
    val strings = LocalAppStrings.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = strings.loadingMoreLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
