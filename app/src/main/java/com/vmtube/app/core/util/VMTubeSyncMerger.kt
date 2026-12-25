package com.vmtube.app.core.util

import com.vmtube.app.core.model.CounterpartOverride
import com.vmtube.app.core.model.LocalPlaylistItemRecord
import com.vmtube.app.core.model.LocalPlaylistRecord
import com.vmtube.app.core.model.SavedPlaybackSession
import com.vmtube.app.core.model.SupabaseCounterpartOverrideRow
import com.vmtube.app.core.model.SupabasePlaylistItemRow
import com.vmtube.app.core.model.SupabasePlaylistRow
import com.vmtube.app.core.model.SupabaseUserSyncStateRow
import com.vmtube.app.core.model.SupabaseVideoProgressRow
import com.vmtube.app.core.model.SupabaseWatchHistoryRow
import com.vmtube.app.core.model.SyncTombstone
import com.vmtube.app.core.model.VMTubePortableSettingsPayload
import com.vmtube.app.core.model.VMTubeSyncConfig
import com.vmtube.app.core.model.VMTubeSyncedPlaybackSession
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.core.model.WatchHistoryEntry

object VMTubeSyncMerger {

    data class WatchHistoryMergePlan(
        val upsertLocal: List<WatchHistoryEntry>,
        val deleteLocalMediaIds: List<String>,
        val upsertTombstonesLocal: List<SyncTombstone>,
        val deleteTombstonesLocal: List<String>,
        val upsertRemote: List<SupabaseWatchHistoryRow>
    )

    data class VideoProgressMergePlan(
        val upsertLocal: List<VideoWatchProgress>,
        val upsertRemote: List<SupabaseVideoProgressRow>
    )

    data class PlaylistMergePlan(
        val upsertLocal: List<LocalPlaylistRecord>,
        val deleteLocalPlaylistIds: List<String>,
        val upsertTombstonesLocal: List<SyncTombstone>,
        val deleteTombstonesLocal: List<String>,
        val upsertRemote: List<SupabasePlaylistRow>,
        val survivingPlaylistIds: Set<String>,
        val deletedPlaylistTimestamps: Map<String, Long>
    )

    data class PlaylistItemMergePlan(
        val upsertLocal: List<LocalPlaylistItemRecord>,
        val deleteLocalKeys: List<Pair<String, String>>,
        val upsertTombstonesLocal: List<SyncTombstone>,
        val deleteTombstonesLocal: List<String>,
        val upsertRemote: List<SupabasePlaylistItemRow>
    )

    data class CounterpartMergePlan(
        val upsertLocal: List<CounterpartOverride>,
        val deleteLocalMediaIds: List<String>,
        val upsertTombstonesLocal: List<SyncTombstone>,
        val deleteTombstonesLocal: List<String>,
        val upsertRemote: List<SupabaseCounterpartOverrideRow>
    )

    data class UserSyncStateMergePlan(
        val applyLocalSettings: Pair<VMTubePortableSettingsPayload, Long>?,
        val applyLocalRecentSearches: Pair<List<String>, Long>?,
        val applyLocalHistoryClearedAt: Long?,
        val adoptedPlaybackSession: SavedPlaybackSession?,
        val remoteRowToUpsert: SupabaseUserSyncStateRow?
    )

    fun mergeWatchHistory(
        userId: String,
        localEntries: List<WatchHistoryEntry>,
        localTombstones: Map<String, Long>,
        remoteRows: List<SupabaseWatchHistoryRow>,
        effectiveHistoryClearedAt: Long,
        allowLocalPush: Boolean = true
    ): WatchHistoryMergePlan {
        val localById = localEntries.associateBy { it.mediaId }
        val remoteById = remoteRows.associateBy { it.mediaId }
        val allIds = linkedSetOf<String>().apply {
            addAll(localById.keys)
            addAll(localTombstones.keys)
            addAll(remoteById.keys)
        }

        val upsertLocal = mutableListOf<WatchHistoryEntry>()
        val deleteLocal = mutableListOf<String>()
        val upsertTombstones = mutableListOf<SyncTombstone>()
        val deleteTombstones = mutableListOf<String>()
        val upsertRemote = mutableListOf<SupabaseWatchHistoryRow>()

        for (mediaId in allIds) {
            val local = localById[mediaId]?.takeIf { it.watchedAt > effectiveHistoryClearedAt }
            val localRaw = localById[mediaId]
            val localTombstoneTs = localTombstones[mediaId] ?: 0L
            val remote = remoteById[mediaId]

            val effectiveLocalDel = maxOf(
                localTombstoneTs,
                if (localRaw != null && localRaw.watchedAt <= effectiveHistoryClearedAt) effectiveHistoryClearedAt else 0L
            )
            val remoteAlive = remote?.takeIf {
                val remoteDel = it.deletedAt ?: 0L
                it.watchedAt > effectiveHistoryClearedAt && it.watchedAt > remoteDel
            }
            val remoteDeletedTs = maxOf(
                remote?.deletedAt ?: 0L,
                if (remote != null && remote.watchedAt <= effectiveHistoryClearedAt) effectiveHistoryClearedAt else 0L
            )

            val localActiveTs = if (allowLocalPush) (local?.watchedAt ?: 0L) else 0L
            val remoteActiveTs = remoteAlive?.watchedAt ?: 0L
            val latestActiveTs = maxOf(localActiveTs, remoteActiveTs)
            val latestDeleteTs = maxOf(
                if (allowLocalPush) effectiveLocalDel else localTombstoneTs,
                remoteDeletedTs
            )

            // Also remove local entries invalidated by global clear even in private mode
            if (localRaw != null && localRaw.watchedAt <= effectiveHistoryClearedAt && remoteActiveTs <= effectiveHistoryClearedAt) {
                deleteLocal += mediaId
            }

            if (latestDeleteTs > 0L && latestDeleteTs >= latestActiveTs) {
                if (localRaw != null) {
                    deleteLocal += mediaId
                }
                if (latestDeleteTs > effectiveHistoryClearedAt && localTombstoneTs != latestDeleteTs) {
                    upsertTombstones += SyncTombstone(VMTubeSyncConfig.TOMBSTONE_WATCH_HISTORY, mediaId, latestDeleteTs)
                }
                if (allowLocalPush && remote != null && (remote.deletedAt ?: 0L) < latestDeleteTs) {
                    upsertRemote += remote.copy(deletedAt = latestDeleteTs)
                } else if (allowLocalPush && remote == null && latestDeleteTs > effectiveHistoryClearedAt) {
                    // Propagate local deletion tombstone only when there's an explicit per-item tombstone
                    if (localTombstoneTs > effectiveHistoryClearedAt) {
                        upsertRemote += SupabaseWatchHistoryRow(
                            userId = userId,
                            mediaId = mediaId,
                            title = "",
                            author = "",
                            watchedAt = 0L,
                            deletedAt = latestDeleteTs
                        )
                    }
                }
                continue
            }

            if (latestActiveTs == 0L) continue

            val winFromLocal = localActiveTs > remoteActiveTs ||
                (localActiveTs == remoteActiveTs && local != null && remoteAlive == null)
            val winningEntry = if (winFromLocal) {
                local!!
            } else {
                remoteAlive!!.toEntry()
            }

            if (!winFromLocal && local != winningEntry) {
                upsertLocal += winningEntry
            }
            if (localTombstoneTs in 1L until winningEntry.watchedAt) {
                deleteTombstones += mediaId
            }
            if (allowLocalPush) {
                val remoteNeedsUpdate = remote == null ||
                    remote.deletedAt != null ||
                    winningEntry.watchedAt > remote.watchedAt ||
                    remote.title != winningEntry.title ||
                    remote.author != winningEntry.author ||
                    remote.thumbnailUrl != winningEntry.thumbnailUrl
                if (remoteNeedsUpdate) {
                    upsertRemote += SupabaseWatchHistoryRow.fromEntry(userId, winningEntry, deletedAt = null)
                }
            }
        }

        return WatchHistoryMergePlan(
            upsertLocal = upsertLocal,
            deleteLocalMediaIds = deleteLocal.distinct(),
            upsertTombstonesLocal = upsertTombstones,
            deleteTombstonesLocal = deleteTombstones.distinct(),
            upsertRemote = upsertRemote
        )
    }

    fun mergeVideoProgress(
        userId: String,
        localItems: List<VideoWatchProgress>,
        remoteRows: List<SupabaseVideoProgressRow>,
        allowLocalPush: Boolean = true
    ): VideoProgressMergePlan {
        val localById = localItems.associateBy { it.mediaId }
        val remoteById = remoteRows.associateBy { it.mediaId }
        val allIds = linkedSetOf<String>().apply {
            addAll(localById.keys)
            addAll(remoteById.keys)
        }

        val upsertLocal = mutableListOf<VideoWatchProgress>()
        val upsertRemote = mutableListOf<SupabaseVideoProgressRow>()

        for (mediaId in allIds) {
            val local = if (allowLocalPush) localById[mediaId] else null
            val remote = remoteById[mediaId]?.toProgress()
            when {
                local == null && remote != null -> {
                    val existingLocal = localById[mediaId]
                    if (existingLocal == null || remote.updatedAt > existingLocal.updatedAt) {
                        upsertLocal += remote
                    }
                }
                local != null && remote == null -> {
                    upsertRemote += SupabaseVideoProgressRow.fromProgress(userId, local)
                }
                local != null && remote != null -> {
                    when {
                        remote.updatedAt > local.updatedAt -> upsertLocal += remote
                        local.updatedAt > remote.updatedAt -> upsertRemote += SupabaseVideoProgressRow.fromProgress(userId, local)
                        local.positionMs != remote.positionMs || local.completed != remote.completed -> {
                            val winner = if (remote.completed || remote.positionMs >= local.positionMs) remote else local
                            if (winner === remote) upsertLocal += remote
                            else upsertRemote += SupabaseVideoProgressRow.fromProgress(userId, local)
                        }
                    }
                }
            }
        }
        return VideoProgressMergePlan(upsertLocal = upsertLocal, upsertRemote = upsertRemote)
    }

    fun mergePlaylists(
        userId: String,
        localPlaylists: List<LocalPlaylistRecord>,
        localTombstones: Map<String, Long>,
        remoteRows: List<SupabasePlaylistRow>
    ): PlaylistMergePlan {
        val localById = localPlaylists.associateBy { it.id }
        val remoteById = remoteRows.associateBy { it.playlistId }
        val allIds = linkedSetOf<String>().apply {
            addAll(localById.keys)
            addAll(localTombstones.keys)
            addAll(remoteById.keys)
        }

        val upsertLocal = mutableListOf<LocalPlaylistRecord>()
        val deleteLocal = mutableListOf<String>()
        val upsertTombstones = mutableListOf<SyncTombstone>()
        val deleteTombstones = mutableListOf<String>()
        val upsertRemote = mutableListOf<SupabasePlaylistRow>()
        val survivingIds = linkedSetOf<String>()
        val deletedTimestamps = mutableMapOf<String, Long>()

        for (playlistId in allIds) {
            val local = localById[playlistId]
            val localDel = localTombstones[playlistId] ?: 0L
            val remote = remoteById[playlistId]
            val remoteDel = remote?.deletedAt ?: 0L
            val remoteAlive = remote?.takeIf { remoteDel == 0L || it.updatedAt > remoteDel }

            val localTs = local?.updatedAt ?: 0L
            val remoteTs = remoteAlive?.updatedAt ?: 0L
            val latestActiveTs = maxOf(localTs, remoteTs)
            val latestDeleteTs = maxOf(localDel, remoteDel)

            if (latestDeleteTs > 0L && latestDeleteTs >= latestActiveTs) {
                deletedTimestamps[playlistId] = latestDeleteTs
                if (local != null) deleteLocal += playlistId
                if (localDel < latestDeleteTs) {
                    upsertTombstones += SyncTombstone(VMTubeSyncConfig.TOMBSTONE_PLAYLIST, playlistId, latestDeleteTs)
                }
                if (remote == null || (remote.deletedAt ?: 0L) < latestDeleteTs) {
                    upsertRemote += SupabasePlaylistRow(
                        userId = userId,
                        playlistId = playlistId,
                        title = remote?.title ?: local?.title ?: "",
                        createdAt = remote?.createdAt ?: local?.createdAt ?: latestDeleteTs,
                        updatedAt = maxOf(remote?.updatedAt ?: 0L, localTs),
                        deletedAt = latestDeleteTs
                    )
                }
                continue
            }

            if (latestActiveTs == 0L) continue
            survivingIds += playlistId

            val winFromLocal = localTs > remoteTs || (localTs == remoteTs && local != null && remoteAlive == null)
            val winner = if (winFromLocal) local!! else remoteAlive!!.toRecord()

            if (!winFromLocal && local != winner) {
                upsertLocal += winner
            }
            if (localDel in 1L until winner.updatedAt) {
                deleteTombstones += playlistId
            }
            val remoteNeedsUpdate = remote == null ||
                remote.deletedAt != null ||
                winner.updatedAt > remote.updatedAt ||
                remote.title != winner.title
            if (remoteNeedsUpdate) {
                upsertRemote += SupabasePlaylistRow.fromRecord(userId, winner, deletedAt = null)
            }
        }

        return PlaylistMergePlan(
            upsertLocal = upsertLocal,
            deleteLocalPlaylistIds = deleteLocal.distinct(),
            upsertTombstonesLocal = upsertTombstones,
            deleteTombstonesLocal = deleteTombstones.distinct(),
            upsertRemote = upsertRemote,
            survivingPlaylistIds = survivingIds,
            deletedPlaylistTimestamps = deletedTimestamps
        )
    }

    fun mergePlaylistItems(
        userId: String,
        localItems: List<LocalPlaylistItemRecord>,
        localTombstones: Map<String, Long>,
        remoteRows: List<SupabasePlaylistItemRow>,
        survivingPlaylistIds: Set<String>,
        deletedPlaylistTimestamps: Map<String, Long>
    ): PlaylistItemMergePlan {
        val keyOf = { playlistId: String, mediaId: String ->
            VMTubeSyncConfig.playlistItemTombstoneKey(playlistId, mediaId)
        }
        val localByKey = localItems.associateBy { keyOf(it.playlistId, it.mediaId) }
        val remoteByKey = remoteRows.associateBy { keyOf(it.playlistId, it.mediaId) }
        val allKeys = linkedSetOf<String>().apply {
            addAll(localByKey.keys)
            addAll(localTombstones.keys)
            addAll(remoteByKey.keys)
        }

        val upsertLocal = mutableListOf<LocalPlaylistItemRecord>()
        val deleteLocal = mutableListOf<Pair<String, String>>()
        val upsertTombstones = mutableListOf<SyncTombstone>()
        val deleteTombstones = mutableListOf<String>()
        val upsertRemote = mutableListOf<SupabasePlaylistItemRow>()

        for (key in allKeys) {
            val local = localByKey[key]
            val remote = remoteByKey[key]
            val playlistId = local?.playlistId ?: remote?.playlistId ?: key.substringBefore("::", "")
            val mediaId = local?.mediaId ?: remote?.mediaId ?: key.substringAfter("::", "")
            if (playlistId.isBlank() || mediaId.isBlank()) continue

            val parentDeletedAt = deletedPlaylistTimestamps[playlistId] ?: 0L
            if (playlistId !in survivingPlaylistIds) {
                if (local != null) deleteLocal += (playlistId to mediaId)
                if (remote != null && (remote.deletedAt ?: 0L) < parentDeletedAt && parentDeletedAt > 0L) {
                    upsertRemote += remote.copy(deletedAt = parentDeletedAt)
                }
                continue
            }

            val localDel = localTombstones[key] ?: 0L
            val remoteDel = remote?.deletedAt ?: 0L
            val remoteAlive = remote?.takeIf { remoteDel == 0L || it.addedAt > remoteDel }

            val localTs = local?.addedAt ?: 0L
            val remoteTs = remoteAlive?.addedAt ?: 0L
            val latestActiveTs = maxOf(localTs, remoteTs)
            val latestDeleteTs = maxOf(localDel, remoteDel)

            if (latestDeleteTs > 0L && latestDeleteTs >= latestActiveTs) {
                if (local != null) deleteLocal += (playlistId to mediaId)
                if (localDel < latestDeleteTs) {
                    upsertTombstones += SyncTombstone(VMTubeSyncConfig.TOMBSTONE_PLAYLIST_ITEM, key, latestDeleteTs)
                }
                if (remote != null && (remote.deletedAt ?: 0L) < latestDeleteTs) {
                    upsertRemote += remote.copy(deletedAt = latestDeleteTs)
                } else if (remote == null && localDel > 0L) {
                    upsertRemote += SupabasePlaylistItemRow(
                        userId = userId,
                        playlistId = playlistId,
                        mediaId = mediaId,
                        position = 0,
                        title = "",
                        author = "",
                        addedAt = 0L,
                        deletedAt = latestDeleteTs
                    )
                }
                continue
            }

            if (latestActiveTs == 0L) continue

            val winFromLocal = localTs > remoteTs || (localTs == remoteTs && local != null && remoteAlive == null)
            val winner = if (winFromLocal) local!! else remoteAlive!!.toRecord()

            if (!winFromLocal && local != winner) {
                upsertLocal += winner
            }
            if (localDel in 1L until winner.addedAt) {
                deleteTombstones += key
            }
            val remoteNeedsUpdate = remote == null ||
                remote.deletedAt != null ||
                winner.addedAt > remote.addedAt ||
                winner.position != remote.position ||
                winner.title != remote.title ||
                winner.thumbnailUrl != remote.thumbnailUrl
            if (remoteNeedsUpdate) {
                upsertRemote += SupabasePlaylistItemRow.fromRecord(userId, winner, deletedAt = null)
            }
        }

        return PlaylistItemMergePlan(
            upsertLocal = upsertLocal,
            deleteLocalKeys = deleteLocal.distinct(),
            upsertTombstonesLocal = upsertTombstones,
            deleteTombstonesLocal = deleteTombstones.distinct(),
            upsertRemote = upsertRemote
        )
    }

    fun mergeCounterpartOverrides(
        userId: String,
        localItems: List<CounterpartOverride>,
        localTombstones: Map<String, Long>,
        remoteRows: List<SupabaseCounterpartOverrideRow>
    ): CounterpartMergePlan {
        val localById = localItems.associateBy { it.mediaId }
        val remoteById = remoteRows.associateBy { it.mediaId }
        val allIds = linkedSetOf<String>().apply {
            addAll(localById.keys)
            addAll(localTombstones.keys)
            addAll(remoteById.keys)
        }

        val upsertLocal = mutableListOf<CounterpartOverride>()
        val deleteLocal = mutableListOf<String>()
        val upsertTombstones = mutableListOf<SyncTombstone>()
        val deleteTombstones = mutableListOf<String>()
        val upsertRemote = mutableListOf<SupabaseCounterpartOverrideRow>()

        for (mediaId in allIds) {
            val local = localById[mediaId]?.takeIf { !it.isEmpty }
            val localDel = localTombstones[mediaId] ?: 0L
            val remote = remoteById[mediaId]
            val remoteDel = remote?.deletedAt ?: 0L
            val remoteAlive = remote?.takeIf {
                (remoteDel == 0L || it.updatedAt > remoteDel) && (!it.audioId.isNullOrBlank() || !it.videoId.isNullOrBlank())
            }

            val localTs = local?.updatedAt ?: 0L
            val remoteTs = remoteAlive?.updatedAt ?: 0L
            val latestActiveTs = maxOf(localTs, remoteTs)
            val latestDeleteTs = maxOf(localDel, remoteDel)

            if (latestDeleteTs > 0L && latestDeleteTs >= latestActiveTs) {
                if (local != null) deleteLocal += mediaId
                if (localDel < latestDeleteTs) {
                    upsertTombstones += SyncTombstone(VMTubeSyncConfig.TOMBSTONE_COUNTERPART_OVERRIDE, mediaId, latestDeleteTs)
                }
                if (remote != null && (remote.deletedAt ?: 0L) < latestDeleteTs) {
                    upsertRemote += remote.copy(deletedAt = latestDeleteTs)
                } else if (remote == null && localDel > 0L) {
                    upsertRemote += SupabaseCounterpartOverrideRow(
                        userId = userId,
                        mediaId = mediaId,
                        updatedAt = 0L,
                        deletedAt = latestDeleteTs
                    )
                }
                continue
            }

            if (latestActiveTs == 0L) continue

            val winFromLocal = localTs > remoteTs || (localTs == remoteTs && local != null && remoteAlive == null)
            val winner = if (winFromLocal) local!! else remoteAlive!!.toOverride()

            if (!winFromLocal && local != winner) {
                upsertLocal += winner
            }
            if (localDel in 1L until winner.updatedAt) {
                deleteTombstones += mediaId
            }
            val remoteNeedsUpdate = remote == null ||
                remote.deletedAt != null ||
                winner.updatedAt > remote.updatedAt ||
                winner.audioId != remote.audioId ||
                winner.videoId != remote.videoId ||
                winner.album != remote.album
            if (remoteNeedsUpdate) {
                upsertRemote += SupabaseCounterpartOverrideRow.fromOverride(userId, winner, deletedAt = null)
            }
        }

        return CounterpartMergePlan(
            upsertLocal = upsertLocal,
            deleteLocalMediaIds = deleteLocal.distinct(),
            upsertTombstonesLocal = upsertTombstones,
            deleteTombstonesLocal = deleteTombstones.distinct(),
            upsertRemote = upsertRemote
        )
    }

    fun mergeUserSyncState(
        userId: String,
        deviceId: String,
        localPortableSettings: VMTubePortableSettingsPayload,
        localSettingsUpdatedAt: Long,
        localRecentSearches: List<String>,
        localRecentSearchesUpdatedAt: Long,
        localHistoryClearedAt: Long,
        localPlaybackSession: SavedPlaybackSession?,
        syncPlaybackSessionEnabled: Boolean,
        privateBrowsingEnabled: Boolean,
        remoteRow: SupabaseUserSyncStateRow?
    ): UserSyncStateMergePlan {
        val remoteSettingsTs = remoteRow?.settingsUpdatedAt ?: 0L
        val remoteSearchesTs = remoteRow?.recentSearchesUpdatedAt ?: 0L
        val remoteClearedAt = remoteRow?.historyClearedAt ?: 0L
        val remoteSessionTs = maxOf(
            remoteRow?.sessionUpdatedAt ?: 0L,
            remoteRow?.playbackSession?.savedAtMs ?: 0L
        )

        var applyLocalSettings: Pair<VMTubePortableSettingsPayload, Long>? = null
        val finalSettings: VMTubePortableSettingsPayload
        val finalSettingsTs: Long
        var dirtyRemote = remoteRow == null

        when {
            remoteRow?.portableSettings != null && remoteSettingsTs > localSettingsUpdatedAt -> {
                finalSettings = remoteRow.portableSettings
                finalSettingsTs = remoteSettingsTs
                applyLocalSettings = finalSettings to finalSettingsTs
            }
            localSettingsUpdatedAt > remoteSettingsTs -> {
                finalSettings = localPortableSettings
                finalSettingsTs = localSettingsUpdatedAt
                dirtyRemote = true
            }
            remoteRow?.portableSettings != null -> {
                finalSettings = remoteRow.portableSettings
                finalSettingsTs = remoteSettingsTs
            }
            else -> {
                finalSettings = localPortableSettings
                finalSettingsTs = if (localSettingsUpdatedAt > 0L) localSettingsUpdatedAt else 1L
                dirtyRemote = true
            }
        }

        var applyLocalRecentSearches: Pair<List<String>, Long>? = null
        val finalSearches: List<String>
        val finalSearchesTs: Long

        when {
            !privateBrowsingEnabled && remoteSearchesTs > localRecentSearchesUpdatedAt -> {
                finalSearches = remoteRow?.recentSearches.orEmpty().take(15)
                finalSearchesTs = remoteSearchesTs
                applyLocalRecentSearches = finalSearches to finalSearchesTs
            }
            !privateBrowsingEnabled && localRecentSearchesUpdatedAt > remoteSearchesTs -> {
                finalSearches = localRecentSearches.take(15)
                finalSearchesTs = localRecentSearchesUpdatedAt
                dirtyRemote = true
            }
            remoteRow != null -> {
                finalSearches = remoteRow.recentSearches.take(15)
                finalSearchesTs = remoteSearchesTs
                if (remoteSearchesTs > localRecentSearchesUpdatedAt && remoteRow.recentSearches != localRecentSearches) {
                    applyLocalRecentSearches = finalSearches to finalSearchesTs
                }
            }
            else -> {
                finalSearches = if (privateBrowsingEnabled) emptyList() else localRecentSearches.take(15)
                finalSearchesTs = when {
                    privateBrowsingEnabled -> 0L
                    localRecentSearchesUpdatedAt > 0L -> localRecentSearchesUpdatedAt
                    finalSearches.isNotEmpty() -> 1L
                    else -> 0L
                }
                if (finalSearches.isNotEmpty() || finalSearchesTs > 0L) dirtyRemote = true
            }
        }

        val finalClearedAt = maxOf(localHistoryClearedAt, remoteClearedAt)
        val applyClearedAt = if (finalClearedAt > localHistoryClearedAt) finalClearedAt else null
        if (finalClearedAt > remoteClearedAt) {
            dirtyRemote = true
        }

        var adoptedSession: SavedPlaybackSession? = null
        var finalSession = remoteRow?.playbackSession
        var finalSessionTs = remoteSessionTs
        var finalDeviceId = remoteRow?.sessionDeviceId ?: remoteRow?.playbackSession?.sourceDeviceId

        if (syncPlaybackSessionEnabled && !privateBrowsingEnabled) {
            val localSessionTs = localPlaybackSession?.savedAtMs ?: 0L
            when {
                remoteRow?.playbackSession != null && remoteSessionTs > localSessionTs -> {
                    adoptedSession = remoteRow.playbackSession.toSavedPlaybackSession()
                }
                localPlaybackSession != null && localSessionTs > remoteSessionTs -> {
                    val compacted = VMTubeSyncedPlaybackSession.fromSavedPlaybackSession(
                        session = localPlaybackSession,
                        deviceId = deviceId
                    )
                    finalSession = compacted
                    finalSessionTs = compacted.savedAtMs
                    finalDeviceId = deviceId
                    dirtyRemote = true
                }
            }
        }

        val remoteOut = if (dirtyRemote) {
            SupabaseUserSyncStateRow(
                userId = userId,
                portableSettings = finalSettings,
                recentSearches = finalSearches,
                settingsUpdatedAt = finalSettingsTs,
                recentSearchesUpdatedAt = finalSearchesTs,
                historyClearedAt = finalClearedAt,
                playbackSession = finalSession,
                sessionUpdatedAt = finalSessionTs,
                sessionDeviceId = finalDeviceId
            )
        } else {
            null
        }

        return UserSyncStateMergePlan(
            applyLocalSettings = applyLocalSettings,
            applyLocalRecentSearches = applyLocalRecentSearches,
            applyLocalHistoryClearedAt = applyClearedAt,
            adoptedPlaybackSession = adoptedSession,
            remoteRowToUpsert = remoteOut
        )
    }
}
