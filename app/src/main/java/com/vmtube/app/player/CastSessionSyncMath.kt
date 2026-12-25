package com.vmtube.app.player

import androidx.media3.common.Player
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class CastSessionSnapshot(
    val isCastActive: Boolean,
    val overrideMode: SessionOverrideMode = if (isCastActive) SessionOverrideMode.CAST else SessionOverrideMode.NONE,
    val trackId: String?,
    val playbackState: Int,
    val playWhenReady: Boolean,
    val isPlaying: Boolean,
    val durationMs: Long,
    val playbackSpeed: Float,
    val deviceVolumePercent: Int,
    val canSkipNext: Boolean,
    val canSkipPrevious: Boolean,
    val hasPreviousTrackItem: Boolean
)

object CastSessionSyncMath {
    fun computeCastPlaybackState(
        hasItem: Boolean,
        isBuffering: Boolean,
        isLoadingStream: Boolean
    ): Int = when {
        !hasItem -> Player.STATE_IDLE
        isBuffering || isLoadingStream -> Player.STATE_BUFFERING
        else -> Player.STATE_READY
    }

    fun computeCastPlayWhenReady(
        hasItem: Boolean,
        isPlaying: Boolean,
        hasUserStartedPlayback: Boolean,
        isBuffering: Boolean,
        isLoadingStream: Boolean,
        isAutoPlayPending: Boolean = false
    ): Boolean {
        if (!hasItem) return false
        return isPlaying ||
            (isAutoPlayPending && isLoadingStream) ||
            (hasUserStartedPlayback && (isBuffering || isLoadingStream))
    }

    fun interpolatePositionMs(
        anchorPositionMs: Long,
        anchorElapsedRealtimeMs: Long,
        nowElapsedRealtimeMs: Long,
        isPlaying: Boolean,
        playbackSpeed: Float,
        durationMs: Long
    ): Long {
        val base = anchorPositionMs.coerceAtLeast(0L)
        val raw = if (!isPlaying) {
            base
        } else {
            val dt = (nowElapsedRealtimeMs - anchorElapsedRealtimeMs).coerceAtLeast(0L)
            val safeSpeed = playbackSpeed.coerceIn(0.25f, 2.5f).toDouble()
            base + (dt.toDouble() * safeSpeed).roundToLong()
        }
        return if (durationMs > 0L) raw.coerceIn(0L, durationMs) else raw.coerceAtLeast(0L)
    }

    fun shouldEmitPositionDiscontinuity(
        expectedPositionMs: Long,
        incomingPositionMs: Long,
        thresholdMs: Long = 2_000L
    ): Boolean = abs(incomingPositionMs - expectedPositionMs) > thresholdMs

    fun tvVolumeToPercent(volume: Float): Int =
        (volume.coerceIn(0f, 1f) * 100f).roundToInt().coerceIn(0, 100)

    fun percentToTvVolume(percent: Int): Float =
        (percent.coerceIn(0, 100) / 100f).coerceIn(0f, 1f)
}
