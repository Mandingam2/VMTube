package com.vmtube.app.data.network

import com.vmtube.app.BuildConfig
import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.SavedPlaybackSession
import com.vmtube.app.core.model.SupabaseAuthErrorDto
import com.vmtube.app.core.model.SupabaseAuthResponseDto
import com.vmtube.app.core.model.SupabaseCounterpartOverrideRow
import com.vmtube.app.core.model.SupabasePlaylistItemRow
import com.vmtube.app.core.model.SupabasePlaylistRow
import com.vmtube.app.core.model.SupabaseUserSyncStateRow
import com.vmtube.app.core.model.SupabaseVideoProgressRow
import com.vmtube.app.core.model.SupabaseWatchHistoryRow
import com.vmtube.app.core.model.TvDeviceApproveResponseDto
import com.vmtube.app.core.model.VMTubeAccountSession
import com.vmtube.app.core.model.VMTubePortableSettingsPayload
import com.vmtube.app.core.model.VMTubeSyncConfig
import com.vmtube.app.core.model.VMTubeSyncUiState
import com.vmtube.app.core.util.VMTubeSyncMerger
import com.vmtube.app.data.db.VmTubeDatabase
import com.vmtube.app.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class VMTubeAccountManager(
    private val httpClient: OkHttpClient,
    private val settingsRepository: SettingsRepository,
    private val database: VmTubeDatabase,
    private val logger: AppLogger
) {
    sealed class SignUpOutcome {
        data object SignedIn : SignUpOutcome()
        data object EmailConfirmationRequired : SignUpOutcome()
    }

    data class TvDeviceStartSession(
        val code: String,
        val approveUri: String,
        val expiresInSeconds: Int
    )

    sealed class TvDevicePollResult {
        data object Pending : TvDevicePollResult()
        data object Approved : TvDevicePollResult()
        data object Expired : TvDevicePollResult()
        data object Invalid : TvDevicePollResult()
        data class Error(val message: String) : TvDevicePollResult()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val supabaseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val publishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    private val authMutex = Mutex()
    private val syncMutex = Mutex()

    @Volatile
    private var cachedSession: VMTubeAccountSession? = null

    @Volatile
    private var pendingResync = false

    @Volatile
    private var playbackSessionAdoptHandler: (suspend (SavedPlaybackSession, Boolean) -> Boolean)? = null

    @Volatile
    private var latestRemotePlaybackSession: SavedPlaybackSession? = null

    private var debounceJob: Job? = null

    private val _uiState = MutableStateFlow(VMTubeSyncUiState())
    val uiState: StateFlow<VMTubeSyncUiState> = _uiState.asStateFlow()

    val isConfigured: Boolean
        get() = supabaseUrl.isNotBlank() && publishableKey.isNotBlank()

    init {
        scope.launch {
            val savedSession = settingsRepository.getVMTubeSession()
            val lastSynced = settingsRepository.lastSyncedAtFlow.first()
            val syncSessionEnabled = settingsRepository.syncPlaybackSessionEnabledFlow.first()
            cachedSession = savedSession
            _uiState.value = _uiState.value.copy(
                isConnected = savedSession != null,
                email = savedSession?.email,
                userId = savedSession?.userId,
                syncPlaybackSessionEnabled = syncSessionEnabled,
                lastSyncedAtMs = lastSynced
            )
            if (savedSession != null && isConfigured) {
                delay(1_500L)
                syncNow(reason = "startup", includePlaybackHandoff = true)
            }
        }

        scope.launch {
            settingsRepository.syncPlaybackSessionEnabledFlow.collectLatest { enabled ->
                _uiState.value = _uiState.value.copy(syncPlaybackSessionEnabled = enabled)
            }
        }

        scope.launch {
            settingsRepository.lastSyncedAtFlow.collectLatest { ts ->
                _uiState.value = _uiState.value.copy(lastSyncedAtMs = ts)
            }
        }

        scope.launch {
            database.syncMutationTick.drop(1).collect {
                scheduleDebouncedSync("db_mutation")
            }
        }

        scope.launch {
            settingsRepository.portableSettingsDirtyTick.drop(1).collect {
                scheduleDebouncedSync("settings_mutation")
            }
        }

        scope.launch {
            settingsRepository.playbackSessionDirtyTick.drop(1).collect {
                scheduleDebouncedSync("session_mutation")
            }
        }
    }

    fun setPlaybackSessionAdoptHandler(handler: suspend (SavedPlaybackSession, Boolean) -> Boolean) {
        playbackSessionAdoptHandler = handler
    }

    fun onAppForegrounded() {
        if (!isConfigured || cachedSession == null) return
        scope.launch {
            syncNow(reason = "foreground", includePlaybackHandoff = true)
        }
    }

    fun onAppBackgrounded() {
        if (!isConfigured || cachedSession == null) return
        debounceJob?.cancel()
        scope.launch {
            syncNow(reason = "background", includePlaybackHandoff = false)
        }
    }

    fun setSyncPlaybackSessionEnabled(enabled: Boolean) {
        scope.launch {
            settingsRepository.setSyncPlaybackSessionEnabled(enabled)
            if (enabled && _uiState.value.isConnected) {
                syncNow(reason = "session_sync_enabled", includePlaybackHandoff = true)
            }
        }
    }

    suspend fun clearLocalWatchHistoryAndSync() {
        val clearedAt = System.currentTimeMillis()
        database.clearWatchHistory()
        if (cachedSession != null || _uiState.value.isConnected) {
            settingsRepository.markHistoryCleared(clearedAt)
            scheduleDebouncedSync("clear_history", delayMs = 400L)
        }
    }

    fun clearFeedbackMessages() {
        _uiState.value = _uiState.value.copy(lastError = null, lastSuccessMessage = null)
    }

    suspend fun signUp(rawEmail: String, rawPassword: String): Result<SignUpOutcome> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext Result.failure(IllegalStateException("Supabase not configured"))
            val email = rawEmail.trim()
            if (email.isBlank() || !email.contains("@")) {
                return@withContext Result.failure(IllegalArgumentException("Invalid email"))
            }
            if (rawPassword.length < 6) {
                return@withContext Result.failure(IllegalArgumentException("Password must be at least 6 characters"))
            }

            _uiState.value = _uiState.value.copy(
                isAuthenticating = true,
                lastError = null,
                lastSuccessMessage = null
            )

            try {
                val bodyJson = """{"email":${json.encodeToString(email)},"password":${json.encodeToString(rawPassword)}}"""
                val req = Request.Builder()
                    .url("$supabaseUrl/auth/v1/signup")
                    .addHeader("apikey", publishableKey)
                    .addHeader("Content-Type", "application/json")
                    .post(bodyJson.toRequestBody(jsonMediaType))
                    .build()

                val (code, raw) = executeRaw(req)
                if (code !in 200..299) {
                    val errMsg = parseSupabaseError(raw, "Sign up failed ($code)")
                    _uiState.value = _uiState.value.copy(isAuthenticating = false, lastError = errMsg)
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }

                val dto = runCatching { json.decodeFromString<SupabaseAuthResponseDto>(raw) }.getOrNull()
                val access = dto?.accessToken
                val refresh = dto?.refreshToken
                val uid = dto?.user?.id ?: dto?.id

                if (!access.isNullOrBlank() && !refresh.isNullOrBlank() && !uid.isNullOrBlank()) {
                    val expiresAt = computeExpiresAt(dto.expiresIn)
                    val session = VMTubeAccountSession(
                        userId = uid,
                        email = dto.user?.email ?: email,
                        accessToken = access,
                        refreshToken = refresh,
                        expiresAtMs = expiresAt
                    )
                    persistSessionAndSync(session)
                    Result.success(SignUpOutcome.SignedIn)
                } else {
                    _uiState.value = _uiState.value.copy(isAuthenticating = false, lastError = null)
                    Result.success(SignUpOutcome.EmailConfirmationRequired)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("VMTubeSync", "Sign up failed", e)
                val msg = e.message ?: "Network error"
                _uiState.value = _uiState.value.copy(isAuthenticating = false, lastError = msg)
                Result.failure(e)
            }
        }

    suspend fun signIn(rawEmail: String, rawPassword: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext Result.failure(IllegalStateException("Supabase not configured"))
            val email = rawEmail.trim()
            if (email.isBlank() || rawPassword.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Email and password required"))
            }

            _uiState.value = _uiState.value.copy(
                isAuthenticating = true,
                lastError = null,
                lastSuccessMessage = null
            )

            try {
                val bodyJson = """{"email":${json.encodeToString(email)},"password":${json.encodeToString(rawPassword)}}"""
                val req = Request.Builder()
                    .url("$supabaseUrl/auth/v1/token?grant_type=password")
                    .addHeader("apikey", publishableKey)
                    .addHeader("Content-Type", "application/json")
                    .post(bodyJson.toRequestBody(jsonMediaType))
                    .build()

                val (code, raw) = executeRaw(req)
                if (code !in 200..299) {
                    val errMsg = parseSupabaseError(raw, "Sign in failed ($code)")
                    _uiState.value = _uiState.value.copy(isAuthenticating = false, lastError = errMsg)
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }

                val dto = json.decodeFromString<SupabaseAuthResponseDto>(raw)
                val access = dto.accessToken.orEmpty()
                val refresh = dto.refreshToken.orEmpty()
                val uid = dto.user?.id.orEmpty()
                if (access.isBlank() || refresh.isBlank() || uid.isBlank()) {
                    val msg = "Incomplete auth session"
                    _uiState.value = _uiState.value.copy(isAuthenticating = false, lastError = msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                val session = VMTubeAccountSession(
                    userId = uid,
                    email = dto.user?.email ?: email,
                    accessToken = access,
                    refreshToken = refresh,
                    expiresAtMs = computeExpiresAt(dto.expiresIn)
                )
                persistSessionAndSync(session)
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("VMTubeSync", "Sign in failed", e)
                val msg = e.message ?: "Network error"
                _uiState.value = _uiState.value.copy(isAuthenticating = false, lastError = msg)
                Result.failure(e)
            }
        }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        debounceJob?.cancel()
        val session = cachedSession
        cachedSession = null
        latestRemotePlaybackSession = null
        if (session != null && isConfigured) {
            runCatching {
                val req = Request.Builder()
                    .url("$supabaseUrl/auth/v1/logout")
                    .addHeader("apikey", publishableKey)
                    .addHeader("Authorization", "Bearer ${session.accessToken}")
                    .post("{}".toRequestBody(jsonMediaType))
                    .build()
                httpClient.newCall(req).execute().close()
            }
        }
        settingsRepository.clearVMTubeSyncMetadata()
        _uiState.value = _uiState.value.copy(
            isConnected = false,
            email = null,
            userId = null,
            isAuthenticating = false,
            isSyncing = false,
            lastSyncedAtMs = 0L,
            lastError = null,
            lastSuccessMessage = null,
            hasRemotePlaybackSessionAvailable = false
        )
    }

    suspend fun startTvDeviceAuth(deviceName: String = android.os.Build.MODEL ?: "VMTube TV"): Result<TvDeviceStartSession> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext Result.failure(IllegalStateException("Supabase not configured"))
            try {
                val safeName = deviceName.trim().ifBlank { "VMTube TV" }.take(64)
                val body = """{"action":"start","device_name":${json.encodeToString(safeName)}}"""
                val req = Request.Builder()
                    .url("$supabaseUrl/functions/v1/tv-device-auth")
                    .addHeader("apikey", publishableKey)
                    .addHeader("Content-Type", "application/json")
                    .post(body.toRequestBody(jsonMediaType))
                    .build()
                val (httpCode, raw) = executeRaw(req)
                val dto = runCatching { json.decodeFromString<TvDeviceStartResponseDto>(raw) }.getOrNull()
                val code = dto?.code?.trim()?.uppercase()
                val uri = dto?.approveUri?.takeIf { it.isNotBlank() }
                if (httpCode in 200..299 && !code.isNullOrBlank() && !uri.isNullOrBlank()) {
                    Result.success(
                        TvDeviceStartSession(
                            code = code,
                            approveUri = uri,
                            expiresInSeconds = dto.expiresIn.coerceAtLeast(60)
                        )
                    )
                } else {
                    Result.failure(IllegalStateException(dto?.error ?: parseSupabaseError(raw, "tv_start_failed ($httpCode)")))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("VMTubeSync", "TV device auth start failed", e)
                Result.failure(e)
            }
        }

    suspend fun pollTvDeviceAuthOnce(code: String): TvDevicePollResult = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext TvDevicePollResult.Error("Supabase not configured")
        val clean = extractTvLoginCode(code) ?: return@withContext TvDevicePollResult.Invalid
        try {
            val req = Request.Builder()
                .url("$supabaseUrl/functions/v1/tv-device-auth")
                .addHeader("apikey", publishableKey)
                .addHeader("Content-Type", "application/json")
                .post("""{"action":"poll","code":${json.encodeToString(clean)}}""".toRequestBody(jsonMediaType))
                .build()
            val (httpCode, raw) = executeRaw(req)
            val dto = runCatching { json.decodeFromString<TvDevicePollResponseDto>(raw) }.getOrNull()
            when {
                httpCode == 410 || dto?.status == "expired" -> TvDevicePollResult.Expired
                httpCode == 404 || dto?.status == "invalid" -> TvDevicePollResult.Invalid
                dto?.status == "approved" -> {
                    val access = dto.accessToken.orEmpty()
                    val refresh = dto.refreshToken.orEmpty()
                    val uid = dto.user?.id.orEmpty()
                    val email = dto.user?.email.orEmpty()
                    if (access.isNotBlank() && refresh.isNotBlank() && uid.isNotBlank()) {
                        val session = VMTubeAccountSession(
                            userId = uid,
                            email = email.ifBlank { "VMTube" },
                            accessToken = access,
                            refreshToken = refresh,
                            expiresAtMs = computeExpiresAt(dto.expiresIn)
                        )
                        persistSessionAndSync(session)
                        TvDevicePollResult.Approved
                    } else {
                        TvDevicePollResult.Error("Incomplete TV session response")
                    }
                }
                httpCode in 200..299 && dto?.status == "pending" -> TvDevicePollResult.Pending
                else -> TvDevicePollResult.Error(dto?.error ?: parseSupabaseError(raw, "Poll error ($httpCode)"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn("VMTubeSync", "TV device auth poll transient failure", e)
            TvDevicePollResult.Pending
        }
    }

    suspend fun approveTvDeviceCode(rawInput: String): Result<String> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext Result.failure(IllegalStateException("Supabase not configured"))
        val code = extractTvLoginCode(rawInput)
            ?: return@withContext Result.failure(IllegalArgumentException("invalid_code_format"))

        val session = ensureValidSession(forceRefresh = false)
            ?: return@withContext Result.failure(IllegalStateException("not_signed_in"))

        suspend fun postApprove(accessToken: String): Pair<Int, String> {
            val req = Request.Builder()
                .url("$supabaseUrl/functions/v1/tv-device-auth")
                .addHeader("apikey", publishableKey)
                .addHeader("Authorization", "Bearer $accessToken")
                .addHeader("Content-Type", "application/json")
                .post("""{"action":"approve","code":${json.encodeToString(code)}}""".toRequestBody(jsonMediaType))
                .build()
            return executeRaw(req)
        }

        try {
            var (httpCode, raw) = postApprove(session.accessToken)
            if (httpCode == 401) {
                val refreshed = ensureValidSession(forceRefresh = true)
                    ?: return@withContext Result.failure(IllegalStateException("session_expired"))
                val retry = postApprove(refreshed.accessToken)
                httpCode = retry.first
                raw = retry.second
            }
            val dto = runCatching { json.decodeFromString<TvDeviceApproveResponseDto>(raw) }.getOrNull()
            if (httpCode in 200..299 && dto?.ok == true) {
                val device = dto.deviceName?.takeIf { it.isNotBlank() } ?: "VMTube TV"
                Result.success(device)
            } else {
                val codeErr = dto?.error ?: parseSupabaseError(raw, "tv_link_failed")
                Result.failure(IllegalStateException(codeErr))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn("VMTubeSync", "TV approve failed", e)
            Result.failure(e)
        }
    }

    suspend fun adoptPendingRemotePlaybackSessionNow(): Boolean {
        val pending = latestRemotePlaybackSession ?: return false
        val handler = playbackSessionAdoptHandler ?: return false
        val adopted = handler(pending, true)
        if (!adopted) return false
        settingsRepository.saveLastPlaybackSession(pending, notifySync = false)
        latestRemotePlaybackSession = null
        _uiState.value = _uiState.value.copy(hasRemotePlaybackSessionAvailable = false)
        return true
    }

    fun triggerManualSync() {
        if (!isConfigured || cachedSession == null) return
        scope.launch {
            syncNow(reason = "manual", includePlaybackHandoff = true)
        }
    }

    suspend fun syncNow(
        reason: String = "manual",
        includePlaybackHandoff: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isConfigured || cachedSession == null) return@withContext false

        if (syncMutex.isLocked) {
            pendingResync = true
            return@withContext false
        }

        syncMutex.withLock {
            var success = false
            do {
                pendingResync = false
                val session = ensureValidSession(forceRefresh = false) ?: break
                _uiState.value = _uiState.value.copy(isSyncing = true, lastError = null)
                try {
                    performSingleSyncPass(session, includePlaybackHandoff)
                    val now = System.currentTimeMillis()
                    settingsRepository.setLastSyncedAt(now)
                    _uiState.value = _uiState.value.copy(
                        isSyncing = false,
                        lastSyncedAtMs = now,
                        lastError = null
                    )
                    logger.info("VMTubeSync", "Sync complete ($reason)")
                    success = true
                } catch (e: CancellationException) {
                    _uiState.value = _uiState.value.copy(isSyncing = false)
                    throw e
                } catch (e: Exception) {
                    logger.warn("VMTubeSync", "Sync failed ($reason)", e)
                    _uiState.value = _uiState.value.copy(
                        isSyncing = false,
                        lastError = e.message ?: "Sync failed"
                    )
                }
            } while (pendingResync && cachedSession != null)
            success
        }
    }

    private suspend fun performSingleSyncPass(
        session: VMTubeAccountSession,
        includePlaybackHandoff: Boolean
    ) {
        val userId = session.userId
        val settings = settingsRepository.current()
        val (settingsTs, searchesTs, clearedTs) = settingsRepository.getSyncTimestamps()
        val syncPlaybackEnabled = settingsRepository.syncPlaybackSessionEnabledFlow.first()
        val deviceId = settingsRepository.getOrCreateDeviceId()
        val localPlaybackSession = settingsRepository.getLastPlaybackSession()

        // 1. Fetch and merge user_sync_state first (settings, searches, global history clear, handoff)
        val remoteStateRow = fetchAllRows(
            table = "user_sync_state",
            serializer = SupabaseUserSyncStateRow.serializer()
        ).firstOrNull()

        val statePlan = VMTubeSyncMerger.mergeUserSyncState(
            userId = userId,
            deviceId = deviceId,
            localPortableSettings = VMTubePortableSettingsPayload.fromAppSettings(settings),
            localSettingsUpdatedAt = settingsTs,
            localRecentSearches = settings.recentSearches,
            localRecentSearchesUpdatedAt = searchesTs,
            localHistoryClearedAt = clearedTs,
            localPlaybackSession = localPlaybackSession,
            syncPlaybackSessionEnabled = syncPlaybackEnabled,
            privateBrowsingEnabled = settings.privateBrowsingEnabled,
            remoteRow = remoteStateRow
        )

        statePlan.applyLocalSettings?.let { (payload, ts) ->
            settingsRepository.applyPortableSettingsFromSync(payload, ts)
        }
        statePlan.applyLocalRecentSearches?.let { (searches, ts) ->
            settingsRepository.applyRecentSearchesFromSync(searches, ts)
        }
        statePlan.applyLocalHistoryClearedAt?.let { remoteClearedAt ->
            settingsRepository.setHistoryClearedAtFromSync(remoteClearedAt)
        }

        val effectiveHistoryClearedAt = maxOf(clearedTs, remoteStateRow?.historyClearedAt ?: 0L)
        val allowLocalPrivacySensitivePush = !settings.privateBrowsingEnabled

        // 2. Fetch remote collections + local snapshots in parallel
        val (
            remoteHistory,
            remoteProgress,
            remotePlaylists,
            remotePlaylistItems,
            remoteCounterparts,
            localHistory,
            localHistoryTombs,
            localProgress,
            localPlaylists,
            localPlaylistTombs,
            localPlaylistItems,
            localPlaylistItemTombs,
            localCounterparts,
            localCounterpartTombs
        ) = coroutineScope {
            val rHist = async { fetchAllRows("watch_history", SupabaseWatchHistoryRow.serializer()) }
            val rProg = async { fetchAllRows("video_watch_progress", SupabaseVideoProgressRow.serializer()) }
            val rPl = async { fetchAllRows("local_playlists", SupabasePlaylistRow.serializer()) }
            val rItems = async { fetchAllRows("local_playlist_items", SupabasePlaylistItemRow.serializer()) }
            val rOv = async { fetchAllRows("counterpart_overrides", SupabaseCounterpartOverrideRow.serializer()) }

            val lHist = async { database.getWatchHistoryForSync(limit = 500) }
            val lHistT = async { database.getTombstonesForType(VMTubeSyncConfig.TOMBSTONE_WATCH_HISTORY) }
            val lProg = async { database.getWatchProgressForSync() }
            val lPl = async { database.getPlaylistsForSync() }
            val lPlT = async { database.getTombstonesForType(VMTubeSyncConfig.TOMBSTONE_PLAYLIST) }
            val lItems = async { database.getPlaylistItemsForSync() }
            val lItemsT = async { database.getTombstonesForType(VMTubeSyncConfig.TOMBSTONE_PLAYLIST_ITEM) }
            val lOv = async { database.getCounterpartOverridesForSync() }
            val lOvT = async { database.getTombstonesForType(VMTubeSyncConfig.TOMBSTONE_COUNTERPART_OVERRIDE) }

            SyncDataBundle(
                remoteHistory = rHist.await(),
                remoteProgress = rProg.await(),
                remotePlaylists = rPl.await(),
                remotePlaylistItems = rItems.await(),
                remoteCounterparts = rOv.await(),
                localHistory = lHist.await(),
                localHistoryTombs = lHistT.await(),
                localProgress = lProg.await(),
                localPlaylists = lPl.await(),
                localPlaylistTombs = lPlT.await(),
                localPlaylistItems = lItems.await(),
                localPlaylistItemTombs = lItemsT.await(),
                localCounterparts = lOv.await(),
                localCounterpartTombs = lOvT.await()
            )
        }

        // 3. Compute deterministic LWW plans
        val historyPlan = VMTubeSyncMerger.mergeWatchHistory(
            userId = userId,
            localEntries = localHistory,
            localTombstones = localHistoryTombs,
            remoteRows = remoteHistory,
            effectiveHistoryClearedAt = effectiveHistoryClearedAt,
            allowLocalPush = allowLocalPrivacySensitivePush
        )
        val progressPlan = VMTubeSyncMerger.mergeVideoProgress(
            userId = userId,
            localItems = localProgress,
            remoteRows = remoteProgress,
            allowLocalPush = allowLocalPrivacySensitivePush
        )
        val playlistPlan = VMTubeSyncMerger.mergePlaylists(
            userId = userId,
            localPlaylists = localPlaylists,
            localTombstones = localPlaylistTombs,
            remoteRows = remotePlaylists
        )
        val playlistItemPlan = VMTubeSyncMerger.mergePlaylistItems(
            userId = userId,
            localItems = localPlaylistItems,
            localTombstones = localPlaylistItemTombs,
            remoteRows = remotePlaylistItems,
            survivingPlaylistIds = playlistPlan.survivingPlaylistIds,
            deletedPlaylistTimestamps = playlistPlan.deletedPlaylistTimestamps
        )
        val counterpartPlan = VMTubeSyncMerger.mergeCounterpartOverrides(
            userId = userId,
            localItems = localCounterparts,
            localTombstones = localCounterpartTombs,
            remoteRows = remoteCounterparts
        )

        // 4. Apply merged updates locally (playlists before items)
        database.applyWatchHistoryMergePlan(historyPlan)
        database.applyVideoProgressMergePlan(progressPlan)
        database.applyPlaylistsMergePlan(playlistPlan)
        database.applyPlaylistItemsMergePlan(playlistItemPlan)
        database.applyCounterpartMergePlan(counterpartPlan)

        // 5. Push local deltas to Supabase (playlists before items)
        statePlan.remoteRowToUpsert?.let { row ->
            upsertRows("user_sync_state", "user_id", listOf(row), SupabaseUserSyncStateRow.serializer())
        }
        upsertRows("watch_history", "user_id,media_id", historyPlan.upsertRemote, SupabaseWatchHistoryRow.serializer())
        upsertRows("video_watch_progress", "user_id,media_id", progressPlan.upsertRemote, SupabaseVideoProgressRow.serializer())
        upsertRows("local_playlists", "user_id,playlist_id", playlistPlan.upsertRemote, SupabasePlaylistRow.serializer())
        upsertRows(
            "local_playlist_items",
            "user_id,playlist_id,media_id",
            playlistItemPlan.upsertRemote,
            SupabasePlaylistItemRow.serializer()
        )
        upsertRows(
            "counterpart_overrides",
            "user_id,media_id",
            counterpartPlan.upsertRemote,
            SupabaseCounterpartOverrideRow.serializer()
        )

        // 6. Optionally hand off newer playback session from another device when idle
        statePlan.adoptedPlaybackSession?.let { adopted ->
            val didAdopt = if (includePlaybackHandoff) {
                playbackSessionAdoptHandler?.invoke(adopted, false) == true
            } else {
                false
            }
            if (didAdopt) {
                settingsRepository.saveLastPlaybackSession(adopted, notifySync = false)
                latestRemotePlaybackSession = null
                _uiState.value = _uiState.value.copy(hasRemotePlaybackSessionAvailable = false)
            } else {
                latestRemotePlaybackSession = adopted
                _uiState.value = _uiState.value.copy(hasRemotePlaybackSessionAvailable = true)
            }
        }
    }

    private fun scheduleDebouncedSync(reason: String, delayMs: Long = 8_000L) {
        if (!isConfigured || cachedSession == null) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(delayMs)
            syncNow(reason = reason, includePlaybackHandoff = false)
        }
    }

    private suspend fun persistSessionAndSync(session: VMTubeAccountSession) {
        cachedSession = session
        settingsRepository.saveVMTubeSession(session)
        _uiState.value = _uiState.value.copy(
            isConnected = true,
            email = session.email,
            userId = session.userId,
            isAuthenticating = false,
            lastError = null
        )
        scope.launch {
            syncNow(reason = "sign_in", includePlaybackHandoff = true)
        }
    }

    private suspend fun ensureValidSession(forceRefresh: Boolean): VMTubeAccountSession? =
        authMutex.withLock {
            val current = cachedSession ?: settingsRepository.getVMTubeSession()?.also {
                cachedSession = it
            } ?: return@withLock null

            val now = System.currentTimeMillis()
            if (!forceRefresh && current.expiresAtMs - 60_000L > now) {
                return@withLock current
            }

            try {
                val req = Request.Builder()
                    .url("$supabaseUrl/auth/v1/token?grant_type=refresh_token")
                    .addHeader("apikey", publishableKey)
                    .addHeader("Content-Type", "application/json")
                    .post("""{"refresh_token":${json.encodeToString(current.refreshToken)}}""".toRequestBody(jsonMediaType))
                    .build()

                val (code, raw) = executeRaw(req)
                if (code in 200..299) {
                    val dto = json.decodeFromString<SupabaseAuthResponseDto>(raw)
                    val newAccess = dto.accessToken.orEmpty()
                    val newRefresh = dto.refreshToken?.takeIf { it.isNotBlank() } ?: current.refreshToken
                    val uid = dto.user?.id?.takeIf { it.isNotBlank() } ?: current.userId
                    val email = dto.user?.email?.takeIf { it.isNotBlank() } ?: current.email
                    if (newAccess.isNotBlank()) {
                        val updated = VMTubeAccountSession(
                            userId = uid,
                            email = email,
                            accessToken = newAccess,
                            refreshToken = newRefresh,
                            expiresAtMs = computeExpiresAt(dto.expiresIn)
                        )
                        cachedSession = updated
                        settingsRepository.saveVMTubeSession(updated)
                        return@withLock updated
                    }
                } else if (code == 400 || code == 401 || code == 403) {
                    logger.warn("VMTubeSync", "Refresh token rejected ($code); clearing session")
                    cachedSession = null
                    settingsRepository.saveVMTubeSession(null)
                    _uiState.value = _uiState.value.copy(
                        isConnected = false,
                        email = null,
                        userId = null,
                        lastError = parseSupabaseError(raw, "Session expired")
                    )
                    return@withLock null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("VMTubeSync", "Token refresh transient failure", e)
                if (!forceRefresh && current.expiresAtMs > now) {
                    return@withLock current
                }
            }
            if (forceRefresh) null else current
        }

    private suspend fun <T> fetchAllRows(
        table: String,
        serializer: KSerializer<T>
    ): List<T> {
        val pageSize = 1000
        var offset = 0
        val out = mutableListOf<T>()
        val listSerializer = ListSerializer(serializer)

        while (true) {
            val url = "$supabaseUrl/rest/v1/$table?select=*&limit=$pageSize&offset=$offset"
            val (code, raw) = executeAuthenticatedRequest { accessToken ->
                Request.Builder()
                    .url(url)
                    .addHeader("apikey", publishableKey)
                    .addHeader("Authorization", "Bearer $accessToken")
                    .addHeader("Prefer", "count=none")
                    .get()
                    .build()
            }
            if (code !in 200..299) {
                throw IOException("GET $table failed ($code): ${parseSupabaseError(raw, raw.take(120))}")
            }
            val page = json.decodeFromString(listSerializer, raw)
            out += page
            if (page.size < pageSize) break
            offset += pageSize
        }
        return out
    }

    private suspend fun <T> upsertRows(
        table: String,
        onConflict: String,
        rows: List<T>,
        serializer: KSerializer<T>
    ) {
        if (rows.isEmpty()) return
        val listSerializer = ListSerializer(serializer)
        val url = "$supabaseUrl/rest/v1/$table?on_conflict=$onConflict"
        for (chunk in rows.chunked(250)) {
            val payload = json.encodeToString(listSerializer, chunk)
            val (code, raw) = executeAuthenticatedRequest { accessToken ->
                Request.Builder()
                    .url(url)
                    .addHeader("apikey", publishableKey)
                    .addHeader("Authorization", "Bearer $accessToken")
                    .addHeader("Content-Type", "application/json")
                    .addHeader("Prefer", "resolution=merge-duplicates,return=minimal")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
            }
            if (code !in 200..299) {
                throw IOException("UPSERT $table failed ($code): ${parseSupabaseError(raw, raw.take(120))}")
            }
        }
    }

    private suspend fun executeAuthenticatedRequest(buildRequest: (String) -> Request): Pair<Int, String> {
        val session = ensureValidSession(forceRefresh = false)
            ?: throw IOException("Not signed in")
        var result = executeRaw(buildRequest(session.accessToken))
        if (result.first == 401) {
            val refreshed = ensureValidSession(forceRefresh = true)
                ?: throw IOException("Session expired")
            result = executeRaw(buildRequest(refreshed.accessToken))
        }
        return result
    }

    private fun executeRaw(request: Request): Pair<Int, String> {
        httpClient.newCall(request).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            return resp.code to bodyStr
        }
    }

    private fun computeExpiresAt(expiresInSeconds: Long?): Long {
        val ttlSec = (expiresInSeconds ?: 3600L).coerceAtLeast(60L)
        return System.currentTimeMillis() + ttlSec * 1000L
    }

    private fun parseSupabaseError(raw: String, fallback: String): String {
        val dto = runCatching { json.decodeFromString<SupabaseAuthErrorDto>(raw) }.getOrNull()
        return dto?.errorDescription?.takeIf { it.isNotBlank() }
            ?: dto?.message?.takeIf { it.isNotBlank() }
            ?: dto?.msg?.takeIf { it.isNotBlank() }
            ?: dto?.error?.takeIf { it.isNotBlank() }
            ?: fallback
    }

    @Serializable
    private data class TvDeviceStartResponseDto(
        val code: String? = null,
        @SerialName("approve_uri") val approveUri: String? = null,
        @SerialName("expires_in") val expiresIn: Int = 600,
        val error: String? = null
    )

    @Serializable
    private data class TvDevicePollResponseDto(
        val status: String? = null,
        @SerialName("access_token") val accessToken: String? = null,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("expires_in") val expiresIn: Long? = null,
        val user: com.vmtube.app.core.model.SupabaseAuthUserDto? = null,
        val error: String? = null
    )

    private data class SyncDataBundle(
        val remoteHistory: List<SupabaseWatchHistoryRow>,
        val remoteProgress: List<SupabaseVideoProgressRow>,
        val remotePlaylists: List<SupabasePlaylistRow>,
        val remotePlaylistItems: List<SupabasePlaylistItemRow>,
        val remoteCounterparts: List<SupabaseCounterpartOverrideRow>,
        val localHistory: List<com.vmtube.app.core.model.WatchHistoryEntry>,
        val localHistoryTombs: Map<String, Long>,
        val localProgress: List<com.vmtube.app.core.model.VideoWatchProgress>,
        val localPlaylists: List<com.vmtube.app.core.model.LocalPlaylistRecord>,
        val localPlaylistTombs: Map<String, Long>,
        val localPlaylistItems: List<com.vmtube.app.core.model.LocalPlaylistItemRecord>,
        val localPlaylistItemTombs: Map<String, Long>,
        val localCounterparts: List<com.vmtube.app.core.model.CounterpartOverride>,
        val localCounterpartTombs: Map<String, Long>
    )

    companion object {
        fun extractTvLoginCode(rawInput: String): String? {
            val trimmed = rawInput.trim()
            if (trimmed.isBlank()) return null
            val candidate = if (trimmed.contains("code=", ignoreCase = true)) {
                Regex("[?&]code=([A-Za-z0-9]+)").find(trimmed)?.groupValues?.getOrNull(1) ?: trimmed
            } else {
                trimmed
            }
            val cleaned = candidate.trim().uppercase().replace(Regex("[^A-Z0-9]"), "")
            return if (Regex("^[A-Z2-9]{6}$").matches(cleaned)) cleaned else null
        }
    }
}
