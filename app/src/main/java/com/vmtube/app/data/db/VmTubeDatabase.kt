package com.vmtube.app.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.CounterpartOverride
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.LocalPlaylist
import com.vmtube.app.core.model.LocalPlaylistItemRecord
import com.vmtube.app.core.model.LocalPlaylistRecord
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.SubtitleCue
import com.vmtube.app.core.model.SubtitleTrackOption
import com.vmtube.app.core.model.SyncTombstone
import com.vmtube.app.core.model.SyncedLyrics
import com.vmtube.app.core.model.VMTubeSyncConfig
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.core.model.WatchHistoryEntry
import com.vmtube.app.core.util.CounterpartMatcher
import com.vmtube.app.core.util.CounterpartOverridePolicy
import com.vmtube.app.core.util.VMTubeSyncMerger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class VmTubeDatabase(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    private val writeLock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    private val _downloads = MutableStateFlow<List<DownloadedMedia>>(emptyList())
    val downloads: StateFlow<List<DownloadedMedia>> = _downloads.asStateFlow()

    private val _history = MutableStateFlow<List<WatchHistoryEntry>>(emptyList())
    val history: StateFlow<List<WatchHistoryEntry>> = _history.asStateFlow()

    private val _playlists = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    val playlists: StateFlow<List<LocalPlaylist>> = _playlists.asStateFlow()

    private val _watchProgress = MutableStateFlow<Map<String, VideoWatchProgress>>(emptyMap())
    val watchProgress: StateFlow<Map<String, VideoWatchProgress>> = _watchProgress.asStateFlow()

    private val _counterpartOverrides = MutableStateFlow<Map<String, CounterpartOverride>>(emptyMap())
    val counterpartOverrides: StateFlow<Map<String, CounterpartOverride>> = _counterpartOverrides.asStateFlow()

    private val _syncMutationTick = MutableStateFlow(0L)
    val syncMutationTick: StateFlow<Long> = _syncMutationTick.asStateFlow()

    init {
        refreshAllSync()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE downloaded_media (
                media_id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                author TEXT NOT NULL,
                album TEXT,
                duration_seconds INTEGER,
                thumbnail_url TEXT NOT NULL,
                content_mode TEXT NOT NULL,
                video_uri TEXT,
                video_format_label TEXT,
                video_size_bytes INTEGER NOT NULL DEFAULT 0,
                audio_uri TEXT,
                audio_format_label TEXT,
                audio_size_bytes INTEGER NOT NULL DEFAULT 0,
                downloaded_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE watch_history (
                media_id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                author TEXT NOT NULL,
                album TEXT,
                duration_seconds INTEGER,
                thumbnail_url TEXT NOT NULL,
                content_mode TEXT NOT NULL,
                watched_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE local_playlists (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE local_playlist_items (
                playlist_id TEXT NOT NULL,
                media_id TEXT NOT NULL,
                title TEXT NOT NULL,
                author TEXT NOT NULL,
                album TEXT,
                duration_seconds INTEGER,
                thumbnail_url TEXT NOT NULL,
                content_mode TEXT NOT NULL,
                position INTEGER NOT NULL,
                added_at INTEGER NOT NULL,
                PRIMARY KEY (playlist_id, media_id)
            )
            """.trimIndent()
        )
        createLyricsAndSubtitlesTables(db)
        createWatchProgressTable(db)
        createCounterpartOverridesTable(db)
        createSyncTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createLyricsAndSubtitlesTables(db)
        }
        if (oldVersion < 3) {
            createWatchProgressTable(db)
        }
        if (oldVersion < 4) {
            createCounterpartOverridesTable(db)
        }
        if (oldVersion < 5) {
            upgradeToV5Sync(db)
        }
    }

    private fun createSyncTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_tombstones (
                entity_type TEXT NOT NULL,
                entity_id TEXT NOT NULL,
                deleted_at INTEGER NOT NULL,
                PRIMARY KEY (entity_type, entity_id)
            )
            """.trimIndent()
        )
    }

    private fun upgradeToV5Sync(db: SQLiteDatabase) {
        var hasUpdatedAt = false
        db.rawQuery("PRAGMA table_info(local_playlists)", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (nameIdx >= 0 && c.getString(nameIdx) == "updated_at") {
                    hasUpdatedAt = true
                    break
                }
            }
        }
        if (!hasUpdatedAt) {
            db.execSQL("ALTER TABLE local_playlists ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE local_playlists SET updated_at = created_at WHERE updated_at = 0")
        }
        createSyncTables(db)
    }

    private fun createCounterpartOverridesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS counterpart_overrides (
                media_id TEXT PRIMARY KEY,
                audio_id TEXT,
                audio_thumbnail_url TEXT,
                video_id TEXT,
                video_thumbnail_url TEXT,
                album TEXT,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun createWatchProgressTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS video_watch_progress (
                media_id TEXT PRIMARY KEY,
                position_ms INTEGER NOT NULL,
                duration_ms INTEGER NOT NULL,
                completed INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun createLyricsAndSubtitlesTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS saved_lyrics (
                media_id TEXT PRIMARY KEY,
                lyrics_json TEXT NOT NULL,
                saved_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS saved_subtitles (
                media_id TEXT NOT NULL,
                lang_code TEXT NOT NULL,
                label TEXT NOT NULL,
                is_auto INTEGER NOT NULL DEFAULT 0,
                cues_json TEXT NOT NULL,
                saved_at INTEGER NOT NULL,
                PRIMARY KEY (media_id, lang_code)
            )
            """.trimIndent()
        )
    }

    private fun refreshAllSync() {
        synchronized(writeLock) {
            _downloads.value = queryDownloadsSync()
            _history.value = queryHistorySync()
            _playlists.value = queryPlaylistsSync()
            _watchProgress.value = queryWatchProgressSync()
            _counterpartOverrides.value = queryCounterpartOverridesSync()
        }
    }

    fun getDownloadedMediaSync(mediaId: String): DownloadedMedia? {
        synchronized(writeLock) {
            readableDatabase.rawQuery(
                "SELECT * FROM downloaded_media WHERE media_id = ? LIMIT 1",
                arrayOf(mediaId)
            ).use { c ->
                return if (c.moveToFirst()) readDownloadedRow(c) else null
            }
        }
    }

    suspend fun upsertDownloadedVersion(
        item: MediaItem,
        isVideo: Boolean,
        uriString: String,
        formatLabel: String,
        sizeBytes: Long
    ) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val existing = getDownloadedMediaSync(item.id)
            val now = System.currentTimeMillis()
            val values = ContentValues().apply {
                put("media_id", item.id)
                put("title", item.title.ifBlank { existing?.title ?: item.id })
                put("author", item.author.ifBlank { existing?.author ?: "" })
                put("album", CounterpartMatcher.sanitizeAlbumName(item.album) ?: CounterpartMatcher.sanitizeAlbumName(existing?.album))
                if (item.durationSeconds != null) {
                    put("duration_seconds", item.durationSeconds)
                } else if (existing?.durationSeconds != null) {
                    put("duration_seconds", existing.durationSeconds)
                }
                put("thumbnail_url", item.thumbnailUrl.ifBlank { existing?.thumbnailUrl ?: "" })
                put("content_mode", item.contentMode.name)
                if (isVideo) {
                    put("video_uri", uriString)
                    put("video_format_label", formatLabel)
                    put("video_size_bytes", sizeBytes)
                    put("audio_uri", existing?.audioUri)
                    put("audio_format_label", existing?.audioFormatLabel)
                    put("audio_size_bytes", existing?.audioSizeBytes ?: 0L)
                } else {
                    put("video_uri", existing?.videoUri)
                    put("video_format_label", existing?.videoFormatLabel)
                    put("video_size_bytes", existing?.videoSizeBytes ?: 0L)
                    put("audio_uri", uriString)
                    put("audio_format_label", formatLabel)
                    put("audio_size_bytes", sizeBytes)
                }
                put("downloaded_at", now)
            }
            writableDatabase.insertWithOnConflict(
                "downloaded_media",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            _downloads.value = queryDownloadsSync()
        }
    }

    suspend fun deleteDownloadedMedia(mediaId: String) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            writableDatabase.delete("downloaded_media", "media_id = ?", arrayOf(mediaId))
            _downloads.value = queryDownloadsSync()
        }
    }

    suspend fun removeDownloadedVersion(mediaId: String, isVideo: Boolean) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val existing = getDownloadedMediaSync(mediaId) ?: return@withContext
            val keepsOther = if (isVideo) existing.hasAudio else existing.hasVideo
            if (!keepsOther) {
                writableDatabase.delete("downloaded_media", "media_id = ?", arrayOf(mediaId))
            } else {
                val values = ContentValues().apply {
                    if (isVideo) {
                        putNull("video_uri")
                        putNull("video_format_label")
                        put("video_size_bytes", 0L)
                    } else {
                        putNull("audio_uri")
                        putNull("audio_format_label")
                        put("audio_size_bytes", 0L)
                    }
                }
                writableDatabase.update("downloaded_media", values, "media_id = ?", arrayOf(mediaId))
            }
            _downloads.value = queryDownloadsSync()
        }
    }

    private fun bumpSyncMutationTick() {
        _syncMutationTick.value = _syncMutationTick.value + 1L
    }

    private fun recordTombstoneLocked(
        db: SQLiteDatabase,
        type: String,
        id: String,
        deletedAt: Long
    ) {
        val values = ContentValues().apply {
            put("entity_type", type)
            put("entity_id", id)
            put("deleted_at", deletedAt)
        }
        db.insertWithOnConflict("sync_tombstones", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun deleteTombstoneLocked(
        db: SQLiteDatabase,
        type: String,
        id: String
    ) {
        db.delete("sync_tombstones", "entity_type = ? AND entity_id = ?", arrayOf(type, id))
    }

    private fun maxTimestampAboveTombstone(
        db: SQLiteDatabase,
        type: String,
        id: String,
        candidateNow: Long
    ): Long {
        val existingDel = db.rawQuery(
            "SELECT deleted_at FROM sync_tombstones WHERE entity_type = ? AND entity_id = ?",
            arrayOf(type, id)
        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }
        return maxOf(candidateNow, existingDel + 1L)
    }

    suspend fun recordWatch(item: MediaItem) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val db = writableDatabase
            val now = maxTimestampAboveTombstone(
                db,
                VMTubeSyncConfig.TOMBSTONE_WATCH_HISTORY,
                item.id,
                System.currentTimeMillis()
            )
            val values = ContentValues().apply {
                put("media_id", item.id)
                put("title", item.title)
                put("author", item.author)
                put("album", CounterpartMatcher.sanitizeAlbumName(item.album))
                if (item.durationSeconds != null) {
                    put("duration_seconds", item.durationSeconds)
                }
                put("thumbnail_url", item.thumbnailUrl)
                put("content_mode", item.contentMode.name)
                put("watched_at", now)
            }
            db.insertWithOnConflict(
                "watch_history",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            deleteTombstoneLocked(db, VMTubeSyncConfig.TOMBSTONE_WATCH_HISTORY, item.id)
            _history.value = queryHistorySync()
            bumpSyncMutationTick()
        }
    }

    suspend fun removeWatchHistoryItem(mediaId: String) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val db = writableDatabase
            db.delete("watch_history", "media_id = ?", arrayOf(mediaId))
            recordTombstoneLocked(
                db,
                VMTubeSyncConfig.TOMBSTONE_WATCH_HISTORY,
                mediaId,
                System.currentTimeMillis()
            )
            _history.value = queryHistorySync()
            bumpSyncMutationTick()
        }
    }

    suspend fun clearWatchHistory() = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val db = writableDatabase
            db.delete("watch_history", null, null)
            db.delete("video_watch_progress", null, null)
            db.delete(
                "sync_tombstones",
                "entity_type = ?",
                arrayOf(VMTubeSyncConfig.TOMBSTONE_WATCH_HISTORY)
            )
            _history.value = emptyList()
            _watchProgress.value = emptyMap()
            bumpSyncMutationTick()
        }
    }

    fun getWatchProgressSync(mediaId: String): VideoWatchProgress? {
        if (mediaId.isBlank()) return null
        return _watchProgress.value[mediaId]
    }

    suspend fun upsertWatchProgress(progress: VideoWatchProgress) = withContext(Dispatchers.IO) {
        if (progress.mediaId.isBlank()) return@withContext
        synchronized(writeLock) {
            val values = ContentValues().apply {
                put("media_id", progress.mediaId)
                put("position_ms", progress.positionMs)
                put("duration_ms", progress.durationMs)
                put("completed", if (progress.completed) 1 else 0)
                put("updated_at", progress.updatedAt)
            }
            writableDatabase.insertWithOnConflict(
                "video_watch_progress",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            _watchProgress.value = queryWatchProgressSync()
            bumpSyncMutationTick()
        }
    }

    suspend fun clearWatchProgress() = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            writableDatabase.delete("video_watch_progress", null, null)
            _watchProgress.value = emptyMap()
            bumpSyncMutationTick()
        }
    }

    private fun queryWatchProgressSync(): Map<String, VideoWatchProgress> {
        val out = LinkedHashMap<String, VideoWatchProgress>()
        readableDatabase.rawQuery(
            "SELECT * FROM video_watch_progress ORDER BY updated_at DESC LIMIT 1000",
            null
        ).use { c ->
            val idIdx = c.getColumnIndexOrThrow("media_id")
            val posIdx = c.getColumnIndexOrThrow("position_ms")
            val durIdx = c.getColumnIndexOrThrow("duration_ms")
            val compIdx = c.getColumnIndexOrThrow("completed")
            val updIdx = c.getColumnIndexOrThrow("updated_at")
            while (c.moveToNext()) {
                val id = c.getString(idIdx)
                out[id] = VideoWatchProgress(
                    mediaId = id,
                    positionMs = c.getLong(posIdx),
                    durationMs = c.getLong(durIdx),
                    completed = c.getInt(compIdx) != 0,
                    updatedAt = c.getLong(updIdx)
                )
            }
        }
        return out
    }

    suspend fun createPlaylist(title: String): LocalPlaylist = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val id = "local_${UUID.randomUUID().toString().take(8)}"
            val now = System.currentTimeMillis()
            val clean = title.trim().ifBlank { "Playlist" }
            val values = ContentValues().apply {
                put("id", id)
                put("title", clean)
                put("created_at", now)
                put("updated_at", now)
            }
            writableDatabase.insertOrThrow("local_playlists", null, values)
            deleteTombstoneLocked(writableDatabase, VMTubeSyncConfig.TOMBSTONE_PLAYLIST, id)
            _playlists.value = queryPlaylistsSync()
            bumpSyncMutationTick()
            LocalPlaylist(id = id, title = clean, itemCount = 0, thumbnailUrl = "", createdAt = now)
        }
    }

    suspend fun renamePlaylist(playlistId: String, newTitle: String) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val clean = newTitle.trim()
            if (clean.isEmpty()) return@withContext
            val values = ContentValues().apply {
                put("title", clean)
                put("updated_at", System.currentTimeMillis())
            }
            writableDatabase.update("local_playlists", values, "id = ?", arrayOf(playlistId))
            _playlists.value = queryPlaylistsSync()
            bumpSyncMutationTick()
        }
    }

    suspend fun deletePlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val db = writableDatabase
            val now = System.currentTimeMillis()
            db.delete("local_playlist_items", "playlist_id = ?", arrayOf(playlistId))
            db.delete("local_playlists", "id = ?", arrayOf(playlistId))
            db.delete(
                "sync_tombstones",
                "entity_type = ? AND entity_id LIKE ?",
                arrayOf(VMTubeSyncConfig.TOMBSTONE_PLAYLIST_ITEM, "${playlistId}::%")
            )
            recordTombstoneLocked(db, VMTubeSyncConfig.TOMBSTONE_PLAYLIST, playlistId, now)
            _playlists.value = queryPlaylistsSync()
            bumpSyncMutationTick()
        }
    }

    suspend fun addTrackToPlaylist(playlistId: String, item: MediaItem) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val db = writableDatabase
            val nextPos = readableDatabase.rawQuery(
                "SELECT COALESCE(MAX(position), -1) + 1 FROM local_playlist_items WHERE playlist_id = ?",
                arrayOf(playlistId)
            ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

            val itemKey = VMTubeSyncConfig.playlistItemTombstoneKey(playlistId, item.id)
            val now = maxTimestampAboveTombstone(
                db,
                VMTubeSyncConfig.TOMBSTONE_PLAYLIST_ITEM,
                itemKey,
                System.currentTimeMillis()
            )
            val values = ContentValues().apply {
                put("playlist_id", playlistId)
                put("media_id", item.id)
                put("title", item.title)
                put("author", item.author)
                put("album", CounterpartMatcher.sanitizeAlbumName(item.album))
                if (item.durationSeconds != null) {
                    put("duration_seconds", item.durationSeconds)
                }
                put("thumbnail_url", item.thumbnailUrl)
                put("content_mode", item.contentMode.name)
                put("position", nextPos)
                put("added_at", now)
            }
            db.insertWithOnConflict(
                "local_playlist_items",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            deleteTombstoneLocked(db, VMTubeSyncConfig.TOMBSTONE_PLAYLIST_ITEM, itemKey)
            db.execSQL(
                "UPDATE local_playlists SET updated_at = MAX(updated_at, ?) WHERE id = ?",
                arrayOf<Any>(now, playlistId)
            )
            _playlists.value = queryPlaylistsSync()
            bumpSyncMutationTick()
        }
    }

    suspend fun addTracksToPlaylist(playlistId: String, items: List<MediaItem>): Int = withContext(Dispatchers.IO) {
        val valid = items.filter { it.id.isNotBlank() && !it.isPlaylist }
        if (valid.isEmpty()) return@withContext 0
        synchronized(writeLock) {
            val db = writableDatabase
            var nextPos = readableDatabase.rawQuery(
                "SELECT COALESCE(MAX(position), -1) + 1 FROM local_playlist_items WHERE playlist_id = ?",
                arrayOf(playlistId)
            ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
            val baseNow = System.currentTimeMillis()
            var maxTs = baseNow
            var added = 0
            db.beginTransaction()
            try {
                for (item in valid) {
                    val itemKey = VMTubeSyncConfig.playlistItemTombstoneKey(playlistId, item.id)
                    val ts = maxTimestampAboveTombstone(db, VMTubeSyncConfig.TOMBSTONE_PLAYLIST_ITEM, itemKey, baseNow)
                    if (ts > maxTs) maxTs = ts
                    val values = ContentValues().apply {
                        put("playlist_id", playlistId)
                        put("media_id", item.id)
                        put("title", item.title)
                        put("author", item.author)
                        put("album", CounterpartMatcher.sanitizeAlbumName(item.album))
                        if (item.durationSeconds != null) {
                            put("duration_seconds", item.durationSeconds)
                        }
                        put("thumbnail_url", item.thumbnailUrl)
                        put("content_mode", item.contentMode.name)
                        put("position", nextPos++)
                        put("added_at", ts)
                    }
                    db.insertWithOnConflict(
                        "local_playlist_items",
                        null,
                        values,
                        SQLiteDatabase.CONFLICT_REPLACE
                    )
                    deleteTombstoneLocked(db, VMTubeSyncConfig.TOMBSTONE_PLAYLIST_ITEM, itemKey)
                    added++
                }
                db.execSQL(
                    "UPDATE local_playlists SET updated_at = MAX(updated_at, ?) WHERE id = ?",
                    arrayOf<Any>(maxTs, playlistId)
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            _playlists.value = queryPlaylistsSync()
            bumpSyncMutationTick()
            added
        }
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, mediaId: String) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val db = writableDatabase
            val now = System.currentTimeMillis()
            db.delete(
                "local_playlist_items",
                "playlist_id = ? AND media_id = ?",
                arrayOf(playlistId, mediaId)
            )
            recordTombstoneLocked(
                db,
                VMTubeSyncConfig.TOMBSTONE_PLAYLIST_ITEM,
                VMTubeSyncConfig.playlistItemTombstoneKey(playlistId, mediaId),
                now
            )
            db.execSQL(
                "UPDATE local_playlists SET updated_at = MAX(updated_at, ?) WHERE id = ?",
                arrayOf<Any>(now, playlistId)
            )
            _playlists.value = queryPlaylistsSync()
            bumpSyncMutationTick()
        }
    }

    suspend fun getPlaylistTracks(playlistId: String): List<MediaItem> = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val out = mutableListOf<MediaItem>()
            readableDatabase.rawQuery(
                "SELECT * FROM local_playlist_items WHERE playlist_id = ? ORDER BY position ASC, added_at ASC",
                arrayOf(playlistId)
            ).use { c ->
                while (c.moveToNext()) {
                    val mediaId = c.getString(c.getColumnIndexOrThrow("media_id"))
                    val mode = runCatching {
                        ContentMode.valueOf(c.getString(c.getColumnIndexOrThrow("content_mode")))
                    }.getOrDefault(ContentMode.YOUTUBE)
                    val durIdx = c.getColumnIndexOrThrow("duration_seconds")
                    val duration = if (c.isNull(durIdx)) null else c.getLong(durIdx)
                    out.add(
                        MediaItem(
                            id = mediaId,
                            title = c.getString(c.getColumnIndexOrThrow("title")),
                            author = c.getString(c.getColumnIndexOrThrow("author")),
                            album = CounterpartMatcher.sanitizeAlbumName(c.getString(c.getColumnIndexOrThrow("album"))),
                            durationSeconds = duration,
                            thumbnailUrl = c.getString(c.getColumnIndexOrThrow("thumbnail_url")),
                            contentMode = mode
                        )
                    )
                }
            }
            out
        }
    }

    private fun queryDownloadsSync(): List<DownloadedMedia> {
        val out = mutableListOf<DownloadedMedia>()
        readableDatabase.rawQuery(
            "SELECT * FROM downloaded_media ORDER BY downloaded_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(readDownloadedRow(c))
            }
        }
        return out
    }

    private fun readDownloadedRow(c: android.database.Cursor): DownloadedMedia {
        val durIdx = c.getColumnIndexOrThrow("duration_seconds")
        val duration = if (c.isNull(durIdx)) null else c.getLong(durIdx)
        val mode = runCatching {
            ContentMode.valueOf(c.getString(c.getColumnIndexOrThrow("content_mode")))
        }.getOrDefault(ContentMode.YOUTUBE)
        return DownloadedMedia(
            mediaId = c.getString(c.getColumnIndexOrThrow("media_id")),
            title = c.getString(c.getColumnIndexOrThrow("title")),
            author = c.getString(c.getColumnIndexOrThrow("author")),
            album = CounterpartMatcher.sanitizeAlbumName(c.getString(c.getColumnIndexOrThrow("album"))),
            durationSeconds = duration,
            thumbnailUrl = c.getString(c.getColumnIndexOrThrow("thumbnail_url")),
            contentMode = mode,
            videoUri = c.getString(c.getColumnIndexOrThrow("video_uri")),
            videoFormatLabel = c.getString(c.getColumnIndexOrThrow("video_format_label")),
            videoSizeBytes = c.getLong(c.getColumnIndexOrThrow("video_size_bytes")),
            audioUri = c.getString(c.getColumnIndexOrThrow("audio_uri")),
            audioFormatLabel = c.getString(c.getColumnIndexOrThrow("audio_format_label")),
            audioSizeBytes = c.getLong(c.getColumnIndexOrThrow("audio_size_bytes")),
            downloadedAt = c.getLong(c.getColumnIndexOrThrow("downloaded_at"))
        )
    }

    private fun queryHistorySync(): List<WatchHistoryEntry> {
        val out = mutableListOf<WatchHistoryEntry>()
        readableDatabase.rawQuery(
            "SELECT * FROM watch_history ORDER BY watched_at DESC LIMIT 200",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val durIdx = c.getColumnIndexOrThrow("duration_seconds")
                val duration = if (c.isNull(durIdx)) null else c.getLong(durIdx)
                val mode = runCatching {
                    ContentMode.valueOf(c.getString(c.getColumnIndexOrThrow("content_mode")))
                }.getOrDefault(ContentMode.YOUTUBE)
                out.add(
                    WatchHistoryEntry(
                        mediaId = c.getString(c.getColumnIndexOrThrow("media_id")),
                        title = c.getString(c.getColumnIndexOrThrow("title")),
                        author = c.getString(c.getColumnIndexOrThrow("author")),
                        album = CounterpartMatcher.sanitizeAlbumName(c.getString(c.getColumnIndexOrThrow("album"))),
                        durationSeconds = duration,
                        thumbnailUrl = c.getString(c.getColumnIndexOrThrow("thumbnail_url")),
                        contentMode = mode,
                        watchedAt = c.getLong(c.getColumnIndexOrThrow("watched_at"))
                    )
                )
            }
        }
        return out
    }

    private fun queryPlaylistsSync(): List<LocalPlaylist> {
        val out = mutableListOf<LocalPlaylist>()
        readableDatabase.rawQuery(
            """
            SELECT p.id, p.title, p.created_at,
                   (SELECT COUNT(*) FROM local_playlist_items i WHERE i.playlist_id = p.id) AS item_count,
                   (SELECT i.thumbnail_url FROM local_playlist_items i WHERE i.playlist_id = p.id ORDER BY i.position ASC LIMIT 1) AS thumb
            FROM local_playlists p
            ORDER BY p.created_at DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    LocalPlaylist(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        title = c.getString(c.getColumnIndexOrThrow("title")),
                        itemCount = c.getInt(c.getColumnIndexOrThrow("item_count")),
                        thumbnailUrl = c.getString(c.getColumnIndexOrThrow("thumb")) ?: "",
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return out
    }

    suspend fun saveLyrics(mediaId: String, lyrics: SyncedLyrics) = withContext(Dispatchers.IO) {
        if (mediaId.isBlank()) return@withContext
        val stored = lyrics.copy(mediaId = mediaId, isOfflineSaved = true)
        val encoded = json.encodeToString(stored)
        synchronized(writeLock) {
            val values = ContentValues().apply {
                put("media_id", mediaId)
                put("lyrics_json", encoded)
                put("saved_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict(
                "saved_lyrics",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }
    }

    suspend fun getSavedLyrics(mediaId: String): SyncedLyrics? = withContext(Dispatchers.IO) {
        if (mediaId.isBlank()) return@withContext null
        synchronized(writeLock) {
            readableDatabase.rawQuery(
                "SELECT lyrics_json FROM saved_lyrics WHERE media_id = ? LIMIT 1",
                arrayOf(mediaId)
            ).use { c ->
                if (!c.moveToFirst()) return@withContext null
                val raw = c.getString(0)
                runCatching {
                    json.decodeFromString<SyncedLyrics>(raw).copy(isOfflineSaved = true)
                }.getOrNull()
            }
        }
    }

    suspend fun deleteSavedLyrics(mediaId: String) = withContext(Dispatchers.IO) {
        if (mediaId.isBlank()) return@withContext
        synchronized(writeLock) {
            writableDatabase.delete("saved_lyrics", "media_id = ?", arrayOf(mediaId))
        }
    }

    suspend fun saveSubtitles(
        mediaId: String,
        track: SubtitleTrackOption,
        cues: List<SubtitleCue>
    ) = withContext(Dispatchers.IO) {
        if (mediaId.isBlank() || track.languageCode.isBlank() || cues.isEmpty()) return@withContext
        val encoded = json.encodeToString(cues)
        synchronized(writeLock) {
            val values = ContentValues().apply {
                put("media_id", mediaId)
                put("lang_code", track.languageCode)
                put("label", track.label)
                put("is_auto", if (track.isAutoGenerated) 1 else 0)
                put("cues_json", encoded)
                put("saved_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict(
                "saved_subtitles",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }
    }

    suspend fun getSavedSubtitleTracks(mediaId: String): List<SubtitleTrackOption> = withContext(Dispatchers.IO) {
        if (mediaId.isBlank()) return@withContext emptyList()
        synchronized(writeLock) {
            val out = mutableListOf<SubtitleTrackOption>()
            readableDatabase.rawQuery(
                "SELECT lang_code, label, is_auto FROM saved_subtitles WHERE media_id = ? ORDER BY is_auto ASC, lang_code ASC",
                arrayOf(mediaId)
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        SubtitleTrackOption(
                            languageCode = c.getString(0),
                            label = c.getString(1),
                            baseUrl = "",
                            isAutoGenerated = c.getInt(2) != 0
                        )
                    )
                }
            }
            out
        }
    }

    suspend fun getSavedSubtitleCues(mediaId: String, langCode: String): List<SubtitleCue> = withContext(Dispatchers.IO) {
        if (mediaId.isBlank() || langCode.isBlank()) return@withContext emptyList()
        synchronized(writeLock) {
            readableDatabase.rawQuery(
                "SELECT cues_json FROM saved_subtitles WHERE media_id = ? AND lang_code = ? LIMIT 1",
                arrayOf(mediaId, langCode)
            ).use { c ->
                if (!c.moveToFirst()) return@withContext emptyList()
                val raw = c.getString(0)
                runCatching { json.decodeFromString<List<SubtitleCue>>(raw) }.getOrDefault(emptyList())
            }
        }
    }

    suspend fun deleteSavedSubtitles(mediaId: String) = withContext(Dispatchers.IO) {
        if (mediaId.isBlank()) return@withContext
        synchronized(writeLock) {
            writableDatabase.delete("saved_subtitles", "media_id = ?", arrayOf(mediaId))
        }
    }

    fun getCounterpartOverrideSync(mediaId: String): CounterpartOverride? {
        if (mediaId.isBlank()) return null
        return _counterpartOverrides.value[mediaId]
    }

    suspend fun upsertCounterpartOverride(override: CounterpartOverride) = withContext(Dispatchers.IO) {
        if (override.mediaId.isBlank()) return@withContext
        synchronized(writeLock) {
            val db = writableDatabase
            if (override.isEmpty) {
                db.delete("counterpart_overrides", "media_id = ?", arrayOf(override.mediaId))
                recordTombstoneLocked(
                    db,
                    VMTubeSyncConfig.TOMBSTONE_COUNTERPART_OVERRIDE,
                    override.mediaId,
                    maxOf(override.updatedAt, System.currentTimeMillis())
                )
            } else {
                val ts = maxTimestampAboveTombstone(
                    db,
                    VMTubeSyncConfig.TOMBSTONE_COUNTERPART_OVERRIDE,
                    override.mediaId,
                    override.updatedAt
                )
                val values = ContentValues().apply {
                    put("media_id", override.mediaId)
                    put("audio_id", override.audioId?.takeIf { it.isNotBlank() })
                    put("audio_thumbnail_url", override.audioThumbnailUrl?.takeIf { it.isNotBlank() })
                    put("video_id", override.videoId?.takeIf { it.isNotBlank() })
                    put("video_thumbnail_url", override.videoThumbnailUrl?.takeIf { it.isNotBlank() })
                    put("album", CounterpartMatcher.sanitizeAlbumName(override.album))
                    put("updated_at", ts)
                }
                db.insertWithOnConflict(
                    "counterpart_overrides",
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_REPLACE
                )
                deleteTombstoneLocked(db, VMTubeSyncConfig.TOMBSTONE_COUNTERPART_OVERRIDE, override.mediaId)
            }
            _counterpartOverrides.value = queryCounterpartOverridesSync()
            bumpSyncMutationTick()
        }
    }

    suspend fun clearCounterpartOverride(
        mediaId: String,
        targetMode: PlaybackMode? = null
    ) = withContext(Dispatchers.IO) {
        if (mediaId.isBlank()) return@withContext
        synchronized(writeLock) {
            val db = writableDatabase
            val existing = _counterpartOverrides.value[mediaId]
            val remaining = CounterpartOverridePolicy.clearOverrideSide(existing, targetMode)
            if (remaining == null) {
                db.delete("counterpart_overrides", "media_id = ?", arrayOf(mediaId))
                recordTombstoneLocked(
                    db,
                    VMTubeSyncConfig.TOMBSTONE_COUNTERPART_OVERRIDE,
                    mediaId,
                    System.currentTimeMillis()
                )
            } else {
                val values = ContentValues().apply {
                    put("media_id", remaining.mediaId)
                    put("audio_id", remaining.audioId?.takeIf { it.isNotBlank() })
                    put("audio_thumbnail_url", remaining.audioThumbnailUrl?.takeIf { it.isNotBlank() })
                    put("video_id", remaining.videoId?.takeIf { it.isNotBlank() })
                    put("video_thumbnail_url", remaining.videoThumbnailUrl?.takeIf { it.isNotBlank() })
                    put("album", CounterpartMatcher.sanitizeAlbumName(remaining.album))
                    put("updated_at", remaining.updatedAt)
                }
                db.insertWithOnConflict(
                    "counterpart_overrides",
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_REPLACE
                )
                deleteTombstoneLocked(db, VMTubeSyncConfig.TOMBSTONE_COUNTERPART_OVERRIDE, mediaId)
            }
            _counterpartOverrides.value = queryCounterpartOverridesSync()
            bumpSyncMutationTick()
        }
    }

    suspend fun getWatchHistoryForSync(limit: Int = 500): List<WatchHistoryEntry> = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val out = mutableListOf<WatchHistoryEntry>()
            readableDatabase.rawQuery(
                "SELECT * FROM watch_history ORDER BY watched_at DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                val durIdx = c.getColumnIndexOrThrow("duration_seconds")
                val idIdx = c.getColumnIndexOrThrow("media_id")
                val titleIdx = c.getColumnIndexOrThrow("title")
                val authorIdx = c.getColumnIndexOrThrow("author")
                val albumIdx = c.getColumnIndexOrThrow("album")
                val thumbIdx = c.getColumnIndexOrThrow("thumbnail_url")
                val modeIdx = c.getColumnIndexOrThrow("content_mode")
                val watchedIdx = c.getColumnIndexOrThrow("watched_at")
                while (c.moveToNext()) {
                    val mode = runCatching { ContentMode.valueOf(c.getString(modeIdx)) }
                        .getOrDefault(ContentMode.YOUTUBE)
                    out += WatchHistoryEntry(
                        mediaId = c.getString(idIdx),
                        title = c.getString(titleIdx),
                        author = c.getString(authorIdx),
                        album = CounterpartMatcher.sanitizeAlbumName(c.getString(albumIdx)),
                        durationSeconds = if (c.isNull(durIdx)) null else c.getLong(durIdx),
                        thumbnailUrl = c.getString(thumbIdx),
                        contentMode = mode,
                        watchedAt = c.getLong(watchedIdx)
                    )
                }
            }
            out
        }
    }

    suspend fun getWatchProgressForSync(): List<VideoWatchProgress> = withContext(Dispatchers.IO) {
        synchronized(writeLock) { queryWatchProgressSync().values.toList() }
    }

    suspend fun getPlaylistsForSync(): List<LocalPlaylistRecord> = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val out = mutableListOf<LocalPlaylistRecord>()
            readableDatabase.rawQuery(
                "SELECT id, title, created_at, updated_at FROM local_playlists ORDER BY created_at DESC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val created = c.getLong(2)
                    val updated = c.getLong(3)
                    out += LocalPlaylistRecord(
                        id = c.getString(0),
                        title = c.getString(1),
                        createdAt = created,
                        updatedAt = if (updated > 0L) updated else created
                    )
                }
            }
            out
        }
    }

    suspend fun getPlaylistItemsForSync(): List<LocalPlaylistItemRecord> = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val out = mutableListOf<LocalPlaylistItemRecord>()
            readableDatabase.rawQuery(
                "SELECT playlist_id, media_id, position, title, author, album, duration_seconds, thumbnail_url, content_mode, added_at FROM local_playlist_items ORDER BY playlist_id ASC, position ASC, added_at ASC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val duration = if (c.isNull(6)) null else c.getLong(6)
                    val mode = runCatching { ContentMode.valueOf(c.getString(8)) }
                        .getOrDefault(ContentMode.YOUTUBE)
                    out += LocalPlaylistItemRecord(
                        playlistId = c.getString(0),
                        mediaId = c.getString(1),
                        position = c.getInt(2),
                        title = c.getString(3),
                        author = c.getString(4),
                        album = CounterpartMatcher.sanitizeAlbumName(c.getString(5)),
                        durationSeconds = duration,
                        thumbnailUrl = c.getString(7),
                        contentMode = mode,
                        addedAt = c.getLong(9)
                    )
                }
            }
            out
        }
    }

    suspend fun getCounterpartOverridesForSync(): List<CounterpartOverride> = withContext(Dispatchers.IO) {
        synchronized(writeLock) { queryCounterpartOverridesSync().values.toList() }
    }

    suspend fun getTombstonesForType(entityType: String): Map<String, Long> = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val out = LinkedHashMap<String, Long>()
            readableDatabase.rawQuery(
                "SELECT entity_id, deleted_at FROM sync_tombstones WHERE entity_type = ?",
                arrayOf(entityType)
            ).use { c ->
                while (c.moveToNext()) {
                    out[c.getString(0)] = c.getLong(1)
                }
            }
            out
        }
    }

    suspend fun applyWatchHistoryMergePlan(plan: VMTubeSyncMerger.WatchHistoryMergePlan) = withContext(Dispatchers.IO) {
        if (plan.upsertLocal.isEmpty() && plan.deleteLocalMediaIds.isEmpty() &&
            plan.upsertTombstonesLocal.isEmpty() && plan.deleteTombstonesLocal.isEmpty()
        ) return@withContext
        synchronized(writeLock) {
            val db = writableDatabase
            db.beginTransaction()
            try {
                for (mediaId in plan.deleteLocalMediaIds) {
                    db.delete("watch_history", "media_id = ?", arrayOf(mediaId))
                }
                for (entry in plan.upsertLocal) {
                    val values = ContentValues().apply {
                        put("media_id", entry.mediaId)
                        put("title", entry.title)
                        put("author", entry.author)
                        put("album", CounterpartMatcher.sanitizeAlbumName(entry.album))
                        if (entry.durationSeconds != null) {
                            put("duration_seconds", entry.durationSeconds)
                        } else {
                            putNull("duration_seconds")
                        }
                        put("thumbnail_url", entry.thumbnailUrl)
                        put("content_mode", entry.contentMode.name)
                        put("watched_at", entry.watchedAt)
                    }
                    db.insertWithOnConflict("watch_history", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                }
                for (id in plan.deleteTombstonesLocal) {
                    deleteTombstoneLocked(db, VMTubeSyncConfig.TOMBSTONE_WATCH_HISTORY, id)
                }
                for (tomb in plan.upsertTombstonesLocal) {
                    recordTombstoneLocked(db, tomb.entityType, tomb.entityId, tomb.deletedAt)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            _history.value = queryHistorySync()
        }
    }

    suspend fun applyVideoProgressMergePlan(plan: VMTubeSyncMerger.VideoProgressMergePlan) = withContext(Dispatchers.IO) {
        if (plan.upsertLocal.isEmpty()) return@withContext
        synchronized(writeLock) {
            val db = writableDatabase
            db.beginTransaction()
            try {
                for (progress in plan.upsertLocal) {
                    val values = ContentValues().apply {
                        put("media_id", progress.mediaId)
                        put("position_ms", progress.positionMs)
                        put("duration_ms", progress.durationMs)
                        put("completed", if (progress.completed) 1 else 0)
                        put("updated_at", progress.updatedAt)
                    }
                    db.insertWithOnConflict("video_watch_progress", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            _watchProgress.value = queryWatchProgressSync()
        }
    }

    suspend fun applyPlaylistsMergePlan(plan: VMTubeSyncMerger.PlaylistMergePlan) = withContext(Dispatchers.IO) {
        if (plan.upsertLocal.isEmpty() && plan.deleteLocalPlaylistIds.isEmpty() &&
            plan.upsertTombstonesLocal.isEmpty() && plan.deleteTombstonesLocal.isEmpty()
        ) return@withContext
        synchronized(writeLock) {
            val db = writableDatabase
            db.beginTransaction()
            try {
                for (playlistId in plan.deleteLocalPlaylistIds) {
                    db.delete("local_playlist_items", "playlist_id = ?", arrayOf(playlistId))
                    db.delete("local_playlists", "id = ?", arrayOf(playlistId))
                }
                for (pl in plan.upsertLocal) {
                    val values = ContentValues().apply {
                        put("id", pl.id)
                        put("title", pl.title)
                        put("created_at", pl.createdAt)
                        put("updated_at", pl.updatedAt)
                    }
                    db.insertWithOnConflict("local_playlists", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                }
                for (id in plan.deleteTombstonesLocal) {
                    deleteTombstoneLocked(db, VMTubeSyncConfig.TOMBSTONE_PLAYLIST, id)
                }
                for (tomb in plan.upsertTombstonesLocal) {
                    recordTombstoneLocked(db, tomb.entityType, tomb.entityId, tomb.deletedAt)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            _playlists.value = queryPlaylistsSync()
        }
    }

    suspend fun applyPlaylistItemsMergePlan(plan: VMTubeSyncMerger.PlaylistItemMergePlan) = withContext(Dispatchers.IO) {
        if (plan.upsertLocal.isEmpty() && plan.deleteLocalKeys.isEmpty() &&
            plan.upsertTombstonesLocal.isEmpty() && plan.deleteTombstonesLocal.isEmpty()
        ) return@withContext
        synchronized(writeLock) {
            val db = writableDatabase
            db.beginTransaction()
            try {
                for ((playlistId, mediaId) in plan.deleteLocalKeys) {
                    db.delete(
                        "local_playlist_items",
                        "playlist_id = ? AND media_id = ?",
                        arrayOf(playlistId, mediaId)
                    )
                }
                for (item in plan.upsertLocal) {
                    val values = ContentValues().apply {
                        put("playlist_id", item.playlistId)
                        put("media_id", item.mediaId)
                        put("position", item.position)
                        put("title", item.title)
                        put("author", item.author)
                        put("album", CounterpartMatcher.sanitizeAlbumName(item.album))
                        if (item.durationSeconds != null) {
                            put("duration_seconds", item.durationSeconds)
                        } else {
                            putNull("duration_seconds")
                        }
                        put("thumbnail_url", item.thumbnailUrl)
                        put("content_mode", item.contentMode.name)
                        put("added_at", item.addedAt)
                    }
                    db.insertWithOnConflict("local_playlist_items", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                }
                for (key in plan.deleteTombstonesLocal) {
                    deleteTombstoneLocked(db, VMTubeSyncConfig.TOMBSTONE_PLAYLIST_ITEM, key)
                }
                for (tomb in plan.upsertTombstonesLocal) {
                    recordTombstoneLocked(db, tomb.entityType, tomb.entityId, tomb.deletedAt)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            _playlists.value = queryPlaylistsSync()
        }
    }

    suspend fun applyCounterpartMergePlan(plan: VMTubeSyncMerger.CounterpartMergePlan) = withContext(Dispatchers.IO) {
        if (plan.upsertLocal.isEmpty() && plan.deleteLocalMediaIds.isEmpty() &&
            plan.upsertTombstonesLocal.isEmpty() && plan.deleteTombstonesLocal.isEmpty()
        ) return@withContext
        synchronized(writeLock) {
            val db = writableDatabase
            db.beginTransaction()
            try {
                for (mediaId in plan.deleteLocalMediaIds) {
                    db.delete("counterpart_overrides", "media_id = ?", arrayOf(mediaId))
                }
                for (ov in plan.upsertLocal) {
                    val values = ContentValues().apply {
                        put("media_id", ov.mediaId)
                        put("audio_id", ov.audioId?.takeIf { it.isNotBlank() })
                        put("audio_thumbnail_url", ov.audioThumbnailUrl?.takeIf { it.isNotBlank() })
                        put("video_id", ov.videoId?.takeIf { it.isNotBlank() })
                        put("video_thumbnail_url", ov.videoThumbnailUrl?.takeIf { it.isNotBlank() })
                        put("album", CounterpartMatcher.sanitizeAlbumName(ov.album))
                        put("updated_at", ov.updatedAt)
                    }
                    db.insertWithOnConflict("counterpart_overrides", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                }
                for (id in plan.deleteTombstonesLocal) {
                    deleteTombstoneLocked(db, VMTubeSyncConfig.TOMBSTONE_COUNTERPART_OVERRIDE, id)
                }
                for (tomb in plan.upsertTombstonesLocal) {
                    recordTombstoneLocked(db, tomb.entityType, tomb.entityId, tomb.deletedAt)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            _counterpartOverrides.value = queryCounterpartOverridesSync()
        }
    }

    private fun queryCounterpartOverridesSync(): Map<String, CounterpartOverride> {
        val out = LinkedHashMap<String, CounterpartOverride>()
        readableDatabase.rawQuery(
            "SELECT media_id, audio_id, audio_thumbnail_url, video_id, video_thumbnail_url, album, updated_at FROM counterpart_overrides",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val mediaId = c.getString(0)
                if (!mediaId.isNullOrBlank()) {
                    out[mediaId] = CounterpartOverride(
                        mediaId = mediaId,
                        audioId = c.getString(1)?.takeIf { it.isNotBlank() },
                        audioThumbnailUrl = c.getString(2)?.takeIf { it.isNotBlank() },
                        videoId = c.getString(3)?.takeIf { it.isNotBlank() },
                        videoThumbnailUrl = c.getString(4)?.takeIf { it.isNotBlank() },
                        album = CounterpartMatcher.sanitizeAlbumName(c.getString(5)),
                        updatedAt = c.getLong(6)
                    )
                }
            }
        }
        return out
    }

    companion object {
        private const val DB_NAME = "vmtube.db"
        private const val DB_VERSION = 5
    }
}
