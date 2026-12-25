package com.vmtube.cast.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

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

        val plainZeroLines = listOf(
            CastLyricLine(0L, 0L, "Plain 1"),
            CastLyricLine(0L, 0L, "Plain 2"),
            CastLyricLine(0L, 0L, "Plain 3")
        )
        assertEquals(-1, CastTransitionMath.findActiveLyricLineIndex(plainZeroLines, 0L, "PLAIN"))
        assertEquals(-1, CastTransitionMath.findActiveLyricLineIndex(plainZeroLines, 60_000L, "PLAIN"))
        assertEquals(-1, CastTransitionMath.findActiveLyricLineIndex(plainZeroLines, 0L))

        val plainPayload = CastLyricsPayload(mediaId = "m1", syncType = "PLAIN", lines = lines)
        val syncedPayload = CastLyricsPayload(mediaId = "m2", syncType = "LINE", lines = lines)
        assertEquals(-1, CastTransitionMath.findActiveLyricLineIndex(plainPayload, 2_500L))
        assertEquals(0, CastTransitionMath.findActiveLyricLineIndex(syncedPayload, 2_500L))
        assertEquals(-1, CastTransitionMath.findActiveLyricLineIndex(null, 2_500L))

        assertEquals(0, CastTransitionMath.computeLyricScrollTargetIndex(-1, isPlain = false))
        assertEquals(0, CastTransitionMath.computeLyricScrollTargetIndex(0, isPlain = false))
        assertEquals(0, CastTransitionMath.computeLyricScrollTargetIndex(1, isPlain = false))
        assertEquals(3, CastTransitionMath.computeLyricScrollTargetIndex(5, isPlain = false))
        assertEquals(0, CastTransitionMath.computeLyricScrollTargetIndex(10, isPlain = true))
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

    @Test
    fun paletteExtractorExtractsDistinctMultiColorMeshFromBicolorArtwork() {
        val pixels = IntArray(100) { idx ->
            if (idx < 55) 0xFFE53935.toInt() else 0xFF1565C0.toInt()
        }
        val palette = CastPaletteExtractor.extractFromPixels(pixels)
        assertEquals(4, palette.meshColorsArgb.size)
        var hasRedDominant = false
        var hasBlueDominant = false
        var hasVividPeak = false
        for (argb in palette.meshColorsArgb) {
            val alpha = (argb ushr 24) and 0xFF
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            assertEquals(0xFFL, alpha)
            if (r > b + 40) hasRedDominant = true
            if (b > r + 40) hasBlueDominant = true
            if (maxOf(r, g, b) >= 150) hasVividPeak = true
        }
        assertTrue(hasRedDominant)
        assertTrue(hasBlueDominant)
        assertTrue(hasVividPeak)
    }

    @Test
    fun resolveMeshColorsFallsBackCleanlyForLegacyPaletteJson() {
        val legacyPaletteJson = """{"accentArgb":4293278022,"bgStartArgb":4280487957,"bgMidArgb":4279503630,"bgEndArgb":4278781704}"""
        val decoded = CastJsonCodec.json.decodeFromString<CastPaletteColors>(legacyPaletteJson)
        assertTrue(decoded.meshColorsArgb.isEmpty())
        val resolved = CastPaletteExtractor.resolveMeshColors(decoded)
        assertEquals(4, resolved.size)
        for (argb in resolved) {
            assertEquals(0xFFL, (argb ushr 24) and 0xFF)
        }
    }

    @Test
    fun ambientMeshMathProducesBoundedMovingPoses() {
        assertEquals(6, CastAmbientMeshMath.BLOB_COUNT)
        var hasPosDx = false
        var hasNegDx = false
        var hasPosDy = false
        var hasNegDy = false
        for (i in 0 until CastAmbientMeshMath.BLOB_COUNT) {
            val p0 = CastAmbientMeshMath.computeBlobPose(i, 0f)
            val p1 = CastAmbientMeshMath.computeBlobPose(i, 2f)
            assertTrue(p0.centerXFraction.isFinite() && p0.centerXFraction in -0.25f..1.25f)
            assertTrue(p0.centerYFraction.isFinite() && p0.centerYFraction in -0.25f..1.25f)
            assertTrue(p0.radiusFraction.isFinite() && p0.radiusFraction in 0.5f..1.3f)
            assertTrue(p0.scaleX.isFinite() && p0.scaleX > 0f)
            assertTrue(p0.scaleY.isFinite() && p0.scaleY > 0f)
            assertTrue(p0.rotationDeg.isFinite())

            assertTrue(p1.centerXFraction.isFinite() && p1.centerXFraction in -0.25f..1.25f)
            assertTrue(p1.centerYFraction.isFinite() && p1.centerYFraction in -0.25f..1.25f)
            assertTrue(p1.radiusFraction.isFinite() && p1.radiusFraction in 0.5f..1.3f)
            assertTrue(p1.scaleX.isFinite() && p1.scaleX > 0f)
            assertTrue(p1.scaleY.isFinite() && p1.scaleY > 0f)
            assertTrue(p1.rotationDeg.isFinite())

            val dx = p1.centerXFraction - p0.centerXFraction
            val dy = p1.centerYFraction - p0.centerYFraction
            if (dx > 0.02f) hasPosDx = true
            if (dx < -0.02f) hasNegDx = true
            if (dy > 0.02f) hasPosDy = true
            if (dy < -0.02f) hasNegDy = true
        }
        assertTrue(hasPosDx && hasNegDx && hasPosDy && hasNegDy)
    }

    @Test
    fun paletteExtractorTreatsNoisyBlackAndWhiteCoverAsMonochrome() {
        val pixels = IntArray(100) { idx ->
            when {
                idx < 45 -> 0xFF151216.toInt()
                idx < 70 -> 0xFF1C1821.toInt()
                idx < 85 -> 0xFF8A8A8A.toInt()
                else -> 0xFFEDEDED.toInt()
            }
        }
        val palette = CastPaletteExtractor.extractFromPixels(pixels)
        assertEquals(0xFFD0D5DDL, palette.accentArgb)
        assertEquals(4, palette.meshColorsArgb.size)
        for (argb in palette.meshColorsArgb) {
            val r = ((argb ushr 16) and 0xFF).toInt()
            val g = ((argb ushr 8) and 0xFF).toInt()
            val b = (argb and 0xFF).toInt()
            assertTrue(maxOf(r, g, b) - minOf(r, g, b) <= 16)
        }
    }

    @Test
    fun paletteExtractorIgnoresDarkJpegNoiseWhenRealColorPresent() {
        val pixels = IntArray(100) { idx ->
            if (idx < 75) 0xFF151217.toInt() else 0xFFE85D2A.toInt()
        }
        val palette = CastPaletteExtractor.extractFromPixels(pixels)
        val accentR = ((palette.accentArgb ushr 16) and 0xFF).toInt()
        val accentB = (palette.accentArgb and 0xFF).toInt()
        assertTrue(accentR > accentB + 40)

        val primaryMesh = palette.meshColorsArgb.first()
        val meshR = ((primaryMesh ushr 16) and 0xFF).toInt()
        val meshB = (primaryMesh and 0xFF).toInt()
        assertTrue(meshR > meshB + 40)
    }

    @Test
    fun paletteExtractorKeepsDarkSingleColorRedCoverCrimsonWithoutOrangeDrift() {
        val pixels = IntArray(100) { idx ->
            if (idx < 88) 0xFF040404.toInt() else 0xFFCC1212.toInt()
        }
        val palette = CastPaletteExtractor.extractFromPixels(pixels)
        assertEquals(4, palette.meshColorsArgb.size)
        var hasDarkShadow = false
        var hasVividCrimson = false
        for (argb in palette.meshColorsArgb) {
            val r = ((argb ushr 16) and 0xFF).toInt()
            val g = ((argb ushr 8) and 0xFF).toInt()
            val b = (argb and 0xFF).toInt()
            assertTrue("Expected crimson without orange/yellow drift for r=$r g=$g b=$b", g < r * 0.45)
            if (maxOf(r, g, b) <= 95) hasDarkShadow = true
            if (r >= 160) hasVividCrimson = true
        }
        assertTrue(hasDarkShadow)
        assertTrue(hasVividCrimson)
    }

    @Test
    fun ipv4FirstDnsPolicyReordersMixedAddressesAndPreservesIpv6OnlyFallback() {
        val v6a = InetAddress.getByName("2a00:1450:4007:81a::200e")
        val v6b = InetAddress.getByName("2a00:1450:4007:81b::200e")
        val v4a = InetAddress.getByName("142.250.74.206")
        val v4b = InetAddress.getByName("172.217.18.206")

        assertEquals(
            listOf(v4a, v4b, v6a, v6b),
            Ipv4FirstDnsPolicy.prioritizeIpv4(listOf(v6a, v4a, v6b, v4b))
        )

        val v6Only = listOf(v6a, v6b)
        assertEquals(v6Only, Ipv4FirstDnsPolicy.prioritizeIpv4(v6Only))

        val v4Only = listOf(v4a, v4b)
        assertEquals(v4Only, Ipv4FirstDnsPolicy.prioritizeIpv4(v4Only))

        assertEquals(emptyList<InetAddress>(), Ipv4FirstDnsPolicy.prioritizeIpv4(emptyList()))
        assertEquals(listOf(v6a), Ipv4FirstDnsPolicy.prioritizeIpv4(listOf(v6a)))
    }
}
