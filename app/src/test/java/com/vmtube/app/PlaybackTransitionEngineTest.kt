package com.vmtube.app

import androidx.media3.common.Player
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.util.PlaybackTransitionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTransitionEngineTest {

    @Test
    fun normalizePreloadAndCrossfadeBounds() {
        PlaybackTransitionEngine.PRELOAD_OPTIONS_SECONDS.forEach { preset ->
            assertEquals(preset, PlaybackTransitionEngine.normalizePreloadSeconds(preset))
        }
        assertEquals(0, PlaybackTransitionEngine.normalizePreloadSeconds(-10))
        assertEquals(0, PlaybackTransitionEngine.normalizePreloadSeconds(7))
        assertEquals(15, PlaybackTransitionEngine.normalizePreloadSeconds(8))
        assertEquals(30, PlaybackTransitionEngine.normalizePreloadSeconds(25))
        assertEquals(45, PlaybackTransitionEngine.normalizePreloadSeconds(40))
        assertEquals(60, PlaybackTransitionEngine.normalizePreloadSeconds(90))

        assertEquals(0, PlaybackTransitionEngine.normalizeCrossfadeSeconds(-5))
        assertEquals(0, PlaybackTransitionEngine.normalizeCrossfadeSeconds(0))
        assertEquals(8, PlaybackTransitionEngine.normalizeCrossfadeSeconds(8))
        assertEquals(15, PlaybackTransitionEngine.normalizeCrossfadeSeconds(15))
        assertEquals(15, PlaybackTransitionEngine.normalizeCrossfadeSeconds(25))
    }

    @Test
    fun combinedPreloadAndCrossfadeLeadTimeOnNormalAudioTrack() {
        val dur3m30s = 210_000L
        val effectiveCrossfade = PlaybackTransitionEngine.computeEffectiveCrossfadeMs(
            configuredCrossfadeSec = 15,
            playbackMode = PlaybackMode.AUDIO,
            repeatMode = Player.REPEAT_MODE_OFF,
            hasNextTrack = true,
            currentDurationMs = dur3m30s,
            nextDurationMs = 200_000L
        )
        assertEquals(15_000L, effectiveCrossfade)

        val lead = PlaybackTransitionEngine.computePreloadLeadMediaMs(
            configuredPreloadSec = 15,
            effectiveCrossfadeMs = effectiveCrossfade,
            currentDurationMs = dur3m30s,
            playbackSpeed = 1.0f
        )
        // 15s crossfade + 15s preload = 30s before track end
        assertEquals(30_000L, lead)
    }

    @Test
    fun preloadPresetsWithZeroAndTenSecondCrossfade() {
        val trackDur = 240_000L
        for (preset in listOf(15, 30, 45, 60)) {
            assertEquals(
                preset * 1000L,
                PlaybackTransitionEngine.computePreloadLeadMediaMs(
                    configuredPreloadSec = preset,
                    effectiveCrossfadeMs = 0L,
                    currentDurationMs = trackDur
                )
            )
            assertEquals(
                10_000L + preset * 1000L,
                PlaybackTransitionEngine.computePreloadLeadMediaMs(
                    configuredPreloadSec = preset,
                    effectiveCrossfadeMs = 10_000L,
                    currentDurationMs = trackDur
                )
            )
        }
    }

    @Test
    fun preloadZeroBehaviorWithAndWithoutCrossfade() {
        val trackDur = 180_000L
        assertEquals(
            0L,
            PlaybackTransitionEngine.computePreloadLeadMediaMs(
                configuredPreloadSec = 0,
                effectiveCrossfadeMs = 0L,
                currentDurationMs = trackDur
            )
        )
        // With 10s crossfade and 0s extra preload, prepares 10s + 4s margin = 14s before end
        assertEquals(
            14_000L,
            PlaybackTransitionEngine.computePreloadLeadMediaMs(
                configuredPreloadSec = 0,
                effectiveCrossfadeMs = 10_000L,
                currentDurationMs = trackDur
            )
        )
    }

    @Test
    fun videoModeSkipsCrossfadeButKeepsPreload() {
        val trackDur = 240_000L
        val effectiveCrossfade = PlaybackTransitionEngine.computeEffectiveCrossfadeMs(
            configuredCrossfadeSec = 15,
            playbackMode = PlaybackMode.VIDEO,
            repeatMode = Player.REPEAT_MODE_OFF,
            hasNextTrack = true,
            currentDurationMs = trackDur
        )
        assertEquals(0L, effectiveCrossfade)

        val lead = PlaybackTransitionEngine.computePreloadLeadMediaMs(
            configuredPreloadSec = 15,
            effectiveCrossfadeMs = effectiveCrossfade,
            currentDurationMs = trackDur
        )
        assertEquals(15_000L, lead)
    }

    @Test
    fun shortTracksRepeatOneAndNoNextTrackClampCrossfade() {
        // Track shorter than 8s -> 0ms
        assertEquals(
            0L,
            PlaybackTransitionEngine.computeEffectiveCrossfadeMs(
                configuredCrossfadeSec = 15,
                playbackMode = PlaybackMode.AUDIO,
                repeatMode = Player.REPEAT_MODE_OFF,
                hasNextTrack = true,
                currentDurationMs = 7_500L
            )
        )
        // 20s track with 15s crossfade -> capped at 40% = 8_000ms
        assertEquals(
            8_000L,
            PlaybackTransitionEngine.computeEffectiveCrossfadeMs(
                configuredCrossfadeSec = 15,
                playbackMode = PlaybackMode.AUDIO,
                repeatMode = Player.REPEAT_MODE_OFF,
                hasNextTrack = true,
                currentDurationMs = 20_000L
            )
        )
        // Next track 15s -> capped at 40% of next track = 6_000ms
        assertEquals(
            6_000L,
            PlaybackTransitionEngine.computeEffectiveCrossfadeMs(
                configuredCrossfadeSec = 15,
                playbackMode = PlaybackMode.AUDIO,
                repeatMode = Player.REPEAT_MODE_OFF,
                hasNextTrack = true,
                currentDurationMs = 180_000L,
                nextDurationMs = 15_000L
            )
        )
        // Repeat ONE or no next track -> 0ms
        assertEquals(
            0L,
            PlaybackTransitionEngine.computeEffectiveCrossfadeMs(
                configuredCrossfadeSec = 10,
                playbackMode = PlaybackMode.AUDIO,
                repeatMode = Player.REPEAT_MODE_ONE,
                hasNextTrack = true,
                currentDurationMs = 180_000L
            )
        )
        assertEquals(
            0L,
            PlaybackTransitionEngine.computeEffectiveCrossfadeMs(
                configuredCrossfadeSec = 10,
                playbackMode = PlaybackMode.AUDIO,
                repeatMode = Player.REPEAT_MODE_OFF,
                hasNextTrack = false,
                currentDurationMs = 180_000L
            )
        )
    }

    @Test
    fun speedScalingAffectsPreloadLeadAndCrossfadeRealDuration() {
        val lead2x = PlaybackTransitionEngine.computePreloadLeadMediaMs(
            configuredPreloadSec = 15,
            effectiveCrossfadeMs = 10_000L,
            currentDurationMs = 200_000L,
            playbackSpeed = 2.0f
        )
        // 10s crossfade + (15s * 2.0) = 40s media lead
        assertEquals(40_000L, lead2x)

        val realFadeMs = PlaybackTransitionEngine.computeCrossfadeRealDurationMs(
            remainingMediaMs = 10_000L,
            effectiveCrossfadeMs = 10_000L,
            playbackSpeed = 2.0f
        )
        assertEquals(5_000L, realFadeMs)
    }

    @Test
    fun equalPowerCrossfadeCurveMaintainsConstantPower() {
        val (outStart, inStart) = PlaybackTransitionEngine.computeCrossfadeVolumes(0f)
        assertEquals(1f, outStart, 0.0001f)
        assertEquals(0f, inStart, 0.0001f)

        val (outMid, inMid) = PlaybackTransitionEngine.computeCrossfadeVolumes(0.5f)
        val powerSum = outMid * outMid + inMid * inMid
        assertEquals(1.0f, powerSum, 0.001f)
        assertEquals(outMid, inMid, 0.001f)

        val (outEnd, inEnd) = PlaybackTransitionEngine.computeCrossfadeVolumes(1f)
        assertEquals(0f, outEnd, 0.0001f)
        assertEquals(1f, inEnd, 0.0001f)

        // Monotonic Check
        var prevOut = 1.1f
        var prevIn = -0.1f
        for (step in 0..10) {
            val (o, i) = PlaybackTransitionEngine.computeCrossfadeVolumes(step / 10f)
            assertTrue(o <= prevOut)
            assertTrue(i >= prevIn)
            prevOut = o
            prevIn = i
        }
    }

    @Test
    fun triggerWindowsAndNextIndexResolutionWorkCleanly() {
        assertFalse(PlaybackTransitionEngine.shouldTriggerPreload(500L, 60_000L, 30_000L))
        assertFalse(PlaybackTransitionEngine.shouldTriggerPreload(20_000L, 60_000L, 30_000L))
        assertTrue(PlaybackTransitionEngine.shouldTriggerPreload(30_000L, 60_000L, 30_000L))
        assertTrue(PlaybackTransitionEngine.shouldTriggerPreload(45_000L, 60_000L, 30_000L))

        assertFalse(PlaybackTransitionEngine.shouldStartCrossfade(1_500L, 60_000L, 10_000L))
        assertFalse(PlaybackTransitionEngine.shouldStartCrossfade(49_000L, 60_000L, 10_000L))
        assertTrue(PlaybackTransitionEngine.shouldStartCrossfade(50_000L, 60_000L, 10_000L))
        assertTrue(PlaybackTransitionEngine.shouldStartCrossfade(59_000L, 60_000L, 10_000L))
        assertFalse(PlaybackTransitionEngine.shouldStartCrossfade(59_800L, 60_000L, 10_000L))

        // Sequential queue navigation
        assertEquals(2, PlaybackTransitionEngine.resolveNextQueueIndex(4, 1, Player.REPEAT_MODE_OFF, false, null))
        assertNull(PlaybackTransitionEngine.resolveNextQueueIndex(4, 3, Player.REPEAT_MODE_OFF, false, null))
        assertEquals(0, PlaybackTransitionEngine.resolveNextQueueIndex(4, 3, Player.REPEAT_MODE_ALL, false, null))
        assertNull(PlaybackTransitionEngine.resolveNextQueueIndex(4, 1, Player.REPEAT_MODE_ONE, false, null))
        // Shuffle honors valid non-current pending index
        assertEquals(0, PlaybackTransitionEngine.resolveNextQueueIndex(4, 2, Player.REPEAT_MODE_OFF, true, 0))
        assertNull(PlaybackTransitionEngine.resolveNextQueueIndex(4, 2, Player.REPEAT_MODE_OFF, true, 2))
    }
}
