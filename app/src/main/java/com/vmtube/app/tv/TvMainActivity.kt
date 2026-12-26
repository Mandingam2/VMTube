package com.vmtube.app.tv

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.vmtube.app.VMTubeApplication
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class TvMainActivity : ComponentActivity() {

    private var sharedTextState by mutableStateOf<String?>(null)
    private var remoteOpenTrigger by mutableIntStateOf(0)
    private var remoteShowLyricsState by mutableStateOf<Boolean?>(null)
    private var remoteLyricsTrigger by mutableIntStateOf(0)
    private var remoteControlServer: TvRemoteControlServer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val app = VMTubeApplication.from(this)
        val server = TvRemoteControlServer(
            context = applicationContext,
            playerController = app.playerController,
            logger = app.appLogger,
            onRemoteTrackOpened = {
                remoteOpenTrigger++
            },
            onRemoteShowLyricsChanged = { show ->
                remoteShowLyricsState = show
                remoteLyricsTrigger++
            }
        )
        remoteControlServer = server

        lifecycleScope.launch {
            app.settingsRepository.settingsFlow
                .map { it.tvRemoteControlEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    if (enabled) server.start() else server.stop()
                }
        }

        setContent {
            val remoteEndpoint by server.listenEndpoint.collectAsStateWithLifecycle()
            val remoteConnected by server.connectedClients.collectAsStateWithLifecycle()
            TvAppRoot(
                incomingSharedText = sharedTextState,
                onSharedTextConsumed = { sharedTextState = null },
                remoteOpenPlayerTrigger = remoteOpenTrigger,
                remoteEndpoint = remoteEndpoint,
                remoteConnectedCount = remoteConnected,
                remoteShowLyrics = remoteShowLyricsState,
                remoteLyricsTrigger = remoteLyricsTrigger
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val extracted = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() }
            Intent.ACTION_VIEW -> intent.dataString?.trim()?.takeIf { it.isNotEmpty() }
            else -> null
        }
        if (extracted != null) {
            sharedTextState = extracted
        }
    }

    override fun onStart() {
        super.onStart()
        runCatching {
            val app = VMTubeApplication.from(this)
            app.setAppInForeground(true)
            app.playerController.ensureServiceConnected()
            app.discordRpcManager.setAppInForeground(true)
            app.vmTubeAccountManager.onAppForegrounded()
        }
    }

    override fun onStop() {
        super.onStop()
        runCatching {
            val app = VMTubeApplication.from(this)
            app.playerController.persistCurrentSessionNow()
            app.discordRpcManager.setAppInForeground(false)
            app.vmTubeAccountManager.onAppBackgrounded()
        }
    }

    override fun onDestroy() {
        remoteControlServer?.stop()
        remoteControlServer = null
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val pc = VMTubeApplication.from(this).playerController
        return when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                pc.togglePlayPause()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                pc.play()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                pc.pause()
                true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                pc.skipNext()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                pc.skipPrevious()
                true
            }
            KeyEvent.KEYCODE_MEDIA_STOP -> {
                pc.pause()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }
}
