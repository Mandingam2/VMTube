package com.vmtube.app.tv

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadJob
import com.vmtube.app.core.model.DownloadStatus
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.LocalPlaylist
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaylistDetails
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.core.model.WatchHistoryEntry
import com.vmtube.app.ui.GoogleSyncState

@Composable
fun TvLibraryScreen(
    downloads: List<DownloadedMedia>,
    jobs: List<DownloadJob>,
    isQueuePaused: Boolean,
    localHistory: List<WatchHistoryEntry>,
    localPlaylists: List<LocalPlaylist>,
    googleSync: GoogleSyncState,
    isGoogleSignedIn: Boolean,
    watchProgressMap: Map<String, VideoWatchProgress>,
    onPlayDownloaded: (DownloadedMedia) -> Unit,
    onDeleteDownloadedClick: (DownloadedMedia) -> Unit,
    onCancelJob: (String) -> Unit,
    onRetryJob: (String) -> Unit,
    onTogglePauseDownloads: () -> Unit,
    onClearCompletedJobs: () -> Unit,
    onPlayHistoryItem: (MediaItem, List<MediaItem>) -> Unit,
    onClearLocalHistory: () -> Unit,
    onRefreshGoogleSync: () -> Unit,
    onCreateLocalPlaylist: (String) -> Unit,
    onOpenLocalPlaylist: (LocalPlaylist) -> Unit,
    onOpenGooglePlaylist: (PlaylistDetails) -> Unit,
    onOpenActions: (MediaItem) -> Unit
) {
    val strings = LocalAppStrings.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0=Downloads, 1=History, 2=Playlists
    var newPlaylistDraft by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvFocusableButton(selected = selectedTab == 0, onClick = { selectedTab = 0 }) {
                Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.libraryDownloadsTab)
            }
            TvFocusableButton(selected = selectedTab == 1, onClick = { selectedTab = 1 }) {
                Icon(Icons.Rounded.History, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.libraryHistoryTab)
            }
            TvFocusableButton(selected = selectedTab == 2, onClick = { selectedTab = 2 }) {
                Icon(Icons.Rounded.QueueMusic, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.libraryPlaylistsTab)
            }
        }

        when (selectedTab) {
            0 -> {
                val activeJobs = jobs.filter {
                    it.status == DownloadStatus.QUEUED ||
                        it.status == DownloadStatus.DOWNLOADING ||
                        it.status == DownloadStatus.PROCESSING ||
                        it.status == DownloadStatus.PAUSED
                }
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (jobs.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${strings.libraryQueueTab} (${activeJobs.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TvFocusableButton(onClick = onTogglePauseDownloads) {
                                        Icon(
                                            if (isQueuePaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                            null,
                                            Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isQueuePaused) strings.queueResumeDownloadsBtn else strings.queuePauseDownloadsBtn)
                                    }
                                    TvFocusableButton(onClick = onClearCompletedJobs) {
                                        Text(strings.queueClearFinishedBtn)
                                    }
                                }
                            }
                        }
                        items(jobs, key = { it.jobId }) { job ->
                            TvFocusableCard(
                                onClick = {
                                    if (job.status == DownloadStatus.ERROR || job.status == DownloadStatus.CANCELLED) {
                                        onRetryJob(job.jobId)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = job.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${job.formatLabel} • ${job.statusMessage.ifBlank { job.status.name }}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        LinearProgressIndicator(
                                            progress = { (job.progressPercent / 100f).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (job.status != DownloadStatus.DONE) {
                                        TvFocusableIconButton(
                                            icon = Icons.Rounded.Cancel,
                                            contentDescription = strings.cancelBtn,
                                            onClick = { onCancelJob(job.jobId) },
                                            size = 40.dp,
                                            iconSize = 20.dp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "${strings.libraryDownloadsTab} (${downloads.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (downloads.isEmpty()) {
                        item {
                            Text(
                                text = strings.downloadsEmptyTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(downloads, key = { it.mediaId }) { dl ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TvFocusableCard(
                                    onClick = { onPlayDownloaded(dl) },
                                    onLongClick = { onDeleteDownloadedClick(dl) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        AsyncImage(
                                            model = dl.thumbnailUrl,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(width = 96.dp, height = 56.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = dl.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val tags = listOfNotNull(
                                                dl.author.takeIf { it.isNotBlank() },
                                                dl.videoFormatLabel?.let { "Vidéo: $it" },
                                                dl.audioFormatLabel?.let { "Audio: $it" }
                                            ).joinToString(" • ")
                                            Text(
                                                text = tags,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                TvFocusableIconButton(
                                    icon = Icons.Rounded.Delete,
                                    contentDescription = strings.deleteFilesBtn,
                                    onClick = { onDeleteDownloadedClick(dl) },
                                    size = 44.dp,
                                    iconSize = 20.dp
                                )
                            }
                        }
                    }
                }
            }
            1 -> {
                val localItems = remember(localHistory) { localHistory.map { it.toMediaItem() } }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.historyLocalTab,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (isGoogleSignedIn) {
                                TvFocusableButton(onClick = onRefreshGoogleSync) {
                                    Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.googleSyncNowBtn)
                                }
                            }
                            if (localItems.isNotEmpty()) {
                                TvFocusableButton(onClick = onClearLocalHistory) {
                                    Icon(Icons.Rounded.Delete, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.clearHistoryBtn)
                                }
                            }
                        }
                    }

                    val mergedHistory = remember(localItems, googleSync.syncedHistory, isGoogleSignedIn) {
                        if (!isGoogleSignedIn || googleSync.syncedHistory.isEmpty()) {
                            localItems
                        } else {
                            (localItems + googleSync.syncedHistory).distinctBy { it.id }
                        }
                    }

                    if (mergedHistory.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = strings.historyEmptyTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(bottom = 28.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalArrangement = Arrangement.spacedBy(22.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(mergedHistory, key = { it.id }) { item ->
                                TvMediaCard(
                                    item = item,
                                    watchProgress = watchProgressMap[item.id],
                                    forceSquare = item.contentMode == ContentMode.YOUTUBE_MUSIC,
                                    onClick = { onPlayHistoryItem(item, mergedHistory) },
                                    onLongClick = { onOpenActions(item) }
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = newPlaylistDraft,
                                onValueChange = { newPlaylistDraft = it },
                                placeholder = { Text(strings.playlistNameHint) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TvFocusableButton(
                                onClick = {
                                    val clean = newPlaylistDraft.trim()
                                    if (clean.isNotEmpty()) {
                                        onCreateLocalPlaylist(clean)
                                        newPlaylistDraft = ""
                                    }
                                },
                                enabled = newPlaylistDraft.isNotBlank()
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.newPlaylistBtn)
                            }
                        }
                    }
                    item {
                        Text(
                            text = strings.playlistsLocalHeader,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(localPlaylists, key = { it.id }) { pl ->
                        TvFocusableCard(
                            onClick = { onOpenLocalPlaylist(pl) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AsyncImage(
                                    model = pl.thumbnailUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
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
                    if (isGoogleSignedIn && googleSync.syncedPlaylists.isNotEmpty()) {
                        item {
                            Text(
                                text = strings.playlistsGoogleHeader,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(googleSync.syncedPlaylists, key = { it.id }) { pl ->
                            TvFocusableCard(
                                onClick = { onOpenGooglePlaylist(pl) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    AsyncImage(
                                        model = pl.thumbnailUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.title, style = MaterialTheme.typography.titleSmall)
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
