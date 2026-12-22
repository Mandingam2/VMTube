@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class
)

package com.vmtube.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadJob
import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.DownloadStatus
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.LocalPlaylist
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.PlaylistDetails
import com.vmtube.app.core.model.WatchHistoryEntry
import com.vmtube.app.core.util.DownloadDeletionPolicy
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.ui.components.ContentModeToggle
import com.vmtube.app.ui.components.MediaCompactRow
import com.vmtube.app.ui.components.OfflineStatusBadge
import com.vmtube.app.ui.components.SwipeToQueueContainer
import com.vmtube.app.ui.components.VideoWatchProgressBar
import com.vmtube.app.ui.components.rememberUiWindowMetrics
import com.vmtube.app.ui.theme.InfoBlue
import com.vmtube.app.ui.theme.SuccessGreen

@Composable
fun LibraryScreen(
    contentMode: ContentMode,
    downloads: List<DownloadedMedia>,
    jobs: List<DownloadJob>,
    isDownloadQueuePaused: Boolean,
    isWaitingForWifi: Boolean = false,
    isPrivateBrowsing: Boolean = false,
    localHistory: List<WatchHistoryEntry>,
    googleHistory: List<MediaItem>,
    localPlaylists: List<LocalPlaylist>,
    googlePlaylists: List<PlaylistDetails>,
    isGoogleSignedIn: Boolean,
    isSyncingGoogle: Boolean,
    bottomPadding: Dp,
    onContentModeChange: (ContentMode) -> Unit,
    onTogglePrivateBrowsing: () -> Unit = {},
    onPlayDownloaded: (DownloadedMedia, PlaybackMode) -> Unit,
    onDownloadMissingVersion: (DownloadedMedia, DownloadMode) -> Unit,
    onDeleteDownloaded: (DownloadedMedia, DownloadMode) -> Unit,
    onCancelJob: (String) -> Unit,
    onRetryJob: (String) -> Unit,
    onClearCompletedJobs: () -> Unit,
    onTogglePauseDownloads: () -> Unit,
    onPlayHistoryItem: (MediaItem, List<MediaItem>) -> Unit,
    onDownloadItem: (MediaItem) -> Unit,
    onAddToPlaylist: (MediaItem) -> Unit,
    onClearLocalHistory: () -> Unit,
    onRefreshGoogleSync: () -> Unit,
    onCreateLocalPlaylist: (String) -> Unit,
    onCreateRemotePlaylist: (String, ContentMode) -> Unit = { _, _ -> },
    onOpenLocalPlaylist: (LocalPlaylist) -> Unit,
    onOpenGooglePlaylist: (PlaylistDetails) -> Unit,
    onOpenActions: (MediaItem) -> Unit,
    onSwipeToQueue: (MediaItem) -> Unit
) {
    val strings = LocalAppStrings.current
    val metrics = rememberUiWindowMetrics()
    val topBtnSize = if (metrics.isCompactWidth) 32.dp else 36.dp
    val haptic = LocalHapticFeedback.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        strings.libraryDownloadsTab,
        strings.libraryQueueTab,
        strings.libraryHistoryTab,
        strings.libraryPlaylistsTab
    )

    var pendingDeleteMedia by remember { mutableStateOf<DownloadedMedia?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var createPlaylistDestination by remember { mutableIntStateOf(0) } // 0=Local, 1=YouTube, 2=YT Music
    var newPlaylistName by remember { mutableStateOf("") }
    var historySubTab by remember { mutableIntStateOf(0) } // 0 = Local, 1 = Google

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = strings.navLibrary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            },
            actions = {
                ContentModeToggle(
                    mode = contentMode,
                    onModeChange = onContentModeChange,
                    compact = true
                )
                Spacer(Modifier.width(2.dp))
                IconButton(
                    onClick = onTogglePrivateBrowsing,
                    modifier = Modifier.size(topBtnSize)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = strings.privateBrowsingLabel,
                        tint = if (isPrivateBrowsing) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(if (metrics.isCompactWidth) 19.dp else 20.dp)
                    )
                }
                if (isGoogleSignedIn) {
                    IconButton(
                        onClick = onRefreshGoogleSync,
                        enabled = !isSyncingGoogle,
                        modifier = Modifier.size(topBtnSize)
                    ) {
                        if (isSyncingGoogle) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = strings.googleSyncNowBtn,
                                modifier = Modifier.size(if (metrics.isCompactWidth) 19.dp else 20.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
            }
        )

        val renderTabs: @Composable () -> Unit = {
            tabs.forEachIndexed { idx, label ->
                val countSuffix = when (idx) {
                    1 -> jobs.count {
                        it.status == DownloadStatus.QUEUED ||
                            it.status == DownloadStatus.PAUSED ||
                            it.status == DownloadStatus.DOWNLOADING ||
                            it.status == DownloadStatus.PROCESSING
                    }.takeIf { it > 0 }?.let { " ($it)" }.orEmpty()
                    else -> ""
                }
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = {
                        Text(
                            text = "$label$countSuffix",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
        if (metrics.effectiveWidthDp < 420f) {
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 10.dp
            ) {
                renderTabs()
            }
        } else {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                renderTabs()
            }
        }

        when (selectedTab) {
            0 -> {
                // Downloads tab
                if (downloads.isEmpty()) {
                    EmptyLibraryState(strings.downloadsEmptyTitle, strings.downloadsEmptySub)
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 12.dp,
                            bottom = bottomPadding + 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(downloads, key = { it.mediaId }) { item ->
                            val asMedia = item.toMediaItem()
                            SwipeToQueueContainer(
                                onSwipeToQueue = { onSwipeToQueue(asMedia) }
                            ) {
                                DownloadedMediaCard(
                                    item = item,
                                    onPlay = onPlayDownloaded,
                                    onDownloadMissing = onDownloadMissingVersion,
                                    onRequestDelete = { pendingDeleteMedia = item },
                                    onLongPress = { onOpenActions(asMedia) }
                                )
                            }
                        }
                    }
                }
            }
            1 -> {
                // Download queue tab
                if (jobs.isEmpty()) {
                    EmptyLibraryState(strings.queueEmptyTitle, strings.queueEmptySub)
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 12.dp,
                            bottom = bottomPadding + 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val hasPendingOrActive = jobs.any {
                            it.status == DownloadStatus.QUEUED ||
                                it.status == DownloadStatus.PAUSED ||
                                it.status == DownloadStatus.DOWNLOADING ||
                                it.status == DownloadStatus.PROCESSING
                        }
                        val hasFinished = jobs.any {
                            it.status == DownloadStatus.DONE ||
                                it.status == DownloadStatus.ERROR ||
                                it.status == DownloadStatus.CANCELLED
                        }
                        if (hasPendingOrActive || hasFinished) {
                            item(key = "download_queue_controls") {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (hasPendingOrActive) {
                                        FilledTonalButton(
                                            onClick = onTogglePauseDownloads,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isDownloadQueuePaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = if (isDownloadQueuePaused) {
                                                    strings.queueResumeDownloadsBtn
                                                } else {
                                                    strings.queuePauseDownloadsBtn
                                                },
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                    if (hasFinished) {
                                        TextButton(onClick = onClearCompletedJobs) {
                                            Text(strings.queueClearFinishedBtn, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                        if (isDownloadQueuePaused && hasPendingOrActive) {
                            item(key = "download_queue_paused_banner") {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Pause,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = strings.queueDownloadsPausedBanner,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                    }
                                }
                            }
                        }
                        if (isWaitingForWifi && hasPendingOrActive) {
                            item(key = "download_queue_waiting_wifi_banner") {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Wifi,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = strings.downloadWaitingWifiBanner,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }
                        items(jobs, key = { it.jobId }) { job ->
                            DownloadJobCard(
                                job = job,
                                onCancel = { onCancelJob(job.jobId) },
                                onRetry = { onRetryJob(job.jobId) }
                            )
                        }
                    }
                }
            }
            2 -> {
                // History tab (Local + optional Google Sync)
                Column(modifier = Modifier.fillMaxSize()) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = historySubTab == 0,
                                onClick = { historySubTab = 0 },
                                label = { Text(strings.historyLocalTab, maxLines = 1, softWrap = false) }
                            )
                            if (isGoogleSignedIn) {
                                FilterChip(
                                    selected = historySubTab == 1,
                                    onClick = {
                                        historySubTab = 1
                                        if (googleHistory.isEmpty()) onRefreshGoogleSync()
                                    },
                                    label = { Text(strings.historyGoogleTab, maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                        if (historySubTab == 0 && localHistory.isNotEmpty()) {
                            TextButton(onClick = onClearLocalHistory) {
                                Text(strings.clearHistoryBtn, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    val list: List<MediaItem> = if (historySubTab == 1 && isGoogleSignedIn) {
                        googleHistory
                    } else {
                        localHistory.map { it.toMediaItem() }
                    }

                    if (historySubTab == 1 && isGoogleSignedIn && isSyncingGoogle && list.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (list.isEmpty()) {
                        EmptyLibraryState(strings.historyEmptyTitle, strings.historyEmptySub)
                    } else {
                        val dlMap = downloads.associateBy { it.mediaId }
                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = 14.dp,
                                end = 14.dp,
                                top = 4.dp,
                                bottom = bottomPadding + 16.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(list, key = { "${historySubTab}_${it.id}" }) { media ->
                                MediaCompactRow(
                                    item = media,
                                    downloaded = dlMap[media.id],
                                    onPlay = { clicked, _ -> onPlayHistoryItem(clicked, list) },
                                    onDownload = onDownloadItem,
                                    onAddToPlaylist = onAddToPlaylist,
                                    onLongPress = onOpenActions,
                                    onSwipeToQueue = onSwipeToQueue
                                )
                            }
                        }
                    }
                }
            }
            3 -> {
                // Playlists tab (Local + Google Sync)
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 12.dp,
                        bottom = bottomPadding + 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.playlistsLocalHeader,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            Button(onClick = {
                                createPlaylistDestination = 0
                                showCreatePlaylistDialog = true
                            }) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.newPlaylistBtn, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    items(localPlaylists, key = { "loc_${it.id}" }) { pl ->
                        val plAsMedia = MediaItem(
                            id = pl.id,
                            title = pl.title,
                            author = strings.trackCountFormat(pl.itemCount),
                            thumbnailUrl = pl.thumbnailUrl,
                            contentMode = contentMode,
                            isPlaylist = true,
                            playlistId = pl.id
                        )
                        SwipeToQueueContainer(onSwipeToQueue = { onSwipeToQueue(plAsMedia) }) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .combinedClickable(
                                        onClick = { onOpenLocalPlaylist(pl) },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onOpenActions(plAsMedia)
                                        }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.size(56.dp)
                                    ) {
                                        if (pl.thumbnailUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = pl.thumbnailUrl,
                                                contentDescription = pl.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Rounded.PlaylistPlay, null)
                                            }
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.title, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = strings.trackCountFormat(pl.itemCount),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (isGoogleSignedIn) {
                        item {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = strings.playlistsGoogleHeader,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            createPlaylistDestination = if (contentMode == ContentMode.YOUTUBE_MUSIC) 2 else 1
                                            showCreatePlaylistDialog = true
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Add,
                                            contentDescription = strings.newPlaylistBtn,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    if (isSyncingGoogle) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else {
                                        IconButton(onClick = onRefreshGoogleSync, modifier = Modifier.size(32.dp)) {
                                            Icon(
                                                Icons.Rounded.Refresh,
                                                contentDescription = strings.googleSyncNowBtn,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (googlePlaylists.isEmpty() && !isSyncingGoogle) {
                            item {
                                Text(
                                    text = strings.googleLibraryEmptyHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            }
                        } else {
                            items(googlePlaylists, key = { "g_${it.id}" }) { pl ->
                                val plAsMedia = MediaItem(
                                    id = pl.id,
                                    title = pl.title,
                                    author = pl.author,
                                    thumbnailUrl = pl.thumbnailUrl,
                                    contentMode = contentMode,
                                    isPlaylist = true,
                                    playlistId = pl.id
                                )
                                SwipeToQueueContainer(onSwipeToQueue = { onSwipeToQueue(plAsMedia) }) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .combinedClickable(
                                                onClick = { onOpenGooglePlaylist(pl) },
                                                onLongClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onOpenActions(plAsMedia)
                                                }
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.size(56.dp)
                                            ) {
                                                if (pl.thumbnailUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = pl.thumbnailUrl,
                                                        contentDescription = pl.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(Icons.Rounded.CloudQueue, null)
                                                    }
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(pl.title, style = MaterialTheme.typography.titleSmall)
                                                if (pl.author.isNotBlank()) {
                                                    Text(
                                                        text = pl.author,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
            }
        }
    }

    pendingDeleteMedia?.let { target ->
        var selectedDeleteMode by remember(target.mediaId, target.hasVideo, target.hasAudio) {
            mutableStateOf(DownloadDeletionPolicy.defaultSelectionMode(target))
        }
        val videoMeta = listOfNotNull(
            target.videoFormatLabel?.takeIf { it.isNotBlank() },
            UrlParser.formatFileSize(target.videoSizeBytes).takeIf { it.isNotEmpty() }
        ).joinToString(" • ")
        val audioMeta = listOfNotNull(
            target.audioFormatLabel?.takeIf { it.isNotBlank() },
            UrlParser.formatFileSize(target.audioSizeBytes).takeIf { it.isNotEmpty() }
        ).joinToString(" • ")
        val hasDualVersions = target.hasVideo && target.hasAudio
        val confirmButtonLabel = when {
            selectedDeleteMode == DownloadMode.VIDEO && target.hasVideo -> strings.deleteVideoBtn
            selectedDeleteMode == DownloadMode.AUDIO && target.hasAudio -> strings.deleteAudioBtn
            hasDualVersions -> strings.deleteBothBtn
            else -> strings.deleteFilesBtn
        }

        AlertDialog(
            onDismissRequest = { pendingDeleteMedia = null },
            title = {
                Text(if (hasDualVersions) strings.deleteChoiceTitle else strings.deleteConfirmTitle)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = target.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (hasDualVersions) {
                        DeleteOptionRow(
                            selected = selectedDeleteMode == DownloadMode.VIDEO,
                            icon = Icons.Rounded.Videocam,
                            title = strings.deleteOnlyVideoOption,
                            metadata = videoMeta,
                            subtitle = strings.deleteOnlyVideoSub,
                            onClick = { selectedDeleteMode = DownloadMode.VIDEO }
                        )
                        DeleteOptionRow(
                            selected = selectedDeleteMode == DownloadMode.AUDIO,
                            icon = Icons.Rounded.Audiotrack,
                            title = strings.deleteOnlyAudioOption,
                            metadata = audioMeta,
                            subtitle = strings.deleteOnlyAudioSub,
                            onClick = { selectedDeleteMode = DownloadMode.AUDIO }
                        )
                        DeleteOptionRow(
                            selected = selectedDeleteMode == DownloadMode.BOTH,
                            icon = Icons.Rounded.Delete,
                            title = strings.deleteBothOption,
                            metadata = UrlParser.formatFileSize(target.videoSizeBytes + target.audioSizeBytes),
                            subtitle = strings.deleteBothSub,
                            isDestructiveAll = true,
                            onClick = { selectedDeleteMode = DownloadMode.BOTH }
                        )
                    } else {
                        val singleDetail = if (target.hasVideo) {
                            listOfNotNull(strings.badgeVideoOnly, videoMeta.takeIf { it.isNotEmpty() }).joinToString(" • ")
                        } else {
                            listOfNotNull(strings.badgeAudioOnly, audioMeta.takeIf { it.isNotEmpty() }).joinToString(" • ")
                        }
                        if (singleDetail.isNotBlank()) {
                            Text(
                                text = singleDetail,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = strings.deleteConfirmBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteDownloaded(target, selectedDeleteMode)
                        pendingDeleteMedia = null
                    }
                ) {
                    Text(confirmButtonLabel, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteMedia = null }) {
                    Text(strings.cancelBtn)
                }
            }
        )
    }

    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text(strings.newPlaylistBtn) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (isGoogleSignedIn) {
                        Text(
                            text = strings.createPlaylistDestinationLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = createPlaylistDestination == 0,
                                onClick = { createPlaylistDestination = 0 },
                                label = { Text(strings.playlistTabLocal) }
                            )
                            FilterChip(
                                selected = createPlaylistDestination == 1,
                                onClick = { createPlaylistDestination = 1 },
                                label = { Text(strings.playlistTabYouTube) }
                            )
                            FilterChip(
                                selected = createPlaylistDestination == 2,
                                onClick = { createPlaylistDestination = 2 },
                                label = { Text(strings.playlistTabYtMusic) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        singleLine = true,
                        placeholder = { Text(strings.playlistNameHint) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clean = newPlaylistName.trim()
                        if (clean.isNotEmpty()) {
                            when (createPlaylistDestination) {
                                1 -> onCreateRemotePlaylist(clean, ContentMode.YOUTUBE)
                                2 -> onCreateRemotePlaylist(clean, ContentMode.YOUTUBE_MUSIC)
                                else -> onCreateLocalPlaylist(clean)
                            }
                            newPlaylistName = ""
                            showCreatePlaylistDialog = false
                        }
                    }
                ) {
                    Text(strings.createBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) {
                    Text(strings.cancelBtn)
                }
            }
        )
    }
}

@Composable
private fun DeleteOptionRow(
    selected: Boolean,
    icon: ImageVector,
    title: String,
    metadata: String,
    subtitle: String,
    isDestructiveAll: Boolean = false,
    onClick: () -> Unit
) {
    val activeBg = if (isDestructiveAll) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    }
    val activeBorder = if (isDestructiveAll) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val activeTint = if (isDestructiveAll) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) activeBg else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) BorderStroke(1.2.dp, activeBorder) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RadioButton(
                selected = selected,
                onClick = null
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) activeTint else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (metadata.isNotBlank()) {
                    Text(
                        text = metadata,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) activeTint else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DownloadedMediaCard(
    item: DownloadedMedia,
    onPlay: (DownloadedMedia, PlaybackMode) -> Unit,
    onDownloadMissing: (DownloadedMedia, DownloadMode) -> Unit,
    onRequestDelete: () -> Unit,
    onLongPress: () -> Unit
) {
    val strings = LocalAppStrings.current
    val metrics = rememberUiWindowMetrics()
    val topBtnSize = if (metrics.isCompactWidth) 32.dp else 36.dp
    val haptic = LocalHapticFeedback.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = {
                    val mode = if (item.hasVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO
                    onPlay(item, mode)
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                }
            )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = 96.dp, height = 62.dp)
                        .clip(RoundedCornerShape(10.dp))
                ) {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (item.hasVideo) {
                        VideoWatchProgressBar(
                            item = item.toMediaItem(),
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
                    if (item.author.isNotBlank()) {
                        Text(
                            text = item.author,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OfflineStatusBadge(downloaded = item)
                        if (item.hasAnyProtected) {
                            ProtectedStatusBadge()
                        }
                    }
                }
                IconButton(onClick = onRequestDelete) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = strings.deleteFilesBtn,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Format summary & quick Play/Download buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val btnPad = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                if (item.hasVideo) {
                    Button(
                        onClick = { onPlay(item, PlaybackMode.VIDEO) },
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Videocam, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        val size = UrlParser.formatFileSize(item.videoSizeBytes)
                        val lbl = listOfNotNull(item.videoFormatLabel, size.takeIf { it.isNotEmpty() }).joinToString(" • ")
                        Text(
                            text = lbl.ifBlank { strings.playVideoBtn },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { onDownloadMissing(item, DownloadMode.VIDEO) },
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = strings.downloadMissingVideo,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (item.hasAudio) {
                    Button(
                        onClick = { onPlay(item, PlaybackMode.AUDIO) },
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Audiotrack, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        val size = UrlParser.formatFileSize(item.audioSizeBytes)
                        val lbl = listOfNotNull(item.audioFormatLabel, size.takeIf { it.isNotEmpty() }).joinToString(" • ")
                        Text(
                            text = lbl.ifBlank { strings.playAudioBtn },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { onDownloadMissing(item, DownloadMode.AUDIO) },
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = strings.downloadMissingAudio,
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

@Composable
private fun ProtectedStatusBadge() {
    val strings = LocalAppStrings.current
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = strings.badgeProtected,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun DownloadJobCard(
    job: DownloadJob,
    onCancel: () -> Unit,
    onRetry: () -> Unit
) {
    val strings = LocalAppStrings.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = job.thumbnailUrl,
                    contentDescription = job.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 72.dp, height = 46.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = job.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val statusTxt = when (job.status) {
                        DownloadStatus.QUEUED -> strings.statusQueued
                        DownloadStatus.PAUSED -> if (job.statusMessage == "Wi-Fi") {
                            strings.downloadWaitingWifiStatus
                        } else {
                            strings.statusPaused
                        }
                        DownloadStatus.DOWNLOADING -> "${strings.statusDownloading} • ${job.progressPercent.toInt()}%"
                        DownloadStatus.PROCESSING -> strings.statusProcessing
                        DownloadStatus.DONE -> strings.statusDone
                        DownloadStatus.ERROR -> strings.statusError
                        DownloadStatus.CANCELLED -> strings.statusCancelled
                    }
                    val meta = listOfNotNull(
                        job.formatLabel,
                        statusTxt,
                        job.speedText.takeIf { it.isNotBlank() && job.status == DownloadStatus.DOWNLOADING },
                        job.etaText.takeIf { it.isNotBlank() && job.status == DownloadStatus.DOWNLOADING }
                    ).joinToString(" • ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = when (job.status) {
                            DownloadStatus.DONE -> SuccessGreen
                            DownloadStatus.ERROR -> MaterialTheme.colorScheme.error
                            DownloadStatus.PROCESSING -> InfoBlue
                            DownloadStatus.PAUSED -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when (job.status) {
                    DownloadStatus.QUEUED, DownloadStatus.PAUSED, DownloadStatus.DOWNLOADING, DownloadStatus.PROCESSING -> {
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Cancel, contentDescription = strings.cancelBtn)
                        }
                    }
                    DownloadStatus.ERROR, DownloadStatus.CANCELLED -> {
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, contentDescription = strings.retryDownloadBtn)
                        }
                    }
                    DownloadStatus.DONE -> Unit
                }
            }

            if (job.status == DownloadStatus.DOWNLOADING || job.status == DownloadStatus.PROCESSING) {
                if (job.status == DownloadStatus.PROCESSING || job.progressPercent <= 0f) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(
                        progress = { (job.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (job.status == DownloadStatus.ERROR && !job.errorMessage.isNullOrBlank()) {
                Text(
                    text = job.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(title: String, subtitle: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
