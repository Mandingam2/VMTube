package com.vmtube.app.core.util

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Base64
import kotlin.math.abs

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
    val isPlaying: Boolean
)

object DiscordRpcPayloadBuilder {

    const val DISCORD_APPLICATION_ID = "1583180092463513854"
    const val DISCORD_REDIRECT_URI = "discord-1583180092463513854:/authorize/callback"
    const val DISCORD_FALLBACK_REDIRECT_URI = "vmtube://discord-auth"
    const val DISCORD_OAUTH_SCOPES = "openid sdk.social_layer_presence"
    const val DISCORD_IDLE_LOGO_URL =
        "https://raw.githubusercontent.com/Mandingam2/VMTube/main/app/src/main/res/drawable-nodpi/vmtube_logo_mark.png"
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
        if (currentItem == null) {
            val idleDetails = if (language == "en") "Browsing VMTube" else "Parcourt VMTube"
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
                isPlaying = false
            )
        }

        val isMusic = currentItem.contentMode == ContentMode.YOUTUBE_MUSIC || playbackMode == PlaybackMode.AUDIO
        val pausedLabel = if (language == "en") "Paused" else "En pause"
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
            isPlaying = isPlaying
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
        platform: String = DISCORD_ACTIVITY_PLATFORM
    ): JsonObject = buildJsonObject {
        sessionToken?.takeIf { it.isNotBlank() }?.let { put("token", it) }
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
            })
        })
    }
}
