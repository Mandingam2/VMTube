package com.vmtube.app

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.CounterpartOverride
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.util.CounterpartOverridePolicy
import com.vmtube.app.data.network.CounterpartMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterpartOverridePolicyTest {

    @Test
    fun applyOverrideReplacesIdsNormalizesThumbsAndSanitizesAlbum() {
        val base = MediaItem(
            id = "track000001",
            title = "IGNITE",
            author = "JO1",
            album = "24 M lectures",
            thumbnailUrl = "https://lh3.googleusercontent.com/orig=w120-h120-l90-rj",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG
        )
        val override = CounterpartOverride(
            mediaId = "track000001",
            audioId = "audioMan001",
            audioThumbnailUrl = "https://lh3.googleusercontent.com/manualArt=w120-h120-l90-rj",
            videoId = "videoMan001",
            videoThumbnailUrl = "https://i.ytimg.com/vi/videoMan001/mqdefault.jpg",
            album = "24 M lectures",
            updatedAt = 100L
        )

        val applied = CounterpartOverridePolicy.applyOverride(base, override)
        assertEquals("audioMan001", applied.counterpartAudioId)
        assertEquals(
            "https://lh3.googleusercontent.com/manualArt=w544-h544-l90-rj",
            applied.counterpartAudioThumbnailUrl
        )
        assertEquals("videoMan001", applied.counterpartVideoId)
        assertEquals(
            "https://i.ytimg.com/vi/videoMan001/hqdefault.jpg",
            applied.counterpartVideoThumbnailUrl
        )
        assertNull(applied.album)
    }

    @Test
    fun mergeAutomaticMatchPreservesManualOverrideWhileFillingUnpinnedSide() {
        val item = MediaItem(
            id = "vidPrimary1",
            title = "Clip Test",
            author = "Artist",
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.VIDEO
        )
        val manualVideoOnly = CounterpartOverride(
            mediaId = "vidPrimary1",
            videoId = "customClip1",
            videoThumbnailUrl = "https://i.ytimg.com/vi/customClip1/hqdefault.jpg",
            updatedAt = 200L
        )
        val autoMatch = CounterpartMatch(
            audioId = "autoSong123",
            audioThumbnailUrl = "https://lh3.googleusercontent.com/song=w544-h544-l90-rj",
            videoId = "wrongAutoVid",
            videoThumbnailUrl = "https://i.ytimg.com/vi/wrongAutoVid/hqdefault.jpg",
            album = "Real Album"
        )

        val merged = CounterpartOverridePolicy.mergeAutomaticMatch(item, autoMatch, manualVideoOnly)
        assertEquals("customClip1", merged.counterpartVideoId)
        assertEquals("https://i.ytimg.com/vi/customClip1/hqdefault.jpg", merged.counterpartVideoThumbnailUrl)
        assertEquals("autoSong123", merged.counterpartAudioId)
        assertEquals("https://lh3.googleusercontent.com/song=w544-h544-l90-rj", merged.counterpartAudioThumbnailUrl)
        assertEquals("Real Album", merged.album)
        assertTrue(CounterpartOverridePolicy.shouldAllowAutoAudioUpgrade(manualVideoOnly))
    }

    @Test
    fun manualAudioOverrideBlocksAutomaticAudioStreamUpgrade() {
        val manualAudio = CounterpartOverride(
            mediaId = "item1",
            audioId = "chosenAudio1",
            audioThumbnailUrl = "https://lh3.googleusercontent.com/a=w544-h544-l90-rj"
        )
        assertFalse(CounterpartOverridePolicy.shouldAllowAutoAudioUpgrade(manualAudio))
        assertTrue(CounterpartOverridePolicy.shouldAllowAutoAudioUpgrade(null))
    }

    @Test
    fun buildUpdatedOverrideKeepsOppositeSideIntact() {
        val existing = CounterpartOverride(
            mediaId = "mainItem",
            audioId = "keepAudio1",
            audioThumbnailUrl = "https://lh3.googleusercontent.com/keep=w544-h544-l90-rj",
            album = "Keep Album",
            updatedAt = 10L
        )
        val chosenVideo = MediaItem(
            id = "newVideo999",
            title = "Official MV",
            author = "Channel",
            thumbnailUrl = "https://i.ytimg.com/vi/newVideo999/default.jpg",
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.VIDEO
        )

        val updated = CounterpartOverridePolicy.buildUpdatedOverride(
            existing = existing,
            mediaId = "mainItem",
            targetMode = PlaybackMode.VIDEO,
            candidate = chosenVideo,
            nowMs = 999L
        )
        assertEquals("keepAudio1", updated.audioId)
        assertEquals("Keep Album", updated.album)
        assertEquals("newVideo999", updated.videoId)
        assertEquals("https://i.ytimg.com/vi/newVideo999/hqdefault.jpg", updated.videoThumbnailUrl)
        assertEquals(999L, updated.updatedAt)
    }

    @Test
    fun buildReciprocalOverrideSkipsSameIdAndRespectsExistingManualLock() {
        val song = MediaItem(
            id = "songId12345",
            title = "Track",
            author = "Artist",
            album = "My Album",
            thumbnailUrl = "https://lh3.googleusercontent.com/art=w544-h544-l90-rj",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG
        )
        val pickedVideo = MediaItem(
            id = "videoId9999",
            title = "Track MV",
            author = "Artist",
            thumbnailUrl = "https://i.ytimg.com/vi/videoId9999/hqdefault.jpg",
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.VIDEO
        )

        val reciprocal = CounterpartOverridePolicy.buildReciprocalOverrideIfEligible(
            sourceItem = song,
            targetMode = PlaybackMode.VIDEO,
            candidate = pickedVideo,
            existingOnCandidate = null,
            nowMs = 500L
        )
        assertNotNull(reciprocal)
        assertEquals("videoId9999", reciprocal!!.mediaId)
        assertEquals("songId12345", reciprocal.audioId)
        assertEquals("My Album", reciprocal.album)

        val lockedCandidate = CounterpartOverride(
            mediaId = "videoId9999",
            audioId = "explicitUserAudio",
            audioThumbnailUrl = "https://lh3.googleusercontent.com/x=w544-h544-l90-rj"
        )
        assertNull(
            CounterpartOverridePolicy.buildReciprocalOverrideIfEligible(
                sourceItem = song,
                targetMode = PlaybackMode.VIDEO,
                candidate = pickedVideo,
                existingOnCandidate = lockedCandidate
            )
        )

        assertNull(
            CounterpartOverridePolicy.buildReciprocalOverrideIfEligible(
                sourceItem = song,
                targetMode = PlaybackMode.VIDEO,
                candidate = song,
                existingOnCandidate = null
            )
        )
    }

    @Test
    fun clearOverrideSideRemovesOneSideAndDeletesWhenEmpty() {
        val both = CounterpartOverride(
            mediaId = "m1",
            audioId = "a1",
            audioThumbnailUrl = "https://example.com/a.jpg",
            videoId = "v1",
            videoThumbnailUrl = "https://example.com/v.jpg",
            album = "Alb",
            updatedAt = 1L
        )

        val onlyAudioLeft = CounterpartOverridePolicy.clearOverrideSide(both, PlaybackMode.VIDEO, nowMs = 2L)
        assertNotNull(onlyAudioLeft)
        assertEquals("a1", onlyAudioLeft!!.audioId)
        assertNull(onlyAudioLeft.videoId)
        assertEquals("Alb", onlyAudioLeft.album)

        val emptyAfterSecondClear = CounterpartOverridePolicy.clearOverrideSide(onlyAudioLeft, PlaybackMode.AUDIO, nowMs = 3L)
        assertNull(emptyAfterSecondClear)
    }

    @Test
    fun manualSearchQueryProducesCleanQueryWithoutOfficialVideoSuffix() {
        val song = MediaItem(
            id = "s1",
            title = "Papaoutai (Clip Officiel)",
            author = "Stromae",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG
        )
        val q = CounterpartOverridePolicy.buildManualSearchQuery(song, PlaybackMode.VIDEO)
        assertEquals("papaoutai stromae", q)
        assertFalse(q.contains("official music video", ignoreCase = true))
    }

    @Test
    fun shouldAllowAutoVideoUpgrade_respectsManualVideoOverride() {
        assertTrue(CounterpartOverridePolicy.shouldAllowAutoVideoUpgrade(null))

        val onlyAudioOverride = CounterpartOverride(
            mediaId = "m1",
            audioId = "customAudio",
            audioThumbnailUrl = "https://lh3.googleusercontent.com/a=w544-h544-l90-rj"
        )
        assertTrue(CounterpartOverridePolicy.shouldAllowAutoVideoUpgrade(onlyAudioOverride))

        val manualVideoOverride = CounterpartOverride(
            mediaId = "m1",
            videoId = "customVideo",
            videoThumbnailUrl = "https://i.ytimg.com/vi/customVideo/hqdefault.jpg"
        )
        assertFalse(CounterpartOverridePolicy.shouldAllowAutoVideoUpgrade(manualVideoOverride))
    }
}
