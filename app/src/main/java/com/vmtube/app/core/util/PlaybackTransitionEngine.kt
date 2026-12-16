package com.vmtube.app.core.util

import androidx.media3.common.Player
import com.vmtube.app.core.model.PlaybackMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure policy, timing, and equal-power crossfade math utilities for automatic
 * next-item preloading and smooth Spotify/Deezer-style audio transitions.
 */
object PlaybackTransitionEngine {

    val PRELOAD_OPTIONS_SECONDS = listOf(0, 15, 30, 45, 60)
    const val DEFAULT_PRELOAD_SECONDS = 15

    const val CROSSFADE_MIN_SECONDS = 0
    const val CROSSFADE_MAX_SECONDS = 15
    const val DEFAULT_CROSSFADE_SECONDS = 0

    const val MIN_CROSSFADE_PREPARE_LEAD_MS = 4_000L
    const val MIN_TRACK_DURATION_FOR_CROSSFADE_MS = 8_000L
    const val MIN_EFFECTIVE_CROSSFADE_MS = 1_000L
    const val MIN_PLAYBACK_BEFORE_PRELOAD_MS = 1_000L

    fun normalizePreloadSeconds(raw: Int): Int {
        if (raw in PRELOAD_OPTIONS_SECONDS) return raw
        return PRELOAD_OPTIONS_SECONDS.minBy { abs(it - raw) }
    }

    fun normalizeCrossfadeSeconds(raw: Int): Int {
        return raw.coerceIn(CROSSFADE_MIN_SECONDS, CROSSFADE_MAX_SECONDS)
    }

    fun computeEffectiveCrossfadeMs(
        configuredCrossfadeSec: Int,
        playbackMode: PlaybackMode,
        repeatMode: Int,
        hasNextTrack: Boolean,
        currentDurationMs: Long,
        nextDurationMs: Long? = null
    ): Long {
        if (configuredCrossfadeSec <= 0) return 0L
        if (playbackMode != PlaybackMode.AUDIO) return 0L
        if (repeatMode == Player.REPEAT_MODE_ONE) return 0L
        if (!hasNextTrack) return 0L
        if (currentDurationMs < MIN_TRACK_DURATION_FOR_CROSSFADE_MS) return 0L

        val requestedMs = normalizeCrossfadeSeconds(configuredCrossfadeSec) * 1000L
        val maxByCurrent = (currentDurationMs * 0.40).toLong()
            .coerceAtMost(currentDurationMs - 3_000L)
        val maxByNext = if (nextDurationMs != null && nextDurationMs > 0L) {
            (nextDurationMs * 0.40).toLong()
        } else {
            Long.MAX_VALUE
        }
        val effective = minOf(requestedMs, maxByCurrent, maxByNext).coerceAtLeast(0L)
        return if (effective < MIN_EFFECTIVE_CROSSFADE_MS) 0L else effective
    }

    fun computePreloadLeadMediaMs(
        configuredPreloadSec: Int,
        effectiveCrossfadeMs: Long,
        currentDurationMs: Long,
        playbackSpeed: Float = 1.0f
    ): Long {
        if (currentDurationMs <= 0L) return 0L
        val safePreloadSec = normalizePreloadSeconds(configuredPreloadSec)
        val safeSpeed = playbackSpeed.coerceIn(0.25f, 2.5f)
        if (safePreloadSec == 0 && effectiveCrossfadeMs <= 0L) return 0L

        return if (safePreloadSec == 0 && effectiveCrossfadeMs > 0L) {
            val prepMarginMediaMs = (MIN_CROSSFADE_PREPARE_LEAD_MS * safeSpeed).toLong()
            (effectiveCrossfadeMs + prepMarginMediaMs).coerceAtMost(currentDurationMs)
        } else {
            val preloadMediaMs = (safePreloadSec * 1000L * safeSpeed).toLong()
            (effectiveCrossfadeMs + preloadMediaMs).coerceAtMost(currentDurationMs)
        }
    }

    fun shouldTriggerPreload(
        positionMs: Long,
        durationMs: Long,
        preloadLeadMediaMs: Long
    ): Boolean {
        if (durationMs <= 0L || preloadLeadMediaMs <= 0L) return false
        if (positionMs < MIN_PLAYBACK_BEFORE_PRELOAD_MS) return false
        val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
        return remainingMs <= preloadLeadMediaMs
    }

    fun shouldStartCrossfade(
        positionMs: Long,
        durationMs: Long,
        effectiveCrossfadeMs: Long
    ): Boolean {
        if (durationMs <= 0L || effectiveCrossfadeMs <= 0L) return false
        if (positionMs < 2_000L) return false
        val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
        return remainingMs in 400L..effectiveCrossfadeMs
    }

    fun computeCrossfadeRealDurationMs(
        remainingMediaMs: Long,
        effectiveCrossfadeMs: Long,
        playbackSpeed: Float = 1.0f
    ): Long {
        val mediaFadeMs = remainingMediaMs.coerceIn(500L, effectiveCrossfadeMs.coerceAtLeast(500L))
        val safeSpeed = playbackSpeed.coerceIn(0.25f, 2.5f)
        return (mediaFadeMs / safeSpeed).toLong().coerceAtLeast(500L)
    }

    fun computeCrossfadeVolumes(progress: Float): Pair<Float, Float> {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f) return 1f to 0f
        if (p >= 1f) return 0f to 1f
        val angle = p.toDouble() * (Math.PI / 2.0)
        val outGain = cos(angle).toFloat().coerceIn(0f, 1f)
        val inGain = sin(angle).toFloat().coerceIn(0f, 1f)
        return outGain to inGain
    }

    fun resolveNextQueueIndex(
        queueSize: Int,
        currentIndex: Int,
        repeatMode: Int,
        shuffleEnabled: Boolean,
        pendingShuffleIndex: Int?
    ): Int? {
        if (queueSize <= 0 || currentIndex !in 0 until queueSize) return null
        if (repeatMode == Player.REPEAT_MODE_ONE) return null
        if (shuffleEnabled) {
            if (queueSize <= 1) return null
            return pendingShuffleIndex?.takeIf { it in 0 until queueSize && it != currentIndex }
        }
        val next = currentIndex + 1
        return when {
            next < queueSize -> next
            repeatMode == Player.REPEAT_MODE_ALL && queueSize > 1 -> 0
            else -> null
        }
    }
}
