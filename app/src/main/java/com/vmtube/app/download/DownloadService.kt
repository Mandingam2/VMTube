package com.vmtube.app.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.vmtube.app.MainActivity
import com.vmtube.app.R
import com.vmtube.app.VMTubeApplication
import com.vmtube.app.core.model.DownloadStatus
import com.vmtube.app.player.PlaybackBackgroundPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class DownloadService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var lastWakeLockRefreshElapsedMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = VMTubeApplication.from(this)
        val initialLabel = app.backgroundContentLoadLabel.value
        val initialText = when {
            app.downloadManager.hasActiveDownloads() -> "Préparation du téléchargement..."
            !initialLabel.isNullOrBlank() -> initialLabel
            else -> "Chargement du contenu en cours…"
        }
        startAsForeground(buildNotification("VMTube", initialText, 0, true))

        if (observerJob == null) {
            observerJob = serviceScope.launch {
                combine(
                    app.downloadManager.jobs,
                    app.isAppInForeground,
                    app.backgroundContentLoadLabel
                ) { jobs, isForeground, contentLabel ->
                    Triple(jobs, isForeground, contentLabel)
                }.collectLatest { (jobs, isForeground, contentLabel) ->
                    val active = jobs.filter {
                        it.status == DownloadStatus.DOWNLOADING ||
                            it.status == DownloadStatus.PROCESSING ||
                            it.status == DownloadStatus.QUEUED
                    }
                    val keepForeground = PlaybackBackgroundPolicy.shouldKeepDataSyncForeground(
                        hasActiveDownloads = active.isNotEmpty(),
                        isAppInForeground = isForeground,
                        hasActiveContentLoad = !contentLabel.isNullOrBlank()
                    )
                    if (!keepForeground) {
                        releaseLocks()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@collectLatest
                    }

                    acquireLocks()
                    val manager = getSystemService(NotificationManager::class.java)
                    if (active.isNotEmpty()) {
                        val current = active.firstOrNull {
                            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PROCESSING
                        } ?: active.first()
                        val pct = current.progressPercent.toInt().coerceIn(0, 100)
                        val indeterminate = current.status != DownloadStatus.DOWNLOADING || pct == 0
                        val text = if (active.size > 1) {
                            "${current.formatLabel} • ${pct}% (${active.size} restants)"
                        } else {
                            "${current.formatLabel} • ${pct}% ${current.speedText}".trim()
                        }
                        manager.notify(
                            NOTIFICATION_ID,
                            buildNotification(current.title, text, pct, indeterminate)
                        )
                    } else if (!contentLabel.isNullOrBlank()) {
                        manager.notify(
                            NOTIFICATION_ID,
                            buildNotification("VMTube", contentLabel, 0, indeterminate = true)
                        )
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            super.onTimeout(startId, fgsType)
        }
        runCatching {
            VMTubeApplication.from(this).appLogger.warn(
                "DownloadService",
                "Foreground dataSync timeout reached (startId=$startId, type=$fgsType)"
            )
        }
        releaseLocks()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun acquireLocks() {
        runCatching {
            val wifi = applicationContext.getSystemService(WifiManager::class.java)
            if (wifi != null && wifiLock == null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wifi.createWifiLock(mode, "vmtube_datasync_wifi").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
        runCatching {
            val power = applicationContext.getSystemService(PowerManager::class.java)
            if (power != null && wakeLock == null) {
                wakeLock = power.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "VMTube:DataSync"
                ).apply {
                    setReferenceCounted(false)
                }
            }
            val nowMs = SystemClock.elapsedRealtime()
            if (wakeLock?.isHeld == false || nowMs - lastWakeLockRefreshElapsedMs >= 60_000L) {
                wakeLock?.acquire(15L * 60L * 1000L)
                lastWakeLockRefreshElapsedMs = nowMs
            }
        }
    }

    private fun releaseLocks() {
        lastWakeLockRefreshElapsedMs = 0L
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun startAsForeground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun buildNotification(
        title: String,
        text: String,
        progress: Int,
        indeterminate: Boolean
    ): Notification {
        val tapIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            10,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, progress, indeterminate)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Téléchargements VMTube",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseLocks()
        observerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "vmtube_downloads"
        private const val NOTIFICATION_ID = 2001

        fun startForBackgroundWork(context: Context) {
            runCatching {
                val intent = Intent(context, DownloadService::class.java)
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
