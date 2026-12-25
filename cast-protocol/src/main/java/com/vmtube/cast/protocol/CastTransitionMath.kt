package com.vmtube.cast.protocol

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object CastTransitionMath {
    val PRELOAD_OPTIONS_SECONDS = listOf(0, 15, 30, 45, 60)
    const val MIN_CROSSFADE_PREPARE_LEAD_MS = 4_000L
    const val MIN_TRACK_DURATION_FOR_CROSSFADE_MS = 8_000L
    const val MIN_EFFECTIVE_CROSSFADE_MS = 1_000L
    const val MIN_PLAYBACK_BEFORE_PRELOAD_MS = 1_000L

    fun normalizePreloadSeconds(raw: Int): Int {
        if (raw in PRELOAD_OPTIONS_SECONDS) return raw
        return PRELOAD_OPTIONS_SECONDS.minBy { abs(it - raw) }
    }

    fun normalizeCrossfadeSeconds(raw: Int): Int = raw.coerceIn(0, 15)

    fun computeEffectiveCrossfadeMs(
        configuredCrossfadeSec: Int,
        isAudioMode: Boolean,
        currentDurationMs: Long,
        nextDurationMs: Long? = null
    ): Long {
        if (configuredCrossfadeSec <= 0 || !isAudioMode) return 0L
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
            val prepMargin = (MIN_CROSSFADE_PREPARE_LEAD_MS * safeSpeed).toLong()
            (effectiveCrossfadeMs + prepMargin).coerceAtMost(currentDurationMs)
        } else {
            val preloadMs = (safePreloadSec * 1000L * safeSpeed).toLong()
            (effectiveCrossfadeMs + preloadMs).coerceAtMost(currentDurationMs)
        }
    }

    fun shouldTriggerPreload(positionMs: Long, durationMs: Long, preloadLeadMediaMs: Long): Boolean {
        if (durationMs <= 0L || preloadLeadMediaMs <= 0L) return false
        if (positionMs < MIN_PLAYBACK_BEFORE_PRELOAD_MS) return false
        return (durationMs - positionMs).coerceAtLeast(0L) <= preloadLeadMediaMs
    }

    fun shouldStartCrossfade(positionMs: Long, durationMs: Long, effectiveCrossfadeMs: Long): Boolean {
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
        return cos(angle).toFloat().coerceIn(0f, 1f) to sin(angle).toFloat().coerceIn(0f, 1f)
    }

    fun findActiveSubtitleText(cues: List<CastSubtitleCue>, positionMs: Long): String? {
        if (cues.isEmpty()) return null
        val match = cues.lastOrNull { positionMs >= it.startMs && positionMs <= it.endMs }
        return match?.text?.takeIf { it.isNotBlank() }
    }

    fun findActiveLyricLineIndex(
        lines: List<CastLyricLine>,
        positionMs: Long,
        syncType: String = "LINE"
    ): Int {
        if (lines.isEmpty()) return -1
        if (syncType.equals("PLAIN", ignoreCase = true)) return -1
        if (lines.size > 1 && lines.all { it.startMs <= 0L }) return -1
        var candidate = -1
        for (i in lines.indices) {
            if (positionMs >= lines[i].startMs) {
                candidate = i
            } else {
                break
            }
        }
        return candidate
    }

    fun findActiveLyricLineIndex(lyrics: CastLyricsPayload?, positionMs: Long): Int =
        findActiveLyricLineIndex(
            lines = lyrics?.lines.orEmpty(),
            positionMs = positionMs,
            syncType = lyrics?.syncType ?: "LINE"
        )

    fun computeLyricScrollTargetIndex(activeIndex: Int, isPlain: Boolean): Int =
        if (isPlain || activeIndex < 0) 0 else (activeIndex - 2).coerceAtLeast(0)
}
