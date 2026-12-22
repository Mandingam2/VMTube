package com.vmtube.tvreceiver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvVideoCodecPolicyTest {

    @Test
    fun blocksSoftwareAv1WhenNoHardwareAv1Exists() {
        val result = TvVideoCodecPolicy.filterVideoDecoders(
            mimeType = "video/av01",
            decoders = listOf(
                VideoDecoderCandidate("c2.android.av1.decoder", hardwareAccelerated = false, softwareOnly = true)
            ),
            nameOf = { it.name },
            isHardware = { it.hardwareAccelerated },
            isSoftwareOnly = { it.softwareOnly }
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun keepsHardwareAv1WhenPresent() {
        val hwAv1 = VideoDecoderCandidate("c2.amlogic.av1.decoder.hw", hardwareAccelerated = true, softwareOnly = false)
        val swAv1 = VideoDecoderCandidate("c2.android.av1.decoder", hardwareAccelerated = false, softwareOnly = true)
        val result = TvVideoCodecPolicy.filterVideoDecoders(
            mimeType = "video/av01",
            decoders = listOf(swAv1, hwAv1),
            nameOf = { it.name },
            isHardware = { it.hardwareAccelerated },
            isSoftwareOnly = { it.softwareOnly }
        )
        assertEquals(listOf(hwAv1), result)
    }

    @Test
    fun filtersSoftwareDecodersWhenHardwareAvcVp9HevcPresent() {
        val hwAvc = VideoDecoderCandidate("OMX.amlogic.avc.decoder.awesome2", hardwareAccelerated = true, softwareOnly = false)
        val swAvc = VideoDecoderCandidate("OMX.google.h264.decoder", hardwareAccelerated = false, softwareOnly = true)
        val result = TvVideoCodecPolicy.filterVideoDecoders(
            mimeType = "video/avc",
            decoders = listOf(swAvc, hwAvc),
            nameOf = { it.name },
            isHardware = { it.hardwareAccelerated },
            isSoftwareOnly = { it.softwareOnly }
        )
        assertEquals(listOf(hwAvc), result)
    }

    @Test
    fun keepsSoftwareFallbackForNonAv1WhenZeroHardwareDecodersExist() {
        val swAvc = VideoDecoderCandidate("OMX.google.h264.decoder", hardwareAccelerated = false, softwareOnly = true)
        val result = TvVideoCodecPolicy.filterVideoDecoders(
            mimeType = "video/avc",
            decoders = listOf(swAvc),
            nameOf = { it.name },
            isHardware = { it.hardwareAccelerated },
            isSoftwareOnly = { it.softwareOnly }
        )
        assertEquals(listOf(swAvc), result)
    }

    @Test
    fun softwareCodecNameDetectionMatchesPrefixesAndMarkers() {
        assertTrue(TvVideoCodecPolicy.isSoftwareCodecName("OMX.google.vp9.decoder"))
        assertTrue(TvVideoCodecPolicy.isSoftwareCodecName("c2.android.av1.decoder"))
        assertTrue(TvVideoCodecPolicy.isSoftwareCodecName("c2.vendor.sw.avc.decoder"))
        assertFalse(TvVideoCodecPolicy.isSoftwareCodecName("OMX.amlogic.avc.decoder.awesome2"))
    }

    @Test
    fun resolveEffectiveTvMaxHeightRespectsExplicitAndClampsDefault() {
        assertEquals(720, TvVideoCodecPolicy.resolveEffectiveTvMaxHeight(720, 1080))
        assertEquals(1080, TvVideoCodecPolicy.resolveEffectiveTvMaxHeight(null, 720))
        assertEquals(1080, TvVideoCodecPolicy.resolveEffectiveTvMaxHeight(0, 1080))
        assertEquals(1440, TvVideoCodecPolicy.resolveEffectiveTvMaxHeight(null, 1440))
        assertEquals(2160, TvVideoCodecPolicy.resolveEffectiveTvMaxHeight(null, 4320))
    }

    @Test
    fun standbyDeckPreparationSkipsVideoModeAndPreservesAudioMode() {
        assertFalse(TvVideoCodecPolicy.shouldPrepareStandbyDeck("VIDEO"))
        assertFalse(TvVideoCodecPolicy.shouldPrepareStandbyDeck("video"))
        assertTrue(TvVideoCodecPolicy.shouldPrepareStandbyDeck("AUDIO"))
        assertTrue(TvVideoCodecPolicy.shouldPrepareStandbyDeck("audio"))
    }

    @Test
    fun activeDeckRecreationTriggersOnlyAfterVideoSession() {
        assertTrue(TvVideoCodecPolicy.shouldRecreateActiveDeck(previousDeckUsedVideo = true))
        assertFalse(TvVideoCodecPolicy.shouldRecreateActiveDeck(previousDeckUsedVideo = false))
    }
}
