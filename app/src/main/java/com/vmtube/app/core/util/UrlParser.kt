package com.vmtube.app.core.util

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.PlaybackMode
import java.net.URLDecoder
import java.util.Locale

sealed class ParsedInput {
    data class Video(
        val videoId: String,
        val contentMode: ContentMode,
        val normalizedUrl: String,
        val startSeconds: Long? = null
    ) : ParsedInput()

    data class PlaylistOrMix(
        val playlistId: String,
        val seedVideoId: String?,
        val isMix: Boolean,
        val contentMode: ContentMode,
        val normalizedUrl: String
    ) : ParsedInput()

    data class SearchQuery(val query: String) : ParsedInput()
}

object UrlParser {
    private val URL_IN_TEXT_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val VIDEO_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
    private val QUERY_V_REGEX = Regex("""[?&]v=([A-Za-z0-9_-]{11})""")
    private val QUERY_LIST_REGEX = Regex("""[?&]list=([A-Za-z0-9_-]+)""")
    private val QUERY_T_REGEX = Regex("""[?&](?:t|start)=([0-9hmsHMS]+)""")
    private val QUERY_SEARCH_REGEX = Regex("""[?&]search_query=([^&#]+)""")
    private val YOUTU_BE_REGEX = Regex("""https?://(?:www\.)?youtu\.be/([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE)
    private val PATH_VIDEO_REGEX = Regex("""https?://(?:www\.|m\.|music\.)?youtube\.com/(?:shorts|live|embed|v)/([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE)
    private val MUSIC_BROWSE_PLAYLIST_REGEX = Regex("""https?://music\.youtube\.com/browse/(VL[A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
    private val SPECIAL_PLAYLIST_IDS = setOf("WL", "LL", "LM", "RDMM")
    private val PLAYLIST_ID_PREFIXES = listOf("PL", "OL", "RD", "UU", "FL", "CL", "EL")

    fun extractFirstUrl(rawText: String?): String? {
        val text = rawText?.trim().orEmpty()
        if (text.isEmpty()) return null
        return URL_IN_TEXT_REGEX.find(text)?.value
    }

    fun parseTimestampSeconds(url: String?): Long? {
        val token = url?.let { QUERY_T_REGEX.find(it)?.groupValues?.getOrNull(1) }?.trim().orEmpty()
        if (token.isEmpty()) return null
        if (token.all(Char::isDigit)) {
            return token.toLongOrNull()?.takeIf { it > 0L }
        }
        val hours = Regex("""(\d+)h""", RegexOption.IGNORE_CASE).find(token)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val mins = Regex("""(\d+)m""", RegexOption.IGNORE_CASE).find(token)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val secs = Regex("""(\d+)s""", RegexOption.IGNORE_CASE).find(token)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val total = hours * 3600L + mins * 60L + secs
        return total.takeIf { it > 0L }
    }

    fun buildShareUrl(item: MediaItem, playbackMode: PlaybackMode): String {
        if (item.isPlaylist) {
            val plId = (item.playlistId?.takeIf { it.isNotBlank() } ?: item.id).trim()
            if (plId.isBlank() || plId.startsWith("local_", ignoreCase = true) || plId.any(Char::isWhitespace)) {
                return item.url
            }
            val host = if (item.contentMode == ContentMode.YOUTUBE_MUSIC || playbackMode == PlaybackMode.AUDIO) {
                "music.youtube.com"
            } else {
                "www.youtube.com"
            }
            return "https://$host/playlist?list=$plId"
        }
        val activeId = when (playbackMode) {
            PlaybackMode.AUDIO -> item.counterpartAudioId?.takeIf { it.isNotBlank() } ?: item.id
            PlaybackMode.VIDEO -> item.counterpartVideoId?.takeIf { it.isNotBlank() } ?: item.id
        }.trim()
        if (activeId.isBlank() || activeId.startsWith("local_", ignoreCase = true) || activeId.any(Char::isWhitespace)) {
            return item.url
        }
        val useMusicHost = playbackMode == PlaybackMode.AUDIO && (
            item.contentMode == ContentMode.YOUTUBE_MUSIC ||
                item.mediaKind == MediaKind.SONG ||
                !item.counterpartAudioId.isNullOrBlank()
            )
        val host = if (useMusicHost) "music.youtube.com" else "www.youtube.com"
        return "https://$host/watch?v=$activeId"
    }

    fun parse(rawInput: String?, fallbackMode: ContentMode = ContentMode.YOUTUBE): ParsedInput {
        val trimmed = rawInput?.trim().orEmpty()
        if (trimmed.isEmpty()) return ParsedInput.SearchQuery("")

        val candidateUrl = extractFirstUrl(trimmed)
            ?: if (trimmed.contains("youtube.com", ignoreCase = true) || trimmed.contains("youtu.be", ignoreCase = true)) {
                "https://$trimmed"
            } else {
                return ParsedInput.SearchQuery(trimmed)
            }

        val isMusic = candidateUrl.contains("music.youtube.com", ignoreCase = true)
        val isExplicitYouTube = !isMusic && (
            candidateUrl.contains("youtube.com", ignoreCase = true) ||
                candidateUrl.contains("youtu.be", ignoreCase = true)
            )
        val detectedMode = when {
            isMusic -> ContentMode.YOUTUBE_MUSIC
            isExplicitYouTube -> ContentMode.YOUTUBE
            else -> fallbackMode
        }
        val host = if (isMusic) "music.youtube.com" else "www.youtube.com"

        val browseMatch = MUSIC_BROWSE_PLAYLIST_REGEX.find(candidateUrl)
        if (browseMatch != null) {
            val rawBrowse = browseMatch.groupValues[1]
            val listId = if (rawBrowse.startsWith("VL") && rawBrowse.length > 2) rawBrowse.substring(2) else rawBrowse
            return ParsedInput.PlaylistOrMix(
                playlistId = listId,
                seedVideoId = null,
                isMix = isMixPlaylistId(listId),
                contentMode = ContentMode.YOUTUBE_MUSIC,
                normalizedUrl = "https://music.youtube.com/playlist?list=$listId"
            )
        }

        val videoId = extractVideoId(candidateUrl)
        val listId = QUERY_LIST_REGEX.find(candidateUrl)?.groupValues?.getOrNull(1)

        if (!listId.isNullOrBlank()) {
            val isMix = isMixPlaylistId(listId)
            val normalizedUrl = if (!videoId.isNullOrBlank()) {
                "https://$host/watch?v=$videoId&list=$listId"
            } else {
                "https://$host/playlist?list=$listId"
            }
            return ParsedInput.PlaylistOrMix(
                playlistId = listId,
                seedVideoId = videoId,
                isMix = isMix,
                contentMode = detectedMode,
                normalizedUrl = normalizedUrl
            )
        }

        if (!videoId.isNullOrBlank()) {
            return ParsedInput.Video(
                videoId = videoId,
                contentMode = detectedMode,
                normalizedUrl = "https://$host/watch?v=$videoId",
                startSeconds = parseTimestampSeconds(candidateUrl)
            )
        }

        if (candidateUrl.contains("/results", ignoreCase = true)) {
            val rawQuery = QUERY_SEARCH_REGEX.find(candidateUrl)?.groupValues?.getOrNull(1)
            val decodedQuery = rawQuery?.let {
                runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull()
            }?.trim()
            if (!decodedQuery.isNullOrBlank()) {
                return ParsedInput.SearchQuery(decodedQuery)
            }
        }

        return ParsedInput.SearchQuery(trimmed)
    }

    fun extractVideoId(url: String?): String? {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return null
        if (VIDEO_ID_REGEX.matches(raw)) return raw

        QUERY_V_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { return it }
        YOUTU_BE_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { return it }
        PATH_VIDEO_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { return it }
        return null
    }

    fun isMixPlaylistId(listId: String?): Boolean {
        val id = listId?.trim().orEmpty()
        return id.startsWith("RD", ignoreCase = true)
    }

    fun isProbablePlaylistId(rawId: String?): Boolean {
        val raw = rawId?.trim().orEmpty()
        if (raw.isEmpty()) return false
        if (VIDEO_ID_REGEX.matches(raw)) {
            return raw.startsWith("VL", ignoreCase = true)
        }
        val clean = raw.removePrefix("VL")
        if (raw.startsWith("VL", ignoreCase = true) && clean.isNotBlank()) return true
        if (clean in SPECIAL_PLAYLIST_IDS) return true
        return clean.length >= 13 && PLAYLIST_ID_PREFIXES.any { clean.startsWith(it, ignoreCase = true) }
    }

    fun isPlaylistMediaItem(item: MediaItem): Boolean {
        return item.isPlaylist ||
            isProbablePlaylistId(item.playlistId) ||
            isProbablePlaylistId(item.id)
    }

    fun resolvePlaylistOpenTarget(item: MediaItem): Pair<String, String?> {
        val rawListId = (item.playlistId?.takeIf { it.isNotBlank() } ?: item.id)
            .trim()
            .removePrefix("VL")
        val seedVideoId = extractVideoId(item.url)?.takeUnless { isProbablePlaylistId(it) }
        return rawListId to seedVideoId
    }

    fun formatDuration(seconds: Long?): String {
        if (seconds == null || seconds < 0L) return ""
        val h = seconds / 3600L
        val m = (seconds % 3600L) / 60L
        val s = seconds % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun parseDurationText(raw: String?): Long? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty() || !s.contains(':')) return null
        val parts = s.split(':').mapNotNull { it.trim().toLongOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60L + parts[1]
            3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
            else -> null
        }
    }

    fun formatFileSize(bytes: Long?): String {
        if (bytes == null || bytes <= 0L) return ""
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f Go", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f Mo", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f Ko", bytes / kb)
            else -> "$bytes o"
        }
    }
}
