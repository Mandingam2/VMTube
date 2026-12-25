package com.vmtube.app.player

import android.app.PendingIntent
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.vmtube.app.MainActivity
import com.vmtube.app.VMTubeApplication
import com.vmtube.app.cast.CastManager
import com.vmtube.app.cast.CastUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.Main.immediate)

    private var mediaSession: MediaSession? = null
    private var forwardingPlayer: SessionForwardingPlayer? = null
    private var playerController: PlayerController? = null
    private var castManager: CastManager? = null
    private var attachedDeck: Player? = null
    private var exoMetadataGuardListener: Player.Listener? = null
    private var sessionActivityIntent: PendingIntent? = null
    private var playbackWakeLock: PowerManager.WakeLock? = null
    private var playbackWifiLock: WifiManager.WifiLock? = null
    private var lastWakeLockTrackId: String? = null

    override fun onCreate() {
        super.onCreate()
        val app = VMTubeApplication.from(this)
        val controller = app.playerController
        val castMgr = app.castManager
        playerController = controller
        castManager = castMgr

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        attachActiveDeck(controller, castMgr, controller.activePlayer.value)

        serviceScope.launch {
            controller.activePlayer.collect { deck ->
                attachActiveDeck(controller, castMgr, deck)
            }
        }
        serviceScope.launch {
            controller.currentMediaMetadata.collect { metadata ->
                forwardingPlayer?.notifyMetadataChanged(metadata)
            }
        }
        serviceScope.launch {
            controller.uiState
                .map {
                    Triple(
                        controller.canSkipNext(),
                        controller.canSkipPrevious(),
                        controller.hasPreviousTrackItem()
                    )
                }
                .distinctUntilChanged()
                .collect {
                    forwardingPlayer?.notifyAvailableCommandsChanged()
                }
        }
        serviceScope.launch {
            combine(controller.uiState, castMgr.state) { ui, cast -> ui to cast }
                .collect { (ui, cast) ->
                    forwardingPlayer?.syncSessionState(ui, cast)
                    syncPlaybackWakeLocks(ui, cast)
                }
        }
    }

    private fun attachActiveDeck(controller: PlayerController, castMgr: CastManager, deck: Player) {
        if (attachedDeck === deck && mediaSession != null) return
        exoMetadataGuardListener?.let { listener ->
            attachedDeck?.removeListener(listener)
        }
        val newSessionPlayer = SessionForwardingPlayer(controller, castMgr, deck)
        newSessionPlayer.syncSessionState(controller.uiState.value, castMgr.state.value)
        val guardListener = object : Player.Listener {
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                val rich = controller.currentMediaMetadata.value
                if (rich != MediaMetadata.EMPTY) {
                    newSessionPlayer.notifyMetadataChanged(rich)
                }
            }

            override fun onMediaItemTransition(mediaItem: Media3Item?, reason: Int) {
                val rich = controller.currentMediaMetadata.value
                if (rich != MediaMetadata.EMPTY) {
                    newSessionPlayer.notifyMetadataChanged(rich)
                }
            }
        }.also { exoMetadataGuardListener = it }
        deck.addListener(guardListener)
        attachedDeck = deck
        forwardingPlayer = newSessionPlayer

        val existingSession = mediaSession
        if (existingSession == null) {
            mediaSession = MediaSession.Builder(this, newSessionPlayer)
                .apply { sessionActivityIntent?.let { setSessionActivity(it) } }
                .build()
        } else {
            existingSession.setPlayer(newSessionPlayer)
        }

        val rich = controller.currentMediaMetadata.value
        if (rich != MediaMetadata.EMPTY) {
            newSessionPlayer.notifyMetadataChanged(rich)
        }
        newSessionPlayer.notifyAvailableCommandsChanged()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val isCasting = runCatching { VMTubeApplication.from(this).castManager.isConnected }.getOrDefault(false)
        if (isCasting) return
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        releasePlaybackLocks()
        exoMetadataGuardListener?.let { listener ->
            attachedDeck?.removeListener(listener)
        }
        attachedDeck = null
        exoMetadataGuardListener = null
        playerController = null
        castManager = null
        forwardingPlayer = null
        serviceJob.cancel()
        mediaSession?.run {
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    private fun syncPlaybackWakeLocks(ui: PlayerUiState, cast: CastUiState) {
        val shouldHold = PlaybackBackgroundPolicy.shouldHoldPlaybackWakeLocks(
            isCastConnected = cast.connectedDevice != null,
            hasItem = ui.currentItem != null,
            isLoadingStream = ui.isLoadingStream,
            isBuffering = ui.isBuffering,
            isPlaying = ui.isPlaying,
            isAutoPlayPending = ui.isAutoPlayPending
        )
        if (shouldHold) {
            acquirePlaybackLocks(ui.currentItem?.id)
        } else {
            releasePlaybackLocks()
        }
    }

    private fun acquirePlaybackLocks(trackId: String?) {
        runCatching {
            val wifi = applicationContext.getSystemService(WifiManager::class.java)
            if (wifi != null && playbackWifiLock == null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                playbackWifiLock = wifi.createWifiLock(mode, "vmtube_media_wifi").apply {
                    setReferenceCounted(false)
                }
            }
            if (playbackWifiLock?.isHeld == false) {
                playbackWifiLock?.acquire()
            }
        }
        runCatching {
            val power = applicationContext.getSystemService(PowerManager::class.java)
            if (power != null && playbackWakeLock == null) {
                playbackWakeLock = power.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "VMTube:MediaPlayback"
                ).apply {
                    setReferenceCounted(false)
                }
            }
            val trackChanged = trackId != null && trackId != lastWakeLockTrackId
            if (playbackWakeLock?.isHeld == false || trackChanged) {
                playbackWakeLock?.acquire(30L * 60L * 1000L)
                lastWakeLockTrackId = trackId
            }
        }
    }

    private fun releasePlaybackLocks() {
        lastWakeLockTrackId = null
        runCatching {
            if (playbackWifiLock?.isHeld == true) playbackWifiLock?.release()
        }
        playbackWifiLock = null
        runCatching {
            if (playbackWakeLock?.isHeld == true) playbackWakeLock?.release()
        }
        playbackWakeLock = null
    }

    private class SessionForwardingPlayer(
        private val controller: PlayerController,
        private val castManager: CastManager,
        delegate: Player
    ) : ForwardingPlayer(delegate) {
        private val listeners = CopyOnWriteArraySet<Player.Listener>()
        private val gatedDelegateWrappers = ConcurrentHashMap<Player.Listener, Player.Listener>()

        private var sessionUiState: PlayerUiState = PlayerUiState()
        private var castManagerState: CastUiState = CastUiState()
        private var overrideMode: SessionOverrideMode = SessionOverrideMode.NONE
        private var lastSnapshot = CastSessionSnapshot(
            isCastActive = false,
            overrideMode = SessionOverrideMode.NONE,
            trackId = null,
            playbackState = Player.STATE_IDLE,
            playWhenReady = false,
            isPlaying = false,
            durationMs = 0L,
            playbackSpeed = 1.0f,
            deviceVolumePercent = 100,
            canSkipNext = false,
            canSkipPrevious = false,
            hasPreviousTrackItem = false
        )
        private var anchorPositionMs: Long = 0L
        private var anchorElapsedRealtimeMs: Long = SystemClock.elapsedRealtime()
        private var prevUiPositionMs: Long = -1L

        private fun liveOverrideMode(): SessionOverrideMode {
            if (overrideMode != SessionOverrideMode.NONE) return overrideMode
            return PlaybackBackgroundPolicy.resolveSessionOverrideMode(
                isCastConnected = castManager.isConnected,
                uiState = controller.uiState.value
            )
        }

        private fun currentUiState(): PlayerUiState =
            if (overrideMode != SessionOverrideMode.NONE) sessionUiState else controller.uiState.value

        private fun effectiveMetadata(fallback: MediaMetadata = super.getMediaMetadata()): MediaMetadata {
            val rich = controller.currentMediaMetadata.value
            return if (rich != MediaMetadata.EMPTY) rich else fallback
        }

        private fun buildSyntheticMedia3Item(uiState: PlayerUiState = currentUiState()): Media3Item? {
            val item = uiState.currentItem ?: return null
            return Media3Item.Builder()
                .setMediaId(item.id)
                .setMediaMetadata(effectiveMetadata(MediaMetadata.EMPTY))
                .build()
        }

        private fun buildSyntheticTimeline(uiState: PlayerUiState = currentUiState()): Timeline {
            val mediaItem = buildSyntheticMedia3Item(uiState) ?: return Timeline.EMPTY
            val durMs = uiState.durationMs
            val durUs = if (durMs > 0L) durMs * 1000L else C.TIME_UNSET
            return SinglePeriodTimeline(
                durUs,
                durMs > 0L,
                false,
                false,
                null,
                mediaItem
            )
        }

        private inner class GatedDelegateListener(
            private val target: Player.Listener
        ) : Player.Listener {
            private fun passThrough(): Boolean = liveOverrideMode() == SessionOverrideMode.NONE

            override fun onEvents(player: Player, events: Player.Events) {
                if (passThrough()) target.onEvents(this@SessionForwardingPlayer, events)
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (passThrough()) target.onTimelineChanged(timeline, reason)
            }

            override fun onMediaItemTransition(mediaItem: Media3Item?, reason: Int) {
                if (passThrough()) target.onMediaItemTransition(mediaItem, reason)
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (passThrough()) target.onTracksChanged(tracks)
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                if (passThrough()) target.onMediaMetadataChanged(mediaMetadata)
            }

            override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) {
                if (passThrough()) target.onPlaylistMetadataChanged(mediaMetadata)
            }

            override fun onIsLoadingChanged(isLoading: Boolean) {
                if (passThrough()) target.onIsLoadingChanged(isLoading)
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Java")
            override fun onLoadingChanged(isLoading: Boolean) {
                if (passThrough()) target.onLoadingChanged(isLoading)
            }

            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                if (passThrough()) target.onAvailableCommandsChanged(availableCommands)
            }

            override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
                if (passThrough()) target.onTrackSelectionParametersChanged(parameters)
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Java")
            override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
                if (passThrough()) target.onPlayerStateChanged(playWhenReady, playbackState)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (passThrough()) target.onPlaybackStateChanged(playbackState)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (passThrough()) target.onPlayWhenReadyChanged(playWhenReady, reason)
            }

            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                if (passThrough()) target.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (passThrough()) target.onIsPlayingChanged(isPlaying)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                if (passThrough()) target.onRepeatModeChanged(repeatMode)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                if (passThrough()) target.onShuffleModeEnabledChanged(shuffleModeEnabled)
            }

            override fun onPlayerError(error: PlaybackException) {
                if (passThrough()) target.onPlayerError(error)
            }

            override fun onPlayerErrorChanged(error: PlaybackException?) {
                if (passThrough()) target.onPlayerErrorChanged(error)
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Java")
            override fun onPositionDiscontinuity(reason: Int) {
                if (passThrough()) target.onPositionDiscontinuity(reason)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (passThrough()) target.onPositionDiscontinuity(oldPosition, newPosition, reason)
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                if (passThrough()) target.onPlaybackParametersChanged(playbackParameters)
            }

            override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) {
                if (passThrough()) target.onSeekBackIncrementChanged(seekBackIncrementMs)
            }

            override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) {
                if (passThrough()) target.onSeekForwardIncrementChanged(seekForwardIncrementMs)
            }

            override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) {
                if (passThrough()) target.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (passThrough()) target.onAudioSessionIdChanged(audioSessionId)
            }

            override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) {
                if (passThrough()) target.onAudioAttributesChanged(audioAttributes)
            }

            override fun onVolumeChanged(volume: Float) {
                if (passThrough()) target.onVolumeChanged(volume)
            }

            override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) {
                if (passThrough()) target.onSkipSilenceEnabledChanged(skipSilenceEnabled)
            }

            override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) {
                if (passThrough()) target.onDeviceInfoChanged(deviceInfo)
            }

            override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
                if (passThrough()) target.onDeviceVolumeChanged(volume, muted)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (passThrough()) target.onVideoSizeChanged(videoSize)
            }

            override fun onSurfaceSizeChanged(width: Int, height: Int) {
                if (passThrough()) target.onSurfaceSizeChanged(width, height)
            }

            override fun onRenderedFirstFrame() {
                if (passThrough()) target.onRenderedFirstFrame()
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Java")
            override fun onCues(cues: MutableList<Cue>) {
                if (passThrough()) target.onCues(cues)
            }

            override fun onCues(cueGroup: CueGroup) {
                if (passThrough()) target.onCues(cueGroup)
            }

            override fun onMetadata(metadata: androidx.media3.common.Metadata) {
                if (passThrough()) target.onMetadata(metadata)
            }
        }

        override fun addListener(listener: Player.Listener) {
            listeners.add(listener)
            val wrapper = gatedDelegateWrappers.getOrPut(listener) { GatedDelegateListener(listener) }
            super.addListener(wrapper)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners.remove(listener)
            val wrapper = gatedDelegateWrappers.remove(listener) ?: listener
            super.removeListener(wrapper)
        }

        override fun play() {
            controller.play()
        }

        override fun pause() {
            controller.pause()
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            controller.setPlayWhenReady(playWhenReady)
        }

        override fun seekTo(positionMs: Long) {
            controller.seekTo(positionMs)
        }

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            controller.seekTo(positionMs)
        }

        override fun stop() {
            controller.stopPlayback()
        }

        override fun getPlaybackState(): Int = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getPlaybackState()
            SessionOverrideMode.LOCAL_LOADING -> Player.STATE_BUFFERING
            SessionOverrideMode.CAST -> {
                val ui = currentUiState()
                CastSessionSyncMath.computeCastPlaybackState(
                    hasItem = ui.currentItem != null,
                    isBuffering = ui.isBuffering,
                    isLoadingStream = ui.isLoadingStream
                )
            }
        }

        override fun getPlayWhenReady(): Boolean = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getPlayWhenReady()
            SessionOverrideMode.LOCAL_LOADING -> true
            SessionOverrideMode.CAST -> {
                val ui = currentUiState()
                CastSessionSyncMath.computeCastPlayWhenReady(
                    hasItem = ui.currentItem != null,
                    isPlaying = ui.isPlaying,
                    hasUserStartedPlayback = ui.hasUserStartedPlayback,
                    isBuffering = ui.isBuffering,
                    isLoadingStream = ui.isLoadingStream,
                    isAutoPlayPending = ui.isAutoPlayPending
                )
            }
        }

        override fun isPlaying(): Boolean = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.isPlaying()
            SessionOverrideMode.LOCAL_LOADING -> false
            SessionOverrideMode.CAST -> {
                val ui = currentUiState()
                ui.currentItem != null &&
                    ui.isPlaying &&
                    !ui.isBuffering &&
                    !ui.isLoadingStream
            }
        }

        override fun getPlaybackSuppressionReason(): Int = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getPlaybackSuppressionReason()
            SessionOverrideMode.LOCAL_LOADING, SessionOverrideMode.CAST -> PLAYBACK_SUPPRESSION_REASON_NONE
        }

        override fun getCurrentPosition(): Long = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getCurrentPosition()
            SessionOverrideMode.LOCAL_LOADING -> currentUiState().positionMs.coerceAtLeast(0L)
            SessionOverrideMode.CAST -> {
                val ui = currentUiState()
                CastSessionSyncMath.interpolatePositionMs(
                    anchorPositionMs = anchorPositionMs,
                    anchorElapsedRealtimeMs = anchorElapsedRealtimeMs,
                    nowElapsedRealtimeMs = SystemClock.elapsedRealtime(),
                    isPlaying = ui.isPlaying && !ui.isBuffering && !ui.isLoadingStream,
                    playbackSpeed = ui.playbackSpeed,
                    durationMs = ui.durationMs
                )
            }
        }

        override fun getContentPosition(): Long = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getContentPosition()
            SessionOverrideMode.LOCAL_LOADING, SessionOverrideMode.CAST -> currentPosition
        }

        override fun getDuration(): Long = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getDuration()
            SessionOverrideMode.LOCAL_LOADING, SessionOverrideMode.CAST ->
                currentUiState().durationMs.takeIf { it > 0L } ?: C.TIME_UNSET
        }

        override fun getBufferedPosition(): Long = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getBufferedPosition()
            SessionOverrideMode.LOCAL_LOADING -> currentUiState().positionMs.coerceAtLeast(0L)
            SessionOverrideMode.CAST ->
                duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: currentPosition
        }

        override fun getContentBufferedPosition(): Long = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getContentBufferedPosition()
            SessionOverrideMode.LOCAL_LOADING, SessionOverrideMode.CAST -> bufferedPosition
        }

        override fun isCurrentMediaItemSeekable(): Boolean = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.isCurrentMediaItemSeekable()
            SessionOverrideMode.LOCAL_LOADING -> false
            SessionOverrideMode.CAST -> currentUiState().durationMs > 0L
        }

        override fun isPlayingAd(): Boolean = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.isPlayingAd()
            SessionOverrideMode.LOCAL_LOADING, SessionOverrideMode.CAST -> false
        }

        override fun getPlaybackParameters(): PlaybackParameters = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getPlaybackParameters()
            SessionOverrideMode.LOCAL_LOADING, SessionOverrideMode.CAST ->
                PlaybackParameters(currentUiState().playbackSpeed.coerceIn(0.25f, 2.5f))
        }

        override fun setPlaybackSpeed(speed: Float) {
            if (liveOverrideMode() != SessionOverrideMode.CAST) {
                super.setPlaybackSpeed(speed)
            } else {
                controller.setPlaybackSpeed(speed)
            }
        }

        override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
            if (liveOverrideMode() != SessionOverrideMode.CAST) {
                super.setPlaybackParameters(playbackParameters)
            } else {
                controller.setPlaybackSpeed(playbackParameters.speed)
            }
        }

        override fun getCurrentTimeline(): Timeline = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getCurrentTimeline()
            SessionOverrideMode.LOCAL_LOADING, SessionOverrideMode.CAST -> buildSyntheticTimeline()
        }

        override fun getMediaItemCount(): Int = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getMediaItemCount()
            SessionOverrideMode.LOCAL_LOADING, SessionOverrideMode.CAST ->
                if (currentUiState().currentItem != null) 1 else 0
        }

        override fun getCurrentMediaItemIndex(): Int = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getCurrentMediaItemIndex()
            SessionOverrideMode.LOCAL_LOADING, SessionOverrideMode.CAST -> 0
        }

        override fun getCurrentPeriodIndex(): Int = when (liveOverrideMode()) {
            SessionOverrideMode.NONE -> super.getCurrentPeriodIndex()
            SessionOverrideMode.LOCAL_LOADING, SessionOverrideMode.CAST -> 0
        }

        override fun getDeviceInfo(): DeviceInfo {
            if (liveOverrideMode() != SessionOverrideMode.CAST) return super.getDeviceInfo()
            return DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
                .setMinVolume(0)
                .setMaxVolume(100)
                .build()
        }

        override fun getDeviceVolume(): Int {
            if (liveOverrideMode() != SessionOverrideMode.CAST) return super.getDeviceVolume()
            return CastSessionSyncMath.tvVolumeToPercent(castManagerState.tvVolume)
        }

        override fun setDeviceVolume(volume: Int) {
            if (liveOverrideMode() != SessionOverrideMode.CAST) {
                super.setDeviceVolume(volume)
            } else {
                castManager.setTvVolume(CastSessionSyncMath.percentToTvVolume(volume))
            }
        }

        override fun setDeviceVolume(volume: Int, flags: Int) {
            if (liveOverrideMode() != SessionOverrideMode.CAST) {
                super.setDeviceVolume(volume, flags)
            } else {
                castManager.setTvVolume(CastSessionSyncMath.percentToTvVolume(volume))
            }
        }

        override fun increaseDeviceVolume() {
            if (liveOverrideMode() != SessionOverrideMode.CAST) {
                super.increaseDeviceVolume()
            } else {
                castManager.setTvVolume(castManagerState.tvVolume + 0.05f)
            }
        }

        override fun increaseDeviceVolume(flags: Int) {
            increaseDeviceVolume()
        }

        override fun decreaseDeviceVolume() {
            if (liveOverrideMode() != SessionOverrideMode.CAST) {
                super.decreaseDeviceVolume()
            } else {
                castManager.setTvVolume(castManagerState.tvVolume - 0.05f)
            }
        }

        override fun decreaseDeviceVolume(flags: Int) {
            decreaseDeviceVolume()
        }

        override fun getMediaMetadata(): MediaMetadata = effectiveMetadata(super.getMediaMetadata())

        override fun getPlaylistMetadata(): MediaMetadata = effectiveMetadata(super.getPlaylistMetadata())

        override fun getCurrentMediaItem(): Media3Item? {
            if (liveOverrideMode() != SessionOverrideMode.NONE) return buildSyntheticMedia3Item()
            val current = super.getCurrentMediaItem() ?: return null
            val rich = controller.currentMediaMetadata.value
            return if (rich != MediaMetadata.EMPTY) {
                current.buildUpon().setMediaMetadata(rich).build()
            } else {
                current
            }
        }

        override fun getMediaItemAt(index: Int): Media3Item {
            if (liveOverrideMode() != SessionOverrideMode.NONE) {
                return if (index == 0) (buildSyntheticMedia3Item() ?: Media3Item.EMPTY) else Media3Item.EMPTY
            }
            val item = super.getMediaItemAt(index)
            val rich = controller.currentMediaMetadata.value
            return if (index == currentMediaItemIndex && rich != MediaMetadata.EMPTY) {
                item.buildUpon().setMediaMetadata(rich).build()
            } else {
                item
            }
        }

        override fun getAvailableCommands(): Player.Commands {
            val mode = liveOverrideMode()
            val builder = super.getAvailableCommands().buildUpon()
            builder.add(COMMAND_GET_CURRENT_MEDIA_ITEM)
            builder.add(COMMAND_GET_METADATA)
            when (mode) {
                SessionOverrideMode.CAST -> {
                    builder.add(COMMAND_PLAY_PAUSE)
                    builder.add(COMMAND_PREPARE)
                    builder.add(COMMAND_STOP)
                    builder.add(COMMAND_GET_TIMELINE)
                    builder.add(COMMAND_SET_SPEED_AND_PITCH)
                    builder.add(COMMAND_GET_DEVICE_VOLUME)
                    builder.add(COMMAND_ADJUST_DEVICE_VOLUME)
                    if (currentUiState().durationMs > 0L) {
                        builder.add(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                        builder.add(COMMAND_SEEK_TO_DEFAULT_POSITION)
                    } else {
                        builder.remove(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                        builder.remove(COMMAND_SEEK_TO_DEFAULT_POSITION)
                    }
                }
                SessionOverrideMode.LOCAL_LOADING -> {
                    builder.add(COMMAND_PLAY_PAUSE)
                    builder.add(COMMAND_PREPARE)
                    builder.add(COMMAND_STOP)
                    builder.add(COMMAND_GET_TIMELINE)
                }
                SessionOverrideMode.NONE -> Unit
            }
            if (controller.canSkipNext()) {
                builder.add(COMMAND_SEEK_TO_NEXT)
                builder.add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            } else {
                builder.remove(COMMAND_SEEK_TO_NEXT)
                builder.remove(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            }
            if (controller.canSkipPrevious()) {
                builder.add(COMMAND_SEEK_TO_PREVIOUS)
                if (controller.hasPreviousTrackItem()) {
                    builder.add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                } else {
                    builder.remove(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                }
            } else {
                builder.remove(COMMAND_SEEK_TO_PREVIOUS)
                builder.remove(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            }
            return builder.build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            val mode = liveOverrideMode()
            return when (command) {
                COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_METADATA -> true
                COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_GET_TIMELINE ->
                    if (mode != SessionOverrideMode.NONE) true else super.isCommandAvailable(command)
                COMMAND_SET_SPEED_AND_PITCH, COMMAND_GET_DEVICE_VOLUME, COMMAND_ADJUST_DEVICE_VOLUME ->
                    if (mode == SessionOverrideMode.CAST) true else super.isCommandAvailable(command)
                COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_TO_DEFAULT_POSITION ->
                    when (mode) {
                        SessionOverrideMode.CAST -> currentUiState().durationMs > 0L
                        SessionOverrideMode.LOCAL_LOADING -> false
                        SessionOverrideMode.NONE -> super.isCommandAvailable(command)
                    }
                COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> controller.canSkipNext()
                COMMAND_SEEK_TO_PREVIOUS -> controller.canSkipPrevious()
                COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> controller.hasPreviousTrackItem()
                else -> super.isCommandAvailable(command)
            }
        }

        override fun hasNextMediaItem(): Boolean = controller.canSkipNext()

        override fun hasPreviousMediaItem(): Boolean = controller.hasPreviousTrackItem()

        override fun seekToNext() {
            controller.skipNext()
        }

        override fun seekToNextMediaItem() {
            controller.skipNext()
        }

        override fun seekToPrevious() {
            controller.skipPrevious()
        }

        override fun seekToPreviousMediaItem() {
            controller.skipPrevious()
        }

        fun syncSessionState(uiState: PlayerUiState, castState: CastUiState) {
            val nowMs = SystemClock.elapsedRealtime()
            val nextMode = PlaybackBackgroundPolicy.resolveSessionOverrideMode(
                isCastConnected = castState.connectedDevice != null,
                uiState = uiState
            )
            val expectedPos = CastSessionSyncMath.interpolatePositionMs(
                anchorPositionMs = anchorPositionMs,
                anchorElapsedRealtimeMs = anchorElapsedRealtimeMs,
                nowElapsedRealtimeMs = nowMs,
                isPlaying = lastSnapshot.isPlaying,
                playbackSpeed = lastSnapshot.playbackSpeed,
                durationMs = lastSnapshot.durationMs
            )

            sessionUiState = uiState
            castManagerState = castState
            overrideMode = nextMode

            val trackId = uiState.currentItem?.id
            val nextSnapshot = when (nextMode) {
                SessionOverrideMode.CAST -> CastSessionSnapshot(
                    isCastActive = true,
                    overrideMode = SessionOverrideMode.CAST,
                    trackId = trackId,
                    playbackState = CastSessionSyncMath.computeCastPlaybackState(
                        hasItem = trackId != null,
                        isBuffering = uiState.isBuffering,
                        isLoadingStream = uiState.isLoadingStream
                    ),
                    playWhenReady = CastSessionSyncMath.computeCastPlayWhenReady(
                        hasItem = trackId != null,
                        isPlaying = uiState.isPlaying,
                        hasUserStartedPlayback = uiState.hasUserStartedPlayback,
                        isBuffering = uiState.isBuffering,
                        isLoadingStream = uiState.isLoadingStream,
                        isAutoPlayPending = uiState.isAutoPlayPending
                    ),
                    isPlaying = trackId != null &&
                        uiState.isPlaying &&
                        !uiState.isBuffering &&
                        !uiState.isLoadingStream,
                    durationMs = uiState.durationMs,
                    playbackSpeed = uiState.playbackSpeed,
                    deviceVolumePercent = CastSessionSyncMath.tvVolumeToPercent(castState.tvVolume),
                    canSkipNext = controller.canSkipNext(),
                    canSkipPrevious = controller.canSkipPrevious(),
                    hasPreviousTrackItem = controller.hasPreviousTrackItem()
                )
                SessionOverrideMode.LOCAL_LOADING -> CastSessionSnapshot(
                    isCastActive = false,
                    overrideMode = SessionOverrideMode.LOCAL_LOADING,
                    trackId = trackId,
                    playbackState = Player.STATE_BUFFERING,
                    playWhenReady = true,
                    isPlaying = false,
                    durationMs = uiState.durationMs,
                    playbackSpeed = uiState.playbackSpeed,
                    deviceVolumePercent = super.getDeviceVolume(),
                    canSkipNext = controller.canSkipNext(),
                    canSkipPrevious = controller.canSkipPrevious(),
                    hasPreviousTrackItem = controller.hasPreviousTrackItem()
                )
                SessionOverrideMode.NONE -> CastSessionSnapshot(
                    isCastActive = false,
                    overrideMode = SessionOverrideMode.NONE,
                    trackId = null,
                    playbackState = super.getPlaybackState(),
                    playWhenReady = super.getPlayWhenReady(),
                    isPlaying = super.isPlaying(),
                    durationMs = 0L,
                    playbackSpeed = super.getPlaybackParameters().speed,
                    deviceVolumePercent = super.getDeviceVolume(),
                    canSkipNext = controller.canSkipNext(),
                    canSkipPrevious = controller.canSkipPrevious(),
                    hasPreviousTrackItem = controller.hasPreviousTrackItem()
                )
            }

            val prev = lastSnapshot
            val anchorChanged = uiState.positionMs != prevUiPositionMs ||
                nextSnapshot.isPlaying != prev.isPlaying ||
                nextSnapshot.trackId != prev.trackId ||
                nextSnapshot.overrideMode != prev.overrideMode

            val discontinuity = nextMode == SessionOverrideMode.CAST &&
                prev.overrideMode == SessionOverrideMode.CAST &&
                nextSnapshot.trackId == prev.trackId &&
                uiState.positionMs != prevUiPositionMs &&
                CastSessionSyncMath.shouldEmitPositionDiscontinuity(expectedPos, uiState.positionMs)

            if (anchorChanged) {
                anchorPositionMs = uiState.positionMs.coerceAtLeast(0L)
                anchorElapsedRealtimeMs = nowMs
                prevUiPositionMs = uiState.positionMs
            }

            lastSnapshot = nextSnapshot
            if (listeners.isEmpty()) return

            val flags = FlagSet.Builder()
            val modeChanged = nextSnapshot.overrideMode != prev.overrideMode
            when (nextSnapshot.overrideMode) {
                SessionOverrideMode.CAST -> {
                    val trackChanged = modeChanged || nextSnapshot.trackId != prev.trackId
                    val timelineChanged = trackChanged || (prev.durationMs <= 0L && nextSnapshot.durationMs > 0L)
                    val nextItem = buildSyntheticMedia3Item(uiState)

                    if (timelineChanged) {
                        val timeline = buildSyntheticTimeline(uiState)
                        val reason = if (modeChanged) TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED else TIMELINE_CHANGE_REASON_SOURCE_UPDATE
                        flags.add(EVENT_TIMELINE_CHANGED)
                        listeners.forEach { it.onTimelineChanged(timeline, reason) }
                    }
                    if (trackChanged) {
                        flags.add(EVENT_MEDIA_ITEM_TRANSITION)
                        listeners.forEach { it.onMediaItemTransition(nextItem, MEDIA_ITEM_TRANSITION_REASON_AUTO) }
                    }
                    if (discontinuity) {
                        val oldInfo = Player.PositionInfo(null, 0, nextItem, null, 0, expectedPos, expectedPos, C.INDEX_UNSET, C.INDEX_UNSET)
                        val newInfo = Player.PositionInfo(null, 0, nextItem, null, 0, uiState.positionMs, uiState.positionMs, C.INDEX_UNSET, C.INDEX_UNSET)
                        flags.add(EVENT_POSITION_DISCONTINUITY)
                        listeners.forEach { it.onPositionDiscontinuity(oldInfo, newInfo, DISCONTINUITY_REASON_SEEK) }
                    }
                    if (modeChanged || nextSnapshot.playbackState != prev.playbackState) {
                        flags.add(EVENT_PLAYBACK_STATE_CHANGED)
                        listeners.forEach { it.onPlaybackStateChanged(nextSnapshot.playbackState) }
                    }
                    if (modeChanged || nextSnapshot.playWhenReady != prev.playWhenReady) {
                        flags.add(EVENT_PLAY_WHEN_READY_CHANGED)
                        listeners.forEach {
                            it.onPlayWhenReadyChanged(nextSnapshot.playWhenReady, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                        }
                    }
                    if (modeChanged || nextSnapshot.isPlaying != prev.isPlaying) {
                        flags.add(EVENT_IS_PLAYING_CHANGED)
                        listeners.forEach { it.onIsPlayingChanged(nextSnapshot.isPlaying) }
                    }
                    if (modeChanged || nextSnapshot.playbackSpeed != prev.playbackSpeed) {
                        val params = PlaybackParameters(nextSnapshot.playbackSpeed.coerceIn(0.25f, 2.5f))
                        flags.add(EVENT_PLAYBACK_PARAMETERS_CHANGED)
                        listeners.forEach { it.onPlaybackParametersChanged(params) }
                    }
                    if (modeChanged) {
                        val devInfo = deviceInfo
                        flags.add(EVENT_DEVICE_INFO_CHANGED)
                        listeners.forEach { it.onDeviceInfoChanged(devInfo) }
                    }
                    if (modeChanged || nextSnapshot.deviceVolumePercent != prev.deviceVolumePercent) {
                        flags.add(EVENT_DEVICE_VOLUME_CHANGED)
                        listeners.forEach { it.onDeviceVolumeChanged(nextSnapshot.deviceVolumePercent, false) }
                    }
                    if (modeChanged ||
                        nextSnapshot.canSkipNext != prev.canSkipNext ||
                        nextSnapshot.canSkipPrevious != prev.canSkipPrevious ||
                        nextSnapshot.hasPreviousTrackItem != prev.hasPreviousTrackItem ||
                        (prev.durationMs <= 0L && nextSnapshot.durationMs > 0L)
                    ) {
                        val cmds = availableCommands
                        flags.add(EVENT_AVAILABLE_COMMANDS_CHANGED)
                        listeners.forEach { it.onAvailableCommandsChanged(cmds) }
                    }
                    if (modeChanged || trackChanged) {
                        val meta = effectiveMetadata(MediaMetadata.EMPTY)
                        flags.add(EVENT_MEDIA_METADATA_CHANGED)
                        listeners.forEach { it.onMediaMetadataChanged(meta) }
                    }
                }
                SessionOverrideMode.LOCAL_LOADING -> {
                    val trackChanged = modeChanged || nextSnapshot.trackId != prev.trackId
                    val timelineChanged = trackChanged || (prev.durationMs <= 0L && nextSnapshot.durationMs > 0L)
                    val nextItem = buildSyntheticMedia3Item(uiState)
                    val leftCast = prev.overrideMode == SessionOverrideMode.CAST

                    if (timelineChanged) {
                        val timeline = buildSyntheticTimeline(uiState)
                        val reason = if (modeChanged) TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED else TIMELINE_CHANGE_REASON_SOURCE_UPDATE
                        flags.add(EVENT_TIMELINE_CHANGED)
                        listeners.forEach { it.onTimelineChanged(timeline, reason) }
                    }
                    if (trackChanged) {
                        flags.add(EVENT_MEDIA_ITEM_TRANSITION)
                        listeners.forEach { it.onMediaItemTransition(nextItem, MEDIA_ITEM_TRANSITION_REASON_AUTO) }
                    }
                    if (modeChanged || nextSnapshot.playbackState != prev.playbackState) {
                        flags.add(EVENT_PLAYBACK_STATE_CHANGED)
                        listeners.forEach { it.onPlaybackStateChanged(nextSnapshot.playbackState) }
                    }
                    if (modeChanged || nextSnapshot.playWhenReady != prev.playWhenReady) {
                        flags.add(EVENT_PLAY_WHEN_READY_CHANGED)
                        listeners.forEach {
                            it.onPlayWhenReadyChanged(nextSnapshot.playWhenReady, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                        }
                    }
                    if (modeChanged || nextSnapshot.isPlaying != prev.isPlaying) {
                        flags.add(EVENT_IS_PLAYING_CHANGED)
                        listeners.forEach { it.onIsPlayingChanged(nextSnapshot.isPlaying) }
                    }
                    if (leftCast) {
                        val devInfo = super.getDeviceInfo()
                        val devVol = super.getDeviceVolume()
                        flags.add(EVENT_DEVICE_INFO_CHANGED)
                        flags.add(EVENT_DEVICE_VOLUME_CHANGED)
                        listeners.forEach {
                            it.onDeviceInfoChanged(devInfo)
                            it.onDeviceVolumeChanged(devVol, false)
                        }
                    }
                    if (modeChanged ||
                        nextSnapshot.canSkipNext != prev.canSkipNext ||
                        nextSnapshot.canSkipPrevious != prev.canSkipPrevious ||
                        nextSnapshot.hasPreviousTrackItem != prev.hasPreviousTrackItem
                    ) {
                        val cmds = availableCommands
                        flags.add(EVENT_AVAILABLE_COMMANDS_CHANGED)
                        listeners.forEach { it.onAvailableCommandsChanged(cmds) }
                    }
                    if (modeChanged || trackChanged) {
                        val meta = effectiveMetadata(MediaMetadata.EMPTY)
                        flags.add(EVENT_MEDIA_METADATA_CHANGED)
                        listeners.forEach { it.onMediaMetadataChanged(meta) }
                    }
                }
                SessionOverrideMode.NONE -> if (modeChanged) {
                    val leftCast = prev.overrideMode == SessionOverrideMode.CAST
                    val timeline = super.getCurrentTimeline()
                    val curItem = currentMediaItem
                    val cmds = availableCommands
                    val meta = effectiveMetadata(super.getMediaMetadata())
                    flags.addAll(
                        EVENT_TIMELINE_CHANGED,
                        EVENT_MEDIA_ITEM_TRANSITION,
                        EVENT_PLAYBACK_STATE_CHANGED,
                        EVENT_PLAY_WHEN_READY_CHANGED,
                        EVENT_IS_PLAYING_CHANGED,
                        EVENT_AVAILABLE_COMMANDS_CHANGED,
                        EVENT_MEDIA_METADATA_CHANGED
                    )
                    if (leftCast) {
                        flags.addAll(EVENT_DEVICE_INFO_CHANGED, EVENT_DEVICE_VOLUME_CHANGED)
                    }
                    val devInfo = if (leftCast) super.getDeviceInfo() else null
                    val devVol = if (leftCast) super.getDeviceVolume() else 0
                    listeners.forEach { listener ->
                        listener.onTimelineChanged(timeline, TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
                        listener.onMediaItemTransition(curItem, MEDIA_ITEM_TRANSITION_REASON_AUTO)
                        listener.onPlaybackStateChanged(super.getPlaybackState())
                        listener.onPlayWhenReadyChanged(super.getPlayWhenReady(), PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                        listener.onIsPlayingChanged(super.isPlaying())
                        if (leftCast && devInfo != null) {
                            listener.onDeviceInfoChanged(devInfo)
                            listener.onDeviceVolumeChanged(devVol, false)
                        }
                        listener.onAvailableCommandsChanged(cmds)
                        listener.onMediaMetadataChanged(meta)
                    }
                }
            }

            val events = Player.Events(flags.build())
            if (events.size() > 0) {
                listeners.forEach { it.onEvents(this, events) }
            }
        }

        fun notifyMetadataChanged(metadata: MediaMetadata) {
            val resolved = if (metadata != MediaMetadata.EMPTY) metadata else super.getMediaMetadata()
            val events = Player.Events(
                FlagSet.Builder()
                    .add(Player.EVENT_MEDIA_METADATA_CHANGED)
                    .build()
            )
            listeners.forEach { listener ->
                listener.onMediaMetadataChanged(resolved)
                listener.onEvents(this, events)
            }
        }

        fun notifyAvailableCommandsChanged() {
            val commands = availableCommands
            val events = Player.Events(
                FlagSet.Builder()
                    .add(Player.EVENT_AVAILABLE_COMMANDS_CHANGED)
                    .build()
            )
            listeners.forEach { listener ->
                listener.onAvailableCommandsChanged(commands)
                listener.onEvents(this, events)
            }
        }
    }
}
