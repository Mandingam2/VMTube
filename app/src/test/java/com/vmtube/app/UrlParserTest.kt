package com.vmtube.app

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.util.ParsedInput
import com.vmtube.app.core.util.UrlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlParserTest {

    @Test
    fun parsesStandardWatchUrl() {
        val res = UrlParser.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertTrue(res is ParsedInput.Video)
        val vid = res as ParsedInput.Video
        assertEquals("dQw4w9WgXcQ", vid.videoId)
        assertEquals(ContentMode.YOUTUBE, vid.contentMode)
    }

    @Test
    fun parsesShortAndMusicAndShortsAndLiveUrls() {
        val shareText = "Check this out! https://youtu.be/abcDEF12345?si=xyz"
        val shortRes = UrlParser.parse(shareText) as ParsedInput.Video
        assertEquals("abcDEF12345", shortRes.videoId)

        val musicRes = UrlParser.parse("https://music.youtube.com/watch?v=9bZkp7q19f0") as ParsedInput.Video
        assertEquals("9bZkp7q19f0", musicRes.videoId)
        assertEquals(ContentMode.YOUTUBE_MUSIC, musicRes.contentMode)

        val shortsRes = UrlParser.parse("https://www.youtube.com/shorts/Z1234567890") as ParsedInput.Video
        assertEquals("Z1234567890", shortsRes.videoId)

        val liveRes = UrlParser.parse("https://www.youtube.com/live/L1234567890?feature=share") as ParsedInput.Video
        assertEquals("L1234567890", liveRes.videoId)
    }

    @Test
    fun parsesPlaylistAndMixUrls() {
        val plRes = UrlParser.parse("https://www.youtube.com/playlist?list=PL1234567890ABCDEF") as ParsedInput.PlaylistOrMix
        assertEquals("PL1234567890ABCDEF", plRes.playlistId)
        assertFalse(plRes.isMix)
        assertEquals(null, plRes.seedVideoId)

        val mixRes = UrlParser.parse("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ") as ParsedInput.PlaylistOrMix
        assertEquals("RDdQw4w9WgXcQ", mixRes.playlistId)
        assertEquals("dQw4w9WgXcQ", mixRes.seedVideoId)
        assertTrue(mixRes.isMix)
        assertEquals(ContentMode.YOUTUBE_MUSIC, mixRes.contentMode)

        val browsePl = UrlParser.parse("https://music.youtube.com/browse/VLOLAK5uy_test123") as ParsedInput.PlaylistOrMix
        assertEquals("OLAK5uy_test123", browsePl.playlistId)
        assertFalse(browsePl.isMix)
    }

    @Test
    fun parsesPlainSearchQueriesAndFormatsDurations() {
        val q = UrlParser.parse("daft punk instant crush", ContentMode.YOUTUBE_MUSIC)
        assertTrue(q is ParsedInput.SearchQuery)
        assertEquals("daft punk instant crush", (q as ParsedInput.SearchQuery).query)

        assertEquals("03:45", UrlParser.formatDuration(225))
        assertEquals("1:01:05", UrlParser.formatDuration(3665))
        assertEquals(225L, UrlParser.parseDurationText("3:45"))
        assertEquals("1.5 Mo", UrlParser.formatFileSize(1572864L))
    }

    @Test
    fun parsesExplicitHostModeTimestampsSearchUrlsAndBuildsShareUrls() {
        val ytWithFallbackMusic = UrlParser.parse(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=90",
            fallbackMode = ContentMode.YOUTUBE_MUSIC
        ) as ParsedInput.Video
        assertEquals(ContentMode.YOUTUBE, ytWithFallbackMusic.contentMode)
        assertEquals(90L, ytWithFallbackMusic.startSeconds)

        val shortWithFallbackMusic = UrlParser.parse(
            "https://youtu.be/abcDEF12345?t=1m30s",
            fallbackMode = ContentMode.YOUTUBE_MUSIC
        ) as ParsedInput.Video
        assertEquals(ContentMode.YOUTUBE, shortWithFallbackMusic.contentMode)
        assertEquals(90L, shortWithFallbackMusic.startSeconds)

        val musicWithHms = UrlParser.parse(
            "https://music.youtube.com/watch?v=9bZkp7q19f0&t=1h2m3s",
            fallbackMode = ContentMode.YOUTUBE
        ) as ParsedInput.Video
        assertEquals(ContentMode.YOUTUBE_MUSIC, musicWithHms.contentMode)
        assertEquals(3723L, musicWithHms.startSeconds)

        val startParam = UrlParser.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&start=45") as ParsedInput.Video
        assertEquals(45L, startParam.startSeconds)

        val searchResults = UrlParser.parse("https://www.youtube.com/results?search_query=lofi+beats") as ParsedInput.SearchQuery
        assertEquals("lofi beats", searchResults.query)

        val dualTrack = MediaItem(
            id = "aud123",
            title = "Bokurano",
            author = "Eve",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG,
            counterpartAudioId = "cpAud999",
            counterpartVideoId = "cpVid888"
        )
        assertEquals(
            "https://music.youtube.com/watch?v=cpAud999",
            UrlParser.buildShareUrl(dualTrack, PlaybackMode.AUDIO)
        )
        assertEquals(
            "https://www.youtube.com/watch?v=cpVid888",
            UrlParser.buildShareUrl(dualTrack, PlaybackMode.VIDEO)
        )

        val ytVideoAsAudio = MediaItem(
            id = "ytVid456",
            title = "Podcast",
            author = "Creator",
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.VIDEO
        )
        assertEquals(
            "https://www.youtube.com/watch?v=ytVid456",
            UrlParser.buildShareUrl(ytVideoAsAudio, PlaybackMode.AUDIO)
        )

        val playlist = MediaItem(
            id = "PL_test_123",
            title = "My Playlist",
            author = "User",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            isPlaylist = true,
            playlistId = "PL_test_123"
        )
        assertEquals(
            "https://music.youtube.com/playlist?list=PL_test_123",
            UrlParser.buildShareUrl(playlist, PlaybackMode.AUDIO)
        )
    }

    @Test
    fun playlistDetection_recognizesPlaylistsMixesAndPreservesVideoIds() {
        assertTrue(UrlParser.isProbablePlaylistId("PLEVgQsTBmqy91U5wXbxgYkEa4KysOJmLU"))
        assertTrue(UrlParser.isProbablePlaylistId("PLHD44KRu8Ods"))
        assertTrue(UrlParser.isProbablePlaylistId("VLPL_abc1234567"))
        assertTrue(UrlParser.isProbablePlaylistId("RDCLAK5uy_n0123456"))
        assertTrue(UrlParser.isProbablePlaylistId("LM"))

        assertFalse(UrlParser.isProbablePlaylistId("dQw4w9WgXcQ"))
        assertFalse(UrlParser.isProbablePlaylistId("PL123456789"))

        val mislabeledPlaylist = MediaItem(
            id = "PLEVgQsTBmqy91U5wXbxgYkEa4KysOJmLU",
            title = "Anime OST",
            author = "Uploader",
            isPlaylist = false
        )
        assertTrue(UrlParser.isPlaylistMediaItem(mislabeledPlaylist))

        val normalVideo = MediaItem(
            id = "dQw4w9WgXcQ",
            title = "Normal Video",
            author = "Channel",
            isPlaylist = false
        )
        assertFalse(UrlParser.isPlaylistMediaItem(normalVideo))

        val mixWithSeed = MediaItem(
            id = "VLPLabc1234567890",
            title = "Mix",
            author = "YouTube",
            url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLabc1234567890",
            isPlaylist = true,
            playlistId = "VLPLabc1234567890"
        )
        val (plId, seedVid) = UrlParser.resolvePlaylistOpenTarget(mixWithSeed)
        assertEquals("PLabc1234567890", plId)
        assertEquals("dQw4w9WgXcQ", seedVid)
    }
}
