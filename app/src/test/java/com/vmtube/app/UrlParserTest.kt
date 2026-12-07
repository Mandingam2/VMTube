package com.vmtube.app

import com.vmtube.app.core.model.ContentMode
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
}
