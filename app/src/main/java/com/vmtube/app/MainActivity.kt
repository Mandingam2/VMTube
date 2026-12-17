package com.vmtube.app

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.player.PlayerUiState
import com.vmtube.app.ui.VMTubeApp
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var sharedTextState by mutableStateOf<String?>(null)
    private var isInPipModeState by mutableStateOf(false)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val controller = VMTubeApplication.from(this@MainActivity).playerController
            when (intent?.action) {
                ACTION_PIP_PREV -> controller.skipPrevious()
                ACTION_PIP_PLAY_PAUSE -> controller.togglePlayPause()
                ACTION_PIP_NEXT -> controller.skipNext()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        handleIncomingIntent(intent)

        val filter = IntentFilter().apply {
            addAction(ACTION_PIP_PREV)
            addAction(ACTION_PIP_PLAY_PAUSE)
            addAction(ACTION_PIP_NEXT)
        }
        ContextCompat.registerReceiver(this, pipActionReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        // Keep Android 12+ seamless auto-PiP params synced with video playback state
        val playerController = VMTubeApplication.from(this).playerController
        lifecycleScope.launch {
            playerController.uiState
                .distinctUntilChangedBy { Triple(it.hasActiveSession, it.playbackMode, it.isPlaying) }
                .collect { state ->
                    updatePipParams(state)
                }
        }

        setContent {
            VMTubeApp(
                incomingSharedText = sharedTextState,
                onSharedTextConsumed = { sharedTextState = null },
                isInPipMode = isInPipModeState,
                onEnterPip = { enterVideoPipMode() }
            )
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipActionReceiver) }
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        runCatching {
            VMTubeApplication.from(this).discordRpcManager.setAppInForeground(true)
        }
    }

    override fun onStop() {
        super.onStop()
        runCatching {
            VMTubeApplication.from(this).playerController.persistCurrentSessionNow()
            VMTubeApplication.from(this).discordRpcManager.setAppInForeground(false)
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = VMTubeApplication.from(this).playerController.uiState.value
        if (!isInPictureInPictureMode &&
            state.hasActiveSession &&
            state.playbackMode == PlaybackMode.VIDEO &&
            state.isPlaying
        ) {
            enterVideoPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState = isInPictureInPictureMode
    }

    fun enterVideoPipMode() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val state = VMTubeApplication.from(this).playerController.uiState.value
        if (!state.hasActiveSession || state.playbackMode != PlaybackMode.VIDEO) return
        runCatching {
            enterPictureInPictureMode(buildPipParams(state))
        }
    }

    private fun updatePipParams(state: PlayerUiState) {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            setPictureInPictureParams(buildPipParams(state))
        }
    }

    private fun buildPipParams(state: PlayerUiState): PictureInPictureParams {
        val canAutoEnter = state.hasActiveSession &&
            state.playbackMode == PlaybackMode.VIDEO &&
            state.isPlaying

        val actions = listOf(
            createPipAction(
                action = ACTION_PIP_PREV,
                requestCode = 101,
                iconRes = android.R.drawable.ic_media_previous,
                title = "Previous"
            ),
            createPipAction(
                action = ACTION_PIP_PLAY_PAUSE,
                requestCode = 102,
                iconRes = if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                title = if (state.isPlaying) "Pause" else "Play"
            ),
            createPipAction(
                action = ACTION_PIP_NEXT,
                requestCode = 103,
                iconRes = android.R.drawable.ic_media_next,
                title = "Next"
            )
        )

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setActions(actions)
            .setAutoEnterEnabled(canAutoEnter)
            .setSeamlessResizeEnabled(true)
        return builder.build()
    }

    private fun createPipAction(
        action: String,
        requestCode: Int,
        iconRes: Int,
        title: String
    ): RemoteAction {
        val intent = Intent(action).setPackage(packageName)
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return RemoteAction(
            Icon.createWithResource(this, iconRes),
            title,
            title,
            pendingIntent
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val dataUri = intent.data
        if (intent.action == Intent.ACTION_VIEW && isDiscordAuthCallback(dataUri)) {
            if (dataUri != null) {
                VMTubeApplication.from(this).discordRpcManager.handleOAuthCallback(dataUri)
            }
            return
        }
        extractSharedText(intent)?.let {
            sharedTextState = it
        }
    }

    private fun isDiscordAuthCallback(uri: Uri?): Boolean {
        if (uri == null) return false
        val scheme = uri.scheme.orEmpty()
        return scheme.equals("discord-1583180092463513854", ignoreCase = true) ||
            (scheme.equals("vmtube", ignoreCase = true) && uri.host.equals("discord-auth", ignoreCase = true))
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() }
            Intent.ACTION_VIEW -> intent.dataString?.trim()?.takeIf { it.isNotEmpty() }
            else -> null
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        private const val ACTION_PIP_PREV = "${BuildConfig.APPLICATION_ID}.PIP_PREV"
        private const val ACTION_PIP_PLAY_PAUSE = "${BuildConfig.APPLICATION_ID}.PIP_PLAY_PAUSE"
        private const val ACTION_PIP_NEXT = "${BuildConfig.APPLICATION_ID}.PIP_NEXT"
    }
}
