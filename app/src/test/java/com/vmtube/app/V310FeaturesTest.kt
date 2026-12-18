package com.vmtube.app

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.HistorySyncMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.util.CounterpartMatcher
import com.vmtube.app.core.util.DiscordActivityButton
import com.vmtube.app.core.util.DiscordButtonWireFormat
import com.vmtube.app.core.util.DiscordRpcPayloadBuilder
import com.vmtube.app.core.util.NetworkDownloadPolicy
import com.vmtube.app.core.util.NetworkTransportKind
import com.vmtube.app.core.util.PrivacyPolicy
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V310FeaturesTest {

    @Test
    fun networkDownloadPolicy_blocksCellularUnlessAllowed() {
        assertTrue(NetworkDownloadPolicy.isDownloadAllowed(NetworkTransportKind.UNMETERED_WIFI, allowMobileData = false))
        assertTrue(NetworkDownloadPolicy.isDownloadAllowed(NetworkTransportKind.UNMETERED_WIFI, allowMobileData = true))

        assertFalse(NetworkDownloadPolicy.isDownloadAllowed(NetworkTransportKind.CELLULAR_MOBILE, allowMobileData = false))
        assertTrue(NetworkDownloadPolicy.isDownloadAllowed(NetworkTransportKind.CELLULAR_MOBILE, allowMobileData = true))

        assertFalse(NetworkDownloadPolicy.isDownloadAllowed(NetworkTransportKind.OFFLINE, allowMobileData = false))
        assertFalse(NetworkDownloadPolicy.isDownloadAllowed(NetworkTransportKind.OFFLINE, allowMobileData = true))

        assertTrue(NetworkDownloadPolicy.shouldWaitForWifi(NetworkTransportKind.CELLULAR_MOBILE, allowMobileData = false))
        assertFalse(NetworkDownloadPolicy.shouldWaitForWifi(NetworkTransportKind.CELLULAR_MOBILE, allowMobileData = true))
        assertFalse(NetworkDownloadPolicy.shouldWaitForWifi(NetworkTransportKind.UNMETERED_WIFI, allowMobileData = false))
        assertFalse(NetworkDownloadPolicy.shouldWaitForWifi(NetworkTransportKind.OFFLINE, allowMobileData = false))
    }

    @Test
    fun privacyPolicy_suppressesCookiesHistorySearchAndSessionPersistenceWhenPrivate() {
        val cookie = "SID=abc; SAPISID=xyz"
        assertNull(PrivacyPolicy.effectiveGoogleCookie(cookie, privateBrowsing = true))
        assertEquals(cookie, PrivacyPolicy.effectiveGoogleCookie(cookie, privateBrowsing = false))

        assertFalse(PrivacyPolicy.shouldRecordLocalHistory(privateBrowsing = true, isSignedIn = false, historySyncMode = HistorySyncMode.BOTH))
        assertFalse(PrivacyPolicy.shouldRecordLocalHistory(privateBrowsing = true, isSignedIn = true, historySyncMode = HistorySyncMode.LOCAL_ONLY))
        assertTrue(PrivacyPolicy.shouldRecordLocalHistory(privateBrowsing = false, isSignedIn = false, historySyncMode = HistorySyncMode.GOOGLE_ONLY))
        assertFalse(PrivacyPolicy.shouldRecordLocalHistory(privateBrowsing = false, isSignedIn = true, historySyncMode = HistorySyncMode.GOOGLE_ONLY))
        assertTrue(PrivacyPolicy.shouldRecordLocalHistory(privateBrowsing = false, isSignedIn = true, historySyncMode = HistorySyncMode.BOTH))

        assertFalse(PrivacyPolicy.shouldSyncGoogleHistory(privateBrowsing = true, isSignedIn = true, historySyncMode = HistorySyncMode.BOTH))
        assertFalse(PrivacyPolicy.shouldSyncGoogleHistory(privateBrowsing = false, isSignedIn = true, historySyncMode = HistorySyncMode.LOCAL_ONLY))
        assertTrue(PrivacyPolicy.shouldSyncGoogleHistory(privateBrowsing = false, isSignedIn = true, historySyncMode = HistorySyncMode.GOOGLE_ONLY))

        assertFalse(PrivacyPolicy.shouldSaveSearchHistory(privateBrowsing = true))
        assertTrue(PrivacyPolicy.shouldSaveSearchHistory(privateBrowsing = false))
        assertFalse(PrivacyPolicy.shouldPersistPlaybackSession(privateBrowsing = true))
        assertTrue(PrivacyPolicy.shouldPersistPlaybackSession(privateBrowsing = false))
    }

    @Test
    fun discordRpc_shouldPublishPresenceRespectsConnectionPrivateAndSession() {
        assertFalse(
            DiscordRpcPayloadBuilder.shouldPublishPresence(
                isConnected = false,
                rpcEnabled = true,
                privateBrowsing = false,
                rpcInPrivateMode = true,
                hasActiveSession = true,
                isAppInForeground = true
            )
        )
        assertFalse(
            DiscordRpcPayloadBuilder.shouldPublishPresence(
                isConnected = true,
                rpcEnabled = false,
                privateBrowsing = false,
                rpcInPrivateMode = false,
                hasActiveSession = true,
                isAppInForeground = true
            )
        )
        assertFalse(
            DiscordRpcPayloadBuilder.shouldPublishPresence(
                isConnected = true,
                rpcEnabled = true,
                privateBrowsing = true,
                rpcInPrivateMode = false,
                hasActiveSession = true,
                isAppInForeground = true
            )
        )
        assertTrue(
            DiscordRpcPayloadBuilder.shouldPublishPresence(
                isConnected = true,
                rpcEnabled = true,
                privateBrowsing = true,
                rpcInPrivateMode = true,
                hasActiveSession = false,
                isAppInForeground = true
            )
        )
        // Background idle hides presence; background active playback preserves presence
        assertFalse(
            DiscordRpcPayloadBuilder.shouldPublishPresence(
                isConnected = true,
                rpcEnabled = true,
                privateBrowsing = false,
                rpcInPrivateMode = false,
                hasActiveSession = false,
                isAppInForeground = false
            )
        )
        assertTrue(
            DiscordRpcPayloadBuilder.shouldPublishPresence(
                isConnected = true,
                rpcEnabled = true,
                privateBrowsing = false,
                rpcInPrivateMode = false,
                hasActiveSession = true,
                isAppInForeground = false
            )
        )
    }

    @Test
    fun discordRpc_pkceAndAuthorizeUrlMatchSpec() {
        // RFC 7636 Appendix B test vector
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expectedChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        assertEquals(expectedChallenge, DiscordRpcPayloadBuilder.generatePkceCodeChallenge(verifier))

        val url = DiscordRpcPayloadBuilder.buildAuthorizeUrl(
            state = "st123",
            codeChallenge = expectedChallenge
        )
        assertTrue(url.startsWith("https://discord.com/oauth2/authorize?"))
        assertTrue(url.contains("client_id=1583180092463513854"))
        assertTrue(url.contains("sdk.social_layer_presence"))
        assertTrue(url.contains("code_challenge=$expectedChallenge"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("state=st123"))
        assertTrue(url.contains("discord-1583180092463513854%3A%2Fauthorize%2Fcallback"))
    }

    @Test
    fun discordRpc_buildsIdlePlayingAndPausedPayloadsWithAlbumAndArt() {
        val now = 1_700_000_000_000L

        val idle = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = null,
            displayThumbnailUrl = "",
            playbackMode = PlaybackMode.VIDEO,
            isPlaying = false,
            positionMs = 0L,
            durationMs = 0L,
            contentMode = ContentMode.YOUTUBE,
            language = "fr",
            nowMs = now
        )
        assertEquals(3, idle.type)
        assertEquals("VMTube", idle.name)
        assertEquals("Parcourt VMTube", idle.details)
        assertEquals("YouTube", idle.state)
        assertEquals(DiscordRpcPayloadBuilder.DISCORD_IDLE_LOGO_URL, idle.largeImage)
        assertNull(idle.startTimestampMs)

        val song = MediaItem(
            id = "track1",
            title = "Bokurano",
            author = "Eve",
            album = "Bokurano EP",
            thumbnailUrl = "https://img.youtube.com/vi/track1/maxresdefault.jpg",
            contentMode = ContentMode.YOUTUBE_MUSIC
        )
        val playingSong = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song,
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover_sq",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 30_000L,
            durationMs = 210_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now
        )
        assertEquals(2, playingSong.type)
        assertEquals("Bokurano", playingSong.details)
        assertEquals("Eve", playingSong.state)
        assertEquals("https://lh3.googleusercontent.com/cover_sq", playingSong.largeImage)
        assertEquals("Bokurano EP", playingSong.largeText)
        assertEquals(now - 30_000L, playingSong.startTimestampMs)
        assertEquals(now - 30_000L + 210_000L, playingSong.endTimestampMs)

        val songNoAlbum = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song.copy(album = null),
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover_sq",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 30_000L,
            durationMs = 210_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now
        )
        assertEquals("Eve", songNoAlbum.state)

        val ytVideo = MediaItem(
            id = "vid1",
            title = "Animation Video",
            author = "CreatorName",
            album = "IgnoredForVideo",
            thumbnailUrl = "https://i.ytimg.com/vi/vid1/maxresdefault.jpg",
            contentMode = ContentMode.YOUTUBE
        )
        val playingVideo = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = ytVideo,
            displayThumbnailUrl = "https://i.ytimg.com/vi/vid1/maxresdefault.jpg",
            playbackMode = PlaybackMode.VIDEO,
            isPlaying = true,
            positionMs = 10_000L,
            durationMs = 120_000L,
            contentMode = ContentMode.YOUTUBE,
            language = "fr",
            nowMs = now
        )
        assertEquals(3, playingVideo.type)
        assertEquals("CreatorName", playingVideo.state)

        val songAsVideo = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song,
            displayThumbnailUrl = "https://img.youtube.com/vi/track1/maxresdefault.jpg",
            playbackMode = PlaybackMode.VIDEO,
            isPlaying = true,
            positionMs = 10_000L,
            durationMs = 210_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now
        )
        assertEquals(3, songAsVideo.type)
        assertEquals("Eve • Bokurano EP", songAsVideo.state)

        val pausedSong = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song,
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover_sq",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = false,
            positionMs = 45_000L,
            durationMs = 210_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now
        )
        assertEquals("⏸ En pause • Eve", pausedSong.state)
        assertEquals("Bokurano EP • En pause", pausedSong.largeText)
        assertNull(pausedSong.startTimestampMs)
        assertNull(pausedSong.endTimestampMs)

        // Small playback progress tick without seek drift does not trigger resend
        val nextTick = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song,
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover_sq",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 31_000L,
            durationMs = 210_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now + 1_000L
        )
        assertFalse(
            DiscordRpcPayloadBuilder.shouldResendUpdate(
                previous = playingSong,
                previousSentAtMs = now,
                next = nextTick,
                nowMs = now + 1_000L
            )
        )

        // Manual seek (>4s shift) or pause toggle triggers immediate update
        val seekedTick = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song,
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover_sq",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 95_000L,
            durationMs = 210_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now + 2_000L
        )
        assertTrue(
            DiscordRpcPayloadBuilder.shouldResendUpdate(
                previous = playingSong,
                previousSentAtMs = now,
                next = seekedTick,
                nowMs = now + 2_000L
            )
        )
        assertTrue(
            DiscordRpcPayloadBuilder.shouldResendUpdate(
                previous = playingSong,
                previousSentAtMs = now,
                next = pausedSong,
                nowMs = now + 2_000L
            )
        )
        assertTrue(
            DiscordRpcPayloadBuilder.shouldResendUpdate(
                previous = pausedSong,
                previousSentAtMs = now + 2_000L,
                next = playingSong,
                nowMs = now + 3_000L
            )
        )

        val pausedJson = DiscordRpcPayloadBuilder.buildHeadlessSessionRequestJson(
            payload = pausedSong,
            sessionToken = "h:tok1"
        )
        val pausedAct = pausedJson["activities"]!!.jsonArray[0].jsonObject
        assertFalse(pausedAct.containsKey("timestamps"))
        assertEquals("⏸ En pause • Eve", pausedAct["state"]!!.jsonPrimitive.content)

        val noDurationYet = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song,
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover_sq",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 30_000L,
            durationMs = 0L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now
        )
        assertNull(noDurationYet.endTimestampMs)
        assertTrue(
            DiscordRpcPayloadBuilder.shouldResendUpdate(
                previous = noDurationYet,
                previousSentAtMs = now,
                next = playingSong,
                nowMs = now + 500L
            )
        )
    }

    @Test
    fun discordRpc_headlessSessionJsonIncludesApplicationIdPlatformAndOptionalToken() {
        val now = 1_700_000_000_000L
        val song = MediaItem(
            id = "track1",
            title = "Bokurano",
            author = "Eve",
            album = "Bokurano EP",
            thumbnailUrl = "https://img.youtube.com/vi/track1/maxresdefault.jpg",
            contentMode = ContentMode.YOUTUBE_MUSIC
        )
        val payload = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song,
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover_sq",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 15_000L,
            durationMs = 195_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now
        )

        val initialJson = DiscordRpcPayloadBuilder.buildHeadlessSessionRequestJson(
            payload = payload,
            sessionToken = null
        )
        assertFalse(initialJson.containsKey("token"))
        val activities = initialJson["activities"]!!.jsonArray
        assertEquals(1, activities.size)
        val act = activities[0].jsonObject
        assertEquals(
            DiscordRpcPayloadBuilder.DISCORD_APPLICATION_ID,
            act["application_id"]!!.jsonPrimitive.content
        )
        assertEquals("android", act["platform"]!!.jsonPrimitive.content)
        assertEquals("VMTube", act["name"]!!.jsonPrimitive.content)
        assertEquals(2, act["type"]!!.jsonPrimitive.int)
        assertEquals("Bokurano", act["details"]!!.jsonPrimitive.content)
        assertEquals("Eve", act["state"]!!.jsonPrimitive.content)
        val assets = act["assets"]!!.jsonObject
        assertEquals("https://lh3.googleusercontent.com/cover_sq", assets["large_image"]!!.jsonPrimitive.content)
        assertEquals("Bokurano EP", assets["large_text"]!!.jsonPrimitive.content)
        val timestamps = act["timestamps"]!!.jsonObject
        assertEquals(now - 15_000L, timestamps["start"]!!.jsonPrimitive.long)
        assertEquals(now - 15_000L + 195_000L, timestamps["end"]!!.jsonPrimitive.long)

        val heartbeatJson = DiscordRpcPayloadBuilder.buildHeadlessSessionRequestJson(
            payload = payload,
            sessionToken = "h:abc123"
        )
        assertEquals("h:abc123", heartbeatJson["token"]!!.jsonPrimitive.content)
    }

    @Test
    fun albumSanitizer_rejectsPlayCountsAndKeepsRealAlbums() {
        assertNull(CounterpartMatcher.sanitizeAlbumName("24 M lectures"))
        assertNull(CounterpartMatcher.sanitizeAlbumName("24\u00A0M\u202Flectures"))
        assertNull(CounterpartMatcher.sanitizeAlbumName("1,2 M de lectures"))
        assertNull(CounterpartMatcher.sanitizeAlbumName("850 k vues"))
        assertNull(CounterpartMatcher.sanitizeAlbumName("12M plays"))
        assertNull(CounterpartMatcher.sanitizeAlbumName("3:30"))
        assertNull(CounterpartMatcher.sanitizeAlbumName("Chanson"))

        assertEquals("Encore", CounterpartMatcher.sanitizeAlbumName("Encore"))
        assertEquals("THE BOOK 3", CounterpartMatcher.sanitizeAlbumName("THE BOOK 3"))
        assertEquals("1989", CounterpartMatcher.sanitizeAlbumName("1989"))
        assertEquals("Views", CounterpartMatcher.sanitizeAlbumName("Views"))
        assertEquals("アドレナ", CounterpartMatcher.sanitizeAlbumName("アドレナ"))

        val pollutedTrack = MediaItem(
            id = "ignite1",
            title = "IGNITE",
            author = "JO1",
            album = "24 M lectures",
            thumbnailUrl = "https://lh3.googleusercontent.com/cover_sq",
            contentMode = ContentMode.YOUTUBE_MUSIC
        )
        val payload = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = pollutedTrack,
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover_sq",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 33_000L,
            durationMs = 210_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = 1_700_000_000_000L
        )
        assertEquals("JO1", payload.state)
        assertEquals("VMTube", payload.largeText)
    }

    @Test
    fun discordRpc_shouldRecreateHeadlessSessionOnPlayPauseTypeChangeOrColdStart() {
        val now = 1_700_000_000_000L
        val song = MediaItem(
            id = "track1",
            title = "Bokurano",
            author = "Eve",
            album = "Bokurano EP",
            thumbnailUrl = "https://img.youtube.com/vi/track1/maxresdefault.jpg",
            contentMode = ContentMode.YOUTUBE_MUSIC
        )
        val playingAudio = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song,
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover_sq",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 15_000L,
            durationMs = 195_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now
        )
        val pausedAudio = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song,
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover_sq",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = false,
            positionMs = 20_000L,
            durationMs = 195_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now + 5_000L
        )
        val playingVideo = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song,
            displayThumbnailUrl = "https://img.youtube.com/vi/track1/maxresdefault.jpg",
            playbackMode = PlaybackMode.VIDEO,
            isPlaying = true,
            positionMs = 25_000L,
            durationMs = 195_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now + 10_000L
        )
        val nextSongPlaying = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = song.copy(id = "track2", title = "Next Track"),
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover_sq2",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 0L,
            durationMs = 180_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now + 20_000L
        )

        // No active session token -> cannot delete/recreate
        assertFalse(
            DiscordRpcPayloadBuilder.shouldRecreateHeadlessSession(
                previous = playingAudio,
                next = pausedAudio,
                activeSessionToken = null
            )
        )
        assertFalse(
            DiscordRpcPayloadBuilder.shouldRecreateHeadlessSession(
                previous = playingAudio,
                next = pausedAudio,
                activeSessionToken = "   "
            )
        )

        // Cold start with persisted token -> recreate to clean any prior process session
        assertTrue(
            DiscordRpcPayloadBuilder.shouldRecreateHeadlessSession(
                previous = null,
                next = playingAudio,
                activeSessionToken = "h:persisted"
            )
        )

        // Playing -> Paused & Paused -> Playing both recreate
        assertTrue(
            DiscordRpcPayloadBuilder.shouldRecreateHeadlessSession(
                previous = playingAudio,
                next = pausedAudio,
                activeSessionToken = "h:active"
            )
        )
        assertTrue(
            DiscordRpcPayloadBuilder.shouldRecreateHeadlessSession(
                previous = pausedAudio,
                next = playingAudio,
                activeSessionToken = "h:active"
            )
        )

        // Listening (type 2) <-> Watching (type 3) recreates
        assertTrue(
            DiscordRpcPayloadBuilder.shouldRecreateHeadlessSession(
                previous = playingAudio,
                next = playingVideo,
                activeSessionToken = "h:active"
            )
        )
        assertTrue(
            DiscordRpcPayloadBuilder.shouldRecreateHeadlessSession(
                previous = playingVideo,
                next = playingAudio,
                activeSessionToken = "h:active"
            )
        )

        // Same isPlaying and same type (e.g. next track while playing or seek update) does not recreate
        assertFalse(
            DiscordRpcPayloadBuilder.shouldRecreateHeadlessSession(
                previous = playingAudio,
                next = nextSongPlaying,
                activeSessionToken = "h:active"
            )
        )
    }

    @Test
    fun discordRpc_buildsLocalizedButtonsAndSerializesWireFormats() {
        val now = 1_700_000_000_000L
        val releasesUrl = DiscordRpcPayloadBuilder.DISCORD_RELEASES_URL

        val idleFr = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = null,
            displayThumbnailUrl = "",
            playbackMode = PlaybackMode.VIDEO,
            isPlaying = false,
            positionMs = 0L,
            durationMs = 0L,
            contentMode = ContentMode.YOUTUBE,
            language = "fr",
            nowMs = now
        )
        assertEquals(
            listOf(DiscordActivityButton("Télécharger VMTube", releasesUrl)),
            idleFr.buttons
        )

        val idleEn = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = null,
            displayThumbnailUrl = "",
            playbackMode = PlaybackMode.VIDEO,
            isPlaying = false,
            positionMs = 0L,
            durationMs = 0L,
            contentMode = ContentMode.YOUTUBE,
            language = "en",
            nowMs = now
        )
        assertEquals(
            listOf(DiscordActivityButton("Download VMTube", releasesUrl)),
            idleEn.buttons
        )

        val musicTrack = MediaItem(
            id = "aud123",
            title = "Bokurano",
            author = "Eve",
            album = "Bokurano EP",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG,
            counterpartAudioId = "cpAud999",
            counterpartVideoId = "cpVid888"
        )

        val musicFr = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = musicTrack,
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 15_000L,
            durationMs = 195_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "fr",
            nowMs = now
        )
        assertEquals(
            listOf(
                DiscordActivityButton("Télécharger VMTube", releasesUrl),
                DiscordActivityButton("Écouter la musique", "https://music.youtube.com/watch?v=cpAud999")
            ),
            musicFr.buttons
        )

        val musicEn = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = musicTrack,
            displayThumbnailUrl = "https://lh3.googleusercontent.com/cover",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 15_000L,
            durationMs = 195_000L,
            contentMode = ContentMode.YOUTUBE_MUSIC,
            language = "en",
            nowMs = now + 500L
        )
        assertEquals(
            listOf(
                DiscordActivityButton("Download VMTube", releasesUrl),
                DiscordActivityButton("Listen to music", "https://music.youtube.com/watch?v=cpAud999")
            ),
            musicEn.buttons
        )
        // Language change alters button labels and must trigger an update
        assertTrue(
            DiscordRpcPayloadBuilder.shouldResendUpdate(
                previous = musicFr,
                previousSentAtMs = now,
                next = musicEn,
                nowMs = now + 500L
            )
        )

        val videoFr = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = musicTrack,
            displayThumbnailUrl = "https://i.ytimg.com/vi/cpVid888/maxresdefault.jpg",
            playbackMode = PlaybackMode.VIDEO,
            isPlaying = true,
            positionMs = 20_000L,
            durationMs = 200_000L,
            contentMode = ContentMode.YOUTUBE,
            language = "fr",
            nowMs = now
        )
        assertEquals(
            listOf(
                DiscordActivityButton("Télécharger VMTube", releasesUrl),
                DiscordActivityButton("Regarder la vidéo", "https://www.youtube.com/watch?v=cpVid888")
            ),
            videoFr.buttons
        )

        val videoEn = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = musicTrack,
            displayThumbnailUrl = "https://i.ytimg.com/vi/cpVid888/maxresdefault.jpg",
            playbackMode = PlaybackMode.VIDEO,
            isPlaying = true,
            positionMs = 20_000L,
            durationMs = 200_000L,
            contentMode = ContentMode.YOUTUBE,
            language = "en",
            nowMs = now
        )
        assertEquals(
            listOf(
                DiscordActivityButton("Download VMTube", releasesUrl),
                DiscordActivityButton("Watch video", "https://www.youtube.com/watch?v=cpVid888")
            ),
            videoEn.buttons
        )

        val regularYtAsAudio = MediaItem(
            id = "ytVid456",
            title = "Podcast / Live",
            author = "Creator",
            contentMode = ContentMode.YOUTUBE,
            mediaKind = MediaKind.VIDEO
        )
        val ytAsAudioPayload = DiscordRpcPayloadBuilder.buildActivityPayload(
            currentItem = regularYtAsAudio,
            displayThumbnailUrl = "https://i.ytimg.com/vi/ytVid456/hqdefault.jpg",
            playbackMode = PlaybackMode.AUDIO,
            isPlaying = true,
            positionMs = 10_000L,
            durationMs = 300_000L,
            contentMode = ContentMode.YOUTUBE,
            language = "fr",
            nowMs = now
        )
        assertEquals(
            listOf(
                DiscordActivityButton("Télécharger VMTube", releasesUrl),
                DiscordActivityButton("Écouter la musique", "https://www.youtube.com/watch?v=ytVid456")
            ),
            ytAsAudioPayload.buttons
        )

        // Wire format 1: STRINGS_WITH_METADATA
        val strMetaAct = DiscordRpcPayloadBuilder.buildHeadlessSessionRequestJson(
            payload = musicFr,
            sessionToken = "h:tok1",
            buttonWireFormat = DiscordButtonWireFormat.STRINGS_WITH_METADATA
        )["activities"]!!.jsonArray[0].jsonObject
        val strLabels = strMetaAct["buttons"]!!.jsonArray.map { it.jsonPrimitive.content }
        val metaUrls = strMetaAct["metadata"]!!.jsonObject["button_urls"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("Télécharger VMTube", "Écouter la musique"), strLabels)
        assertEquals(listOf(releasesUrl, "https://music.youtube.com/watch?v=cpAud999"), metaUrls)

        // Wire format 2: OBJECT_ARRAY
        val objArrayAct = DiscordRpcPayloadBuilder.buildHeadlessSessionRequestJson(
            payload = musicEn,
            sessionToken = "h:tok1",
            buttonWireFormat = DiscordButtonWireFormat.OBJECT_ARRAY
        )["activities"]!!.jsonArray[0].jsonObject
        assertFalse(objArrayAct.containsKey("metadata"))
        val objButtons = objArrayAct["buttons"]!!.jsonArray
        assertEquals(2, objButtons.size)
        assertEquals("Download VMTube", objButtons[0].jsonObject["label"]!!.jsonPrimitive.content)
        assertEquals(releasesUrl, objButtons[0].jsonObject["url"]!!.jsonPrimitive.content)
        assertEquals("Listen to music", objButtons[1].jsonObject["label"]!!.jsonPrimitive.content)
        assertEquals("https://music.youtube.com/watch?v=cpAud999", objButtons[1].jsonObject["url"]!!.jsonPrimitive.content)

        // Wire format 3: NONE
        val noBtnsAct = DiscordRpcPayloadBuilder.buildHeadlessSessionRequestJson(
            payload = musicFr,
            sessionToken = "h:tok1",
            buttonWireFormat = DiscordButtonWireFormat.NONE
        )["activities"]!!.jsonArray[0].jsonObject
        assertFalse(noBtnsAct.containsKey("buttons"))
        assertFalse(noBtnsAct.containsKey("metadata"))
    }
}
