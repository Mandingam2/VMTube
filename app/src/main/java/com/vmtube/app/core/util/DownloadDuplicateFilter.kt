package com.vmtube.app.core.util

import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.MediaItem

data class PlannedDownloadTask(
    val item: MediaItem,
    val isVideo: Boolean
)

data class DownloadPlanResult(
    val tasks: List<PlannedDownloadTask>,
    val skippedAlreadyDownloaded: Int,
    val skippedAlreadyQueued: Int
)

/**
 * Pure planner that prevents re-downloading media versions already stored on disk
 * or currently pending/active in the download queue.
 */
object DownloadDuplicateFilter {

    fun filterRequests(
        items: List<MediaItem>,
        mode: DownloadMode,
        isAlreadyDownloaded: (mediaId: String, isVideo: Boolean) -> Boolean,
        activeJobKeys: Set<Pair<String, Boolean>>
    ): DownloadPlanResult {
        val requestedSides = when (mode) {
            DownloadMode.VIDEO -> listOf(true)
            DownloadMode.AUDIO -> listOf(false)
            DownloadMode.BOTH -> listOf(true, false)
        }
        val seenActiveOrPlanned = activeJobKeys.toHashSet()
        val tasks = mutableListOf<PlannedDownloadTask>()
        var skippedDownloaded = 0
        var skippedQueued = 0

        for (item in items) {
            if (item.id.isBlank() || item.isPlaylist) continue
            for (isVideo in requestedSides) {
                if (isAlreadyDownloaded(item.id, isVideo)) {
                    skippedDownloaded += 1
                    continue
                }
                val key = item.id to isVideo
                if (!seenActiveOrPlanned.add(key)) {
                    skippedQueued += 1
                    continue
                }
                tasks.add(PlannedDownloadTask(item = item, isVideo = isVideo))
            }
        }

        return DownloadPlanResult(
            tasks = tasks,
            skippedAlreadyDownloaded = skippedDownloaded,
            skippedAlreadyQueued = skippedQueued
        )
    }
}
