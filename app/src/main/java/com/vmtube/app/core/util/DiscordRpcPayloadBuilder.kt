package com.vmtube.app.core.util

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.PlaybackMode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Base64
import kotlin.math.abs

data class DiscordActivityButton(
    val label: String,
    val url: String
)

enum class DiscordButtonWireFormat {
    STRINGS_WITH_METADATA,
    OBJECT_ARRAY,
    NONE
}

data class DiscordActivityPayload(
    val name: String,
    val type: Int,
    val details: String,
    val state: String,
    val largeImage: String,
    val largeText: String,
    val startTimestampMs: Long?,
    val endTimestampMs: Long?,
    val mediaKey: String,
    val isPlaying: Boolean,
    val buttons: List<DiscordActivityButton> = emptyList()
)

object DiscordRpcPayloadBuilder {

    const val DISCORD_APPLICATION_ID = "1583180092463513854"
    const val DISCORD_REDIRECT_URI = "discord-1583180092463513854:/authorize/callback"
    const val DISCORD_FALLBACK_REDIRECT_URI = "vmtube://discord-auth"
    const val DISCORD_OAUTH_SCOPES = "openid sdk.social_layer_presence"
    const val DISCORD_IDLE_LOGO_URL =
        "https://raw.githubusercontent.com/Mandingam2/VMTube/main/app/src/main/res/drawable-nodpi/vmtube_logo_mark.png"
    const val DISCORD_RELEASES_URL = "https://github.com/Mandingam2/VMTube/releases/"
    const val DISCORD_ACTIVITY_TYPE_LISTENING = 2
    const val DISCORD_ACTIVITY_TYPE_WATCHING = 3
    const val DISCORD_ACTIVITY_PLATFORM = "android"
    const val DISCORD_KEEPALIVE_INTERVAL_MS = 12 * 60 * 1000L
    const val DISCORD_SEEK_DRIFT_THRESHOLD_MS = 4_000L
    const val DISCORD_MIN_SEND_SPACING_MS = 2_500L

    fun shouldPublishPresence(
        isConnected: Boolean,
        rpcEnabled: Boolean,
        privateBrowsing: Boolean,
        rpcInPrivateMode: Boolean,
        hasActiveSession: Boolean,
        isAppInForeground: Boolean
    ): Boolean {
        if (!isConnected || !rpcEnabled) return false
        if (privateBrowsing && !rpcInPrivateMode) return false
        return isAppInForeground || hasActiveSession
    }

    fun generatePkceCodeChallenge(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun buildAuthorizeUrl(
        clientId: String = DISCORD_APPLICATION_ID,
        redirectUri: String = DISCORD_REDIRECT_URI,
        state: String,
        codeChallenge: String
    ): String {
        fun enc(v: String): String =
            URLEncoder.encode(v, Charsets.UTF_8.name()).replace("+", "%20")

        return "https://discord.com/oauth2/authorize" +
            "?response_type=code" +
            "&client_id=${enc(clientId)}" +
            "&scope=${enc(DISCORD_OAUTH_SCOPES)}" +
            "&redirect_uri=${enc(redirectUri)}" +
            "&state=${enc(state)}" +
            "&code_challenge=${enc(codeChallenge)}" +
            "&code_challenge_method=S256" +
            "&prompt=consent"
    }

    fun sanitizeField(raw: String, fallback: String): String {
        val base = raw.trim().ifBlank { fallback.trim().ifBlank { "VMTube" } }
        val normalized = if (base.length < 2) {
            val fb = fallback.trim().ifBlank { "VMTube" }
            "$base • $fb"
        } else {
            base
        }
        return if (normalized.length > 128) normalized.take(127) + "…" else normalized
    }

    fun buildDownloadButton(language: String): DiscordActivityButton {
        val isEnglish = language.equals("en", ignoreCase = true)
        return DiscordActivityButton(
            label = if (isEnglish) "Download VMTube" else "Télécharger VMTube",
            url = DISCORD_RELEASES_URL
        )
    }

    fun buildMediaButtonUrl(currentItem: MediaItem, playbackMode: PlaybackMode): String? {
        if (currentItem.isPlaylist) {
            val plId = (currentItem.playlistId?.takeIf { it.isNotBlank() } ?: currentItem.id).trim()
            if (plId.isBlank() || plId.startsWith("local_", ignoreCase = true) || plId.any(Char::isWhitespace)) {
                return null
            }
            val host = if (currentItem.contentMode == ContentMode.YOUTUBE_MUSIC || playbackMode == PlaybackMode.AUDIO) {
                "music.youtube.com"
            } else {
                "www.youtube.com"
            }
            return "https://$host/playlist?list=$plId"
        }
        val activeId = when (playbackMode) {
            PlaybackMode.AUDIO -> currentItem.counterpartAudioId?.takeIf { it.isNotBlank() } ?: currentItem.id
            PlaybackMode.VIDEO -> currentItem.counterpartVideoId?.takeIf { it.isNotBlank() } ?: currentItem.id
        }.trim()
        if (activeId.isBlank() || activeId.startsWith("local_", ignoreCase = true) || activeId.any(Char::isWhitespace)) {
            return currentItem.url.trim().takeIf {
                (it.startsWith("https://") || it.startsWith("http://")) &&
                    !it.any(Char::isWhitespace) &&
                    it.length <= 512
            }
        }
        val useMusicHost = playbackMode == PlaybackMode.AUDIO && (
            currentItem.contentMode == ContentMode.YOUTUBE_MUSIC ||
                currentItem.mediaKind == MediaKind.SONG ||
                !currentItem.counterpartAudioId.isNullOrBlank()
            )
        val host = if (useMusicHost) "music.youtube.com" else "www.youtube.com"
        return "https://$host/watch?v=$activeId"
    }

    fun buildButtons(
        currentItem: MediaItem?,
        playbackMode: PlaybackMode,
        language: String
    ): List<DiscordActivityButton> {
        val buttons = mutableListOf(buildDownloadButton(language))
        if (currentItem != null) {
            val mediaUrl = buildMediaButtonUrl(currentItem, playbackMode)
            if (mediaUrl != null) {
                val isEnglish = language.equals("en", ignoreCase = true)
                val mediaLabel = if (playbackMode == PlaybackMode.AUDIO) {
                    if (isEnglish) "Listen to music" else "Écouter la musique"
                } else {
                    if (isEnglish) "Watch video" else "Regarder la vidéo"
                }
                buttons.add(DiscordActivityButton(label = mediaLabel, url = mediaUrl))
            }
        }
        return buttons
    }

    fun buildActivityPayload(
        currentItem: MediaItem?,
        displayThumbnailUrl: String,
        playbackMode: PlaybackMode,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        contentMode: ContentMode,
        language: String,
        nowMs: Long
    ): DiscordActivityPayload {
        val isEnglish = language.equals("en", ignoreCase = true)
        if (currentItem == null) {
            val idleDetails = if (isEnglish) "Browsing VMTube" else "Parcourt VMTube"
            val modeLabel = if (contentMode == ContentMode.YOUTUBE_MUSIC) "YouTube Music" else "YouTube"
            return DiscordActivityPayload(
                name = "VMTube",
                type = DISCORD_ACTIVITY_TYPE_WATCHING,
                details = idleDetails,
                state = modeLabel,
                largeImage = DISCORD_IDLE_LOGO_URL,
                largeText = "VMTube",
                startTimestampMs = null,
                endTimestampMs = null,
                mediaKey = "idle:${contentMode.name}",
                isPlaying = false,
                buttons = buildButtons(null, playbackMode, language)
            )
        }

        val isMusic = currentItem.contentMode == ContentMode.YOUTUBE_MUSIC || playbackMode == PlaybackMode.AUDIO
        val pausedLabel = if (isEnglish) "Paused" else "En pause"
        val creator = currentItem.author.trim().ifBlank {
            if (isMusic) "YouTube Music" else "YouTube"
        }
        val details = sanitizeField(currentItem.title, "VMTube")
        val activityType = if (playbackMode == PlaybackMode.AUDIO) {
            DISCORD_ACTIVITY_TYPE_LISTENING
        } else {
            DISCORD_ACTIVITY_TYPE_WATCHING
        }
        val albumText = CounterpartMatcher.sanitizeAlbumName(currentItem.album)
        val appendAlbumToState = activityType == DISCORD_ACTIVITY_TYPE_WATCHING &&
            isMusic &&
            albumText != null &&
            !albumText.equals(creator, ignoreCase = true)
        val creatorLine = if (appendAlbumToState) "$creator • $albumText" else creator
        val state = sanitizeField(
            if (isPlaying) creatorLine else "⏸ $pausedLabel • $creatorLine",
            "VMTube"
        )
        val largeImage = displayThumbnailUrl
            .ifBlank { currentItem.thumbnailUrl }
            .ifBlank { DISCORD_IDLE_LOGO_URL }
        val rawLargeText = when {
            isMusic && albumText != null && !isPlaying -> "$albumText • $pausedLabel"
            isMusic && albumText != null -> albumText
            !isPlaying -> "VMTube • $pausedLabel"
            else -> "VMTube"
        }
        val largeText = sanitizeField(rawLargeText, "VMTube")
        val clampedPos = positionMs.coerceAtLeast(0L)
        val startTs = if (isPlaying) (nowMs - clampedPos).coerceAtLeast(0L) else null
        val endTs = if (isPlaying && startTs != null && durationMs > 0L) startTs + durationMs else null

        return DiscordActivityPayload(
            name = "VMTube",
            type = activityType,
            details = details,
            state = state,
            largeImage = largeImage,
            largeText = largeText,
            startTimestampMs = startTs,
            endTimestampMs = endTs,
            mediaKey = "${currentItem.id}:${playbackMode.name}:${currentItem.contentMode.name}",
            isPlaying = isPlaying,
            buttons = buildButtons(currentItem, playbackMode, language)
        )
    }

    fun shouldResendUpdate(
        previous: DiscordActivityPayload?,
        previousSentAtMs: Long,
        next: DiscordActivityPayload,
        nowMs: Long
    ): Boolean {
        if (previous == null) return true
        if (previous.type != next.type ||
            previous.details != next.details ||
            previous.state != next.state ||
            previous.largeImage != next.largeImage ||
            previous.largeText != next.largeText ||
            previous.mediaKey != next.mediaKey ||
            previous.isPlaying != next.isPlaying ||
            previous.buttons != next.buttons ||
            (previous.endTimestampMs == null) != (next.endTimestampMs == null)
        ) {
            return true
        }
        if (nowMs - previousSentAtMs >= DISCORD_KEEPALIVE_INTERVAL_MS) {
            return true
        }
        if (next.isPlaying && previous.startTimestampMs != null && next.startTimestampMs != null) {
            if (abs(next.startTimestampMs - previous.startTimestampMs) > DISCORD_SEEK_DRIFT_THRESHOLD_MS) {
                return true
            }
        }
        return false
    }

    fun shouldRecreateHeadlessSession(
        previous: DiscordActivityPayload?,
        next: DiscordActivityPayload,
        activeSessionToken: String?
    ): Boolean {
        if (activeSessionToken.isNullOrBlank()) return false
        if (previous == null) return true
        return previous.isPlaying != next.isPlaying || previous.type != next.type
    }

    fun buildHeadlessSessionRequestJson(
        payload: DiscordActivityPayload,
        sessionToken: String?,
        applicationId: String = DISCORD_APPLICATION_ID,
        platform: String = DISCORD_ACTIVITY_PLATFORM,
        buttonWireFormat: DiscordButtonWireFormat = DiscordButtonWireFormat.STRINGS_WITH_METADATA
    ): JsonObject = buildJsonObject {
        sessionToken?.takeIf { it.isNotBlank() }?.let { put("token", it) }
        val validButtons = payload.buttons
            .filter { it.label.isNotBlank() && (it.url.startsWith("https://") || it.url.startsWith("http://")) }
            .take(2)
        put("activities", buildJsonArray {
            add(buildJsonObject {
                put("application_id", applicationId)
                put("platform", platform)
                put("name", payload.name)
                put("type", payload.type)
                put("details", payload.details)
                put("state", payload.state)
                if (payload.startTimestampMs != null) {
                    put("timestamps", buildJsonObject {
                        put("start", payload.startTimestampMs)
                        payload.endTimestampMs?.let { put("end", it) }
                    })
                }
                put("assets", buildJsonObject {
                    put("large_image", payload.largeImage)
                    put("large_text", payload.largeText)
                })
                if (validButtons.isNotEmpty()) {
                    when (buttonWireFormat) {
                        DiscordButtonWireFormat.STRINGS_WITH_METADATA -> {
                            put("buttons", buildJsonArray {
                                validButtons.forEach { add(JsonPrimitive(it.label.trim().take(32))) }
                            })
                            put("metadata", buildJsonObject {
                                put("button_urls", buildJsonArray {
                                    validButtons.forEach { add(JsonPrimitive(it.url.trim().take(512))) }
                                })
                            })
                        }
                        DiscordButtonWireFormat.OBJECT_ARRAY -> {
                            put("buttons", buildJsonArray {
                                validButtons.forEach { btn ->
                                    add(buildJsonObject {
                                        put("label", btn.label.trim().take(32))
                                        put("url", btn.url.trim().take(512))
                                    })
                                }
                            })
                        }
                        DiscordButtonWireFormat.NONE -> Unit
                    }
                }
            })
        })
    }
}
