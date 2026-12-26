package com.vmtube.app

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.app.UiModeManager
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
import com.vmtube.app.download.DownloadService
import com.vmtube.app.player.PlaybackBackgroundPolicy
import com.vmtube.app.player.PlayerUiState
import com.vmtube.app.tv.TvPairDeepLink
import com.vmtube.app.ui.VMTubeApp
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var sharedTextState by mutableStateOf<String?>(null)
    private var tvLoginCodeState by mutableStateOf<String?>(null)
    private var tvPairRequestState by mutableStateOf<TvPairDeepLink?>(null)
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
        val uiModeMgr = getSystemService(UiModeManager::class.java)
        if (uiModeMgr?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            val tvIntent = Intent(intent).apply {
                setClass(this@MainActivity, com.vmtube.app.tv.TvMainActivity::class.java)
            }
            startActivity(tvIntent)
            finish()
            return
        }
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        handleIncomingIntent(intent)

        val filter = IntentFilter().apply {
            addAction(ACTION_PIP_PREV)
            addAction(ACTION_PIP_PLAY_PAUSE)
            addAction(ACTION_PIP_NEXT)
        }
        ContextCompat.registerReceiver(this, pipActionReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        // Keep Android 12+ seamless auto-PiP params synced with video playback & Cast state
        val app = VMTubeApplication.from(this)
        val playerController = app.playerController
        lifecycleScope.launch {
            combine(
                playerController.uiState,
                app.castManager.state.map { it.connectedDevice != null }.distinctUntilChanged()
            ) { state, isCasting ->
                state to isCasting
            }
                .distinctUntilChangedBy { (state, isCasting) ->
                    listOf(state.hasActiveSession, state.playbackMode, state.isPlaying, isCasting)
                }
                .collect { (state, isCasting) ->
                    updatePipParams(state, isCasting)
                }
        }

        setContent {
            VMTubeApp(
                incomingSharedText = sharedTextState,
                onSharedTextConsumed = { sharedTextState = null },
                incomingTvLoginCode = tvLoginCodeState,
                onTvLoginCodeConsumed = { tvLoginCodeState = null },
                incomingTvPairRequest = tvPairRequestState,
                onTvPairRequestConsumed = { tvPairRequestState = null },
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
            val app = VMTubeApplication.from(this)
            app.setAppInForeground(true)
            app.playerController.ensureServiceConnected()
            app.discordRpcManager.setAppInForeground(true)
            app.castManager.onAppForegrounded()
            app.vmTubeAccountManager.onAppForegrounded()
        }
    }

    override fun onPause() {
        super.onPause()
        runCatching {
            val app = VMTubeApplication.from(this)
            app.setAppInForeground(false)
            if (PlaybackBackgroundPolicy.shouldStartDataSyncOnBackgroundTransition(
                    hasActiveDownloads = app.downloadManager.hasActiveDownloads(),
                    hasActiveContentLoad = app.hasActiveBackgroundContentLoad()
                )
            ) {
                DownloadService.startForBackgroundWork(this)
            }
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

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val app = VMTubeApplication.from(this)
        val state = app.playerController.uiState.value
        if (!app.castManager.isConnected &&
            !isInPictureInPictureMode &&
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
        val app = VMTubeApplication.from(this)
        if (app.castManager.isConnected) return
        val state = app.playerController.uiState.value
        if (!state.hasActiveSession || state.playbackMode != PlaybackMode.VIDEO) return
        runCatching {
            enterPictureInPictureMode(buildPipParams(state, isCastConnected = false))
        }
    }

    private fun updatePipParams(state: PlayerUiState, isCastConnected: Boolean) {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            setPictureInPictureParams(buildPipParams(state, isCastConnected))
        }
    }

    private fun buildPipParams(state: PlayerUiState, isCastConnected: Boolean): PictureInPictureParams {
        val canAutoEnter = !isCastConnected &&
            state.hasActiveSession &&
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder
                .setAutoEnterEnabled(canAutoEnter)
                .setSeamlessResizeEnabled(true)
        }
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
        if (intent.action == Intent.ACTION_VIEW && isTvLoginCallback(dataUri)) {
            val code = dataUri?.getQueryParameter("code")?.trim()?.uppercase()
            if (!code.isNullOrBlank()) {
                tvLoginCodeState = code
            }
            return
        }
        if (intent.action == Intent.ACTION_VIEW && isTvPairCallback(dataUri)) {
            val pairReq = TvPairDeepLink.parseUrl(dataUri?.toString())
            if (pairReq != null) {
                tvPairRequestState = pairReq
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

    private fun isTvLoginCallback(uri: Uri?): Boolean {
        if (uri == null) return false
        return uri.scheme.equals("vmtube", ignoreCase = true) &&
            uri.host.equals("tv-login", ignoreCase = true)
    }

    private fun isTvPairCallback(uri: Uri?): Boolean {
        if (uri == null) return false
        return uri.scheme.equals("vmtube", ignoreCase = true) &&
            uri.host.equals("tv-pair", ignoreCase = true)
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
