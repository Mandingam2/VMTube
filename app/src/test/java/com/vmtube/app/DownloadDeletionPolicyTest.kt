package com.vmtube.app

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadMode
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.util.DownloadDeletionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadDeletionPolicyTest {

    private val dualItem = DownloadedMedia(
        mediaId = "dual1234567",
        title = "Song & Clip",
        author = "Artist",
        contentMode = ContentMode.YOUTUBE_MUSIC,
        videoUri = "file:///data/user/0/com.vmtube.app/files/protected_media/video/clip.mp4",
        videoFormatLabel = "1080p MP4",
        videoSizeBytes = 25_000_000L,
        audioUri = "file:///data/user/0/com.vmtube.app/files/protected_media/audio/song.mp3",
        audioFormatLabel = "320kbps MP3",
        audioSizeBytes = 8_000_000L
    )

    private val videoOnlyItem = dualItem.copy(
        mediaId = "vidOnly1234",
        audioUri = null,
        audioFormatLabel = null,
        audioSizeBytes = 0L
    )

    private val audioOnlyItem = dualItem.copy(
        mediaId = "audOnly1234",
        videoUri = null,
        videoFormatLabel = null,
        videoSizeBytes = 0L
    )

    @Test
    fun availableDeletionModesMatchesPresentFiles() {
        assertEquals(
            listOf(DownloadMode.VIDEO, DownloadMode.AUDIO, DownloadMode.BOTH),
            DownloadDeletionPolicy.availableDeletionModes(dualItem)
        )
        assertEquals(
            listOf(DownloadMode.VIDEO),
            DownloadDeletionPolicy.availableDeletionModes(videoOnlyItem)
        )
        assertEquals(
            listOf(DownloadMode.AUDIO),
            DownloadDeletionPolicy.availableDeletionModes(audioOnlyItem)
        )
    }

    @Test
    fun deletingOnlyVideoFromDualItemKeepsAudioRowAndLyrics() {
        val plan = DownloadDeletionPolicy.planDeletion(dualItem, DownloadMode.VIDEO)
        assertTrue(plan.deleteVideoFile)
        assertFalse(plan.deleteAudioFile)
        assertFalse(plan.removeDatabaseRow)
        assertFalse(plan.deleteSavedLyrics)
        assertTrue(plan.deleteSavedSubtitles)
        assertFalse(plan.isNoOp)
    }

    @Test
    fun deletingOnlyAudioFromDualItemKeepsVideoRowLyricsAndSubtitles() {
        val plan = DownloadDeletionPolicy.planDeletion(dualItem, DownloadMode.AUDIO)
        assertFalse(plan.deleteVideoFile)
        assertTrue(plan.deleteAudioFile)
        assertFalse(plan.removeDatabaseRow)
        assertFalse(plan.deleteSavedLyrics)
        assertFalse(plan.deleteSavedSubtitles)
        assertFalse(plan.isNoOp)
    }

    @Test
    fun deletingBothFromDualItemRemovesAllFilesAndCompanionCache() {
        val plan = DownloadDeletionPolicy.planDeletion(dualItem, DownloadMode.BOTH)
        assertTrue(plan.deleteVideoFile)
        assertTrue(plan.deleteAudioFile)
        assertTrue(plan.removeDatabaseRow)
        assertTrue(plan.deleteSavedLyrics)
        assertTrue(plan.deleteSavedSubtitles)
        assertFalse(plan.isNoOp)
    }

    @Test
    fun deletingSingleVersionRemovesRowAndCompanionCache() {
        val vidPlan = DownloadDeletionPolicy.planDeletion(videoOnlyItem, DownloadMode.VIDEO)
        assertTrue(vidPlan.deleteVideoFile)
        assertFalse(vidPlan.deleteAudioFile)
        assertTrue(vidPlan.removeDatabaseRow)
        assertTrue(vidPlan.deleteSavedLyrics)
        assertTrue(vidPlan.deleteSavedSubtitles)

        val audPlan = DownloadDeletionPolicy.planDeletion(audioOnlyItem, DownloadMode.AUDIO)
        assertFalse(audPlan.deleteVideoFile)
        assertTrue(audPlan.deleteAudioFile)
        assertTrue(audPlan.removeDatabaseRow)
        assertTrue(audPlan.deleteSavedLyrics)
        assertTrue(audPlan.deleteSavedSubtitles)
    }

    @Test
    fun deletingMissingSideIsNoOpWithoutTouchingPresentFile() {
        val missingVideoPlan = DownloadDeletionPolicy.planDeletion(audioOnlyItem, DownloadMode.VIDEO)
        assertTrue(missingVideoPlan.isNoOp)
        assertFalse(missingVideoPlan.deleteAudioFile)
        assertFalse(missingVideoPlan.removeDatabaseRow)
        assertFalse(missingVideoPlan.deleteSavedLyrics)
        assertFalse(missingVideoPlan.deleteSavedSubtitles)
    }
}
