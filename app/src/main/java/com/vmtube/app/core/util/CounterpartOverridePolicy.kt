package com.vmtube.app.core.util

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.CounterpartOverride
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.data.network.CounterpartMatch

/**
 * Pure domain rules for manual Audio <-> Video counterpart overrides:
 * applying overrides, protecting manual links from automatic matching,
 * building reciprocal links, resetting one side, and preparing manual queries.
 */
object CounterpartOverridePolicy {

    fun applyOverride(item: MediaItem, override: CounterpartOverride?): MediaItem {
        if (override == null || override.isEmpty) return item
        val nextAudioId = if (override.hasAudioOverride) override.audioId else item.counterpartAudioId
        val nextAudioThumb = if (override.hasAudioOverride) {
            CounterpartMatcher.normalizeHighResThumbnail(
                override.audioThumbnailUrl.orEmpty(),
                override.audioId.orEmpty()
            )
        } else {
            item.counterpartAudioThumbnailUrl
        }
        val nextVideoId = if (override.hasVideoOverride) override.videoId else item.counterpartVideoId
        val nextVideoThumb = if (override.hasVideoOverride) {
            CounterpartMatcher.normalizeHighResThumbnail(
                override.videoThumbnailUrl.orEmpty(),
                override.videoId.orEmpty()
            )
        } else {
            item.counterpartVideoThumbnailUrl
        }
        val nextAlbum = if (override.hasAudioOverride) {
            CounterpartMatcher.sanitizeAlbumName(override.album)
                ?: CounterpartMatcher.sanitizeAlbumName(item.album)
        } else {
            CounterpartMatcher.sanitizeAlbumName(item.album)
        }
        return item.copy(
            album = nextAlbum,
            counterpartAudioId = nextAudioId,
            counterpartAudioThumbnailUrl = nextAudioThumb,
            counterpartVideoId = nextVideoId,
            counterpartVideoThumbnailUrl = nextVideoThumb
        )
    }

    fun mergeAutomaticMatch(
        item: MediaItem,
        match: CounterpartMatch?,
        override: CounterpartOverride?
    ): MediaItem {
        val hasAudioLock = override?.hasAudioOverride == true
        val hasVideoLock = override?.hasVideoOverride == true

        val resolvedAudioId = if (hasAudioLock) {
            override?.audioId
        } else {
            item.counterpartAudioId ?: match?.audioId
        }
        val resolvedAudioThumb = if (hasAudioLock) {
            CounterpartMatcher.normalizeHighResThumbnail(
                override?.audioThumbnailUrl.orEmpty(),
                override?.audioId.orEmpty()
            )
        } else {
            item.counterpartAudioThumbnailUrl ?: match?.audioThumbnailUrl
        }

        val resolvedVideoId = if (hasVideoLock) {
            override?.videoId
        } else {
            item.counterpartVideoId ?: match?.videoId
        }
        val resolvedVideoThumb = if (hasVideoLock) {
            CounterpartMatcher.normalizeHighResThumbnail(
                override?.videoThumbnailUrl.orEmpty(),
                override?.videoId.orEmpty()
            )
        } else {
            item.counterpartVideoThumbnailUrl ?: match?.videoThumbnailUrl
        }

        val resolvedAlbum = CounterpartMatcher.sanitizeAlbumName(override?.album)
            ?: CounterpartMatcher.sanitizeAlbumName(item.album)
            ?: CounterpartMatcher.sanitizeAlbumName(match?.album)

        return item.copy(
            album = resolvedAlbum,
            counterpartAudioId = resolvedAudioId,
            counterpartAudioThumbnailUrl = resolvedAudioThumb,
            counterpartVideoId = resolvedVideoId,
            counterpartVideoThumbnailUrl = resolvedVideoThumb
        )
    }

    fun buildUpdatedOverride(
        existing: CounterpartOverride?,
        mediaId: String,
        targetMode: PlaybackMode,
        candidate: MediaItem,
        nowMs: Long = System.currentTimeMillis()
    ): CounterpartOverride {
        val normalizedThumb = CounterpartMatcher.normalizeHighResThumbnail(candidate.thumbnailUrl, candidate.id)
        return when (targetMode) {
            PlaybackMode.AUDIO -> CounterpartOverride(
                mediaId = mediaId,
                audioId = candidate.id,
                audioThumbnailUrl = normalizedThumb,
                videoId = existing?.videoId,
                videoThumbnailUrl = existing?.videoThumbnailUrl,
                album = CounterpartMatcher.sanitizeAlbumName(candidate.album) ?: existing?.album,
                updatedAt = nowMs
            )
            PlaybackMode.VIDEO -> CounterpartOverride(
                mediaId = mediaId,
                audioId = existing?.audioId,
                audioThumbnailUrl = existing?.audioThumbnailUrl,
                videoId = candidate.id,
                videoThumbnailUrl = normalizedThumb,
                album = existing?.album,
                updatedAt = nowMs
            )
        }
    }

    fun buildReciprocalOverrideIfEligible(
        sourceItem: MediaItem,
        targetMode: PlaybackMode,
        candidate: MediaItem,
        existingOnCandidate: CounterpartOverride?,
        nowMs: Long = System.currentTimeMillis()
    ): CounterpartOverride? {
        if (candidate.id.isBlank() || candidate.id == sourceItem.id) return null
        return when (targetMode) {
            PlaybackMode.VIDEO -> {
                if (existingOnCandidate?.hasAudioOverride == true) return null
                val sourceAudioId = sourceItem.counterpartAudioId?.takeIf { it.isNotBlank() }
                    ?: sourceItem.id.takeIf {
                        sourceItem.mediaKind == MediaKind.SONG || sourceItem.contentMode == ContentMode.YOUTUBE_MUSIC
                    }
                    ?: return null
                if (sourceAudioId == candidate.id) return null
                val rawAudioThumb = sourceItem.counterpartAudioThumbnailUrl?.takeIf { it.isNotBlank() }
                    ?: sourceItem.thumbnailUrl
                CounterpartOverride(
                    mediaId = candidate.id,
                    audioId = sourceAudioId,
                    audioThumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(rawAudioThumb, sourceAudioId),
                    videoId = existingOnCandidate?.videoId,
                    videoThumbnailUrl = existingOnCandidate?.videoThumbnailUrl,
                    album = CounterpartMatcher.sanitizeAlbumName(sourceItem.album) ?: existingOnCandidate?.album,
                    updatedAt = nowMs
                )
            }
            PlaybackMode.AUDIO -> {
                if (existingOnCandidate?.hasVideoOverride == true) return null
                val sourceVideoId = sourceItem.counterpartVideoId?.takeIf { it.isNotBlank() }
                    ?: sourceItem.id.takeIf {
                        sourceItem.mediaKind == MediaKind.VIDEO || sourceItem.contentMode == ContentMode.YOUTUBE
                    }
                    ?: return null
                if (sourceVideoId == candidate.id) return null
                val rawVideoThumb = sourceItem.counterpartVideoThumbnailUrl?.takeIf { it.isNotBlank() }
                    ?: sourceItem.thumbnailUrl
                CounterpartOverride(
                    mediaId = candidate.id,
                    audioId = existingOnCandidate?.audioId,
                    audioThumbnailUrl = existingOnCandidate?.audioThumbnailUrl,
                    videoId = sourceVideoId,
                    videoThumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(rawVideoThumb, sourceVideoId),
                    album = existingOnCandidate?.album,
                    updatedAt = nowMs
                )
            }
        }
    }

    fun clearOverrideSide(
        existing: CounterpartOverride?,
        targetMode: PlaybackMode?,
        nowMs: Long = System.currentTimeMillis()
    ): CounterpartOverride? {
        if (existing == null || targetMode == null) return null
        val cleared = when (targetMode) {
            PlaybackMode.AUDIO -> existing.copy(
                audioId = null,
                audioThumbnailUrl = null,
                album = null,
                updatedAt = nowMs
            )
            PlaybackMode.VIDEO -> existing.copy(
                videoId = null,
                videoThumbnailUrl = null,
                updatedAt = nowMs
            )
        }
        return cleared.takeUnless { it.isEmpty }
    }

    fun clearItemSideForReset(item: MediaItem, targetMode: PlaybackMode): MediaItem {
        return when (targetMode) {
            PlaybackMode.AUDIO -> item.copy(
                counterpartAudioId = null,
                counterpartAudioThumbnailUrl = null
            )
            PlaybackMode.VIDEO -> item.copy(
                counterpartVideoId = null,
                counterpartVideoThumbnailUrl = null
            )
        }
    }

    fun buildManualSearchQuery(item: MediaItem, targetMode: PlaybackMode): String {
        val cleaned = CounterpartMatcher.buildSongSearchQuery(item.title, item.author).trim()
        if (cleaned.isNotBlank()) return cleaned
        return listOf(item.title.trim(), item.author.trim())
            .filter { it.isNotBlank() && it != item.id }
            .joinToString(" ")
    }

    fun activeTargetIdForMode(item: MediaItem, targetMode: PlaybackMode): String {
        return when (targetMode) {
            PlaybackMode.AUDIO -> item.counterpartAudioId?.takeIf { it.isNotBlank() } ?: item.id
            PlaybackMode.VIDEO -> item.counterpartVideoId?.takeIf { it.isNotBlank() } ?: item.id
        }
    }

    fun shouldAllowAutoAudioUpgrade(override: CounterpartOverride?): Boolean {
        return override?.hasAudioOverride != true
    }

    fun shouldAllowAutoVideoUpgrade(override: CounterpartOverride?): Boolean {
        return override?.hasVideoOverride != true
    }
}
