package com.vmtube.app.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.CounterpartOverride
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.LocalPlaylist
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.SubtitleCue
import com.vmtube.app.core.model.SubtitleTrackOption
import com.vmtube.app.core.model.SyncedLyrics
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.core.model.WatchHistoryEntry
import com.vmtube.app.core.util.CounterpartMatcher
import com.vmtube.app.core.util.CounterpartOverridePolicy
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
                created_at INTEGER NOT NULL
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

    suspend fun recordWatch(item: MediaItem) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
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
                put("watched_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict(
                "watch_history",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            _history.value = queryHistorySync()
        }
    }

    suspend fun removeWatchHistoryItem(mediaId: String) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            writableDatabase.delete("watch_history", "media_id = ?", arrayOf(mediaId))
            _history.value = queryHistorySync()
        }
    }

    suspend fun clearWatchHistory() = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            writableDatabase.delete("watch_history", null, null)
            writableDatabase.delete("video_watch_progress", null, null)
            _history.value = emptyList()
            _watchProgress.value = emptyMap()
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
        }
    }

    suspend fun clearWatchProgress() = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            writableDatabase.delete("video_watch_progress", null, null)
            _watchProgress.value = emptyMap()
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
            }
            writableDatabase.insertOrThrow("local_playlists", null, values)
            _playlists.value = queryPlaylistsSync()
            LocalPlaylist(id = id, title = clean, itemCount = 0, thumbnailUrl = "", createdAt = now)
        }
    }

    suspend fun renamePlaylist(playlistId: String, newTitle: String) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val clean = newTitle.trim()
            if (clean.isEmpty()) return@withContext
            val values = ContentValues().apply { put("title", clean) }
            writableDatabase.update("local_playlists", values, "id = ?", arrayOf(playlistId))
            _playlists.value = queryPlaylistsSync()
        }
    }

    suspend fun deletePlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            writableDatabase.delete("local_playlist_items", "playlist_id = ?", arrayOf(playlistId))
            writableDatabase.delete("local_playlists", "id = ?", arrayOf(playlistId))
            _playlists.value = queryPlaylistsSync()
        }
    }

    suspend fun addTrackToPlaylist(playlistId: String, item: MediaItem) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            val nextPos = readableDatabase.rawQuery(
                "SELECT COALESCE(MAX(position), -1) + 1 FROM local_playlist_items WHERE playlist_id = ?",
                arrayOf(playlistId)
            ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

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
                put("added_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict(
                "local_playlist_items",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            _playlists.value = queryPlaylistsSync()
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
            val now = System.currentTimeMillis()
            var added = 0
            db.beginTransaction()
            try {
                for (item in valid) {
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
                        put("added_at", now)
                    }
                    db.insertWithOnConflict(
                        "local_playlist_items",
                        null,
                        values,
                        SQLiteDatabase.CONFLICT_REPLACE
                    )
                    added++
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            _playlists.value = queryPlaylistsSync()
            added
        }
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, mediaId: String) = withContext(Dispatchers.IO) {
        synchronized(writeLock) {
            writableDatabase.delete(
                "local_playlist_items",
                "playlist_id = ? AND media_id = ?",
                arrayOf(playlistId, mediaId)
            )
            _playlists.value = queryPlaylistsSync()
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
            if (override.isEmpty) {
                writableDatabase.delete("counterpart_overrides", "media_id = ?", arrayOf(override.mediaId))
            } else {
                val values = ContentValues().apply {
                    put("media_id", override.mediaId)
                    put("audio_id", override.audioId?.takeIf { it.isNotBlank() })
                    put("audio_thumbnail_url", override.audioThumbnailUrl?.takeIf { it.isNotBlank() })
                    put("video_id", override.videoId?.takeIf { it.isNotBlank() })
                    put("video_thumbnail_url", override.videoThumbnailUrl?.takeIf { it.isNotBlank() })
                    put("album", CounterpartMatcher.sanitizeAlbumName(override.album))
                    put("updated_at", override.updatedAt)
                }
                writableDatabase.insertWithOnConflict(
                    "counterpart_overrides",
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            _counterpartOverrides.value = queryCounterpartOverridesSync()
        }
    }

    suspend fun clearCounterpartOverride(
        mediaId: String,
        targetMode: PlaybackMode? = null
    ) = withContext(Dispatchers.IO) {
        if (mediaId.isBlank()) return@withContext
        synchronized(writeLock) {
            val existing = _counterpartOverrides.value[mediaId]
            val remaining = CounterpartOverridePolicy.clearOverrideSide(existing, targetMode)
            if (remaining == null) {
                writableDatabase.delete("counterpart_overrides", "media_id = ?", arrayOf(mediaId))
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
                writableDatabase.insertWithOnConflict(
                    "counterpart_overrides",
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_REPLACE
                )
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
        private const val DB_VERSION = 4
    }
}
