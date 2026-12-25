package com.vmtube.app.player

enum class SessionOverrideMode {
    NONE,
    LOCAL_LOADING,
    CAST
}

object PlaybackBackgroundPolicy {
    fun resolveSessionOverrideMode(
        isCastConnected: Boolean,
        hasItem: Boolean,
        isLoadingStream: Boolean,
        isAutoPlayPending: Boolean,
        isPlaying: Boolean,
        hasUserStartedPlayback: Boolean
    ): SessionOverrideMode = when {
        isCastConnected -> SessionOverrideMode.CAST
        hasItem && isLoadingStream && (isAutoPlayPending || isPlaying || hasUserStartedPlayback) ->
            SessionOverrideMode.LOCAL_LOADING
        else -> SessionOverrideMode.NONE
    }

    fun resolveSessionOverrideMode(
        isCastConnected: Boolean,
        uiState: PlayerUiState
    ): SessionOverrideMode = resolveSessionOverrideMode(
        isCastConnected = isCastConnected,
        hasItem = uiState.currentItem != null,
        isLoadingStream = uiState.isLoadingStream,
        isAutoPlayPending = uiState.isAutoPlayPending,
        isPlaying = uiState.isPlaying,
        hasUserStartedPlayback = uiState.hasUserStartedPlayback
    )

    fun shouldHoldPlaybackWakeLocks(
        isCastConnected: Boolean,
        hasItem: Boolean,
        isLoadingStream: Boolean,
        isBuffering: Boolean,
        isPlaying: Boolean,
        isAutoPlayPending: Boolean
    ): Boolean {
        if (isCastConnected || !hasItem) return false
        return isPlaying || isBuffering || (isLoadingStream && isAutoPlayPending)
    }

    fun shouldKeepDataSyncForeground(
        hasActiveDownloads: Boolean,
        isAppInForeground: Boolean,
        hasActiveContentLoad: Boolean
    ): Boolean = hasActiveDownloads || (!isAppInForeground && hasActiveContentLoad)

    fun shouldStartDataSyncOnBackgroundTransition(
        hasActiveDownloads: Boolean,
        hasActiveContentLoad: Boolean
    ): Boolean = hasActiveDownloads || hasActiveContentLoad
}
