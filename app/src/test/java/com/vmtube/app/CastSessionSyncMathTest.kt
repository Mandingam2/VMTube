package com.vmtube.app.player

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CastSessionSyncMathTest {

    @Test
    fun computeCastPlaybackStateMapsIdleBufferingAndReady() {
        assertEquals(
            Player.STATE_IDLE,
            CastSessionSyncMath.computeCastPlaybackState(
                hasItem = false,
                isBuffering = true,
                isLoadingStream = true
            )
        )
        assertEquals(
            Player.STATE_BUFFERING,
            CastSessionSyncMath.computeCastPlaybackState(
                hasItem = true,
                isBuffering = true,
                isLoadingStream = false
            )
        )
        assertEquals(
            Player.STATE_BUFFERING,
            CastSessionSyncMath.computeCastPlaybackState(
                hasItem = true,
                isBuffering = false,
                isLoadingStream = true
            )
        )
        assertEquals(
            Player.STATE_READY,
            CastSessionSyncMath.computeCastPlaybackState(
                hasItem = true,
                isBuffering = false,
                isLoadingStream = false
            )
        )
    }

    @Test
    fun computeCastPlayWhenReadyReflectsPlayingAndUserBuffering() {
        assertFalse(
            CastSessionSyncMath.computeCastPlayWhenReady(
                hasItem = false,
                isPlaying = true,
                hasUserStartedPlayback = true,
                isBuffering = false,
                isLoadingStream = false
            )
        )
        assertTrue(
            CastSessionSyncMath.computeCastPlayWhenReady(
                hasItem = true,
                isPlaying = true,
                hasUserStartedPlayback = false,
                isBuffering = false,
                isLoadingStream = false
            )
        )
        assertTrue(
            CastSessionSyncMath.computeCastPlayWhenReady(
                hasItem = true,
                isPlaying = false,
                hasUserStartedPlayback = true,
                isBuffering = true,
                isLoadingStream = false
            )
        )
        assertFalse(
            CastSessionSyncMath.computeCastPlayWhenReady(
                hasItem = true,
                isPlaying = false,
                hasUserStartedPlayback = true,
                isBuffering = false,
                isLoadingStream = false
            )
        )
        assertTrue(
            CastSessionSyncMath.computeCastPlayWhenReady(
                hasItem = true,
                isPlaying = false,
                hasUserStartedPlayback = false,
                isBuffering = false,
                isLoadingStream = true,
                isAutoPlayPending = true
            )
        )
    }

    @Test
    fun interpolatePositionMsHandlesPlayingPausedAndDurationClamping() {
        assertEquals(
            12_000L,
            CastSessionSyncMath.interpolatePositionMs(
                anchorPositionMs = 10_000L,
                anchorElapsedRealtimeMs = 1_000L,
                nowElapsedRealtimeMs = 3_000L,
                isPlaying = true,
                playbackSpeed = 1.0f,
                durationMs = 60_000L
            )
        )
        assertEquals(
            13_000L,
            CastSessionSyncMath.interpolatePositionMs(
                anchorPositionMs = 10_000L,
                anchorElapsedRealtimeMs = 1_000L,
                nowElapsedRealtimeMs = 3_000L,
                isPlaying = true,
                playbackSpeed = 1.5f,
                durationMs = 60_000L
            )
        )
        assertEquals(
            10_000L,
            CastSessionSyncMath.interpolatePositionMs(
                anchorPositionMs = 10_000L,
                anchorElapsedRealtimeMs = 1_000L,
                nowElapsedRealtimeMs = 5_000L,
                isPlaying = false,
                playbackSpeed = 1.0f,
                durationMs = 60_000L
            )
        )
        assertEquals(
            20_000L,
            CastSessionSyncMath.interpolatePositionMs(
                anchorPositionMs = 19_000L,
                anchorElapsedRealtimeMs = 1_000L,
                nowElapsedRealtimeMs = 5_000L,
                isPlaying = true,
                playbackSpeed = 1.0f,
                durationMs = 20_000L
            )
        )
    }

    @Test
    fun shouldEmitPositionDiscontinuityUsesThreshold() {
        assertFalse(CastSessionSyncMath.shouldEmitPositionDiscontinuity(10_000L, 11_500L))
        assertFalse(CastSessionSyncMath.shouldEmitPositionDiscontinuity(10_000L, 12_000L))
        assertTrue(CastSessionSyncMath.shouldEmitPositionDiscontinuity(10_000L, 12_001L))
        assertTrue(CastSessionSyncMath.shouldEmitPositionDiscontinuity(10_000L, 7_500L))
    }

    @Test
    fun tvVolumePercentRoundTripClampsCleanly() {
        assertEquals(0, CastSessionSyncMath.tvVolumeToPercent(-0.2f))
        assertEquals(50, CastSessionSyncMath.tvVolumeToPercent(0.5f))
        assertEquals(100, CastSessionSyncMath.tvVolumeToPercent(1.5f))

        assertEquals(0f, CastSessionSyncMath.percentToTvVolume(-10), 0.0001f)
        assertEquals(0.45f, CastSessionSyncMath.percentToTvVolume(45), 0.0001f)
        assertEquals(1.0f, CastSessionSyncMath.percentToTvVolume(120), 0.0001f)
    }
}
