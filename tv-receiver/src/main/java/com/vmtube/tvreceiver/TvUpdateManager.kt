package com.vmtube.tvreceiver

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class TvUpdateStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    ERROR
}

data class TvUpdateUiState(
    val status: TvUpdateStatus = TvUpdateStatus.IDLE,
    val availableUpdate: TvUpdateInfo? = null,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedApkPath: String? = null,
    val needsInstallPermission: Boolean = false,
    val errorMessage: String? = null,
    val lastCheckedAtMs: Long = 0L
)

/**
 * Crash-safe in-app updater for the Android TV Cast micro-app.
 * Streams APK downloads into private cache, verifies optional SHA-256 digests,
 * and launches the Android TV package installer via [FileProvider] without
 * terminating or destabilizing the receiver process.
 */
class TvUpdateManager(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val shouldAutoLaunchInstaller: () -> Boolean = { true }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(TvUpdateUiState())
    val state: StateFlow<TvUpdateUiState> = _state.asStateFlow()

    private var activeJob: Job? = null

    @Volatile
    private var activeCall: Call? = null

    @Volatile
    private var pendingInstallAfterPermission: Boolean = false

    fun checkForUpdates(manual: Boolean) {
        val currentStatus = _state.value.status
        if (currentStatus == TvUpdateStatus.DOWNLOADING || currentStatus == TvUpdateStatus.VERIFYING) {
            return
        }

        activeCall?.cancel()
        activeJob?.cancel()
        activeJob = scope.launch {
            if (manual) {
                _state.update {
                    it.copy(
                        status = TvUpdateStatus.CHECKING,
                        errorMessage = null
                    )
                }
            }

            try {
                val supportedAbis = Build.SUPPORTED_ABIS.toList()
                val parsed = fetchLatestTvUpdate(supportedAbis)
                val now = System.currentTimeMillis()
                if (parsed == null || !TvUpdateParser.isNewerVersion(BuildConfig.VERSION_NAME, parsed.versionName)) {
                    Log.i(TAG, "TV receiver up to date (installed=${BuildConfig.VERSION_NAME}, remote=${parsed?.tagName})")
                    _state.update {
                        it.copy(
                            status = TvUpdateStatus.UP_TO_DATE,
                            availableUpdate = null,
                            downloadedApkPath = null,
                            downloadProgress = 0f,
                            downloadedBytes = 0L,
                            totalBytes = 0L,
                            needsInstallPermission = false,
                            errorMessage = null,
                            lastCheckedAtMs = now
                        )
                    }
                    return@launch
                }

                Log.i(TAG, "TV update available: ${parsed.tagName} (${parsed.versionName})")
                _state.update { prev ->
                    val sameVersionReady = prev.status == TvUpdateStatus.READY_TO_INSTALL &&
                        prev.availableUpdate?.versionName == parsed.versionName &&
                        !prev.downloadedApkPath.isNullOrBlank() &&
                        File(prev.downloadedApkPath).let { it.exists() && it.length() > 0L }
                    prev.copy(
                        status = if (sameVersionReady) TvUpdateStatus.READY_TO_INSTALL else TvUpdateStatus.UPDATE_AVAILABLE,
                        availableUpdate = parsed,
                        downloadedApkPath = if (sameVersionReady) prev.downloadedApkPath else null,
                        downloadProgress = if (sameVersionReady) 1f else 0f,
                        downloadedBytes = if (sameVersionReady) prev.downloadedBytes else 0L,
                        totalBytes = parsed.apkSizeBytes ?: 0L,
                        errorMessage = null,
                        lastCheckedAtMs = now
                    )
                }
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                Log.w(TAG, "Update check failed: ${t.message}", t)
                if (manual) {
                    _state.update {
                        it.copy(
                            status = TvUpdateStatus.ERROR,
                            errorMessage = t.message?.takeIf { m -> m.isNotBlank() }
                                ?: "Impossible de vérifier les mises à jour"
                        )
                    }
                }
            }
        }
    }

    fun downloadAndInstall() {
        val current = _state.value
        val update = current.availableUpdate ?: return
        if (current.status == TvUpdateStatus.DOWNLOADING || current.status == TvUpdateStatus.VERIFYING) {
            return
        }

        val existingPath = current.downloadedApkPath
        if (current.status == TvUpdateStatus.READY_TO_INSTALL &&
            !existingPath.isNullOrBlank() &&
            File(existingPath).let { it.exists() && it.length() > 0L }
        ) {
            scope.launch {
                withContext(Dispatchers.Main) {
                    launchApkInstaller(File(existingPath))
                }
            }
            return
        }

        activeCall?.cancel()
        activeJob?.cancel()
        activeJob = scope.launch {
            var partFile: File? = null
            try {
                val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                updatesDir.listFiles()?.forEach { old -> runCatching { old.delete() } }

                val safeVer = update.versionName.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
                val targetFile = File(updatesDir, "VMTube-TV-$safeVer.apk")
                val tmpFile = File(updatesDir, "VMTube-TV-$safeVer.apk.part")
                partFile = tmpFile

                _state.update {
                    it.copy(
                        status = TvUpdateStatus.DOWNLOADING,
                        downloadProgress = 0f,
                        downloadedBytes = 0L,
                        totalBytes = update.apkSizeBytes ?: 0L,
                        downloadedApkPath = null,
                        needsInstallPermission = false,
                        errorMessage = null
                    )
                }

                val downloadClient = httpClient.newBuilder()
                    .readTimeout(120, TimeUnit.SECONDS)
                    .writeTimeout(60, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder()
                    .url(update.apkDownloadUrl)
                    .header("User-Agent", "VMTube-TV/${BuildConfig.VERSION_NAME} (Android TV)")
                    .build()

                val call = downloadClient.newCall(req)
                activeCall = call
                try {
                    call.execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IllegalStateException("Erreur téléchargement (HTTP ${resp.code})")
                        }
                        val body = resp.body ?: throw IllegalStateException("Fichier APK vide")
                        val total = body.contentLength().takeIf { it > 0L } ?: (update.apkSizeBytes ?: 0L)
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastEmitMs = 0L

                        body.byteStream().use { input ->
                            FileOutputStream(tmpFile).use { output ->
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    downloaded += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastEmitMs >= 120L) {
                                        lastEmitMs = now
                                        val prog = if (total > 0L) {
                                            (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                        } else {
                                            0f
                                        }
                                        _state.update {
                                            it.copy(
                                                downloadProgress = prog,
                                                downloadedBytes = downloaded,
                                                totalBytes = total
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (downloaded <= 0L) {
                            throw IllegalStateException("Téléchargement incomplet")
                        }
                        _state.update {
                            it.copy(
                                downloadProgress = 1f,
                                downloadedBytes = downloaded,
                                totalBytes = if (total > 0L) total else downloaded
                            )
                        }
                    }
                } finally {
                    if (activeCall === call) activeCall = null
                }

                val expectedSha = update.sha256?.trim()?.lowercase()
                if (!expectedSha.isNullOrBlank()) {
                    _state.update { it.copy(status = TvUpdateStatus.VERIFYING) }
                    val actualSha = computeSha256(tmpFile)
                    if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                        throw SecurityException("Vérification SHA-256 échouée")
                    }
                }

                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                partFile = null

                _state.update {
                    it.copy(
                        status = TvUpdateStatus.READY_TO_INSTALL,
                        downloadProgress = 1f,
                        downloadedApkPath = targetFile.absolutePath,
                        errorMessage = null
                    )
                }

                if (shouldAutoLaunchInstaller()) {
                    withContext(Dispatchers.Main) {
                        launchApkInstaller(targetFile)
                    }
                }
            } catch (_: CancellationException) {
                partFile?.let { runCatching { it.delete() } }
            } catch (t: Throwable) {
                partFile?.let { runCatching { it.delete() } }
                Log.e(TAG, "APK download/verify failed: ${t.message}", t)
                _state.update {
                    it.copy(
                        status = TvUpdateStatus.ERROR,
                        errorMessage = t.message?.takeIf { m -> m.isNotBlank() }
                            ?: "Échec du téléchargement de la mise à jour"
                    )
                }
            }
        }
    }

    fun launchApkInstaller(apkFile: File): Boolean {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            _state.update {
                it.copy(
                    status = TvUpdateStatus.ERROR,
                    downloadedApkPath = null,
                    errorMessage = "APK introuvable, relancez le téléchargement"
                )
            }
            return false
        }

        val canInstall = runCatching {
            context.packageManager.canRequestPackageInstalls()
        }.getOrDefault(false)

        if (!canInstall) {
            pendingInstallAfterPermission = true
            _state.update { it.copy(needsInstallPermission = true, errorMessage = null) }

            val unknownSourcesIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            val openedUnknownSources = runCatching {
                context.startActivity(unknownSourcesIntent)
                true
            }.getOrDefault(false)

            if (!openedUnknownSources) {
                val appDetailsIntent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val openedDetails = runCatching {
                    context.startActivity(appDetailsIntent)
                    true
                }.getOrDefault(false)
                if (!openedDetails) {
                    _state.update {
                        it.copy(
                            errorMessage = "Autorisez « Sources inconnues » pour VMTube Cast dans les paramètres Android TV"
                        )
                    }
                }
            }
            return false
        }

        pendingInstallAfterPermission = false
        _state.update { it.copy(needsInstallPermission = false) }

        val apkUri = runCatching {
            FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                apkFile
            )
        }.onFailure { err ->
            Log.e(TAG, "FileProvider URI failed", err)
        }.getOrNull()

        if (apkUri == null) {
            _state.update {
                it.copy(
                    status = TvUpdateStatus.ERROR,
                    errorMessage = "Impossible d'accéder au fichier APK téléchargé"
                )
            }
            return false
        }

        @Suppress("DEPRECATION")
        val primaryIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            putExtra(Intent.EXTRA_RETURN_RESULT, false)
        }

        val launchedPrimary = runCatching {
            context.startActivity(primaryIntent)
            true
        }.getOrDefault(false)

        if (launchedPrimary) return true

        val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val launchedFallback = runCatching {
            context.startActivity(fallbackIntent)
            true
        }.onFailure { err ->
            Log.e(TAG, "Failed to launch APK installer", err)
        }.getOrDefault(false)

        if (!launchedFallback) {
            _state.update {
                it.copy(
                    status = TvUpdateStatus.ERROR,
                    errorMessage = "Impossible de lancer l'installeur Android TV"
                )
            }
        }
        return launchedFallback
    }

    fun onHostResumed() {
        val canInstall = runCatching {
            context.packageManager.canRequestPackageInstalls()
        }.getOrDefault(false)
        if (!canInstall) return

        val current = _state.value
        if (current.needsInstallPermission) {
            _state.update { it.copy(needsInstallPermission = false) }
        }
        val shouldResumeInstall = pendingInstallAfterPermission
        pendingInstallAfterPermission = false

        val apkPath = current.downloadedApkPath
        if (shouldResumeInstall &&
            current.status == TvUpdateStatus.READY_TO_INSTALL &&
            !apkPath.isNullOrBlank() &&
            shouldAutoLaunchInstaller()
        ) {
            val file = File(apkPath)
            if (file.exists() && file.length() > 0L) {
                launchApkInstaller(file)
            }
        }
    }

    fun cancelDownload() {
        val currentStatus = _state.value.status
        if (currentStatus == TvUpdateStatus.DOWNLOADING || currentStatus == TvUpdateStatus.VERIFYING) {
            activeCall?.cancel()
            activeCall = null
            activeJob?.cancel()
            activeJob = null
            _state.update { prev ->
                prev.copy(
                    status = if (prev.availableUpdate != null) TvUpdateStatus.UPDATE_AVAILABLE else TvUpdateStatus.IDLE,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    errorMessage = null
                )
            }
        }
    }

    fun release() {
        activeCall?.cancel()
        activeCall = null
        activeJob?.cancel()
        activeJob = null
        scope.cancel()
    }

    private suspend fun fetchLatestTvUpdate(supportedAbis: List<String>): TvUpdateInfo? {
        val cacheDir = File(context.cacheDir, HTTP_CACHE_DIR_NAME)
        val etagFile = File(cacheDir, "gh_releases.etag")
        val bodyFile = File(cacheDir, "gh_releases.json")
        val cachedEtag = runCatching { etagFile.takeIf { it.isFile }?.readText()?.trim() }.getOrNull().orEmpty()
        val cachedBody = runCatching { bodyFile.takeIf { it.isFile }?.readText() }.getOrNull().orEmpty()

        val reqBuilder = Request.Builder()
            .url(TvUpdateParser.TV_RELEASES_API_URL)
            .header("User-Agent", "VMTube-TV/${BuildConfig.VERSION_NAME} (Android TV)")
            .header("Accept", "application/vnd.github+json")
        if (cachedEtag.isNotBlank() && cachedBody.isNotBlank()) {
            reqBuilder.header("If-None-Match", cachedEtag)
        }

        var rateLimitCode: Int? = null
        val apiBody: String? = executeCancellableCall(reqBuilder.build()) { resp ->
            when {
                resp.code == 304 && cachedBody.isNotBlank() -> {
                    Log.d(TAG, "GitHub TV releases cache hit (304 Not Modified)")
                    cachedBody
                }
                resp.code == 403 || resp.code == 429 -> {
                    rateLimitCode = resp.code
                    null
                }
                !resp.isSuccessful -> throw IllegalStateException("HTTP ${resp.code}")
                else -> {
                    val freshBody = resp.body?.string().orEmpty()
                    val freshEtag = resp.header("ETag")?.trim()?.takeIf { it.isNotBlank() }
                    if (freshEtag != null && freshBody.isNotBlank()) {
                        runCatching {
                            cacheDir.mkdirs()
                            etagFile.writeText(freshEtag)
                            bodyFile.writeText(freshBody)
                        }
                    }
                    freshBody
                }
            }
        }

        if (rateLimitCode != null) {
            Log.w(TAG, "GitHub REST API rate-limited (HTTP $rateLimitCode); falling back to Atom + expanded assets")
            return fetchTvUpdateViaGitHubAtom(supportedAbis)
        }
        return TvUpdateParser.parseTvReleases(
            rawBody = apiBody.orEmpty(),
            supportedAbis = supportedAbis
        )
    }

    private suspend fun fetchTvUpdateViaGitHubAtom(supportedAbis: List<String>): TvUpdateInfo? {
        val atomRequest = Request.Builder()
            .url(TvUpdateParser.TV_RELEASES_ATOM_URL)
            .header("User-Agent", "VMTube-TV/${BuildConfig.VERSION_NAME} (Android TV)")
            .header("Accept", "application/atom+xml, application/xml, text/xml;q=0.9")
            .build()

        val atomXml = executeCancellableCall(atomRequest) { resp ->
            if (!resp.isSuccessful) {
                val msg = if (resp.code == 403 || resp.code == 429) {
                    "Limite GitHub atteinte, réessayez plus tard"
                } else {
                    "HTTP ${resp.code}"
                }
                throw IllegalStateException(msg)
            }
            resp.body?.string().orEmpty()
        }

        val entries = TvUpdateParser.parseGitHubAtomTvEntries(atomXml)
        for (entry in entries.take(MAX_ATOM_CANDIDATES)) {
            currentCoroutineContext().ensureActive()
            val assetsRequest = Request.Builder()
                .url(TvUpdateParser.expandedAssetsUrl(entry.tagName))
                .header("User-Agent", "VMTube-TV/${BuildConfig.VERSION_NAME} (Android TV)")
                .header("Accept", "text/html,application/xhtml+xml")
                .build()

            val expandedHtml = executeCancellableCall(assetsRequest) { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Expanded assets request failed for ${entry.tagName}: HTTP ${resp.code}")
                    null
                } else {
                    resp.body?.string().orEmpty()
                }
            } ?: continue

            val assets = TvUpdateParser.parseExpandedAssetsHtml(expandedHtml, entry.changelog)
            val candidate = TvUpdateParser.buildTvUpdateFromAtomAndAssets(entry, assets, supportedAbis)
            if (candidate != null) {
                return candidate
            }
        }
        return null
    }

    private suspend fun <T> executeCancellableCall(
        request: Request,
        block: (okhttp3.Response) -> T
    ): T {
        currentCoroutineContext().ensureActive()
        val call = httpClient.newCall(request)
        activeCall = call
        return try {
            call.execute().use(block)
        } finally {
            if (activeCall === call) activeCall = null
        }
    }

    private suspend fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        file.inputStream().use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val TAG = "TvUpdate"
        private const val HTTP_CACHE_DIR_NAME = "update_http_cache"
        private const val MAX_ATOM_CANDIDATES = 3
    }
}
