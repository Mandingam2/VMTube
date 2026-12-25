package com.vmtube.app.download

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.content.ContextCompat
import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadJob
import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.DownloadRequestConfig
import com.vmtube.app.core.model.DownloadStatus
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.storage.StorageManager
import com.vmtube.app.core.util.CounterpartMatcher
import com.vmtube.app.core.util.CounterpartOverridePolicy
import com.vmtube.app.core.util.DownloadDuplicateFilter
import com.vmtube.app.core.util.NetworkDownloadPolicy
import com.vmtube.app.core.util.NetworkTransportKind
import com.vmtube.app.core.util.PlannedDownloadTask
import com.vmtube.app.core.util.PrivacyPolicy
import com.vmtube.app.data.db.VmTubeDatabase
import com.vmtube.app.data.engine.YtDlpEngine
import com.vmtube.app.data.network.InnertubeClient
import com.vmtube.app.data.network.LyricsRepository
import com.vmtube.app.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID

data class DownloadEnqueueResult(
    val enqueuedJobs: Int,
    val skippedAlreadyDownloaded: Int,
    val skippedAlreadyQueued: Int,
    val isPaused: Boolean,
    val waitingForWifi: Boolean = false
)

class DownloadManager(
    private val context: Context,
    private val ytDlpEngine: YtDlpEngine,
    private val innertubeClient: InnertubeClient,
    private val lyricsRepository: LyricsRepository,
    private val storageManager: StorageManager,
    private val database: VmTubeDatabase,
    private val settingsRepository: SettingsRepository,
    private val logger: AppLogger
) {
    private data class ActiveExecution(
        val executionId: String,
        val job: Job
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueMutex = Mutex()
    private val activeTasks = mutableMapOf<String, ActiveExecution>()
    private val pausedJobExecutions = mutableSetOf<String>()
    private val cancelledJobExecutions = mutableSetOf<String>()
    private val wifiPausedJobIds = mutableSetOf<String>()

    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()

    private val _isQueuePaused = MutableStateFlow(false)
    val isQueuePaused: StateFlow<Boolean> = _isQueuePaused.asStateFlow()

    private val _isWaitingForWifi = MutableStateFlow(false)
    val isWaitingForWifi: StateFlow<Boolean> = _isWaitingForWifi.asStateFlow()

    fun hasActiveDownloads(): Boolean = _jobs.value.any {
        it.status == DownloadStatus.DOWNLOADING ||
            it.status == DownloadStatus.PROCESSING ||
            it.status == DownloadStatus.QUEUED
    }

    init {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching {
            cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch { onNetworkOrPolicyChanged() }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    scope.launch { onNetworkOrPolicyChanged() }
                }

                override fun onLost(network: Network) {
                    scope.launch { onNetworkOrPolicyChanged() }
                }
            })
        }
        scope.launch {
            settingsRepository.settingsFlow
                .map { it.allowMobileDataDownloads }
                .distinctUntilChanged()
                .collect {
                    onNetworkOrPolicyChanged()
                }
        }
    }

    private fun currentNetworkTransport(): NetworkTransportKind {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetworkTransportKind.UNMETERED_WIFI
        val network = cm.activeNetwork ?: return NetworkTransportKind.OFFLINE
        val caps = cm.getNetworkCapabilities(network) ?: return NetworkTransportKind.OFFLINE
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return NetworkTransportKind.OFFLINE
        }
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransportKind.UNMETERED_WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransportKind.UNMETERED_WIFI
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) -> NetworkTransportKind.UNMETERED_WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransportKind.CELLULAR_MOBILE
            else -> NetworkTransportKind.UNMETERED_WIFI
        }
    }

    private suspend fun onNetworkOrPolicyChanged() {
        val allowMobile = settingsRepository.current().allowMobileDataDownloads
        val transport = currentNetworkTransport()
        val mustWaitForWifi = NetworkDownloadPolicy.shouldWaitForWifi(transport, allowMobile)
        if (mustWaitForWifi) {
            val toCancel = mutableListOf<String>()
            queueMutex.withLock {
                _jobs.update { list ->
                    list.map { job ->
                        when (job.status) {
                            DownloadStatus.QUEUED -> {
                                wifiPausedJobIds.add(job.jobId)
                                job.copy(
                                    status = DownloadStatus.PAUSED,
                                    speedText = "",
                                    etaText = "",
                                    statusMessage = "Wi-Fi",
                                    errorMessage = null
                                )
                            }
                            DownloadStatus.DOWNLOADING -> {
                                toCancel.add(job.jobId)
                                wifiPausedJobIds.add(job.jobId)
                                activeTasks[job.jobId]?.let { pausedJobExecutions.add(it.executionId) }
                                job.copy(
                                    status = DownloadStatus.PAUSED,
                                    speedText = "",
                                    etaText = "",
                                    statusMessage = "Wi-Fi",
                                    errorMessage = null
                                )
                            }
                            else -> job
                        }
                    }
                }
                _isWaitingForWifi.value = wifiPausedJobIds.isNotEmpty()
                toCancel.forEach { id -> activeTasks[id]?.job?.cancel() }
            }
            toCancel.forEach { id -> ytDlpEngine.cancelProcess(id) }
        } else if (NetworkDownloadPolicy.isDownloadAllowed(transport, allowMobile)) {
            var shouldResume = false
            queueMutex.withLock {
                _isWaitingForWifi.value = false
                if (wifiPausedJobIds.isNotEmpty() && !_isQueuePaused.value) {
                    _jobs.update { list ->
                        list.map { job ->
                            if (job.jobId in wifiPausedJobIds && job.status == DownloadStatus.PAUSED) {
                                shouldResume = true
                                job.copy(
                                    status = DownloadStatus.QUEUED,
                                    statusMessage = "",
                                    errorMessage = null
                                )
                            } else {
                                job
                            }
                        }
                    }
                    wifiPausedJobIds.clear()
                } else {
                    wifiPausedJobIds.clear()
                }
            }
            if (shouldResume) {
                startForegroundServiceIfNeeded()
                dispatchPendingLocked()
            }
        }
    }

    private fun isVersionAlreadyDownloaded(mediaId: String, isVideo: Boolean): Boolean {
        val dl = database.getDownloadedMediaSync(mediaId) ?: return false
        return if (isVideo) {
            dl.hasVideo && storageManager.exists(dl.videoUri)
        } else {
            dl.hasAudio && storageManager.exists(dl.audioUri)
        }
    }

    private fun existingVersionUri(mediaId: String, isVideo: Boolean): String? {
        val dl = database.getDownloadedMediaSync(mediaId) ?: return null
        return if (isVideo) dl.videoUri else dl.audioUri
    }

    suspend fun enqueue(config: DownloadRequestConfig): DownloadEnqueueResult = withContext(Dispatchers.IO) {
        enqueueInternal(listOf(config.item), config, isBatch = false)
    }

    suspend fun enqueueBatch(
        items: List<MediaItem>,
        baseConfig: DownloadRequestConfig
    ): DownloadEnqueueResult = withContext(Dispatchers.IO) {
        enqueueInternal(items, baseConfig, isBatch = true)
    }

    private suspend fun enqueueInternal(
        items: List<MediaItem>,
        baseConfig: DownloadRequestConfig,
        isBatch: Boolean
    ): DownloadEnqueueResult {
        var result: DownloadEnqueueResult
        var shouldStartService = false
        val allowMobile = settingsRepository.current().allowMobileDataDownloads
        val waitingWifi = NetworkDownloadPolicy.shouldWaitForWifi(currentNetworkTransport(), allowMobile)
        queueMutex.withLock {
            val activeKeys = _jobs.value
                .filter {
                    it.status == DownloadStatus.QUEUED ||
                        it.status == DownloadStatus.PAUSED ||
                        it.status == DownloadStatus.DOWNLOADING ||
                        it.status == DownloadStatus.PROCESSING
                }
                .map { it.mediaId to it.isVideo }
                .toSet()

            val plan = DownloadDuplicateFilter.filterRequests(
                items = items,
                mode = baseConfig.mode,
                isAlreadyDownloaded = ::isVersionAlreadyDownloaded,
                activeJobKeys = activeKeys
            )

            val initialStatus = if (_isQueuePaused.value || waitingWifi) DownloadStatus.PAUSED else DownloadStatus.QUEUED
            val createdJobs = plan.tasks.map { task ->
                val cfg = if (isBatch) {
                    baseConfig.copy(item = task.item, customFileName = null)
                } else {
                    baseConfig.copy(item = task.item)
                }
                buildJobForTask(task, cfg, initialStatus).let { built ->
                    if (waitingWifi) {
                        wifiPausedJobIds.add(built.jobId)
                        built.copy(statusMessage = "Wi-Fi")
                    } else {
                        built
                    }
                }
            }

            if (createdJobs.isNotEmpty()) {
                _jobs.update { current ->
                    if (isBatch) createdJobs.reversed() + current else createdJobs + current
                }
                if (waitingWifi) {
                    _isWaitingForWifi.value = true
                }
                shouldStartService = !_isQueuePaused.value && !waitingWifi
            }

            result = DownloadEnqueueResult(
                enqueuedJobs = createdJobs.size,
                skippedAlreadyDownloaded = plan.skippedAlreadyDownloaded,
                skippedAlreadyQueued = plan.skippedAlreadyQueued,
                isPaused = _isQueuePaused.value,
                waitingForWifi = waitingWifi && createdJobs.isNotEmpty()
            )
        }

        if (shouldStartService) {
            startForegroundServiceIfNeeded()
            dispatchPendingLocked()
        }
        return result
    }

    private fun buildJobForTask(
        task: PlannedDownloadTask,
        config: DownloadRequestConfig,
        initialStatus: DownloadStatus
    ): DownloadJob {
        val item = task.item
        val formatLabel = if (task.isVideo) {
            "${config.videoHeight}p ${config.videoContainer.ext.uppercase()}"
        } else {
            val bitrateTag = if (config.audioFormat.supportsBitrate) " ${config.audioBitrate}k" else ""
            "${config.audioFormat.ext.uppercase()}$bitrateTag"
        }
        return DownloadJob(
            jobId = "dl_${UUID.randomUUID().toString().take(10)}",
            mediaId = item.id,
            title = item.title,
            author = item.author,
            thumbnailUrl = item.thumbnailUrl,
            contentMode = item.contentMode,
            isVideo = task.isVideo,
            formatLabel = formatLabel,
            status = initialStatus,
            requestConfig = config
        )
    }

    fun toggleQueuePaused() {
        if (_isQueuePaused.value) resumeQueue() else pauseQueue()
    }

    fun pauseQueue() {
        scope.launch {
            val downloadingIds = mutableListOf<String>()
            queueMutex.withLock {
                _isQueuePaused.value = true
                _jobs.update { list ->
                    list.map { job ->
                        when (job.status) {
                            DownloadStatus.QUEUED -> job.copy(
                                status = DownloadStatus.PAUSED,
                                speedText = "",
                                etaText = "",
                                errorMessage = null
                            )
                            DownloadStatus.DOWNLOADING -> {
                                downloadingIds.add(job.jobId)
                                activeTasks[job.jobId]?.let { pausedJobExecutions.add(it.executionId) }
                                job.copy(
                                    status = DownloadStatus.PAUSED,
                                    speedText = "",
                                    etaText = "",
                                    errorMessage = null
                                )
                            }
                            else -> job
                        }
                    }
                }
                downloadingIds.forEach { id ->
                    activeTasks[id]?.job?.cancel()
                }
            }
            downloadingIds.forEach { id ->
                ytDlpEngine.cancelProcess(id)
            }
        }
    }

    fun resumeQueue() {
        scope.launch {
            var hasQueued = false
            val allowMobile = settingsRepository.current().allowMobileDataDownloads
            val waitingWifi = NetworkDownloadPolicy.shouldWaitForWifi(currentNetworkTransport(), allowMobile)
            queueMutex.withLock {
                _isQueuePaused.value = false
                if (waitingWifi) {
                    _jobs.update { list ->
                        list.map { job ->
                            if (job.status == DownloadStatus.PAUSED || job.status == DownloadStatus.QUEUED) {
                                wifiPausedJobIds.add(job.jobId)
                                job.copy(
                                    status = DownloadStatus.PAUSED,
                                    statusMessage = "Wi-Fi",
                                    errorMessage = null
                                )
                            } else {
                                job
                            }
                        }
                    }
                    _isWaitingForWifi.value = wifiPausedJobIds.isNotEmpty()
                } else {
                    wifiPausedJobIds.clear()
                    _isWaitingForWifi.value = false
                    _jobs.update { list ->
                        list.map { job ->
                            if (job.status == DownloadStatus.PAUSED) {
                                hasQueued = true
                                job.copy(
                                    status = DownloadStatus.QUEUED,
                                    speedText = "",
                                    etaText = "",
                                    statusMessage = "",
                                    errorMessage = null
                                )
                            } else {
                                if (job.status == DownloadStatus.QUEUED) {
                                    hasQueued = true
                                }
                                job
                            }
                        }
                    }
                }
            }
            if (hasQueued && !waitingWifi) {
                startForegroundServiceIfNeeded()
                dispatchPendingLocked()
            }
        }
    }

    fun cancelJob(jobId: String) {
        scope.launch {
            ytDlpEngine.cancelProcess(jobId)
            queueMutex.withLock {
                activeTasks[jobId]?.let { active ->
                    pausedJobExecutions.remove(active.executionId)
                    cancelledJobExecutions.add(active.executionId)
                    active.job.cancel()
                }
                wifiPausedJobIds.remove(jobId)
                _isWaitingForWifi.value = wifiPausedJobIds.isNotEmpty()
                updateJob(jobId) {
                    if (it.status == DownloadStatus.DONE) it
                    else it.copy(status = DownloadStatus.CANCELLED, errorMessage = null)
                }
                val hasRemaining = _jobs.value.any {
                    it.status == DownloadStatus.QUEUED ||
                        it.status == DownloadStatus.PAUSED ||
                        it.status == DownloadStatus.DOWNLOADING ||
                        it.status == DownloadStatus.PROCESSING
                }
                if (!hasRemaining) {
                    _isQueuePaused.value = false
                    wifiPausedJobIds.clear()
                    _isWaitingForWifi.value = false
                }
            }
            runCatching { File(context.cacheDir, "dl_stage/$jobId").deleteRecursively() }
            dispatchPendingLocked()
        }
    }

    fun retryJob(jobId: String) {
        scope.launch {
            var paused = false
            val allowMobile = settingsRepository.current().allowMobileDataDownloads
            val waitingWifi = NetworkDownloadPolicy.shouldWaitForWifi(currentNetworkTransport(), allowMobile)
            queueMutex.withLock {
                paused = _isQueuePaused.value
                val targetStatus = if (paused || waitingWifi) DownloadStatus.PAUSED else DownloadStatus.QUEUED
                if (waitingWifi) {
                    wifiPausedJobIds.add(jobId)
                    _isWaitingForWifi.value = true
                }
                updateJob(jobId) {
                    it.copy(
                        status = targetStatus,
                        progressPercent = 0f,
                        speedText = "",
                        etaText = "",
                        statusMessage = if (waitingWifi) "Wi-Fi" else "",
                        errorMessage = null
                    )
                }
            }
            if (!paused && !waitingWifi) {
                startForegroundServiceIfNeeded()
                dispatchPendingLocked()
            }
        }
    }

    fun clearCompleted() {
        scope.launch {
            queueMutex.withLock {
                _jobs.update { list ->
                    list.filter {
                        it.status == DownloadStatus.QUEUED ||
                            it.status == DownloadStatus.PAUSED ||
                            it.status == DownloadStatus.DOWNLOADING ||
                            it.status == DownloadStatus.PROCESSING
                    }
                }
            }
        }
    }

    private suspend fun dispatchPendingLocked() {
        if (_isQueuePaused.value) return
        val settings = settingsRepository.current()
        if (NetworkDownloadPolicy.shouldWaitForWifi(currentNetworkTransport(), settings.allowMobileDataDownloads)) {
            return
        }
        val maxConcurrent = settings.maxConcurrentDownloads.coerceIn(1, 3)

        queueMutex.withLock {
            if (_isQueuePaused.value) return
            val candidates = _jobs.value
                .filter { it.status == DownloadStatus.QUEUED && !activeTasks.containsKey(it.jobId) }
                .reversed() // FIFO among queued items

            for (job in candidates) {
                if (activeTasks.size >= maxConcurrent) break
                val execId = UUID.randomUUID().toString()
                val worker = scope.launch {
                    runJob(job, execId)
                }
                activeTasks[job.jobId] = ActiveExecution(execId, worker)
                updateJob(job.jobId) { it.copy(status = DownloadStatus.DOWNLOADING) }
            }
        }
    }

    private suspend fun runJob(job: DownloadJob, executionId: String) {
        val stagingDir = File(context.cacheDir, "dl_stage/${job.jobId}")
        try {
            val cfg = job.requestConfig
            val item = cfg.item

            // Secondary guard: never re-download an existing version on disk
            if (isVersionAlreadyDownloaded(item.id, job.isVideo)) {
                val existingUri = existingVersionUri(item.id, job.isVideo)
                updateJob(job.jobId) {
                    it.copy(
                        status = DownloadStatus.DONE,
                        progressPercent = 100f,
                        outputUri = existingUri,
                        speedText = "",
                        etaText = "",
                        errorMessage = null
                    )
                }
                logger.info("DownloadManager", "Skipped already downloaded ${job.jobId} (${item.id}, video=${job.isVideo})")
                return
            }

            val settings = settingsRepository.current()
            val effectiveCookie = PrivacyPolicy.effectiveGoogleCookie(
                settings.googleCookieHeader,
                settings.privateBrowsingEnabled
            )
            val cookieFile = settingsRepository.getActiveCookieFileOrNull(effectiveCookie)

            var targetId = item.id
            val manualOverride = database.getCounterpartOverrideSync(item.id)
            val effectiveItem = CounterpartOverridePolicy.applyOverride(item, manualOverride)
            val resolvedModeForUrl = if (!job.isVideo && effectiveItem.contentMode == ContentMode.YOUTUBE_MUSIC) {
                ContentMode.YOUTUBE_MUSIC
            } else {
                effectiveItem.contentMode
            }
            if (!effectiveItem.isPlaylist) {
                val presetId = if (job.isVideo) {
                    effectiveItem.counterpartVideoId
                } else {
                    effectiveItem.counterpartAudioId
                }
                if (!presetId.isNullOrBlank()) {
                    targetId = presetId
                } else {
                    val match = innertubeClient.resolveCounterparts(
                        item = effectiveItem,
                        language = settings.language,
                        cookieHeader = settings.googleCookieHeader
                    )
                    targetId = if (job.isVideo) {
                        match.videoId ?: effectiveItem.id
                    } else {
                        match.audioId ?: effectiveItem.id
                    }
                }
            }

            val targetContentMode = if (!job.isVideo && targetId != effectiveItem.id) {
                ContentMode.YOUTUBE_MUSIC
            } else {
                resolvedModeForUrl
            }
            val downloadUrl = MediaItem.buildWatchUrl(targetId, targetContentMode)
            val stagedFile = ytDlpEngine.downloadMedia(
                processId = job.jobId,
                url = downloadUrl,
                isVideo = job.isVideo,
                config = cfg,
                cookieFile = cookieFile,
                stagingDir = stagingDir
            ) { pct, speed, eta, line ->
                val isProcessing = line.contains("[Merger]", ignoreCase = true) ||
                    line.contains("[ExtractAudio]", ignoreCase = true) ||
                    line.contains("[Metadata]", ignoreCase = true) ||
                    line.contains("[EmbedThumbnail]", ignoreCase = true) ||
                    line.contains("[SponsorBlock]", ignoreCase = true)
                updateJob(job.jobId) { current ->
                    if (current.status == DownloadStatus.CANCELLED || current.status == DownloadStatus.PAUSED) {
                        current
                    } else {
                        current.copy(
                            status = if (isProcessing) DownloadStatus.PROCESSING else DownloadStatus.DOWNLOADING,
                            progressPercent = if (pct >= 0f) pct else current.progressPercent,
                            speedText = speed.ifBlank { current.speedText },
                            etaText = eta.ifBlank { current.etaText },
                            statusMessage = line.take(120)
                        )
                    }
                }
            }

            val baseDisplayName = cfg.customFileName?.takeIf { it.isNotBlank() }
                ?: if (item.author.isNotBlank()) "${item.title} - ${item.author}" else item.title
            val mimeType = if (job.isVideo) cfg.videoContainer.mimeType else cfg.audioFormat.mimeType

            updateJob(job.jobId) {
                it.copy(status = DownloadStatus.PROCESSING, progressPercent = 99f)
            }

            val isProtected = if (job.isVideo) cfg.protectVideo else cfg.protectAudio
            val saved = storageManager.saveStagedFile(
                stagedFile = stagedFile,
                desiredDisplayName = baseDisplayName,
                mimeType = mimeType,
                treeUriString = cfg.treeUri,
                isVideo = job.isVideo,
                isProtected = isProtected,
                title = item.title,
                artist = item.author,
                album = CounterpartMatcher.sanitizeAlbumName(item.album)
            )

            // Link both Audio and Video under the same item.id in downloaded_media
            database.upsertDownloadedVersion(
                item = item,
                isVideo = job.isVideo,
                uriString = saved.uriString,
                formatLabel = job.formatLabel,
                sizeBytes = saved.sizeBytes
            )

            // Save offline synced lyrics (+ Romaji) and video subtitles cleanly without failing the download
            if (cfg.downloadLyrics && !item.isPlaylist) {
                runCatching {
                    withTimeoutOrNull(8_000L) {
                        val queryItem = if (!job.isVideo && targetId != item.id) {
                            item.copy(counterpartAudioId = targetId)
                        } else {
                            item
                        }
                        lyricsRepository.getLyrics(
                            item = queryItem,
                            language = settings.language,
                            cookieHeader = settings.googleCookieHeader,
                            musixmatchApiKey = settings.musixmatchApiKey
                        )?.let { fetched ->
                            lyricsRepository.saveLyricsOffline(item.id, fetched)
                        }
                    }
                }
            }
            if (job.isVideo && !item.isPlaylist) {
                runCatching {
                    withTimeoutOrNull(8_000L) {
                        val fastInfo = innertubeClient.fetchPlayerStreamsFast(
                            videoId = targetId,
                            language = settings.language,
                            contentMode = item.contentMode
                        )
                        val tracks = fastInfo?.subtitleTracks.orEmpty()
                        val pickedTracks = listOfNotNull(
                            tracks.firstOrNull { !it.isAutoGenerated && it.languageCode.startsWith(settings.language, ignoreCase = true) }
                                ?: tracks.firstOrNull { it.languageCode.startsWith(settings.language, ignoreCase = true) },
                            tracks.firstOrNull { !it.isAutoGenerated && it.languageCode.startsWith("en", ignoreCase = true) }
                                ?: tracks.firstOrNull { it.languageCode.startsWith("en", ignoreCase = true) }
                        ).distinctBy { it.languageCode }.ifEmpty { tracks.take(1) }
                        for (track in pickedTracks) {
                            val cues = innertubeClient.fetchSubtitleCues(track)
                            if (cues.isNotEmpty()) {
                                database.saveSubtitles(item.id, track, cues)
                            }
                        }
                    }
                }
            }

            updateJob(job.jobId) {
                it.copy(
                    status = DownloadStatus.DONE,
                    progressPercent = 100f,
                    outputUri = saved.uriString,
                    statusMessage = saved.fileName,
                    errorMessage = null
                )
            }
            logger.info("DownloadManager", "Completed ${job.jobId} -> ${saved.fileName}")
        } catch (_: CancellationException) {
            handleInterruptedJob(job.jobId, executionId, errorMsg = null)
        } catch (t: Throwable) {
            handleInterruptedJob(job.jobId, executionId, errorMsg = t.message ?: "Download failed", throwable = t)
        } finally {
            var shouldDeleteStaging = false
            queueMutex.withLock {
                if (activeTasks[job.jobId]?.executionId == executionId) {
                    activeTasks.remove(job.jobId)
                }
                pausedJobExecutions.remove(executionId)
                cancelledJobExecutions.remove(executionId)
                val status = _jobs.value.firstOrNull { it.jobId == job.jobId }?.status
                shouldDeleteStaging = status != DownloadStatus.PAUSED && status != DownloadStatus.QUEUED
            }
            if (shouldDeleteStaging) {
                runCatching { stagingDir.deleteRecursively() }
            }
            dispatchPendingLocked()
        }
    }

    private suspend fun handleInterruptedJob(
        jobId: String,
        executionId: String,
        errorMsg: String?,
        throwable: Throwable? = null
    ) {
        val (wasPaused, wasCancelled) = queueMutex.withLock {
            (executionId in pausedJobExecutions) to (executionId in cancelledJobExecutions)
        }
        val currentStatus = _jobs.value.firstOrNull { it.jobId == jobId }?.status
        when {
            wasPaused || currentStatus == DownloadStatus.PAUSED -> {
                updateJob(jobId) { cur ->
                    // Preserve QUEUED if user already clicked Resume while unwinding
                    if (cur.status == DownloadStatus.QUEUED) cur
                    else cur.copy(
                        status = DownloadStatus.PAUSED,
                        speedText = "",
                        etaText = "",
                        errorMessage = null
                    )
                }
            }
            wasCancelled || currentStatus == DownloadStatus.CANCELLED || errorMsg == null ||
                errorMsg.contains("cancel", ignoreCase = true) ||
                errorMsg.contains("interrupt", ignoreCase = true) -> {
                updateJob(jobId) { cur ->
                    if (cur.status == DownloadStatus.QUEUED || cur.status == DownloadStatus.DONE) cur
                    else cur.copy(status = DownloadStatus.CANCELLED, errorMessage = null)
                }
            }
            else -> {
                logger.error("DownloadManager", "Failed $jobId", throwable)
                updateJob(jobId) {
                    it.copy(status = DownloadStatus.ERROR, errorMessage = errorMsg)
                }
            }
        }
    }

    private fun updateJob(jobId: String, transform: (DownloadJob) -> DownloadJob) {
        _jobs.update { list ->
            list.map { if (it.jobId == jobId) transform(it) else it }
        }
    }

    private fun startForegroundServiceIfNeeded() {
        runCatching {
            val intent = Intent(context, DownloadService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }.onFailure {
            logger.warn("DownloadManager", "Could not start DownloadService", it)
        }
    }
}
