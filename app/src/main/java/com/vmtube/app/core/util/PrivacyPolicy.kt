package com.vmtube.app.core.util

import com.vmtube.app.core.model.HistorySyncMode

object PrivacyPolicy {

    fun effectiveGoogleCookie(cookieHeader: String?, privateBrowsing: Boolean): String? =
        if (privateBrowsing) null else cookieHeader

    fun shouldRecordLocalHistory(
        privateBrowsing: Boolean,
        isSignedIn: Boolean,
        historySyncMode: HistorySyncMode
    ): Boolean {
        if (privateBrowsing) return false
        return !isSignedIn ||
            historySyncMode == HistorySyncMode.LOCAL_ONLY ||
            historySyncMode == HistorySyncMode.BOTH
    }

    fun shouldSyncGoogleHistory(
        privateBrowsing: Boolean,
        isSignedIn: Boolean,
        historySyncMode: HistorySyncMode
    ): Boolean {
        if (privateBrowsing) return false
        return isSignedIn && (
            historySyncMode == HistorySyncMode.GOOGLE_ONLY ||
                historySyncMode == HistorySyncMode.BOTH
            )
    }

    fun shouldSaveSearchHistory(privateBrowsing: Boolean): Boolean = !privateBrowsing

    fun shouldPersistPlaybackSession(privateBrowsing: Boolean): Boolean = !privateBrowsing

    fun shouldRecordWatchProgress(privateBrowsing: Boolean): Boolean = !privateBrowsing
}
