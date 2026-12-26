package com.vmtube.app.data.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.AppSettings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DiscordOAuthTokens
import com.vmtube.app.core.model.DiscordRpcUiState
import com.vmtube.app.core.util.DiscordActivityPayload
import com.vmtube.app.core.util.DiscordButtonWireFormat
import com.vmtube.app.core.util.DiscordRpcPayloadBuilder
import com.vmtube.app.data.settings.SettingsRepository
import com.vmtube.app.player.PlayerUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.Base64
import kotlin.math.abs

class DiscordRpcManager(
    private val context: Context,
    private val httpClient: OkHttpClient,
    private val settingsRepository: SettingsRepository,
    private val logger: AppLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val syncMutex = Mutex()
    private val random = SecureRandom()

    private val _state = MutableStateFlow(DiscordRpcUiState())
    val state: StateFlow<DiscordRpcUiState> = _state.asStateFlow()

    @Volatile
    private var latestSettings = AppSettings()

    @Volatile
    private var latestPlayerState = PlayerUiState()

    @Volatile
    private var activeContentMode = ContentMode.YOUTUBE

    @Volatile
    private var isAppInForeground = true

    private var observerStarted = false
    private val syncSignal = Channel<Unit>(Channel.CONFLATED)
    @Volatile
    private var pendingForceSync = false
    @Volatile
    private var isHandlingCallback = false
    private var cancelAuthSpinnerJob: Job? = null
    private var headlessSessionToken: String? = null
    private var loadedPersistedSessionToken = false
    @Volatile
    private var lastSentPayload: DiscordActivityPayload? = null
    private var lastSentAtMs: Long = 0L
    private var nextAllowedSendAtMs: Long = 0L
    private var consecutiveFailures: Int = 0
    @Volatile
    private var buttonWireFormat = DiscordButtonWireFormat.STRINGS_WITH_METADATA

    private suspend fun ensurePersistedSessionTokenLoaded() {
        if (!loadedPersistedSessionToken) {
            headlessSessionToken = runCatching { settingsRepository.getDiscordHeadlessSessionToken() }.getOrNull()
            loadedPersistedSessionToken = true
        }
    }

    private suspend fun setHeadlessSessionToken(token: String?) {
        val normalized = token?.takeIf { it.isNotBlank() }
        if (headlessSessionToken == normalized) return
        headlessSessionToken = normalized
        runCatching { settingsRepository.saveDiscordHeadlessSessionToken(normalized) }
    }

    private fun requestSync(force: Boolean = false) {
        if (force) {
            pendingForceSync = true
        }
        syncSignal.trySend(Unit)
    }

    fun startObserving(playerStateFlow: StateFlow<PlayerUiState>) {
        if (observerStarted) return
        observerStarted = true

        scope.launch {
            for (ignored in syncSignal) {
                val force = pendingForceSync
                pendingForceSync = false
                processSyncCycle(force)
            }
        }

        scope.launch {
            settingsRepository.settingsFlow.collect { s ->
                val prevSettings = latestSettings
                latestSettings = s
                _state.update { cur ->
                    cur.copy(
                        isConnected = s.discordConnected,
                        username = s.discordUsername,
                        displayName = s.discordDisplayName,
                        avatarUrl = s.discordAvatarUrl
                    )
                }
                val rpcSettingsChanged =
                    s.discordConnected != prevSettings.discordConnected ||
                    s.discordRpcEnabled != prevSettings.discordRpcEnabled ||
                    s.privateBrowsingEnabled != prevSettings.privateBrowsingEnabled ||
                    s.discordRpcInPrivateMode != prevSettings.discordRpcInPrivateMode ||
                    s.language != prevSettings.language
                if (rpcSettingsChanged || lastSentPayload == null) {
                    requestSync(force = false)
                }
            }
        }

        scope.launch {
            playerStateFlow.collect { p ->
                val prev = latestPlayerState
                val itemChanged = p.currentItem?.id != prev.currentItem?.id
                val playStateChanged = p.isPlaying != prev.isPlaying
                val modeChanged = p.playbackMode != prev.playbackMode
                val thumbChanged = p.displayThumbnailUrl != prev.displayThumbnailUrl
                val albumChanged = p.currentItem?.album != prev.currentItem?.album
                val durationBecameKnown = p.durationMs > 0L && p.durationMs != prev.durationMs
                val counterpartChanged =
                    p.currentItem?.counterpartAudioId != prev.currentItem?.counterpartAudioId ||
                    p.currentItem?.counterpartVideoId != prev.currentItem?.counterpartVideoId
                latestPlayerState = p
                if (itemChanged || playStateChanged || modeChanged || thumbChanged || albumChanged || durationBecameKnown || counterpartChanged) {
                    requestSync(force = true)
                } else {
                    val sent = lastSentPayload
                    if (sent != null && sent.isPlaying != p.isPlaying && System.currentTimeMillis() >= nextAllowedSendAtMs) {
                        requestSync(force = true)
                    } else if (p.isPlaying) {
                        val sentStart = sent?.startTimestampMs
                        if (sentStart != null) {
                            val expectedStart = System.currentTimeMillis() - p.positionMs.coerceAtLeast(0L)
                            if (abs(expectedStart - sentStart) > DiscordRpcPayloadBuilder.DISCORD_SEEK_DRIFT_THRESHOLD_MS) {
                                requestSync(force = false)
                            }
                        }
                    }
                }
            }
        }

        // Keep-alive loop (Discord headless sessions expire after ~20m if not refreshed)
        scope.launch {
            while (isActive) {
                delay(4 * 60 * 1000L)
                requestSync(force = false)
            }
        }
    }

    fun setAppInForeground(inForeground: Boolean) {
        if (inForeground && _state.value.isAuthenticating && !isHandlingCallback) {
            cancelAuthSpinnerJob?.cancel()
            cancelAuthSpinnerJob = scope.launch {
                delay(900L)
                if (!isHandlingCallback) {
                    _state.update { if (it.isAuthenticating) it.copy(isAuthenticating = false) else it }
                }
            }
        }
        if (isAppInForeground == inForeground) return
        isAppInForeground = inForeground
        requestSync(force = true)
    }

    fun setActiveContentMode(mode: ContentMode) {
        if (activeContentMode == mode) return
        activeContentMode = mode
        if (!latestPlayerState.hasActiveSession) {
            requestSync(force = true)
        }
    }

    suspend fun prepareOAuthAuthorizeUrl(): String {
        val verifierBytes = ByteArray(48).also { random.nextBytes(it) }
        val stateBytes = ByteArray(18).also { random.nextBytes(it) }
        val codeVerifier = Base64.getUrlEncoder().withoutPadding().encodeToString(verifierBytes)
        val oauthState = Base64.getUrlEncoder().withoutPadding().encodeToString(stateBytes)
        val challenge = DiscordRpcPayloadBuilder.generatePkceCodeChallenge(codeVerifier)

        settingsRepository.saveDiscordPendingOAuth(codeVerifier, oauthState)

        return DiscordRpcPayloadBuilder.buildAuthorizeUrl(
            clientId = DiscordRpcPayloadBuilder.DISCORD_APPLICATION_ID,
            redirectUri = DiscordRpcPayloadBuilder.DISCORD_REDIRECT_URI,
            state = oauthState,
            codeChallenge = challenge
        )
    }

    fun startOAuthLogin(launcherContext: Context = context) {
        cancelAuthSpinnerJob?.cancel()
        cancelAuthSpinnerJob = null
        scope.launch {
            _state.update { it.copy(isAuthenticating = true, lastError = null) }
            try {
                val verifierBytes = ByteArray(48).also { random.nextBytes(it) }
                val stateBytes = ByteArray(18).also { random.nextBytes(it) }
                val codeVerifier = Base64.getUrlEncoder().withoutPadding().encodeToString(verifierBytes)
                val oauthState = Base64.getUrlEncoder().withoutPadding().encodeToString(stateBytes)
                val challenge = DiscordRpcPayloadBuilder.generatePkceCodeChallenge(codeVerifier)

                settingsRepository.saveDiscordPendingOAuth(codeVerifier, oauthState)

                val redirectUri = DiscordRpcPayloadBuilder.DISCORD_REDIRECT_URI
                val authUrl = DiscordRpcPayloadBuilder.buildAuthorizeUrl(
                    clientId = DiscordRpcPayloadBuilder.DISCORD_APPLICATION_ID,
                    redirectUri = redirectUri,
                    state = oauthState,
                    codeChallenge = challenge
                )

                logger.info("DiscordRPC", "Launching OAuth2 login (redirect_uri=$redirectUri)")
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                withContext(Dispatchers.Main) {
                    launcherContext.startActivity(intent)
                }
            } catch (err: Throwable) {
                logger.warn("DiscordRPC", "Failed to launch OAuth login", err)
                _state.update {
                    it.copy(isAuthenticating = false, lastError = err.message ?: "OAuth launch failed")
                }
            }
        }
    }

    fun handleOAuthCallback(uri: Uri) {
        isHandlingCallback = true
        cancelAuthSpinnerJob?.cancel()
        cancelAuthSpinnerJob = null
        logger.info("DiscordRPC", "Received OAuth callback scheme=${uri.scheme} host=${uri.host} path=${uri.path}")
        scope.launch {
            _state.update { it.copy(isAuthenticating = true, lastError = null) }
            try {
                val error = safeQueryParam(uri, "error")
                if (!error.isNullOrBlank()) {
                    val desc = safeQueryParam(uri, "error_description") ?: error
                    throw IllegalStateException(desc)
                }
                val code = safeQueryParam(uri, "code")?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Missing OAuth authorization code")
                val returnedState = safeQueryParam(uri, "state")?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Missing OAuth state parameter")

                val pending = settingsRepository.consumeDiscordPendingOAuth()
                    ?: throw IllegalStateException("No pending Discord OAuth session")
                val (verifier, expectedState) = pending
                if (returnedState != expectedState) {
                    throw IllegalStateException("Discord OAuth state mismatch")
                }

                val usedRedirect = if (uri.scheme.equals("vmtube", ignoreCase = true)) {
                    DiscordRpcPayloadBuilder.DISCORD_FALLBACK_REDIRECT_URI
                } else {
                    DiscordRpcPayloadBuilder.DISCORD_REDIRECT_URI
                }

                val tokens = exchangeCodeForTokens(
                    code = code,
                    codeVerifier = verifier,
                    redirectUri = usedRedirect
                )
                val user = fetchCurrentUser(tokens.accessToken)

                settingsRepository.saveDiscordSession(
                    accessToken = tokens.accessToken,
                    refreshToken = tokens.refreshToken,
                    expiresAtMs = tokens.expiresAtMs,
                    username = user.username,
                    displayName = user.displayName,
                    avatarUrl = user.avatarUrl
                )

                _state.update {
                    it.copy(
                        isConnected = true,
                        isAuthenticating = false,
                        username = user.username,
                        displayName = user.displayName,
                        avatarUrl = user.avatarUrl,
                        lastError = null
                    )
                }
                logger.info("DiscordRPC", "Connected Discord account: ${user.username}")
                consecutiveFailures = 0
                nextAllowedSendAtMs = 0L
                requestSync(force = true)
            } catch (err: Throwable) {
                logger.warn("DiscordRPC", "OAuth callback failed", err)
                _state.update {
                    it.copy(
                        isAuthenticating = false,
                        lastError = err.message ?: "Discord OAuth error"
                    )
                }
            } finally {
                isHandlingCallback = false
            }
        }
    }

    private fun safeQueryParam(uri: Uri, name: String): String? {
        if (uri.isHierarchical) {
            return runCatching { uri.getQueryParameter(name) }.getOrNull()
        }
        val query = uri.encodedSchemeSpecificPart?.substringAfter('?', "") ?: return null
        if (query.isBlank()) return null
        val charset = Charsets.UTF_8.name()
        for (pair in query.split('&')) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
            val decodedKey = runCatching { URLDecoder.decode(rawKey, charset) }.getOrNull() ?: continue
            if (decodedKey == name) {
                val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
                return runCatching { URLDecoder.decode(rawVal, charset) }.getOrNull()
            }
        }
        return null
    }

    fun disconnect() {
        scope.launch {
            syncMutex.withLock {
                pendingForceSync = false
                syncSignal.tryReceive()
                consecutiveFailures = 0
                nextAllowedSendAtMs = 0L
                ensurePersistedSessionTokenLoaded()
                val tokens = settingsRepository.getDiscordTokens()
                if (tokens != null && !headlessSessionToken.isNullOrBlank()) {
                    deleteRemoteSession(tokens.accessToken, headlessSessionToken)
                }
                setHeadlessSessionToken(null)
                lastSentPayload = null
                lastSentAtMs = 0L
                settingsRepository.clearDiscordSession()
                _state.value = DiscordRpcUiState()
                logger.info("DiscordRPC", "Disconnected Discord account")
            }
        }
    }

    private suspend fun processSyncCycle(initialForce: Boolean) {
        var force = initialForce
        val s = latestSettings
        val p = latestPlayerState
        val shouldPublish = DiscordRpcPayloadBuilder.shouldPublishPresence(
            isConnected = s.discordConnected,
            rpcEnabled = s.discordRpcEnabled,
            privateBrowsing = s.privateBrowsingEnabled,
            rpcInPrivateMode = s.discordRpcInPrivateMode,
            hasActiveSession = p.hasActiveSession,
            isAppInForeground = isAppInForeground
        )
        val preWaitMs = nextAllowedSendAtMs - System.currentTimeMillis()
        val waitMs = if (preWaitMs > 0L) preWaitMs else 250L
        if (shouldPublish) {
            delay(waitMs)
            syncSignal.tryReceive()
            if (pendingForceSync) {
                force = true
                pendingForceSync = false
            }
        }
        syncPresenceInternal(force = force)
    }

    private suspend fun syncPresenceInternal(force: Boolean) {
        syncMutex.withLock {
            ensurePersistedSessionTokenLoaded()
            val s = latestSettings
            val p = latestPlayerState
            val shouldPublish = DiscordRpcPayloadBuilder.shouldPublishPresence(
                isConnected = s.discordConnected,
                rpcEnabled = s.discordRpcEnabled,
                privateBrowsing = s.privateBrowsingEnabled,
                rpcInPrivateMode = s.discordRpcInPrivateMode,
                hasActiveSession = p.hasActiveSession,
                isAppInForeground = isAppInForeground
            )

            if (!shouldPublish) {
                consecutiveFailures = 0
                if (headlessSessionToken != null || lastSentPayload != null) {
                    var tok = ensureValidAccessToken()
                    if (tok != null && !headlessSessionToken.isNullOrBlank()) {
                        val delRes = deleteRemoteSession(tok.accessToken, headlessSessionToken)
                        if (delRes == DeleteResult.Unauthorized) {
                            tok = refreshAccessToken(tok)
                            if (tok != null) {
                                deleteRemoteSession(tok.accessToken, headlessSessionToken)
                            }
                        }
                    }
                    setHeadlessSessionToken(null)
                    lastSentPayload = null
                    lastSentAtMs = 0L
                }
                _state.update {
                    it.copy(
                        isPresenceActive = false,
                        activeSummary = null
                    )
                }
                return@withLock
            }

            val nowMs = System.currentTimeMillis()
            val payload = DiscordRpcPayloadBuilder.buildActivityPayload(
                currentItem = p.currentItem,
                displayThumbnailUrl = p.displayThumbnailUrl,
                playbackMode = p.playbackMode,
                isPlaying = p.isPlaying,
                positionMs = p.positionMs,
                durationMs = p.durationMs,
                contentMode = activeContentMode,
                language = s.language,
                nowMs = nowMs
            )

            if (!DiscordRpcPayloadBuilder.shouldResendUpdate(
                    previous = lastSentPayload,
                    previousSentAtMs = lastSentAtMs,
                    next = payload,
                    nowMs = nowMs
                )
            ) {
                return@withLock
            }

            var activeTokens = ensureValidAccessToken() ?: run {
                _state.update { it.copy(isPresenceActive = false, activeSummary = null) }
                return@withLock
            }

            val shouldRecreate = DiscordRpcPayloadBuilder.shouldRecreateHeadlessSession(
                previous = lastSentPayload,
                next = payload,
                activeSessionToken = headlessSessionToken
            )
            if (shouldRecreate) {
                var delRes = deleteRemoteSession(activeTokens.accessToken, headlessSessionToken)
                if (delRes == DeleteResult.Unauthorized) {
                    val refreshed = refreshAccessToken(activeTokens)
                    if (refreshed != null) {
                        activeTokens = refreshed
                        delRes = deleteRemoteSession(activeTokens.accessToken, headlessSessionToken)
                    }
                }
                if (delRes is DeleteResult.RateLimited) {
                    nextAllowedSendAtMs = System.currentTimeMillis() + delRes.retryAfterMs.coerceIn(1_500L, 60_000L)
                    requestSync(force = true)
                    return@withLock
                }
                setHeadlessSessionToken(null)
                if (delRes == DeleteResult.Deleted) {
                    delay(150L)
                }
            }

            val (resolvedResult, updatedTokens) = sendWithAuthAndButtonFallback(activeTokens, payload)
            activeTokens = updatedTokens

            when (resolvedResult) {
                is SendResult.Ok -> {
                    consecutiveFailures = 0
                    nextAllowedSendAtMs =
                        System.currentTimeMillis() + DiscordRpcPayloadBuilder.DISCORD_MIN_SEND_SPACING_MS
                    lastSentPayload = payload
                    lastSentAtMs = nowMs
                    if (!resolvedResult.newToken.isNullOrBlank()) {
                        setHeadlessSessionToken(resolvedResult.newToken)
                    }
                    val rotatedToken = !resolvedResult.previousToken.isNullOrBlank() &&
                        !resolvedResult.newToken.isNullOrBlank() &&
                        resolvedResult.newToken != resolvedResult.previousToken
                    val activeBtnCount = if (buttonWireFormat == DiscordButtonWireFormat.NONE) 0 else payload.buttons.size
                    logger.info(
                        "DiscordRPC",
                        "Published RPC (playing=${payload.isPlaying}, type=${payload.type}, timestamps=${payload.startTimestampMs != null}, recreated=$shouldRecreate, rotatedToken=$rotatedToken, buttons=$activeBtnCount, btnFmt=$buttonWireFormat): ${payload.details} — ${payload.state}"
                    )
                    _state.update {
                        it.copy(
                            isPresenceActive = true,
                            activeSummary = "${payload.details} — ${payload.state}",
                            lastError = null
                        )
                    }
                }
                is SendResult.RateLimited -> {
                    val retryMs = resolvedResult.retryAfterMs.coerceIn(1_500L, 60_000L)
                    nextAllowedSendAtMs = System.currentTimeMillis() + retryMs
                    requestSync(force = true)
                }
                is SendResult.BadRequest,
                SendResult.Failed,
                SendResult.Unauthorized,
                SendResult.StaleSession -> {
                    consecutiveFailures = (consecutiveFailures + 1).coerceAtMost(5)
                    val backoffMs = when (consecutiveFailures) {
                        1 -> 5_000L
                        2 -> 15_000L
                        3 -> 30_000L
                        else -> 60_000L
                    }
                    nextAllowedSendAtMs = System.currentTimeMillis() + backoffMs
                    _state.update { it.copy(isPresenceActive = false) }
                    if (consecutiveFailures <= 3) {
                        requestSync(force = true)
                    }
                }
            }
        }
    }

    private suspend fun sendWithAuthAndButtonFallback(
        initialTokens: DiscordOAuthTokens,
        payload: DiscordActivityPayload
    ): Pair<SendResult, DiscordOAuthTokens> {
        var tokens = initialTokens
        var didRefresh = false
        var didClearStale = false
        repeat(6) {
            when (val res = sendHeadlessSession(tokens.accessToken, payload, buttonWireFormat)) {
                SendResult.Unauthorized -> {
                    if (didRefresh) return SendResult.Failed to tokens
                    didRefresh = true
                    val refreshed = refreshAccessToken(tokens) ?: return SendResult.Failed to tokens
                    tokens = refreshed
                }
                SendResult.StaleSession -> {
                    if (didClearStale) return SendResult.Failed to tokens
                    didClearStale = true
                    setHeadlessSessionToken(null)
                }
                is SendResult.BadRequest -> {
                    if (payload.buttons.isNotEmpty() && buttonWireFormat == DiscordButtonWireFormat.STRINGS_WITH_METADATA) {
                        buttonWireFormat = DiscordButtonWireFormat.OBJECT_ARRAY
                        logger.info("DiscordRPC", "Retrying headless session with buttonFormat=$buttonWireFormat")
                    } else if (payload.buttons.isNotEmpty() && buttonWireFormat == DiscordButtonWireFormat.OBJECT_ARRAY) {
                        buttonWireFormat = DiscordButtonWireFormat.NONE
                        logger.warn("DiscordRPC", "Discord rejected RPC buttons on headless session; falling back without buttons")
                    } else {
                        _state.update { it.copy(lastError = "Discord RPC HTTP 400") }
                        return SendResult.Failed to tokens
                    }
                }
                else -> return res to tokens
            }
        }
        return SendResult.Failed to tokens
    }

    private suspend fun ensureValidAccessToken(): DiscordOAuthTokens? {
        val cur = settingsRepository.getDiscordTokens() ?: return null
        val nearExpiry = cur.expiresAtMs > 0L && System.currentTimeMillis() >= (cur.expiresAtMs - 120_000L)
        if (!nearExpiry) return cur
        return refreshAccessToken(cur) ?: cur
    }

    private suspend fun refreshAccessToken(current: DiscordOAuthTokens): DiscordOAuthTokens? {
        val refresh = current.refreshToken?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            val form = FormBody.Builder()
                .add("client_id", DiscordRpcPayloadBuilder.DISCORD_APPLICATION_ID)
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
                .build()
            val req = Request.Builder()
                .url("https://discord.com/api/v10/oauth2/token")
                .post(form)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    logger.warn("DiscordRPC", "Token refresh failed HTTP ${resp.code}")
                    if (resp.code == 400 || resp.code == 401) {
                        settingsRepository.clearDiscordSession()
                    }
                    return null
                }
                val parsed = parseTokenResponse(raw, fallbackRefresh = refresh)
                settingsRepository.updateDiscordTokens(
                    accessToken = parsed.accessToken,
                    refreshToken = parsed.refreshToken,
                    expiresAtMs = parsed.expiresAtMs
                )
                parsed
            }
        }.onFailure {
            logger.warn("DiscordRPC", "Token refresh error", it)
        }.getOrNull()
    }

    private fun exchangeCodeForTokens(
        code: String,
        codeVerifier: String,
        redirectUri: String
    ): DiscordOAuthTokens {
        val form = FormBody.Builder()
            .add("client_id", DiscordRpcPayloadBuilder.DISCORD_APPLICATION_ID)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", redirectUri)
            .add("code_verifier", codeVerifier)
            .build()
        val req = Request.Builder()
            .url("https://discord.com/api/v10/oauth2/token")
            .post(form)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Discord token HTTP ${resp.code}: ${raw.take(180)}")
            }
            return parseTokenResponse(raw, fallbackRefresh = null)
        }
    }

    private fun parseTokenResponse(raw: String, fallbackRefresh: String?): DiscordOAuthTokens {
        val obj = json.parseToJsonElement(raw) as? JsonObject
            ?: throw IllegalStateException("Invalid Discord token response")
        val access = obj["access_token"]?.strOrNull()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Missing access_token in Discord response")
        val refresh = obj["refresh_token"]?.strOrNull()?.takeIf { it.isNotBlank() } ?: fallbackRefresh
        val expiresIn = obj["expires_in"]?.longOrNull() ?: 604_800L
        return DiscordOAuthTokens(
            accessToken = access,
            refreshToken = refresh,
            expiresAtMs = System.currentTimeMillis() + (expiresIn * 1000L)
        )
    }

    private data class DiscordUserProfile(
        val username: String,
        val displayName: String,
        val avatarUrl: String?
    )

    private fun fetchCurrentUser(accessToken: String): DiscordUserProfile {
        val req = Request.Builder()
            .url("https://discord.com/api/v10/users/@me")
            .header("Authorization", "Bearer $accessToken")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Discord profile HTTP ${resp.code}")
            }
            val obj = json.parseToJsonElement(raw) as? JsonObject
                ?: throw IllegalStateException("Invalid Discord profile response")
            val id = obj["id"]?.strOrNull().orEmpty()
            val username = obj["username"]?.strOrNull()?.takeIf { it.isNotBlank() } ?: "Discord"
            val globalName = obj["global_name"]?.strOrNull()?.takeIf { it.isNotBlank() } ?: username
            val avatar = obj["avatar"]?.strOrNull()?.takeIf { it.isNotBlank() }
            val avatarUrl = if (id.isNotBlank() && avatar != null) {
                val ext = if (avatar.startsWith("a_")) "gif" else "png"
                "https://cdn.discordapp.com/avatars/$id/$avatar.$ext?size=256"
            } else {
                null
            }
            return DiscordUserProfile(
                username = username,
                displayName = globalName,
                avatarUrl = avatarUrl
            )
        }
    }

    private sealed interface SendResult {
        data class Ok(val newToken: String?, val previousToken: String?) : SendResult
        data object Unauthorized : SendResult
        data object StaleSession : SendResult
        data class RateLimited(val retryAfterMs: Long) : SendResult
        data class BadRequest(val body: String) : SendResult
        data object Failed : SendResult
    }

    private sealed interface DeleteResult {
        data object Deleted : DeleteResult
        data object Unauthorized : DeleteResult
        data class RateLimited(val retryAfterMs: Long) : DeleteResult
        data object Failed : DeleteResult
    }

    private fun sendHeadlessSession(
        accessToken: String,
        payload: DiscordActivityPayload,
        format: DiscordButtonWireFormat = buttonWireFormat
    ): SendResult {
        val currentToken = headlessSessionToken
        val bodyJson = DiscordRpcPayloadBuilder.buildHeadlessSessionRequestJson(
            payload = payload,
            sessionToken = currentToken,
            buttonWireFormat = format
        )

        val req = Request.Builder()
            .url("https://discord.com/api/v10/users/@me/headless-sessions")
            .header("Authorization", "Bearer $accessToken")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                when {
                    resp.isSuccessful -> {
                        val obj = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
                        val newToken = obj?.get("token")?.strOrNull()?.takeIf { it.isNotBlank() }
                        SendResult.Ok(newToken = newToken, previousToken = currentToken)
                    }
                    resp.code == 400 -> {
                        logger.warn("DiscordRPC", "Headless session HTTP 400 (buttonFormat=$format): ${raw.take(800)}")
                        SendResult.BadRequest(raw)
                    }
                    resp.code == 401 -> SendResult.Unauthorized
                    resp.code == 404 && !currentToken.isNullOrBlank() -> SendResult.StaleSession
                    resp.code == 429 -> {
                        val retrySec = runCatching {
                            (json.parseToJsonElement(raw) as? JsonObject)?.get("retry_after")?.doubleOrNull()
                        }.getOrNull() ?: 5.0
                        val retryAfterMs = ((retrySec * 1000.0).toLong() + 500L).coerceAtLeast(1_500L)
                        logger.warn("DiscordRPC", "Headless session HTTP 429: retry in ${retryAfterMs}ms")
                        SendResult.RateLimited(retryAfterMs)
                    }
                    else -> {
                        logger.warn("DiscordRPC", "Headless session HTTP ${resp.code}: ${raw.take(800)}")
                        _state.update { it.copy(lastError = "Discord RPC HTTP ${resp.code}") }
                        SendResult.Failed
                    }
                }
            }
        }.onFailure {
            logger.warn("DiscordRPC", "Failed to publish headless session", it)
        }.getOrDefault(SendResult.Failed)
    }

    private fun deleteRemoteSession(accessToken: String, token: String?): DeleteResult {
        if (token.isNullOrBlank()) return DeleteResult.Deleted
        val bodyJson = buildJsonObject { put("token", token) }
        val req = Request.Builder()
            .url("https://discord.com/api/v10/users/@me/headless-sessions/delete")
            .header("Authorization", "Bearer $accessToken")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                when {
                    resp.isSuccessful || resp.code == 404 -> {
                        logger.info("DiscordRPC", "Deleted remote headless session (HTTP ${resp.code})")
                        DeleteResult.Deleted
                    }
                    resp.code == 401 -> DeleteResult.Unauthorized
                    resp.code == 429 -> {
                        val retrySec = runCatching {
                            (json.parseToJsonElement(raw) as? JsonObject)?.get("retry_after")?.doubleOrNull()
                        }.getOrNull() ?: 5.0
                        val retryAfterMs = ((retrySec * 1000.0).toLong() + 500L).coerceAtLeast(1_500L)
                        logger.warn("DiscordRPC", "Delete headless session HTTP 429: retry in ${retryAfterMs}ms")
                        DeleteResult.RateLimited(retryAfterMs)
                    }
                    else -> {
                        logger.warn("DiscordRPC", "Delete headless session HTTP ${resp.code}: ${raw.take(400)}")
                        DeleteResult.Failed
                    }
                }
            }
        }.onFailure {
            logger.warn("DiscordRPC", "Failed to delete headless session", it)
        }.getOrDefault(DeleteResult.Failed)
    }

    private fun JsonElement.strOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonElement.longOrNull(): Long? = (this as? JsonPrimitive)?.longOrNull
    private fun JsonElement.doubleOrNull(): Double? = (this as? JsonPrimitive)?.doubleOrNull
}
