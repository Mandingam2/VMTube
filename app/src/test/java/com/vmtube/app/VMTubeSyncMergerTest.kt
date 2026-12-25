package com.vmtube.app

import com.vmtube.app.core.model.AppSettings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.CounterpartOverride
import com.vmtube.app.core.model.LocalPlaylistItemRecord
import com.vmtube.app.core.model.LocalPlaylistRecord
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.QueueOrigin
import com.vmtube.app.core.model.SavedPlaybackSession
import com.vmtube.app.core.model.SupabaseCounterpartOverrideRow
import com.vmtube.app.core.model.SupabasePlaylistItemRow
import com.vmtube.app.core.model.SupabasePlaylistRow
import com.vmtube.app.core.model.SupabaseUserSyncStateRow
import com.vmtube.app.core.model.SupabaseVideoProgressRow
import com.vmtube.app.core.model.SupabaseWatchHistoryRow
import com.vmtube.app.core.model.ThemePreference
import com.vmtube.app.core.model.VMTubePortableSettingsPayload
import com.vmtube.app.core.model.VMTubeSyncConfig
import com.vmtube.app.core.model.VMTubeSyncedPlaybackSession
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.core.model.WatchHistoryEntry
import com.vmtube.app.core.util.VMTubeSyncMerger
import com.vmtube.app.data.network.VMTubeAccountManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VMTubeSyncMergerTest {

    private val uid = "user-123"

    @Test
    fun mergeWatchHistoryRespectsTombstonesClearTimestampAndLww() {
        val local = listOf(
            WatchHistoryEntry(mediaId = "oldCleared", title = "Old", author = "A", watchedAt = 100L),
            WatchHistoryEntry(mediaId = "v1", title = "Local New", author = "A", watchedAt = 500L),
            WatchHistoryEntry(mediaId = "v2", title = "Local Stale", author = "B", watchedAt = 300L),
            WatchHistoryEntry(mediaId = "readded", title = "Readded", author = "C", watchedAt = 600L)
        )
        val localTombstones = mapOf(
            "deletedLocally" to 450L,
            "readded" to 400L // superseded by local watchedAt = 600L
        )
        val remote = listOf(
            SupabaseWatchHistoryRow(userId = uid, mediaId = "v1", title = "Remote Old", author = "A", watchedAt = 350L),
            SupabaseWatchHistoryRow(userId = uid, mediaId = "v2", title = "Remote Deleted", author = "B", watchedAt = 300L, deletedAt = 400L),
            SupabaseWatchHistoryRow(userId = uid, mediaId = "v3", title = "Remote Only", author = "D", watchedAt = 550L)
        )

        val plan = VMTubeSyncMerger.mergeWatchHistory(
            userId = uid,
            localEntries = local,
            localTombstones = localTombstones,
            remoteRows = remote,
            effectiveHistoryClearedAt = 200L,
            allowLocalPush = true
        )

        assertTrue(plan.deleteLocalMediaIds.containsAll(listOf("oldCleared", "v2")))
        assertEquals(listOf("v3"), plan.upsertLocal.map { it.mediaId })
        assertTrue(plan.deleteTombstonesLocal.contains("readded"))
        assertTrue(plan.upsertTombstonesLocal.any { it.entityId == "v2" && it.deletedAt == 400L })

        val remoteIds = plan.upsertRemote.associateBy { it.mediaId }
        assertEquals(500L, remoteIds["v1"]?.watchedAt)
        assertNull(remoteIds["v1"]?.deletedAt)
        assertEquals(600L, remoteIds["readded"]?.watchedAt)
        assertNull(remoteIds["readded"]?.deletedAt)
        assertEquals(450L, remoteIds["deletedLocally"]?.deletedAt)
    }

    @Test
    fun mergeWatchHistorySkipsLocalPushesInPrivateMode() {
        val local = listOf(
            WatchHistoryEntry(mediaId = "secret", title = "Private", author = "X", watchedAt = 900L)
        )
        val remote = listOf(
            SupabaseWatchHistoryRow(userId = uid, mediaId = "cloud", title = "Cloud", author = "Y", watchedAt = 500L)
        )

        val plan = VMTubeSyncMerger.mergeWatchHistory(
            userId = uid,
            localEntries = local,
            localTombstones = emptyMap(),
            remoteRows = remote,
            effectiveHistoryClearedAt = 0L,
            allowLocalPush = false
        )

        assertEquals(listOf("cloud"), plan.upsertLocal.map { it.mediaId })
        assertTrue(plan.upsertRemote.isEmpty())
    }

    @Test
    fun mergePlaylistsAndItemsRemovesOrphansOnPlaylistDelete() {
        val localPlaylists = listOf(
            LocalPlaylistRecord("plKeep", "Local Renamed", createdAt = 10L, updatedAt = 500L),
            LocalPlaylistRecord("plDead", "Dead", createdAt = 10L, updatedAt = 200L)
        )
        val remotePlaylists = listOf(
            SupabasePlaylistRow(uid, "plKeep", "Remote Old", createdAt = 10L, updatedAt = 300L),
            SupabasePlaylistRow(uid, "plDead", "Dead", createdAt = 10L, updatedAt = 200L, deletedAt = 400L)
        )
        val plPlan = VMTubeSyncMerger.mergePlaylists(
            userId = uid,
            localPlaylists = localPlaylists,
            localTombstones = emptyMap(),
            remoteRows = remotePlaylists
        )

        assertTrue(plPlan.survivingPlaylistIds.contains("plKeep"))
        assertTrue("plDead" !in plPlan.survivingPlaylistIds)
        assertEquals(listOf("plDead"), plPlan.deleteLocalPlaylistIds)
        assertEquals(listOf("plKeep"), plPlan.upsertRemote.map { it.playlistId })

        val itemPlan = VMTubeSyncMerger.mergePlaylistItems(
            userId = uid,
            localItems = listOf(
                LocalPlaylistItemRecord("plDead", "track1", 0, "T1", "A1", addedAt = 100L),
                LocalPlaylistItemRecord("plKeep", "track2", 0, "T2", "A2", addedAt = 250L)
            ),
            localTombstones = emptyMap(),
            remoteRows = listOf(
                SupabasePlaylistItemRow(uid, "plKeep", "track3", 1, "T3", "A3", addedAt = 300L)
            ),
            survivingPlaylistIds = plPlan.survivingPlaylistIds,
            deletedPlaylistTimestamps = plPlan.deletedPlaylistTimestamps
        )

        assertTrue(itemPlan.deleteLocalKeys.contains("plDead" to "track1"))
        assertEquals(listOf("track3"), itemPlan.upsertLocal.map { it.mediaId })
        assertEquals(listOf("track2"), itemPlan.upsertRemote.map { it.mediaId })
    }

    @Test
    fun mergeUserSyncStateHandsOffSessionWhenSyncEnabledAndRespectsDisabledFlag() {
        val sampleItem = MediaItem(id = "vid1", title = "Song", author = "Artist")
        val remoteState = SupabaseUserSyncStateRow(
            userId = uid,
            portableSettings = VMTubePortableSettingsPayload(language = "en", theme = ThemePreference.DARK.name),
            recentSearches = listOf("lofi"),
            settingsUpdatedAt = 500L,
            recentSearchesUpdatedAt = 500L,
            historyClearedAt = 100L,
            playbackSession = VMTubeSyncedPlaybackSession(
                currentItem = sampleItem,
                queue = listOf(sampleItem),
                queueOrigins = listOf(QueueOrigin.CONTEXT),
                queueIndex = 0,
                positionMs = 42_000L,
                playbackMode = PlaybackMode.AUDIO,
                savedAtMs = 800L,
                sourceDeviceId = "tv_1"
            ),
            sessionUpdatedAt = 800L,
            sessionDeviceId = "tv_1"
        )

        val localSession = SavedPlaybackSession(
            currentItem = MediaItem(id = "localVid", title = "Local", author = "Me"),
            positionMs = 10_000L,
            savedAtMs = 200L
        )

        val enabledPlan = VMTubeSyncMerger.mergeUserSyncState(
            userId = uid,
            deviceId = "phone_1",
            localPortableSettings = VMTubePortableSettingsPayload.fromAppSettings(AppSettings()),
            localSettingsUpdatedAt = 100L,
            localRecentSearches = listOf("old"),
            localRecentSearchesUpdatedAt = 100L,
            localHistoryClearedAt = 50L,
            localPlaybackSession = localSession,
            syncPlaybackSessionEnabled = true,
            privateBrowsingEnabled = false,
            remoteRow = remoteState
        )

        assertEquals("en", enabledPlan.applyLocalSettings?.first?.language)
        assertEquals(listOf("lofi"), enabledPlan.applyLocalRecentSearches?.first)
        assertEquals(100L, enabledPlan.applyLocalHistoryClearedAt)
        assertEquals("vid1", enabledPlan.adoptedPlaybackSession?.currentItem?.id)
        assertEquals(42_000L, enabledPlan.adoptedPlaybackSession?.positionMs)

        // When syncPlaybackSessionEnabled = false, local session pushes shouldn't overwrite remote session
        val disabledPlan = VMTubeSyncMerger.mergeUserSyncState(
            userId = uid,
            deviceId = "phone_1",
            localPortableSettings = VMTubePortableSettingsPayload(language = "fr"),
            localSettingsUpdatedAt = 900L,
            localRecentSearches = listOf("old"),
            localRecentSearchesUpdatedAt = 100L,
            localHistoryClearedAt = 100L,
            localPlaybackSession = localSession.copy(savedAtMs = 9999L),
            syncPlaybackSessionEnabled = false,
            privateBrowsingEnabled = false,
            remoteRow = remoteState
        )

        assertNull(disabledPlan.adoptedPlaybackSession)
        assertNotNull(disabledPlan.remoteRowToUpsert)
        assertEquals("vid1", disabledPlan.remoteRowToUpsert?.playbackSession?.currentItem?.id)
        assertEquals(800L, disabledPlan.remoteRowToUpsert?.sessionUpdatedAt)

        // First-time seed when remoteRow == null must seed settingsUpdatedAt=1L and recentSearchesUpdatedAt=1L
        val firstSeedPlan = VMTubeSyncMerger.mergeUserSyncState(
            userId = uid,
            deviceId = "phone_1",
            localPortableSettings = VMTubePortableSettingsPayload(language = "fr"),
            localSettingsUpdatedAt = 0L,
            localRecentSearches = listOf("daft punk", "justice"),
            localRecentSearchesUpdatedAt = 0L,
            localHistoryClearedAt = 0L,
            localPlaybackSession = null,
            syncPlaybackSessionEnabled = true,
            privateBrowsingEnabled = false,
            remoteRow = null
        )
        assertNotNull(firstSeedPlan.remoteRowToUpsert)
        assertEquals(1L, firstSeedPlan.remoteRowToUpsert?.settingsUpdatedAt)
        assertEquals(1L, firstSeedPlan.remoteRowToUpsert?.recentSearchesUpdatedAt)
        assertEquals(listOf("daft punk", "justice"), firstSeedPlan.remoteRowToUpsert?.recentSearches)
    }

    @Test
    fun compactCloudSessionCapsQueueAt100ItemsAroundActiveIndex() {
        val bigQueue = (0 until 250).map { i ->
            MediaItem(id = "id_$i", title = "T$i", author = "A", contentMode = ContentMode.YOUTUBE)
        }
        val origins = List(250) { QueueOrigin.CONTEXT }
        val saved = SavedPlaybackSession(
            currentItem = bigQueue[180],
            queue = bigQueue,
            queueOrigins = origins,
            queueIndex = 180,
            positionMs = 15_000L,
            playbackMode = PlaybackMode.AUDIO,
            savedAtMs = 1234L
        )

        val compacted = VMTubeSyncedPlaybackSession.fromSavedPlaybackSession(saved, "phone_1")
        assertEquals(VMTubeSyncedPlaybackSession.MAX_CLOUD_QUEUE_SIZE, compacted.queue.size)
        assertEquals(100, compacted.queueOrigins.size)
        assertEquals("id_180", compacted.queue[compacted.queueIndex].id)
    }

    @Test
    fun mergeCounterpartOverridesAndProgressAndExtractTvCode() {
        val ovPlan = VMTubeSyncMerger.mergeCounterpartOverrides(
            userId = uid,
            localItems = listOf(CounterpartOverride(mediaId = "m1", audioId = "a1", updatedAt = 500L)),
            localTombstones = emptyMap(),
            remoteRows = listOf(SupabaseCounterpartOverrideRow(uid, "m2", videoId = "v2", updatedAt = 700L))
        )
        assertEquals(listOf("m2"), ovPlan.upsertLocal.map { it.mediaId })
        assertEquals(listOf("m1"), ovPlan.upsertRemote.map { it.mediaId })

        val progPlan = VMTubeSyncMerger.mergeVideoProgress(
            userId = uid,
            localItems = listOf(VideoWatchProgress("p1", 10_000L, 60_000L, false, updatedAt = 400L)),
            remoteRows = listOf(SupabaseVideoProgressRow(uid, "p1", 30_000L, 60_000L, false, updatedAt = 900L))
        )
        assertEquals(30_000L, progPlan.upsertLocal.first().positionMs)
        assertTrue(progPlan.upsertRemote.isEmpty())

        assertEquals("ABC234", VMTubeAccountManager.extractTvLoginCode("vmtube://tv-login?code=abc234"))
        assertEquals("XYZ789", VMTubeAccountManager.extractTvLoginCode(" xyz-789 "))
        assertNull(VMTubeAccountManager.extractTvLoginCode("INVALID0")) // 0 and O/I/L excluded
        assertEquals(VMTubeSyncConfig.playlistItemTombstoneKey("pl1", "vid1"), "pl1::vid1")
    }
}
