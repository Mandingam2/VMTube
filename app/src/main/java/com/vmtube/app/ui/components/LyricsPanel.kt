@file:OptIn(ExperimentalMaterial3Api::class)

package com.vmtube.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.LyricLine
import com.vmtube.app.core.model.LyricsCandidate
import com.vmtube.app.core.model.LyricsSyncType
import com.vmtube.app.core.model.SyncedLyrics
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.ui.theme.SuccessGreen
import com.vmtube.cast.protocol.CastTransitionMath

@Composable
fun LyricsPanel(
    trackId: String = "",
    trackTitle: String,
    trackAuthor: String,
    lyrics: SyncedLyrics?,
    isLoading: Boolean,
    candidates: List<LyricsCandidate>,
    isLoadingCandidates: Boolean,
    showRomaji: Boolean,
    positionMs: Long,
    onToggleRomaji: () -> Unit,
    onSaveOffline: () -> Unit,
    onDeleteOffline: () -> Unit,
    onRetry: () -> Unit,
    onLoadCandidates: (String?) -> Unit,
    onSelectCandidate: (LyricsCandidate) -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val listState = rememberLazyListState()
    var lastScrolledLyricsKey by remember { mutableStateOf<Any?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showSourceSheet by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxSize(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar with clickable provider picker pill, Romaji switch & Offline Save/Delete actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val pillText = if (lyrics != null) {
                        val syncLabel = when (lyrics.syncType) {
                            LyricsSyncType.SYLLABLE -> strings.lyricsSyncSyllable
                            LyricsSyncType.WORD -> strings.lyricsSyncWord
                            LyricsSyncType.LINE -> strings.lyricsSyncLine
                            LyricsSyncType.PLAIN -> strings.lyricsSyncPlain
                        }
                        "${lyrics.source} • $syncLabel"
                    } else {
                        strings.lyricsChooseSourceBtn
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                showSourceSheet = true
                                if (candidates.isEmpty() && !isLoadingCandidates) {
                                    onLoadCandidates(null)
                                }
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                        ) {
                            Text(
                                text = pillText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = strings.lyricsSelectSourceTitle,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (lyrics?.hasJapanese == true) {
                        FilterChip(
                            selected = showRomaji,
                            onClick = onToggleRomaji,
                            label = {
                                Text(
                                    text = strings.lyricsRomajiToggle,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                    if (lyrics != null) {
                        if (lyrics.isOfflineSaved) {
                            Icon(
                                imageVector = Icons.Rounded.OfflinePin,
                                contentDescription = strings.lyricsSavedOffline,
                                tint = SuccessGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            IconButton(
                                onClick = { showDeleteConfirm = true },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = strings.lyricsDeleteOffline,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            IconButton(onClick = onSaveOffline, modifier = Modifier.size(34.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = strings.lyricsSaveOffline,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            when {
                isLoading && lyrics == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = strings.lyricsLoading,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                lyrics == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = strings.lyricsUnavailable,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onRetry) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(strings.retryBtn)
                                }
                                OutlinedButton(
                                    onClick = {
                                        showSourceSheet = true
                                        onLoadCandidates(null)
                                    }
                                ) {
                                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(strings.searchBtn)
                                }
                            }
                        }
                    }
                }
                else -> {
                    val isPlain = lyrics.syncType == LyricsSyncType.PLAIN ||
                        (lyrics.lines.size > 1 && lyrics.lines.all { it.startMs <= 0L })
                    val activeIndex = remember(lyrics, isPlain, positionMs) {
                        if (isPlain) {
                            -1
                        } else {
                            lyrics.lines.indexOfFirst { positionMs in it.startMs..it.endMs }
                                .takeIf { it >= 0 }
                                ?: lyrics.lines.indexOfLast { it.startMs <= positionMs }
                        }
                    }
                    val firstLineText = lyrics.lines.firstOrNull()?.text
                    val lyricsKey = remember(
                        trackId,
                        lyrics.mediaId,
                        lyrics.source,
                        lyrics.syncType,
                        lyrics.lines.size,
                        firstLineText
                    ) {
                        listOf(
                            trackId,
                            lyrics.mediaId,
                            lyrics.source,
                            lyrics.syncType,
                            lyrics.lines.size,
                            firstLineText
                        )
                    }

                    LaunchedEffect(lyricsKey, activeIndex) {
                        val lyricsChanged = lastScrolledLyricsKey != lyricsKey
                        lastScrolledLyricsKey = lyricsKey
                        val target = CastTransitionMath.computeLyricScrollTargetIndex(activeIndex, isPlain)
                        if (isPlain) {
                            if (lyricsChanged) {
                                listState.scrollToItem(0)
                            }
                        } else if (lyricsChanged) {
                            listState.scrollToItem(target)
                        } else {
                            listState.animateScrollToItem(target)
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        itemsIndexed(lyrics.lines) { idx, line ->
                            val isActive = !isPlain && idx == activeIndex
                            val isPast = !isPlain && activeIndex > idx
                            KaraokeLyricLineRow(
                                line = line,
                                isActive = isActive,
                                isPast = isPast,
                                showSyllableTiming = !isPlain && (
                                    lyrics.syncType == LyricsSyncType.SYLLABLE ||
                                        lyrics.syncType == LyricsSyncType.WORD
                                    ),
                                showRomaji = showRomaji && lyrics.hasJapanese,
                                positionMs = positionMs,
                                onClick = {
                                    if (!isPlain && line.startMs >= 0L) {
                                        onSeekTo(line.startMs)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(strings.lyricsDeleteConfirmTitle) },
            text = { Text(strings.lyricsDeleteConfirmBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteOffline()
                    }
                ) {
                    Text(strings.deleteFilesBtn, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(strings.cancelBtn)
                }
            }
        )
    }

    if (showSourceSheet) {
        val keyboard = LocalSoftwareKeyboardController.current
        var searchQuery by remember(trackTitle, trackAuthor) {
            mutableStateOf(
                listOf(trackTitle.trim(), trackAuthor.trim())
                    .filter { it.isNotBlank() }
                    .joinToString(" - ")
            )
        }

        ModalBottomSheet(onDismissRequest = { showSourceSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.lyricsSelectSourceTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = { onLoadCandidates(null) },
                        enabled = !isLoadingCandidates
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = strings.refreshBtn)
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(strings.lyricsSearchHint) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                keyboard?.hide()
                                onLoadCandidates(searchQuery)
                            },
                            enabled = searchQuery.isNotBlank() && !isLoadingCandidates
                        ) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = strings.searchBtn,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboard?.hide()
                            onLoadCandidates(searchQuery)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                when {
                    isLoadingCandidates -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = strings.lyricsSearchingAll,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    candidates.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.lyricsNoCandidates,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        val activeFirstLine = lyrics?.lines?.firstOrNull()?.text.orEmpty()
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 20.dp)
                        ) {
                            items(candidates, key = { it.id }) { candidate ->
                                val candFirstLine = candidate.lyrics.lines.firstOrNull()?.text.orEmpty()
                                val isSelected = lyrics != null &&
                                    lyrics.source == candidate.lyrics.source &&
                                    lyrics.syncType == candidate.lyrics.syncType &&
                                    activeFirstLine == candFirstLine
                                val syncLabel = when (candidate.lyrics.syncType) {
                                    LyricsSyncType.SYLLABLE -> strings.lyricsSyncSyllable
                                    LyricsSyncType.WORD -> strings.lyricsSyncWord
                                    LyricsSyncType.LINE -> strings.lyricsSyncLine
                                    LyricsSyncType.PLAIN -> strings.lyricsSyncPlain
                                }
                                val preview = candidate.lyrics.lines
                                    .map { it.text.trim() }
                                    .filter { it.isNotEmpty() }
                                    .take(2)
                                    .joinToString("\n")

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                    },
                                    border = if (isSelected) {
                                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                    } else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            onSelectCandidate(candidate)
                                            showSourceSheet = false
                                        }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(
                                                    text = candidate.provider,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = when (candidate.lyrics.syncType) {
                                                        LyricsSyncType.SYLLABLE -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                                        LyricsSyncType.WORD -> MaterialTheme.colorScheme.tertiaryContainer
                                                        LyricsSyncType.LINE -> MaterialTheme.colorScheme.secondaryContainer
                                                        LyricsSyncType.PLAIN -> MaterialTheme.colorScheme.surfaceVariant
                                                    }
                                                ) {
                                                    Text(
                                                        text = syncLabel,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = when (candidate.lyrics.syncType) {
                                                            LyricsSyncType.SYLLABLE -> MaterialTheme.colorScheme.primary
                                                            LyricsSyncType.WORD -> MaterialTheme.colorScheme.onTertiaryContainer
                                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                                candidate.durationSec?.takeIf { it > 0 }?.let { sec ->
                                                    Text(
                                                        text = UrlParser.formatDuration(sec),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            if (isSelected) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        val metaLine = listOfNotNull(
                                            candidate.matchedTitle.takeIf { it.isNotBlank() },
                                            candidate.matchedArtist.takeIf { it.isNotBlank() }
                                        ).joinToString(" • ")
                                        if (metaLine.isNotBlank()) {
                                            Text(
                                                text = metaLine,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (preview.isNotBlank()) {
                                            Text(
                                                text = preview,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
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
    }
}

@Composable
private fun KaraokeLyricLineRow(
    line: LyricLine,
    isActive: Boolean,
    isPast: Boolean,
    showSyllableTiming: Boolean,
    showRomaji: Boolean,
    positionMs: Long,
    onClick: () -> Unit
) {
    val baseTextColor = MaterialTheme.colorScheme.onSurface
    val primaryColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (isActive && showSyllableTiming && line.syllables.isNotEmpty()) {
            val activeBright = baseTextColor
            val upcomingDim = baseTextColor.copy(alpha = 0.36f)
            val annotated = buildAnnotatedString {
                for (syl in line.syllables) {
                    val dur = (syl.endMs - syl.startMs).coerceAtLeast(1L)
                    val frac = ((positionMs - syl.startMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    val color = lerp(upcomingDim, activeBright, frac)
                    val weight = if (frac > 0.15f) FontWeight.ExtraBold else FontWeight.SemiBold
                    pushStyle(SpanStyle(color = color, fontWeight = weight))
                    append(syl.text)
                    pop()
                }
            }
            Text(
                text = annotated,
                fontSize = 21.sp,
                lineHeight = 28.sp
            )
        } else {
            val color: Color = when {
                isActive -> baseTextColor
                isPast -> baseTextColor.copy(alpha = 0.42f)
                else -> baseTextColor.copy(alpha = 0.62f)
            }
            Text(
                text = line.text,
                fontSize = if (isActive) 21.sp else 17.sp,
                lineHeight = if (isActive) 28.sp else 23.sp,
                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = color
            )
        }

        if (showRomaji) {
            val hasSyllableRomaji = isActive && showSyllableTiming && line.syllables.any { !it.romaji.isNullOrBlank() }
            if (hasSyllableRomaji) {
                val romaBright = primaryColor
                val romaDim = primaryColor.copy(alpha = 0.38f)
                val romaAnnotated = buildAnnotatedString {
                    for (syl in line.syllables) {
                        val txt = syl.romaji?.takeIf { it.isNotBlank() } ?: (syl.text + " ")
                        val dur = (syl.endMs - syl.startMs).coerceAtLeast(1L)
                        val frac = ((positionMs - syl.startMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                        val color = lerp(romaDim, romaBright, frac)
                        val weight = if (frac > 0.15f) FontWeight.Bold else FontWeight.Medium
                        pushStyle(SpanStyle(color = color, fontWeight = weight))
                        append(txt)
                        pop()
                    }
                }
                Text(
                    text = romaAnnotated,
                    style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 20.sp
                )
            } else if (!line.romaji.isNullOrBlank()) {
                Text(
                    text = line.romaji,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isActive) primaryColor else baseTextColor.copy(alpha = if (isPast) 0.36f else 0.52f)
                )
            }
        }
    }
}
