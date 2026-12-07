package com.vmtube.app.core.util

import com.vmtube.app.core.model.SubtitleCue

/**
 * Pure parser for YouTube `timedtext` XML (`format="3"` / legacy `<transcript>`), WebVTT, and SRT.
 */
object SubtitleParser {

    private val P_TAG_REGEX = Regex("""<p\b([^>]*)>([\s\S]*?)</p>""", RegexOption.IGNORE_CASE)
    private val S_TAG_REGEX = Regex("""<s\b[^>]*>([\s\S]*?)</s>""", RegexOption.IGNORE_CASE)
    private val TEXT_TAG_REGEX = Regex("""<text\b([^>]*)>([\s\S]*?)</text>""", RegexOption.IGNORE_CASE)
    private val ATTR_T_REGEX = Regex("""\bt="(\d+)"""")
    private val ATTR_D_REGEX = Regex("""\bd="(\d+)"""")
    private val ATTR_START_REGEX = Regex("""\bstart="([\d.]+)"""")
    private val ATTR_DUR_REGEX = Regex("""\bdur="([\d.]+)"""")
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val TIME_RANGE_REGEX = Regex(
        """((?:\d{1,2}:)?\d{2}:\d{2}[.,]\d{3})\s*-->\s*((?:\d{1,2}:)?\d{2}:\d{2}[.,]\d{3})"""
    )

    fun parse(rawInput: String): List<SubtitleCue> {
        val raw = rawInput.trim().removePrefix("\uFEFF")
        if (raw.isEmpty()) return emptyList()

        return when {
            "<p " in raw || "<p>" in raw -> parseTimedTextFormat3(raw)
            "<text " in raw -> parseLegacyTranscript(raw)
            TIME_RANGE_REGEX.containsMatchIn(raw) -> parseVttOrSrt(raw)
            else -> emptyList()
        }
    }

    fun findActiveCueText(cues: List<SubtitleCue>, positionMs: Long): String? {
        if (cues.isEmpty() || positionMs < 0L) return null
        val active = mutableListOf<String>()
        for (cue in cues) {
            if (positionMs in cue.startMs until cue.endMs) {
                val txt = cue.text.trim()
                if (txt.isNotEmpty() && txt !in active) {
                    active.add(txt)
                }
            }
        }
        return if (active.isEmpty()) null else active.joinToString("\n")
    }

    private fun parseTimedTextFormat3(xml: String): List<SubtitleCue> {
        val rawList = mutableListOf<Triple<Long, Long?, String>>()
        for (match in P_TAG_REGEX.findAll(xml)) {
            val attrs = match.groupValues[1]
            val body = match.groupValues[2]
            val startMs = ATTR_T_REGEX.find(attrs)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: continue
            val durMs = ATTR_D_REGEX.find(attrs)?.groupValues?.getOrNull(1)?.toLongOrNull()

            val segMatches = S_TAG_REGEX.findAll(body).toList()
            val text = if (segMatches.isNotEmpty()) {
                segMatches.joinToString("") { decodeEntities(it.groupValues[1]) }
            } else {
                decodeEntities(HTML_TAG_REGEX.replace(body, ""))
            }.replace('\n', ' ').replace(Regex("""\s+"""), " ").trim()

            if (text.isNotEmpty()) {
                rawList.add(Triple(startMs, durMs, text))
            }
        }

        val sorted = rawList.sortedBy { it.first }
        return sorted.mapIndexed { idx, (start, dur, text) ->
            val nextStart = sorted.getOrNull(idx + 1)?.first
            val end = if (dur != null && dur > 0L) {
                start + dur
            } else if (nextStart != null && nextStart > start) {
                minOf(nextStart, start + 5000L)
            } else {
                start + 3500L
            }
            SubtitleCue(startMs = start, endMs = maxOf(start + 200L, end), text = text)
        }
    }

    private fun parseLegacyTranscript(xml: String): List<SubtitleCue> {
        val out = mutableListOf<SubtitleCue>()
        for (match in TEXT_TAG_REGEX.findAll(xml)) {
            val attrs = match.groupValues[1]
            val body = match.groupValues[2]
            val startSec = ATTR_START_REGEX.find(attrs)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: continue
            val durSec = ATTR_DUR_REGEX.find(attrs)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 3.0
            val startMs = (startSec * 1000.0).toLong()
            val endMs = ((startSec + durSec) * 1000.0).toLong().coerceAtLeast(startMs + 200L)
            val text = decodeEntities(HTML_TAG_REGEX.replace(body, ""))
                .replace('\n', ' ')
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (text.isNotEmpty()) {
                out.add(SubtitleCue(startMs = startMs, endMs = endMs, text = text))
            }
        }
        return out.sortedBy { it.startMs }
    }

    private fun parseVttOrSrt(text: String): List<SubtitleCue> {
        val lines = text.lines()
        val out = mutableListOf<SubtitleCue>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            val m = TIME_RANGE_REGEX.find(line)
            if (m != null) {
                val startMs = parseTimestampMs(m.groupValues[1])
                val endMs = parseTimestampMs(m.groupValues[2])
                i++
                val bodyLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().isNotEmpty()) {
                    val clean = decodeEntities(HTML_TAG_REGEX.replace(lines[i].trim(), ""))
                    if (clean.isNotEmpty()) bodyLines.add(clean)
                    i++
                }
                val cueText = bodyLines.joinToString("\n").trim()
                if (cueText.isNotEmpty() && startMs != null && endMs != null && endMs > startMs) {
                    out.add(SubtitleCue(startMs = startMs, endMs = endMs, text = cueText))
                }
            } else {
                i++
            }
        }
        return out
    }

    private fun parseTimestampMs(ts: String): Long? {
        val norm = ts.replace(',', '.')
        val parts = norm.split(':')
        return when (parts.size) {
            3 -> {
                val h = parts[0].toLongOrNull() ?: return null
                val m = parts[1].toLongOrNull() ?: return null
                val sMs = parts[2].split('.')
                val s = sMs[0].toLongOrNull() ?: return null
                val ms = sMs.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLongOrNull() ?: 0L
                (h * 3600L + m * 60L + s) * 1000L + ms
            }
            2 -> {
                val m = parts[0].toLongOrNull() ?: return null
                val sMs = parts[1].split('.')
                val s = sMs[0].toLongOrNull() ?: return null
                val ms = sMs.getOrNull(1)?.padEnd(3, '0')?.take(3)?.toLongOrNull() ?: 0L
                (m * 60L + s) * 1000L + ms
            }
            else -> null
        }
    }

    private fun decodeEntities(input: String): String {
        var s = input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
        s = Regex("""&#(\d+);""").replace(s) { m ->
            val code = m.groupValues[1].toIntOrNull() ?: return@replace m.value
            code.toChar().toString()
        }
        s = Regex("""&#x([0-9a-fA-F]+);""").replace(s) { m ->
            val code = m.groupValues[1].toIntOrNull(16) ?: return@replace m.value
            code.toChar().toString()
        }
        return s
    }
}
