package com.vmtube.app.core.util

import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.DownloadedMedia

data class DownloadDeletionPlan(
    val deleteVideoFile: Boolean,
    val deleteAudioFile: Boolean,
    val removeDatabaseRow: Boolean,
    val deleteSavedLyrics: Boolean,
    val deleteSavedSubtitles: Boolean
) {
    val isNoOp: Boolean get() = !deleteVideoFile && !deleteAudioFile && !removeDatabaseRow
}

/**
 * Pure policy computing which downloaded files, database records, and cached offline
 * companion data (lyrics/subtitles) should be removed when deleting video only,
 * audio only, or both.
 */
object DownloadDeletionPolicy {

    fun availableDeletionModes(media: DownloadedMedia): List<DownloadMode> {
        return when {
            media.hasVideo && media.hasAudio -> listOf(DownloadMode.VIDEO, DownloadMode.AUDIO, DownloadMode.BOTH)
            media.hasVideo -> listOf(DownloadMode.VIDEO)
            media.hasAudio -> listOf(DownloadMode.AUDIO)
            else -> emptyList()
        }
    }

    fun defaultSelectionMode(media: DownloadedMedia): DownloadMode {
        return when {
            media.hasVideo && media.hasAudio -> DownloadMode.BOTH
            media.hasVideo -> DownloadMode.VIDEO
            media.hasAudio -> DownloadMode.AUDIO
            else -> DownloadMode.BOTH
        }
    }

    fun planDeletion(media: DownloadedMedia, requestedMode: DownloadMode): DownloadDeletionPlan {
        val deleteVideo = media.hasVideo && (requestedMode == DownloadMode.VIDEO || requestedMode == DownloadMode.BOTH)
        val deleteAudio = media.hasAudio && (requestedMode == DownloadMode.AUDIO || requestedMode == DownloadMode.BOTH)
        if (!deleteVideo && !deleteAudio) {
            val emptyEntry = !media.hasVideo && !media.hasAudio
            return DownloadDeletionPlan(
                deleteVideoFile = false,
                deleteAudioFile = false,
                removeDatabaseRow = emptyEntry,
                deleteSavedLyrics = emptyEntry,
                deleteSavedSubtitles = emptyEntry
            )
        }
        val remainingVideo = media.hasVideo && !deleteVideo
        val remainingAudio = media.hasAudio && !deleteAudio
        val removeRow = !remainingVideo && !remainingAudio
        return DownloadDeletionPlan(
            deleteVideoFile = deleteVideo,
            deleteAudioFile = deleteAudio,
            removeDatabaseRow = removeRow,
            deleteSavedLyrics = removeRow,
            deleteSavedSubtitles = deleteVideo || removeRow
        )
    }
}
