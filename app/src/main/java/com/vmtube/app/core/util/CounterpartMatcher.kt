package com.vmtube.app.core.util

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * Pure matching and thumbnail normalization utilities for resolving official
 * Song (Audio) <-> Official Music Video (Clip) counterparts without requiring
 * YouTube Music Premium.
 */
object CounterpartMatcher {

    private val GOOGLE_USERCONTENT_SIZE_REGEX = Regex("""=(?:w\d+-h\d+|s\d+)[^?#]*""")
    private val YT_LOW_RES_THUMB_REGEX = Regex(
        """^(https?://i\d*\.ytimg\.com/vi(?:_webp)?/[A-Za-z0-9_-]{11}/)(?:default|mqdefault|hq1|hq2|hq3|hqdefault)\.(?:jpg|webp)(?:\?.*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val PAREN_AVEC_FEAT_REGEX = Regex(
        """[\(\[]\s*(?:feat\.?|ft\.?|featuring|avec|with)\s+[^)\]]+[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val VIEW_COUNT_SEGMENT_REGEX = Regex(
        """\b(?:\d[\d\s,.]*[kmb]?\s*(?:views?|plays?|vues?|lectures?|écoutes?|ecoutes?|streams?)|(?:19|20)\d{2})\b""",
        RegexOption.IGNORE_CASE
    )
    private val AUTHOR_NOISE_LABELS = setOf(
        "song", "titre", "chanson", "single", "ep", "album", "video", "vidéo", "clip", "podcast", "episode", "épisode"
    )
    private val BRACKET_BOILERPLATE_REGEX = Regex(
        """[\(\[\{「【](?:official\s*(?:music\s*)?(?:video|audio|mv|pv|visualizer|lyric\s*video)?|clip\s*officiel|music\s*video|lyric\s*video|lyrics?|paroles?|audio\s*only|mv|pv|hd|4k|uhd|hq|full\s*hd|visuali[sz]er)[\)\]\}」】]""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_BOILERPLATE_REGEX = Regex(
        """(?:\s*(?:[-|•]\s*(?:official\s*(?:music\s*)?(?:video|audio|mv|pv|visualizer|lyric\s*video)?|clip\s*officiel|lyrics?|paroles?|4k|uhd|hd)|official\s+(?:music\s+)?(?:video|audio|mv|pv|visuali[sz]er|lyric\s+video)|clip\s+officiel|lyric\s+video))+\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val CAMEL_SPLIT_REGEX = Regex("""([a-z])([A-Z])""")
    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val PUNCT_REGEX = Regex("""[^\p{L}\p{N}\s]+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private val DISQUALIFYING_VARIANT_MODIFIERS = listOf(
        "cover",
        "karaoke",
        "instrumental",
        "nightcore",
        "slowed",
        "reverb",
        "sped up",
        "speed up",
        "8d",
        "reaction",
        "parody",
        "parodie",
        "tutorial",
        "tuto",
        "piano version",
        "guitar cover",
        "bass boosted",
        "acapella",
        "a cappella"
    )

    private val SECONDARY_VARIANT_MODIFIERS = listOf(
        "remix",
        "live",
        "acoustic",
        "acoustique",
        "unplugged",
        "radio edit",
        "extended",
        "mashup"
    )

    private val STOP_WORDS = setOf(
        "the", "and", "feat", "ft", "with", "prod", "by", "vs",
        "official", "video", "audio", "music", "clip", "officiel", "lyrics", "paroles"
    )
    private val ALBUM_METRIC_NOISE_REGEX = Regex(
        """\b\d[\d\s.,]*(?:[kmb]|m[il]+ions?|milliards?)?\s*(?:de\s+|d['’])?(?:lectures?|plays?|views?|vues?|écoutes?|ecoutes?|streams?|likes?|j['’]aime|subscribers?|abonnés?|abonnes?|songs?|titres?|chansons?|tracks?|videos?|vidéos?|episodes?|épisodes?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val ALBUM_RELATIVE_TIME_REGEX = Regex(
        """^(?:il y a\s+\d+|(?:\d+\s+)?(?:seconds?|minutes?|hours?|days?|weeks?|months?|years?|secondes?|heures?|jours?|semaines?|mois|ans?)\s+ago)\b""",
        RegexOption.IGNORE_CASE
    )
    private val ALBUM_NOISE_LABELS = AUTHOR_NOISE_LABELS + setOf("playlist", "artist", "artiste")

    /**
     * Filters out YouTube Music play counts (e.g. `"24 M lectures"`), durations,
     * relative dates, and item-type labels mistakenly parsed as an album name.
     */
    fun sanitizeAlbumName(raw: String?): String? {
        val cleaned = raw
            ?.replace('\u00A0', ' ')
            ?.replace('\u202F', ' ')
            ?.let { WHITESPACE_REGEX.replace(it, " ").trim() }
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val lower = cleaned.lowercase(Locale.ROOT)
        if (lower in ALBUM_NOISE_LABELS) return null
        if (UrlParser.parseDurationText(cleaned) != null) return null
        if (ALBUM_METRIC_NOISE_REGEX.containsMatchIn(cleaned)) return null
        if (ALBUM_RELATIVE_TIME_REGEX.containsMatchIn(cleaned)) return null
        return cleaned
    }

    fun needsAudioCounterpartResolution(item: MediaItem): Boolean {
        if (item.isPlaylist || item.id.isBlank()) return false
        if (!item.counterpartAudioId.isNullOrBlank()) return false
        val lowerThumb = item.thumbnailUrl.lowercase(Locale.ROOT)
        val hasSquareMusicArt = "googleusercontent.com" in lowerThumb || "ggpht.com" in lowerThumb
        if (item.mediaKind == MediaKind.SONG && hasSquareMusicArt) return false
        return item.mediaKind == MediaKind.VIDEO ||
            "i.ytimg.com" in lowerThumb ||
            "img.youtube.com" in lowerThumb ||
            (item.contentMode == ContentMode.YOUTUBE_MUSIC && !hasSquareMusicArt)
    }

    fun needsVideoCounterpartResolution(item: MediaItem): Boolean {
        if (item.isPlaylist || item.id.isBlank()) return false
        if (!item.counterpartVideoId.isNullOrBlank()) return false
        if (item.mediaKind == MediaKind.VIDEO) return false
        if (item.mediaKind == MediaKind.SONG) return true
        val lowerThumb = item.thumbnailUrl.lowercase(Locale.ROOT)
        val hasSquareMusicArt = "googleusercontent.com" in lowerThumb || "ggpht.com" in lowerThumb
        if (hasSquareMusicArt) return true
        if (item.contentMode == ContentMode.YOUTUBE_MUSIC) return true
        return item.author.trim().endsWith("- Topic", ignoreCase = true)
    }

    /**
     * Upgrades YouTube Music square album artwork URLs (`=w120-h120-l90-rj`, etc.)
     * to crisp `=w544-h544-l90-rj` while leaving regular YouTube thumbnails intact.
     */
    fun upscaleGoogleThumbnail(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return trimmed
        val lower = trimmed.lowercase(Locale.ROOT)
        val isGoogleArt = "googleusercontent.com" in lower || "ggpht.com" in lower
        if (!isGoogleArt) return trimmed
        val withoutQuery = trimmed.substringBefore('?').substringBefore('#')
        return if (GOOGLE_USERCONTENT_SIZE_REGEX.containsMatchIn(withoutQuery)) {
            GOOGLE_USERCONTENT_SIZE_REGEX.replace(withoutQuery, "=w544-h544-l90-rj")
        } else {
            trimmed
        }
    }

    /**
     * Normalizes both Google album art (`=w60-h60`, `=w120-h120`, `=s176`, with or without query params)
     * AND low-resolution/downscaled YouTube thumbnails (`default.jpg`, `mqdefault.jpg`, `hqdefault.jpg?sqp=...`)
     * to crisp high-resolution URLs while preserving `hq720.jpg`, `sddefault.jpg`, and `maxresdefault.jpg`.
     */
    fun normalizeHighResThumbnail(url: String, fallbackVideoId: String = ""): String {
        val trimmed = url.trim()
        if (trimmed.isBlank()) {
            return if (fallbackVideoId.isNotBlank()) "https://i.ytimg.com/vi/$fallbackVideoId/hqdefault.jpg" else ""
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        if ("googleusercontent.com" in lower || "ggpht.com" in lower) {
            return upscaleGoogleThumbnail(trimmed)
        }
        val ytMatch = YT_LOW_RES_THUMB_REGEX.find(trimmed)
        if (ytMatch != null) {
            val prefix = ytMatch.groupValues[1].replace("/vi_webp/", "/vi/")
            return "${prefix}hqdefault.jpg"
        }
        return trimmed
    }

    /**
     * Normalizes a title by removing official-video/audio boilerplate tags, accents,
     * punctuation, and extra spaces while preserving CJK/non-Latin characters.
     */
    fun cleanTitle(rawTitle: String, authorHint: String = ""): String {
        var text = rawTitle
            .replace('「', ' ')
            .replace('」', ' ')
            .replace('【', ' ')
            .replace('】', ' ')
        // Preserve modifiers inside parens unless they are upload boilerplate
        text = BRACKET_BOILERPLATE_REGEX.replace(text, " ")
        text = PAREN_AVEC_FEAT_REGEX.replace(text, " ")
        text = TRAILING_BOILERPLATE_REGEX.replace(text, " ")
        // Remove standalone trailing "ft. ..." / "feat. ..." / "avec ..."
        text = text.replace(Regex("""\b(?:feat|ft|avec)\.?\s+[^(\[-]+""", RegexOption.IGNORE_CASE), " ")
        var normalized = normalizeUnicode(text)
        if (authorHint.isNotBlank()) {
            normalized = stripArtistFromTitle(normalized, authorHint)
        }
        return normalized
    }

    fun cleanAuthor(rawAuthor: String): String {
        var text = rawAuthor.trim()
        if ("•" in text || "·" in text) {
            val kept = text.split('•', '·')
                .map { it.trim() }
                .filter { seg ->
                    if (seg.isEmpty()) return@filter false
                    val lower = seg.lowercase(Locale.ROOT)
                    if (lower in AUTHOR_NOISE_LABELS) return@filter false
                    if (VIEW_COUNT_SEGMENT_REGEX.containsMatchIn(lower)) return@filter false
                    true
                }
            if (kept.isNotEmpty()) {
                text = kept.first()
            }
        }
        text = text.replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("""VEVO$""", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("""\s+Official$""", RegexOption.IGNORE_CASE), "")
        text = CAMEL_SPLIT_REGEX.replace(text, "$1 $2")
        return normalizeUnicode(text)
    }

    fun stripArtistFromTitle(normalizedTitle: String, rawAuthor: String): String {
        val normTitle = normalizeUnicode(normalizedTitle)
        val normAuthor = cleanAuthor(rawAuthor)
        if (normTitle.isBlank() || normAuthor.isBlank()) return normTitle

        var stripped = normTitle
        // If title begins with "<author> " remove the prefix if meaningful title remains
        if (stripped.startsWith("$normAuthor ") && stripped.length > normAuthor.length + 1) {
            stripped = stripped.removePrefix("$normAuthor ").trim()
        } else {
            // Also check collapsed spaces ("ImagineDragons" vs "Imagine Dragons")
            val authorCompact = normAuthor.replace(" ", "")
            val parts = stripped.split(' ')
            val rebuilt = StringBuilder()
            var prefixEnd = -1
            for (i in parts.indices) {
                rebuilt.append(parts[i])
                if (rebuilt.toString() == authorCompact && i < parts.lastIndex) {
                    prefixEnd = i
                    break
                }
            }
            if (prefixEnd >= 0) {
                stripped = parts.drop(prefixEnd + 1).joinToString(" ")
            }
        }
        return stripped.ifBlank { normTitle }
    }

    fun buildSongSearchQuery(title: String, author: String): String {
        val cleanT = cleanTitle(title, author)
        val cleanA = cleanAuthor(author)
        return when {
            cleanT.isNotBlank() && cleanA.isNotBlank() && cleanA !in cleanT -> "$cleanT $cleanA"
            cleanT.isNotBlank() -> cleanT
            else -> cleanAuthor(author).ifBlank { title.trim() }
        }
    }

    fun buildVideoSearchQuery(title: String, author: String): String {
        val base = buildSongSearchQuery(title, author)
        return if (base.isBlank()) title.trim() else "$base official music video"
    }

    /**
     * Picks the best Official Music Video clip for an audio/song track.
     */
    fun pickBestVideoCounterpart(source: MediaItem, candidates: List<MediaItem>): MediaItem? {
        return candidates
            .asSequence()
            .filter { it.id.isNotBlank() && it.id != source.id && !it.isPlaylist }
            .filter { it.mediaKind != MediaKind.SONG }
            .mapNotNull { candidate ->
                scoreVideoCandidate(source, candidate)?.let { score -> candidate to score }
            }
            .maxByOrNull { it.second }
            ?.first
    }

    /**
     * Picks the best Official YouTube Music Song track (with square artwork) for a video.
     */
    fun pickBestSongCounterpart(source: MediaItem, candidates: List<MediaItem>): MediaItem? {
        return candidates
            .asSequence()
            .filter { it.id.isNotBlank() && it.id != source.id && !it.isPlaylist }
            .filter { it.mediaKind != MediaKind.VIDEO }
            .mapNotNull { candidate ->
                scoreSongCandidate(source, candidate)?.let { score -> candidate to score }
            }
            .maxByOrNull { it.second }
            ?.first
    }

    fun isPlausibleSongCandidate(source: MediaItem, candidate: MediaItem): Boolean {
        return scoreSongCandidate(source, candidate) != null
    }

    fun isPlausibleVideoCandidate(source: MediaItem, candidate: MediaItem): Boolean {
        return scoreVideoCandidate(source, candidate) != null
    }

    private fun scoreVideoCandidate(source: MediaItem, candidate: MediaItem): Double? {
        if (!passesDurationGate(source.durationSeconds, candidate.durationSeconds, maxDiffSec = 75L)) {
            return null
        }
        val titleSim = computeTitleSimilarity(
            sourceTitle = source.title,
            sourceAuthor = source.author,
            candTitle = candidate.title,
            candAuthor = candidate.author
        )
        val authorMatch = computeAuthorAlignment(
            sourceTitle = source.title,
            sourceAuthor = source.author,
            candTitle = candidate.title,
            candAuthor = candidate.author
        )
        val modifierPenalty = computeModifierPenalty(source.title, candidate.title)
        if (modifierPenalty < -0.5) return null

        // Require strong title match and at least modest artist presence in author or title
        if (titleSim < 0.55) return null
        if (authorMatch < 0.30 && titleSim < 0.85) return null

        val rawLower = candidate.title.lowercase(Locale.ROOT)
        val officialMvBonus = when {
            "official music video" in rawLower || "clip officiel" in rawLower -> 0.25
            "official video" in rawLower || "(mv)" in rawLower || "[mv]" in rawLower -> 0.18
            "lyric" in rawLower || "paroles" in rawLower || "visualizer" in rawLower -> -0.10
            "official audio" in rawLower || "audio only" in rawLower -> -0.25
            else -> 0.0
        }
        val durBonus = durationScore(source.durationSeconds, candidate.durationSeconds)
        val kindBonus = if (candidate.mediaKind == MediaKind.VIDEO) 0.08 else 0.0

        val total = titleSim * 0.60 + authorMatch * 0.25 + durBonus + officialMvBonus + kindBonus + modifierPenalty
        return if (total >= 0.52) total else null
    }

    private fun scoreSongCandidate(source: MediaItem, candidate: MediaItem): Double? {
        // Long non-music YouTube uploads (> 18 min) or tiny clips (< 25s) rarely have 1:1 YTM song tracks
        val srcDur = source.durationSeconds
        if (srcDur != null && srcDur > 1080L) return null

        if (!passesDurationGate(source.durationSeconds, candidate.durationSeconds, maxDiffSec = 60L)) {
            return null
        }

        val titleSim = computeTitleSimilarity(
            sourceTitle = source.title,
            sourceAuthor = source.author,
            candTitle = candidate.title,
            candAuthor = candidate.author
        )
        val authorMatch = computeAuthorAlignment(
            sourceTitle = source.title,
            sourceAuthor = source.author,
            candTitle = candidate.title,
            candAuthor = candidate.author
        )
        val modifierPenalty = computeModifierPenalty(source.title, candidate.title)
        if (modifierPenalty < -0.5) return null

        // Strict gating to avoid false positives on non-music videos (gaming, podcasts, vlogs)
        if (titleSim < 0.58 || authorMatch < 0.35) return null

        val durBonus = durationScore(source.durationSeconds, candidate.durationSeconds)
        val songKindBonus = if (candidate.mediaKind == MediaKind.SONG) 0.15 else 0.0
        val squareArtBonus = if (
            "googleusercontent.com" in candidate.thumbnailUrl.lowercase(Locale.ROOT) ||
            "ggpht.com" in candidate.thumbnailUrl.lowercase(Locale.ROOT)
        ) 0.08 else 0.0

        val total = titleSim * 0.55 + authorMatch * 0.30 + durBonus + songKindBonus + squareArtBonus + modifierPenalty
        return if (total >= 0.60) total else null
    }

    private fun passesDurationGate(
        srcDuration: Long?,
        candDuration: Long?,
        maxDiffSec: Long
    ): Boolean {
        if (srcDuration == null || candDuration == null || srcDuration <= 0L || candDuration <= 0L) {
            return true
        }
        val diff = abs(srcDuration - candDuration)
        if (diff > maxDiffSec) return false
        val shortest = min(srcDuration, candDuration).toDouble()
        return diff <= (shortest * 0.45).coerceAtLeast(35.0)
    }

    private fun durationScore(srcDuration: Long?, candDuration: Long?): Double {
        if (srcDuration == null || candDuration == null || srcDuration <= 0L || candDuration <= 0L) {
            return 0.0
        }
        val diff = abs(srcDuration - candDuration)
        return when {
            diff <= 3L -> 0.22
            diff <= 10L -> 0.16
            diff <= 25L -> 0.08
            diff <= 45L -> 0.02
            else -> -0.05
        }
    }

    private fun computeTitleSimilarity(
        sourceTitle: String,
        sourceAuthor: String,
        candTitle: String,
        candAuthor: String
    ): Double {
        val a1 = cleanTitle(sourceTitle, sourceAuthor)
        val a2 = cleanTitle(sourceTitle, candAuthor)
        val b1 = cleanTitle(candTitle, candAuthor)
        val b2 = cleanTitle(candTitle, sourceAuthor)

        val candidatesA = listOf(a1, a2).filter { it.isNotBlank() }.distinct()
        val candidatesB = listOf(b1, b2).filter { it.isNotBlank() }.distinct()
        var best = 0.0
        for (a in candidatesA) {
            for (b in candidatesB) {
                val sim = stringSimilarity(a, b)
                if (sim > best) best = sim
            }
        }
        return best
    }

    private fun computeAuthorAlignment(
        sourceTitle: String,
        sourceAuthor: String,
        candTitle: String,
        candAuthor: String
    ): Double {
        val srcA = cleanAuthor(sourceAuthor)
        val candA = cleanAuthor(candAuthor)
        val srcT = cleanTitle(sourceTitle)
        val candT = cleanTitle(candTitle)

        var best = 0.0
        if (srcA.isNotBlank() && candA.isNotBlank()) {
            best = maxOf(best, stringSimilarity(srcA, candA))
            val srcCompact = srcA.replace(" ", "")
            val candCompact = candA.replace(" ", "")
            if (srcCompact == candCompact || candCompact in srcCompact || srcCompact in candCompact) {
                best = maxOf(best, 0.90)
            }
        }
        // Label channels (e.g. Fueled By Ramen, Warner Music): artist appears inside the MV title
        if (candA.isNotBlank() && candA.length >= 3 && srcT.contains(candA)) {
            best = maxOf(best, 0.85)
        }
        if (srcA.isNotBlank() && srcA.length >= 3 && candT.contains(srcA)) {
            best = maxOf(best, 0.85)
        }
        return best
    }

    private fun computeModifierPenalty(sourceTitle: String, candTitle: String): Double {
        val srcNorm = normalizeUnicode(sourceTitle)
        val candNorm = normalizeUnicode(candTitle)

        for (mod in DISQUALIFYING_VARIANT_MODIFIERS) {
            if (containsWordOrPhrase(candNorm, mod) && !containsWordOrPhrase(srcNorm, mod)) {
                return -1.0
            }
            if (containsWordOrPhrase(srcNorm, mod) && !containsWordOrPhrase(candNorm, mod)) {
                return -0.6
            }
        }
        var penalty = 0.0
        for (mod in SECONDARY_VARIANT_MODIFIERS) {
            val inCand = containsWordOrPhrase(candNorm, mod)
            val inSrc = containsWordOrPhrase(srcNorm, mod)
            if (inCand != inSrc) {
                penalty -= 0.25
            }
        }
        return penalty
    }

    private fun containsWordOrPhrase(haystack: String, phrase: String): Boolean {
        if (phrase.isBlank()) return false
        return Regex("""(?:^|\s)${Regex.escape(phrase)}(?:$|\s)""").containsMatchIn(haystack)
    }

    private fun stringSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isBlank() || b.isBlank()) return 0.0

        val aCompact = a.replace(" ", "")
        val bCompact = b.replace(" ", "")
        if (aCompact == bCompact) return 0.98

        // Substring check handles CJK single tokens or concise titles wrapped by artist text
        if (min(aCompact.length, bCompact.length) >= 2 && (aCompact in bCompact || bCompact in aCompact)) {
            val ratio = min(aCompact.length, bCompact.length).toDouble() / maxOf(aCompact.length, bCompact.length).toDouble()
            return 0.65 + 0.35 * ratio
        }

        val tokensA = tokenize(a)
        val tokensB = tokenize(b)
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0.0

        val intersection = tokensA.intersect(tokensB).size.toDouble()
        if (intersection == 0.0) return 0.0

        val jaccard = intersection / tokensA.union(tokensB).size.toDouble()
        val containment = intersection / min(tokensA.size, tokensB.size).toDouble()
        return jaccard * 0.45 + containment * 0.55
    }

    private fun tokenize(text: String): Set<String> {
        val words = text.split(' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it !in STOP_WORDS }
            .toMutableSet()
        // For CJK scripts without spaces, also add 2-char character bigrams
        for (w in words.toList()) {
            if (w.length >= 2 && w.any { Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN }) {
                for (i in 0 until w.length - 1) {
                    words += w.substring(i, i + 2)
                }
            }
        }
        return words
    }

    internal fun normalizeUnicode(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val noMarks = DIACRITICS_REGEX.replace(decomposed, "")
        val noPunct = PUNCT_REGEX.replace(noMarks.lowercase(Locale.ROOT), " ")
        return WHITESPACE_REGEX.replace(noPunct, " ").trim()
    }
}
