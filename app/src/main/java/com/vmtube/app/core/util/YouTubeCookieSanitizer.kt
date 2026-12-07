package com.vmtube.app.core.util

/**
 * Pure utilities to sanitize and validate YouTube-only authentication cookies.
 * Mixing `.google.com` / `accounts.google.com` cookies (`__Host-GAPS`, `LSID`,
 * google.com-scoped `SAPISID`/`SID`) into YouTube Innertube requests causes
 * YouTube to reject the session with HTTP 401 or serve guest recommendations.
 */
object YouTubeCookieSanitizer {

    private val NON_YOUTUBE_COOKIE_NAMES = setOf(
        "__Host-GAPS",
        "LSID",
        "__Host-1PLSID",
        "__Host-3PLSID",
        "ACCOUNT_CHOOSER",
        "OTZ",
        "__Secure-ENID",
        "__Secure-YENID",
        "NID",
        "AEC",
        "DV",
        "__Host-3PLSID"
    )

    private val NON_YOUTUBE_LOWER = NON_YOUTUBE_COOKIE_NAMES.map { it.lowercase() }.toSet()

    fun parseCookieMap(cookieHeader: String?): LinkedHashMap<String, String> {
        val map = linkedMapOf<String, String>()
        if (cookieHeader.isNullOrBlank()) return map
        for (part in cookieHeader.split(";")) {
            val idx = part.indexOf('=')
            if (idx > 0) {
                val k = part.substring(0, idx).trim()
                val v = part.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) {
                    map[k] = v
                }
            }
        }
        return map
    }

    /**
     * Returns true when a stored cookie header still contains `accounts.google.com`
     * / `.google.com`-only cookies from earlier builds that polluted YouTube auth.
     */
    fun hasPollutedGoogleCookies(cookieHeader: String?): Boolean {
        if (cookieHeader.isNullOrBlank()) return false
        val map = parseCookieMap(cookieHeader)
        return map.keys.any { it.lowercase() in NON_YOUTUBE_LOWER }
    }

    /**
     * Strips `accounts.google.com`-only cookies and deduplicates keys (last wins).
     */
    fun sanitize(cookieHeader: String?): String {
        if (cookieHeader.isNullOrBlank()) return ""
        val map = parseCookieMap(cookieHeader)
        val filtered = map.entries.filterNot { it.key.lowercase() in NON_YOUTUBE_LOWER }
        return filtered.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /**
     * Merges multiple raw cookie strings (ordered from lower to higher priority)
     * and strips non-YouTube cookies.
     */
    fun mergeYouTubeCookies(rawStrings: List<String>): String {
        val merged = linkedMapOf<String, String>()
        for (raw in rawStrings) {
            if (raw.isBlank()) continue
            for ((k, v) in parseCookieMap(raw)) {
                if (k.lowercase() !in NON_YOUTUBE_LOWER) {
                    merged[k] = v
                }
            }
        }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /**
     * Verifies that the cookie header has the required YouTube authentication tokens
     * needed for SAPISIDHASH / Innertube authenticated requests.
     */
    fun hasValidYouTubeAuth(cookieHeader: String?): Boolean {
        if (cookieHeader.isNullOrBlank()) return false
        val map = parseCookieMap(cookieHeader)
        val hasApiSid = map.containsKey("SAPISID") ||
            map.containsKey("__Secure-3PAPISID") ||
            map.containsKey("__Secure-1PAPISID")
        val hasSessionId = map.containsKey("LOGIN_INFO") ||
            map.containsKey("SID") ||
            map.containsKey("__Secure-3PSID") ||
            map.containsKey("__Secure-1PSID")
        return hasApiSid && hasSessionId
    }
}
