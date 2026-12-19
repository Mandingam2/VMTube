@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.vmtube.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.vmtube.app.core.model.AppSettings
import com.vmtube.app.core.model.AudioFormat
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.DownloadRequestConfig
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.ResolvedMediaInfo
import com.vmtube.app.core.model.VideoContainer
import com.vmtube.app.core.model.VideoQualityOption
import com.vmtube.app.core.util.UrlParser

private val FALLBACK_VIDEO_QUALITIES = listOf(
    VideoQualityOption(2160, "2160p (4K)"),
    VideoQualityOption(1440, "1440p (2K)"),
    VideoQualityOption(1080, "1080p (Full HD)"),
    VideoQualityOption(720, "720p (HD)"),
    VideoQualityOption(480, "480p"),
    VideoQualityOption(360, "360p")
)

private val AUDIO_BITRATES = listOf("320", "256", "192", "128")

@Composable
fun DownloadSheet(
    item: MediaItem,
    batchItems: List<MediaItem>?,
    settings: AppSettings,
    initialModeOverride: DownloadMode? = null,
    locationOnlyMode: Boolean = false,
    onResolveInfo: suspend (MediaItem) -> ResolvedMediaInfo?,
    onPickFolder: () -> Unit,
    onConfirm: (
        config: DownloadRequestConfig,
        dontAskLocationAgain: Boolean,
        dontAskFormatQualityAgain: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isBatch = !batchItems.isNullOrEmpty()

    var resolvedInfo by remember(item.id) { mutableStateOf<ResolvedMediaInfo?>(null) }
    var resolving by remember(item.id) { mutableStateOf(!isBatch && !locationOnlyMode) }

    LaunchedEffect(item.id, isBatch, locationOnlyMode) {
        if (!isBatch && !locationOnlyMode) {
            resolving = true
            resolvedInfo = runCatching { onResolveInfo(item) }.getOrNull()
            resolving = false
        }
    }

    var selectedMode by remember(item.id, initialModeOverride) {
        mutableStateOf(
            initialModeOverride ?: if (item.contentMode == ContentMode.YOUTUBE_MUSIC && settings.defaultDownloadMode == DownloadMode.VIDEO) {
                DownloadMode.AUDIO
            } else {
                settings.defaultDownloadMode
            }
        )
    }

    var selectedHeight by remember { mutableIntStateOf(settings.defaultVideoQuality) }
    var selectedContainer by remember { mutableStateOf(settings.defaultVideoContainer) }
    var selectedAudioFormat by remember { mutableStateOf(settings.defaultAudioFormat) }
    var selectedBitrate by remember { mutableStateOf(settings.defaultAudioBitrate) }

    var embedMetadata by remember { mutableStateOf(settings.defaultEmbedMetadata) }
    var embedThumbnail by remember { mutableStateOf(settings.defaultEmbedThumbnail) }
    var embedSubs by remember { mutableStateOf(settings.defaultEmbedSubs) }
    var downloadLyrics by remember { mutableStateOf(settings.defaultDownloadLyrics) }
    var selectedAudioLang by remember { mutableStateOf<String?>(null) }
    var customFileName by remember { mutableStateOf("") }
    var useSponsorBlock by remember { mutableStateOf(settings.sponsorBlockEnabled) }
    var protectVideo by remember { mutableStateOf(settings.protectedVideoDownloads) }
    var protectAudio by remember { mutableStateOf(settings.protectedAudioDownloads) }

    var dontAskLocationAgain by remember { mutableStateOf(false) }
    var dontAskFormatQualityAgain by remember { mutableStateOf(false) }

    val availableQualities = remember(resolvedInfo) {
        val dynamic = resolvedInfo?.distinctVideoQualities().orEmpty()
        dynamic.ifEmpty { FALLBACK_VIDEO_QUALITIES }
    }

    LaunchedEffect(availableQualities) {
        if (availableQualities.none { it.height == selectedHeight }) {
            val bestMatch = availableQualities.firstOrNull { it.height <= settings.defaultVideoQuality }
                ?: availableQualities.first()
            selectedHeight = bestMatch.height
        }
    }

    val canShowBoth = isBatch || resolvedInfo == null ||
        (resolvedInfo!!.hasVideoStreams && resolvedInfo!!.hasAudioStreams)
    val availableModes = if (canShowBoth) {
        listOf(DownloadMode.VIDEO, DownloadMode.AUDIO, DownloadMode.BOTH)
    } else if (resolvedInfo?.hasVideoStreams == true) {
        listOf(DownloadMode.VIDEO, DownloadMode.AUDIO)
    } else {
        listOf(DownloadMode.AUDIO)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 78.dp, height = 52.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isBatch) {
                            strings.downloadSheetBatchTitle(batchItems!!.size)
                        } else {
                            strings.downloadSheetTitle
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = resolvedInfo?.title ?: item.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (resolving) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }

            if (!locationOnlyMode) {
                // Mode selector: Video / Audio / Both
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    availableModes.forEachIndexed { idx, mode ->
                        val label = when (mode) {
                            DownloadMode.VIDEO -> strings.downloadModeVideo
                            DownloadMode.AUDIO -> strings.downloadModeAudio
                            DownloadMode.BOTH -> strings.downloadModeBoth
                        }
                        val icon = when (mode) {
                            DownloadMode.VIDEO -> Icons.Rounded.Videocam
                            DownloadMode.AUDIO -> Icons.Rounded.Audiotrack
                            DownloadMode.BOTH -> Icons.Rounded.LibraryMusic
                        }
                        SegmentedButton(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = availableModes.size
                            ),
                            icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        ) {
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (selectedMode == DownloadMode.VIDEO || selectedMode == DownloadMode.BOTH) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = strings.videoSettingsHeader,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )

                            Text(
                                text = strings.resolutionLabel,
                                style = MaterialTheme.typography.labelMedium
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                availableQualities.forEach { q ->
                                    val sizeTag = UrlParser.formatFileSize(q.filesizeBytes)
                                    val label = if (sizeTag.isNotEmpty()) "${q.label} • $sizeTag" else q.label
                                    FilterChip(
                                        selected = selectedHeight == q.height,
                                        onClick = { selectedHeight = q.height },
                                        label = { Text(label) }
                                    )
                                }
                            }

                            Text(
                                text = strings.containerLabel,
                                style = MaterialTheme.typography.labelMedium
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                VideoContainer.entries.forEach { cont ->
                                    FilterChip(
                                        selected = selectedContainer == cont,
                                        onClick = { selectedContainer = cont },
                                        label = { Text(cont.ext.uppercase()) }
                                    )
                                }
                            }

                            SheetCheckboxRow(
                                checked = embedSubs,
                                onCheckedChange = { embedSubs = it },
                                label = strings.embedSubsLabel
                            )
                            SheetCheckboxRow(
                                checked = protectVideo,
                                onCheckedChange = { protectVideo = it },
                                label = strings.protectVideoDownloadCheck
                            )
                        }
                    }
                }

                if (selectedMode == DownloadMode.AUDIO || selectedMode == DownloadMode.BOTH) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = strings.audioSettingsHeader,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )

                            Text(
                                text = strings.audioFormatLabel,
                                style = MaterialTheme.typography.labelMedium
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AudioFormat.entries.forEach { fmt ->
                                    FilterChip(
                                        selected = selectedAudioFormat == fmt,
                                        onClick = { selectedAudioFormat = fmt },
                                        label = { Text(fmt.ext.uppercase()) }
                                    )
                                }
                            }

                            Text(
                                text = strings.audioBitrateLabel,
                                style = MaterialTheme.typography.labelMedium
                            )
                            if (!selectedAudioFormat.supportsBitrate) {
                                Text(
                                    text = strings.losslessLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AUDIO_BITRATES.forEach { br ->
                                        FilterChip(
                                            selected = selectedBitrate == br,
                                            onClick = { selectedBitrate = br },
                                            label = { Text("$br kbps") }
                                        )
                                    }
                                }
                            }

                            SheetCheckboxRow(
                                checked = protectAudio,
                                onCheckedChange = { protectAudio = it },
                                label = strings.protectMusicDownloadCheck
                            )
                        }
                    }
                }

                // Shared Metadata / Audio track / SponsorBlock options
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SheetCheckboxRow(
                        checked = embedMetadata,
                        onCheckedChange = { embedMetadata = it },
                        label = strings.embedMetadataLabel
                    )
                    SheetCheckboxRow(
                        checked = embedThumbnail,
                        onCheckedChange = { embedThumbnail = it },
                        label = strings.embedThumbnailLabel
                    )
                    SheetCheckboxRow(
                        checked = downloadLyrics,
                        onCheckedChange = { downloadLyrics = it },
                        label = strings.downloadLyricsLabel
                    )
                    if (settings.sponsorBlockEnabled) {
                        SheetCheckboxRow(
                            checked = useSponsorBlock,
                            onCheckedChange = { useSponsorBlock = it },
                            label = strings.sponsorBlockCutDownloadLabel
                        )
                    }
                }

                val tracks = resolvedInfo?.audioTracks.orEmpty()
                if (tracks.size > 1) {
                    Text(
                        text = strings.audioTrackLanguageLabel,
                        style = MaterialTheme.typography.labelMedium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedAudioLang == null,
                            onClick = { selectedAudioLang = null },
                            label = { Text(strings.audioTrackAuto) }
                        )
                        tracks.forEach { tr ->
                            FilterChip(
                                selected = selectedAudioLang == tr.language,
                                onClick = { selectedAudioLang = tr.language },
                                label = { Text(tr.label) }
                            )
                        }
                    }
                }

                if (!isBatch) {
                    OutlinedTextField(
                        value = customFileName,
                        onValueChange = { customFileName = it },
                        label = { Text(strings.customFileNameLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            HorizontalDivider()

            // Location picker + "Don't ask again" toggles
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val isAllProtected = when (selectedMode) {
                            DownloadMode.VIDEO -> protectVideo
                            DownloadMode.AUDIO -> protectAudio
                            DownloadMode.BOTH -> protectVideo && protectAudio
                        }
                        val locationSummary = when {
                            isAllProtected -> strings.protectedStorageLocationLabel
                            settings.downloadTreeUri.isNullOrBlank() -> strings.defaultPublicFoldersLabel
                            else -> settings.downloadFolderName
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.downloadLocationLabel,
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = locationSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = onPickFolder) {
                            Icon(
                                Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(strings.chooseFolderBtn)
                        }
                    }

                    if (settings.askDownloadLocation) {
                        SheetCheckboxRow(
                            checked = dontAskLocationAgain,
                            onCheckedChange = { dontAskLocationAgain = it },
                            label = strings.dontAskLocationAgain
                        )
                    }
                    if (!locationOnlyMode && settings.askFormatQuality) {
                        SheetCheckboxRow(
                            checked = dontAskFormatQualityAgain,
                            onCheckedChange = { dontAskFormatQualityAgain = it },
                            label = strings.dontAskFormatQualityAgain
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val enrichedItem = resolvedInfo?.let { info ->
                        item.copy(
                            title = item.title.ifBlank { info.title },
                            author = item.author.ifBlank { info.author },
                            album = item.album ?: info.album,
                            durationSeconds = item.durationSeconds ?: info.durationSeconds,
                            thumbnailUrl = item.thumbnailUrl.ifBlank { info.thumbnailUrl },
                            counterpartVideoId = item.counterpartVideoId ?: info.counterpartVideoId,
                            counterpartAudioId = item.counterpartAudioId ?: info.counterpartAudioId
                        )
                    } ?: item
                    val config = DownloadRequestConfig(
                        item = enrichedItem,
                        mode = selectedMode,
                        videoContainer = selectedContainer,
                        videoHeight = selectedHeight,
                        audioFormat = selectedAudioFormat,
                        audioBitrate = selectedBitrate,
                        embedMetadata = embedMetadata,
                        embedThumbnail = embedThumbnail,
                        embedSubs = embedSubs,
                        audioLanguage = selectedAudioLang,
                        customFileName = customFileName.trim().takeIf { it.isNotEmpty() },
                        sponsorBlockEnabled = useSponsorBlock,
                        sponsorBlockCategories = settings.sponsorBlockCategories,
                        sponsorBlockAccurateCut = settings.sponsorBlockAccurateCut,
                        treeUri = settings.downloadTreeUri,
                        folderDisplayName = settings.downloadFolderName,
                        concurrentFragments = settings.concurrentFragments,
                        downloadLyrics = downloadLyrics,
                        protectVideo = protectVideo,
                        protectAudio = protectAudio
                    )
                    onConfirm(config, dontAskLocationAgain, dontAskFormatQualityAgain)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (selectedMode == DownloadMode.BOTH) {
                        strings.startBothDownloadsBtn
                    } else {
                        strings.startDownloadBtn
                    },
                    style = MaterialTheme.typography.titleSmall
                )
            }
        }
    }
}

@Composable
private fun SheetCheckboxRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 2.dp)
        )
    }
}
