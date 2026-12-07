package com.vmtube.app

import com.vmtube.app.core.util.YouTubeCookieSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeCookieSanitizerTest {

    @Test
    fun detectsAndStripsPollutedGoogleAccountCookies() {
        val raw = "SAPISID=yt_sap; __Host-GAPS=abc; LSID=def; LOGIN_INFO=yt_login; OTZ=123; __Secure-3PAPISID=yt_3p"
        assertTrue(YouTubeCookieSanitizer.hasPollutedGoogleCookies(raw))

        val cleaned = YouTubeCookieSanitizer.sanitize(raw)
        assertFalse(YouTubeCookieSanitizer.hasPollutedGoogleCookies(cleaned))
        assertTrue(YouTubeCookieSanitizer.hasValidYouTubeAuth(cleaned))
        assertEquals("SAPISID=yt_sap; LOGIN_INFO=yt_login; __Secure-3PAPISID=yt_3p", cleaned)
    }

    @Test
    fun mergesYouTubeDomainsWithLastDomainWinning() {
        val merged = YouTubeCookieSanitizer.mergeYouTubeCookies(
            listOf(
                "SAPISID=old; VISITOR_INFO1_LIVE=v1; ACCOUNT_CHOOSER=bad",
                "SAPISID=fresh; SID=sid123"
            )
        )
        assertEquals("SAPISID=fresh; VISITOR_INFO1_LIVE=v1; SID=sid123", merged)
        assertTrue(YouTubeCookieSanitizer.hasValidYouTubeAuth(merged))
    }

    @Test
    fun rejectsMissingAuthCookies() {
        assertFalse(YouTubeCookieSanitizer.hasValidYouTubeAuth("VISITOR_INFO1_LIVE=abc; PREF=f6=400"))
        assertFalse(YouTubeCookieSanitizer.hasValidYouTubeAuth("SAPISID=only_sapisid"))
    }
}
