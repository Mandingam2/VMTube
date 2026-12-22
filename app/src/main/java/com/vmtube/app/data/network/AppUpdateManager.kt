package com.vmtube.app.data.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.vmtube.app.BuildConfig
import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.AppUpdateInfo
import com.vmtube.app.core.model.UpdateProviderKind
import com.vmtube.app.core.util.AppUpdateParser
import com.vmtube.app.core.util.ResolvedUpdateEndpoint
import com.vmtube.app.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class AppUpdateStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    ERROR
}

data class AppUpdateUiState(
    val status: AppUpdateStatus = AppUpdateStatus.IDLE,
    val availableUpdate: AppUpdateInfo? = null,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedApkPath: String? = null,
    val showUpdateDialog: Boolean = false,
    val needsInstallPermission: Boolean = false,
    val errorMessage: String? = null,
    val lastCheckedAtMs: Long = 0L
)

/**
 * Handles in-app update checks, streaming APK downloads, optional SHA-256 verification,
 * and launching Android's package installer via [FileProvider] across IzzyOnDroid/F-Droid,
 * Codeberg Releases, GitHub Releases, and custom JSON manifests.
 */
class AppUpdateManager(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val settingsRepository: SettingsRepository,
    private val logger: AppLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(AppUpdateUiState())
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    private var activeJob: Job? = null

    fun checkForUpdates(manual: Boolean, sourceOverride: String? = null) {
        if (_state.value.status == AppUpdateStatus.DOWNLOADING ||
            _state.value.status == AppUpdateStatus.VERIFYING
        ) {
            return
        }
        activeJob?.cancel()
        activeJob = scope.launch {
            val settings = settingsRepository.current()
            if (!manual && !settings.autoCheckUpdates) return@launch

            val rawSource = (sourceOverride ?: settings.updateSourceUrl).trim()
            val endpoint = AppUpdateParser.resolveEndpoint(rawSource)
            if (endpoint == null) {
                if (manual) {
                    _state.update {
                        it.copy(
                            status = AppUpdateStatus.ERROR,
                            errorMessage = "Source de mise à jour invalide"
                        )
                    }
                }
                return@launch
            }

            if (manual) {
                _state.update {
                    it.copy(
                        status = AppUpdateStatus.CHECKING,
                        errorMessage = null
                    )
                }
            }

            try {
                val parsed = fetchLatestUpdate(
                    endpoint = endpoint,
                    packageName = BuildConfig.APPLICATION_ID.removeSuffix(".debug"),
                    preferredLanguage = settings.language,
                    supportedAbis = Build.SUPPORTED_ABIS.toList()
                )

                val now = System.currentTimeMillis()
                if (parsed == null) {
                    logger.info("AppUpdate", "No package entry found on ${endpoint.providerLabel} for ${BuildConfig.APPLICATION_ID}")
                    _state.update {
                        it.copy(
                            status = AppUpdateStatus.UP_TO_DATE,
                            availableUpdate = null,
                            showUpdateDialog = false,
                            errorMessage = null,
                            lastCheckedAtMs = now
                        )
                    }
                    return@launch
                }

                val isNewer = AppUpdateParser.isNewerVersion(
                    currentVersionName = BuildConfig.VERSION_NAME,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    remoteVersionName = parsed.versionName,
                    remoteVersionCode = parsed.versionCode
                )

                if (!isNewer) {
                    _state.update {
                        it.copy(
                            status = AppUpdateStatus.UP_TO_DATE,
                            availableUpdate = null,
                            showUpdateDialog = false,
                            errorMessage = null,
                            lastCheckedAtMs = now
                        )
                    }
                    return@launch
                }

                val isIgnored = !manual &&
                    settings.ignoredUpdateVersion?.equals(parsed.versionName, ignoreCase = true) == true

                logger.info(
                    "AppUpdate",
                    "Update found via ${parsed.providerLabel}: v${parsed.versionName} (code=${parsed.versionCode})"
                )
                _state.update {
                    it.copy(
                        status = AppUpdateStatus.UPDATE_AVAILABLE,
                        availableUpdate = parsed,
                        showUpdateDialog = !isIgnored,
                        errorMessage = null,
                        lastCheckedAtMs = now
                    )
                }
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                logger.warn("AppUpdate", "Update check failed for ${endpoint.apiUrl}", t)
                if (manual) {
                    _state.update {
                        it.copy(
                            status = AppUpdateStatus.ERROR,
                            errorMessage = t.message ?: "Impossible de vérifier les mises à jour"
                        )
                    }
                }
            }
        }
    }

    fun openUpdateDialogIfAvailable() {
        if (_state.value.availableUpdate != null) {
            _state.update { it.copy(showUpdateDialog = true) }
        }
    }

    fun dismissDialog() {
        _state.update { it.copy(showUpdateDialog = false) }
    }

    fun cancelDownload() {
        if (_state.value.status == AppUpdateStatus.DOWNLOADING ||
            _state.value.status == AppUpdateStatus.VERIFYING
        ) {
            activeJob?.cancel()
            activeJob = null
            _state.update {
                it.copy(
                    status = if (it.availableUpdate != null) AppUpdateStatus.UPDATE_AVAILABLE else AppUpdateStatus.IDLE,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    errorMessage = null
                )
            }
        }
    }

    fun ignoreCurrentAvailableUpdate() {
        val version = _state.value.availableUpdate?.versionName ?: return
        scope.launch {
            settingsRepository.setIgnoredUpdateVersion(version)
        }
        _state.update { it.copy(showUpdateDialog = false) }
    }

    fun downloadAndInstall() {
        val update = _state.value.availableUpdate ?: return
        if (_state.value.status == AppUpdateStatus.DOWNLOADING ||
            _state.value.status == AppUpdateStatus.VERIFYING
        ) {
            return
        }

        // Reuse already downloaded & verified APK if still present
        val existingPath = _state.value.downloadedApkPath
        if (_state.value.status == AppUpdateStatus.READY_TO_INSTALL &&
            !existingPath.isNullOrBlank() &&
            File(existingPath).exists()
        ) {
            scope.launch {
                withContext(Dispatchers.Main) {
                    launchApkInstaller(File(existingPath))
                }
            }
            return
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                // Remove stale cached APKs
                updatesDir.listFiles()?.forEach { old -> runCatching { old.delete() } }
                val safeVer = update.versionName.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
                val targetFile = File(updatesDir, "VMTube-$safeVer.apk")

                _state.update {
                    it.copy(
                        status = AppUpdateStatus.DOWNLOADING,
                        downloadProgress = 0f,
                        downloadedBytes = 0L,
                        totalBytes = update.apkSizeBytes ?: 0L,
                        errorMessage = null,
                        needsInstallPermission = false
                    )
                }

                val downloadClient = httpClient.newBuilder()
                    .readTimeout(120, TimeUnit.SECONDS)
                    .writeTimeout(60, TimeUnit.SECONDS)
                    .build()

                val req = Request.Builder()
                    .url(update.apkDownloadUrl)
                    .header("User-Agent", "VMTube/${BuildConfig.VERSION_NAME} (Android)")
                    .build()

                downloadClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty APK body")
                    val total = body.contentLength().takeIf { it > 0L } ?: (update.apkSizeBytes ?: 0L)
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var lastEmit = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(targetFile).use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 120L) {
                                    lastEmit = now
                                    val prog = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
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
                    _state.update {
                        it.copy(
                            downloadProgress = 1f,
                            downloadedBytes = downloaded,
                            totalBytes = if (total > 0L) total else downloaded
                        )
                    }
                }

                // Verify SHA-256 when provided by IzzyOnDroid / GitHub / JSON manifest
                val expectedSha = update.sha256?.trim()?.lowercase()
                if (!expectedSha.isNullOrBlank()) {
                    _state.update { it.copy(status = AppUpdateStatus.VERIFYING) }
                    val actualSha = computeSha256(targetFile)
                    if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                        runCatching { targetFile.delete() }
                        throw SecurityException("SHA-256 mismatch ($actualSha != $expectedSha)")
                    }
                }

                _state.update {
                    it.copy(
                        status = AppUpdateStatus.READY_TO_INSTALL,
                        downloadedApkPath = targetFile.absolutePath,
                        errorMessage = null
                    )
                }

                withContext(Dispatchers.Main) {
                    launchApkInstaller(targetFile)
                }
            } catch (_: CancellationException) {
            } catch (t: Throwable) {
                logger.error("AppUpdate", "APK download/verify failed", t)
                _state.update {
                    it.copy(
                        status = AppUpdateStatus.ERROR,
                        errorMessage = t.message ?: "Échec du téléchargement de la mise à jour"
                    )
                }
            }
        }
    }

    fun launchApkInstaller(apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        if (!context.packageManager.canRequestPackageInstalls()) {
            _state.update { it.copy(needsInstallPermission = true) }
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(permIntent) }
            return false
        }

        _state.update { it.copy(needsInstallPermission = false) }
        return runCatching {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            true
        }.onFailure { err ->
            logger.error("AppUpdate", "Failed to launch package installer", err)
            _state.update {
                it.copy(
                    status = AppUpdateStatus.ERROR,
                    errorMessage = err.message ?: "Impossible de lancer l'installation de l'APK"
                )
            }
        }.getOrDefault(false)
    }

    private suspend fun fetchLatestUpdate(
        endpoint: ResolvedUpdateEndpoint,
        packageName: String,
        preferredLanguage: String,
        supportedAbis: List<String>
    ): AppUpdateInfo? {
        val cacheDir = File(context.cacheDir, HTTP_CACHE_DIR_NAME)
        val keyPrefix = cacheKeyPrefix(endpoint.apiUrl)
        val etagFile = File(cacheDir, "$keyPrefix.etag")
        val bodyFile = File(cacheDir, "$keyPrefix.body")
        val cachedEtag = runCatching { etagFile.takeIf { it.isFile }?.readText()?.trim() }.getOrNull().orEmpty()
        val cachedBody = runCatching { bodyFile.takeIf { it.isFile }?.readText() }.getOrNull().orEmpty()

        val reqBuilder = Request.Builder()
            .url(endpoint.apiUrl)
            .header("User-Agent", "VMTube/${BuildConfig.VERSION_NAME} (Android)")
            .header("Accept", "application/json")
        if (cachedEtag.isNotBlank() && cachedBody.isNotBlank()) {
            reqBuilder.header("If-None-Match", cachedEtag)
        }

        var githubRateLimitCode: Int? = null
        val rawBody: String? = httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            when {
                resp.code == 304 && cachedBody.isNotBlank() -> {
                    logger.info("AppUpdate", "HTTP 304 cache hit for ${endpoint.apiUrl}")
                    cachedBody
                }
                endpoint.providerKind == UpdateProviderKind.GITHUB && (resp.code == 403 || resp.code == 429) -> {
                    githubRateLimitCode = resp.code
                    null
                }
                !resp.isSuccessful -> {
                    throw IllegalStateException("HTTP ${resp.code} (${endpoint.providerLabel})")
                }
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

        if (githubRateLimitCode != null) {
            logger.warn(
                "AppUpdate",
                "GitHub REST API rate-limited (HTTP $githubRateLimitCode); falling back to Atom + expanded assets"
            )
            return fetchGitHubUpdateViaAtom(endpoint, supportedAbis)
        }

        return AppUpdateParser.parseUpdatePayload(
            rawBody = rawBody.orEmpty(),
            endpoint = endpoint,
            packageName = packageName,
            preferredLanguage = preferredLanguage,
            supportedAbis = supportedAbis
        )
    }

    private suspend fun fetchGitHubUpdateViaAtom(
        endpoint: ResolvedUpdateEndpoint,
        supportedAbis: List<String>
    ): AppUpdateInfo? {
        val atomUrl = AppUpdateParser.githubReleasesAtomUrl(endpoint)
        val atomReq = Request.Builder()
            .url(atomUrl)
            .header("User-Agent", "VMTube/${BuildConfig.VERSION_NAME} (Android)")
            .header("Accept", "application/atom+xml, application/xml, text/xml;q=0.9")
            .build()

        val atomXml = httpClient.newCall(atomReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code} (${endpoint.providerLabel})")
            }
            resp.body?.string().orEmpty()
        }

        val entries = AppUpdateParser.parseGitHubAtomMobileEntries(atomXml)
        for (entry in entries.take(MAX_GITHUB_ATOM_CANDIDATES)) {
            currentCoroutineContext().ensureActive()
            val assetsReq = Request.Builder()
                .url(AppUpdateParser.githubExpandedAssetsUrl(endpoint, entry.tagName))
                .header("User-Agent", "VMTube/${BuildConfig.VERSION_NAME} (Android)")
                .header("Accept", "text/html,application/xhtml+xml")
                .build()

            val expandedHtml = httpClient.newCall(assetsReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    logger.warn("AppUpdate", "Expanded assets lookup failed for ${entry.tagName}: HTTP ${resp.code}")
                    null
                } else {
                    resp.body?.string().orEmpty()
                }
            } ?: continue

            val assets = AppUpdateParser.parseGitHubExpandedAssetsHtml(expandedHtml, entry.changelog)
            val candidate = AppUpdateParser.buildUpdateFromGitHubAtomAndAssets(
                entry = entry,
                assets = assets,
                endpoint = endpoint,
                supportedAbis = supportedAbis
            )
            if (candidate != null) {
                return candidate
            }
        }
        return null
    }

    private fun cacheKeyPrefix(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val HTTP_CACHE_DIR_NAME = "update_http_cache"
        private const val MAX_GITHUB_ATOM_CANDIDATES = 3
    }
}
