package com.vmtube.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vmtube.app.core.model.AppSettings
import com.vmtube.app.core.model.AudioFormat
import com.vmtube.app.core.model.AppColorTheme
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DiscordOAuthTokens
import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.HistorySyncMode
import com.vmtube.app.core.model.RecommendationMode
import com.vmtube.app.core.model.SavedPlaybackSession
import com.vmtube.app.core.model.SponsorBlockCategory
import com.vmtube.app.core.model.SponsorBlockSkipMode
import com.vmtube.app.core.model.ThemePreference
import com.vmtube.app.core.model.VMTubeAccountSession
import com.vmtube.app.core.model.VMTubePortableSettingsPayload
import com.vmtube.app.core.model.VideoContainer
import com.vmtube.app.core.util.PlaybackTransitionEngine
import com.vmtube.app.core.util.YouTubeCookieSanitizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "vmtube_settings")

class SettingsRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private val _portableSettingsDirtyTick = MutableStateFlow(0L)
    val portableSettingsDirtyTick: StateFlow<Long> = _portableSettingsDirtyTick.asStateFlow()

    private val _playbackSessionDirtyTick = MutableStateFlow(0L)
    val playbackSessionDirtyTick: StateFlow<Long> = _playbackSessionDirtyTick.asStateFlow()

    private fun touchPortableSettings(prefs: MutablePreferences, now: Long = System.currentTimeMillis()) {
        prefs[Keys.VMTUBE_SETTINGS_UPDATED_AT] = now
        _portableSettingsDirtyTick.value = _portableSettingsDirtyTick.value + 1L
    }

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME = stringPreferencesKey("theme")
        val COLOR_THEME = stringPreferencesKey("color_theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ADAPTIVE_THEME_ENABLED = booleanPreferencesKey("adaptive_theme_enabled")
        val ANIMATED_PLAYER_BACKGROUND = booleanPreferencesKey("animated_player_background")
        val LAST_CONTENT_MODE = stringPreferencesKey("last_content_mode")

        val DOWNLOAD_TREE_URI = stringPreferencesKey("download_tree_uri")
        val DOWNLOAD_FOLDER_NAME = stringPreferencesKey("download_folder_name")
        val ASK_DOWNLOAD_LOCATION = booleanPreferencesKey("ask_download_location")
        val ASK_FORMAT_QUALITY = booleanPreferencesKey("ask_format_quality")
        val PROTECTED_AUDIO_DOWNLOADS = booleanPreferencesKey("protected_audio_downloads")
        val PROTECTED_VIDEO_DOWNLOADS = booleanPreferencesKey("protected_video_downloads")

        val DEFAULT_DOWNLOAD_MODE = stringPreferencesKey("default_download_mode")
        val DEFAULT_VIDEO_CONTAINER = stringPreferencesKey("default_video_container")
        val DEFAULT_VIDEO_QUALITY = intPreferencesKey("default_video_quality")
        val DEFAULT_AUDIO_FORMAT = stringPreferencesKey("default_audio_format")
        val DEFAULT_AUDIO_BITRATE = stringPreferencesKey("default_audio_bitrate")

        val DEFAULT_EMBED_METADATA = booleanPreferencesKey("default_embed_metadata")
        val DEFAULT_EMBED_THUMBNAIL = booleanPreferencesKey("default_embed_thumbnail")
        val DEFAULT_EMBED_SUBS = booleanPreferencesKey("default_embed_subs")
        val DEFAULT_DOWNLOAD_LYRICS = booleanPreferencesKey("default_download_lyrics")

        val MAX_CONCURRENT_DOWNLOADS = intPreferencesKey("max_concurrent_downloads")
        val CONCURRENT_FRAGMENTS = intPreferencesKey("concurrent_fragments")
        val PREVIEW_VIDEO_QUALITY = stringPreferencesKey("preview_video_quality")
        val PREVIEW_AUDIO_QUALITY = stringPreferencesKey("preview_audio_quality")
        val PRELOAD_NEXT_SECONDS = intPreferencesKey("preload_next_seconds")
        val CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")

        val SPONSORBLOCK_ENABLED = booleanPreferencesKey("sponsorblock_enabled")
        val SPONSORBLOCK_SKIP_MODE = stringPreferencesKey("sponsorblock_skip_mode")
        val SPONSORBLOCK_CATEGORIES = stringPreferencesKey("sponsorblock_categories")
        val SPONSORBLOCK_ACCURATE_CUT = booleanPreferencesKey("sponsorblock_accurate_cut")

        val GOOGLE_COOKIE_HEADER = stringPreferencesKey("google_cookie_header")
        val GOOGLE_ACCOUNT_NAME = stringPreferencesKey("google_account_name")
        val GOOGLE_ACCOUNT_EMAIL = stringPreferencesKey("google_account_email")
        val GOOGLE_ACCOUNT_AVATAR = stringPreferencesKey("google_account_avatar")
        val HISTORY_SYNC_MODE = stringPreferencesKey("history_sync_mode")
        val HAS_CHOSEN_HISTORY_SYNC_MODE = booleanPreferencesKey("has_chosen_history_sync_mode")
        val RECOMMENDATION_MODE = stringPreferencesKey("recommendation_mode")
        val AUTOPLAY_ENABLED = booleanPreferencesKey("autoplay_enabled")
        val MUSIXMATCH_API_KEY = stringPreferencesKey("musixmatch_api_key")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val UPDATE_SOURCE_URL = stringPreferencesKey("update_source_url")
        val IGNORED_UPDATE_VERSION = stringPreferencesKey("ignored_update_version")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        val LAST_PLAYBACK_SESSION = stringPreferencesKey("last_playback_session")

        val ALLOW_MOBILE_DATA_DOWNLOADS = booleanPreferencesKey("allow_mobile_data_downloads")
        val PRIVATE_BROWSING_ENABLED = booleanPreferencesKey("private_browsing_enabled")
        val DISCORD_RPC_ENABLED = booleanPreferencesKey("discord_rpc_enabled")
        val DISCORD_RPC_IN_PRIVATE_MODE = booleanPreferencesKey("discord_rpc_in_private_mode")
        val DISCORD_ACCESS_TOKEN = stringPreferencesKey("discord_access_token")
        val DISCORD_REFRESH_TOKEN = stringPreferencesKey("discord_refresh_token")
        val DISCORD_TOKEN_EXPIRES_AT = longPreferencesKey("discord_token_expires_at")
        val DISCORD_USERNAME = stringPreferencesKey("discord_username")
        val DISCORD_DISPLAY_NAME = stringPreferencesKey("discord_display_name")
        val DISCORD_AVATAR_URL = stringPreferencesKey("discord_avatar_url")
        val DISCORD_PENDING_PKCE_VERIFIER = stringPreferencesKey("discord_pending_pkce_verifier")
        val DISCORD_PENDING_OAUTH_STATE = stringPreferencesKey("discord_pending_oauth_state")
        val DISCORD_HEADLESS_SESSION_TOKEN = stringPreferencesKey("discord_headless_session_token")

        val VMTUBE_ACCOUNT_SESSION = stringPreferencesKey("vmtube_account_session")
        val VMTUBE_DEVICE_ID = stringPreferencesKey("vmtube_device_id")
        val VMTUBE_SYNC_PLAYBACK_SESSION_ENABLED = booleanPreferencesKey("vmtube_sync_playback_session_enabled")
        val VMTUBE_LAST_SYNCED_AT = longPreferencesKey("vmtube_last_synced_at")
        val VMTUBE_SETTINGS_UPDATED_AT = longPreferencesKey("vmtube_settings_updated_at")
        val VMTUBE_RECENT_SEARCHES_UPDATED_AT = longPreferencesKey("vmtube_recent_searches_updated_at")
        val VMTUBE_HISTORY_CLEARED_AT = longPreferencesKey("vmtube_history_cleared_at")
        val TV_REMOTE_CONTROL_ENABLED = booleanPreferencesKey("tv_remote_control_enabled")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val defaultCats = setOf(SponsorBlockCategory.SPONSOR, SponsorBlockCategory.MUSIC_OFFTOPIC)
        val rawCats = prefs[Keys.SPONSORBLOCK_CATEGORIES]
        val categories = if (rawCats == null) {
            defaultCats
        } else {
            rawCats.split(",")
                .mapNotNull { SponsorBlockCategory.fromWireKey(it) }
                .toSet()
        }

        val recent = prefs[Keys.RECENT_SEARCHES]?.let { raw ->
            runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()

        AppSettings(
            language = prefs[Keys.LANGUAGE] ?: "fr",
            theme = prefs[Keys.THEME]?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() }
                ?: ThemePreference.SYSTEM,
            colorTheme = prefs[Keys.COLOR_THEME]?.let { runCatching { AppColorTheme.valueOf(it) }.getOrNull() }
                ?: AppColorTheme.CRIMSON_PULSE,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            adaptiveThemeEnabled = prefs[Keys.ADAPTIVE_THEME_ENABLED] ?: false,
            animatedPlayerBackground = prefs[Keys.ANIMATED_PLAYER_BACKGROUND] ?: true,
            lastContentMode = prefs[Keys.LAST_CONTENT_MODE]?.let {
                runCatching { ContentMode.valueOf(it) }.getOrNull()
            } ?: ContentMode.YOUTUBE,
            downloadTreeUri = prefs[Keys.DOWNLOAD_TREE_URI]?.takeIf { it.isNotBlank() },
            downloadFolderName = prefs[Keys.DOWNLOAD_FOLDER_NAME] ?: "Downloads/VMTube",
            askDownloadLocation = prefs[Keys.ASK_DOWNLOAD_LOCATION] ?: true,
            askFormatQuality = prefs[Keys.ASK_FORMAT_QUALITY] ?: true,
            protectedAudioDownloads = prefs[Keys.PROTECTED_AUDIO_DOWNLOADS] ?: false,
            protectedVideoDownloads = prefs[Keys.PROTECTED_VIDEO_DOWNLOADS] ?: false,
            defaultDownloadMode = prefs[Keys.DEFAULT_DOWNLOAD_MODE]?.let {
                runCatching { DownloadMode.valueOf(it) }.getOrNull()
            } ?: DownloadMode.VIDEO,
            defaultVideoContainer = VideoContainer.fromExt(prefs[Keys.DEFAULT_VIDEO_CONTAINER]),
            defaultVideoQuality = prefs[Keys.DEFAULT_VIDEO_QUALITY] ?: 1080,
            defaultAudioFormat = AudioFormat.fromExt(prefs[Keys.DEFAULT_AUDIO_FORMAT]),
            defaultAudioBitrate = prefs[Keys.DEFAULT_AUDIO_BITRATE] ?: "320",
            defaultEmbedMetadata = prefs[Keys.DEFAULT_EMBED_METADATA] ?: true,
            defaultEmbedThumbnail = prefs[Keys.DEFAULT_EMBED_THUMBNAIL] ?: true,
            defaultEmbedSubs = prefs[Keys.DEFAULT_EMBED_SUBS] ?: false,
            defaultDownloadLyrics = prefs[Keys.DEFAULT_DOWNLOAD_LYRICS] ?: true,
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT_DOWNLOADS] ?: 2).coerceIn(1, 3),
            concurrentFragments = (prefs[Keys.CONCURRENT_FRAGMENTS] ?: 4).coerceIn(1, 16),
            previewVideoQuality = prefs[Keys.PREVIEW_VIDEO_QUALITY] ?: "best",
            previewAudioQuality = prefs[Keys.PREVIEW_AUDIO_QUALITY] ?: "best",
            preloadNextSeconds = PlaybackTransitionEngine.normalizePreloadSeconds(
                prefs[Keys.PRELOAD_NEXT_SECONDS] ?: AppSettings.DEFAULT_PRELOAD_SECONDS
            ),
            crossfadeSeconds = PlaybackTransitionEngine.normalizeCrossfadeSeconds(
                prefs[Keys.CROSSFADE_SECONDS] ?: AppSettings.DEFAULT_CROSSFADE_SECONDS
            ),
            sponsorBlockEnabled = prefs[Keys.SPONSORBLOCK_ENABLED] ?: false,
            sponsorBlockSkipMode = prefs[Keys.SPONSORBLOCK_SKIP_MODE]?.let {
                runCatching { SponsorBlockSkipMode.valueOf(it) }.getOrNull()
            } ?: SponsorBlockSkipMode.AUTO,
            sponsorBlockCategories = categories,
            sponsorBlockAccurateCut = prefs[Keys.SPONSORBLOCK_ACCURATE_CUT] ?: false,
            googleCookieHeader = prefs[Keys.GOOGLE_COOKIE_HEADER]?.takeIf { it.isNotBlank() },
            googleAccountName = prefs[Keys.GOOGLE_ACCOUNT_NAME]?.takeIf { it.isNotBlank() },
            googleAccountEmail = prefs[Keys.GOOGLE_ACCOUNT_EMAIL]?.takeIf { it.isNotBlank() },
            googleAccountAvatarUrl = prefs[Keys.GOOGLE_ACCOUNT_AVATAR]?.takeIf { it.isNotBlank() },
            historySyncMode = prefs[Keys.HISTORY_SYNC_MODE]?.let {
                runCatching { HistorySyncMode.valueOf(it) }.getOrNull()
            } ?: HistorySyncMode.BOTH,
            hasChosenHistorySyncMode = prefs[Keys.HAS_CHOSEN_HISTORY_SYNC_MODE] ?: false,
            recommendationMode = prefs[Keys.RECOMMENDATION_MODE]?.let {
                runCatching { RecommendationMode.valueOf(it) }.getOrNull()
            } ?: RecommendationMode.BOTH,
            autoplayEnabled = prefs[Keys.AUTOPLAY_ENABLED] ?: true,
            musixmatchApiKey = prefs[Keys.MUSIXMATCH_API_KEY]?.takeIf { it.isNotBlank() },
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            updateSourceUrl = prefs[Keys.UPDATE_SOURCE_URL]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_UPDATE_SOURCE_URL,
            ignoredUpdateVersion = prefs[Keys.IGNORED_UPDATE_VERSION]?.takeIf { it.isNotBlank() },
            recentSearches = recent,
            allowMobileDataDownloads = prefs[Keys.ALLOW_MOBILE_DATA_DOWNLOADS] ?: false,
            privateBrowsingEnabled = prefs[Keys.PRIVATE_BROWSING_ENABLED] ?: false,
            discordRpcEnabled = prefs[Keys.DISCORD_RPC_ENABLED] ?: true,
            discordRpcInPrivateMode = prefs[Keys.DISCORD_RPC_IN_PRIVATE_MODE] ?: false,
            discordConnected = !prefs[Keys.DISCORD_ACCESS_TOKEN].isNullOrBlank(),
            discordUsername = prefs[Keys.DISCORD_USERNAME]?.takeIf { it.isNotBlank() },
            discordDisplayName = prefs[Keys.DISCORD_DISPLAY_NAME]?.takeIf { it.isNotBlank() },
            discordAvatarUrl = prefs[Keys.DISCORD_AVATAR_URL]?.takeIf { it.isNotBlank() },
            tvRemoteControlEnabled = prefs[Keys.TV_REMOTE_CONTROL_ENABLED] ?: true
        )
    }

    suspend fun current(): AppSettings = settingsFlow.first()

    suspend fun setLanguage(language: String) {
        context.dataStore.edit {
            it[Keys.LANGUAGE] = language
            touchPortableSettings(it)
        }
    }

    suspend fun setTheme(theme: ThemePreference) {
        context.dataStore.edit {
            it[Keys.THEME] = theme.name
            touchPortableSettings(it)
        }
    }

    suspend fun setColorTheme(theme: AppColorTheme) {
        context.dataStore.edit {
            it[Keys.COLOR_THEME] = theme.name
            it[Keys.DYNAMIC_COLOR] = false
            it[Keys.ADAPTIVE_THEME_ENABLED] = false
            touchPortableSettings(it)
        }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.DYNAMIC_COLOR] = enabled
            if (enabled) {
                it[Keys.ADAPTIVE_THEME_ENABLED] = false
            }
            touchPortableSettings(it)
        }
    }

    suspend fun setAdaptiveThemeEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.ADAPTIVE_THEME_ENABLED] = enabled
            if (enabled) {
                it[Keys.DYNAMIC_COLOR] = false
            }
            touchPortableSettings(it)
        }
    }

    suspend fun setAnimatedPlayerBackground(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.ANIMATED_PLAYER_BACKGROUND] = enabled
            touchPortableSettings(it)
        }
    }

    suspend fun setProtectedAudioDownloads(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PROTECTED_AUDIO_DOWNLOADS] = enabled }
    }

    suspend fun setProtectedVideoDownloads(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PROTECTED_VIDEO_DOWNLOADS] = enabled }
    }

    suspend fun setLastContentMode(mode: ContentMode) {
        context.dataStore.edit { it[Keys.LAST_CONTENT_MODE] = mode.name }
    }

    suspend fun setDownloadLocation(treeUri: String?, folderName: String) {
        context.dataStore.edit {
            if (treeUri.isNullOrBlank()) {
                it.remove(Keys.DOWNLOAD_TREE_URI)
            } else {
                it[Keys.DOWNLOAD_TREE_URI] = treeUri
            }
            it[Keys.DOWNLOAD_FOLDER_NAME] = folderName
        }
    }

    suspend fun setAskDownloadLocation(ask: Boolean) {
        context.dataStore.edit { it[Keys.ASK_DOWNLOAD_LOCATION] = ask }
    }

    suspend fun setAskFormatQuality(ask: Boolean) {
        context.dataStore.edit { it[Keys.ASK_FORMAT_QUALITY] = ask }
    }

    suspend fun saveDefaultFormats(
        mode: DownloadMode,
        videoContainer: VideoContainer,
        videoQuality: Int,
        audioFormat: AudioFormat,
        audioBitrate: String,
        embedMetadata: Boolean,
        embedThumbnail: Boolean,
        embedSubs: Boolean,
        downloadLyrics: Boolean = true
    ) {
        context.dataStore.edit {
            it[Keys.DEFAULT_DOWNLOAD_MODE] = mode.name
            it[Keys.DEFAULT_VIDEO_CONTAINER] = videoContainer.ext
            it[Keys.DEFAULT_VIDEO_QUALITY] = videoQuality
            it[Keys.DEFAULT_AUDIO_FORMAT] = audioFormat.ext
            it[Keys.DEFAULT_AUDIO_BITRATE] = audioBitrate
            it[Keys.DEFAULT_EMBED_METADATA] = embedMetadata
            it[Keys.DEFAULT_EMBED_THUMBNAIL] = embedThumbnail
            it[Keys.DEFAULT_EMBED_SUBS] = embedSubs
            it[Keys.DEFAULT_DOWNLOAD_LYRICS] = downloadLyrics
        }
    }

    suspend fun setDefaultDownloadLyrics(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DEFAULT_DOWNLOAD_LYRICS] = enabled }
    }

    suspend fun setMaxConcurrentDownloads(value: Int) {
        context.dataStore.edit { it[Keys.MAX_CONCURRENT_DOWNLOADS] = value.coerceIn(1, 3) }
    }

    suspend fun setConcurrentFragments(value: Int) {
        context.dataStore.edit { it[Keys.CONCURRENT_FRAGMENTS] = value.coerceIn(1, 16) }
    }

    suspend fun setPreviewVideoQuality(value: String) {
        context.dataStore.edit {
            it[Keys.PREVIEW_VIDEO_QUALITY] = value
            touchPortableSettings(it)
        }
    }

    suspend fun setPreviewAudioQuality(value: String) {
        context.dataStore.edit {
            it[Keys.PREVIEW_AUDIO_QUALITY] = value
            touchPortableSettings(it)
        }
    }

    suspend fun setPreloadNextSeconds(seconds: Int) {
        val normalized = PlaybackTransitionEngine.normalizePreloadSeconds(seconds)
        context.dataStore.edit {
            it[Keys.PRELOAD_NEXT_SECONDS] = normalized
            touchPortableSettings(it)
        }
    }

    suspend fun setCrossfadeSeconds(seconds: Int) {
        val normalized = PlaybackTransitionEngine.normalizeCrossfadeSeconds(seconds)
        context.dataStore.edit {
            it[Keys.CROSSFADE_SECONDS] = normalized
            touchPortableSettings(it)
        }
    }

    suspend fun setSponsorBlockEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.SPONSORBLOCK_ENABLED] = enabled
            touchPortableSettings(it)
        }
    }

    suspend fun setSponsorBlockSkipMode(mode: SponsorBlockSkipMode) {
        context.dataStore.edit {
            it[Keys.SPONSORBLOCK_SKIP_MODE] = mode.name
            touchPortableSettings(it)
        }
    }

    suspend fun setSponsorBlockAccurateCut(accurate: Boolean) {
        context.dataStore.edit {
            it[Keys.SPONSORBLOCK_ACCURATE_CUT] = accurate
            touchPortableSettings(it)
        }
    }

    suspend fun toggleSponsorBlockCategory(category: SponsorBlockCategory) {
        context.dataStore.edit { prefs ->
            val currentRaw = prefs[Keys.SPONSORBLOCK_CATEGORIES]
            val current = if (currentRaw == null) {
                mutableSetOf(SponsorBlockCategory.SPONSOR, SponsorBlockCategory.MUSIC_OFFTOPIC)
            } else {
                currentRaw.split(",").mapNotNull { SponsorBlockCategory.fromWireKey(it) }.toMutableSet()
            }
            if (!current.add(category)) {
                current.remove(category)
            }
            prefs[Keys.SPONSORBLOCK_CATEGORIES] = current.joinToString(",") { it.wireKey }
            touchPortableSettings(prefs)
        }
    }

    suspend fun saveGoogleSession(
        cookieHeader: String,
        accountName: String,
        accountEmail: String,
        avatarUrl: String
    ) {
        val cleanCookies = YouTubeCookieSanitizer.sanitize(cookieHeader).ifBlank { cookieHeader }
        context.dataStore.edit {
            it[Keys.GOOGLE_COOKIE_HEADER] = cleanCookies
            it[Keys.GOOGLE_ACCOUNT_NAME] = accountName
            it[Keys.GOOGLE_ACCOUNT_EMAIL] = accountEmail
            it[Keys.GOOGLE_ACCOUNT_AVATAR] = avatarUrl
        }
        writeNetscapeCookieFile(cleanCookies)
    }

    suspend fun clearGoogleSession() {
        context.dataStore.edit {
            it.remove(Keys.GOOGLE_COOKIE_HEADER)
            it.remove(Keys.GOOGLE_ACCOUNT_NAME)
            it.remove(Keys.GOOGLE_ACCOUNT_EMAIL)
            it.remove(Keys.GOOGLE_ACCOUNT_AVATAR)
            it[Keys.HAS_CHOSEN_HISTORY_SYNC_MODE] = false
        }
        runCatching { getCookieFile().delete() }
    }

    suspend fun setHistorySyncMode(mode: HistorySyncMode, markChosen: Boolean = true) {
        context.dataStore.edit {
            it[Keys.HISTORY_SYNC_MODE] = mode.name
            if (markChosen) {
                it[Keys.HAS_CHOSEN_HISTORY_SYNC_MODE] = true
            }
        }
    }

    suspend fun setRecommendationMode(mode: RecommendationMode) {
        context.dataStore.edit {
            it[Keys.RECOMMENDATION_MODE] = mode.name
            touchPortableSettings(it)
        }
    }

    suspend fun setAutoplayEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.AUTOPLAY_ENABLED] = enabled
            touchPortableSettings(it)
        }
    }

    suspend fun setAllowMobileDataDownloads(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ALLOW_MOBILE_DATA_DOWNLOADS] = enabled }
    }

    suspend fun setPrivateBrowsingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PRIVATE_BROWSING_ENABLED] = enabled }
    }

    suspend fun setDiscordRpcEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.DISCORD_RPC_ENABLED] = enabled
            touchPortableSettings(it)
        }
    }

    suspend fun setDiscordRpcInPrivateMode(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.DISCORD_RPC_IN_PRIVATE_MODE] = enabled
            touchPortableSettings(it)
        }
    }

    suspend fun saveDiscordPendingOAuth(verifier: String, state: String) {
        context.dataStore.edit {
            it[Keys.DISCORD_PENDING_PKCE_VERIFIER] = verifier
            it[Keys.DISCORD_PENDING_OAUTH_STATE] = state
        }
    }

    suspend fun consumeDiscordPendingOAuth(): Pair<String, String>? {
        var result: Pair<String, String>? = null
        context.dataStore.edit { prefs ->
            val v = prefs[Keys.DISCORD_PENDING_PKCE_VERIFIER]
            val s = prefs[Keys.DISCORD_PENDING_OAUTH_STATE]
            prefs.remove(Keys.DISCORD_PENDING_PKCE_VERIFIER)
            prefs.remove(Keys.DISCORD_PENDING_OAUTH_STATE)
            if (!v.isNullOrBlank() && !s.isNullOrBlank()) {
                result = v to s
            }
        }
        return result
    }

    suspend fun saveDiscordSession(
        accessToken: String,
        refreshToken: String?,
        expiresAtMs: Long,
        username: String,
        displayName: String,
        avatarUrl: String?
    ) {
        context.dataStore.edit {
            it[Keys.DISCORD_ACCESS_TOKEN] = accessToken
            if (!refreshToken.isNullOrBlank()) {
                it[Keys.DISCORD_REFRESH_TOKEN] = refreshToken
            } else {
                it.remove(Keys.DISCORD_REFRESH_TOKEN)
            }
            it[Keys.DISCORD_TOKEN_EXPIRES_AT] = expiresAtMs
            it[Keys.DISCORD_USERNAME] = username
            it[Keys.DISCORD_DISPLAY_NAME] = displayName
            if (!avatarUrl.isNullOrBlank()) {
                it[Keys.DISCORD_AVATAR_URL] = avatarUrl
            } else {
                it.remove(Keys.DISCORD_AVATAR_URL)
            }
        }
    }

    suspend fun updateDiscordTokens(
        accessToken: String,
        refreshToken: String?,
        expiresAtMs: Long
    ) {
        context.dataStore.edit {
            it[Keys.DISCORD_ACCESS_TOKEN] = accessToken
            if (!refreshToken.isNullOrBlank()) {
                it[Keys.DISCORD_REFRESH_TOKEN] = refreshToken
            }
            it[Keys.DISCORD_TOKEN_EXPIRES_AT] = expiresAtMs
        }
    }

    suspend fun getDiscordTokens(): DiscordOAuthTokens? {
        val prefs = context.dataStore.data.first()
        val access = prefs[Keys.DISCORD_ACCESS_TOKEN]?.takeIf { it.isNotBlank() } ?: return null
        val refresh = prefs[Keys.DISCORD_REFRESH_TOKEN]?.takeIf { it.isNotBlank() }
        val expiresAt = prefs[Keys.DISCORD_TOKEN_EXPIRES_AT] ?: 0L
        return DiscordOAuthTokens(access, refresh, expiresAt)
    }

    suspend fun getDiscordHeadlessSessionToken(): String? {
        val prefs = context.dataStore.data.first()
        return prefs[Keys.DISCORD_HEADLESS_SESSION_TOKEN]?.takeIf { it.isNotBlank() }
    }

    suspend fun saveDiscordHeadlessSessionToken(token: String?) {
        val normalized = token?.takeIf { it.isNotBlank() }
        context.dataStore.edit { prefs ->
            if (normalized != null) {
                prefs[Keys.DISCORD_HEADLESS_SESSION_TOKEN] = normalized
            } else {
                prefs.remove(Keys.DISCORD_HEADLESS_SESSION_TOKEN)
            }
        }
    }

    suspend fun clearDiscordSession() {
        context.dataStore.edit {
            it.remove(Keys.DISCORD_ACCESS_TOKEN)
            it.remove(Keys.DISCORD_REFRESH_TOKEN)
            it.remove(Keys.DISCORD_TOKEN_EXPIRES_AT)
            it.remove(Keys.DISCORD_USERNAME)
            it.remove(Keys.DISCORD_DISPLAY_NAME)
            it.remove(Keys.DISCORD_AVATAR_URL)
            it.remove(Keys.DISCORD_PENDING_PKCE_VERIFIER)
            it.remove(Keys.DISCORD_PENDING_OAUTH_STATE)
            it.remove(Keys.DISCORD_HEADLESS_SESSION_TOKEN)
        }
    }

    suspend fun setMusixmatchApiKey(apiKey: String?) {
        val clean = apiKey?.trim().orEmpty()
        context.dataStore.edit {
            if (clean.isEmpty()) {
                it.remove(Keys.MUSIXMATCH_API_KEY)
            } else {
                it[Keys.MUSIXMATCH_API_KEY] = clean
            }
        }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.AUTO_CHECK_UPDATES] = enabled
            touchPortableSettings(it)
        }
    }

    suspend fun setUpdateSourceUrl(url: String?) {
        val clean = url?.trim().orEmpty()
        context.dataStore.edit {
            if (clean.isEmpty()) {
                it[Keys.UPDATE_SOURCE_URL] = AppSettings.DEFAULT_UPDATE_SOURCE_URL
            } else {
                it[Keys.UPDATE_SOURCE_URL] = clean
            }
        }
    }

    suspend fun setIgnoredUpdateVersion(version: String?) {
        val clean = version?.trim().orEmpty()
        context.dataStore.edit {
            if (clean.isEmpty()) {
                it.remove(Keys.IGNORED_UPDATE_VERSION)
            } else {
                it[Keys.IGNORED_UPDATE_VERSION] = clean
            }
        }
    }

    suspend fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.RECENT_SEARCHES]?.let { raw ->
                runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = (listOf(clean) + existing.filterNot { it.equals(clean, ignoreCase = true) })
                .take(15)
            prefs[Keys.RECENT_SEARCHES] = json.encodeToString(updated)
            prefs[Keys.VMTUBE_RECENT_SEARCHES_UPDATED_AT] = System.currentTimeMillis()
            _portableSettingsDirtyTick.value = _portableSettingsDirtyTick.value + 1L
        }
    }

    suspend fun clearRecentSearches() {
        context.dataStore.edit {
            it.remove(Keys.RECENT_SEARCHES)
            it[Keys.VMTUBE_RECENT_SEARCHES_UPDATED_AT] = System.currentTimeMillis()
            _portableSettingsDirtyTick.value = _portableSettingsDirtyTick.value + 1L
        }
    }

    suspend fun saveLastPlaybackSession(session: SavedPlaybackSession?, notifySync: Boolean = true) {
        context.dataStore.edit { prefs ->
            if (session == null) {
                prefs.remove(Keys.LAST_PLAYBACK_SESSION)
            } else {
                // Cap stored queue size to MAX_SAVED_QUEUE_SIZE around current index to keep DataStore compact
                val (trimmedQueue, trimmedOrigins, adjustedIdx) = if (session.queue.size > MAX_SAVED_QUEUE_SIZE) {
                    val start = (session.queueIndex - 100).coerceAtLeast(0)
                    val end = (start + MAX_SAVED_QUEUE_SIZE).coerceAtMost(session.queue.size)
                    val qSlice = session.queue.subList(start, end)
                    val oSlice = if (session.queueOrigins.size == session.queue.size) {
                        session.queueOrigins.subList(start, end)
                    } else {
                        emptyList()
                    }
                    Triple(
                        qSlice,
                        oSlice,
                        (session.queueIndex - start).coerceIn(0, (qSlice.size - 1).coerceAtLeast(0))
                    )
                } else {
                    val oSlice = if (session.queueOrigins.size == session.queue.size) {
                        session.queueOrigins
                    } else {
                        emptyList()
                    }
                    Triple(
                        session.queue,
                        oSlice,
                        session.queueIndex.coerceIn(0, (session.queue.size - 1).coerceAtLeast(0))
                    )
                }
                val compact = session.copy(
                    queue = trimmedQueue,
                    queueOrigins = trimmedOrigins,
                    queueIndex = adjustedIdx
                )
                prefs[Keys.LAST_PLAYBACK_SESSION] = json.encodeToString(compact)
            }
        }
        if (notifySync && session != null) {
            _playbackSessionDirtyTick.value = _playbackSessionDirtyTick.value + 1L
        }
    }

    suspend fun getLastPlaybackSession(): SavedPlaybackSession? {
        val raw = context.dataStore.data.first()[Keys.LAST_PLAYBACK_SESSION] ?: return null
        return runCatching { json.decodeFromString<SavedPlaybackSession>(raw) }.getOrNull()
    }

    val syncPlaybackSessionEnabledFlow: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.VMTUBE_SYNC_PLAYBACK_SESSION_ENABLED] ?: true }

    val lastSyncedAtFlow: Flow<Long> =
        context.dataStore.data.map { it[Keys.VMTUBE_LAST_SYNCED_AT] ?: 0L }

    suspend fun getOrCreateDeviceId(): String {
        val existing = context.dataStore.data.first()[Keys.VMTUBE_DEVICE_ID]?.takeIf { it.isNotBlank() }
        if (existing != null) return existing
        val created = "android_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        context.dataStore.edit { prefs ->
            if (prefs[Keys.VMTUBE_DEVICE_ID].isNullOrBlank()) {
                prefs[Keys.VMTUBE_DEVICE_ID] = created
            }
        }
        return context.dataStore.data.first()[Keys.VMTUBE_DEVICE_ID] ?: created
    }

    suspend fun getVMTubeSession(): VMTubeAccountSession? {
        val raw = context.dataStore.data.first()[Keys.VMTUBE_ACCOUNT_SESSION] ?: return null
        return runCatching { json.decodeFromString<VMTubeAccountSession>(raw) }.getOrNull()
    }

    suspend fun saveVMTubeSession(session: VMTubeAccountSession?) {
        context.dataStore.edit { prefs ->
            if (session == null) {
                prefs.remove(Keys.VMTUBE_ACCOUNT_SESSION)
            } else {
                prefs[Keys.VMTUBE_ACCOUNT_SESSION] = json.encodeToString(session)
            }
        }
    }

    suspend fun clearVMTubeSyncMetadata() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.VMTUBE_ACCOUNT_SESSION)
            prefs.remove(Keys.VMTUBE_LAST_SYNCED_AT)
            prefs.remove(Keys.VMTUBE_SETTINGS_UPDATED_AT)
            prefs.remove(Keys.VMTUBE_RECENT_SEARCHES_UPDATED_AT)
            prefs.remove(Keys.VMTUBE_HISTORY_CLEARED_AT)
        }
    }

    suspend fun setSyncPlaybackSessionEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VMTUBE_SYNC_PLAYBACK_SESSION_ENABLED] = enabled }
    }

    suspend fun setLastSyncedAt(ts: Long) {
        context.dataStore.edit { it[Keys.VMTUBE_LAST_SYNCED_AT] = ts }
    }

    suspend fun markHistoryCleared(clearedAt: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.VMTUBE_HISTORY_CLEARED_AT] ?: 0L
            if (clearedAt > current) {
                prefs[Keys.VMTUBE_HISTORY_CLEARED_AT] = clearedAt
            }
        }
    }

    suspend fun setHistoryClearedAtFromSync(clearedAt: Long) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.VMTUBE_HISTORY_CLEARED_AT] ?: 0L
            if (clearedAt > current) {
                prefs[Keys.VMTUBE_HISTORY_CLEARED_AT] = clearedAt
            }
        }
    }

    suspend fun setTvRemoteControlEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TV_REMOTE_CONTROL_ENABLED] = enabled }
    }

    suspend fun getSyncTimestamps(): Triple<Long, Long, Long> {
        val prefs = context.dataStore.data.first()
        return Triple(
            prefs[Keys.VMTUBE_SETTINGS_UPDATED_AT] ?: 0L,
            prefs[Keys.VMTUBE_RECENT_SEARCHES_UPDATED_AT] ?: 0L,
            prefs[Keys.VMTUBE_HISTORY_CLEARED_AT] ?: 0L
        )
    }

    suspend fun applyPortableSettingsFromSync(
        payload: VMTubePortableSettingsPayload,
        remoteUpdatedAt: Long
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LANGUAGE] = payload.language.ifBlank { "fr" }
            runCatching { ThemePreference.valueOf(payload.theme) }.getOrNull()?.let {
                prefs[Keys.THEME] = it.name
            }
            runCatching { AppColorTheme.valueOf(payload.colorTheme) }.getOrNull()?.let {
                prefs[Keys.COLOR_THEME] = it.name
            }
            prefs[Keys.DYNAMIC_COLOR] = payload.dynamicColor
            prefs[Keys.ADAPTIVE_THEME_ENABLED] = payload.adaptiveThemeEnabled
            prefs[Keys.ANIMATED_PLAYER_BACKGROUND] = payload.animatedPlayerBackground
            prefs[Keys.PREVIEW_VIDEO_QUALITY] = payload.previewVideoQuality.ifBlank { "best" }
            prefs[Keys.PREVIEW_AUDIO_QUALITY] = payload.previewAudioQuality.ifBlank { "best" }
            prefs[Keys.PRELOAD_NEXT_SECONDS] =
                PlaybackTransitionEngine.normalizePreloadSeconds(payload.preloadNextSeconds)
            prefs[Keys.CROSSFADE_SECONDS] =
                PlaybackTransitionEngine.normalizeCrossfadeSeconds(payload.crossfadeSeconds)
            prefs[Keys.SPONSORBLOCK_ENABLED] = payload.sponsorBlockEnabled
            runCatching { SponsorBlockSkipMode.valueOf(payload.sponsorBlockSkipMode) }.getOrNull()?.let {
                prefs[Keys.SPONSORBLOCK_SKIP_MODE] = it.name
            }
            val cats = payload.sponsorBlockCategories
                .mapNotNull { SponsorBlockCategory.fromWireKey(it) }
                .distinct()
            prefs[Keys.SPONSORBLOCK_CATEGORIES] = cats.joinToString(",") { it.wireKey }
            prefs[Keys.SPONSORBLOCK_ACCURATE_CUT] = payload.sponsorBlockAccurateCut
            runCatching { RecommendationMode.valueOf(payload.recommendationMode) }.getOrNull()?.let {
                prefs[Keys.RECOMMENDATION_MODE] = it.name
            }
            prefs[Keys.AUTOPLAY_ENABLED] = payload.autoplayEnabled
            prefs[Keys.AUTO_CHECK_UPDATES] = payload.autoCheckUpdates
            prefs[Keys.DISCORD_RPC_ENABLED] = payload.discordRpcEnabled
            prefs[Keys.DISCORD_RPC_IN_PRIVATE_MODE] = payload.discordRpcInPrivateMode
            prefs[Keys.VMTUBE_SETTINGS_UPDATED_AT] = remoteUpdatedAt
        }
    }

    suspend fun applyRecentSearchesFromSync(
        searches: List<String>,
        remoteUpdatedAt: Long
    ) {
        val clean = searches.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(15)
        context.dataStore.edit { prefs ->
            if (clean.isEmpty()) {
                prefs.remove(Keys.RECENT_SEARCHES)
            } else {
                prefs[Keys.RECENT_SEARCHES] = json.encodeToString(clean)
            }
            prefs[Keys.VMTUBE_RECENT_SEARCHES_UPDATED_AT] = remoteUpdatedAt
        }
    }

    fun getCookieFile(): File = File(context.filesDir, "google_session_cookies.txt")

    fun getActiveCookieFileOrNull(cookieHeader: String?): File? {
        if (cookieHeader.isNullOrBlank()) return null
        val file = getCookieFile()
        if (!file.exists() || file.length() == 0L) {
            writeNetscapeCookieFile(cookieHeader)
        }
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    fun writeNetscapeCookieFile(cookieHeader: String): File {
        val file = getCookieFile()
        val sanitized = YouTubeCookieSanitizer.sanitize(cookieHeader).ifBlank { cookieHeader }
        val sb = StringBuilder("# Netscape HTTP Cookie File\n")
        val pairs = YouTubeCookieSanitizer.parseCookieMap(sanitized).entries.toList()
        val expiry = "2147483647"
        for ((name, value) in pairs) {
            if (name.isNotBlank() && value.isNotBlank()) {
                sb.append(".youtube.com\tTRUE\t/\tTRUE\t$expiry\t$name\t$value\n")
            }
        }
        file.writeText(sb.toString())
        return file
    }

    companion object {
        internal const val MAX_SAVED_QUEUE_SIZE = 1000
    }
}
