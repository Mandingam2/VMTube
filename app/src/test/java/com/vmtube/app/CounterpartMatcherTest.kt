package com.vmtube.app

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.util.CounterpartMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CounterpartMatcherTest {

    @Test
    fun upscalesGoogleAlbumThumbnailsOnly() {
        val smallYtm = "https://lh3.googleusercontent.com/abcXYZ=w120-h120-l90-rj"
        assertEquals(
            "https://lh3.googleusercontent.com/abcXYZ=w544-h544-l90-rj",
            CounterpartMatcher.upscaleGoogleThumbnail(smallYtm)
        )

        val smallYt3 = "https://yt3.googleusercontent.com/def123=s176-c-k-c0x00ffffff-no-rj"
        assertEquals(
            "https://yt3.googleusercontent.com/def123=w544-h544-l90-rj",
            CounterpartMatcher.upscaleGoogleThumbnail(smallYt3)
        )

        val ytThumb = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"
        assertEquals(ytThumb, CounterpartMatcher.upscaleGoogleThumbnail(ytThumb))
    }

    @Test
    fun cleansOfficialBoilerplateAndPreservesCjk() {
        assertEquals(
            "papaoutai",
            CounterpartMatcher.cleanTitle("Stromae - Papaoutai (Clip Officiel)", "StromaeVEVO")
        )
        assertEquals(
            "戒物",
            CounterpartMatcher.cleanTitle("Tani Yuuki「戒物」Official Music Video", "Tani Yuuki")
        )
        assertEquals(
            "believer remix",
            CounterpartMatcher.cleanTitle("Imagine Dragons - Believer (Remix) [Official Audio]", "ImagineDragons")
        )
    }

    @Test
    fun picksOfficialMusicVideoForSong() {
        val song = MediaItem(
            id = "song_kaibutsu",
            title = "戒物",
            author = "Tani Yuuki",
            durationSeconds = 228L,
            thumbnailUrl = "https://lh3.googleusercontent.com/art=w544-h544-l90-rj",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG
        )
        val cover = MediaItem(
            id = "cover_vid",
            title = "戒物 (Acoustic Cover)",
            author = "RandomSinger",
            durationSeconds = 225L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.VIDEO
        )
        val lyric = MediaItem(
            id = "lyric_vid",
            title = "Tani Yuuki - 戒物 (Lyric Video)",
            author = "Tani Yuuki",
            durationSeconds = 228L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.VIDEO
        )
        val officialMv = MediaItem(
            id = "mv_kaibutsu",
            title = "Tani Yuuki「戒物」Official Music Video",
            author = "Tani Yuuki",
            durationSeconds = 230L,
            thumbnailUrl = "https://i.ytimg.com/vi/mv_kaibutsu/hqdefault.jpg",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.VIDEO
        )

        val picked = CounterpartMatcher.pickBestVideoCounterpart(song, listOf(cover, lyric, officialMv))
        assertNotNull(picked)
        assertEquals("mv_kaibutsu", picked?.id)
    }

    @Test
    fun picksOfficialSongForMusicVideoEvenAcrossChannelAliases() {
        val ytVideo = MediaItem(
            id = "mv_believer",
            title = "Imagine Dragons - Believer (Official Music Video)",
            author = "ImagineDragonsVEVO",
            durationSeconds = 216L,
            thumbnailUrl = "https://i.ytimg.com/vi/mv_believer/hqdefault.jpg",
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.VIDEO
        )
        val wrongDurationSong = MediaItem(
            id = "song_short",
            title = "Believer",
            author = "Imagine Dragons",
            durationSeconds = 40L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG
        )
        val officialSong = MediaItem(
            id = "song_believer",
            title = "Believer",
            author = "Imagine Dragons",
            durationSeconds = 204L,
            thumbnailUrl = "https://lh3.googleusercontent.com/cover=w120-h120-l90-rj",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG
        )

        val picked = CounterpartMatcher.pickBestSongCounterpart(ytVideo, listOf(wrongDurationSong, officialSong))
        assertNotNull(picked)
        assertEquals("song_believer", picked?.id)
    }

    @Test
    fun rejectsFalsePositiveSongsForNonMusicVideos() {
        val gamingVideo = MediaItem(
            id = "gaming_1",
            title = "AYPIERRE - Legends Of Gaming France",
            author = "Aypierre",
            durationSeconds = 92L,
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.VIDEO
        )
        val longPodcast = MediaItem(
            id = "podcast_1",
            title = "Interview complète sur la musique 2026",
            author = "Zack Nani",
            durationSeconds = 3600L,
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.VIDEO
        )
        val unrelatedSong = MediaItem(
            id = "song_legends",
            title = "Legends Never Die",
            author = "Against The Current",
            durationSeconds = 175L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG
        )
        val matchedGaming = CounterpartMatcher.pickBestSongCounterpart(gamingVideo, listOf(unrelatedSong))
        assertNull(matchedGaming)

        val matchedPodcast = CounterpartMatcher.pickBestSongCounterpart(longPodcast, listOf(unrelatedSong))
        assertNull(matchedPodcast)
    }

    @Test
    fun normalizesLowResYouTubeAndQueryGoogleThumbnails() {
        val gWithQuery = "https://lh3.googleusercontent.com/art123=w60-h60-l90-rj?foo=bar"
        assertEquals(
            "https://lh3.googleusercontent.com/art123=w544-h544-l90-rj",
            CounterpartMatcher.normalizeHighResThumbnail(gWithQuery)
        )

        val ytCropped = "https://i.ytimg.com/vi/BnnbP7pCIvQ/hqdefault.jpg?sqp=-oaymwEbCKgBEF5IVfKriqkDDggBFQAAiEIYAXABwAEG&rs=AOn4CLAbc"
        assertEquals(
            "https://i.ytimg.com/vi/BnnbP7pCIvQ/hqdefault.jpg",
            CounterpartMatcher.normalizeHighResThumbnail(ytCropped)
        )

        val ytTiny = "https://i.ytimg.com/vi/BnnbP7pCIvQ/default.jpg"
        assertEquals(
            "https://i.ytimg.com/vi/BnnbP7pCIvQ/hqdefault.jpg",
            CounterpartMatcher.normalizeHighResThumbnail(ytTiny)
        )

        val yt720 = "https://i.ytimg.com/vi/BnnbP7pCIvQ/hq720.jpg?sqp=-oaymwEcCNAFEJQDSFXyq4qpAw4IARUAAIhCGAFwAcABBg=="
        assertEquals(yt720, CounterpartMatcher.normalizeHighResThumbnail(yt720))
    }

    @Test
    fun cleansPollutedTwoRowAuthorAndFrenchAvecFeature() {
        assertEquals(
            "dawid podsiadło",
            CounterpartMatcher.cleanAuthor("Chanson • Dawid Podsiadło • 50 M lectures")
        )
        assertEquals(
            "tani yuuki",
            CounterpartMatcher.cleanAuthor("Tani Yuuki • 1,4 M lectures")
        )
        assertEquals(
            "ender ember",
            CounterpartMatcher.cleanTitle("Ender Ember (avec TK (凛として時雨))", "Artist")
        )
    }

    @Test
    fun needsAudioCounterpartResolution_detectsVideoItemsAndSkipsResolvedSongs() {
        val songWithSquareArt = MediaItem(
            id = "song_1",
            title = "Bokurano",
            author = "Eve",
            thumbnailUrl = "https://lh3.googleusercontent.com/art=w544-h544-l90-rj",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG
        )
        assertEquals(false, CounterpartMatcher.needsAudioCounterpartResolution(songWithSquareArt))

        val videoAlreadyResolved = MediaItem(
            id = "vid_1",
            title = "Bokurano",
            author = "Eve",
            thumbnailUrl = "https://i.ytimg.com/vi/vid_1/hqdefault.jpg",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.VIDEO,
            counterpartAudioId = "song_1"
        )
        assertEquals(false, CounterpartMatcher.needsAudioCounterpartResolution(videoAlreadyResolved))

        val playlistItem = MediaItem(
            id = "PL_123",
            title = "Anime Mix",
            author = "User",
            thumbnailUrl = "https://i.ytimg.com/vi/vid_1/hqdefault.jpg",
            isPlaylist = true,
            playlistId = "PL_123"
        )
        assertEquals(false, CounterpartMatcher.needsAudioCounterpartResolution(playlistItem))

        val omvVideo = MediaItem(
            id = "vid_2",
            title = "Idol (Official Music Video)",
            author = "YOASOBI",
            thumbnailUrl = "https://i.ytimg.com/vi/vid_2/hqdefault.jpg",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.VIDEO
        )
        assertEquals(true, CounterpartMatcher.needsAudioCounterpartResolution(omvVideo))

        val unknownThumbItem = MediaItem(
            id = "yt_3",
            title = "Track",
            author = "Artist",
            thumbnailUrl = "https://i.ytimg.com/vi/yt_3/hqdefault.jpg",
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.UNKNOWN
        )
        assertEquals(true, CounterpartMatcher.needsAudioCounterpartResolution(unknownThumbItem))
    }

    @Test
    fun needsVideoCounterpartResolution_detectsArtTracksAndSkipsRegularVideosOrClips() {
        val songWithSquareArt = MediaItem(
            id = "song_1",
            title = "Bokurano",
            author = "Eve",
            thumbnailUrl = "https://lh3.googleusercontent.com/art=w544-h544-l90-rj",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG
        )
        assertEquals(true, CounterpartMatcher.needsVideoCounterpartResolution(songWithSquareArt))

        val ytmUnknown = MediaItem(
            id = "ytm_u1",
            title = "Song",
            author = "Artist",
            thumbnailUrl = "https://i.ytimg.com/vi/ytm_u1/hqdefault.jpg",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.UNKNOWN
        )
        assertEquals(true, CounterpartMatcher.needsVideoCounterpartResolution(ytmUnknown))

        val topicArtTrack = MediaItem(
            id = "topic_1",
            title = "Track",
            author = "Eve - Topic",
            thumbnailUrl = "https://i.ytimg.com/vi/topic_1/hqdefault.jpg",
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.UNKNOWN
        )
        assertEquals(true, CounterpartMatcher.needsVideoCounterpartResolution(topicArtTrack))

        val resolvedSong = songWithSquareArt.copy(counterpartVideoId = "mv_1")
        assertEquals(false, CounterpartMatcher.needsVideoCounterpartResolution(resolvedSong))

        val omvVideo = MediaItem(
            id = "vid_2",
            title = "Idol (Official Music Video)",
            author = "YOASOBI",
            thumbnailUrl = "https://i.ytimg.com/vi/vid_2/hqdefault.jpg",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.VIDEO
        )
        assertEquals(false, CounterpartMatcher.needsVideoCounterpartResolution(omvVideo))

        val regularYouTubeVideo = MediaItem(
            id = "vlog_1",
            title = "Let's Play",
            author = "Creator",
            thumbnailUrl = "https://i.ytimg.com/vi/vlog_1/hqdefault.jpg",
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.UNKNOWN
        )
        assertEquals(false, CounterpartMatcher.needsVideoCounterpartResolution(regularYouTubeVideo))

        val playlistItem = MediaItem(
            id = "PL_123",
            title = "Mix",
            author = "User",
            thumbnailUrl = "https://lh3.googleusercontent.com/art=w544-h544-l90-rj",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG,
            isPlaylist = true,
            playlistId = "PL_123"
        )
        assertEquals(false, CounterpartMatcher.needsVideoCounterpartResolution(playlistItem))
    }
}
