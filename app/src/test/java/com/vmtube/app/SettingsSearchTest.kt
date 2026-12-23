package com.vmtube.app

import com.vmtube.app.core.i18n.EnStrings
import com.vmtube.app.core.i18n.FrStrings
import com.vmtube.app.ui.screens.SettingsCategory
import com.vmtube.app.ui.screens.buildSettingsSearchEntries
import com.vmtube.app.ui.screens.filterSettingsSearchEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {

    @Test
    fun allCategoriesAreRepresentedInBothLanguages() {
        val expected = SettingsCategory.entries.toSet()
        val frCategories = buildSettingsSearchEntries(FrStrings).map { it.category }.toSet()
        val enCategories = buildSettingsSearchEntries(EnStrings).map { it.category }.toSet()

        assertEquals(expected, frCategories)
        assertEquals(expected, enCategories)
    }

    @Test
    fun searchIsDiacriticAndCaseInsensitiveAcrossAllCategories() {
        val frEntries = buildSettingsSearchEntries(FrStrings)
        val enEntries = buildSettingsSearchEntries(EnStrings)

        assertTrue(filterSettingsSearchEntries("theme", frEntries).any { it.category == SettingsCategory.APPEARANCE })
        assertTrue(filterSettingsSearchEntries("protege", frEntries).any { it.category == SettingsCategory.DOWNLOADS })
        assertTrue(filterSettingsSearchEntries("telechargement", frEntries).any { it.category == SettingsCategory.DOWNLOADS })
        assertTrue(filterSettingsSearchEntries("discord prive", frEntries).any { it.category == SettingsCategory.ACCOUNTS })
        assertTrue(filterSettingsSearchEntries("3565918", frEntries).any { it.category == SettingsCategory.CAST_TV })
        assertTrue(filterSettingsSearchEntries("musixmatch", frEntries).any { it.category == SettingsCategory.PLAYER })
        assertTrue(filterSettingsSearchEntries("sponsor", frEntries).any { it.category == SettingsCategory.PLAYER })
        assertTrue(filterSettingsSearchEntries("autoplay", frEntries).any { it.category == SettingsCategory.PLAYER })
        assertTrue(filterSettingsSearchEntries("fondu", frEntries).any { it.category == SettingsCategory.PLAYER })
        assertTrue(filterSettingsSearchEntries("yt-dlp", frEntries).any { it.category == SettingsCategory.SYSTEM })
        assertTrue(filterSettingsSearchEntries("logs", frEntries).any { it.category == SettingsCategory.SYSTEM })

        assertTrue(filterSettingsSearchEntries("protected", enEntries).any { it.category == SettingsCategory.DOWNLOADS })
        assertTrue(filterSettingsSearchEntries("crossfade", enEntries).any { it.category == SettingsCategory.PLAYER })
        assertTrue(filterSettingsSearchEntries("discord private", enEntries).any { it.category == SettingsCategory.ACCOUNTS })
    }

    @Test
    fun blankAndUnmatchedQueriesReturnEmpty() {
        val frEntries = buildSettingsSearchEntries(FrStrings)
        assertTrue(filterSettingsSearchEntries("", frEntries).isEmpty())
        assertTrue(filterSettingsSearchEntries("   ", frEntries).isEmpty())
        assertTrue(filterSettingsSearchEntries("zzznonexistentkey", frEntries).isEmpty())
    }
}
