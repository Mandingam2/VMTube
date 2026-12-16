package com.vmtube.app.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.vmtube.app.MainActivity
import com.vmtube.app.VMTubeApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.Main.immediate)

    private var mediaSession: MediaSession? = null
    private var forwardingPlayer: SessionForwardingPlayer? = null
    private var playerController: PlayerController? = null
    private var attachedDeck: Player? = null
    private var exoMetadataGuardListener: Player.Listener? = null
    private var sessionActivityIntent: PendingIntent? = null

    override fun onCreate() {
        super.onCreate()
        val controller = VMTubeApplication.from(this).playerController
        playerController = controller

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        attachActiveDeck(controller, controller.activePlayer.value)

        serviceScope.launch {
            controller.activePlayer.collect { deck ->
                attachActiveDeck(controller, deck)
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
    }

    private fun attachActiveDeck(controller: PlayerController, deck: Player) {
        if (attachedDeck === deck && mediaSession != null) return
        exoMetadataGuardListener?.let { listener ->
            attachedDeck?.removeListener(listener)
        }
        val newSessionPlayer = SessionForwardingPlayer(controller, deck)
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
        delegate: Player
    ) : ForwardingPlayer(delegate) {
        private val listeners = CopyOnWriteArraySet<Player.Listener>()

        private fun effectiveMetadata(fallback: MediaMetadata = super.getMediaMetadata()): MediaMetadata {
            val rich = controller.currentMediaMetadata.value
            return if (rich != MediaMetadata.EMPTY) rich else fallback
        }

        override fun addListener(listener: Player.Listener) {
            listeners.add(listener)
            super.addListener(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners.remove(listener)
            super.removeListener(listener)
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

        override fun getMediaMetadata(): MediaMetadata = effectiveMetadata(super.getMediaMetadata())

        override fun getPlaylistMetadata(): MediaMetadata = effectiveMetadata(super.getPlaylistMetadata())

        override fun getCurrentMediaItem(): Media3Item? {
            val current = super.getCurrentMediaItem() ?: return null
            val rich = controller.currentMediaMetadata.value
            return if (rich != MediaMetadata.EMPTY) {
                current.buildUpon().setMediaMetadata(rich).build()
            } else {
                current
            }
        }

        override fun getMediaItemAt(index: Int): Media3Item {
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
