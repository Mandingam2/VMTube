package com.vmtube.app.download

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadJob
import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.DownloadRequestConfig
import com.vmtube.app.core.model.DownloadStatus
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.storage.StorageManager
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID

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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueMutex = Mutex()
    private val activeTasks = mutableMapOf<String, Job>()

    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()

    fun enqueue(config: DownloadRequestConfig) {
        val createdJobs = buildJobsForConfig(config)
        scope.launch {
            queueMutex.withLock {
                _jobs.update { current -> createdJobs + current }
            }
            startForegroundServiceIfNeeded()
            dispatchPendingLocked()
        }
    }

    fun enqueueBatch(items: List<MediaItem>, baseConfig: DownloadRequestConfig) {
        val allJobs = items.flatMap { track ->
            buildJobsForConfig(baseConfig.copy(item = track, customFileName = null))
        }
        if (allJobs.isEmpty()) return
        scope.launch {
            queueMutex.withLock {
                _jobs.update { current -> allJobs.reversed() + current }
            }
            startForegroundServiceIfNeeded()
            dispatchPendingLocked()
        }
    }

    private fun buildJobsForConfig(config: DownloadRequestConfig): List<DownloadJob> {
        val jobs = mutableListOf<DownloadJob>()
        val item = config.item
        if (config.mode == DownloadMode.VIDEO || config.mode == DownloadMode.BOTH) {
            jobs.add(
                DownloadJob(
                    jobId = "dl_${UUID.randomUUID().toString().take(10)}",
                    mediaId = item.id,
                    title = item.title,
                    author = item.author,
                    thumbnailUrl = item.thumbnailUrl,
                    contentMode = item.contentMode,
                    isVideo = true,
                    formatLabel = "${config.videoHeight}p ${config.videoContainer.ext.uppercase()}",
                    status = DownloadStatus.QUEUED,
                    requestConfig = config
                )
            )
        }
        if (config.mode == DownloadMode.AUDIO || config.mode == DownloadMode.BOTH) {
            val bitrateTag = if (config.audioFormat.supportsBitrate) " ${config.audioBitrate}k" else ""
            jobs.add(
                DownloadJob(
                    jobId = "dl_${UUID.randomUUID().toString().take(10)}",
                    mediaId = item.id,
                    title = item.title,
                    author = item.author,
                    thumbnailUrl = item.thumbnailUrl,
                    contentMode = item.contentMode,
                    isVideo = false,
                    formatLabel = "${config.audioFormat.ext.uppercase()}$bitrateTag",
                    status = DownloadStatus.QUEUED,
                    requestConfig = config
                )
            )
        }
        return jobs
    }

    fun cancelJob(jobId: String) {
        scope.launch {
            ytDlpEngine.cancelProcess(jobId)
            queueMutex.withLock {
                activeTasks[jobId]?.cancel()
                activeTasks.remove(jobId)
                updateJob(jobId) {
                    if (it.status == DownloadStatus.DONE) it
                    else it.copy(status = DownloadStatus.CANCELLED, errorMessage = null)
                }
            }
            dispatchPendingLocked()
        }
    }

    fun retryJob(jobId: String) {
        scope.launch {
            queueMutex.withLock {
                updateJob(jobId) {
                    it.copy(
                        status = DownloadStatus.QUEUED,
                        progressPercent = 0f,
                        speedText = "",
                        etaText = "",
                        statusMessage = "",
                        errorMessage = null
                    )
                }
            }
            startForegroundServiceIfNeeded()
            dispatchPendingLocked()
        }
    }

    fun clearCompleted() {
        scope.launch {
            queueMutex.withLock {
                _jobs.update { list ->
                    list.filter {
                        it.status == DownloadStatus.QUEUED ||
                            it.status == DownloadStatus.DOWNLOADING ||
                            it.status == DownloadStatus.PROCESSING
                    }
                }
            }
        }
    }

    private suspend fun dispatchPendingLocked() {
        val settings = settingsRepository.current()
        val maxConcurrent = settings.maxConcurrentDownloads.coerceIn(1, 3)

        queueMutex.withLock {
            val candidates = _jobs.value
                .filter { it.status == DownloadStatus.QUEUED && !activeTasks.containsKey(it.jobId) }
                .reversed() // FIFO among queued items

            for (job in candidates) {
                if (activeTasks.size >= maxConcurrent) break
                val worker = scope.launch {
                    runJob(job)
                }
                activeTasks[job.jobId] = worker
                updateJob(job.jobId) { it.copy(status = DownloadStatus.DOWNLOADING) }
            }
        }
    }

    private suspend fun runJob(job: DownloadJob) {
        val stagingDir = File(context.cacheDir, "dl_stage/${job.jobId}")
        try {
            val settings = settingsRepository.current()
            val cookieFile = settingsRepository.getActiveCookieFileOrNull(settings.googleCookieHeader)
            val cfg = job.requestConfig
            val item = cfg.item

            var targetId = item.id
            val resolvedModeForUrl = if (!job.isVideo && item.contentMode == ContentMode.YOUTUBE_MUSIC) {
                ContentMode.YOUTUBE_MUSIC
            } else {
                item.contentMode
            }
            if (!item.isPlaylist) {
                val presetId = if (job.isVideo) item.counterpartVideoId else item.counterpartAudioId
                if (!presetId.isNullOrBlank()) {
                    targetId = presetId
                } else {
                    val match = innertubeClient.resolveCounterparts(
                        item = item,
                        language = settings.language,
                        cookieHeader = settings.googleCookieHeader
                    )
                    targetId = if (job.isVideo) {
                        match.videoId ?: item.id
                    } else {
                        match.audioId ?: item.id
                    }
                }
            }

            val targetContentMode = if (!job.isVideo && targetId != item.id) {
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
                    if (current.status == DownloadStatus.CANCELLED) current
                    else current.copy(
                        status = if (isProcessing) DownloadStatus.PROCESSING else DownloadStatus.DOWNLOADING,
                        progressPercent = if (pct >= 0f) pct else current.progressPercent,
                        speedText = speed.ifBlank { current.speedText },
                        etaText = eta.ifBlank { current.etaText },
                        statusMessage = line.take(120)
                    )
                }
            }

            val baseDisplayName = cfg.customFileName?.takeIf { it.isNotBlank() }
                ?: if (item.author.isNotBlank()) "${item.title} - ${item.author}" else item.title
            val mimeType = if (job.isVideo) cfg.videoContainer.mimeType else cfg.audioFormat.mimeType

            updateJob(job.jobId) {
                it.copy(status = DownloadStatus.PROCESSING, progressPercent = 99f)
            }

            val saved = storageManager.saveStagedFile(
                stagedFile = stagedFile,
                desiredDisplayName = baseDisplayName,
                mimeType = mimeType,
                treeUriString = cfg.treeUri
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
            updateJob(job.jobId) {
                it.copy(status = DownloadStatus.CANCELLED)
            }
        } catch (t: Throwable) {
            val msg = t.message ?: "Download failed"
            if (msg.contains("cancel", ignoreCase = true) || msg.contains("interrupt", ignoreCase = true)) {
                updateJob(job.jobId) { it.copy(status = DownloadStatus.CANCELLED) }
            } else {
                logger.error("DownloadManager", "Failed ${job.jobId}", t)
                updateJob(job.jobId) {
                    it.copy(status = DownloadStatus.ERROR, errorMessage = msg)
                }
            }
        } finally {
            runCatching { stagingDir.deleteRecursively() }
            queueMutex.withLock {
                activeTasks.remove(job.jobId)
            }
            dispatchPendingLocked()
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
