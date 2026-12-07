package com.vmtube.app

import com.vmtube.app.core.storage.StorageManager
import com.vmtube.app.data.engine.YtDlpEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageFileNameTest {

    @Test
    fun sanitizesInvalidCharactersAndWhitespace() {
        val dirty = "  Artist: \"Song/Name\" <Live?> *2026*   .. "
        val clean = StorageManager.sanitizeFileName(dirty)
        assertFalse(clean.contains(':'))
        assertFalse(clean.contains('/'))
        assertFalse(clean.contains('*'))
        assertFalse(clean.contains('?'))
        assertFalse(clean.contains('<'))
        assertFalse(clean.contains('>'))
        assertEquals("Artist Song Name Live 2026", clean)
    }

    @Test
    fun fallsBackOnEmptyFilename() {
        assertEquals("VMTube_Media", StorageManager.sanitizeFileName("   ///...   "))
    }

    private fun assertFalse(condition: Boolean) = org.junit.Assert.assertFalse(condition)

    @Test
    fun buildsFormatSelectorsCorrectly() {
        val vidSel = YtDlpEngine.buildVideoFormatSelector(1080, "mp4", "fr")
        assertTrue(vidSel.contains("height<=1080"))
        assertTrue(vidSel.contains("language=fr"))
        assertTrue(vidSel.contains("ext=m4a"))

        val audSel = YtDlpEngine.buildAudioFormatSelector("en")
        assertTrue(audSel.contains("bestaudio[language=en]"))
    }
}
