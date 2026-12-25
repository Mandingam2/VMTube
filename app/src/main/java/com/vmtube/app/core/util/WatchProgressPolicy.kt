package com.vmtube.app.core.util

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.VideoWatchProgress

data class VideoResumeDecision(
    val startPositionMs: Long,
    val resumePromptPositionMs: Long?
)

object WatchProgressPolicy {

    const val MIN_TRACK_POSITION_MS = 3_000L
    const val MIN_RESUME_POSITION_MS = 5_000L
    const val COMPLETION_FRACTION = 0.95f
    const val COMPLETION_REMAINING_LONG_MS = 10_000L
    const val COMPLETION_REMAINING_SHORT_MS = 5_000L
    const val MIN_BAR_DISPLAY_FRACTION = 0.02f

    fun isVideoProgressEligible(item: MediaItem, playbackMode: PlaybackMode): Boolean {
        if (item.isPlaylist || item.id.isBlank()) return false
        return playbackMode == PlaybackMode.VIDEO ||
            (item.contentMode == ContentMode.YOUTUBE && item.mediaKind != MediaKind.SONG)
    }

    fun isNearEnd(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L) return false
        val clamped = positionMs.coerceIn(0L, durationMs)
        val fraction = clamped.toFloat() / durationMs.toFloat()
        val remaining = durationMs - clamped
        val nearEndWindow = when {
            durationMs >= 60_000L -> COMPLETION_REMAINING_LONG_MS
            durationMs >= 15_000L -> COMPLETION_REMAINING_SHORT_MS
            else -> 0L
        }
        return fraction >= COMPLETION_FRACTION || (nearEndWindow > 0L && remaining <= nearEndWindow)
    }

    fun resolveProgressBarFraction(
        local: VideoWatchProgress?,
        remoteWatchedPercentHint: Int? = null,
        isPlaylist: Boolean = false
    ): Float? {
        if (isPlaylist) return null
        if (local != null) {
            if (local.completed) return 1f
            if (local.durationMs <= 0L) return null
            if (isNearEnd(local.positionMs, local.durationMs)) return 1f
            if (local.positionMs < MIN_TRACK_POSITION_MS) return null
            return (local.positionMs.toFloat() / local.durationMs.toFloat())
                .coerceIn(MIN_BAR_DISPLAY_FRACTION, 1f)
        }
        if (remoteWatchedPercentHint != null && remoteWatchedPercentHint > 0) {
            if (remoteWatchedPercentHint >= 95) return 1f
            return (remoteWatchedPercentHint.toFloat() / 100f)
                .coerceIn(MIN_BAR_DISPLAY_FRACTION, 1f)
        }
        return null
    }

    fun resolveResumePositionMs(
        local: VideoWatchProgress?,
        remoteWatchedPercentHint: Int?,
        itemDurationSeconds: Long?,
        explicitStartPositionMs: Long,
        isVideoEligible: Boolean
    ): Long {
        if (explicitStartPositionMs > 0L) return explicitStartPositionMs
        if (!isVideoEligible) return 0L
        if (local != null) {
            if (local.completed) return 0L
            val durMs = local.durationMs.takeIf { it > 0L } ?: ((itemDurationSeconds ?: 0L) * 1000L)
            if (durMs > 0L && isNearEnd(local.positionMs, durMs)) return 0L
            if (local.positionMs < MIN_RESUME_POSITION_MS) return 0L
            return local.positionMs.coerceAtLeast(0L)
        }
        if (remoteWatchedPercentHint != null && remoteWatchedPercentHint in 1..94) {
            val durMs = (itemDurationSeconds ?: 0L) * 1000L
            if (durMs <= 0L) return 0L
            val approxPos = (durMs * remoteWatchedPercentHint) / 100L
            if (isNearEnd(approxPos, durMs) || approxPos < MIN_RESUME_POSITION_MS) return 0L
            return approxPos
        }
        return 0L
    }

    fun resolveStartAndPromptPosition(
        local: VideoWatchProgress?,
        remoteWatchedPercentHint: Int?,
        itemDurationSeconds: Long?,
        explicitStartPositionMs: Long,
        isVideoEligible: Boolean,
        useSavedProgress: Boolean,
        deferSavedProgressToPrompt: Boolean
    ): VideoResumeDecision {
        if (explicitStartPositionMs > 0L) {
            return VideoResumeDecision(explicitStartPositionMs, null)
        }
        if (!useSavedProgress) {
            return VideoResumeDecision(0L, null)
        }
        val savedResumeMs = resolveResumePositionMs(
            local = local,
            remoteWatchedPercentHint = remoteWatchedPercentHint,
            itemDurationSeconds = itemDurationSeconds,
            explicitStartPositionMs = 0L,
            isVideoEligible = isVideoEligible
        )
        if (savedResumeMs <= 0L) {
            return VideoResumeDecision(0L, null)
        }
        return if (deferSavedProgressToPrompt) {
            VideoResumeDecision(startPositionMs = 0L, resumePromptPositionMs = savedResumeMs)
        } else {
            VideoResumeDecision(startPositionMs = savedResumeMs, resumePromptPositionMs = null)
        }
    }

    fun buildUpdatedRecord(
        mediaId: String,
        positionMs: Long,
        durationMs: Long,
        forceCompleted: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): VideoWatchProgress? {
        if (mediaId.isBlank()) return null
        if (forceCompleted) {
            val safeDur = durationMs.coerceAtLeast(positionMs).coerceAtLeast(1L)
            return VideoWatchProgress(
                mediaId = mediaId,
                positionMs = safeDur,
                durationMs = safeDur,
                completed = true,
                updatedAt = nowMs
            )
        }
        if (durationMs <= 0L) return null
        val clamped = positionMs.coerceIn(0L, durationMs)
        val nearEnd = isNearEnd(clamped, durationMs)
        if (!nearEnd && clamped < MIN_TRACK_POSITION_MS) return null
        return VideoWatchProgress(
            mediaId = mediaId,
            positionMs = if (nearEnd) durationMs else clamped,
            durationMs = durationMs,
            completed = nearEnd,
            updatedAt = nowMs
        )
    }
}
