package com.vmtube.app.data.engine

import android.content.Context
import android.net.ConnectivityManager
import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.AudioFormat
import com.vmtube.app.core.model.AudioStreamOption
import com.vmtube.app.core.model.AudioTrackOption
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadRequestConfig
import com.vmtube.app.core.model.EngineState
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaylistDetails
import com.vmtube.app.core.model.ResolvedMediaInfo
import com.vmtube.app.core.model.VideoStreamOption
import com.vmtube.app.core.util.UrlParser
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Deduplicates concurrent in-flight extractions by key and delays orphan subprocess
 * cancellation by [orphanGraceMs] so preload -> playItem handoffs share one resolution.
 */
internal class SingleFlightResolver<V>(
    private val scope: CoroutineScope,
    private val orphanGraceMs: Long = 2_000L
) {
    private class Entry<V>(val key: String) {
        val lock = Any()
        val deferred = CompletableDeferred<V>()
        val activeWaiters = AtomicInteger(0)
        var graceCancelJob: Job? = null
        @Volatile
        var cancelHook: (() -> Unit)? = null
        @Volatile
        var started: Boolean = false
        lateinit var job: Job
        @Volatile
        var retired: Boolean = false
    }

    private val inFlight = ConcurrentHashMap<String, Entry<V>>()

    suspend fun execute(
        key: String,
        forceFresh: Boolean = false,
        onOrphanCancel: (() -> Unit)? = null,
        block: suspend () -> V
    ): V {
        if (forceFresh) {
            return try {
                block()
            } catch (c: CancellationException) {
                onOrphanCancel?.invoke()
                throw c
            }
        }

        while (true) {
            val entry = inFlight.computeIfAbsent(key) { Entry(key) }
            val joined = synchronized(entry.lock) {
                if (entry.retired || entry.deferred.isCompleted) {
                    false
                } else {
                    if (!entry.started) {
                        entry.started = true
                        entry.cancelHook = onOrphanCancel
                        entry.job = scope.launch {
                            try {
                                val value = block()
                                entry.deferred.complete(value)
                            } catch (c: CancellationException) {
                                entry.deferred.completeExceptionally(c)
                            } catch (t: Throwable) {
                                entry.deferred.completeExceptionally(t)
                            } finally {
                                synchronized(entry.lock) {
                                    entry.retired = true
                                    entry.graceCancelJob?.cancel()
                                    entry.graceCancelJob = null
                                }
                                inFlight.remove(key, entry)
                            }
                        }
                    } else if (entry.cancelHook == null && onOrphanCancel != null) {
                        entry.cancelHook = onOrphanCancel
                    }
                    entry.graceCancelJob?.cancel()
                    entry.graceCancelJob = null
                    entry.activeWaiters.incrementAndGet()
                    true
                }
            }
            if (!joined) {
                inFlight.remove(key, entry)
                continue
            }

            try {
                return entry.deferred.await()
            } finally {
                var hookToRun: (() -> Unit)? = null
                var jobToCancel: Job? = null
                synchronized(entry.lock) {
                    val remaining = entry.activeWaiters.decrementAndGet()
                    if (remaining <= 0 && !entry.deferred.isCompleted && !entry.retired) {
                        if (orphanGraceMs <= 0L) {
                            entry.retired = true
                            inFlight.remove(key, entry)
                            jobToCancel = entry.job
                            hookToRun = entry.cancelHook
                        } else {
                            entry.graceCancelJob?.cancel()
                            entry.graceCancelJob = scope.launch {
                                delay(orphanGraceMs)
                                var expiredJob: Job? = null
                                var expiredHook: (() -> Unit)? = null
                                synchronized(entry.lock) {
                                    if (entry.activeWaiters.get() <= 0 && !entry.deferred.isCompleted && !entry.retired) {
                                        entry.retired = true
                                        inFlight.remove(key, entry)
                                        expiredJob = entry.job
                                        expiredHook = entry.cancelHook
                                    }
                                }
                                expiredJob?.cancel()
                                expiredHook?.invoke()
                            }
                        }
                    }
                }
                jobToCancel?.cancel()
                hookToRun?.invoke()
            }
        }
    }
}

class YtDlpEngine(
    private val context: Context,
    private val logger: AppLogger
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val initMutex = Mutex()
    private var initReadyDeferred = CompletableDeferred<Boolean>()
    private var attemptedSessionUpdate = false

    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private data class CachedInfo(val info: ResolvedMediaInfo, val cachedAtMs: Long)
    private val infoCache = ConcurrentHashMap<String, CachedInfo>()
    private val resolveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val resolveProcessCounter = AtomicLong(0L)
    private val singleFlight = SingleFlightResolver<ResolvedMediaInfo>(resolveScope, orphanGraceMs = 2_000L)

    suspend fun initAsync() = withContext(Dispatchers.IO) {
        initMutex.withLock {
            if (_state.value.isReady) return@withLock
            _state.update { it.copy(isInitializing = true, initError = null) }
            try {
                YoutubeDL.getInstance().init(context)
                var ffmpegOk = false
                runCatching {
                    FFmpeg.getInstance().init(context)
                    ffmpegOk = true
                }.onFailure {
                    logger.warn("YtDlpEngine", "FFmpeg init failed", it)
                }

                val savedVer = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull()
                val displayVer = runCatching { YoutubeDL.getInstance().versionName(context) }.getOrNull() ?: savedVer
                val needsAutoUpdate = savedVer.isNullOrBlank() ||
                    displayVer.isNullOrBlank() ||
                    displayVer.startsWith("2025.") ||
                    displayVer.startsWith("2024.") ||
                    displayVer.startsWith("2023.")

                if (needsAutoUpdate && !attemptedSessionUpdate) {
                    attemptedSessionUpdate = true
                    _state.update { it.copy(isUpdating = true, ytDlpVersion = displayVer) }
                    logger.info("YtDlpEngine", "Bundled yt-dlp version ($displayVer) is outdated; auto-updating...")
                    runCatching {
                        updateYoutubeDlWithFallback()
                    }.onFailure { err ->
                        logger.warn("YtDlpEngine", "Auto-update on startup failed (continuing with bundled version)", err)
                    }
                }

                val finalVer = runCatching {
                    YoutubeDL.getInstance().versionName(context) ?: YoutubeDL.getInstance().version(context)
                }.getOrNull() ?: "bundled"

                _state.value = EngineState(
                    isReady = true,
                    isInitializing = false,
                    isUpdating = false,
                    ytDlpVersion = finalVer,
                    ffmpegAvailable = ffmpegOk,
                    initError = null
                )
                logger.info("YtDlpEngine", "Initialized yt-dlp=$finalVer, ffmpeg=$ffmpegOk")
                if (!initReadyDeferred.isCompleted) {
                    initReadyDeferred.complete(true)
                }
            } catch (t: Throwable) {
                logger.error("YtDlpEngine", "Failed to initialize YoutubeDL", t)
                _state.value = EngineState(
                    isReady = false,
                    isInitializing = false,
                    isUpdating = false,
                    ytDlpVersion = null,
                    ffmpegAvailable = false,
                    initError = t.message ?: "Initialization failed"
                )
                if (!initReadyDeferred.isCompleted) {
                    initReadyDeferred.complete(false)
                }
            }
        }
    }

    private fun updateYoutubeDlWithFallback(): YoutubeDL.UpdateStatus {
        return try {
            YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel._STABLE)
                ?: YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE
        } catch (stableErr: Throwable) {
            logger.warn("YtDlpEngine", "Stable yt-dlp update failed, trying nightly channel", stableErr)
            YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel._NIGHTLY)
                ?: YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE
        }
    }

    private suspend fun ensureReady() {
        if (_state.value.isReady) return
        if (!initReadyDeferred.isCompleted) {
            val ok = initReadyDeferred.await()
            if (ok) return
        }
        initMutex.withLock {
            if (!_state.value.isReady) {
                initReadyDeferred = CompletableDeferred()
            }
        }
        initAsync()
        if (!_state.value.isReady) {
            throw IllegalStateException(_state.value.initError ?: "yt-dlp engine unavailable")
        }
    }

    suspend fun updateYtDlp(): YoutubeDL.UpdateStatus = withContext(Dispatchers.IO) {
        ensureReady()
        _state.update { it.copy(isUpdating = true) }
        try {
            attemptedSessionUpdate = true
            val status = updateYoutubeDlWithFallback()
            val newVer = runCatching {
                YoutubeDL.getInstance().versionName(context) ?: YoutubeDL.getInstance().version(context)
            }.getOrNull()
            _state.update { it.copy(isUpdating = false, ytDlpVersion = newVer ?: it.ytDlpVersion) }
            infoCache.clear()
            logger.info("YtDlpEngine", "yt-dlp update status=$status version=$newVer")
            status
        } catch (t: Throwable) {
            _state.update { it.copy(isUpdating = false) }
            logger.error("YtDlpEngine", "Failed to update yt-dlp", t)
            throw t
        }
    }

    private suspend fun executeCancellable(
        req: YoutubeDLRequest,
        processId: String,
        timeoutMs: Long
    ): YoutubeDLResponse {
        val timedOut = AtomicBoolean(false)
        val watchdog = resolveScope.launch {
            delay(timeoutMs)
            timedOut.set(true)
            logger.warn("YtDlpEngine", "yt-dlp resolve process=$processId timed out after ${timeoutMs}ms; cancelling")
            cancelProcess(processId)
        }
        return try {
            withContext(Dispatchers.IO) {
                suspendCancellableCoroutine { cont ->
                    cont.invokeOnCancellation {
                        resolveScope.launch { cancelProcess(processId) }
                    }
                    resolveScope.launch {
                        try {
                            val response = YoutubeDL.getInstance().execute(req, processId)
                            if (cont.isActive) {
                                cont.resume(response)
                            } else {
                                cancelProcess(processId)
                            }
                        } catch (t: Throwable) {
                            if (cont.isActive) {
                                val err = if (timedOut.get()) {
                                    IllegalStateException("yt-dlp resolve timed out after ${timeoutMs}ms", t)
                                } else {
                                    t
                                }
                                cont.resumeWithException(err)
                            }
                        }
                    }
                }
            }
        } finally {
            watchdog.cancel()
        }
    }

    private fun hasActiveIpv4Route(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching false
        val net = cm.activeNetwork ?: return@runCatching false
        val lp = cm.getLinkProperties(net) ?: return@runCatching false
        lp.linkAddresses.any { linkAddr ->
            val inet = linkAddr.address
            inet is Inet4Address && !inet.isLoopbackAddress && !inet.isLinkLocalAddress
        }
    }.getOrDefault(false)

    private fun isIpv4TransportFailure(err: Throwable?): Boolean {
        val msg = err?.message.orEmpty()
        return msg.contains("Network is unreachable", ignoreCase = true) ||
            msg.contains("No route to host", ignoreCase = true) ||
            msg.contains("Cannot assign requested address", ignoreCase = true) ||
            msg.contains("Errno 101", ignoreCase = true) ||
            msg.contains("Errno 99", ignoreCase = true)
    }

    suspend fun resolveMediaInfo(
        url: String,
        cookieFile: File?,
        forceRefresh: Boolean = false,
        useFallbackClients: Boolean = false
    ): ResolvedMediaInfo = withContext(Dispatchers.IO) {
        ensureReady()
        val videoId = UrlParser.extractVideoId(url)
        val cacheKey = "${videoId ?: url}|auth=${cookieFile != null}|fb=$useFallbackClients"
        if (!forceRefresh) {
            val cached = infoCache[cacheKey]
            if (cached != null && (System.currentTimeMillis() - cached.cachedAtMs) < CACHE_TTL_MS) {
                return@withContext cached.info
            }
        }

        val targetUrl = if (videoId != null && !url.contains("music.youtube.com", ignoreCase = true)) {
            "https://www.youtube.com/watch?v=$videoId"
        } else {
            url
        }

        val hasCookies = cookieFile != null && cookieFile.exists()
        val initialForceIpv4 = hasActiveIpv4Route()
        val activeProcessId = AtomicReference<String?>(null)
        val startedMs = System.currentTimeMillis()
        singleFlight.execute(
            key = cacheKey,
            forceFresh = forceRefresh,
            onOrphanCancel = {
                activeProcessId.getAndSet(null)?.let { cancelProcess(it) }
            }
        ) {
            if (!forceRefresh) {
                val freshCached = infoCache[cacheKey]
                if (freshCached != null && (System.currentTimeMillis() - freshCached.cachedAtMs) < CACHE_TTL_MS) {
                    return@execute freshCached.info
                }
            }

            suspend fun runResolve(
                withCookies: Boolean,
                fallbackClients: Boolean,
                useRemoteEjs: Boolean,
                forceIpv4: Boolean = initialForceIpv4
            ): ResolvedMediaInfo {
                val req = YoutubeDLRequest(targetUrl).apply {
                    addOption("--dump-single-json")
                    addOption("--no-playlist")
                    addOption("--skip-download")
                    addOption("--no-warnings")
                    addOption("--encoding", "utf-8")
                    addOption("--retries", 2)
                    addOption("--socket-timeout", 12)
                    if (forceIpv4) {
                        addOption("--force-ipv4")
                    }
                    if (useRemoteEjs) {
                        addOption("--remote-components", "ejs:github")
                    }
                    if (fallbackClients) {
                        addOption(
                            "--extractor-args",
                            if (withCookies) AUTH_FALLBACK_EXTRACTOR_ARGS else FALLBACK_EXTRACTOR_ARGS
                        )
                    }
                    if (withCookies && cookieFile != null && cookieFile.exists()) {
                        addOption("--cookies", cookieFile.absolutePath)
                    }
                }
                val pid = "resolve_${resolveProcessCounter.incrementAndGet()}"
                activeProcessId.set(pid)
                val attemptTimeoutMs = if (useRemoteEjs) RESOLVE_EJS_TIMEOUT_MS else RESOLVE_FAST_TIMEOUT_MS
                return try {
                    val resp = executeCancellable(req, pid, attemptTimeoutMs)
                    val rawOut = resp.out.trim()
                    val jsonLine = rawOut.lineSequence().lastOrNull { it.trim().startsWith("{") } ?: rawOut
                    val root = json.parseToJsonElement(jsonLine).jsonObject
                    parseResolvedMediaInfo(root, targetUrl)
                } finally {
                    activeProcessId.compareAndSet(pid, null)
                }
            }

            suspend fun tryResolve(
                withCookies: Boolean,
                fallbackClients: Boolean,
                useRemoteEjs: Boolean,
                forceIpv4: Boolean = initialForceIpv4
            ): Result<ResolvedMediaInfo> = try {
                Result.success(runResolve(withCookies, fallbackClients, useRemoteEjs, forceIpv4))
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Result.failure(t)
            }

            val firstAttempt = tryResolve(
                withCookies = hasCookies,
                fallbackClients = useFallbackClients,
                useRemoteEjs = false,
                forceIpv4 = initialForceIpv4
            )
            val firstInfo = firstAttempt.getOrNull()
            val resolvedInfo = if (firstInfo != null && (firstInfo.hasVideoStreams || firstInfo.hasAudioStreams)) {
                firstInfo
            } else {
                val firstErr = firstAttempt.exceptionOrNull()
                val retryForceIpv4 = initialForceIpv4 && !isIpv4TransportFailure(firstErr)
                if (firstInfo == null) {
                    logger.warn(
                        "YtDlpEngine",
                        "Resolve attempt 1 failed (auth=$hasCookies, fb=$useFallbackClients); retrying fallback",
                        firstErr
                    )
                } else {
                    logger.warn("YtDlpEngine", "Resolve attempt 1 yielded no usable streams; retrying fallback")
                }

                when {
                    hasCookies -> {
                        val errMsg = firstErr?.message.orEmpty()
                        val botOrChallenge = firstInfo != null ||
                            errMsg.contains("bot", ignoreCase = true) ||
                            errMsg.contains("robot", ignoreCase = true) ||
                            errMsg.contains("Sign in", ignoreCase = true) ||
                            errMsg.contains("LOGIN_REQUIRED", ignoreCase = true) ||
                            errMsg.contains("Challenge", ignoreCase = true) ||
                            errMsg.contains("Requested format", ignoreCase = true)
                        if (botOrChallenge) {
                            val authEjsAttempt = tryResolve(
                                withCookies = true,
                                fallbackClients = true,
                                useRemoteEjs = true,
                                forceIpv4 = retryForceIpv4
                            )
                            val authEjsInfo = authEjsAttempt.getOrNull()
                            if (authEjsInfo != null && (authEjsInfo.hasVideoStreams || authEjsInfo.hasAudioStreams)) {
                                authEjsInfo
                            } else {
                                logger.warn(
                                    "YtDlpEngine",
                                    "Authenticated EJS resolve failed; retrying without cookies",
                                    authEjsAttempt.exceptionOrNull()
                                )
                                runResolve(
                                    withCookies = false,
                                    fallbackClients = true,
                                    useRemoteEjs = false,
                                    forceIpv4 = retryForceIpv4
                                )
                            }
                        } else {
                            val noCookieAttempt = tryResolve(
                                withCookies = false,
                                fallbackClients = true,
                                useRemoteEjs = false,
                                forceIpv4 = retryForceIpv4
                            )
                            val noCookieInfo = noCookieAttempt.getOrNull()
                            if (noCookieInfo != null && (noCookieInfo.hasVideoStreams || noCookieInfo.hasAudioStreams)) {
                                noCookieInfo
                            } else {
                                logger.warn(
                                    "YtDlpEngine",
                                    "Unauthenticated fallback failed; retrying with cookies + remote EJS",
                                    noCookieAttempt.exceptionOrNull()
                                )
                                runResolve(
                                    withCookies = true,
                                    fallbackClients = true,
                                    useRemoteEjs = true,
                                    forceIpv4 = retryForceIpv4
                                )
                            }
                        }
                    }
                    !useFallbackClients -> {
                        val fbAttempt = tryResolve(
                            withCookies = false,
                            fallbackClients = true,
                            useRemoteEjs = false,
                            forceIpv4 = retryForceIpv4
                        )
                        val fbInfo = fbAttempt.getOrNull()
                        if (fbInfo != null && (fbInfo.hasVideoStreams || fbInfo.hasAudioStreams)) {
                            fbInfo
                        } else {
                            logger.warn(
                                "YtDlpEngine",
                                "Fallback player clients failed; retrying with remote EJS",
                                fbAttempt.exceptionOrNull()
                            )
                            runResolve(
                                withCookies = false,
                                fallbackClients = true,
                                useRemoteEjs = true,
                                forceIpv4 = retryForceIpv4
                            )
                        }
                    }
                    else -> {
                        runResolve(
                            withCookies = false,
                            fallbackClients = true,
                            useRemoteEjs = true,
                            forceIpv4 = retryForceIpv4
                        )
                    }
                }
            }

            infoCache[cacheKey] = CachedInfo(resolvedInfo, System.currentTimeMillis())
            val elapsed = System.currentTimeMillis() - startedMs
            logger.info("YtDlpEngine", "Resolved ${videoId ?: targetUrl} in ${elapsed}ms (auth=$hasCookies, fb=$useFallbackClients)")
            resolvedInfo
        }
    }

    suspend fun extractPlaylistFlat(
        url: String,
        cookieFile: File?
    ): PlaylistDetails = withContext(Dispatchers.IO) {
        ensureReady()
        val req = YoutubeDLRequest(url).apply {
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--encoding", "utf-8")
            addOption("--socket-timeout", 25)
            addOption("--remote-components", "ejs:github")
            if (cookieFile != null && cookieFile.exists()) {
                addOption("--cookies", cookieFile.absolutePath)
            }
        }
        val resp = YoutubeDL.getInstance().execute(req)
        val rawOut = resp.out.trim()
        val jsonLine = rawOut.lineSequence().lastOrNull { it.trim().startsWith("{") } ?: rawOut
        val root = json.parseToJsonElement(jsonLine).jsonObject

        val plId = root["id"]?.strOrNull().orEmpty()
        val plTitle = root["title"]?.strOrNull()?.takeIf { it.isNotBlank() } ?: "Playlist"
        val plAuthor = root["uploader"]?.strOrNull() ?: root["channel"]?.strOrNull().orEmpty()
        val isMusic = url.contains("music.youtube.com", ignoreCase = true)
        val mode = if (isMusic) ContentMode.YOUTUBE_MUSIC else ContentMode.YOUTUBE

        val entries = root["entries"]?.arrOrNull().orEmpty()
        val items = entries.mapNotNull { el ->
            val obj = el.objOrNull() ?: return@mapNotNull null
            val vid = obj["id"]?.strOrNull()?.trim().orEmpty()
            if (vid.isEmpty()) return@mapNotNull null
            val title = obj["title"]?.strOrNull()?.takeIf { it.isNotBlank() && it != "[Private video]" && it != "[Deleted video]" }
                ?: return@mapNotNull null
            val uploader = obj["uploader"]?.strOrNull() ?: obj["channel"]?.strOrNull() ?: plAuthor
            val dur = obj["duration"]?.jsonPrimitive?.doubleOrNull?.toLong()
            val thumb = extractThumb(obj, vid)
            MediaItem(
                id = vid,
                title = title,
                author = uploader,
                durationSeconds = dur,
                durationText = UrlParser.formatDuration(dur),
                thumbnailUrl = thumb,
                contentMode = mode
            )
        }
        PlaylistDetails(
            id = plId,
            title = plTitle,
            author = plAuthor,
            thumbnailUrl = items.firstOrNull()?.thumbnailUrl.orEmpty(),
            isMix = UrlParser.isMixPlaylistId(plId),
            items = items
        )
    }

    suspend fun downloadMedia(
        processId: String,
        url: String,
        isVideo: Boolean,
        config: DownloadRequestConfig,
        cookieFile: File?,
        stagingDir: File,
        onProgress: (percent: Float, speedText: String, etaText: String, message: String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        ensureReady()
        if (!stagingDir.exists()) stagingDir.mkdirs()

        val fragments = config.concurrentFragments.coerceIn(1, 16)
        val outputTemplate = File(stagingDir, "%(title).110B [%(id)s].%(ext)s").absolutePath
        fun buildDownloadRequest(withCookies: Boolean, fallbackClients: Boolean): YoutubeDLRequest {
            return YoutubeDLRequest(url).apply {
                addOption("--no-playlist")
                addOption("--newline")
                addOption("--no-warnings")
                addOption("--encoding", "utf-8")
                addOption("--retries", 15)
                addOption("--fragment-retries", 15)
                addOption("--socket-timeout", 30)
                addOption("--concurrent-fragments", fragments)
                addOption("--remote-components", "ejs:github")
                addOption("-o", outputTemplate)

                if (fallbackClients) {
                    addOption("--extractor-args", FALLBACK_EXTRACTOR_ARGS)
                }

                if (withCookies && cookieFile != null && cookieFile.exists()) {
                    addOption("--cookies", cookieFile.absolutePath)
                }

                if (isVideo) {
                    val formatSel = buildVideoFormatSelector(
                        height = config.videoHeight,
                        containerExt = config.videoContainer.ext,
                        audioLanguage = config.audioLanguage
                    )
                    addOption("-f", formatSel)
                    addOption("--merge-output-format", config.videoContainer.ext)
                    if (config.embedMetadata) {
                        addOption("--embed-metadata")
                    }
                    if (config.embedThumbnail && config.videoContainer.ext != "webm") {
                        addOption("--embed-thumbnail")
                    }
                    if (config.embedSubs) {
                        addOption("--write-subs")
                        addOption("--sub-langs", "fr,en")
                        addOption("--embed-subs")
                    }
                } else {
                    val formatSel = buildAudioFormatSelector(config.audioLanguage)
                    addOption("-f", formatSel)
                    addOption("-x")
                    addOption("--audio-format", config.audioFormat.ext)
                    if (config.audioFormat.supportsBitrate) {
                        addOption("--audio-quality", "${config.audioBitrate}K")
                    }
                    if (config.embedMetadata) {
                        addOption("--embed-metadata")
                    }
                    if (config.embedThumbnail && config.audioFormat in THUMBNAIL_SUPPORTED_AUDIO) {
                        addOption("--embed-thumbnail")
                    }
                }

                if (config.sponsorBlockEnabled && config.sponsorBlockCategories.isNotEmpty()) {
                    val cats = config.sponsorBlockCategories.joinToString(",") { it.wireKey }
                    addOption("--sponsorblock-remove", cats)
                    if (config.sponsorBlockAccurateCut) {
                        addOption("--force-keyframes-at-cuts")
                    }
                }
            }
        }

        val hasCookies = cookieFile != null && cookieFile.exists()
        try {
            YoutubeDL.getInstance().execute(buildDownloadRequest(withCookies = hasCookies, fallbackClients = false), processId) { progress, etaSec, line ->
                val cleanLine = line.trim()
                val pct = if (progress >= 0f) progress.coerceIn(0f, 100f) else -1f
                val speed = SPEED_REGEX.find(cleanLine)?.groupValues?.getOrNull(1).orEmpty()
                val etaStr = if (etaSec >= 0L) UrlParser.formatDuration(etaSec) else ""
                onProgress(pct, speed, etaStr, cleanLine)
            }
        } catch (firstErr: Throwable) {
            val msg = firstErr.message.orEmpty()
            val retryable = msg.contains("403", ignoreCase = true) ||
                msg.contains("Forbidden", ignoreCase = true) ||
                msg.contains("Requested format is not available", ignoreCase = true)
            if (!retryable) throw firstErr

            logger.warn("YtDlpEngine", "Download attempt hit $msg; retrying with fallback clients", firstErr)
            stagingDir.listFiles()?.forEach { runCatching { it.delete() } }
            if (!attemptedSessionUpdate) {
                attemptedSessionUpdate = true
                runCatching { updateYoutubeDlWithFallback() }
            }
            YoutubeDL.getInstance().execute(buildDownloadRequest(withCookies = false, fallbackClients = true), processId) { progress, etaSec, line ->
                val cleanLine = line.trim()
                val pct = if (progress >= 0f) progress.coerceIn(0f, 100f) else -1f
                val speed = SPEED_REGEX.find(cleanLine)?.groupValues?.getOrNull(1).orEmpty()
                val etaStr = if (etaSec >= 0L) UrlParser.formatDuration(etaSec) else ""
                onProgress(pct, speed, etaStr, cleanLine)
            }
        }

        val expectedExt = if (isVideo) config.videoContainer.ext else config.audioFormat.ext
        val candidates = stagingDir.listFiles()
            ?.filter { file ->
                file.isFile && file.length() > 0L && file.extension.lowercase() !in RESIDUAL_EXTENSIONS
            }
            .orEmpty()

        candidates.firstOrNull { it.extension.equals(expectedExt, ignoreCase = true) }
            ?: candidates.maxByOrNull { it.length() }
            ?: throw IllegalStateException("Download completed but no media file was produced.")
    }

    fun cancelProcess(processId: String) {
        runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }.onFailure {
            logger.warn("YtDlpEngine", "Failed to cancel process $processId", it)
        }
    }

    private fun parseResolvedMediaInfo(root: JsonObject, fallbackUrl: String): ResolvedMediaInfo {
        val id = root["id"]?.strOrNull().orEmpty()
        val title = root["title"]?.strOrNull().orEmpty().ifBlank { id }
        val author = root["artist"]?.strOrNull()
            ?: root["uploader"]?.strOrNull()
            ?: root["channel"]?.strOrNull()
            ?: ""
        val album = root["album"]?.strOrNull()?.takeIf { it.isNotBlank() }
        val durationSec = root["duration"]?.jsonPrimitive?.doubleOrNull?.toLong()
        val durationText = root["duration_string"]?.strOrNull() ?: UrlParser.formatDuration(durationSec)
        val views = root["view_count"]?.jsonPrimitive?.longOrNull
        val viewsText = views?.let { formatNumber(it) }.orEmpty()
        val uploadDate = root["upload_date"]?.strOrNull().orEmpty()
        val likeCount = root["like_count"]?.jsonPrimitive?.longOrNull
        val likeText = likeCount?.let { formatNumber(it) }.orEmpty()
        val thumbnail = extractThumb(root, id)
        val description = root["description"]?.strOrNull().orEmpty()
        val webpageUrl = root["webpage_url"]?.strOrNull() ?: fallbackUrl
        val isMusic = webpageUrl.contains("music.youtube.com", ignoreCase = true) || album != null

        val topHeaders = extractHeaders(root["http_headers"])
        val videoOptions = mutableListOf<VideoStreamOption>()
        val progressiveOptions = mutableListOf<VideoStreamOption>()
        val audioOptions = mutableListOf<AudioStreamOption>()

        val formats = root["formats"]?.arrOrNull().orEmpty()
        for (el in formats) {
            val f = el.objOrNull() ?: continue
            val fmtUrl = f["url"]?.strOrNull()?.trim().orEmpty()
            val ext = f["ext"]?.strOrNull()?.lowercase().orEmpty()
            val protocol = f["protocol"]?.strOrNull()?.lowercase().orEmpty()
            if (fmtUrl.isEmpty() || ext == "mhtml") continue
            if (protocol !in SUPPORTED_PROTOCOLS) continue
            if (fmtUrl.contains("sabr", ignoreCase = true) || fmtUrl.contains("mhtml", ignoreCase = true)) continue

            val fmtId = f["format_id"]?.strOrNull().orEmpty()
            val vcodec = f["vcodec"]?.strOrNull() ?: "none"
            val acodec = f["acodec"]?.strOrNull() ?: "none"
            val filesize = f["filesize"]?.jsonPrimitive?.longOrNull
                ?: f["filesize_approx"]?.jsonPrimitive?.longOrNull
            val headers = extractHeaders(f["http_headers"]).ifEmpty { topHeaders }

            val hasVideo = vcodec != "none"
            val hasAudio = acodec != "none"
            val normalizedProtocol = protocol.ifBlank { "https" }

            if (hasVideo) {
                val height = f["height"]?.jsonPrimitive?.intOrNull ?: 0
                val fps = f["fps"]?.jsonPrimitive?.doubleOrNull?.toInt()
                if (height > 0) {
                    val fpsTag = if ((fps ?: 0) >= 48) " ${fps}fps" else ""
                    val option = VideoStreamOption(
                        id = fmtId,
                        height = height,
                        fps = fps,
                        codec = vcodec,
                        ext = ext,
                        protocol = normalizedProtocol,
                        filesizeBytes = filesize,
                        label = "${height}p$fpsTag ($ext)",
                        url = fmtUrl,
                        headers = headers,
                        hasAudio = hasAudio
                    )
                    if (hasAudio) {
                        progressiveOptions.add(option)
                    } else {
                        videoOptions.add(option)
                    }
                }
            } else if (hasAudio) {
                val abr = f["abr"]?.jsonPrimitive?.doubleOrNull?.toInt()
                    ?: f["tbr"]?.jsonPrimitive?.doubleOrNull?.toInt()
                val lang = f["language"]?.strOrNull()?.takeIf { it.isNotBlank() && it != "und" }
                val langPref = f["language_preference"]?.jsonPrimitive?.intOrNull ?: 0
                val note = f["format_note"]?.strOrNull().orEmpty()
                val langLabel = lang?.let { code ->
                    if (note.isNotBlank() && !note.equals("medium", true) && !note.equals("low", true)) {
                        "$code ($note)"
                    } else {
                        code
                    }
                }
                audioOptions.add(
                    AudioStreamOption(
                        id = fmtId,
                        abrKbps = abr,
                        codec = acodec,
                        ext = ext,
                        protocol = normalizedProtocol,
                        filesizeBytes = filesize,
                        label = buildString {
                            append(abr?.let { "${it} kbps" } ?: "Audio")
                            append(" ($ext)")
                            if (langLabel != null) append(" • $langLabel")
                        },
                        url = fmtUrl,
                        headers = headers,
                        language = lang,
                        languageLabel = langLabel,
                        isDefaultAudio = langPref >= 0
                    )
                )
            }
        }

        val audioTracks = audioOptions
            .filter { !it.language.isNullOrBlank() }
            .groupBy { it.language!! }
            .map { (lang, list) ->
                val sample = list.first()
                AudioTrackOption(
                    language = lang,
                    label = sample.languageLabel ?: lang,
                    isDefault = list.any { it.isDefaultAudio },
                    isOriginal = sample.languageLabel?.contains("original", ignoreCase = true) == true
                )
            }
            .sortedWith(compareByDescending<AudioTrackOption> { it.isDefault }.thenBy { it.label })

        val videoComparator = compareByDescending<VideoStreamOption> { it.isDirectHttp }
            .thenByDescending { it.height }
            .thenByDescending { videoCodecRank(it.codec) }
            .thenByDescending { it.fps ?: 0 }

        val audioComparator = compareByDescending<AudioStreamOption> { it.isDirectHttp }
            .thenByDescending { it.isDefaultAudio }
            .thenByDescending { it.abrKbps ?: 0 }
            .thenByDescending { it.ext == "m4a" }

        return ResolvedMediaInfo(
            id = id,
            title = title,
            author = author,
            album = album,
            durationSeconds = durationSec,
            durationText = durationText,
            viewsText = viewsText,
            uploadDate = uploadDate,
            likeCountText = likeText,
            thumbnailUrl = thumbnail,
            description = description,
            webpageUrl = webpageUrl,
            isMusic = isMusic,
            videoOptions = videoOptions.sortedWith(videoComparator),
            audioOptions = audioOptions.sortedWith(audioComparator),
            progressiveVideoOptions = progressiveOptions.sortedWith(videoComparator),
            audioTracks = audioTracks
        )
    }

    private fun videoCodecRank(codec: String): Int {
        val lower = codec.lowercase()
        return when {
            lower.startsWith("avc1") || lower.contains("h264") -> 4
            lower.startsWith("vp9") || lower.startsWith("vp09") -> 3
            lower.startsWith("av01") -> 2
            else -> 1
        }
    }

    private fun extractThumb(obj: JsonObject, videoId: String): String {
        val thumbs = obj["thumbnails"]?.arrOrNull()
        val best = thumbs?.maxByOrNull { el ->
            val t = el.objOrNull()
            val w = t?.get("width")?.jsonPrimitive?.intOrNull ?: 0
            val h = t?.get("height")?.jsonPrimitive?.intOrNull ?: 0
            w * h
        }?.objOrNull()?.get("url")?.strOrNull()
        if (!best.isNullOrBlank()) return best
        val single = obj["thumbnail"]?.strOrNull()
        if (!single.isNullOrBlank()) return single
        return if (videoId.isNotBlank()) "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" else ""
    }

    private fun extractHeaders(el: JsonElement?): Map<String, String> {
        val obj = el?.objOrNull() ?: return emptyMap()
        val out = linkedMapOf<String, String>()
        for ((k, v) in obj) {
            val s = v.strOrNull()
            if (!s.isNullOrBlank()) out[k] = s
        }
        return out
    }

    private fun formatNumber(value: Long): String {
        val s = value.toString()
        val sb = StringBuilder()
        s.forEachIndexed { idx, c ->
            if (idx > 0 && (s.length - idx) % 3 == 0) sb.append(' ')
            sb.append(c)
        }
        return sb.toString()
    }

    private fun JsonElement.objOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement.arrOrNull(): JsonArray? = this as? JsonArray
    private fun JsonElement.strOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull

    companion object {
        private const val CACHE_TTL_MS = 30 * 60 * 1000L
        private const val RESOLVE_FAST_TIMEOUT_MS = 20_000L
        private const val RESOLVE_EJS_TIMEOUT_MS = 55_000L
        private const val FALLBACK_EXTRACTOR_ARGS = "youtube:player_client=android_vr,tv,web_safari,mweb"
        private const val AUTH_FALLBACK_EXTRACTOR_ARGS = "youtube:player_client=tv,web_safari,mweb"
        private val SUPPORTED_PROTOCOLS = setOf("https", "http", "m3u8", "m3u8_native", "")
        private val SPEED_REGEX = Regex("""(\d+(?:\.\d+)?\s*[KMG]i?B/s)""", RegexOption.IGNORE_CASE)
        private val RESIDUAL_EXTENSIONS = setOf(
            "part", "ytdl", "temp", "webp", "jpg", "jpeg", "png", "vtt", "srt", "ass", "mhtml"
        )
        private val THUMBNAIL_SUPPORTED_AUDIO = setOf(
            AudioFormat.MP3,
            AudioFormat.M4A,
            AudioFormat.FLAC,
            AudioFormat.OPUS
        )

        fun buildVideoFormatSelector(
            height: Int,
            containerExt: String,
            audioLanguage: String?
        ): String {
            val h = height.coerceIn(144, 4320)
            val lang = audioLanguage?.trim()
                ?.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
                ?.takeIf { it.isNotEmpty() }

            return if (lang != null) {
                if (containerExt == "mp4") {
                    "bestvideo[height<=$h][ext!=mhtml]+bestaudio[language=$lang][ext=m4a][ext!=mhtml]/" +
                        "bestvideo[height<=$h][ext!=mhtml]+bestaudio[language=$lang][ext!=mhtml]/" +
                        "bestvideo[height<=$h][ext!=mhtml]+bestaudio[language^=$lang][ext!=mhtml]/" +
                        "bestvideo[height<=$h][ext!=mhtml]+bestaudio[ext=m4a][ext!=mhtml]/" +
                        "bestvideo[height<=$h][ext!=mhtml]+bestaudio[ext!=mhtml]/" +
                        "best[height<=$h][ext!=mhtml]/best[ext!=mhtml]"
                } else {
                    "bestvideo[height<=$h][ext!=mhtml]+bestaudio[language=$lang][ext!=mhtml]/" +
                        "bestvideo[height<=$h][ext!=mhtml]+bestaudio[language^=$lang][ext!=mhtml]/" +
                        "bestvideo[height<=$h][ext!=mhtml]+bestaudio[ext!=mhtml]/" +
                        "best[height<=$h][ext!=mhtml]/best[ext!=mhtml]"
                }
            } else {
                if (containerExt == "mp4") {
                    "bestvideo[height<=$h][ext!=mhtml]+bestaudio[ext=m4a][ext!=mhtml]/" +
                        "bestvideo[height<=$h][ext!=mhtml]+bestaudio[ext!=mhtml]/" +
                        "best[height<=$h][ext!=mhtml]/best[ext!=mhtml]"
                } else {
                    "bestvideo[height<=$h][ext!=mhtml]+bestaudio[ext!=mhtml]/" +
                        "best[height<=$h][ext!=mhtml]/best[ext!=mhtml]"
                }
            }
        }

        fun buildAudioFormatSelector(audioLanguage: String?): String {
            val lang = audioLanguage?.trim()
                ?.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
                ?.takeIf { it.isNotEmpty() }
            return if (lang != null) {
                "bestaudio[language=$lang][ext!=mhtml]/" +
                    "bestaudio[language^=$lang][ext!=mhtml]/" +
                    "bestaudio[ext!=mhtml]/best[acodec!=none][ext!=mhtml]/best[ext!=mhtml]"
            } else {
                "bestaudio[ext!=mhtml]/best[acodec!=none][ext!=mhtml]/best[ext!=mhtml]"
            }
        }
    }
}
