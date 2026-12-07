package com.vmtube.app.data.network

import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.LyricsCandidate
import com.vmtube.app.core.model.LyricsSyncType
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.SyncedLyrics
import com.vmtube.app.core.util.CounterpartMatcher
import com.vmtube.app.core.util.JapaneseRomajiConverter
import com.vmtube.app.core.util.LyricsParsers
import com.vmtube.app.data.db.VmTubeDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Multi-provider real-time lyrics aggregator supporting syllable-by-syllable karaoke
 * timestamps, Hepburn Romaji for Japanese tracks, official Musixmatch API support,
 * interactive provider switching, manual database search, and SQLite offline caching.
 */
class LyricsRepository(
    private val httpClient: OkHttpClient,
    private val innertubeClient: InnertubeClient,
    private val database: VmTubeDatabase,
    private val logger: AppLogger
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val memoryCache = ConcurrentHashMap<String, SyncedLyrics>()

    suspend fun getLyrics(
        item: MediaItem,
        language: String,
        cookieHeader: String?,
        forceRefresh: Boolean = false,
        musixmatchApiKey: String? = null
    ): SyncedLyrics? = withContext(Dispatchers.IO) {
        val lookupIds = listOfNotNull(item.id, item.counterpartAudioId).distinct()
        if (!forceRefresh) {
            for (id in lookupIds) {
                memoryCache[id]?.let { cached ->
                    return@withContext cached
                }
                database.getSavedLyrics(id)?.let { saved ->
                    val enriched = withContext(Dispatchers.Default) {
                        JapaneseRomajiConverter.enrichWithRomaji(saved)
                    }.copy(isOfflineSaved = true)
                    memoryCache[item.id] = enriched
                    return@withContext enriched
                }
            }
        }

        val candidates = fetchAllLyricsCandidates(
            item = item,
            language = language,
            cookieHeader = cookieHeader,
            customQuery = null,
            maxPerProvider = 2,
            musixmatchApiKey = musixmatchApiKey
        )
        val cleanArtist = CounterpartMatcher.cleanAuthor(item.author).ifBlank { item.author.trim() }
        val titleVariants = buildTitleVariants(item.title, item.author)
        val best = candidates.firstOrNull { relevanceScore(it, titleVariants, cleanArtist) >= 0 }?.lyrics
            ?: candidates.firstOrNull()?.lyrics
            ?: return@withContext null
        val enriched = withContext(Dispatchers.Default) {
            JapaneseRomajiConverter.enrichWithRomaji(best)
        }
        memoryCache[item.id] = enriched
        enriched
    }

    /**
     * Queries all configured lyrics databases in parallel and returns all distinct
     * versions (provider + sync format + matched metadata) ordered by relevance and
     * sync granularity. Supports an optional user-typed [customQuery] for manual search
     * and an optional official [musixmatchApiKey].
     */
    suspend fun fetchAllLyricsCandidates(
        item: MediaItem,
        language: String,
        cookieHeader: String?,
        customQuery: String? = null,
        maxPerProvider: Int = 3,
        musixmatchApiKey: String? = null
    ): List<LyricsCandidate> = withContext(Dispatchers.IO) {
        val cleanArtist = CounterpartMatcher.cleanAuthor(item.author)
            .ifBlank { item.author.trim() }
        val durationSec = item.durationSeconds
        val filterDurationSec = if (customQuery.isNullOrBlank()) item.durationSeconds else null

        val (titleVariants, effectiveArtist) = if (!customQuery.isNullOrBlank()) {
            parseCustomLyricsQuery(customQuery)
        } else {
            val variants = buildTitleVariants(item.title, item.author)
            variants to cleanArtist
        }
        val primaryTitle = titleVariants.firstOrNull().orEmpty()
        if (primaryTitle.isBlank()) return@withContext emptyList()
        val secondaryTitle = titleVariants.getOrNull(1)
        val lpArtist = effectiveArtist.ifBlank { cleanArtist }

        val tasks = mutableListOf(
            // LyricsPlus (Apple Music / Deezer / lrc.red / Musixmatch word & line synced)
            // Note: LyricsPlus v2 requires duration and works best without restrictive &source= filter
            async {
                val res = mutableListOf<LyricsCandidate>()
                fetchLyricsPlus(primaryTitle, lpArtist, durationSec, item.id)?.let(res::add)
                if (secondaryTitle != null && !secondaryTitle.equals(primaryTitle, ignoreCase = true)) {
                    fetchLyricsPlus(secondaryTitle, lpArtist, durationSec, item.id)?.let(res::add)
                }
                res
            },
            // Official Musixmatch API (RichSync word/syllable + LRC synced + plain) when API key is configured
            async {
                val key = musixmatchApiKey?.trim().orEmpty()
                if (key.isEmpty()) {
                    emptyList()
                } else {
                    val primary = fetchMusixmatchOfficialCandidates(
                        title = primaryTitle,
                        artist = effectiveArtist,
                        durationSec = filterDurationSec,
                        mediaId = item.id,
                        apiKey = key,
                        limit = maxPerProvider
                    )
                    if (primary.isNotEmpty() || secondaryTitle == null) primary
                    else fetchMusixmatchOfficialCandidates(
                        title = secondaryTitle,
                        artist = effectiveArtist,
                        durationSec = filterDurationSec,
                        mediaId = item.id,
                        apiKey = key,
                        limit = maxPerProvider
                    )
                }
            },
            // Kugou KRC (Syllable + built-in Romaji)
            async {
                val primary = fetchKugouCandidates(primaryTitle, effectiveArtist, filterDurationSec, item.id, maxPerProvider)
                if (primary.isNotEmpty() || secondaryTitle == null) primary
                else fetchKugouCandidates(secondaryTitle, effectiveArtist, filterDurationSec, item.id, maxPerProvider)
            },
            // NetEase Cloud Music (YRC Syllable + LRC + romalrc)
            async {
                val primary = fetchNetEaseCandidates(primaryTitle, effectiveArtist, filterDurationSec, item.id, maxPerProvider)
                if (primary.isNotEmpty() || secondaryTitle == null) primary
                else fetchNetEaseCandidates(secondaryTitle, effectiveArtist, filterDurationSec, item.id, maxPerProvider)
            },
            // LRCLIB (Synced LRC + Plain)
            async {
                val primary = fetchLrcLibCandidates(primaryTitle, effectiveArtist, filterDurationSec, item.id, maxPerProvider + 1)
                if (primary.isNotEmpty() || secondaryTitle == null) primary
                else fetchLrcLibCandidates(secondaryTitle, effectiveArtist, filterDurationSec, item.id, maxPerProvider + 1)
            },
            // Lyrics.ovh (Free public plain lyrics fallback)
            async {
                if (lpArtist.isNotBlank()) {
                    listOfNotNull(fetchLyricsOvh(primaryTitle, lpArtist, item.id))
                } else emptyList()
            }
        )

        if (customQuery.isNullOrBlank()) {
            tasks.add(
                async {
                    val targetVid = item.counterpartAudioId ?: item.id
                    val ytmPlain = innertubeClient.fetchYtmLyrics(targetVid, language, cookieHeader)
                    val parsed = ytmPlain?.let { LyricsParsers.parsePlainLyrics(it, "YouTube Music", item.id) }
                    if (parsed != null) {
                        listOf(
                            LyricsCandidate(
                                id = "ytm_${targetVid}",
                                provider = "YouTube Music",
                                matchedTitle = item.title,
                                matchedArtist = item.author,
                                durationSec = item.durationSeconds,
                                lyrics = parsed
                            )
                        )
                    } else emptyList()
                }
            )
        }

        val rawAll = tasks.awaitAll().flatten()

        // Deduplicate by (provider, syncType, first non-empty line fingerprint)
        val seenKeys = hashSetOf<String>()
        val deduped = rawAll.filter { c ->
            val fp = c.lyrics.lines.take(2).joinToString("|") { it.text.trim() }
            val key = "${c.provider.lowercase()}_${c.lyrics.syncType}_${fp.hashCode()}"
            seenKeys.add(key)
        }

        sortCandidates(deduped, titleVariants, effectiveArtist)
    }

    suspend fun selectLyricsCandidate(mediaId: String, candidate: LyricsCandidate): SyncedLyrics {
        val enriched = withContext(Dispatchers.Default) {
            JapaneseRomajiConverter.enrichWithRomaji(candidate.lyrics)
        }.copy(mediaId = mediaId, isOfflineSaved = false)
        memoryCache[mediaId] = enriched
        return enriched
    }

    suspend fun saveLyricsOffline(mediaId: String, lyrics: SyncedLyrics): SyncedLyrics {
        val enriched = withContext(Dispatchers.Default) {
            JapaneseRomajiConverter.enrichWithRomaji(lyrics)
        }.copy(mediaId = mediaId, isOfflineSaved = true)
        database.saveLyrics(mediaId, enriched)
        memoryCache[mediaId] = enriched
        return enriched
    }

    suspend fun deleteLyricsOffline(mediaId: String, counterpartAudioId: String? = null) {
        val ids = listOfNotNull(
            mediaId.takeIf { it.isNotBlank() },
            counterpartAudioId?.takeIf { it.isNotBlank() }
        ).distinct()
        for (id in ids) {
            database.deleteSavedLyrics(id)
            memoryCache[id]?.let { cached ->
                memoryCache[id] = cached.copy(isOfflineSaved = false)
            }
        }
    }

    internal fun buildTitleVariants(rawTitle: String, rawAuthor: String): List<String> {
        val cleaned = CounterpartMatcher.cleanTitle(rawTitle, rawAuthor).ifBlank { rawTitle.trim() }
        val variants = linkedSetOf<String>()
        // Split bilingual titles like "セレナーデ - Serenade" or "ぼくらの / Bokurano"
        val splitParts = rawTitle.split(Regex("""\s+[-–—/|]\s+"""))
            .map { CounterpartMatcher.cleanTitle(it, rawAuthor).ifBlank { it.trim() } }
            .filter { it.length >= 2 }
        if (splitParts.size >= 2) {
            // Prefer native Japanese/CJK part first, then Latin part, then full cleaned
            val cjkFirst = splitParts.sortedByDescending { part ->
                if (part.any { Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN && it.isLetter() }) 1 else 0
            }
            variants.addAll(cjkFirst)
        }
        if (cleaned.isNotBlank()) variants.add(cleaned)
        if (rawTitle.trim().isNotBlank()) variants.add(rawTitle.trim())
        return variants.toList()
    }

    internal fun parseCustomLyricsQuery(rawQuery: String): Pair<List<String>, String> {
        val trimmed = rawQuery.trim()
        if (" - " in trimmed) {
            val parts = trimmed.split(" - ", limit = 2).map { it.trim() }
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                return listOf(parts[0], trimmed) to parts[1]
            }
        }
        return listOf(trimmed) to ""
    }

    private fun fetchLyricsPlus(
        title: String,
        artist: String,
        durationSec: Long?,
        mediaId: String
    ): LyricsCandidate? {
        return runCatching {
            val url = buildString {
                append("https://lyricsplus.binimum.org/v2/lyrics/get?")
                append("title=").append(enc(title))
                if (artist.isNotBlank()) append("&artist=").append(enc(artist))
                if (durationSec != null && durationSec > 0) append("&duration=").append(durationSec)
            }
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", LYRICS_UA)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                val root = json.parseToJsonElement(body).jsonObject
                val parsed = LyricsParsers.parseLyricsPlusV2Json(root, mediaId) ?: return@use null
                val meta = root["metadata"]?.jsonObject
                val mTitle = meta?.get("title")?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { title }
                val mArtist = meta?.get("artist")?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { artist }
                LyricsCandidate(
                    id = "lp_${parsed.source}_${mTitle.hashCode()}_${parsed.syncType}",
                    provider = parsed.source,
                    matchedTitle = mTitle,
                    matchedArtist = mArtist,
                    durationSec = durationSec,
                    lyrics = parsed
                )
            }
        }.onFailure {
            logger.warn("LyricsRepository", "LyricsPlus failed for $title", it)
        }.getOrNull()
    }

    /**
     * Queries the official documented Musixmatch REST API (`https://api.musixmatch.com/ws/1.1/`)
     * using the user's configured developer API key, supporting RichSync (word/syllable),
     * LRC synced subtitles, and plain lyrics.
     */
    private fun fetchMusixmatchOfficialCandidates(
        title: String,
        artist: String,
        durationSec: Long?,
        mediaId: String,
        apiKey: String,
        limit: Int
    ): List<LyricsCandidate> {
        return runCatching {
            val searchUrl = buildString {
                append("https://api.musixmatch.com/ws/1.1/track.search?format=json")
                append("&q_track=").append(enc(title))
                if (artist.isNotBlank()) append("&q_artist=").append(enc(artist))
                append("&f_has_lyrics=1&s_track_rating=desc&page_size=5&page=1")
                append("&apikey=").append(enc(apiKey))
            }
            val searchRoot = httpGetJson(searchUrl) ?: return@runCatching emptyList()
            val statusCode = searchRoot["message"]?.jsonObject
                ?.get("header")?.jsonObject
                ?.get("status_code")?.jsonPrimitive?.intOrNull ?: 0
            if (statusCode != 200) {
                logger.warn("LyricsRepository", "Musixmatch API status=$statusCode for '$title'")
                return@runCatching emptyList()
            }

            val trackList = searchRoot["message"]?.jsonObject
                ?.get("body")?.jsonObject
                ?.get("track_list")?.jsonArray.orEmpty()
            val out = mutableListOf<LyricsCandidate>()

            for (entry in trackList.take(limit)) {
                val track = entry.jsonObject["track"]?.jsonObject ?: continue
                val trackId = track["track_id"]?.jsonPrimitive?.longOrNull ?: continue
                val tName = track["track_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val aName = track["artist_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val trackLen = track["track_length"]?.jsonPrimitive?.longOrNull
                if (durationSec != null && durationSec > 0 && trackLen != null && trackLen > 0 && abs(trackLen - durationSec) > 30L) {
                    continue
                }
                val hasRichsync = (track["has_richsync"]?.jsonPrimitive?.intOrNull ?: 0) == 1
                val hasSubtitles = (track["has_subtitles"]?.jsonPrimitive?.intOrNull ?: 0) == 1

                var gotSynced = false
                if (hasRichsync) {
                    val richUrl = "https://api.musixmatch.com/ws/1.1/track.richsync.get?format=json&track_id=$trackId&apikey=${enc(apiKey)}"
                    val richRoot = httpGetJson(richUrl)
                    val richStatus = richRoot?.get("message")?.jsonObject?.get("header")?.jsonObject?.get("status_code")?.jsonPrimitive?.intOrNull
                    val richBody = richRoot?.get("message")?.jsonObject?.get("body")?.jsonObject
                        ?.get("richsync")?.jsonObject?.get("richsync_body")?.jsonPrimitive?.contentOrNull
                    if (richStatus == 200 && !richBody.isNullOrBlank()) {
                        LyricsParsers.parseMusixmatchRichSync(richBody, mediaId)?.let { parsed ->
                            out.add(
                                LyricsCandidate(
                                    id = "mxm_rich_$trackId",
                                    provider = "Musixmatch",
                                    matchedTitle = tName.ifBlank { title },
                                    matchedArtist = aName.ifBlank { artist },
                                    durationSec = trackLen,
                                    lyrics = parsed
                                )
                            )
                            gotSynced = true
                        }
                    }
                }

                if (hasSubtitles) {
                    val subUrl = "https://api.musixmatch.com/ws/1.1/track.subtitle.get?format=json&track_id=$trackId&subtitle_format=lrc&apikey=${enc(apiKey)}"
                    val subRoot = httpGetJson(subUrl)
                    val subStatus = subRoot?.get("message")?.jsonObject?.get("header")?.jsonObject?.get("status_code")?.jsonPrimitive?.intOrNull
                    val subBody = subRoot?.get("message")?.jsonObject?.get("body")?.jsonObject
                        ?.get("subtitle")?.jsonObject?.get("subtitle_body")?.jsonPrimitive?.contentOrNull
                    if (subStatus == 200 && !subBody.isNullOrBlank()) {
                        LyricsParsers.parseLrc(subBody, "Musixmatch", mediaId)?.let { parsed ->
                            out.add(
                                LyricsCandidate(
                                    id = "mxm_sub_$trackId",
                                    provider = "Musixmatch",
                                    matchedTitle = tName.ifBlank { title },
                                    matchedArtist = aName.ifBlank { artist },
                                    durationSec = trackLen,
                                    lyrics = parsed
                                )
                            )
                            gotSynced = true
                        }
                    }
                }

                if (!gotSynced) {
                    val lyrUrl = "https://api.musixmatch.com/ws/1.1/track.lyrics.get?format=json&track_id=$trackId&apikey=${enc(apiKey)}"
                    val lyrRoot = httpGetJson(lyrUrl)
                    val lyrStatus = lyrRoot?.get("message")?.jsonObject?.get("header")?.jsonObject?.get("status_code")?.jsonPrimitive?.intOrNull
                    val lyrBody = lyrRoot?.get("message")?.jsonObject?.get("body")?.jsonObject
                        ?.get("lyrics")?.jsonObject?.get("lyrics_body")?.jsonPrimitive?.contentOrNull
                    if (lyrStatus == 200 && !lyrBody.isNullOrBlank()) {
                        val cleaned = LyricsParsers.cleanMusixmatchPlainLyrics(lyrBody)
                        LyricsParsers.parsePlainLyrics(cleaned, "Musixmatch", mediaId)?.let { parsed ->
                            out.add(
                                LyricsCandidate(
                                    id = "mxm_plain_$trackId",
                                    provider = "Musixmatch",
                                    matchedTitle = tName.ifBlank { title },
                                    matchedArtist = aName.ifBlank { artist },
                                    durationSec = trackLen,
                                    lyrics = parsed
                                )
                            )
                        }
                    }
                }
            }
            out
        }.onFailure {
            logger.warn("LyricsRepository", "Musixmatch official API failed for '$title'", it)
        }.getOrDefault(emptyList())
    }

    private fun fetchLyricsOvh(
        title: String,
        artist: String,
        mediaId: String
    ): LyricsCandidate? {
        return runCatching {
            val url = "https://api.lyrics.ovh/v1/${encPath(artist)}/${encPath(title)}"
            val obj = httpGetJson(url) ?: return@runCatching null
            val raw = obj["lyrics"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (raw.isBlank()) return@runCatching null
            val parsed = LyricsParsers.parsePlainLyrics(raw, "Lyrics.ovh", mediaId) ?: return@runCatching null
            LyricsCandidate(
                id = "ovh_${title.hashCode()}_${artist.hashCode()}",
                provider = "Lyrics.ovh",
                matchedTitle = title,
                matchedArtist = artist,
                lyrics = parsed
            )
        }.getOrNull()
    }

    private fun fetchKugouCandidates(
        title: String,
        artist: String,
        durationSec: Long?,
        mediaId: String,
        limit: Int
    ): List<LyricsCandidate> {
        return runCatching {
            val kw = if (artist.isNotBlank()) "$artist - $title" else title
            val searchUrl = "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${enc(kw)}"
            val searchJson = httpGetJson(searchUrl) ?: return@runCatching emptyList()
            val candidates = searchJson["candidates"]?.jsonArray.orEmpty()
            val expectedMs = (durationSec ?: 0L) * 1000L

            data class KugouRow(
                val id: String,
                val key: String,
                val song: String,
                val singer: String,
                val durMs: Long,
                val diffMs: Long
            )

            val ranked = candidates.mapNotNull { el ->
                val obj = el.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val key = obj["accesskey"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val song = obj["song"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val singer = obj["singer"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val dur = obj["duration"]?.jsonPrimitive?.longOrNull ?: 0L
                val diff = if (expectedMs > 0 && dur > 0) abs(dur - expectedMs) else 0L
                KugouRow(id, key, song, singer, dur, diff)
            }.filter { expectedMs <= 0 || it.diffMs <= 20_000L }
                .sortedWith(
                    compareByDescending<KugouRow> { row ->
                        if (artist.isNotBlank() && CounterpartMatcher.cleanAuthor(row.singer).contains(CounterpartMatcher.cleanAuthor(artist))) 1 else 0
                    }.thenBy { it.diffMs }
                )
                .take(limit)

            ranked.mapNotNull { row ->
                runCatching {
                    val krcUrl = "https://lyrics.kugou.com/download?ver=1&client=pc&id=${row.id}&accesskey=${enc(row.key)}&fmt=krc&charset=utf8"
                    val dlJson = httpGetJson(krcUrl) ?: return@runCatching null
                    val contentB64 = dlJson["content"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
                    val parsed = LyricsParsers.decryptAndParseKugouKrc(contentB64, mediaId) ?: return@runCatching null
                    LyricsCandidate(
                        id = "kugou_${row.id}",
                        provider = "Kugou KRC",
                        matchedTitle = row.song.ifBlank { title },
                        matchedArtist = row.singer.ifBlank { artist },
                        durationSec = if (row.durMs > 0) row.durMs / 1000L else null,
                        lyrics = parsed
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchNetEaseCandidates(
        title: String,
        artist: String,
        durationSec: Long?,
        mediaId: String,
        limit: Int
    ): List<LyricsCandidate> {
        return runCatching {
            val kw = if (artist.isNotBlank()) "$title $artist" else title
            val searchUrl = "https://music.163.com/api/search/get?type=1&limit=8&s=${enc(kw)}"
            val searchJson = httpGetJson(searchUrl, mapOf("Referer" to "https://music.163.com/"))
                ?: return@runCatching emptyList()
            val songs = searchJson["result"]?.jsonObject?.get("songs")?.jsonArray.orEmpty()
            val expectedMs = (durationSec ?: 0L) * 1000L
            val normTargetArtist = CounterpartMatcher.cleanAuthor(artist)

            data class NetEaseRow(
                val id: Long,
                val name: String,
                val artistName: String,
                val durMs: Long,
                val diffMs: Long,
                val artistMatch: Int
            )

            val ranked = songs.mapNotNull { el ->
                val sObj = el.jsonObject
                val id = sObj["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val name = sObj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val artistsArr = sObj["artists"]?.jsonArray.orEmpty()
                val artistName = artistsArr.mapNotNull {
                    it.jsonObject["name"]?.jsonPrimitive?.contentOrNull
                }.joinToString(", ")
                val dur = sObj["duration"]?.jsonPrimitive?.longOrNull ?: 0L
                val diff = if (expectedMs > 0 && dur > 0) abs(dur - expectedMs) else 0L
                val normCandArtist = CounterpartMatcher.cleanAuthor(artistName)
                val artistMatch = if (normTargetArtist.isNotBlank() && normCandArtist.isNotBlank() &&
                    (normCandArtist in normTargetArtist || normTargetArtist in normCandArtist)
                ) 1 else 0
                NetEaseRow(id, name, artistName, dur, diff, artistMatch)
            }.filter { expectedMs <= 0 || it.diffMs <= 22_000L }
                .sortedWith(compareByDescending<NetEaseRow> { it.artistMatch }.thenBy { it.diffMs })
                .take(limit)

            ranked.mapNotNull { row ->
                runCatching {
                    val lyrUrl = "https://music.163.com/api/song/lyric?id=${row.id}&lv=1&kv=1&tv=-1&rv=1&yv=1"
                    val lyrJson = httpGetJson(lyrUrl, mapOf("Referer" to "https://music.163.com/")) ?: return@runCatching null
                    val romaLrc = lyrJson["romalrc"]?.jsonObject?.get("lyric")?.jsonPrimitive?.contentOrNull
                    val yrcRaw = lyrJson["yrc"]?.jsonObject?.get("lyric")?.jsonPrimitive?.contentOrNull
                    val parsed = if (!yrcRaw.isNullOrBlank()) {
                        LyricsParsers.parseNetEaseYrc(yrcRaw, romaLrc, mediaId)
                    } else {
                        null
                    } ?: run {
                        val lrcRaw = lyrJson["lrc"]?.jsonObject?.get("lyric")?.jsonPrimitive?.contentOrNull
                        if (!lrcRaw.isNullOrBlank()) {
                            LyricsParsers.parseLrc(lrcRaw, "NetEase", mediaId, romaLrc)
                                ?: LyricsParsers.parsePlainLyrics(lrcRaw, "NetEase", mediaId)
                        } else null
                    } ?: return@runCatching null

                    LyricsCandidate(
                        id = "netease_${row.id}",
                        provider = parsed.source,
                        matchedTitle = row.name.ifBlank { title },
                        matchedArtist = row.artistName.ifBlank { artist },
                        durationSec = if (row.durMs > 0) row.durMs / 1000L else null,
                        lyrics = parsed
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchLrcLibCandidates(
        title: String,
        artist: String,
        durationSec: Long?,
        mediaId: String,
        limit: Int
    ): List<LyricsCandidate> {
        return runCatching {
            val out = mutableListOf<LyricsCandidate>()
            if (artist.isNotBlank()) {
                val getUrl = buildString {
                    append("https://lrclib.net/api/get?")
                    append("track_name=").append(enc(title))
                    append("&artist_name=").append(enc(artist))
                    if (durationSec != null && durationSec > 0) append("&duration=").append(durationSec)
                }
                httpGetJson(getUrl)?.let { direct ->
                    parseLrcLibObject(direct, mediaId, "direct")?.let(out::add)
                }
            }

            val q = if (artist.isNotBlank()) "$artist $title" else title
            val searchUrl = "https://lrclib.net/api/search?q=${enc(q)}"
            val req = Request.Builder().url(searchUrl).header("User-Agent", LYRICS_UA).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val arr = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonArray
                arr.map { it.jsonObject }
                    .filter {
                        val dur = it["duration"]?.jsonPrimitive?.intOrNull?.toLong() ?: 0L
                        durationSec == null || dur <= 0 || abs(dur - durationSec) <= 25L
                    }
                    .take(limit)
                    .forEachIndexed { idx, obj ->
                        parseLrcLibObject(obj, mediaId, "s_$idx")?.let(out::add)
                    }
            }
            out.take(limit)
        }.getOrDefault(emptyList())
    }

    private fun parseLrcLibObject(obj: JsonObject, mediaId: String, suffix: String): LyricsCandidate? {
        val synced = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull
        val plain = obj["plainLyrics"]?.jsonPrimitive?.contentOrNull
        val parsed = when {
            !synced.isNullOrBlank() -> LyricsParsers.parseLrc(synced, "LRCLIB", mediaId)
            !plain.isNullOrBlank() -> LyricsParsers.parsePlainLyrics(plain, "LRCLIB", mediaId)
            else -> null
        } ?: return null
        val tName = obj["trackName"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val aName = obj["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val dur = obj["duration"]?.jsonPrimitive?.intOrNull?.toLong()
        val rawId = obj["id"]?.jsonPrimitive?.contentOrNull ?: suffix
        return LyricsCandidate(
            id = "lrclib_$rawId",
            provider = "LRCLIB",
            matchedTitle = tName,
            matchedArtist = aName,
            durationSec = dur,
            lyrics = parsed
        )
    }

    private fun httpGetJson(url: String, headers: Map<String, String> = emptyMap()): JsonObject? {
        val builder = Request.Builder().url(url).header("User-Agent", LYRICS_UA)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return httpClient.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val raw = resp.body?.string().orEmpty()
            if (raw.isBlank()) return@use null
            json.parseToJsonElement(raw).jsonObject
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
    private fun encPath(value: String): String = enc(value).replace("+", "%20")

    companion object {
        private const val LYRICS_UA = "VMTube/1.0 (Android)"

        internal fun syncTypeRank(syncType: LyricsSyncType): Int = when (syncType) {
            LyricsSyncType.SYLLABLE -> 0
            LyricsSyncType.WORD -> 1
            LyricsSyncType.LINE -> 2
            LyricsSyncType.PLAIN -> 3
        }

        internal fun relevanceScore(
            candidate: LyricsCandidate,
            targetTitles: List<String>,
            targetArtist: String
        ): Int {
            var score = 0
            if (candidate.lyrics.lines.any { !it.romaji.isNullOrBlank() }) {
                score += 20
            }
            if (candidate.provider.contains("Apple", ignoreCase = true) ||
                candidate.provider.contains("Musixmatch", ignoreCase = true) ||
                candidate.provider.contains("LyricsPlus", ignoreCase = true) ||
                candidate.provider.contains("Kugou", ignoreCase = true)
            ) {
                score += 15
            }

            val candArtistNorm = CounterpartMatcher.cleanAuthor(candidate.matchedArtist)
            val targetArtistNorm = CounterpartMatcher.cleanAuthor(targetArtist)
            if (targetArtistNorm.isNotBlank() && candArtistNorm.isNotBlank()) {
                val artistAligned = candArtistNorm == targetArtistNorm ||
                    candArtistNorm in targetArtistNorm ||
                    targetArtistNorm in candArtistNorm
                score += if (artistAligned) 120 else -110
            }

            val candTitleNorm = CounterpartMatcher.cleanTitle(candidate.matchedTitle)
            if (candTitleNorm.isNotBlank() && targetTitles.isNotEmpty()) {
                val titleAligned = targetTitles.any { t ->
                    val tn = CounterpartMatcher.cleanTitle(t)
                    tn.isNotBlank() && (candTitleNorm == tn || candTitleNorm in tn || tn in candTitleNorm)
                }
                score += if (titleAligned) 70 else -50
            }
            return score
        }

        /**
         * Strictly ranks candidates top-to-bottom by sync granularity:
         * Syllable -> Word -> Synced (Line) -> Plain text, breaking ties by metadata relevance.
         */
        internal fun sortCandidates(
            candidates: List<LyricsCandidate>,
            targetTitles: List<String>,
            targetArtist: String
        ): List<LyricsCandidate> {
            return candidates.sortedWith(
                compareBy<LyricsCandidate> { syncTypeRank(it.lyrics.syncType) }
                    .thenByDescending { relevanceScore(it, targetTitles, targetArtist) }
            )
        }
    }
}
