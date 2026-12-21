package com.vmtube.app

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.player.CastModeSyncPolicy
import com.vmtube.cast.protocol.CastCommand
import com.vmtube.cast.protocol.CastEvent
import com.vmtube.cast.protocol.CastTrackPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CastModeSyncPolicyTest {

    @Test
    fun shouldSkipModeSwitchGuardsLocalVsCastDesync() {
        assertTrue(
            CastModeSyncPolicy.shouldSkipModeSwitch(
                currentUiMode = PlaybackMode.AUDIO,
                targetMode = PlaybackMode.AUDIO,
                isLoadingStream = false,
                isCastConnected = false,
                lastTvConfirmedMode = null,
                hasPendingCastLoad = false,
                hasError = false
            )
        )
        assertFalse(
            CastModeSyncPolicy.shouldSkipModeSwitch(
                currentUiMode = PlaybackMode.AUDIO,
                targetMode = PlaybackMode.VIDEO,
                isLoadingStream = false,
                isCastConnected = true,
                lastTvConfirmedMode = PlaybackMode.AUDIO,
                hasPendingCastLoad = false,
                hasError = false
            )
        )
        assertFalse(
            CastModeSyncPolicy.shouldSkipModeSwitch(
                currentUiMode = PlaybackMode.VIDEO,
                targetMode = PlaybackMode.VIDEO,
                isLoadingStream = true,
                isCastConnected = false,
                lastTvConfirmedMode = null,
                hasPendingCastLoad = false,
                hasError = false
            )
        )
        assertFalse(
            CastModeSyncPolicy.shouldSkipModeSwitch(
                currentUiMode = PlaybackMode.VIDEO,
                targetMode = PlaybackMode.VIDEO,
                isLoadingStream = false,
                isCastConnected = true,
                lastTvConfirmedMode = PlaybackMode.AUDIO,
                hasPendingCastLoad = false,
                hasError = false
            )
        )
        assertFalse(
            CastModeSyncPolicy.shouldSkipModeSwitch(
                currentUiMode = PlaybackMode.VIDEO,
                targetMode = PlaybackMode.VIDEO,
                isLoadingStream = false,
                isCastConnected = true,
                lastTvConfirmedMode = PlaybackMode.VIDEO,
                hasPendingCastLoad = true,
                hasError = false
            )
        )
        assertFalse(
            CastModeSyncPolicy.shouldSkipModeSwitch(
                currentUiMode = PlaybackMode.VIDEO,
                targetMode = PlaybackMode.VIDEO,
                isLoadingStream = false,
                isCastConnected = true,
                lastTvConfirmedMode = PlaybackMode.VIDEO,
                hasPendingCastLoad = false,
                hasError = true
            )
        )
        assertTrue(
            CastModeSyncPolicy.shouldSkipModeSwitch(
                currentUiMode = PlaybackMode.VIDEO,
                targetMode = PlaybackMode.VIDEO,
                isLoadingStream = false,
                isCastConnected = true,
                lastTvConfirmedMode = PlaybackMode.VIDEO,
                hasPendingCastLoad = false,
                hasError = false
            )
        )
    }

    @Test
    fun shouldAcceptCastStatusDropsStaleModeAndOldNonceStatuses() {
        val staleAudioStatus = CastEvent.Status(
            isIdle = false,
            trackId = "track_1",
            playbackMode = "AUDIO",
            isPlaying = true,
            streamId = "track_1",
            loadNonce = 1L
        )
        assertFalse(
            CastModeSyncPolicy.shouldAcceptCastStatus(
                event = staleAudioStatus,
                currentItemId = "track_1",
                expectedMode = PlaybackMode.VIDEO,
                expectedLoadNonce = 2L,
                isLoadingStream = true
            )
        )

        val staleVideoStatusDuringManualSwap = CastEvent.Status(
            isIdle = false,
            trackId = "track_1",
            playbackMode = "VIDEO",
            isPlaying = true,
            streamId = "old_manual_vid",
            loadNonce = 5L
        )
        assertFalse(
            CastModeSyncPolicy.shouldAcceptCastStatus(
                event = staleVideoStatusDuringManualSwap,
                currentItemId = "track_1",
                expectedMode = PlaybackMode.VIDEO,
                expectedLoadNonce = 6L,
                isLoadingStream = true
            )
        )

        val matchingVideoStatus = CastEvent.Status(
            isIdle = false,
            trackId = "track_1",
            playbackMode = "VIDEO",
            isPlaying = true,
            streamId = "new_manual_vid",
            loadNonce = 6L
        )
        assertTrue(
            CastModeSyncPolicy.shouldAcceptCastStatus(
                event = matchingVideoStatus,
                currentItemId = "track_1",
                expectedMode = PlaybackMode.VIDEO,
                expectedLoadNonce = 6L,
                isLoadingStream = true
            )
        )

        val legacyStatusWithoutNonce = CastEvent.Status(
            isIdle = false,
            trackId = "track_1",
            playbackMode = "VIDEO",
            isPlaying = true,
            loadNonce = 0L
        )
        assertFalse(
            CastModeSyncPolicy.shouldAcceptCastStatus(
                event = legacyStatusWithoutNonce,
                currentItemId = "track_1",
                expectedMode = PlaybackMode.VIDEO,
                expectedLoadNonce = 6L,
                isLoadingStream = true
            )
        )
        assertTrue(
            CastModeSyncPolicy.shouldAcceptCastStatus(
                event = legacyStatusWithoutNonce,
                currentItemId = "track_1",
                expectedMode = PlaybackMode.VIDEO,
                expectedLoadNonce = 6L,
                isLoadingStream = false
            )
        )
    }

    @Test
    fun shouldResendPendingLoadOnHelloDetectsMismatches() {
        val pending = CastCommand.LoadTrack(
            CastTrackPayload(
                trackId = "song_1",
                title = "Song",
                author = "Artist",
                streamUrl = "https://example.com/v2.mp4",
                playbackMode = "VIDEO",
                streamId = "vid_manual_2",
                loadNonce = 10L
            )
        )

        assertTrue(
            CastModeSyncPolicy.shouldResendPendingLoadOnHello(
                hello = CastEvent.Hello(deviceName = "Freebox", isIdle = true),
                pendingLoad = pending,
                currentItemId = "song_1"
            )
        )
        assertTrue(
            CastModeSyncPolicy.shouldResendPendingLoadOnHello(
                hello = CastEvent.Hello(
                    deviceName = "Freebox",
                    isIdle = false,
                    activeTrackId = "song_1",
                    activePlaybackMode = "AUDIO",
                    activeStreamId = "song_1",
                    activeLoadNonce = 9L
                ),
                pendingLoad = pending,
                currentItemId = "song_1"
            )
        )
        assertTrue(
            CastModeSyncPolicy.shouldResendPendingLoadOnHello(
                hello = CastEvent.Hello(
                    deviceName = "Freebox",
                    isIdle = false,
                    activeTrackId = "song_1",
                    activePlaybackMode = "VIDEO",
                    activeStreamId = "vid_manual_1",
                    activeLoadNonce = 9L
                ),
                pendingLoad = pending,
                currentItemId = "song_1"
            )
        )
        assertFalse(
            CastModeSyncPolicy.shouldResendPendingLoadOnHello(
                hello = CastEvent.Hello(
                    deviceName = "Freebox",
                    isIdle = false,
                    activeTrackId = "song_1",
                    activePlaybackMode = "VIDEO",
                    activeStreamId = "vid_manual_2",
                    activeLoadNonce = 10L
                ),
                pendingLoad = pending,
                currentItemId = "song_1"
            )
        )
        assertFalse(
            CastModeSyncPolicy.shouldResendPendingLoadOnHello(
                hello = CastEvent.Hello(deviceName = "Freebox", isIdle = true),
                pendingLoad = pending,
                currentItemId = "other_song"
            )
        )
    }

    @Test
    fun resolveTargetContentModeMapsVideoToYoutubeAndAudioWithCounterpartToYtMusic() {
        assertEquals(
            ContentMode.YOUTUBE,
            CastModeSyncPolicy.resolveTargetContentMode(
                itemContentMode = ContentMode.YOUTUBE_MUSIC,
                targetPlaybackMode = PlaybackMode.VIDEO,
                hasCounterpartAudioId = true
            )
        )
        assertEquals(
            ContentMode.YOUTUBE_MUSIC,
            CastModeSyncPolicy.resolveTargetContentMode(
                itemContentMode = ContentMode.YOUTUBE,
                targetPlaybackMode = PlaybackMode.AUDIO,
                hasCounterpartAudioId = true
            )
        )
        assertEquals(
            ContentMode.YOUTUBE,
            CastModeSyncPolicy.resolveTargetContentMode(
                itemContentMode = ContentMode.YOUTUBE,
                targetPlaybackMode = PlaybackMode.AUDIO,
                hasCounterpartAudioId = false
            )
        )
    }
}
