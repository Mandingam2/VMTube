package com.vmtube.app.core.model

import com.vmtube.app.core.util.DownloadStoragePolicy
import com.vmtube.app.core.util.StoryboardSpec
import kotlinx.serialization.Serializable

enum class ContentMode {
    YOUTUBE,
    YOUTUBE_MUSIC
}

enum class PlaybackMode {
    VIDEO,
    AUDIO
}

enum class MediaKind {
    UNKNOWN,
    SONG,
    VIDEO
}

enum class MusicSearchFilter {
    ALL,
    SONGS,
    VIDEOS,
    PLAYLISTS
}

enum class LikeRating {
    LIKE,
    DISLIKE,
    INDIFFERENT
}

enum class HistorySyncMode {
    LOCAL_ONLY,
    GOOGLE_ONLY,
    BOTH
}

enum class RecommendationMode {
    ONLINE_GOOGLE,
    LOCAL_OFFLINE,
    BOTH
}

@Serializable
enum class QueueOrigin {
    CONTEXT,
    USER_QUEUED,
    AUTOPLAY
}

enum class ThemePreference {
    SYSTEM,
    DARK,
    LIGHT
}

enum class AppColorTheme {
    CRIMSON_PULSE,
    AMETHYST_VIBE,
    OCEAN_NEON,
    EMERALD_GROOVE,
    SUNSET_AMBER,
    ROSE_VELVET,
    MIDNIGHT_MONO
}

enum class DownloadMode {
    VIDEO,
    AUDIO,
    BOTH
}

enum class VideoContainer(val ext: String, val mimeType: String) {
    MP4("mp4", "video/mp4"),
    MKV("mkv", "video/x-matroska"),
    WEBM("webm", "video/webm");

    companion object {
        fun fromExt(ext: String?): VideoContainer =
            entries.firstOrNull { it.ext.equals(ext?.trim(), ignoreCase = true) } ?: MP4
    }
}

enum class AudioFormat(val ext: String, val mimeType: String, val supportsBitrate: Boolean) {
    MP3("mp3", "audio/mpeg", true),
    M4A("m4a", "audio/mp4", true),
    FLAC("flac", "audio/flac", false),
    WAV("wav", "audio/wav", false),
    OPUS("opus", "audio/opus", true);

    companion object {
        fun fromExt(ext: String?): AudioFormat =
            entries.firstOrNull { it.ext.equals(ext?.trim(), ignoreCase = true) } ?: MP3
    }
}

enum class DownloadStatus {
    QUEUED,
    PAUSED,
    DOWNLOADING,
    PROCESSING,
    DONE,
    ERROR,
    CANCELLED
}

enum class SponsorBlockCategory(val wireKey: String) {
    SPONSOR("sponsor"),
    INTRO("intro"),
    OUTRO("outro"),
    SELFPROMO("selfpromo"),
    INTERACTION("interaction"),
    MUSIC_OFFTOPIC("music_offtopic");

    companion object {
        fun fromWireKey(key: String?): SponsorBlockCategory? =
            entries.firstOrNull { it.wireKey.equals(key?.trim(), ignoreCase = true) }
    }
}

enum class SponsorBlockSkipMode {
    AUTO,
    MANUAL_PROMPT
}

@Serializable
data class MediaItem(
    val id: String,
    val title: String,
    val author: String,
    val album: String? = null,
    val durationSeconds: Long? = null,
    val durationText: String = "",
    val viewsText: String = "",
    val thumbnailUrl: String = "",
    val contentMode: ContentMode = ContentMode.YOUTUBE,
    val isPlaylist: Boolean = false,
    val playlistId: String? = null,
    val counterpartVideoId: String? = null,
    val counterpartAudioId: String? = null,
    val mediaKind: MediaKind = MediaKind.UNKNOWN,
    val counterpartVideoThumbnailUrl: String? = null,
    val counterpartAudioThumbnailUrl: String? = null,
    val watchedPercentHint: Int? = null,
    val url: String = buildWatchUrl(id, contentMode, playlistId)
) {
    companion object {
        fun buildWatchUrl(
            id: String,
            mode: ContentMode = ContentMode.YOUTUBE,
            playlistId: String? = null
        ): String {
            val host = if (mode == ContentMode.YOUTUBE_MUSIC) "music.youtube.com" else "www.youtube.com"
            return if (!playlistId.isNullOrBlank() && id.isBlank()) {
                "https://$host/playlist?list=$playlistId"
            } else if (!playlistId.isNullOrBlank()) {
                "https://$host/watch?v=$id&list=$playlistId"
            } else {
                "https://$host/watch?v=$id"
            }
        }
    }
}

@Serializable
data class FeedShelf(
    val id: String,
    val title: String,
    val items: List<MediaItem>,
    val isHorizontal: Boolean = true
)

data class HomeFeedPage(
    val shelves: List<FeedShelf> = emptyList(),
    val continuationToken: String? = null
)

data class MediaSearchPage(
    val items: List<MediaItem> = emptyList(),
    val continuationToken: String? = null
)

data class PlaylistDetails(
    val id: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String = "",
    val isMix: Boolean = false,
    val isLocal: Boolean = false,
    val items: List<MediaItem> = emptyList(),
    val continuationToken: String? = null
)

data class VideoStreamOption(
    val id: String,
    val height: Int,
    val fps: Int? = null,
    val codec: String = "",
    val ext: String = "",
    val protocol: String = "https",
    val filesizeBytes: Long? = null,
    val label: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val hasAudio: Boolean = false
) {
    val isDirectHttp: Boolean get() = protocol == "https" || protocol == "http"
    val isHls: Boolean get() = protocol.contains("m3u8", ignoreCase = true)
}

data class AudioStreamOption(
    val id: String,
    val abrKbps: Int? = null,
    val codec: String = "",
    val ext: String = "",
    val protocol: String = "https",
    val filesizeBytes: Long? = null,
    val label: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val language: String? = null,
    val languageLabel: String? = null,
    val isDefaultAudio: Boolean = false
) {
    val isDirectHttp: Boolean get() = protocol == "https" || protocol == "http"
    val isHls: Boolean get() = protocol.contains("m3u8", ignoreCase = true)
}

data class AudioTrackOption(
    val language: String,
    val label: String,
    val isDefault: Boolean = false,
    val isOriginal: Boolean = false
)

data class VideoQualityOption(
    val height: Int,
    val label: String,
    val fps: Int? = null,
    val filesizeBytes: Long? = null
)

data class ResolvedMediaInfo(
    val id: String,
    val title: String,
    val author: String,
    val album: String? = null,
    val durationSeconds: Long? = null,
    val durationText: String = "",
    val viewsText: String = "",
    val uploadDate: String = "",
    val likeCountText: String = "",
    val thumbnailUrl: String = "",
    val description: String = "",
    val webpageUrl: String = "",
    val isMusic: Boolean = false,
    val videoOptions: List<VideoStreamOption> = emptyList(),
    val audioOptions: List<AudioStreamOption> = emptyList(),
    val progressiveVideoOptions: List<VideoStreamOption> = emptyList(),
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val counterpartVideoId: String? = null,
    val counterpartAudioId: String? = null,
    val mediaKind: MediaKind = MediaKind.UNKNOWN,
    val hlsManifestUrl: String? = null,
    val hlsHeaders: Map<String, String> = emptyMap(),
    val subtitleTracks: List<SubtitleTrackOption> = emptyList(),
    val storyboardSpec: StoryboardSpec? = null
) {
    val hasVideoStreams: Boolean
        get() = videoOptions.isNotEmpty() || progressiveVideoOptions.isNotEmpty()

    val hasAudioStreams: Boolean
        get() = audioOptions.isNotEmpty() || progressiveVideoOptions.isNotEmpty()

    fun distinctVideoQualities(): List<VideoQualityOption> {
        val byHeight = linkedMapOf<Int, VideoStreamOption>()
        (videoOptions + progressiveVideoOptions)
            .filter { it.height > 0 }
            .sortedWith(
                compareByDescending<VideoStreamOption> { it.height }
                    .thenByDescending { it.fps ?: 0 }
                    .thenByDescending { it.filesizeBytes ?: 0L }
            )
            .forEach { option ->
                if (!byHeight.containsKey(option.height)) {
                    byHeight[option.height] = option
                }
            }
        return byHeight.values.map { opt ->
            val fpsTag = if ((opt.fps ?: 0) >= 48) " ${opt.fps}fps" else ""
            val qualityTag = when {
                opt.height >= 2160 -> "2160p (4K)"
                opt.height >= 1440 -> "1440p (2K)"
                opt.height >= 1080 -> "1080p (Full HD)"
                opt.height >= 720 -> "720p (HD)"
                else -> "${opt.height}p"
            }
            VideoQualityOption(
                height = opt.height,
                label = "$qualityTag$fpsTag",
                fps = opt.fps,
                filesizeBytes = opt.filesizeBytes
            )
        }
    }
}

@Serializable
data class SubtitleTrackOption(
    val languageCode: String,
    val label: String,
    val baseUrl: String,
    val isAutoGenerated: Boolean = false
)

@Serializable
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

@Serializable
enum class LyricsSyncType {
    SYLLABLE,
    WORD,
    LINE,
    PLAIN
}

@Serializable
data class LyricSyllable(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val romaji: String? = null
)

@Serializable
data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val romaji: String? = null,
    val syllables: List<LyricSyllable> = emptyList(),
    val isBackground: Boolean = false
)

@Serializable
data class SyncedLyrics(
    val mediaId: String,
    val source: String,
    val syncType: LyricsSyncType,
    val lines: List<LyricLine>,
    val hasJapanese: Boolean = false,
    val isOfflineSaved: Boolean = false
)

data class SponsorBlockSegment(
    val id: String,
    val category: SponsorBlockCategory,
    val startSec: Double,
    val endSec: Double,
    val votes: Long = 0L,
    val enabled: Boolean = true
)

data class DownloadRequestConfig(
    val item: MediaItem,
    val mode: DownloadMode,
    val videoContainer: VideoContainer,
    val videoHeight: Int,
    val audioFormat: AudioFormat,
    val audioBitrate: String,
    val embedMetadata: Boolean,
    val embedThumbnail: Boolean,
    val embedSubs: Boolean,
    val audioLanguage: String? = null,
    val customFileName: String? = null,
    val sponsorBlockEnabled: Boolean = false,
    val sponsorBlockCategories: Set<SponsorBlockCategory> = emptySet(),
    val sponsorBlockAccurateCut: Boolean = false,
    val treeUri: String? = null,
    val folderDisplayName: String = "Downloads/VMTube",
    val concurrentFragments: Int = 4,
    val downloadLyrics: Boolean = true,
    val protectVideo: Boolean = false,
    val protectAudio: Boolean = false
)

data class DownloadJob(
    val jobId: String,
    val mediaId: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String,
    val contentMode: ContentMode,
    val isVideo: Boolean,
    val formatLabel: String,
    val status: DownloadStatus,
    val progressPercent: Float = 0f,
    val speedText: String = "",
    val etaText: String = "",
    val statusMessage: String = "",
    val outputUri: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val requestConfig: DownloadRequestConfig
)

data class DownloadedMedia(
    val mediaId: String,
    val title: String,
    val author: String,
    val album: String? = null,
    val durationSeconds: Long? = null,
    val thumbnailUrl: String = "",
    val contentMode: ContentMode = ContentMode.YOUTUBE,
    val videoUri: String? = null,
    val videoFormatLabel: String? = null,
    val videoSizeBytes: Long = 0L,
    val audioUri: String? = null,
    val audioFormatLabel: String? = null,
    val audioSizeBytes: Long = 0L,
    val downloadedAt: Long = System.currentTimeMillis()
) {
    val hasVideo: Boolean get() = !videoUri.isNullOrBlank()
    val hasAudio: Boolean get() = !audioUri.isNullOrBlank()
    val hasBoth: Boolean get() = hasVideo && hasAudio
    val isVideoProtected: Boolean get() = DownloadStoragePolicy.isProtectedUri(videoUri)
    val isAudioProtected: Boolean get() = DownloadStoragePolicy.isProtectedUri(audioUri)
    val hasAnyProtected: Boolean get() = isVideoProtected || isAudioProtected

    fun toMediaItem(): MediaItem = MediaItem(
        id = mediaId,
        title = title,
        author = author,
        album = album,
        durationSeconds = durationSeconds,
        durationText = "",
        thumbnailUrl = thumbnailUrl,
        contentMode = contentMode
    )
}

data class VideoWatchProgress(
    val mediaId: String,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class WatchHistoryEntry(
    val mediaId: String,
    val title: String,
    val author: String,
    val album: String? = null,
    val durationSeconds: Long? = null,
    val thumbnailUrl: String = "",
    val contentMode: ContentMode = ContentMode.YOUTUBE,
    val watchedAt: Long = System.currentTimeMillis()
) {
    fun toMediaItem(): MediaItem = MediaItem(
        id = mediaId,
        title = title,
        author = author,
        album = album,
        durationSeconds = durationSeconds,
        thumbnailUrl = thumbnailUrl,
        contentMode = contentMode
    )
}

data class LocalPlaylist(
    val id: String,
    val title: String,
    val itemCount: Int = 0,
    val thumbnailUrl: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class GoogleAccountInfo(
    val name: String,
    val email: String = "",
    val avatarUrl: String = ""
) {
    val isSignedIn: Boolean get() = name.isNotBlank()
}

data class AppSettings(
    val language: String = "fr",
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val colorTheme: AppColorTheme = AppColorTheme.CRIMSON_PULSE,
    val dynamicColor: Boolean = true,
    val adaptiveThemeEnabled: Boolean = false,
    val animatedPlayerBackground: Boolean = true,
    val lastContentMode: ContentMode = ContentMode.YOUTUBE,
    val downloadTreeUri: String? = null,
    val downloadFolderName: String = "Downloads/VMTube",
    val askDownloadLocation: Boolean = true,
    val askFormatQuality: Boolean = true,
    val protectedAudioDownloads: Boolean = false,
    val protectedVideoDownloads: Boolean = false,
    val defaultDownloadMode: DownloadMode = DownloadMode.VIDEO,
    val defaultVideoContainer: VideoContainer = VideoContainer.MP4,
    val defaultVideoQuality: Int = 1080,
    val defaultAudioFormat: AudioFormat = AudioFormat.MP3,
    val defaultAudioBitrate: String = "320",
    val defaultEmbedMetadata: Boolean = true,
    val defaultEmbedThumbnail: Boolean = true,
    val defaultEmbedSubs: Boolean = false,
    val defaultDownloadLyrics: Boolean = true,
    val maxConcurrentDownloads: Int = 2,
    val concurrentFragments: Int = 4,
    val previewVideoQuality: String = "best",
    val previewAudioQuality: String = "best",
    val preloadNextSeconds: Int = DEFAULT_PRELOAD_SECONDS,
    val crossfadeSeconds: Int = DEFAULT_CROSSFADE_SECONDS,
    val sponsorBlockEnabled: Boolean = false,
    val sponsorBlockSkipMode: SponsorBlockSkipMode = SponsorBlockSkipMode.AUTO,
    val sponsorBlockCategories: Set<SponsorBlockCategory> = setOf(
        SponsorBlockCategory.SPONSOR,
        SponsorBlockCategory.MUSIC_OFFTOPIC
    ),
    val sponsorBlockAccurateCut: Boolean = false,
    val googleCookieHeader: String? = null,
    val googleAccountName: String? = null,
    val googleAccountEmail: String? = null,
    val googleAccountAvatarUrl: String? = null,
    val historySyncMode: HistorySyncMode = HistorySyncMode.BOTH,
    val hasChosenHistorySyncMode: Boolean = false,
    val recommendationMode: RecommendationMode = RecommendationMode.BOTH,
    val autoplayEnabled: Boolean = true,
    val musixmatchApiKey: String? = null,
    val autoCheckUpdates: Boolean = true,
    val updateSourceUrl: String = DEFAULT_UPDATE_SOURCE_URL,
    val ignoredUpdateVersion: String? = null,
    val recentSearches: List<String> = emptyList(),
    val allowMobileDataDownloads: Boolean = false,
    val privateBrowsingEnabled: Boolean = false,
    val discordRpcEnabled: Boolean = true,
    val discordRpcInPrivateMode: Boolean = false,
    val discordConnected: Boolean = false,
    val discordUsername: String? = null,
    val discordDisplayName: String? = null,
    val discordAvatarUrl: String? = null,
    val tvRemoteControlEnabled: Boolean = true
) {
    val isGoogleSignedIn: Boolean
        get() = !googleCookieHeader.isNullOrBlank()

    companion object {
        const val DEFAULT_PRELOAD_SECONDS = 15
        const val DEFAULT_CROSSFADE_SECONDS = 0
        val PRELOAD_NEXT_OPTIONS = listOf(0, 15, 30, 45, 60)

        const val GITHUB_REPO_URL = "https://github.com/Mandingam2/VMTube"
        const val IZZY_ON_DROID_REPO_URL = "https://apt.izzysoft.de/fdroid/repo"
        const val CODEBERG_REPO_URL = "https://codeberg.org/Mandingame/VMTube"
        const val DEFAULT_UPDATE_SOURCE_URL = GITHUB_REPO_URL
    }
}

data class EngineState(
    val isReady: Boolean = false,
    val isInitializing: Boolean = true,
    val isUpdating: Boolean = false,
    val ytDlpVersion: String? = null,
    val ffmpegAvailable: Boolean = false,
    val initError: String? = null
)

data class LyricsCandidate(
    val id: String,
    val provider: String,
    val matchedTitle: String = "",
    val matchedArtist: String = "",
    val durationSec: Long? = null,
    val lyrics: SyncedLyrics
)

@Serializable
data class SavedPlaybackSession(
    val currentItem: MediaItem,
    val queue: List<MediaItem> = emptyList(),
    val queueOrigins: List<QueueOrigin> = emptyList(),
    val queueIndex: Int = 0,
    val positionMs: Long = 0L,
    val playbackMode: PlaybackMode = PlaybackMode.VIDEO,
    val savedAtMs: Long = System.currentTimeMillis()
)

enum class UpdateProviderKind {
    IZZY_ON_DROID,
    CODEBERG,
    GITHUB,
    CUSTOM_JSON
}

data class AppUpdateInfo(
    val versionName: String,
    val versionCode: Int? = null,
    val apkDownloadUrl: String,
    val releasePageUrl: String? = null,
    val changelog: String = "",
    val apkSizeBytes: Long? = null,
    val sha256: String? = null,
    val providerKind: UpdateProviderKind = UpdateProviderKind.IZZY_ON_DROID,
    val providerLabel: String = "IzzyOnDroid"
)

data class DiscordOAuthTokens(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtMs: Long
)

data class DiscordRpcUiState(
    val isConnected: Boolean = false,
    val isAuthenticating: Boolean = false,
    val username: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val isPresenceActive: Boolean = false,
    val activeSummary: String? = null,
    val lastError: String? = null
)

data class CounterpartOverride(
    val mediaId: String,
    val audioId: String? = null,
    val audioThumbnailUrl: String? = null,
    val videoId: String? = null,
    val videoThumbnailUrl: String? = null,
    val album: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val hasAudioOverride: Boolean get() = !audioId.isNullOrBlank()
    val hasVideoOverride: Boolean get() = !videoId.isNullOrBlank()
    val isEmpty: Boolean get() = !hasAudioOverride && !hasVideoOverride
}
