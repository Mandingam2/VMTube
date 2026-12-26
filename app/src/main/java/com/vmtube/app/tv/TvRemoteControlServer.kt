package com.vmtube.app.tv

import android.content.Context
import android.media.AudioManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import com.vmtube.app.BuildConfig
import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.player.PlayerController
import com.vmtube.app.player.PlayerUiState
import com.vmtube.cast.protocol.CAST_NSD_SERVICE_TYPE
import com.vmtube.cast.protocol.CAST_PROTOCOL_VERSION
import com.vmtube.cast.protocol.CastCommand
import com.vmtube.cast.protocol.CastEvent
import com.vmtube.cast.protocol.CastJsonCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

/**
 * Lightweight Cast-compatible LAN server hosted inside VMTube TV (distinct port from standalone
 * VMTube Cast) so VMTube Mobile can discover and remotely control VMTube TV on the same Wi-Fi/LAN.
 */
class TvRemoteControlServer(
    private val context: Context,
    private val playerController: PlayerController,
    private val logger: AppLogger,
    private val onRemoteTrackOpened: () -> Unit = {},
    private val onRemoteShowLyricsChanged: (Boolean) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Any()

    private val _connectedClients = MutableStateFlow(0)
    val connectedClients: StateFlow<Int> = _connectedClients.asStateFlow()

    private val _listenEndpoint = MutableStateFlow("")
    val listenEndpoint: StateFlow<String> = _listenEndpoint.asStateFlow()

    @Volatile
    private var started = false
    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var activeSocket: Socket? = null
    @Volatile
    private var activeWriter: BufferedWriter? = null
    @Volatile
    private var activeStreamId: String? = null
    @Volatile
    private var activeLoadNonce: Long = 0L
    @Volatile
    private var remoteShowLyrics: Boolean = false

    private var serverLoopJob: Job? = null
    private var statusBroadcastJob: Job? = null
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    fun resolveDeviceName(): String {
        val custom = runCatching {
            Settings.Global.getString(context.contentResolver, "device_name")
        }.getOrNull()?.trim()
        val model = Build.MODEL?.trim().orEmpty()
        val base = when {
            !custom.isNullOrBlank() -> custom
            model.isNotBlank() -> model
            else -> "Android TV"
        }
        return "VMTube TV ($base)".take(48)
    }

    fun resolveLanIpv4Address(): String {
        val allInterfaces = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
        val fallback = mutableListOf<String>()
        for (iface in allInterfaces) {
            val isUp = runCatching { iface.isUp && !iface.isLoopback }.getOrDefault(false)
            if (!isUp) continue
            val name = iface.name.lowercase()
            for (addr in iface.inetAddresses.toList()) {
                val ipv4 = addr as? Inet4Address ?: continue
                if (ipv4.isLoopbackAddress) continue
                val hostAddr = ipv4.hostAddress ?: continue
                if (ipv4.isSiteLocalAddress) {
                    if (name.startsWith("eth") || name.startsWith("wlan")) {
                        return hostAddr
                    }
                    fallback.add(hostAddr)
                }
            }
        }
        return fallback.firstOrNull() ?: ""
    }

    fun start() {
        if (started) return
        started = true
        serverLoopJob = scope.launch {
            runCatching {
                val srv = runCatching {
                    ServerSocket(TV_REMOTE_CONTROL_PORT).apply { reuseAddress = true }
                }.getOrElse {
                    ServerSocket(0).apply { reuseAddress = true }
                }
                serverSocket = srv
                val ip = resolveLanIpv4Address()
                _listenEndpoint.value = if (ip.isNotBlank()) "$ip:${srv.localPort}" else ":${srv.localPort}"
                registerNsdService(resolveDeviceName(), srv.localPort)
                startStatusLoop()

                while (isActive && started) {
                    val client = runCatching { srv.accept() }.getOrNull() ?: break
                    handleClientConnection(client)
                }
            }.onFailure { err ->
                logger.warn("TvRemoteServer", "Failed to start remote control server", err)
            }
        }
    }

    private fun startStatusLoop() {
        statusBroadcastJob?.cancel()
        statusBroadcastJob = scope.launch {
            while (isActive && started) {
                if (activeWriter != null) {
                    sendEvent(buildStatusEvent(playerController.uiState.value))
                }
                delay(500L)
            }
        }
    }

    private fun handleClientConnection(socket: Socket) {
        synchronized(writeLock) {
            runCatching { activeSocket?.close() }
            activeSocket = socket
            activeWriter = null
        }

        scope.launch {
            try {
                socket.tcpNoDelay = true
                socket.keepAlive = true
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                synchronized(writeLock) {
                    if (activeSocket === socket) {
                        activeWriter = writer
                        _connectedClients.value = 1
                    }
                }
                sendEvent(buildHelloEvent(playerController.uiState.value))

                while (isActive && started && !socket.isClosed) {
                    val line = reader.readLine() ?: break
                    val cmd = CastJsonCodec.decodeCommand(line) ?: continue
                    dispatchCommand(cmd)
                }
            } catch (_: Throwable) {
            } finally {
                synchronized(writeLock) {
                    if (activeSocket === socket) {
                        activeSocket = null
                        activeWriter = null
                        _connectedClients.value = 0
                    }
                }
                runCatching { socket.close() }
            }
        }
    }

    private fun dispatchCommand(cmd: CastCommand) {
        when (cmd) {
            is CastCommand.Ping -> sendEvent(CastEvent.Pong)
            is CastCommand.LoadTrack -> {
                val track = cmd.track
                activeStreamId = track.streamId
                activeLoadNonce = track.loadNonce
                val mode = if (track.playbackMode.equals("AUDIO", ignoreCase = true)) {
                    PlaybackMode.AUDIO
                } else {
                    PlaybackMode.VIDEO
                }
                val contentMode = if (mode == PlaybackMode.AUDIO) {
                    ContentMode.YOUTUBE_MUSIC
                } else {
                    ContentMode.YOUTUBE
                }
                val item = MediaItem(
                    id = track.trackId,
                    title = track.title,
                    author = track.author,
                    album = track.album,
                    durationSeconds = (track.durationMs / 1000L).takeIf { it > 0L },
                    thumbnailUrl = track.artworkUrl,
                    contentMode = contentMode
                )
                scope.launch(Dispatchers.Main.immediate) {
                    playerController.playItem(
                        item = item,
                        preferredMode = mode,
                        queue = listOf(item),
                        startIndex = 0,
                        startPositionMs = track.startPositionMs.coerceAtLeast(0L),
                        autoPlay = track.autoPlay,
                        useSavedProgress = false
                    )
                    onRemoteTrackOpened()
                }
                sendEvent(buildStatusEvent(playerController.uiState.value))
            }
            is CastCommand.Play -> scope.launch(Dispatchers.Main.immediate) {
                if (!playerController.uiState.value.isPlaying) {
                    playerController.togglePlayPause()
                }
            }
            is CastCommand.Pause,
            is CastCommand.Stop -> scope.launch(Dispatchers.Main.immediate) {
                if (playerController.uiState.value.isPlaying) {
                    playerController.togglePlayPause()
                }
            }
            is CastCommand.Seek -> scope.launch(Dispatchers.Main.immediate) {
                playerController.seekTo(cmd.positionMs.coerceAtLeast(0L))
            }
            is CastCommand.SetSpeed -> scope.launch(Dispatchers.Main.immediate) {
                playerController.setPlaybackSpeed(cmd.speed.coerceIn(0.5f, 2.0f))
            }
            is CastCommand.SetVolume -> {
                val audio = context.getSystemService(AudioManager::class.java) ?: return
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val target = (cmd.volume.coerceIn(0f, 1f) * max).toInt()
                runCatching {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                }
            }
            is CastCommand.UpdateLyrics -> {
                remoteShowLyrics = cmd.showOnTv
                scope.launch(Dispatchers.Main.immediate) {
                    onRemoteShowLyricsChanged(cmd.showOnTv)
                    if (playerController.uiState.value.showRomaji != cmd.showRomaji) {
                        playerController.toggleRomaji()
                    }
                }
            }
            else -> Unit
        }
    }

    private fun buildHelloEvent(state: PlayerUiState): CastEvent.Hello {
        val item = state.currentItem
        return CastEvent.Hello(
            deviceName = resolveDeviceName(),
            protocolVersion = CAST_PROTOCOL_VERSION,
            appVersion = BuildConfig.VERSION_NAME,
            isIdle = item == null,
            activeTrackId = item?.id,
            activeTitle = item?.title,
            activeAuthor = item?.author,
            activeAlbum = item?.album,
            activeArtworkUrl = state.displayThumbnailUrl.ifBlank { item?.thumbnailUrl.orEmpty() },
            activePlaybackMode = state.playbackMode.name,
            activePositionMs = state.positionMs,
            activeDurationMs = state.durationMs,
            activeIsPlaying = state.isPlaying,
            activeIsBuffering = state.isBuffering || state.isLoadingStream,
            activePlaybackSpeed = state.playbackSpeed,
            activeShowLyricsOnTv = remoteShowLyrics,
            activeShowRomaji = state.showRomaji,
            activeStreamId = activeStreamId,
            activeLoadNonce = activeLoadNonce
        )
    }

    private fun buildStatusEvent(state: PlayerUiState): CastEvent.Status {
        val item = state.currentItem
        return CastEvent.Status(
            isIdle = item == null,
            trackId = item?.id,
            playbackMode = state.playbackMode.name,
            isPlaying = state.isPlaying,
            isBuffering = state.isBuffering || state.isLoadingStream,
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            showRomaji = state.showRomaji,
            streamId = activeStreamId,
            loadNonce = activeLoadNonce
        )
    }

    private fun sendEvent(event: CastEvent) {
        val line = CastJsonCodec.encodeEvent(event)
        scope.launch {
            synchronized(writeLock) {
                val w = activeWriter ?: return@synchronized
                runCatching {
                    w.write(line)
                    w.newLine()
                    w.flush()
                }.onFailure {
                    runCatching { activeSocket?.close() }
                    activeSocket = null
                    activeWriter = null
                    _connectedClients.value = 0
                }
            }
        }
    }

    private fun registerNsdService(serviceName: String, port: Int) {
        runCatching {
            val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
            multicastLock = wifi?.createMulticastLock("vmtube_tv_remote_nsd")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        val mgr = context.getSystemService(NsdManager::class.java) ?: return
        nsdManager = mgr
        val info = NsdServiceInfo().apply {
            this.serviceName = serviceName
            this.serviceType = CAST_NSD_SERVICE_TYPE
            this.port = port
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun stop() {
        started = false
        statusBroadcastJob?.cancel()
        statusBroadcastJob = null
        serverLoopJob?.cancel()
        serverLoopJob = null
        registrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListener = null
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
        synchronized(writeLock) {
            runCatching { activeSocket?.close() }
            activeSocket = null
            activeWriter = null
            _connectedClients.value = 0
        }
        runCatching { serverSocket?.close() }
        serverSocket = null
        _listenEndpoint.value = ""
    }

    companion object {
        const val TV_REMOTE_CONTROL_PORT = 18766
    }
}
