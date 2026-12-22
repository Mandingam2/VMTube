package com.vmtube.cast.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

const val CAST_PROTOCOL_VERSION = 1
const val CAST_DEFAULT_PORT = 18765
const val CAST_NSD_SERVICE_TYPE = "_vmtubecast._tcp."

@Serializable
data class CastLyricSyllable(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val romaji: String? = null
)

@Serializable
data class CastLyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val romaji: String? = null,
    val syllables: List<CastLyricSyllable> = emptyList(),
    val isBackground: Boolean = false
)

@Serializable
data class CastLyricsPayload(
    val mediaId: String,
    val source: String = "",
    val syncType: String = "LINE",
    val lines: List<CastLyricLine> = emptyList(),
    val hasJapanese: Boolean = false
)

@Serializable
data class CastSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

@Serializable
data class CastSponsorSegment(
    val id: String,
    val category: String,
    val startSec: Double,
    val endSec: Double
)

@Serializable
data class CastPaletteColors(
    val accentArgb: Long,
    val bgStartArgb: Long,
    val bgMidArgb: Long,
    val bgEndArgb: Long,
    val meshColorsArgb: List<Long> = emptyList()
)

@Serializable
data class CastTrackPayload(
    val trackId: String,
    val title: String,
    val author: String,
    val album: String? = null,
    val artworkUrl: String = "",
    val streamUrl: String,
    val streamProtocol: String = "https",
    val streamHeaders: Map<String, String> = emptyMap(),
    val secondaryAudioUrl: String? = null,
    val secondaryAudioHeaders: Map<String, String> = emptyMap(),
    val playbackMode: String = "VIDEO",
    val startPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val autoPlay: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val maxVideoHeight: Int? = null,
    val showLyricsOnTv: Boolean = true,
    val showRomaji: Boolean = true,
    val lyrics: CastLyricsPayload? = null,
    val subtitlesEnabled: Boolean = false,
    val subtitles: List<CastSubtitleCue> = emptyList(),
    val sponsorSegments: List<CastSponsorSegment> = emptyList(),
    val preloadNextSeconds: Int = 15,
    val crossfadeSeconds: Int = 0,
    val palette: CastPaletteColors? = null,
    val upNextTitle: String? = null,
    val upNextAuthor: String? = null,
    val upNextArtworkUrl: String? = null,
    val streamId: String? = null,
    val loadNonce: Long = 0L
)

@Serializable
sealed class CastCommand {
    @Serializable
    @SerialName("load_track")
    data class LoadTrack(val track: CastTrackPayload) : CastCommand()

    @Serializable
    @SerialName("preload_next")
    data class PreloadNext(val track: CastTrackPayload) : CastCommand()

    @Serializable
    @SerialName("clear_preload")
    data object ClearPreload : CastCommand()

    @Serializable
    @SerialName("play")
    data object Play : CastCommand()

    @Serializable
    @SerialName("pause")
    data object Pause : CastCommand()

    @Serializable
    @SerialName("stop")
    data object Stop : CastCommand()

    @Serializable
    @SerialName("ping")
    data object Ping : CastCommand()

    @Serializable
    @SerialName("seek")
    data class Seek(val positionMs: Long) : CastCommand()

    @Serializable
    @SerialName("set_speed")
    data class SetSpeed(val speed: Float) : CastCommand()

    @Serializable
    @SerialName("set_volume")
    data class SetVolume(val volume: Float) : CastCommand()

    @Serializable
    @SerialName("update_lyrics")
    data class UpdateLyrics(
        val trackId: String,
        val showOnTv: Boolean,
        val showRomaji: Boolean,
        val lyrics: CastLyricsPayload?
    ) : CastCommand()

    @Serializable
    @SerialName("update_subtitles")
    data class UpdateSubtitles(
        val trackId: String,
        val enabled: Boolean,
        val cues: List<CastSubtitleCue>
    ) : CastCommand()

    @Serializable
    @SerialName("update_transition_config")
    data class UpdateTransitionConfig(
        val preloadNextSeconds: Int,
        val crossfadeSeconds: Int
    ) : CastCommand()

    @Serializable
    @SerialName("update_up_next")
    data class UpdateUpNext(
        val title: String?,
        val author: String?,
        val artworkUrl: String?
    ) : CastCommand()

    @Serializable
    @SerialName("update_metadata")
    data class UpdateMetadata(
        val trackId: String,
        val title: String,
        val author: String,
        val album: String?,
        val artworkUrl: String,
        val palette: CastPaletteColors?
    ) : CastCommand()

    @Serializable
    @SerialName("update_sponsor_segments")
    data class UpdateSponsorSegments(
        val trackId: String,
        val segments: List<CastSponsorSegment>
    ) : CastCommand()
}

@Serializable
sealed class CastEvent {
    @Serializable
    @SerialName("hello")
    data class Hello(
        val deviceName: String,
        val protocolVersion: Int = CAST_PROTOCOL_VERSION,
        val appVersion: String = "1.0.0",
        val isIdle: Boolean = true,
        val activeTrackId: String? = null,
        val activeTitle: String? = null,
        val activeAuthor: String? = null,
        val activeAlbum: String? = null,
        val activeArtworkUrl: String? = null,
        val activePlaybackMode: String? = null,
        val activePositionMs: Long = 0L,
        val activeDurationMs: Long = 0L,
        val activeIsPlaying: Boolean = false,
        val activeIsBuffering: Boolean = false,
        val activePlaybackSpeed: Float = 1.0f,
        val activeVolume: Float = 1.0f,
        val activeShowLyricsOnTv: Boolean = true,
        val activeShowRomaji: Boolean = true,
        val activePreloadedTrackId: String? = null,
        val activeStreamId: String? = null,
        val activeLoadNonce: Long = 0L
    ) : CastEvent()

    @Serializable
    @SerialName("status")
    data class Status(
        val isIdle: Boolean,
        val trackId: String? = null,
        val playbackMode: String = "AUDIO",
        val isPlaying: Boolean = false,
        val isBuffering: Boolean = false,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val volume: Float = 1.0f,
        val preloadedTrackId: String? = null,
        val preloadedReady: Boolean = false,
        val isCrossfading: Boolean = false,
        val showLyricsOnTv: Boolean = true,
        val showRomaji: Boolean = true,
        val streamId: String? = null,
        val loadNonce: Long = 0L
    ) : CastEvent()

    @Serializable
    @SerialName("track_promoted")
    data class TrackPromoted(val trackId: String) : CastEvent()

    @Serializable
    @SerialName("track_ended")
    data class TrackEnded(val trackId: String) : CastEvent()

    @Serializable
    @SerialName("remote_control")
    data class RemoteControl(
        val action: String,
        val deltaMs: Long = 0L
    ) : CastEvent()

    @Serializable
    @SerialName("sponsor_skipped")
    data class SponsorSkipped(
        val segmentId: String,
        val category: String,
        val endSec: Double
    ) : CastEvent()

    @Serializable
    @SerialName("playback_error")
    data class PlaybackError(
        val trackId: String?,
        val message: String
    ) : CastEvent()

    @Serializable
    @SerialName("pong")
    data object Pong : CastEvent()
}

object CastJsonCodec {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun encodeCommand(cmd: CastCommand): String = json.encodeToString(cmd)

    fun decodeCommand(line: String): CastCommand? {
        if (line.isBlank()) return null
        return runCatching { json.decodeFromString<CastCommand>(line) }.getOrNull()
    }

    fun encodeEvent(ev: CastEvent): String = json.encodeToString(ev)

    fun decodeEvent(line: String): CastEvent? {
        if (line.isBlank()) return null
        return runCatching { json.decodeFromString<CastEvent>(line) }.getOrNull()
    }
}
