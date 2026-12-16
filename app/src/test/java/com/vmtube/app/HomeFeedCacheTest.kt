package com.vmtube.app

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.FeedShelf
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.RecommendationMode
import com.vmtube.app.data.cache.CachedHomeFeed
import com.vmtube.app.data.cache.HomeFeedCache
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class HomeFeedCacheTest {

    private lateinit var tempDir: File
    private lateinit var cache: HomeFeedCache

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("home_feed_cache_test").toFile()
        cache = HomeFeedCache(tempDir)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun sampleShelves(prefix: String) = listOf(
        FeedShelf(
            id = "${prefix}_shelf",
            title = "Shelf $prefix",
            items = listOf(
                MediaItem(id = "${prefix}_1", title = "Title 1", author = "Author 1"),
                MediaItem(id = "${prefix}_2", title = "Title 2", author = "Author 2")
            ),
            isHorizontal = true
        )
    )

    @Test
    fun putAndReloadAcrossFreshInstanceFromDisk() = runBlocking {
        val expected = sampleShelves("yt")
        cache.put(ContentMode.YOUTUBE, RecommendationMode.BOTH, isSignedIn = true, shelves = expected)

        assertNotNull(cache.getMemory(ContentMode.YOUTUBE, RecommendationMode.BOTH, isSignedIn = true))

        // Fresh instance has empty RAM cache and must load cleanly from disk
        val reloaded = HomeFeedCache(tempDir)
        assertNull(reloaded.getMemory(ContentMode.YOUTUBE, RecommendationMode.BOTH, isSignedIn = true))
        val fromDisk = reloaded.getOrReadDisk(ContentMode.YOUTUBE, RecommendationMode.BOTH, isSignedIn = true)
        assertNotNull(fromDisk)
        assertEquals(expected, fromDisk!!.shelves)
    }

    @Test
    fun keysAreIsolatedByModeRecommendationAndAuth() = runBlocking {
        val ytAuth = sampleShelves("yt_auth")
        val ytmAuth = sampleShelves("ytm_auth")
        val ytGuest = sampleShelves("yt_guest")

        cache.put(ContentMode.YOUTUBE, RecommendationMode.BOTH, isSignedIn = true, shelves = ytAuth)
        cache.put(ContentMode.YOUTUBE_MUSIC, RecommendationMode.ONLINE_GOOGLE, isSignedIn = true, shelves = ytmAuth)
        cache.put(ContentMode.YOUTUBE, RecommendationMode.BOTH, isSignedIn = false, shelves = ytGuest)

        val reloaded = HomeFeedCache(tempDir)
        assertEquals(ytAuth, reloaded.getOrReadDisk(ContentMode.YOUTUBE, RecommendationMode.BOTH, true)?.shelves)
        assertEquals(ytmAuth, reloaded.getOrReadDisk(ContentMode.YOUTUBE_MUSIC, RecommendationMode.ONLINE_GOOGLE, true)?.shelves)
        assertEquals(ytGuest, reloaded.getOrReadDisk(ContentMode.YOUTUBE, RecommendationMode.BOTH, false)?.shelves)
        assertNull(reloaded.getOrReadDisk(ContentMode.YOUTUBE_MUSIC, RecommendationMode.LOCAL_OFFLINE, false))
    }

    @Test
    fun isFreshRespectsTtl() {
        val recent = CachedHomeFeed(savedAtMs = System.currentTimeMillis() - 10_000L, shelves = sampleShelves("a"))
        val expired = CachedHomeFeed(savedAtMs = System.currentTimeMillis() - 180_000L, shelves = sampleShelves("b"))

        assertTrue(cache.isFresh(recent, maxAgeMs = 120_000L))
        assertFalse(cache.isFresh(expired, maxAgeMs = 120_000L))
    }

    @Test
    fun corruptDiskFileIsIgnoredWithoutThrowing() = runBlocking {
        val key = cache.key(ContentMode.YOUTUBE, RecommendationMode.ONLINE_GOOGLE, isSignedIn = false)
        tempDir.mkdirs()
        File(tempDir, "$key.json").writeText("{broken-json")

        val loaded = cache.getOrReadDisk(ContentMode.YOUTUBE, RecommendationMode.ONLINE_GOOGLE, isSignedIn = false)
        assertNull(loaded)
        assertFalse(File(tempDir, "$key.json").exists())
    }

    @Test
    fun clearAllRemovesMemoryAndDiskEntries() = runBlocking {
        cache.put(ContentMode.YOUTUBE, RecommendationMode.BOTH, isSignedIn = true, shelves = sampleShelves("c"))
        cache.clearAll()

        assertNull(cache.getMemory(ContentMode.YOUTUBE, RecommendationMode.BOTH, isSignedIn = true))
        val reloaded = HomeFeedCache(tempDir)
        assertNull(reloaded.getOrReadDisk(ContentMode.YOUTUBE, RecommendationMode.BOTH, isSignedIn = true))
    }
}
