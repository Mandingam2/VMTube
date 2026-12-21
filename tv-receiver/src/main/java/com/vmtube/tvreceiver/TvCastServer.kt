package com.vmtube.tvreceiver

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import com.vmtube.cast.protocol.CAST_DEFAULT_PORT
import com.vmtube.cast.protocol.CAST_NSD_SERVICE_TYPE
import com.vmtube.cast.protocol.CAST_PROTOCOL_VERSION
import com.vmtube.cast.protocol.CastCommand
import com.vmtube.cast.protocol.CastEvent
import com.vmtube.cast.protocol.CastJsonCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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

class TvCastServer(
    private val context: Context,
    private val onCommand: (CastCommand) -> Unit,
    private val onClientConnectedChanged: (Boolean) -> Unit,
    private val helloEventProvider: (String) -> CastEvent.Hello = { name ->
        CastEvent.Hello(
            deviceName = name,
            protocolVersion = CAST_PROTOCOL_VERSION,
            appVersion = BuildConfig.VERSION_NAME
        )
    }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Any()

    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var activeClientSocket: Socket? = null
    @Volatile
    private var activeWriter: BufferedWriter? = null

    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    @Volatile
    private var started = false

    fun resolveDeviceName(): String {
        val custom = runCatching {
            Settings.Global.getString(context.contentResolver, "device_name")
        }.getOrNull()?.trim()
        val model = Build.MODEL?.trim().orEmpty()
        return when {
            !custom.isNullOrBlank() -> custom
            model.isNotBlank() -> model
            else -> "Android TV"
        }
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
        scope.launch {
            runCatching {
                val srv = ServerSocket(CAST_DEFAULT_PORT).apply {
                    reuseAddress = true
                }
                serverSocket = srv
                registerNsdService(resolveDeviceName(), srv.localPort)

                while (isActive && started) {
                    val client = runCatching { srv.accept() }.getOrNull() ?: break
                    handleClientConnection(client)
                }
            }
        }
    }

    private fun handleClientConnection(socket: Socket) {
        synchronized(writeLock) {
            runCatching { activeClientSocket?.close() }
            activeClientSocket = socket
            activeWriter = null
        }

        scope.launch {
            try {
                socket.tcpNoDelay = true
                socket.keepAlive = true
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                synchronized(writeLock) {
                    if (activeClientSocket === socket) {
                        activeWriter = writer
                    }
                }
                sendEvent(helloEventProvider(resolveDeviceName()))
                onClientConnectedChanged(true)

                while (isActive && started && !socket.isClosed) {
                    val line = reader.readLine() ?: break
                    val cmd = CastJsonCodec.decodeCommand(line) ?: continue
                    onCommand(cmd)
                }
            } catch (_: Throwable) {
            } finally {
                val wasActive = synchronized(writeLock) {
                    if (activeClientSocket === socket) {
                        activeClientSocket = null
                        activeWriter = null
                        true
                    } else {
                        false
                    }
                }
                runCatching { socket.close() }
                if (wasActive) {
                    onClientConnectedChanged(false)
                }
            }
        }
    }

    fun sendEvent(event: CastEvent) {
        val line = CastJsonCodec.encodeEvent(event)
        scope.launch {
            synchronized(writeLock) {
                val w = activeWriter ?: return@synchronized
                runCatching {
                    w.write(line)
                    w.newLine()
                    w.flush()
                }.onFailure {
                    runCatching { activeClientSocket?.close() }
                    activeClientSocket = null
                    activeWriter = null
                    onClientConnectedChanged(false)
                }
            }
        }
    }

    private fun registerNsdService(serviceName: String, port: Int) {
        runCatching {
            val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
            multicastLock = wifi?.createMulticastLock("vmtube_tv_nsd")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        val mgr = context.getSystemService(NsdManager::class.java) ?: return
        nsdManager = mgr
        val info = NsdServiceInfo().apply {
            this.serviceName = serviceName.take(48).ifBlank { "VMTube TV" }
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
        registrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListener = null
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
        multicastLock = null
        synchronized(writeLock) {
            runCatching { activeClientSocket?.close() }
            activeClientSocket = null
            activeWriter = null
        }
        runCatching { serverSocket?.close() }
        serverSocket = null
        scope.cancel()
    }
}
