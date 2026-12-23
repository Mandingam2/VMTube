package com.vmtube.tvreceiver

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vmtube.cast.protocol.Ipv4FirstDnsPolicy
import com.vmtube.tvreceiver.ui.TvReceiverScreen
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {

    private lateinit var okHttpClient: OkHttpClient
    private lateinit var player: TvDualDeckPlayer
    private lateinit var server: TvCastServer
    private lateinit var updateManager: TvUpdateManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        okHttpClient = OkHttpClient.Builder()
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    Ipv4FirstDnsPolicy.prioritizeIpv4(Dns.SYSTEM.lookup(hostname))
            })
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        var castServerRef: TvCastServer? = null
        val tvPlayer = TvDualDeckPlayer(
            context = applicationContext,
            okHttpClient = okHttpClient,
            deviceName = "VMTube TV",
            localIpAddress = "",
            emitEvent = { ev -> castServerRef?.sendEvent(ev) }
        )
        castServerRef = TvCastServer(
            context = applicationContext,
            onCommand = { cmd -> tvPlayer.handleCommand(cmd) },
            onClientConnectedChanged = { connected -> tvPlayer.setClientConnected(connected) },
            helloEventProvider = { name -> tvPlayer.buildHelloEvent(name, BuildConfig.VERSION_NAME) }
        )

        player = tvPlayer
        server = castServerRef
        player.updateNetworkInfo(
            deviceName = server.resolveDeviceName(),
            ipAddress = server.resolveLanIpv4Address()
        )
        server.start()

        updateManager = TvUpdateManager(
            context = applicationContext,
            httpClient = okHttpClient,
            shouldAutoLaunchInstaller = { player.uiState.value.isIdle }
        )
        updateManager.checkForUpdates(manual = false)

        setContent {
            val state by player.uiState.collectAsStateWithLifecycle()
            val activeExo by player.activePlayer.collectAsStateWithLifecycle()
            val updateState by updateManager.state.collectAsStateWithLifecycle()
            MaterialTheme(colorScheme = darkColorScheme()) {
                TvReceiverScreen(
                    state = state,
                    activeExoPlayer = activeExo,
                    updateState = updateState,
                    onCheckUpdates = { updateManager.checkForUpdates(manual = true) },
                    onDownloadAndInstall = { updateManager.downloadAndInstall() },
                    onCancelUpdate = { updateManager.cancelDownload() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateManager.onHostResumed()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val state = player.uiState.value
        if (!state.isIdle) {
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER -> {
                    player.triggerRemoteAction("TOGGLE")
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    player.triggerRemoteAction("PLAY")
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    player.triggerRemoteAction("PAUSE")
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    player.triggerRemoteAction("NEXT")
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    player.triggerRemoteAction("PREVIOUS")
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    player.triggerRemoteAction("SEEK_BY", 10_000L)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    player.triggerRemoteAction("SEEK_BY", -10_000L)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun hideSystemBars() {
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onDestroy() {
        updateManager.release()
        server.stop()
        player.release()
        super.onDestroy()
    }
}
