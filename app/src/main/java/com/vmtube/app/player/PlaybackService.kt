package com.vmtube.app.player

import android.app.PendingIntent
import android.content.Intent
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
                    forwardingPlayer?.syncCastState(ui, cast)
                }
        }
    }

    private fun attachActiveDeck(controller: PlayerController, castMgr: CastManager, deck: Player) {
        if (attachedDeck === deck && mediaSession != null) return
        exoMetadataGuardListener?.let { listener ->
            attachedDeck?.removeListener(listener)
        }
        val newSessionPlayer = SessionForwardingPlayer(controller, castMgr, deck)
        newSessionPlayer.syncCastState(controller.uiState.value, castMgr.state.value)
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

    private class SessionForwardingPlayer(
        private val controller: PlayerController,
        private val castManager: CastManager,
        delegate: Player
    ) : ForwardingPlayer(delegate) {
        private val listeners = CopyOnWriteArraySet<Player.Listener>()
        private val gatedDelegateWrappers = ConcurrentHashMap<Player.Listener, Player.Listener>()

        private var castUiState: PlayerUiState = PlayerUiState()
        private var castManagerState: CastUiState = CastUiState()
        private var isCastActive: Boolean = false
        private var lastSnapshot = CastSessionSnapshot(
            isCastActive = false,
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

        private fun effectiveMetadata(fallback: MediaMetadata = super.getMediaMetadata()): MediaMetadata {
            val rich = controller.currentMediaMetadata.value
            return if (rich != MediaMetadata.EMPTY) rich else fallback
        }

        private fun buildCastMedia3Item(): Media3Item? {
            val item = castUiState.currentItem ?: return null
            return Media3Item.Builder()
                .setMediaId(item.id)
                .setMediaMetadata(effectiveMetadata(MediaMetadata.EMPTY))
                .build()
        }

        private fun buildCastTimeline(): Timeline {
            val mediaItem = buildCastMedia3Item() ?: return Timeline.EMPTY
            val durMs = castUiState.durationMs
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
            override fun onEvents(player: Player, events: Player.Events) {
                if (!isCastActive) target.onEvents(this@SessionForwardingPlayer, events)
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (!isCastActive) target.onTimelineChanged(timeline, reason)
            }

            override fun onMediaItemTransition(mediaItem: Media3Item?, reason: Int) {
                if (!isCastActive) target.onMediaItemTransition(mediaItem, reason)
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (!isCastActive) target.onTracksChanged(tracks)
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                if (!isCastActive) target.onMediaMetadataChanged(mediaMetadata)
            }

            override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) {
                if (!isCastActive) target.onPlaylistMetadataChanged(mediaMetadata)
            }

            override fun onIsLoadingChanged(isLoading: Boolean) {
                if (!isCastActive) target.onIsLoadingChanged(isLoading)
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Java")
            override fun onLoadingChanged(isLoading: Boolean) {
                if (!isCastActive) target.onLoadingChanged(isLoading)
            }

            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                if (!isCastActive) target.onAvailableCommandsChanged(availableCommands)
            }

            override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
                if (!isCastActive) target.onTrackSelectionParametersChanged(parameters)
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Java")
            override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
                if (!isCastActive) target.onPlayerStateChanged(playWhenReady, playbackState)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (!isCastActive) target.onPlaybackStateChanged(playbackState)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!isCastActive) target.onPlayWhenReadyChanged(playWhenReady, reason)
            }

            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                if (!isCastActive) target.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isCastActive) target.onIsPlayingChanged(isPlaying)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                if (!isCastActive) target.onRepeatModeChanged(repeatMode)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                if (!isCastActive) target.onShuffleModeEnabledChanged(shuffleModeEnabled)
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!isCastActive) target.onPlayerError(error)
            }

            override fun onPlayerErrorChanged(error: PlaybackException?) {
                if (!isCastActive) target.onPlayerErrorChanged(error)
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Java")
            override fun onPositionDiscontinuity(reason: Int) {
                if (!isCastActive) target.onPositionDiscontinuity(reason)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (!isCastActive) target.onPositionDiscontinuity(oldPosition, newPosition, reason)
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                if (!isCastActive) target.onPlaybackParametersChanged(playbackParameters)
            }

            override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) {
                if (!isCastActive) target.onSeekBackIncrementChanged(seekBackIncrementMs)
            }

            override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) {
                if (!isCastActive) target.onSeekForwardIncrementChanged(seekForwardIncrementMs)
            }

            override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) {
                if (!isCastActive) target.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (!isCastActive) target.onAudioSessionIdChanged(audioSessionId)
            }

            override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) {
                if (!isCastActive) target.onAudioAttributesChanged(audioAttributes)
            }

            override fun onVolumeChanged(volume: Float) {
                if (!isCastActive) target.onVolumeChanged(volume)
            }

            override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) {
                if (!isCastActive) target.onSkipSilenceEnabledChanged(skipSilenceEnabled)
            }

            override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) {
                if (!isCastActive) target.onDeviceInfoChanged(deviceInfo)
            }

            override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
                if (!isCastActive) target.onDeviceVolumeChanged(volume, muted)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (!isCastActive) target.onVideoSizeChanged(videoSize)
            }

            override fun onSurfaceSizeChanged(width: Int, height: Int) {
                if (!isCastActive) target.onSurfaceSizeChanged(width, height)
            }

            override fun onRenderedFirstFrame() {
                if (!isCastActive) target.onRenderedFirstFrame()
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Java")
            override fun onCues(cues: MutableList<Cue>) {
                if (!isCastActive) target.onCues(cues)
            }

            override fun onCues(cueGroup: CueGroup) {
                if (!isCastActive) target.onCues(cueGroup)
            }

            override fun onMetadata(metadata: androidx.media3.common.Metadata) {
                if (!isCastActive) target.onMetadata(metadata)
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

        override fun getPlaybackState(): Int {
            if (!isCastActive) return super.getPlaybackState()
            return CastSessionSyncMath.computeCastPlaybackState(
                hasItem = castUiState.currentItem != null,
                isBuffering = castUiState.isBuffering,
                isLoadingStream = castUiState.isLoadingStream
            )
        }

        override fun getPlayWhenReady(): Boolean {
            if (!isCastActive) return super.getPlayWhenReady()
            return CastSessionSyncMath.computeCastPlayWhenReady(
                hasItem = castUiState.currentItem != null,
                isPlaying = castUiState.isPlaying,
                hasUserStartedPlayback = castUiState.hasUserStartedPlayback,
                isBuffering = castUiState.isBuffering,
                isLoadingStream = castUiState.isLoadingStream
            )
        }

        override fun isPlaying(): Boolean {
            if (!isCastActive) return super.isPlaying()
            return castUiState.currentItem != null &&
                castUiState.isPlaying &&
                !castUiState.isBuffering &&
                !castUiState.isLoadingStream
        }

        override fun getPlaybackSuppressionReason(): Int {
            if (!isCastActive) return super.getPlaybackSuppressionReason()
            return PLAYBACK_SUPPRESSION_REASON_NONE
        }

        override fun getCurrentPosition(): Long {
            if (!isCastActive) return super.getCurrentPosition()
            return CastSessionSyncMath.interpolatePositionMs(
                anchorPositionMs = anchorPositionMs,
                anchorElapsedRealtimeMs = anchorElapsedRealtimeMs,
                nowElapsedRealtimeMs = SystemClock.elapsedRealtime(),
                isPlaying = castUiState.isPlaying && !castUiState.isBuffering && !castUiState.isLoadingStream,
                playbackSpeed = castUiState.playbackSpeed,
                durationMs = castUiState.durationMs
            )
        }

        override fun getContentPosition(): Long {
            if (!isCastActive) return super.getContentPosition()
            return currentPosition
        }

        override fun getDuration(): Long {
            if (!isCastActive) return super.getDuration()
            return castUiState.durationMs.takeIf { it > 0L } ?: C.TIME_UNSET
        }

        override fun getBufferedPosition(): Long {
            if (!isCastActive) return super.getBufferedPosition()
            return duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: currentPosition
        }

        override fun getContentBufferedPosition(): Long {
            if (!isCastActive) return super.getContentBufferedPosition()
            return bufferedPosition
        }

        override fun isCurrentMediaItemSeekable(): Boolean {
            if (!isCastActive) return super.isCurrentMediaItemSeekable()
            return castUiState.durationMs > 0L
        }

        override fun isPlayingAd(): Boolean {
            if (!isCastActive) return super.isPlayingAd()
            return false
        }

        override fun getPlaybackParameters(): PlaybackParameters {
            if (!isCastActive) return super.getPlaybackParameters()
            return PlaybackParameters(castUiState.playbackSpeed.coerceIn(0.25f, 2.5f))
        }

        override fun setPlaybackSpeed(speed: Float) {
            if (!isCastActive) {
                super.setPlaybackSpeed(speed)
            } else {
                controller.setPlaybackSpeed(speed)
            }
        }

        override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
            if (!isCastActive) {
                super.setPlaybackParameters(playbackParameters)
            } else {
                controller.setPlaybackSpeed(playbackParameters.speed)
            }
        }

        override fun getCurrentTimeline(): Timeline {
            if (!isCastActive) return super.getCurrentTimeline()
            return buildCastTimeline()
        }

        override fun getMediaItemCount(): Int {
            if (!isCastActive) return super.getMediaItemCount()
            return if (castUiState.currentItem != null) 1 else 0
        }

        override fun getCurrentMediaItemIndex(): Int {
            if (!isCastActive) return super.getCurrentMediaItemIndex()
            return 0
        }

        override fun getCurrentPeriodIndex(): Int {
            if (!isCastActive) return super.getCurrentPeriodIndex()
            return 0
        }

        override fun getDeviceInfo(): DeviceInfo {
            if (!isCastActive) return super.getDeviceInfo()
            return DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
                .setMinVolume(0)
                .setMaxVolume(100)
                .build()
        }

        override fun getDeviceVolume(): Int {
            if (!isCastActive) return super.getDeviceVolume()
            return CastSessionSyncMath.tvVolumeToPercent(castManagerState.tvVolume)
        }

        override fun setDeviceVolume(volume: Int) {
            if (!isCastActive) {
                super.setDeviceVolume(volume)
            } else {
                castManager.setTvVolume(CastSessionSyncMath.percentToTvVolume(volume))
            }
        }

        override fun setDeviceVolume(volume: Int, flags: Int) {
            if (!isCastActive) {
                super.setDeviceVolume(volume, flags)
            } else {
                castManager.setTvVolume(CastSessionSyncMath.percentToTvVolume(volume))
            }
        }

        override fun increaseDeviceVolume() {
            if (!isCastActive) {
                super.increaseDeviceVolume()
            } else {
                castManager.setTvVolume(castManagerState.tvVolume + 0.05f)
            }
        }

        override fun increaseDeviceVolume(flags: Int) {
            increaseDeviceVolume()
        }

        override fun decreaseDeviceVolume() {
            if (!isCastActive) {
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
            if (isCastActive) return buildCastMedia3Item()
            val current = super.getCurrentMediaItem() ?: return null
            val rich = controller.currentMediaMetadata.value
            return if (rich != MediaMetadata.EMPTY) {
                current.buildUpon().setMediaMetadata(rich).build()
            } else {
                current
            }
        }

        override fun getMediaItemAt(index: Int): Media3Item {
            if (isCastActive) {
                return if (index == 0) (buildCastMedia3Item() ?: Media3Item.EMPTY) else Media3Item.EMPTY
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
            val builder = super.getAvailableCommands().buildUpon()
            builder.add(COMMAND_GET_CURRENT_MEDIA_ITEM)
            builder.add(COMMAND_GET_METADATA)
            if (isCastActive) {
                builder.add(COMMAND_PLAY_PAUSE)
                builder.add(COMMAND_PREPARE)
                builder.add(COMMAND_STOP)
                builder.add(COMMAND_GET_TIMELINE)
                builder.add(COMMAND_SET_SPEED_AND_PITCH)
                builder.add(COMMAND_GET_DEVICE_VOLUME)
                builder.add(COMMAND_ADJUST_DEVICE_VOLUME)
                if (castUiState.durationMs > 0L) {
                    builder.add(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    builder.add(COMMAND_SEEK_TO_DEFAULT_POSITION)
                } else {
                    builder.remove(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    builder.remove(COMMAND_SEEK_TO_DEFAULT_POSITION)
                }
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

        override fun isCommandAvailable(command: Int): Boolean = when (command) {
            COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_METADATA -> true
            COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_GET_TIMELINE,
            COMMAND_SET_SPEED_AND_PITCH, COMMAND_GET_DEVICE_VOLUME, COMMAND_ADJUST_DEVICE_VOLUME ->
                if (isCastActive) true else super.isCommandAvailable(command)
            COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_TO_DEFAULT_POSITION ->
                if (isCastActive) castUiState.durationMs > 0L else super.isCommandAvailable(command)
            COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> controller.canSkipNext()
            COMMAND_SEEK_TO_PREVIOUS -> controller.canSkipPrevious()
            COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> controller.hasPreviousTrackItem()
            else -> super.isCommandAvailable(command)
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

        fun syncCastState(uiState: PlayerUiState, castState: CastUiState) {
            val nowMs = SystemClock.elapsedRealtime()
            val nextCastActive = castState.connectedDevice != null
            val expectedPos = CastSessionSyncMath.interpolatePositionMs(
                anchorPositionMs = anchorPositionMs,
                anchorElapsedRealtimeMs = anchorElapsedRealtimeMs,
                nowElapsedRealtimeMs = nowMs,
                isPlaying = lastSnapshot.isPlaying,
                playbackSpeed = lastSnapshot.playbackSpeed,
                durationMs = lastSnapshot.durationMs
            )

            castUiState = uiState
            castManagerState = castState
            isCastActive = nextCastActive

            val trackId = uiState.currentItem?.id
            val nextSnapshot = if (nextCastActive) {
                CastSessionSnapshot(
                    isCastActive = true,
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
                        isLoadingStream = uiState.isLoadingStream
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
            } else {
                CastSessionSnapshot(
                    isCastActive = false,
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
                nextSnapshot.isCastActive != prev.isCastActive

            val discontinuity = nextCastActive &&
                prev.isCastActive &&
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
            val modeChanged = nextSnapshot.isCastActive != prev.isCastActive
            if (nextSnapshot.isCastActive) {
                val trackChanged = modeChanged || nextSnapshot.trackId != prev.trackId
                val timelineChanged = trackChanged || (prev.durationMs <= 0L && nextSnapshot.durationMs > 0L)
                val nextItem = buildCastMedia3Item()

                if (timelineChanged) {
                    val timeline = buildCastTimeline()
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
            } else if (modeChanged) {
                val timeline = super.getCurrentTimeline()
                val curItem = currentMediaItem
                val cmds = availableCommands
                val devInfo = super.getDeviceInfo()
                val devVol = super.getDeviceVolume()
                val meta = effectiveMetadata(super.getMediaMetadata())
                flags.addAll(
                    EVENT_TIMELINE_CHANGED,
                    EVENT_MEDIA_ITEM_TRANSITION,
                    EVENT_PLAYBACK_STATE_CHANGED,
                    EVENT_PLAY_WHEN_READY_CHANGED,
                    EVENT_IS_PLAYING_CHANGED,
                    EVENT_DEVICE_INFO_CHANGED,
                    EVENT_DEVICE_VOLUME_CHANGED,
                    EVENT_AVAILABLE_COMMANDS_CHANGED,
                    EVENT_MEDIA_METADATA_CHANGED
                )
                listeners.forEach { listener ->
                    listener.onTimelineChanged(timeline, TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
                    listener.onMediaItemTransition(curItem, MEDIA_ITEM_TRANSITION_REASON_AUTO)
                    listener.onPlaybackStateChanged(super.getPlaybackState())
                    listener.onPlayWhenReadyChanged(super.getPlayWhenReady(), PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                    listener.onIsPlayingChanged(super.isPlaying())
                    listener.onDeviceInfoChanged(devInfo)
                    listener.onDeviceVolumeChanged(devVol, false)
                    listener.onAvailableCommandsChanged(cmds)
                    listener.onMediaMetadataChanged(meta)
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
