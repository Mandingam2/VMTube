package com.vmtube.app

import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.util.DownloadDuplicateFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadDuplicateFilterTest {

    private fun track(id: String, isPlaylist: Boolean = false) = MediaItem(
        id = id,
        title = "Title $id",
        author = "Artist",
        isPlaylist = isPlaylist
    )

    @Test
    fun skipsAlreadyDownloadedVideoVersion() {
        val plan = DownloadDuplicateFilter.filterRequests(
            items = listOf(track("v1")),
            mode = DownloadMode.VIDEO,
            isAlreadyDownloaded = { id, isVid -> id == "v1" && isVid },
            activeJobKeys = emptySet()
        )
        assertTrue(plan.tasks.isEmpty())
        assertEquals(1, plan.skippedAlreadyDownloaded)
        assertEquals(0, plan.skippedAlreadyQueued)
    }

    @Test
    fun skipsAlreadyDownloadedAudioVersion() {
        val plan = DownloadDuplicateFilter.filterRequests(
            items = listOf(track("a1")),
            mode = DownloadMode.AUDIO,
            isAlreadyDownloaded = { id, isVid -> id == "a1" && !isVid },
            activeJobKeys = emptySet()
        )
        assertTrue(plan.tasks.isEmpty())
        assertEquals(1, plan.skippedAlreadyDownloaded)
        assertEquals(0, plan.skippedAlreadyQueued)
    }

    @Test
    fun plansOnlyMissingSideInBothMode() {
        // Only video already downloaded -> should only plan audio
        val audioOnlyPlan = DownloadDuplicateFilter.filterRequests(
            items = listOf(track("m1")),
            mode = DownloadMode.BOTH,
            isAlreadyDownloaded = { id, isVid -> id == "m1" && isVid },
            activeJobKeys = emptySet()
        )
        assertEquals(1, audioOnlyPlan.tasks.size)
        assertEquals(false, audioOnlyPlan.tasks.first().isVideo)
        assertEquals(1, audioOnlyPlan.skippedAlreadyDownloaded)

        // Only audio already downloaded -> should only plan video
        val videoOnlyPlan = DownloadDuplicateFilter.filterRequests(
            items = listOf(track("m2")),
            mode = DownloadMode.BOTH,
            isAlreadyDownloaded = { id, isVid -> id == "m2" && !isVid },
            activeJobKeys = emptySet()
        )
        assertEquals(1, videoOnlyPlan.tasks.size)
        assertEquals(true, videoOnlyPlan.tasks.first().isVideo)
        assertEquals(1, videoOnlyPlan.skippedAlreadyDownloaded)

        // Both already downloaded -> plans nothing
        val nonePlan = DownloadDuplicateFilter.filterRequests(
            items = listOf(track("m3")),
            mode = DownloadMode.BOTH,
            isAlreadyDownloaded = { id, _ -> id == "m3" },
            activeJobKeys = emptySet()
        )
        assertTrue(nonePlan.tasks.isEmpty())
        assertEquals(2, nonePlan.skippedAlreadyDownloaded)
    }

    @Test
    fun allowsRedownloadWhenMissingFromStorage() {
        val plan = DownloadDuplicateFilter.filterRequests(
            items = listOf(track("deleted_1")),
            mode = DownloadMode.VIDEO,
            isAlreadyDownloaded = { _, _ -> false },
            activeJobKeys = emptySet()
        )
        assertEquals(1, plan.tasks.size)
        assertEquals("deleted_1", plan.tasks.first().item.id)
        assertEquals(0, plan.skippedAlreadyDownloaded)
    }

    @Test
    fun preventsDuplicateActiveOrQueuedJobsAndHandlesBatchPlaylist() {
        val batch = listOf(
            track("done_track"),
            track("queued_track"),
            track("fresh_track"),
            track("fresh_track"), // duplicate inside batch itself
            track("playlist_stub", isPlaylist = true)
        )
        val plan = DownloadDuplicateFilter.filterRequests(
            items = batch,
            mode = DownloadMode.AUDIO,
            isAlreadyDownloaded = { id, isVid -> id == "done_track" && !isVid },
            activeJobKeys = setOf("queued_track" to false)
        )
        assertEquals(listOf("fresh_track" to false), plan.tasks.map { it.item.id to it.isVideo })
        assertEquals(1, plan.skippedAlreadyDownloaded)
        assertEquals(2, plan.skippedAlreadyQueued)
    }
}
