package com.vmtube.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackBackgroundPolicyTest {

    @Test
    fun resolveSessionOverrideModeHandlesCastLocalLoadingAndPausedRestores() {
        assertEquals(
            SessionOverrideMode.CAST,
            PlaybackBackgroundPolicy.resolveSessionOverrideMode(
                isCastConnected = true,
                hasItem = true,
                isLoadingStream = true,
                isAutoPlayPending = true,
                isPlaying = false,
                hasUserStartedPlayback = false
            )
        )

        assertEquals(
            SessionOverrideMode.LOCAL_LOADING,
            PlaybackBackgroundPolicy.resolveSessionOverrideMode(
                isCastConnected = false,
                hasItem = true,
                isLoadingStream = true,
                isAutoPlayPending = true,
                isPlaying = false,
                hasUserStartedPlayback = false
            )
        )

        assertEquals(
            SessionOverrideMode.LOCAL_LOADING,
            PlaybackBackgroundPolicy.resolveSessionOverrideMode(
                isCastConnected = false,
                hasItem = true,
                isLoadingStream = true,
                isAutoPlayPending = false,
                isPlaying = false,
                hasUserStartedPlayback = true
            )
        )

        // Cold-start restored session (autoPlay=false, user never started playback) must stay NONE
        assertEquals(
            SessionOverrideMode.NONE,
            PlaybackBackgroundPolicy.resolveSessionOverrideMode(
                isCastConnected = false,
                hasItem = true,
                isLoadingStream = true,
                isAutoPlayPending = false,
                isPlaying = false,
                hasUserStartedPlayback = false
            )
        )

        // Idle or finished loading must stay NONE so ExoPlayer drives MediaSession
        assertEquals(
            SessionOverrideMode.NONE,
            PlaybackBackgroundPolicy.resolveSessionOverrideMode(
                isCastConnected = false,
                hasItem = true,
                isLoadingStream = false,
                isAutoPlayPending = false,
                isPlaying = true,
                hasUserStartedPlayback = true
            )
        )
        assertEquals(
            SessionOverrideMode.NONE,
            PlaybackBackgroundPolicy.resolveSessionOverrideMode(
                isCastConnected = false,
                hasItem = false,
                isLoadingStream = true,
                isAutoPlayPending = true,
                isPlaying = false,
                hasUserStartedPlayback = true
            )
        )
    }

    @Test
    fun shouldHoldPlaybackWakeLocksMatchesLocalActiveStatesOnly() {
        assertTrue(
            PlaybackBackgroundPolicy.shouldHoldPlaybackWakeLocks(
                isCastConnected = false,
                hasItem = true,
                isLoadingStream = false,
                isBuffering = false,
                isPlaying = true,
                isAutoPlayPending = false
            )
        )
        assertTrue(
            PlaybackBackgroundPolicy.shouldHoldPlaybackWakeLocks(
                isCastConnected = false,
                hasItem = true,
                isLoadingStream = false,
                isBuffering = true,
                isPlaying = false,
                isAutoPlayPending = false
            )
        )
        assertTrue(
            PlaybackBackgroundPolicy.shouldHoldPlaybackWakeLocks(
                isCastConnected = false,
                hasItem = true,
                isLoadingStream = true,
                isBuffering = false,
                isPlaying = false,
                isAutoPlayPending = true
            )
        )
        assertFalse(
            PlaybackBackgroundPolicy.shouldHoldPlaybackWakeLocks(
                isCastConnected = false,
                hasItem = true,
                isLoadingStream = true,
                isBuffering = false,
                isPlaying = false,
                isAutoPlayPending = false
            )
        )
        assertFalse(
            PlaybackBackgroundPolicy.shouldHoldPlaybackWakeLocks(
                isCastConnected = false,
                hasItem = true,
                isLoadingStream = false,
                isBuffering = false,
                isPlaying = false,
                isAutoPlayPending = false
            )
        )
        assertFalse(
            PlaybackBackgroundPolicy.shouldHoldPlaybackWakeLocks(
                isCastConnected = false,
                hasItem = false,
                isLoadingStream = false,
                isBuffering = false,
                isPlaying = true,
                isAutoPlayPending = true
            )
        )
        // Cast holds its own locks in CastManager, so PlaybackService avoids duplicate local locks
        assertFalse(
            PlaybackBackgroundPolicy.shouldHoldPlaybackWakeLocks(
                isCastConnected = true,
                hasItem = true,
                isLoadingStream = true,
                isBuffering = true,
                isPlaying = true,
                isAutoPlayPending = true
            )
        )
    }

    @Test
    fun dataSyncForegroundPoliciesCoverAllCombinations() {
        assertTrue(
            PlaybackBackgroundPolicy.shouldKeepDataSyncForeground(
                hasActiveDownloads = true,
                isAppInForeground = true,
                hasActiveContentLoad = false
            )
        )
        assertTrue(
            PlaybackBackgroundPolicy.shouldKeepDataSyncForeground(
                hasActiveDownloads = true,
                isAppInForeground = false,
                hasActiveContentLoad = false
            )
        )
        assertTrue(
            PlaybackBackgroundPolicy.shouldKeepDataSyncForeground(
                hasActiveDownloads = false,
                isAppInForeground = false,
                hasActiveContentLoad = true
            )
        )
        assertFalse(
            PlaybackBackgroundPolicy.shouldKeepDataSyncForeground(
                hasActiveDownloads = false,
                isAppInForeground = true,
                hasActiveContentLoad = true
            )
        )
        assertFalse(
            PlaybackBackgroundPolicy.shouldKeepDataSyncForeground(
                hasActiveDownloads = false,
                isAppInForeground = false,
                hasActiveContentLoad = false
            )
        )

        assertTrue(
            PlaybackBackgroundPolicy.shouldStartDataSyncOnBackgroundTransition(
                hasActiveDownloads = true,
                hasActiveContentLoad = false
            )
        )
        assertTrue(
            PlaybackBackgroundPolicy.shouldStartDataSyncOnBackgroundTransition(
                hasActiveDownloads = false,
                hasActiveContentLoad = true
            )
        )
        assertFalse(
            PlaybackBackgroundPolicy.shouldStartDataSyncOnBackgroundTransition(
                hasActiveDownloads = false,
                hasActiveContentLoad = false
            )
        )
    }
}
