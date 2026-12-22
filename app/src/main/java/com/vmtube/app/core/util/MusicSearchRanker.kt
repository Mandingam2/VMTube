package com.vmtube.app.core.util

import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.MusicSearchFilter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Pure deterministic ranking and fallback filtering for YouTube Music search results.
 */
object MusicSearchRanker {

    data class MusicSearchCandidate(
        val item: MediaItem,
        val serverIndex: Int,
        val isFromSongsShelf: Boolean = false,
        val isCardMain: Boolean = false,
        val isCardSubRow: Boolean = false,
        val isYouTubeFallback: Boolean = false
    )

    private data class AnalyzedCandidate(
        val candidate: MusicSearchCandidate,
        val matchedCount: Int,
        val matchedInTitle: Int,
        val matchedInAuthor: Int,
        val coverage: Double,
        val hardModifierPenalty: Double,
        val softModifierPenalty: Double,
        val lyricsPenalty: Double,
        val hasAnyLyricsTag: Boolean,
        val isCrossScriptTopSong: Boolean,
        val concisenessBonus: Double
    ) {
        val totalModifierPenalty: Double
            get() = hardModifierPenalty + softModifierPenalty + lyricsPenalty

        val hardAndSoftPenalty: Double
            get() = hardModifierPenalty + softModifierPenalty
    }

    private val QUERY_FILLER_TOKENS = setOf(
        "the", "a", "an", "of", "and", "et", "feat", "ft", "featuring",
        "with", "avec", "by", "de", "la", "le", "les", "du", "des",
        "official", "officiel", "music", "musique", "song", "titre",
        "chanson", "audio", "video", "clip"
    )

    private val HARD_DERIVATIVE_MODIFIERS = listOf(
        "slowed",
        "reverb",
        "speed up",
        "sped up",
        "nightcore",
        "8d",
        "karaoke",
        "instrumental",
        "instrumentals",
        "lullaby",
        "lullabies",
        "tribute",
        "cover",
        "parody",
        "parodie",
        "tutorial",
        "tuto",
        "reaction",
        "bass boosted",
        "acapella",
        "a cappella",
        "piano version",
        "guitar cover",
        "music box",
        "ringtone",
        "sub espanol",
        "traduction",
        "legendado",
        "mashup",
        "workout",
        "en vivo"
    )

    private val AUTHOR_GIMMICK_MODIFIERS = listOf(
        "karaoke",
        "instrumental",
        "instrumentals",
        "lullaby",
        "lullabies",
        "tribute",
        "8d tunes",
        "nightcore",
        "music box"
    )

    private val LYRIC_MODIFIERS = listOf("lyrics", "lyric", "paroles")

    private val SOFT_DERIVATIVE_MODIFIERS = listOf(
        "remix",
        "live",
        "acoustic",
        "acoustique",
        "unplugged",
        "extended",
        "radio edit",
        "swim special",
        "live edit",
        "bootleg",
        "vip"
    )

    private val PAREN_SPEED_REGEX = Regex("""[\(\[]\s*speed\s*[\)\]]""", RegexOption.IGNORE_CASE)
    private val MASHUP_X_REGEX = Regex("""\b\p{L}[\p{L}\p{N}]*\s+x\s+\p{L}[\p{L}\p{N}]*\b""")
    private val OFFICIAL_WORD_REGEX = Regex("""(?:^|\s)(?:official|officiel|officielle)(?:$|\s)""")
    private val LONG_MIX_QUERY_HINTS = listOf("hour", "heure", "mix", "full album", "album complet", "concert", "live")
    private val FUSED_DIGITS_SUFFIX_REGEX = Regex("""^(.+?)(\d+)$""")

    fun tokenizeQuery(query: String): List<String> {
        val norm = CounterpartMatcher.normalizeUnicode(query)
        if (norm.isBlank()) return emptyList()
        val rawTokens = norm.split(' ').filter { it.isNotBlank() }.distinct()
        val nonFiller = rawTokens.filter { it !in QUERY_FILLER_TOKENS }
        return if (nonFiller.isNotEmpty()) nonFiller else rawTokens
    }

    /**
     * Combines duplicate entries (e.g. a track appearing in both YTM SONGS and YTM ALL),
     * preserving the richer SONG kind, album metadata, duration, and square Google artwork.
     */
    fun mergeItemMetadata(primary: MediaItem, secondary: MediaItem): MediaItem {
        val mergedKind = when {
            primary.mediaKind == MediaKind.SONG || secondary.mediaKind == MediaKind.SONG -> MediaKind.SONG
            primary.mediaKind != MediaKind.UNKNOWN -> primary.mediaKind
            else -> secondary.mediaKind
        }
        val mergedAlbum = primary.album?.takeIf { it.isNotBlank() }
            ?: secondary.album?.takeIf { it.isNotBlank() }
        val mergedDurationSec = primary.durationSeconds?.takeIf { it > 0L }
            ?: secondary.durationSeconds?.takeIf { it > 0L }
        val mergedDurationText = primary.durationText.ifBlank { secondary.durationText }
        val mergedAuthor = primary.author.ifBlank { secondary.author }
        val mergedViews = primary.viewsText.ifBlank { secondary.viewsText }
        val primaryIsSquare = isSquareMusicThumb(primary.thumbnailUrl)
        val secondaryIsSquare = isSquareMusicThumb(secondary.thumbnailUrl)
        val mergedThumb = when {
            mergedKind == MediaKind.SONG && secondaryIsSquare && !primaryIsSquare -> secondary.thumbnailUrl
            primary.thumbnailUrl.isNotBlank() -> primary.thumbnailUrl
            else -> secondary.thumbnailUrl
        }
        return primary.copy(
            author = mergedAuthor,
            album = CounterpartMatcher.sanitizeAlbumName(mergedAlbum),
            durationSeconds = mergedDurationSec,
            durationText = mergedDurationText,
            viewsText = mergedViews,
            thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(mergedThumb, primary.id),
            mediaKind = mergedKind,
            counterpartVideoId = primary.counterpartVideoId ?: secondary.counterpartVideoId,
            counterpartAudioId = primary.counterpartAudioId ?: secondary.counterpartAudioId,
            counterpartVideoThumbnailUrl = primary.counterpartVideoThumbnailUrl ?: secondary.counterpartVideoThumbnailUrl,
            counterpartAudioThumbnailUrl = primary.counterpartAudioThumbnailUrl ?: secondary.counterpartAudioThumbnailUrl,
            watchedPercentHint = primary.watchedPercentHint ?: secondary.watchedPercentHint
        )
    }

    /**
     * Returns `true` when YTM results already contain a strong, clean official match
     * for the query, avoiding an extra YouTube WEB fallback roundtrip.
     */
    fun hasStrongOfficialMatch(candidates: List<MusicSearchCandidate>, query: String): Boolean {
        val qTokens = tokenizeQuery(query)
        if (qTokens.size < 2) return true
        val queryNorm = CounterpartMatcher.normalizeUnicode(query)
        return candidates.any { cand ->
            val item = cand.item
            if (item.isPlaylist || item.id.isBlank() || cand.isCardSubRow) return@any false
            val analyzed = analyzeCandidate(cand, qTokens, queryNorm)
            analyzed.isCrossScriptTopSong || (
                analyzed.coverage >= 1.0 &&
                    analyzed.totalModifierPenalty == 0.0 &&
                    (
                        analyzed.matchedInAuthor >= 1 ||
                            (
                                analyzed.matchedInTitle >= qTokens.size &&
                                    item.mediaKind == MediaKind.SONG &&
                                    cand.isFromSongsShelf
                                )
                        )
                )
        }
    }

    /**
     * Filters regular YouTube WEB search results down to clean official artist/label uploads
     * for catalog tracks that YouTube Music misses (e.g. `"animals maroon 5"`).
     */
    fun selectOfficialYouTubeFallbacks(
        ytItems: List<MediaItem>,
        query: String,
        maxCount: Int = 2
    ): List<MediaItem> {
        val qTokens = tokenizeQuery(query)
        if (qTokens.isEmpty()) return emptyList()
        val queryNorm = CounterpartMatcher.normalizeUnicode(query)
        val allowLong = LONG_MIX_QUERY_HINTS.any { containsPhrase(queryNorm, it) }

        val eligible = mutableListOf<Triple<MediaItem, Int, Double>>()
        ytItems.forEachIndexed { idx, item ->
            if (item.isPlaylist || item.id.isBlank() || item.author.isBlank()) return@forEachIndexed
            val dur = item.durationSeconds
            if (!allowLong && dur != null && dur > 900L) return@forEachIndexed

            val cand = MusicSearchCandidate(item = item, serverIndex = idx, isYouTubeFallback = true)
            val analyzed = analyzeCandidate(cand, qTokens, queryNorm)
            if (analyzed.coverage < 1.0) return@forEachIndexed
            if (analyzed.hardAndSoftPenalty < 0.0) return@forEachIndexed

            val rawTitleNorm = CounterpartMatcher.normalizeUnicode(item.title)
            val tier = when {
                analyzed.matchedInAuthor >= 1 && !analyzed.hasAnyLyricsTag -> 3
                analyzed.matchedInAuthor >= 1 && analyzed.hasAnyLyricsTag -> 2
                analyzed.matchedInAuthor == 0 &&
                    !analyzed.hasAnyLyricsTag &&
                    OFFICIAL_WORD_REGEX.containsMatchIn(rawTitleNorm) -> 1
                else -> 0
            }
            if (tier == 0) return@forEachIndexed

            val rankScore = tier * 1000.0 + analyzed.concisenessBonus * 10.0 - idx
            eligible.add(Triple(item, tier, rankScore))
        }

        return eligible
            .sortedByDescending { it.third }
            .take(maxCount)
            .map { it.first }
    }

    fun rank(
        candidates: List<MusicSearchCandidate>,
        query: String,
        filter: MusicSearchFilter
    ): List<MediaItem> {
        if (filter == MusicSearchFilter.PLAYLISTS || query.isBlank() || candidates.size <= 1) {
            return candidates.map { it.item }
        }
        val qTokens = tokenizeQuery(query)
        if (qTokens.isEmpty()) return candidates.map { it.item }
        val queryNorm = CounterpartMatcher.normalizeUnicode(query)

        data class Scored(val item: MediaItem, val score: Double, val order: Int)

        val scored = candidates.mapIndexed { order, cand ->
            val item = cand.item
            val analyzed = analyzeCandidate(cand, qTokens, queryNorm)

            val score = if (item.isPlaylist) {
                analyzed.coverage * 40.0 - 15.0 + analyzed.totalModifierPenalty
            } else {
                var s = analyzed.coverage * 80.0
                if (analyzed.coverage >= 1.0) s += 25.0
                if (qTokens.size >= 2 && analyzed.matchedInTitle >= 1 && analyzed.matchedInAuthor >= 1) {
                    s += 22.0
                }
                s += analyzed.concisenessBonus

                if (filter != MusicSearchFilter.VIDEOS) {
                    if (item.mediaKind == MediaKind.SONG) s += 18.0
                    if (isSquareMusicThumb(item.thumbnailUrl)) s += 6.0
                    if (!item.album.isNullOrBlank()) s += 4.0
                }
                if (cand.isYouTubeFallback && analyzed.matchedInAuthor >= 1 && analyzed.hardAndSoftPenalty == 0.0) {
                    s += 18.0
                }
                if (analyzed.isCrossScriptTopSong) {
                    s += 70.0
                }
                if (cand.isCardSubRow) {
                    s -= 18.0
                }
                s += analyzed.totalModifierPenalty

                s += when {
                    cand.isFromSongsShelf -> max(0.0, 12.0 - cand.serverIndex * 1.5)
                    cand.isCardMain -> 6.0
                    !cand.isCardSubRow && !cand.isYouTubeFallback -> max(0.0, 5.0 - cand.serverIndex * 0.5)
                    else -> 0.0
                }
                s
            }
            Scored(item = item, score = score, order = order)
        }

        return scored
            .sortedWith(compareByDescending<Scored> { it.score }.thenBy { it.order })
            .map { it.item }
    }

    private fun analyzeCandidate(
        cand: MusicSearchCandidate,
        qTokens: List<String>,
        queryNorm: String
    ): AnalyzedCandidate {
        val item = cand.item
        val rawTitleNorm = CounterpartMatcher.normalizeUnicode(item.title)
        val cleanTitleNorm = CounterpartMatcher.cleanTitle(item.title, item.author)
        val cleanAuthorNorm = CounterpartMatcher.cleanAuthor(item.author)
        val rawAuthorNorm = CounterpartMatcher.normalizeUnicode(item.author)

        val titleField = FieldTokens(rawTitleNorm, cleanTitleNorm)
        val authorField = FieldTokens(rawAuthorNorm, cleanAuthorNorm)

        var matchedTotal = 0
        var matchedTitle = 0
        var matchedAuthor = 0
        for (qt in qTokens) {
            val inTitle = titleField.matches(qt)
            val inAuthor = authorField.matches(qt)
            if (inTitle) matchedTitle++
            if (inAuthor) matchedAuthor++
            if (inTitle || inAuthor) matchedTotal++
        }
        val coverage = matchedTotal.toDouble() / qTokens.size.toDouble()

        val hasHardSpeedParen = PAREN_SPEED_REGEX.containsMatchIn(item.title) && !containsPhrase(queryNorm, "speed")
        val hardCount = HARD_DERIVATIVE_MODIFIERS.count { mod ->
            (containsPhrase(rawTitleNorm, mod) || (mod in AUTHOR_GIMMICK_MODIFIERS && containsPhrase(rawAuthorNorm, mod))) &&
                !containsPhrase(queryNorm, mod)
        } + if (hasHardSpeedParen) 1 else 0

        val hasMashupX = MASHUP_X_REGEX.containsMatchIn(rawTitleNorm) && !containsPhrase(queryNorm, "x")
        val hardPenalty = max(-65.0, hardCount * -45.0) + if (hasMashupX) -35.0 else 0.0

        val hasLyricsTag = LYRIC_MODIFIERS.any { mod ->
            containsPhrase(rawTitleNorm, mod) && !containsPhrase(queryNorm, mod)
        }
        val lyricsPenalty = when {
            !hasLyricsTag -> 0.0
            matchedAuthor >= 1 -> -12.0
            else -> -45.0
        }

        val softCount = SOFT_DERIVATIVE_MODIFIERS.count { mod ->
            containsPhrase(rawTitleNorm, mod) && !containsPhrase(queryNorm, mod)
        }
        val softPenalty = max(-40.0, softCount * -22.0)

        val isCrossScriptTopSong = cand.isFromSongsShelf &&
            cand.serverIndex == 0 &&
            !item.isPlaylist &&
            item.mediaKind == MediaKind.SONG &&
            matchedAuthor >= 1 &&
            hardPenalty == 0.0 &&
            softPenalty == 0.0 &&
            !hasLyricsTag &&
            isAsciiLatin(queryNorm) &&
            hasNonLatinScript(item.title)

        val cleanTitleTokens = cleanTitleNorm.split(' ').filter { it.isNotBlank() && it !in QUERY_FILLER_TOKENS }
        val concisenessBonus = if (matchedTitle >= 1 && cleanTitleTokens.isNotEmpty()) {
            val extraNonQueryTokens = cleanTitleTokens.count { tt ->
                qTokens.none { qt -> singleTokenMatches(tt, qt) }
            }
            when (extraNonQueryTokens) {
                0 -> 12.0
                1 -> 8.0
                else -> 0.0
            }
        } else {
            0.0
        }

        return AnalyzedCandidate(
            candidate = cand,
            matchedCount = matchedTotal,
            matchedInTitle = matchedTitle,
            matchedInAuthor = matchedAuthor,
            coverage = coverage,
            hardModifierPenalty = hardPenalty,
            softModifierPenalty = softPenalty,
            lyricsPenalty = lyricsPenalty,
            hasAnyLyricsTag = hasLyricsTag,
            isCrossScriptTopSong = isCrossScriptTopSong,
            concisenessBonus = concisenessBonus
        )
    }

    private class FieldTokens(rawNorm: String, cleanNorm: String) {
        private val tokens: List<String> = (rawNorm.split(' ') + cleanNorm.split(' '))
            .filter { it.isNotBlank() }
            .distinct()
        private val compact: String = tokens.joinToString("")

        fun matches(qt: String): Boolean {
            if (qt.isBlank() || tokens.isEmpty()) return false
            if (tokens.any { singleTokenMatches(it, qt) }) return true
            if (qt.length >= 3 && qt in compact) return true
            return false
        }
    }

    private fun singleTokenMatches(fieldToken: String, queryToken: String): Boolean {
        if (fieldToken == queryToken) return true
        if (queryToken.length >= 4 && fieldToken.startsWith(queryToken)) return true
        if (fieldToken.length >= 4 && queryToken.startsWith(fieldToken) && min(fieldToken.length, queryToken.length) >= 4) {
            return true
        }
        if (queryToken.all(Char::isDigit)) {
            val m = FUSED_DIGITS_SUFFIX_REGEX.matchEntire(fieldToken)
            if (m != null && m.groupValues[2] == queryToken) return true
        }
        return false
    }

    private fun containsPhrase(haystackNorm: String, phrase: String): Boolean {
        if (haystackNorm.isBlank() || phrase.isBlank()) return false
        return Regex("""(?:^|\s)${Regex.escape(phrase)}(?:$|\s)""").containsMatchIn(haystackNorm)
    }

    private fun isSquareMusicThumb(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return "googleusercontent.com" in lower || "ggpht.com" in lower
    }

    private fun isAsciiLatin(text: String): Boolean {
        if (text.isBlank()) return false
        return text.all { ch -> ch.code < 128 }
    }

    private fun hasNonLatinScript(text: String): Boolean {
        return text.any { ch ->
            Character.isLetter(ch) && Character.UnicodeScript.of(ch.code) != Character.UnicodeScript.LATIN
        }
    }
}
