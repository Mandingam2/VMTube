package com.vmtube.cast.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CastProtocolTest {

    @Test
    fun commandAndEventJsonRoundTripPreservesLyricsSubtitlesAndSponsors() {
        val track = CastTrackPayload(
            trackId = "abc123def45",
            title = "Gurenge",
            author = "LiSA",
            album = "LEO-NiNE",
            artworkUrl = "https://lh3.googleusercontent.com/art=w544-h544-l90-rj",
            streamUrl = "https://example.com/audio.m4a",
            streamProtocol = "https",
            streamHeaders = mapOf("User-Agent" to "VMTube"),
            playbackMode = "AUDIO",
            startPositionMs = 12_345L,
            durationMs = 237_000L,
            autoPlay = true,
            playbackSpeed = 1.0f,
            showLyricsOnTv = true,
            showRomaji = true,
            lyrics = CastLyricsPayload(
                mediaId = "abc123def45",
                source = "SimpMusic",
                syncType = "LINE",
                hasJapanese = true,
                lines = listOf(
                    CastLyricLine(
                        startMs = 5_000L,
                        endMs = 9_500L,
                        text = "強くなれる理由を知った",
                        romaji = "tsuyoku nareru riyuu wo shitta"
                    )
                )
            ),
            subtitlesEnabled = true,
            subtitles = listOf(
                CastSubtitleCue(startMs = 1_000L, endMs = 4_000L, text = "Intro")
            ),
            sponsorSegments = listOf(
                CastSponsorSegment(id = "seg1", category = "SPONSOR", startSec = 10.0, endSec = 25.0)
            ),
            preloadNextSeconds = 30,
            crossfadeSeconds = 8,
            palette = CastPaletteExtractor.DEFAULT_PALETTE,
            upNextTitle = "Homura",
            upNextAuthor = "LiSA",
            upNextArtworkUrl = "https://example.com/next.jpg",
            streamId = "stream_abc_789",
            loadNonce = 42L
        )

        val encodedLoad = CastJsonCodec.encodeCommand(CastCommand.LoadTrack(track))
        val decodedLoad = CastJsonCodec.decodeCommand(encodedLoad) as? CastCommand.LoadTrack
        assertNotNull(decodedLoad)
        assertEquals(track, decodedLoad?.track)

        val encodedLyrics = CastJsonCodec.encodeCommand(
            CastCommand.UpdateLyrics(
                trackId = "abc123def45",
                showOnTv = false,
                showRomaji = false,
                lyrics = track.lyrics
            )
        )
        val decodedLyrics = CastJsonCodec.decodeCommand(encodedLyrics) as? CastCommand.UpdateLyrics
        assertNotNull(decodedLyrics)
        assertEquals(false, decodedLyrics?.showOnTv)
        assertEquals(false, decodedLyrics?.showRomaji)
        assertEquals("SimpMusic", decodedLyrics?.lyrics?.source)

        val status = CastEvent.Status(
            isIdle = false,
            trackId = "abc123def45",
            playbackMode = "AUDIO",
            isPlaying = true,
            isBuffering = false,
            positionMs = 45_000L,
            durationMs = 237_000L,
            volume = 0.8f,
            preloadedTrackId = "next99",
            preloadedReady = true,
            isCrossfading = false,
            streamId = "stream_abc_789",
            loadNonce = 42L
        )
        val decodedStatus = CastJsonCodec.decodeEvent(CastJsonCodec.encodeEvent(status)) as? CastEvent.Status
        assertEquals(status, decodedStatus)

        val legacyStatusJson = """{"type":"status","isIdle":false,"trackId":"abc123def45","playbackMode":"AUDIO"}"""
        val decodedLegacyStatus = CastJsonCodec.decodeEvent(legacyStatusJson) as? CastEvent.Status
        assertNotNull(decodedLegacyStatus)
        assertNull(decodedLegacyStatus?.streamId)
        assertEquals(0L, decodedLegacyStatus?.loadNonce)

        val remote = CastEvent.RemoteControl(action = "SEEK_BY", deltaMs = 10_000L)
        assertEquals(remote, CastJsonCodec.decodeEvent(CastJsonCodec.encodeEvent(remote)))
    }

    @Test
    fun transitionMathComputesEqualPowerVolumesAndLookupHelpers() {
        val (outStart, inStart) = CastTransitionMath.computeCrossfadeVolumes(0f)
        assertEquals(1f, outStart, 0.001f)
        assertEquals(0f, inStart, 0.001f)

        val (outMid, inMid) = CastTransitionMath.computeCrossfadeVolumes(0.5f)
        assertTrue(outMid in 0.69f..0.72f)
        assertTrue(inMid in 0.69f..0.72f)

        val (outEnd, inEnd) = CastTransitionMath.computeCrossfadeVolumes(1f)
        assertEquals(0f, outEnd, 0.001f)
        assertEquals(1f, inEnd, 0.001f)

        assertEquals(
            8_000L,
            CastTransitionMath.computeEffectiveCrossfadeMs(
                configuredCrossfadeSec = 8,
                isAudioMode = true,
                currentDurationMs = 180_000L,
                nextDurationMs = 150_000L
            )
        )
        assertEquals(
            0L,
            CastTransitionMath.computeEffectiveCrossfadeMs(
                configuredCrossfadeSec = 8,
                isAudioMode = false,
                currentDurationMs = 180_000L
            )
        )

        val cues = listOf(
            CastSubtitleCue(1_000L, 3_000L, "Bonjour"),
            CastSubtitleCue(4_000L, 6_000L, "Salut")
        )
        assertEquals("Bonjour", CastTransitionMath.findActiveSubtitleText(cues, 2_000L))
        assertNull(CastTransitionMath.findActiveSubtitleText(cues, 3_500L))

        val lines = listOf(
            CastLyricLine(1_000L, 3_000L, "L1"),
            CastLyricLine(4_000L, 7_000L, "L2")
        )
        assertEquals(-1, CastTransitionMath.findActiveLyricLineIndex(lines, 500L))
        assertEquals(0, CastTransitionMath.findActiveLyricLineIndex(lines, 2_500L))
        assertEquals(1, CastTransitionMath.findActiveLyricLineIndex(lines, 6_000L))
    }

    @Test
    fun paletteExtractorExtractsBlueEmeraldAndMonochromePalettes() {
        val bluePixels = IntArray(100) { 0xFF1E88E5.toInt() }
        val bluePalette = CastPaletteExtractor.extractFromPixels(bluePixels)
        val blueAccentR = (bluePalette.accentArgb ushr 16) and 0xFF
        val blueAccentB = bluePalette.accentArgb and 0xFF
        assertTrue(blueAccentB > blueAccentR)

        val grayPixels = IntArray(100) { 0xFF666666.toInt() }
        val grayPalette = CastPaletteExtractor.extractFromPixels(grayPixels)
        assertEquals(0xFFD0D5DDL, grayPalette.accentArgb)
    }

    @Test
    fun helloEventSupportsActiveSessionSnapshotAndLegacyMinimalJson() {
        val activeHello = CastEvent.Hello(
            deviceName = "Freebox Player POP",
            protocolVersion = CAST_PROTOCOL_VERSION,
            appVersion = "1.0.0",
            isIdle = false,
            activeTrackId = "vid_xyz_123",
            activeTitle = "Unravel",
            activeAuthor = "TK",
            activeAlbum = "Fantastic Magic",
            activeArtworkUrl = "https://example.com/unravel.jpg",
            activePlaybackMode = "AUDIO",
            activePositionMs = 54_321L,
            activeDurationMs = 240_000L,
            activeIsPlaying = true,
            activeIsBuffering = false,
            activePlaybackSpeed = 1.25f,
            activeVolume = 0.75f,
            activeShowLyricsOnTv = true,
            activeShowRomaji = false,
            activePreloadedTrackId = "vid_next",
            activeStreamId = "stream_xyz_999",
            activeLoadNonce = 77L
        )
        val encoded = CastJsonCodec.encodeEvent(activeHello)
        val decoded = CastJsonCodec.decodeEvent(encoded) as? CastEvent.Hello
        assertEquals(activeHello, decoded)

        val legacyJson = """{"type":"hello","deviceName":"TV"}"""
        val decodedLegacy = CastJsonCodec.decodeEvent(legacyJson) as? CastEvent.Hello
        assertNotNull(decodedLegacy)
        assertEquals("TV", decodedLegacy?.deviceName)
        assertEquals(true, decodedLegacy?.isIdle)
        assertNull(decodedLegacy?.activeTrackId)
        assertNull(decodedLegacy?.activeStreamId)
        assertEquals(0L, decodedLegacy?.activeLoadNonce)
    }
}
