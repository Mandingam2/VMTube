@file:OptIn(ExperimentalMaterial3Api::class)

package com.vmtube.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode

/**
 * YouTube / YouTube Music style long-press & overflow action sheet supporting
 * videos, songs, and playlists (Play Next, Add to Queue, Download, Add to Playlist,
 * Like, Audio/Video play, and Share).
 */
@Composable
fun MediaActionSheet(
    item: MediaItem,
    isGoogleSignedIn: Boolean,
    onDismiss: () -> Unit,
    onPlay: (MediaItem, PlaybackMode?) -> Unit,
    onPlayNext: (MediaItem) -> Unit,
    onAddToQueue: (MediaItem) -> Unit,
    onDownload: (MediaItem) -> Unit,
    onAddToPlaylist: (MediaItem) -> Unit,
    onQuickLike: (MediaItem) -> Unit,
    onShare: (MediaItem) -> Unit
) {
    val strings = LocalAppStrings.current

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 14.dp)
        ) {
            // Item header preview
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp))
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
                    } else {
                        Icon(
                            Icons.AutoMirrored.Rounded.PlaylistPlay,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sub = listOfNotNull(
                        item.author.takeIf { it.isNotBlank() },
                        item.durationText.takeIf { it.isNotBlank() }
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
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            if (item.isPlaylist) {
                ActionSheetRow(
                    icon = Icons.Rounded.PlayArrow,
                    label = strings.playAllBtn,
                    onClick = {
                        onDismiss()
                        onPlay(item, null)
                    }
                )
                ActionSheetRow(
                    icon = Icons.Rounded.QueuePlayNext,
                    label = strings.playNextBtn,
                    onClick = {
                        onDismiss()
                        onPlayNext(item)
                    }
                )
                ActionSheetRow(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = strings.addToQueueBtn,
                    onClick = {
                        onDismiss()
                        onAddToQueue(item)
                    }
                )
                ActionSheetRow(
                    icon = Icons.Rounded.Download,
                    label = strings.inspectDownloadBtn,
                    onClick = {
                        onDismiss()
                        onDownload(item)
                    }
                )
                if (!item.id.startsWith("local_")) {
                    ActionSheetRow(
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        label = strings.saveCommunityPlaylistBtn,
                        onClick = {
                            onDismiss()
                            onAddToPlaylist(item)
                        }
                    )
                    ActionSheetRow(
                        icon = Icons.Rounded.Share,
                        label = strings.shareLinkBtn,
                        onClick = {
                            onDismiss()
                            onShare(item)
                        }
                    )
                }
            } else {
                ActionSheetRow(
                    icon = Icons.Rounded.QueuePlayNext,
                    label = strings.playNextBtn,
                    onClick = {
                        onDismiss()
                        onPlayNext(item)
                    }
                )
                ActionSheetRow(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = strings.addToQueueBtn,
                    onClick = {
                        onDismiss()
                        onAddToQueue(item)
                    }
                )
                ActionSheetRow(
                    icon = Icons.Rounded.Download,
                    label = strings.inspectDownloadBtn,
                    onClick = {
                        onDismiss()
                        onDownload(item)
                    }
                )
                ActionSheetRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    label = strings.addToPlaylistTitle,
                    onClick = {
                        onDismiss()
                        onAddToPlaylist(item)
                    }
                )
                if (isGoogleSignedIn) {
                    ActionSheetRow(
                        icon = Icons.Rounded.ThumbUp,
                        label = strings.likeBtn,
                        onClick = {
                            onDismiss()
                            onQuickLike(item)
                        }
                    )
                }
                ActionSheetRow(
                    icon = Icons.Rounded.Audiotrack,
                    label = strings.playAudioBtn,
                    onClick = {
                        onDismiss()
                        onPlay(item, PlaybackMode.AUDIO)
                    }
                )
                ActionSheetRow(
                    icon = Icons.Rounded.Videocam,
                    label = strings.playVideoBtn,
                    onClick = {
                        onDismiss()
                        onPlay(item, PlaybackMode.VIDEO)
                    }
                )
                ActionSheetRow(
                    icon = Icons.Rounded.Share,
                    label = strings.shareLinkBtn,
                    onClick = {
                        onDismiss()
                        onShare(item)
                    }
                )
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ActionSheetRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
