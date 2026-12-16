package com.vmtube.app.data.cache

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.FeedShelf
import com.vmtube.app.core.model.RecommendationMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class CachedHomeFeed(
    val savedAtMs: Long,
    val shelves: List<FeedShelf>
)

/**
 * Lightweight RAM + atomic disk JSON cache for Home shelves so app startup
 * and YouTube <-> YT Music mode switches render instantaneously.
 */
class HomeFeedCache(
    private val cacheDir: File
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val memoryCache = ConcurrentHashMap<String, CachedHomeFeed>()
    private val diskLock = Any()

    fun key(mode: ContentMode, recoMode: RecommendationMode, isSignedIn: Boolean): String =
        "${mode.name}_${recoMode.name}_${if (isSignedIn) "auth" else "guest"}"

    fun getMemory(mode: ContentMode, recoMode: RecommendationMode, isSignedIn: Boolean): CachedHomeFeed? {
        return memoryCache[key(mode, recoMode, isSignedIn)]
    }

    suspend fun getOrReadDisk(
        mode: ContentMode,
        recoMode: RecommendationMode,
        isSignedIn: Boolean
    ): CachedHomeFeed? {
        val k = key(mode, recoMode, isSignedIn)
        memoryCache[k]?.let { return it }

        return withContext(Dispatchers.IO) {
            memoryCache[k]?.let { return@withContext it }
            val file = File(cacheDir, "$k.json")
            if (!file.exists()) return@withContext null

            val parsed = runCatching {
                val raw = synchronized(diskLock) {
                    if (file.exists()) file.readText() else ""
                }
                if (raw.isBlank()) null else json.decodeFromString<CachedHomeFeed>(raw)
            }.onFailure {
                runCatching { file.delete() }
            }.getOrNull()

            if (parsed != null && parsed.shelves.isNotEmpty()) {
                memoryCache[k] = parsed
                parsed
            } else {
                if (parsed != null && parsed.shelves.isEmpty()) {
                    runCatching { file.delete() }
                }
                null
            }
        }
    }

    suspend fun put(
        mode: ContentMode,
        recoMode: RecommendationMode,
        isSignedIn: Boolean,
        shelves: List<FeedShelf>
    ) {
        if (shelves.isEmpty()) return
        val k = key(mode, recoMode, isSignedIn)
        val entry = CachedHomeFeed(
            savedAtMs = System.currentTimeMillis(),
            shelves = shelves
        )
        memoryCache[k] = entry

        withContext(Dispatchers.IO) {
            runCatching {
                synchronized(diskLock) {
                    if (!cacheDir.exists()) {
                        cacheDir.mkdirs()
                    }
                    val target = File(cacheDir, "$k.json")
                    val tmp = File(cacheDir, "$k.json.tmp")
                    tmp.writeText(json.encodeToString(entry))
                    if (target.exists()) {
                        target.delete()
                    }
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                }
            }
        }
    }

    fun isFresh(entry: CachedHomeFeed, maxAgeMs: Long = DEFAULT_FRESH_TTL_MS): Boolean {
        return (System.currentTimeMillis() - entry.savedAtMs) < maxAgeMs
    }

    suspend fun clearAll() {
        memoryCache.clear()
        withContext(Dispatchers.IO) {
            runCatching {
                synchronized(diskLock) {
                    cacheDir.listFiles()?.forEach { it.delete() }
                }
            }
        }
    }

    companion object {
        const val DEFAULT_FRESH_TTL_MS = 2L * 60L * 1000L
    }
}
