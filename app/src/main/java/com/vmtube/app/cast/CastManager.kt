package com.vmtube.app.cast

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import com.vmtube.app.core.log.AppLogger
import com.vmtube.cast.protocol.CAST_DEFAULT_PORT
import com.vmtube.cast.protocol.CAST_NSD_SERVICE_TYPE
import com.vmtube.cast.protocol.CastCommand
import com.vmtube.cast.protocol.CastEvent
import com.vmtube.cast.protocol.CastJsonCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

data class CastDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = CAST_DEFAULT_PORT,
    val isManual: Boolean = false
)

data class CastUiState(
    val isDiscovering: Boolean = false,
    val discoveredDevices: List<CastDevice> = emptyList(),
    val connectedDevice: CastDevice? = null,
    val isConnecting: Boolean = false,
    val isReconnecting: Boolean = false,
    val tvVolume: Float = 1.0f,
    val showLyricsOnTv: Boolean = true,
    val errorMessage: String? = null
)

class CastManager(
    private val context: Context,
    private val logger: AppLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeExecutor = Executors.newSingleThreadExecutor()
    private val localMediaServer = LocalCastMediaServer(context, logger)

    private val _state = MutableStateFlow(CastUiState())
    val state: StateFlow<CastUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<CastEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<CastEvent> = _events.asSharedFlow()

    val isConnected: Boolean
        get() = _state.value.connectedDevice != null

    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var castWifiLock: WifiManager.WifiLock? = null
    private var castWakeLock: PowerManager.WakeLock? = null
    private val pendingResolveQueue = ArrayDeque<NsdServiceInfo>()
    private var isResolvingService = false

    @Volatile
    private var activeSocket: Socket? = null
    @Volatile
    private var activeWriter: BufferedWriter? = null
    private var readerJob: Job? = null
    private var keepAliveJob: Job? = null
    private var reconnectJob: Job? = null
    private val sessionGeneration = AtomicLong(0L)
    @Volatile
    private var manualDisconnectRequested = false
    @Volatile
    private var lastConnectedDevice: CastDevice? = null

    fun startDiscovery() {
        val mgr = context.getSystemService(NsdManager::class.java) ?: return
        nsdManager = mgr
        stopDiscovery()

        runCatching {
            val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
            multicastLock = wifi?.createMulticastLock("vmtube_phone_nsd")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }

        _state.update { it.copy(isDiscovering = true, errorMessage = null) }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("_vmtubecast")) return
                enqueueServiceResolve(serviceInfo)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val lostName = serviceInfo.serviceName.orEmpty()
                _state.update { cur ->
                    cur.copy(
                        discoveredDevices = cur.discoveredDevices.filterNot {
                            !it.isManual && it.name == lostName
                        }
                    )
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _state.update { it.copy(isDiscovering = false) }
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _state.update { it.copy(isDiscovering = false) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _state.update { it.copy(isDiscovering = false) }
            }
        }
        discoveryListener = listener
        runCatching {
            mgr.discoverServices(CAST_NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure { err ->
            logger.warn("CastManager", "NSD discovery failed", err)
            _state.update { it.copy(isDiscovering = false) }
        }
    }

    private fun enqueueServiceResolve(info: NsdServiceInfo) {
        synchronized(pendingResolveQueue) {
            pendingResolveQueue.addLast(info)
            if (!isResolvingService) {
                resolveNextLocked()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNextLocked() {
        val next = pendingResolveQueue.removeFirstOrNull()
        if (next == null) {
            isResolvingService = false
            return
        }
        isResolvingService = true
        val mgr = nsdManager ?: run {
            isResolvingService = false
            return
        }
        runCatching {
            mgr.resolveService(
                next,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        synchronized(pendingResolveQueue) { resolveNextLocked() }
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val host = serviceInfo.host?.hostAddress.orEmpty()
                        val port = serviceInfo.port.takeIf { it > 0 } ?: CAST_DEFAULT_PORT
                        val name = serviceInfo.serviceName.orEmpty().ifBlank { host }
                        if (host.isNotBlank()) {
                            val dev = CastDevice(
                                id = "$host:$port",
                                name = name,
                                host = host,
                                port = port
                            )
                            _state.update { cur ->
                                val list = cur.discoveredDevices.filterNot { it.id == dev.id } + dev
                                cur.copy(discoveredDevices = list)
                            }
                        }
                        synchronized(pendingResolveQueue) { resolveNextLocked() }
                    }
                }
            )
        }.onFailure {
            synchronized(pendingResolveQueue) { resolveNextLocked() }
        }
    }

    fun stopDiscovery() {
        discoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        synchronized(pendingResolveQueue) {
            pendingResolveQueue.clear()
            isResolvingService = false
        }
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
        multicastLock = null
        _state.update { it.copy(isDiscovering = false) }
    }

    fun connectManual(rawHostInput: String) {
        val clean = rawHostInput.trim()
        if (clean.isEmpty()) return
        val hostPart = clean.substringBefore(":").trim()
        val portPart = if (':' in clean) {
            clean.substringAfter(":").trim().toIntOrNull() ?: CAST_DEFAULT_PORT
        } else {
            CAST_DEFAULT_PORT
        }
        if (hostPart.isEmpty()) return
        connect(
            CastDevice(
                id = "$hostPart:$portPart",
                name = hostPart,
                host = hostPart,
                port = portPart,
                isManual = true
            )
        )
    }

    fun connect(device: CastDevice) {
        manualDisconnectRequested = false
        lastConnectedDevice = device
        val mySession = sessionGeneration.incrementAndGet()
        reconnectJob?.cancel()
        reconnectJob = null
        scope.launch {
            val shouldStopPrevious = activeSocket != null && _state.value.connectedDevice?.id != device.id
            disconnectInternal(sendStop = shouldStopPrevious)
            if (mySession != sessionGeneration.get() || manualDisconnectRequested) return@launch
            _state.update { it.copy(isConnecting = true, isReconnecting = false, errorMessage = null) }
            val connected = openSocketSession(device, mySession, isReconnect = false)
            if (!connected && mySession == sessionGeneration.get() && !manualDisconnectRequested) {
                releaseCastLocks()
                localMediaServer.stop()
            }
        }
    }

    private suspend fun openSocketSession(
        device: CastDevice,
        mySession: Long,
        isReconnect: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        if (mySession != sessionGeneration.get() || manualDisconnectRequested) return@withContext false

        val sock = Socket()
        runCatching {
            sock.connect(InetSocketAddress(device.host, device.port), 4_000)
            sock.tcpNoDelay = true
            sock.keepAlive = true
            sock.soTimeout = 25_000
        }.onFailure { err ->
            runCatching { sock.close() }
            logger.warn(
                "CastManager",
                "Failed to ${if (isReconnect) "reconnect" else "connect"} to ${device.host}:${device.port}",
                err
            )
            if (!isReconnect && mySession == sessionGeneration.get()) {
                _state.update {
                    it.copy(
                        isConnecting = false,
                        isReconnecting = false,
                        connectedDevice = null,
                        errorMessage = err.message ?: "Connection failed"
                    )
                }
            }
            return@withContext false
        }

        if (mySession != sessionGeneration.get() || manualDisconnectRequested) {
            runCatching { sock.close() }
            return@withContext false
        }

        acquireCastLocks()
        localMediaServer.startIfNeeded()
        val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
        val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
        activeSocket = sock
        activeWriter = writer

        _state.update { cur ->
            val resolvedDev = cur.connectedDevice?.takeIf { it.id == device.id } ?: device
            val list = (cur.discoveredDevices.filterNot { it.id == resolvedDev.id } + resolvedDev)
            cur.copy(
                discoveredDevices = list,
                connectedDevice = resolvedDev,
                isConnecting = false,
                isReconnecting = false,
                errorMessage = null
            )
        }

        readerJob = scope.launch {
            try {
                while (isActive && !sock.isClosed) {
                    val line = reader.readLine() ?: break
                    val ev = CastJsonCodec.decodeEvent(line) ?: continue
                    if (ev is CastEvent.Hello) {
                        _state.update { cur ->
                            val connected = cur.connectedDevice
                            val updatedDev = if (ev.deviceName.isNotBlank() && connected != null && connected.id == device.id) {
                                connected.copy(name = ev.deviceName)
                            } else {
                                connected
                            }
                            cur.copy(
                                connectedDevice = updatedDev,
                                discoveredDevices = if (updatedDev != null) {
                                    cur.discoveredDevices.map { if (it.id == updatedDev.id) updatedDev else it }
                                } else {
                                    cur.discoveredDevices
                                },
                                tvVolume = if (!ev.isIdle) ev.activeVolume.coerceIn(0f, 1f) else cur.tvVolume,
                                showLyricsOnTv = if (!ev.isIdle) ev.activeShowLyricsOnTv else cur.showLyricsOnTv
                            )
                        }
                    } else if (ev is CastEvent.Status) {
                        _state.update { it.copy(tvVolume = ev.volume.coerceIn(0f, 1f)) }
                    }
                    _events.emit(ev)
                }
            } catch (_: Throwable) {
            } finally {
                if (activeSocket === sock) {
                    if (!manualDisconnectRequested && mySession == sessionGeneration.get()) {
                        handleUnexpectedDrop(sock, mySession)
                    } else {
                        disconnectInternal(sendStop = false)
                    }
                }
            }
        }

        keepAliveJob?.cancel()
        keepAliveJob = scope.launch {
            while (isActive && activeSocket === sock && !sock.isClosed) {
                delay(8_000L)
                sendCommand(CastCommand.Ping)
            }
        }
        true
    }

    private fun handleUnexpectedDrop(failedSock: Socket?, failedSession: Long) {
        if (manualDisconnectRequested || failedSession != sessionGeneration.get()) return
        if (failedSock != null && activeSocket !== failedSock) return
        if (reconnectJob?.isActive == true) return

        val target = _state.value.connectedDevice ?: lastConnectedDevice
        keepAliveJob?.cancel()
        keepAliveJob = null
        activeSocket = null
        activeWriter = null
        runCatching { failedSock?.close() }

        if (target == null) {
            scope.launch { disconnectInternal(sendStop = false) }
            return
        }

        _state.update {
            it.copy(
                connectedDevice = target,
                isConnecting = false,
                isReconnecting = true,
                errorMessage = null
            )
        }
        startReconnectLoop(target, failedSession)
    }

    private fun startReconnectLoop(target: CastDevice, expectedSession: Long) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val delays = listOf(800L, 1_500L, 2_500L, 3_500L, 4_500L, 5_500L)
            for (waitMs in delays) {
                delay(waitMs)
                if (manualDisconnectRequested || expectedSession != sessionGeneration.get()) return@launch
                if (openSocketSession(target, expectedSession, isReconnect = true)) {
                    logger.info("CastManager", "Reconnected silently to ${target.host}:${target.port}")
                    return@launch
                }
            }
            if (!manualDisconnectRequested && expectedSession == sessionGeneration.get()) {
                logger.warn("CastManager", "Cast reconnect exhausted for ${target.host}:${target.port}")
                disconnectInternal(sendStop = false)
            }
        }
    }

    fun onAppForegrounded() {
        if (manualDisconnectRequested) return
        if (activeSocket != null && _state.value.connectedDevice != null) {
            sendCommand(CastCommand.Ping)
            return
        }
        val target = _state.value.connectedDevice ?: lastConnectedDevice ?: return
        if (_state.value.isReconnecting) {
            val nextSession = sessionGeneration.incrementAndGet()
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                if (openSocketSession(target, nextSession, isReconnect = true)) {
                    logger.info("CastManager", "Reconnected on foreground to ${target.host}:${target.port}")
                } else if (!manualDisconnectRequested && nextSession == sessionGeneration.get()) {
                    startReconnectLoop(target, nextSession)
                }
            }
        }
    }

    fun disconnect(sendStop: Boolean = true) {
        manualDisconnectRequested = true
        sessionGeneration.incrementAndGet()
        reconnectJob?.cancel()
        reconnectJob = null
        lastConnectedDevice = null
        scope.launch {
            disconnectInternal(sendStop)
        }
    }

    private suspend fun disconnectInternal(sendStop: Boolean) = withContext(Dispatchers.IO) {
        keepAliveJob?.cancel()
        keepAliveJob = null
        if (sendStop) {
            val w = activeWriter
            if (w != null) {
                runCatching {
                    w.write(CastJsonCodec.encodeCommand(CastCommand.Stop))
                    w.newLine()
                    w.flush()
                }
            }
        }
        val oldSock = activeSocket
        activeSocket = null
        activeWriter = null
        val activeReader = readerJob
        readerJob = null
        if (activeReader != null && activeReader !== coroutineContext[Job]) {
            activeReader.cancel()
        }
        runCatching { oldSock?.close() }
        localMediaServer.stop()
        releaseCastLocks()
        _state.update { it.copy(connectedDevice = null, isConnecting = false, isReconnecting = false) }
    }

    private fun acquireCastLocks() {
        runCatching {
            val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
            if (wifi != null && castWifiLock == null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                castWifiLock = wifi.createWifiLock(mode, "vmtube_cast_wifi").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
        runCatching {
            val power = context.applicationContext.getSystemService(PowerManager::class.java)
            if (power != null && castWakeLock == null) {
                castWakeLock = power.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "VMTube:CastConnection"
                ).apply {
                    setReferenceCounted(false)
                }
            }
            if (castWakeLock?.isHeld == false) {
                castWakeLock?.acquire(6L * 60L * 60L * 1000L)
            }
        }
    }

    private fun releaseCastLocks() {
        runCatching {
            if (castWifiLock?.isHeld == true) castWifiLock?.release()
        }
        castWifiLock = null
        runCatching {
            if (castWakeLock?.isHeld == true) castWakeLock?.release()
        }
        castWakeLock = null
    }

    fun sendCommand(cmd: CastCommand) {
        val line = CastJsonCodec.encodeCommand(cmd)
        val expectedSock = activeSocket
        val expectedSession = sessionGeneration.get()
        writeExecutor.execute {
            val w = activeWriter
            if (w == null || expectedSock == null || activeSocket !== expectedSock) return@execute
            runCatching {
                w.write(line)
                w.newLine()
                w.flush()
            }.onFailure { err ->
                logger.warn("CastManager", "Failed to send Cast command ${cmd::class.simpleName}", err)
                if (!manualDisconnectRequested && expectedSession == sessionGeneration.get()) {
                    scope.launch { handleUnexpectedDrop(expectedSock, expectedSession) }
                } else {
                    scope.launch { disconnectInternal(sendStop = false) }
                }
            }
        }
    }

    fun setTvVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _state.update { it.copy(tvVolume = clamped) }
        sendCommand(CastCommand.SetVolume(clamped))
    }

    fun setShowLyricsOnTv(enabled: Boolean) {
        _state.update { it.copy(showLyricsOnTv = enabled) }
    }

    fun exposeLocalUri(mediaKey: String, uri: Uri, isVideo: Boolean): String? {
        val detectedMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val mime = when {
            !detectedMime.isNullOrBlank() -> detectedMime
            isVideo -> "video/mp4"
            uri.toString().endsWith(".mp3", ignoreCase = true) -> "audio/mpeg"
            uri.toString().endsWith(".opus", ignoreCase = true) || uri.toString().endsWith(".ogg", ignoreCase = true) -> "audio/ogg"
            else -> "audio/mp4"
        }
        return localMediaServer.registerUri(mediaKey, uri, mime)
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }
}
