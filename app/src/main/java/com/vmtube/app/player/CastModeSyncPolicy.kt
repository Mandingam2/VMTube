package com.vmtube.app.player

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.cast.protocol.CastCommand
import com.vmtube.cast.protocol.CastEvent

/**
 * Pure coordination rules keeping phone UI state, active manual counterparts,
 * and Cast TV playback mode/stream in sync across switches and reconnects.
 */
object CastModeSyncPolicy {
    fun shouldSkipModeSwitch(
        currentUiMode: PlaybackMode,
        targetMode: PlaybackMode,
        isLoadingStream: Boolean,
        isCastConnected: Boolean,
        lastTvConfirmedMode: PlaybackMode?,
        hasPendingCastLoad: Boolean,
        hasError: Boolean
    ): Boolean {
        if (currentUiMode != targetMode) return false
        if (isLoadingStream || hasError) return false
        if (isCastConnected) {
            if (hasPendingCastLoad) return false
            if (lastTvConfirmedMode != null && lastTvConfirmedMode != targetMode) return false
        }
        return true
    }

    fun shouldAcceptCastStatus(
        event: CastEvent.Status,
        currentItemId: String?,
        expectedMode: PlaybackMode,
        expectedLoadNonce: Long,
        isLoadingStream: Boolean
    ): Boolean {
        if (currentItemId.isNullOrBlank()) return false
        if (event.trackId != null && event.trackId != currentItemId) return false
        val modeMatches = event.playbackMode.equals(expectedMode.name, ignoreCase = true)
        if (expectedLoadNonce > 0L) {
            return if (event.loadNonce > 0L) {
                event.loadNonce == expectedLoadNonce
            } else {
                !isLoadingStream && modeMatches
            }
        }
        if (isLoadingStream && !modeMatches) return false
        return true
    }

    fun shouldResendPendingLoadOnHello(
        hello: CastEvent.Hello,
        pendingLoad: CastCommand.LoadTrack?,
        currentItemId: String?
    ): Boolean {
        if (pendingLoad == null || currentItemId.isNullOrBlank()) return false
        val target = pendingLoad.track
        if (target.trackId != currentItemId) return false
        if (hello.isIdle || hello.activeTrackId != target.trackId) return true
        if (!hello.activePlaybackMode.equals(target.playbackMode, ignoreCase = true)) return true
        if (target.loadNonce > 0L && hello.activeLoadNonce > 0L && hello.activeLoadNonce != target.loadNonce) return true
        if (!target.streamId.isNullOrBlank() && !hello.activeStreamId.isNullOrBlank() && hello.activeStreamId != target.streamId) return true
        return false
    }

    fun resolveTargetContentMode(
        itemContentMode: ContentMode,
        targetPlaybackMode: PlaybackMode,
        hasCounterpartAudioId: Boolean
    ): ContentMode = when (targetPlaybackMode) {
        PlaybackMode.VIDEO -> ContentMode.YOUTUBE
        PlaybackMode.AUDIO -> if (hasCounterpartAudioId) ContentMode.YOUTUBE_MUSIC else itemContentMode
    }
}
