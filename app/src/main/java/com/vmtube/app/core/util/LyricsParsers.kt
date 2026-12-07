package com.vmtube.app.core.util

import com.vmtube.app.core.model.LyricLine
import com.vmtube.app.core.model.LyricSyllable
import com.vmtube.app.core.model.LyricsSyncType
import com.vmtube.app.core.model.SyncedLyrics
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Inflater
import kotlin.math.abs

/**
 * Pure parsers for multi-provider synced lyrics:
 * - LyricsPlus / KPOE v2 JSON (Apple Music / Musixmatch word & syllable timestamps)
 * - Kugou KRC (XOR + zlib encrypted syllable lyrics + optional native Romaji)
 * - NetEase Cloud Music YRC & LRC (+ native `romalrc`)
 * - Standard LRC & plain text fallbacks
 */
object LyricsParsers {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val KRC_MAGIC = byteArrayOf('k'.code.toByte(), 'r'.code.toByte(), 'c'.code.toByte(), '1'.code.toByte())
    private val KRC_XOR_KEY = byteArrayOf(
        64, 71, 97, 119, 94, 50, 116, 71,
        81, 54, 49, 45, 206.toByte(), 210.toByte(), 110, 105
    )

    private val LRC_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val KRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val KRC_SYL_REGEX = Regex("""<(\d+),(\d+),\d+>([^<\r\n]*)""")
    private val YRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val YRC_SYL_REGEX = Regex("""\((\d+),(\d+),\d+\)([^\(]*)""")
    private val KRC_LANGUAGE_TAG_REGEX = Regex("""^\[language:([A-Za-z0-9+/=]+)]$""")

    fun parseLyricsPlusV2Json(root: JsonObject, mediaId: String): SyncedLyrics? {
        val rawType = (root["type"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val metadata = root["metadata"] as? JsonObject
        val sourceName = (metadata?.get("source") as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.isNotBlank() } ?: "LyricsPlus"
        val items = (root["lyrics"] as? JsonArray) ?: return null

        val lines = mutableListOf<LyricLine>()
        var hasSyllables = rawType.equals("Word", ignoreCase = true) ||
            rawType.equals("Syllable", ignoreCase = true)

        for (el in items) {
            val obj = el as? JsonObject ?: continue
            val startMs = (obj["time"] as? JsonPrimitive)?.longOrNull ?: continue
            val durMs = (obj["duration"] as? JsonPrimitive)?.longOrNull ?: 0L
            val text = (obj["text"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val isBg = ((obj["element"] as? JsonObject)?.get("singer") as? JsonPrimitive)
                ?.contentOrNull == "v2000" ||
                ((obj["element"] as? JsonObject)?.get("isBackground") as? JsonPrimitive)?.booleanOrNull == true

            val rawSyllabus = obj["syllabus"] as? JsonArray
            val syllables = mutableListOf<LyricSyllable>()
            if (rawSyllabus != null && rawSyllabus.isNotEmpty()) {
                for (sEl in rawSyllabus) {
                    val sObj = sEl as? JsonObject ?: continue
                    val sStart = (sObj["time"] as? JsonPrimitive)?.longOrNull ?: continue
                    val sDur = (sObj["duration"] as? JsonPrimitive)?.longOrNull ?: 250L
                    val sText = (sObj["text"] as? JsonPrimitive)?.contentOrNull ?: continue
                    if (sText.isEmpty()) continue
                    syllables.add(
                        LyricSyllable(
                            startMs = sStart,
                            endMs = sStart + sDur.coerceAtLeast(50L),
                            text = sText
                        )
                    )
                }
            }

            if (syllables.isNotEmpty()) hasSyllables = true
            val resolvedText = text.ifBlank { syllables.joinToString("") { it.text }.trim() }
            if (resolvedText.isBlank()) continue

            val endMs = if (durMs > 0L) {
                startMs + durMs
            } else {
                syllables.lastOrNull()?.endMs ?: (startMs + 3000L)
            }

            lines.add(
                LyricLine(
                    startMs = startMs,
                    endMs = endMs.coerceAtLeast(startMs + 200L),
                    text = resolvedText,
                    syllables = syllables,
                    isBackground = isBg
                )
            )
        }

        if (lines.isEmpty()) return null
        val distinctNonZeroStarts = lines.map { it.startMs }.filter { it > 0L }.distinct().size
        val isUnsynced = rawType.equals("None", ignoreCase = true) ||
            rawType.equals("Unsynced", ignoreCase = true) ||
            rawType.equals("Plain", ignoreCase = true) ||
            (lines.size > 1 && distinctNonZeroStarts < 2) ||
            (lines.size == 1 && lines[0].startMs <= 0L)

        val syncType = when {
            isUnsynced -> LyricsSyncType.PLAIN
            hasSyllables && lines.any { it.syllables.isNotEmpty() } -> classifyTimedGranularity(rawType, lines)
            else -> LyricsSyncType.LINE
        }
        val finalLines = if (syncType == LyricsSyncType.PLAIN) {
            lines.map { it.copy(startMs = 0L, endMs = 0L, syllables = emptyList()) }
        } else {
            lines.sortedBy { it.startMs }
        }
        return SyncedLyrics(
            mediaId = mediaId,
            source = sourceName,
            syncType = syncType,
            lines = finalLines
        )
    }

    /**
     * Parses Musixmatch RichSync JSON (`richsync_body`):
     * `[{"ts":12.34,"te":15.80,"l":[{"c":"Hello","o":0.0},{"c":" ","o":0.3},{"c":"world","o":0.4}],"x":"Hello world"}]`
     */
    fun parseMusixmatchRichSync(rawJson: String, mediaId: String): SyncedLyrics? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return null
        val arr = runCatching { json.parseToJsonElement(trimmed).jsonArray }.getOrNull() ?: return null
        val lines = mutableListOf<LyricLine>()

        for (el in arr) {
            val obj = el as? JsonObject ?: continue
            val tsSec = (obj["ts"] as? JsonPrimitive)?.doubleOrNull ?: continue
            val teSec = (obj["te"] as? JsonPrimitive)?.doubleOrNull ?: (tsSec + 3.0)
            val startMs = (tsSec * 1000.0).toLong().coerceAtLeast(0L)
            val endMs = (teSec * 1000.0).toLong().coerceAtLeast(startMs + 200L)
            val rawLineText = (obj["x"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

            val tokens = (obj["l"] as? JsonArray).orEmpty()
            val rawWordStarts = tokens.mapNotNull { tEl ->
                val tObj = tEl as? JsonObject ?: return@mapNotNull null
                val c = (tObj["c"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val offSec = (tObj["o"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
                c to (startMs + (offSec * 1000.0).toLong()).coerceAtLeast(startMs)
            }

            val syllables = mutableListOf<LyricSyllable>()
            for (i in rawWordStarts.indices) {
                val (wordText, wordStart) = rawWordStarts[i]
                if (wordText.isEmpty()) continue
                val nextStart = rawWordStarts.getOrNull(i + 1)?.second ?: endMs
                val wordEnd = nextStart.coerceAtLeast(wordStart + 50L)
                syllables.add(
                    LyricSyllable(
                        startMs = wordStart,
                        endMs = wordEnd,
                        text = wordText
                    )
                )
            }

            val finalText = rawLineText.ifBlank { syllables.joinToString("") { it.text }.trim() }
            if (finalText.isBlank()) continue
            lines.add(
                LyricLine(
                    startMs = startMs,
                    endMs = endMs,
                    text = finalText,
                    syllables = syllables
                )
            )
        }

        if (lines.isEmpty()) return null
        val syncType = if (lines.any { it.syllables.isNotEmpty() }) {
            classifyTimedGranularity("Word", lines)
        } else {
            LyricsSyncType.LINE
        }
        return SyncedLyrics(
            mediaId = mediaId,
            source = "Musixmatch",
            syncType = syncType,
            lines = lines.sortedBy { it.startMs }
        )
    }

    /**
     * Distinguishes sub-word / CJK syllable timing ([LyricsSyncType.SYLLABLE]) from
     * space-delimited word timing ([LyricsSyncType.WORD]).
     */
    internal fun classifyTimedGranularity(rawType: String, lines: List<LyricLine>): LyricsSyncType {
        if (!lines.any { it.syllables.isNotEmpty() }) return LyricsSyncType.LINE
        if (rawType.equals("Syllable", ignoreCase = true)) return LyricsSyncType.SYLLABLE

        var joinedPairs = 0
        var totalPairs = 0
        for (line in lines) {
            val syls = line.syllables
            if (syls.size < 2) continue
            for (i in 0 until syls.lastIndex) {
                val cur = syls[i].text
                val nxt = syls[i + 1].text
                if (cur.isEmpty() || nxt.isEmpty()) continue
                totalPairs++
                val hasSpaceBoundary = cur.last().isWhitespace() || nxt.first().isWhitespace()
                if (!hasSpaceBoundary) {
                    joinedPairs++
                }
            }
        }
        if (totalPairs == 0) {
            return if (rawType.equals("Word", ignoreCase = true)) LyricsSyncType.WORD else LyricsSyncType.SYLLABLE
        }
        return if (joinedPairs.toFloat() / totalPairs.toFloat() >= 0.30f) {
            LyricsSyncType.SYLLABLE
        } else {
            LyricsSyncType.WORD
        }
    }

    fun cleanMusixmatchPlainLyrics(rawText: String): String {
        return rawText.lines()
            .filterNot { line ->
                val l = line.trim().lowercase()
                l.startsWith("******* this lyrics is not for commercial use") ||
                    l.startsWith("...") && l.length <= 4 ||
                    Regex("""^\(\d{5,}\)$""").matches(l)
            }
            .joinToString("\n")
            .trim()
    }

    fun decryptAndParseKugouKrc(rawBase64: String, mediaId: String): SyncedLyrics? {
        val raw = runCatching { Base64.getDecoder().decode(rawBase64.trim()) }.getOrNull() ?: return null
        if (raw.size <= 4) return null
        for (i in 0 until 4) {
            if (raw[i] != KRC_MAGIC[i]) return null
        }
        val encrypted = ByteArray(raw.size - 4)
        for (i in encrypted.indices) {
            encrypted[i] = (raw[i + 4].toInt() xor KRC_XOR_KEY[i % KRC_XOR_KEY.size].toInt()).toByte()
        }
        val text = inflateZlib(encrypted) ?: return null
        return parseKrcText(text, mediaId)
    }

    fun parseKrcText(krcText: String, mediaId: String): SyncedLyrics? {
        val romajiLines = mutableListOf<String>()
        val lines = mutableListOf<LyricLine>()

        for (rawLine in krcText.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            KRC_LANGUAGE_TAG_REGEX.find(line)?.let { langMatch ->
                runCatching {
                    val decoded = String(Base64.getDecoder().decode(langMatch.groupValues[1]), Charsets.UTF_8)
                    val obj = json.parseToJsonElement(decoded).jsonObject
                    val arr = obj["content"]?.jsonArray.orEmpty()
                    for (entry in arr) {
                        val eObj = entry.jsonObject
                        if (eObj["type"]?.jsonPrimitive?.intOrNull == 0) {
                            val contentRows = eObj["lyricContent"]?.jsonArray.orEmpty()
                            for (row in contentRows) {
                                val joined = row.jsonArray.joinToString("") {
                                    it.jsonPrimitive.contentOrNull.orEmpty()
                                }.replace(Regex("""\s+"""), " ").trim()
                                romajiLines.add(joined)
                            }
                        }
                    }
                }
                continue
            }

            val m = KRC_LINE_REGEX.matchEntire(line) ?: continue
            val startMs = m.groupValues[1].toLongOrNull() ?: continue
            val durMs = m.groupValues[2].toLongOrNull() ?: 3000L
            val body = m.groupValues[3]

            val syllables = mutableListOf<LyricSyllable>()
            val textBuilder = StringBuilder()
            for (sMatch in KRC_SYL_REGEX.findAll(body)) {
                val off = sMatch.groupValues[1].toLongOrNull() ?: 0L
                val sDur = sMatch.groupValues[2].toLongOrNull() ?: 200L
                val sTxt = sMatch.groupValues[3]
                if (sTxt.isEmpty()) continue
                textBuilder.append(sTxt)
                syllables.add(
                    LyricSyllable(
                        startMs = startMs + off,
                        endMs = startMs + off + sDur.coerceAtLeast(40L),
                        text = sTxt
                    )
                )
            }

            val fullText = textBuilder.toString().trim()
            if (fullText.isEmpty()) continue
            val lineIdx = lines.size
            val nativeRomaji = romajiLines.getOrNull(lineIdx)?.takeIf { it.isNotBlank() }

            lines.add(
                LyricLine(
                    startMs = startMs,
                    endMs = startMs + durMs.coerceAtLeast(250L),
                    text = fullText,
                    romaji = nativeRomaji,
                    syllables = syllables
                )
            )
        }

        if (lines.isEmpty()) return null
        return SyncedLyrics(
            mediaId = mediaId,
            source = "Kugou KRC",
            syncType = if (lines.any { it.syllables.isNotEmpty() }) LyricsSyncType.SYLLABLE else LyricsSyncType.LINE,
            lines = lines.sortedBy { it.startMs }
        )
    }

    fun parseNetEaseYrc(yrcText: String, romaLrc: String?, mediaId: String): SyncedLyrics? {
        val lines = mutableListOf<LyricLine>()
        for (rawLine in yrcText.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val m = YRC_LINE_REGEX.matchEntire(line) ?: continue
            val startMs = m.groupValues[1].toLongOrNull() ?: continue
            val durMs = m.groupValues[2].toLongOrNull() ?: 3000L
            val body = m.groupValues[3]

            val syllables = mutableListOf<LyricSyllable>()
            val sb = StringBuilder()
            for (sMatch in YRC_SYL_REGEX.findAll(body)) {
                val sStart = sMatch.groupValues[1].toLongOrNull() ?: continue
                val sDur = sMatch.groupValues[2].toLongOrNull() ?: 200L
                val sTxt = sMatch.groupValues[3]
                if (sTxt.isEmpty()) continue
                sb.append(sTxt)
                syllables.add(
                    LyricSyllable(
                        startMs = sStart,
                        endMs = sStart + sDur.coerceAtLeast(40L),
                        text = sTxt
                    )
                )
            }
            val fullText = sb.toString().trim()
            if (fullText.isEmpty()) continue
            lines.add(
                LyricLine(
                    startMs = startMs,
                    endMs = startMs + durMs.coerceAtLeast(250L),
                    text = fullText,
                    syllables = syllables
                )
            )
        }
        if (lines.isEmpty()) return null
        val aligned = alignRomajiLines(lines.sortedBy { it.startMs }, romaLrc)
        return SyncedLyrics(
            mediaId = mediaId,
            source = "NetEase YRC",
            syncType = if (aligned.any { it.syllables.isNotEmpty() }) LyricsSyncType.SYLLABLE else LyricsSyncType.LINE,
            lines = aligned
        )
    }

    fun parseLrc(
        lrcText: String,
        source: String,
        mediaId: String,
        romaLrc: String? = null
    ): SyncedLyrics? {
        val timed = parseLrcTimestampPairs(lrcText)
        if (timed.isEmpty()) return null
        val lines = timed.mapIndexed { idx, (startMs, text) ->
            val nextStart = timed.getOrNull(idx + 1)?.first
            val endMs = if (nextStart != null && nextStart > startMs) {
                minOf(nextStart, startMs + 8000L)
            } else {
                startMs + 4500L
            }
            LyricLine(startMs = startMs, endMs = endMs, text = text)
        }
        val aligned = alignRomajiLines(lines, romaLrc)
        return SyncedLyrics(
            mediaId = mediaId,
            source = source,
            syncType = LyricsSyncType.LINE,
            lines = aligned
        )
    }

    fun parsePlainLyrics(plain: String, source: String, mediaId: String): SyncedLyrics? {
        val cleanedLines = plain.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (cleanedLines.isEmpty()) return null
        val lines = cleanedLines.map { txt ->
            LyricLine(startMs = 0L, endMs = 0L, text = txt)
        }
        return SyncedLyrics(
            mediaId = mediaId,
            source = source,
            syncType = LyricsSyncType.PLAIN,
            lines = lines
        )
    }

    fun alignRomajiLines(lines: List<LyricLine>, romaLrc: String?): List<LyricLine> {
        if (romaLrc.isNullOrBlank()) return lines
        val romaTimed = parseLrcTimestampPairs(romaLrc)
        if (romaTimed.isEmpty()) return lines
        return lines.map { line ->
            if (!line.romaji.isNullOrBlank()) {
                line
            } else {
                val match = romaTimed
                    .minByOrNull { abs(it.first - line.startMs) }
                    ?.takeIf { abs(it.first - line.startMs) <= 650L }
                if (match != null && match.second.isNotBlank()) {
                    line.copy(romaji = match.second)
                } else {
                    line
                }
            }
        }
    }

    private fun parseLrcTimestampPairs(rawLrc: String): List<Pair<Long, String>> {
        val out = mutableListOf<Pair<Long, String>>()
        for (rawLine in rawLrc.lines()) {
            val matches = LRC_TAG_REGEX.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val text = LRC_TAG_REGEX.replace(rawLine, "").trim()
            if (text.isEmpty()) continue
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                out.add(((min * 60L + sec) * 1000L + ms) to text)
            }
        }
        return out.sortedBy { it.first }
    }

    private fun inflateZlib(data: ByteArray): String? {
        return runCatching {
            val inflater = Inflater()
            inflater.setInput(data)
            val baos = ByteArrayOutputStream(data.size * 2)
            val buffer = ByteArray(4096)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    baos.write(buffer, 0, count)
                }
            }
            inflater.end()
            baos.toString(Charsets.UTF_8.name())
        }.getOrNull()
    }
}
