@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.vmtube.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaylistDetails
import com.vmtube.app.ui.components.LazyListInfiniteScrollHandler
import com.vmtube.app.ui.components.LoadMoreFooterRow
import com.vmtube.app.ui.components.OfflineStatusBadge
import com.vmtube.app.ui.components.SwipeToQueueContainer
import com.vmtube.app.ui.components.VideoWatchProgressBar

@Composable
fun PlaylistScreen(
    playlist: PlaylistDetails?,
    isLoading: Boolean,
    isLoadingMore: Boolean = false,
    canLoadMore: Boolean = false,
    errorMessage: String?,
    downloadedMap: Map<String, DownloadedMedia>,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onLoadMore: () -> Unit = {},
    onPlayAll: (List<MediaItem>, Boolean) -> Unit,
    onPlayTrack: (MediaItem, List<MediaItem>) -> Unit,
    onBatchDownload: (List<MediaItem>) -> Unit,
    onRenameLocalPlaylist: (String, String) -> Unit,
    onDeleteLocalPlaylist: (String) -> Unit,
    onRemoveFromLocalPlaylist: (String, String) -> Unit,
    onSaveCommunityPlaylist: (PlaylistDetails) -> Unit = {},
    onOpenActions: (MediaItem) -> Unit,
    onSwipeToQueue: (MediaItem) -> Unit
) {
    val strings = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    BackHandler(onBack = onBack)

    var knownItemIds by remember(playlist?.id) {
        mutableStateOf(playlist?.items?.map { it.id }?.toSet() ?: emptySet())
    }
    var selectedIds by remember(playlist?.id) {
        mutableStateOf(playlist?.items?.map { it.id }?.toSet() ?: emptySet())
    }
    LaunchedEffect(playlist?.id, playlist?.items) {
        val currentIds = playlist?.items?.map { it.id }?.toSet() ?: emptySet()
        val addedIds = currentIds - knownItemIds
        if (addedIds.isNotEmpty()) {
            selectedIds = selectedIds + addedIds
            knownItemIds = knownItemIds + addedIds
        }
    }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember(playlist?.title) { mutableStateOf(playlist?.title.orEmpty()) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = playlist?.title ?: strings.playlistBadge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                }
            },
            actions = {
                if (playlist?.isLocal == true) {
                    IconButton(onClick = {
                        renameDraft = playlist.title
                        showRenameDialog = true
                    }) {
                        Icon(Icons.Rounded.Edit, contentDescription = strings.renamePlaylistBtn)
                    }
                    IconButton(onClick = {
                        onDeleteLocalPlaylist(playlist.id)
                        onBack()
                    }) {
                        Icon(Icons.Rounded.Delete, contentDescription = strings.deletePlaylistBtn)
                    }
                } else if (playlist != null) {
                    IconButton(onClick = { onSaveCommunityPlaylist(playlist) }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = strings.saveCommunityPlaylistBtn
                        )
                    }
                }
            }
        )

        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            errorMessage != null || playlist == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = errorMessage ?: strings.noResultsTitle,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            else -> {
                val items = playlist.items
                val selectedItems = items.filter { it.id in selectedIds }
                val listState = rememberLazyListState()
                LazyListInfiniteScrollHandler(
                    listState = listState,
                    canLoadMore = canLoadMore,
                    isLoadingMore = isLoadingMore,
                    bufferItems = 6,
                    onLoadMore = onLoadMore
                )

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 8.dp,
                        bottom = bottomPadding + 18.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "header") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    AsyncImage(
                                        model = playlist.thumbnailUrl,
                                        contentDescription = playlist.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(84.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            val badge = when {
                                                playlist.isLocal -> strings.localPlaylistBadge
                                                playlist.isMix -> strings.playlistMixBadge
                                                else -> strings.playlistBadge
                                            }
                                            Text(
                                                text = badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = playlist.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val isPaginating = isLoadingMore || canLoadMore
                                        val countText = if (isPaginating) {
                                            "${strings.trackCountFormat(items.size)}…"
                                        } else {
                                            strings.trackCountFormat(items.size)
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = listOfNotNull(
                                                    playlist.author.takeIf { it.isNotBlank() },
                                                    countText
                                                ).joinToString(" • "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (isPaginating) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(12.dp),
                                                    strokeWidth = 1.5.dp
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val playBtnPad = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                    Button(
                                        onClick = { onPlayAll(items, false) },
                                        enabled = items.isNotEmpty(),
                                        contentPadding = playBtnPad,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = strings.playAllBtn,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onPlayAll(items, true) },
                                        enabled = items.isNotEmpty(),
                                        contentPadding = playBtnPad,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = strings.shufflePlayBtn,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (!playlist.isLocal) {
                                    FilledTonalButton(
                                        onClick = { onSaveCommunityPlaylist(playlist) },
                                        enabled = items.isNotEmpty() || !playlist.isMix,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = strings.saveCommunityPlaylistBtn,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = {
                                            selectedIds = if (selectedIds.size == items.size) {
                                                emptySet()
                                            } else {
                                                items.map { it.id }.toSet()
                                            }
                                        }
                                    ) {
                                        Text(
                                            if (selectedIds.size == items.size) {
                                                strings.deselectAllBtn
                                            } else {
                                                strings.selectAllBtn
                                            }
                                        )
                                    }

                                    Button(
                                        onClick = { onBatchDownload(selectedItems) },
                                        enabled = selectedItems.isNotEmpty()
                                    ) {
                                        Icon(Icons.Rounded.Download, null, Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.downloadSelectedBtn(selectedItems.size))
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(items, key = { idx, it -> "${idx}_${it.id}" }) { _, media ->
                        val checked = media.id in selectedIds
                        val downloaded = downloadedMap[media.id]

                        SwipeToQueueContainer(
                            onSwipeToQueue = { onSwipeToQueue(media) }
                        ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = { onPlayTrack(media, items) },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onOpenActions(media)
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedIds = if (isChecked) {
                                            selectedIds + media.id
                                        } else {
                                            selectedIds - media.id
                                        }
                                    }
                                )
                                Box(
                                    modifier = Modifier
                                        .size(width = 76.dp, height = 48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                ) {
                                    AsyncImage(
                                        model = media.thumbnailUrl,
                                        contentDescription = media.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (!media.isPlaylist) {
                                        VideoWatchProgressBar(
                                            item = media,
                                            modifier = Modifier.align(Alignment.BottomCenter),
                                            barHeight = 3.dp
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = media.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = listOfNotNull(
                                        media.author.takeIf { it.isNotBlank() },
                                        media.durationText.takeIf { it.isNotBlank() }
                                    ).joinToString(" • ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (downloaded != null) {
                                        Spacer(Modifier.height(4.dp))
                                        OfflineStatusBadge(downloaded = downloaded)
                                    }
                                }
                                if (playlist.isLocal) {
                                    IconButton(
                                        onClick = { onRemoveFromLocalPlaylist(playlist.id, media.id) }
                                    ) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        }
                    }
                    if (isLoadingMore) {
                        item(key = "playlist_load_more") {
                            LoadMoreFooterRow(isLoadingMore = true)
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog && playlist != null) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(strings.renamePlaylistBtn) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    label = { Text(strings.playlistNameHint) }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clean = renameDraft.trim()
                        if (clean.isNotEmpty()) {
                            onRenameLocalPlaylist(playlist.id, clean)
                        }
                        showRenameDialog = false
                    }
                ) {
                    Text(strings.saveBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text(strings.cancelBtn)
                }
            }
        )
    }
}
