package com.vmtube.app

import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.core.util.WatchProgressPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchProgressPolicyTest {

    @Test
    fun directOpenResumesAtSavedPositionWithoutPrompt() {
        val local = VideoWatchProgress("vid1", positionMs = 125_000L, durationMs = 600_000L)
        val decision = WatchProgressPolicy.resolveStartAndPromptPosition(
            local = local,
            remoteWatchedPercentHint = null,
            itemDurationSeconds = 600L,
            explicitStartPositionMs = 0L,
            isVideoEligible = true,
            useSavedProgress = true,
            deferSavedProgressToPrompt = false
        )
        assertEquals(125_000L, decision.startPositionMs)
        assertNull(decision.resumePromptPositionMs)
    }

    @Test
    fun videoToVideoTransitionStartsAtZeroAndProducesResumePrompt() {
        val local = VideoWatchProgress("vid2", positionMs = 95_000L, durationMs = 600_000L)
        val decision = WatchProgressPolicy.resolveStartAndPromptPosition(
            local = local,
            remoteWatchedPercentHint = null,
            itemDurationSeconds = 600L,
            explicitStartPositionMs = 0L,
            isVideoEligible = true,
            useSavedProgress = true,
            deferSavedProgressToPrompt = true
        )
        assertEquals(0L, decision.startPositionMs)
        assertEquals(95_000L, decision.resumePromptPositionMs)
    }

    @Test
    fun nearEndCompletedOrTooShortStartsAtZeroWithoutPromptEvenWhenDeferred() {
        val completed = VideoWatchProgress("vid3", positionMs = 590_000L, durationMs = 600_000L, completed = true)
        val completedDecision = WatchProgressPolicy.resolveStartAndPromptPosition(
            local = completed,
            remoteWatchedPercentHint = null,
            itemDurationSeconds = 600L,
            explicitStartPositionMs = 0L,
            isVideoEligible = true,
            useSavedProgress = true,
            deferSavedProgressToPrompt = true
        )
        assertEquals(0L, completedDecision.startPositionMs)
        assertNull(completedDecision.resumePromptPositionMs)

        val tooShort = VideoWatchProgress("vid4", positionMs = 3_000L, durationMs = 600_000L)
        val shortDecision = WatchProgressPolicy.resolveStartAndPromptPosition(
            local = tooShort,
            remoteWatchedPercentHint = null,
            itemDurationSeconds = 600L,
            explicitStartPositionMs = 0L,
            isVideoEligible = true,
            useSavedProgress = true,
            deferSavedProgressToPrompt = true
        )
        assertEquals(0L, shortDecision.startPositionMs)
        assertNull(shortDecision.resumePromptPositionMs)
    }

    @Test
    fun explicitTimestampOverridesPrompt() {
        val local = VideoWatchProgress("vid5", positionMs = 95_000L, durationMs = 600_000L)
        val decision = WatchProgressPolicy.resolveStartAndPromptPosition(
            local = local,
            remoteWatchedPercentHint = null,
            itemDurationSeconds = 600L,
            explicitStartPositionMs = 42_000L,
            isVideoEligible = true,
            useSavedProgress = true,
            deferSavedProgressToPrompt = true
        )
        assertEquals(42_000L, decision.startPositionMs)
        assertNull(decision.resumePromptPositionMs)
    }
}
