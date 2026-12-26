package com.vmtube.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object VMTubeSyncConfig {
    const val TOMBSTONE_WATCH_HISTORY = "watch_history"
    const val TOMBSTONE_PLAYLIST = "playlist"
    const val TOMBSTONE_PLAYLIST_ITEM = "playlist_item"
    const val TOMBSTONE_COUNTERPART_OVERRIDE = "counterpart_override"

    fun playlistItemTombstoneKey(playlistId: String, mediaId: String): String =
        "$playlistId::$mediaId"
}

data class SyncTombstone(
    val entityType: String,
    val entityId: String,
    val deletedAt: Long
)

data class LocalPlaylistRecord(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long
)

data class LocalPlaylistItemRecord(
    val playlistId: String,
    val mediaId: String,
    val position: Int,
    val title: String,
    val author: String,
    val album: String? = null,
    val durationSeconds: Long? = null,
    val thumbnailUrl: String = "",
    val contentMode: ContentMode = ContentMode.YOUTUBE,
    val addedAt: Long
)

@Serializable
data class VMTubeAccountSession(
    val userId: String,
    val email: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long
)

data class VMTubeSyncUiState(
    val isConnected: Boolean = false,
    val email: String? = null,
    val userId: String? = null,
    val isAuthenticating: Boolean = false,
    val isSyncing: Boolean = false,
    val syncPlaybackSessionEnabled: Boolean = true,
    val lastSyncedAtMs: Long = 0L,
    val lastError: String? = null,
    val lastSuccessMessage: String? = null,
    val hasRemotePlaybackSessionAvailable: Boolean = false
)

@Serializable
data class VMTubePortableSettingsPayload(
    val language: String = "fr",
    val theme: String = ThemePreference.SYSTEM.name,
    val colorTheme: String = AppColorTheme.CRIMSON_PULSE.name,
    val dynamicColor: Boolean = true,
    val adaptiveThemeEnabled: Boolean = false,
    val animatedPlayerBackground: Boolean = true,
    val previewVideoQuality: String = "best",
    val previewAudioQuality: String = "best",
    val preloadNextSeconds: Int = AppSettings.DEFAULT_PRELOAD_SECONDS,
    val crossfadeSeconds: Int = AppSettings.DEFAULT_CROSSFADE_SECONDS,
    val sponsorBlockEnabled: Boolean = false,
    val sponsorBlockSkipMode: String = SponsorBlockSkipMode.AUTO.name,
    val sponsorBlockCategories: List<String> = listOf(
        SponsorBlockCategory.SPONSOR.wireKey,
        SponsorBlockCategory.MUSIC_OFFTOPIC.wireKey
    ),
    val sponsorBlockAccurateCut: Boolean = false,
    val recommendationMode: String = RecommendationMode.BOTH.name,
    val autoplayEnabled: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val discordRpcEnabled: Boolean = true,
    val discordRpcInPrivateMode: Boolean = false
) {
    companion object {
        fun fromAppSettings(settings: AppSettings): VMTubePortableSettingsPayload =
            VMTubePortableSettingsPayload(
                language = settings.language,
                theme = settings.theme.name,
                colorTheme = settings.colorTheme.name,
                dynamicColor = settings.dynamicColor,
                adaptiveThemeEnabled = settings.adaptiveThemeEnabled,
                animatedPlayerBackground = settings.animatedPlayerBackground,
                previewVideoQuality = settings.previewVideoQuality,
                previewAudioQuality = settings.previewAudioQuality,
                preloadNextSeconds = settings.preloadNextSeconds,
                crossfadeSeconds = settings.crossfadeSeconds,
                sponsorBlockEnabled = settings.sponsorBlockEnabled,
                sponsorBlockSkipMode = settings.sponsorBlockSkipMode.name,
                sponsorBlockCategories = settings.sponsorBlockCategories.map { it.wireKey }.sorted(),
                sponsorBlockAccurateCut = settings.sponsorBlockAccurateCut,
                recommendationMode = settings.recommendationMode.name,
                autoplayEnabled = settings.autoplayEnabled,
                autoCheckUpdates = settings.autoCheckUpdates,
                discordRpcEnabled = settings.discordRpcEnabled,
                discordRpcInPrivateMode = settings.discordRpcInPrivateMode
            )
    }
}

@Serializable
data class VMTubeSyncedPlaybackSession(
    val currentItem: MediaItem,
    val queue: List<MediaItem> = emptyList(),
    val queueOrigins: List<QueueOrigin> = emptyList(),
    val queueIndex: Int = 0,
    val positionMs: Long = 0L,
    val playbackMode: PlaybackMode = PlaybackMode.VIDEO,
    val savedAtMs: Long = 0L,
    val sourceDeviceId: String = ""
) {
    fun toSavedPlaybackSession(): SavedPlaybackSession = SavedPlaybackSession(
        currentItem = currentItem,
        queue = queue,
        queueOrigins = queueOrigins,
        queueIndex = queueIndex,
        positionMs = positionMs,
        playbackMode = playbackMode,
        savedAtMs = savedAtMs
    )

    companion object {
        const val MAX_CLOUD_QUEUE_SIZE = 100

        fun fromSavedPlaybackSession(
            session: SavedPlaybackSession,
            deviceId: String
        ): VMTubeSyncedPlaybackSession {
            if (session.queue.isEmpty()) {
                return VMTubeSyncedPlaybackSession(
                    currentItem = session.currentItem,
                    queue = emptyList(),
                    queueOrigins = emptyList(),
                    queueIndex = 0,
                    positionMs = session.positionMs,
                    playbackMode = session.playbackMode,
                    savedAtMs = session.savedAtMs,
                    sourceDeviceId = deviceId
                )
            }
            val safeIdx = session.queueIndex.coerceIn(0, session.queue.size - 1)
            val (sliceQ, sliceO, adjustedIdx) = if (session.queue.size > MAX_CLOUD_QUEUE_SIZE) {
                val start = (safeIdx - 20).coerceAtLeast(0)
                val end = (start + MAX_CLOUD_QUEUE_SIZE).coerceAtMost(session.queue.size)
                val adjustedStart = (end - MAX_CLOUD_QUEUE_SIZE).coerceAtLeast(0)
                val q = session.queue.subList(adjustedStart, end)
                val o = if (session.queueOrigins.size == session.queue.size) {
                    session.queueOrigins.subList(adjustedStart, end)
                } else {
                    emptyList()
                }
                Triple(q, o, (safeIdx - adjustedStart).coerceIn(0, q.size - 1))
            } else {
                val o = if (session.queueOrigins.size == session.queue.size) {
                    session.queueOrigins
                } else {
                    emptyList()
                }
                Triple(session.queue, o, safeIdx)
            }
            return VMTubeSyncedPlaybackSession(
                currentItem = session.currentItem,
                queue = sliceQ,
                queueOrigins = sliceO,
                queueIndex = adjustedIdx,
                positionMs = session.positionMs.coerceAtLeast(0L),
                playbackMode = session.playbackMode,
                savedAtMs = session.savedAtMs,
                sourceDeviceId = deviceId
            )
        }
    }
}

@Serializable
data class SupabaseWatchHistoryRow(
    @SerialName("user_id") val userId: String,
    @SerialName("media_id") val mediaId: String,
    val title: String,
    val author: String,
    val album: String? = null,
    @SerialName("duration_seconds") val durationSeconds: Long? = null,
    @SerialName("thumbnail_url") val thumbnailUrl: String = "",
    @SerialName("content_mode") val contentMode: String = ContentMode.YOUTUBE.name,
    @SerialName("watched_at") val watchedAt: Long,
    @SerialName("deleted_at") val deletedAt: Long? = null
) {
    fun toEntry(): WatchHistoryEntry = WatchHistoryEntry(
        mediaId = mediaId,
        title = title,
        author = author,
        album = album,
        durationSeconds = durationSeconds,
        thumbnailUrl = thumbnailUrl,
        contentMode = runCatching { ContentMode.valueOf(contentMode) }.getOrDefault(ContentMode.YOUTUBE),
        watchedAt = watchedAt
    )

    companion object {
        fun fromEntry(
            userId: String,
            entry: WatchHistoryEntry,
            deletedAt: Long? = null
        ): SupabaseWatchHistoryRow = SupabaseWatchHistoryRow(
            userId = userId,
            mediaId = entry.mediaId,
            title = entry.title,
            author = entry.author,
            album = entry.album,
            durationSeconds = entry.durationSeconds,
            thumbnailUrl = entry.thumbnailUrl,
            contentMode = entry.contentMode.name,
            watchedAt = entry.watchedAt,
            deletedAt = deletedAt
        )
    }
}

@Serializable
data class SupabaseVideoProgressRow(
    @SerialName("user_id") val userId: String,
    @SerialName("media_id") val mediaId: String,
    @SerialName("position_ms") val positionMs: Long,
    @SerialName("duration_ms") val durationMs: Long,
    val completed: Boolean = false,
    @SerialName("updated_at") val updatedAt: Long
) {
    fun toProgress(): VideoWatchProgress = VideoWatchProgress(
        mediaId = mediaId,
        positionMs = positionMs,
        durationMs = durationMs,
        completed = completed,
        updatedAt = updatedAt
    )

    companion object {
        fun fromProgress(userId: String, progress: VideoWatchProgress): SupabaseVideoProgressRow =
            SupabaseVideoProgressRow(
                userId = userId,
                mediaId = progress.mediaId,
                positionMs = progress.positionMs,
                durationMs = progress.durationMs,
                completed = progress.completed,
                updatedAt = progress.updatedAt
            )
    }
}

@Serializable
data class SupabasePlaylistRow(
    @SerialName("user_id") val userId: String,
    @SerialName("playlist_id") val playlistId: String,
    val title: String,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("deleted_at") val deletedAt: Long? = null
) {
    fun toRecord(): LocalPlaylistRecord = LocalPlaylistRecord(
        id = playlistId,
        title = title,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    companion object {
        fun fromRecord(
            userId: String,
            record: LocalPlaylistRecord,
            deletedAt: Long? = null
        ): SupabasePlaylistRow = SupabasePlaylistRow(
            userId = userId,
            playlistId = record.id,
            title = record.title,
            createdAt = record.createdAt,
            updatedAt = record.updatedAt,
            deletedAt = deletedAt
        )
    }
}

@Serializable
data class SupabasePlaylistItemRow(
    @SerialName("user_id") val userId: String,
    @SerialName("playlist_id") val playlistId: String,
    @SerialName("media_id") val mediaId: String,
    val position: Int = 0,
    val title: String,
    val author: String,
    val album: String? = null,
    @SerialName("duration_seconds") val durationSeconds: Long? = null,
    @SerialName("thumbnail_url") val thumbnailUrl: String = "",
    @SerialName("content_mode") val contentMode: String = ContentMode.YOUTUBE.name,
    @SerialName("added_at") val addedAt: Long,
    @SerialName("deleted_at") val deletedAt: Long? = null
) {
    fun toRecord(): LocalPlaylistItemRecord = LocalPlaylistItemRecord(
        playlistId = playlistId,
        mediaId = mediaId,
        position = position,
        title = title,
        author = author,
        album = album,
        durationSeconds = durationSeconds,
        thumbnailUrl = thumbnailUrl,
        contentMode = runCatching { ContentMode.valueOf(contentMode) }.getOrDefault(ContentMode.YOUTUBE),
        addedAt = addedAt
    )

    companion object {
        fun fromRecord(
            userId: String,
            record: LocalPlaylistItemRecord,
            deletedAt: Long? = null
        ): SupabasePlaylistItemRow = SupabasePlaylistItemRow(
            userId = userId,
            playlistId = record.playlistId,
            mediaId = record.mediaId,
            position = record.position,
            title = record.title,
            author = record.author,
            album = record.album,
            durationSeconds = record.durationSeconds,
            thumbnailUrl = record.thumbnailUrl,
            contentMode = record.contentMode.name,
            addedAt = record.addedAt,
            deletedAt = deletedAt
        )
    }
}

@Serializable
data class SupabaseCounterpartOverrideRow(
    @SerialName("user_id") val userId: String,
    @SerialName("media_id") val mediaId: String,
    @SerialName("audio_id") val audioId: String? = null,
    @SerialName("audio_thumbnail_url") val audioThumbnailUrl: String? = null,
    @SerialName("video_id") val videoId: String? = null,
    @SerialName("video_thumbnail_url") val videoThumbnailUrl: String? = null,
    val album: String? = null,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("deleted_at") val deletedAt: Long? = null
) {
    fun toOverride(): CounterpartOverride = CounterpartOverride(
        mediaId = mediaId,
        audioId = audioId,
        audioThumbnailUrl = audioThumbnailUrl,
        videoId = videoId,
        videoThumbnailUrl = videoThumbnailUrl,
        album = album,
        updatedAt = updatedAt
    )

    companion object {
        fun fromOverride(
            userId: String,
            override: CounterpartOverride,
            deletedAt: Long? = null
        ): SupabaseCounterpartOverrideRow = SupabaseCounterpartOverrideRow(
            userId = userId,
            mediaId = override.mediaId,
            audioId = override.audioId,
            audioThumbnailUrl = override.audioThumbnailUrl,
            videoId = override.videoId,
            videoThumbnailUrl = override.videoThumbnailUrl,
            album = override.album,
            updatedAt = override.updatedAt,
            deletedAt = deletedAt
        )
    }
}

@Serializable
data class SupabaseUserSyncStateRow(
    @SerialName("user_id") val userId: String,
    @SerialName("portable_settings") val portableSettings: VMTubePortableSettingsPayload? = null,
    @SerialName("recent_searches") val recentSearches: List<String> = emptyList(),
    @SerialName("settings_updated_at") val settingsUpdatedAt: Long = 0L,
    @SerialName("recent_searches_updated_at") val recentSearchesUpdatedAt: Long = 0L,
    @SerialName("history_cleared_at") val historyClearedAt: Long = 0L,
    @SerialName("playback_session") val playbackSession: VMTubeSyncedPlaybackSession? = null,
    @SerialName("session_updated_at") val sessionUpdatedAt: Long = 0L,
    @SerialName("session_device_id") val sessionDeviceId: String? = null
)

@Serializable
data class SupabaseAuthUserDto(
    val id: String,
    val email: String? = null
)

@Serializable
data class SupabaseAuthResponseDto(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long? = null,
    val user: SupabaseAuthUserDto? = null,
    val id: String? = null,
    val email: String? = null
)

@Serializable
data class SupabaseAuthErrorDto(
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    val msg: String? = null,
    val message: String? = null
)

@Serializable
data class TvDeviceApproveResponseDto(
    val ok: Boolean = false,
    val code: String? = null,
    @SerialName("device_name") val deviceName: String? = null,
    val email: String? = null,
    val error: String? = null
)
