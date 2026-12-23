package com.vmtube.app

import com.vmtube.app.core.model.AppColorTheme
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.core.util.DownloadStoragePolicy
import com.vmtube.app.core.util.PrivacyPolicy
import com.vmtube.app.core.util.StorageDestination
import com.vmtube.app.core.util.WatchProgressPolicy
import com.vmtube.app.ui.theme.ArtworkThemeExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V120FeaturesTest {

    @Test
    fun watchProgressPolicy_tracksOnlyEligibleVideosAndHandlesNearEndRestart() {
        val ytVideo = MediaItem(
            id = "vid_1",
            title = "Animation",
            author = "Creator",
            durationSeconds = 600L,
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.VIDEO
        )
        val ytMusicSong = MediaItem(
            id = "song_1",
            title = "Track",
            author = "Artist",
            durationSeconds = 210L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG
        )
        val playlistItem = ytVideo.copy(id = "pl_1", isPlaylist = true)

        assertTrue(WatchProgressPolicy.isVideoProgressEligible(ytVideo, PlaybackMode.VIDEO))
        assertTrue(WatchProgressPolicy.isVideoProgressEligible(ytVideo, PlaybackMode.AUDIO))
        assertFalse(WatchProgressPolicy.isVideoProgressEligible(ytMusicSong, PlaybackMode.AUDIO))
        assertTrue(WatchProgressPolicy.isVideoProgressEligible(ytMusicSong, PlaybackMode.VIDEO))
        assertFalse(WatchProgressPolicy.isVideoProgressEligible(playlistItem, PlaybackMode.VIDEO))

        // Long video near-end checks (600s)
        assertFalse(WatchProgressPolicy.isNearEnd(positionMs = 550_000L, durationMs = 600_000L))
        assertTrue(WatchProgressPolicy.isNearEnd(positionMs = 575_000L, durationMs = 600_000L)) // 95.8%
        assertTrue(WatchProgressPolicy.isNearEnd(positionMs = 592_000L, durationMs = 600_000L)) // 8s remaining

        // Short 30s clip
        assertFalse(WatchProgressPolicy.isNearEnd(positionMs = 20_000L, durationMs = 30_000L))
        assertTrue(WatchProgressPolicy.isNearEnd(positionMs = 26_000L, durationMs = 30_000L)) // 4s remaining

        // Red bar fraction checks
        assertNull(
            WatchProgressPolicy.resolveProgressBarFraction(
                local = VideoWatchProgress("vid_1", positionMs = 2_000L, durationMs = 600_000L)
            )
        )
        val halfFrac = WatchProgressPolicy.resolveProgressBarFraction(
            local = VideoWatchProgress("vid_1", positionMs = 300_000L, durationMs = 600_000L)
        )
        assertNotNull(halfFrac)
        assertEquals(0.5f, halfFrac!!, 0.001f)

        assertEquals(
            1f,
            WatchProgressPolicy.resolveProgressBarFraction(
                local = VideoWatchProgress("vid_1", positionMs = 595_000L, durationMs = 600_000L, completed = true)
            )!!,
            0.001f
        )
        assertEquals(
            0.42f,
            WatchProgressPolicy.resolveProgressBarFraction(
                local = null,
                remoteWatchedPercentHint = 42
            )!!,
            0.001f
        )
        assertEquals(
            1f,
            WatchProgressPolicy.resolveProgressBarFraction(
                local = null,
                remoteWatchedPercentHint = 97
            )!!,
            0.001f
        )

        // Resume position checks
        assertEquals(
            125_000L,
            WatchProgressPolicy.resolveResumePositionMs(
                local = VideoWatchProgress("vid_1", positionMs = 125_000L, durationMs = 600_000L),
                remoteWatchedPercentHint = null,
                itemDurationSeconds = 600L,
                explicitStartPositionMs = 0L,
                isVideoEligible = true
            )
        )
        // Too early (< 5s) -> start from 0
        assertEquals(
            0L,
            WatchProgressPolicy.resolveResumePositionMs(
                local = VideoWatchProgress("vid_1", positionMs = 3_500L, durationMs = 600_000L),
                remoteWatchedPercentHint = null,
                itemDurationSeconds = 600L,
                explicitStartPositionMs = 0L,
                isVideoEligible = true
            )
        )
        // Near end / completed -> restart at 0!
        assertEquals(
            0L,
            WatchProgressPolicy.resolveResumePositionMs(
                local = VideoWatchProgress("vid_1", positionMs = 593_000L, durationMs = 600_000L, completed = true),
                remoteWatchedPercentHint = null,
                itemDurationSeconds = 600L,
                explicitStartPositionMs = 0L,
                isVideoEligible = true
            )
        )
        assertEquals(
            0L,
            WatchProgressPolicy.resolveResumePositionMs(
                local = VideoWatchProgress("vid_1", positionMs = 593_000L, durationMs = 600_000L, completed = false),
                remoteWatchedPercentHint = null,
                itemDurationSeconds = 600L,
                explicitStartPositionMs = 0L,
                isVideoEligible = true
            )
        )
        // Explicit timestamp always wins
        assertEquals(
            42_000L,
            WatchProgressPolicy.resolveResumePositionMs(
                local = VideoWatchProgress("vid_1", positionMs = 593_000L, durationMs = 600_000L, completed = true),
                remoteWatchedPercentHint = null,
                itemDurationSeconds = 600L,
                explicitStartPositionMs = 42_000L,
                isVideoEligible = true
            )
        )
        // Non-eligible audio song never auto-resumes
        assertEquals(
            0L,
            WatchProgressPolicy.resolveResumePositionMs(
                local = VideoWatchProgress("song_1", positionMs = 90_000L, durationMs = 210_000L),
                remoteWatchedPercentHint = 50,
                itemDurationSeconds = 210L,
                explicitStartPositionMs = 0L,
                isVideoEligible = false
            )
        )
        // Remote hint fallback when no local entry yet
        assertEquals(
            120_000L,
            WatchProgressPolicy.resolveResumePositionMs(
                local = null,
                remoteWatchedPercentHint = 20,
                itemDurationSeconds = 600L,
                explicitStartPositionMs = 0L,
                isVideoEligible = true
            )
        )

        // Record builder
        assertNull(WatchProgressPolicy.buildUpdatedRecord("vid_1", positionMs = 2_500L, durationMs = 600_000L))
        val midRecord = WatchProgressPolicy.buildUpdatedRecord("vid_1", positionMs = 90_000L, durationMs = 600_000L)
        assertNotNull(midRecord)
        assertFalse(midRecord!!.completed)
        assertEquals(90_000L, midRecord.positionMs)

        val endRecord = WatchProgressPolicy.buildUpdatedRecord("vid_1", positionMs = 594_000L, durationMs = 600_000L)
        assertNotNull(endRecord)
        assertTrue(endRecord!!.completed)
        assertEquals(600_000L, endRecord.positionMs)

        val forcedEnd = WatchProgressPolicy.buildUpdatedRecord("vid_1", positionMs = 598_000L, durationMs = 600_000L, forceCompleted = true)
        assertNotNull(forcedEnd)
        assertTrue(forcedEnd!!.completed)
        assertEquals(600_000L, forcedEnd.positionMs)
    }

    @Test
    fun privacyPolicy_respectsPrivateBrowsingForWatchProgress() {
        assertTrue(PrivacyPolicy.shouldRecordWatchProgress(privateBrowsing = false))
        assertFalse(PrivacyPolicy.shouldRecordWatchProgress(privateBrowsing = true))
    }

    @Test
    fun artworkThemeExtractor_adaptsToChromaticContrastAndMonochromePixels() {
        val w = 24
        val h = 24

        // 1. Vibrant blue 16:9-like thumbnail with black top/bottom letterbox bars
        val blueLetterboxed = IntArray(w * h) { idx ->
            val y = idx / w
            if (y < 4 || y >= h - 4) 0xFF000000.toInt() else 0xFF1E88E5.toInt()
        }
        val bluePalette = ArtworkThemeExtractor.extractPaletteFromPixels(blueLetterboxed, w, h)
        assertTrue(bluePalette.primaryYouTubeDark.blue > bluePalette.primaryYouTubeDark.red)
        assertTrue(bluePalette.primaryYouTubeDark.blue > bluePalette.primaryYouTubeDark.green)
        assertTrue(ArtworkThemeExtractor.relativeLuminance(bluePalette.onPrimaryDark) > 0.8f)

        // 2. Vibrant red artwork
        val redPixels = IntArray(w * h) { 0xFFE53935.toInt() }
        val redPalette = ArtworkThemeExtractor.extractPaletteFromPixels(redPixels, w, h)
        assertTrue(redPalette.primaryYouTubeDark.red > redPalette.primaryYouTubeDark.blue)
        assertTrue(redPalette.primaryYouTubeDark.red > redPalette.primaryYouTubeDark.green)

        // 3. Bright yellow cover art -> must pick dark readable text ink on primary
        val yellowPixels = IntArray(w * h) { 0xFFFFEB3B.toInt() }
        val yellowPalette = ArtworkThemeExtractor.extractPaletteFromPixels(yellowPixels, w, h)
        assertTrue(ArtworkThemeExtractor.relativeLuminance(yellowPalette.onPrimaryDark) < 0.08f)

        // 4. Monochrome B&W cover art -> crisp monochrome slate palette
        val monoPixels = IntArray(w * h) { idx ->
            if (idx % 2 == 0) 0xFF202020.toInt() else 0xFFDCDCDC.toInt()
        }
        val monoPalette = ArtworkThemeExtractor.extractPaletteFromPixels(monoPixels, w, h)
        assertEquals(AppColorTheme.MIDNIGHT_MONO, monoPalette.theme)
    }

    @Test
    fun artworkThemeExtractor_ignoresDarkJpegTintOnMonochromeCovers() {
        val w = 24
        val h = 24
        val total = w * h
        val pixels = IntArray(total) { idx ->
            when {
                idx < (total * 0.45f).toInt() -> 0xFF151216.toInt()
                idx < (total * 0.75f).toInt() -> 0xFF211C26.toInt()
                else -> 0xFFEEEEEE.toInt()
            }
        }
        val palette = ArtworkThemeExtractor.extractPaletteFromPixels(pixels, w, h)
        assertEquals(AppColorTheme.MIDNIGHT_MONO, palette.theme)
    }

    @Test
    fun artworkThemeExtractor_keepsCrimsonRedFromDriftingIntoOrange() {
        val w = 24
        val h = 24
        val total = w * h
        val pixels = IntArray(total) { idx ->
            if (idx < (total * 0.85f).toInt()) 0xFF050505.toInt() else 0xFFCC1010.toInt()
        }
        val palette = ArtworkThemeExtractor.extractPaletteFromPixels(pixels, w, h)
        assertTrue(palette.primaryMusicDark.red > 0.70f)
        assertTrue(palette.primaryMusicDark.green < 0.35f)
    }

    @Test
    fun downloadStoragePolicy_routesAudioAndVideoIndependentlyAndDetectsProtectedUris() {
        val safUri = "content://com.android.externalstorage.documents/tree/primary%3AVMTube"

        // Protected audio + unprotected video (with SAF)
        assertEquals(
            StorageDestination.PROTECTED_PRIVATE,
            DownloadStoragePolicy.resolveDestination(
                isVideo = false,
                protectVideo = false,
                protectAudio = true,
                treeUriString = safUri
            )
        )
        assertEquals(
            StorageDestination.PUBLIC_SAF,
            DownloadStoragePolicy.resolveDestination(
                isVideo = true,
                protectVideo = false,
                protectAudio = true,
                treeUriString = safUri
            )
        )

        // Unprotected audio + protected video (no SAF)
        assertEquals(
            StorageDestination.PUBLIC_MEDIA_STORE_AUDIO,
            DownloadStoragePolicy.resolveDestination(
                isVideo = false,
                protectVideo = true,
                protectAudio = false,
                treeUriString = null
            )
        )
        assertEquals(
            StorageDestination.PROTECTED_PRIVATE,
            DownloadStoragePolicy.resolveDestination(
                isVideo = true,
                protectVideo = true,
                protectAudio = false,
                treeUriString = safUri
            )
        )

        // Unprotected video (no SAF) -> MediaStore.Video (Movies/VMTube -> Gallery/Albums)
        assertEquals(
            StorageDestination.PUBLIC_MEDIA_STORE_VIDEO,
            DownloadStoragePolicy.resolveDestination(
                isVideo = true,
                protectVideo = false,
                protectAudio = false,
                treeUriString = null
            )
        )

        val protectedVideoUri = "file:///data/user/0/com.vmtube.app/files/protected_media/video/clip.mp4"
        val protectedAudioUri = "file:///data/user/0/com.vmtube.app/files/protected_media/audio/song.mp3"
        val publicAudioUri = "content://media/external/audio/media/42"

        assertTrue(DownloadStoragePolicy.isProtectedUri(protectedVideoUri))
        assertTrue(DownloadStoragePolicy.isProtectedUri(protectedAudioUri))
        assertFalse(DownloadStoragePolicy.isProtectedUri(publicAudioUri))
        assertFalse(DownloadStoragePolicy.isProtectedUri(safUri))
        assertFalse(DownloadStoragePolicy.isProtectedUri(null))

        val mixedMedia = DownloadedMedia(
            mediaId = "mix_1",
            title = "Song & Clip",
            author = "Artist",
            videoUri = "content://media/external/video/media/99",
            audioUri = protectedAudioUri
        )
        assertFalse(mixedMedia.isVideoProtected)
        assertTrue(mixedMedia.isAudioProtected)
        assertTrue(mixedMedia.hasAnyProtected)
    }
}
