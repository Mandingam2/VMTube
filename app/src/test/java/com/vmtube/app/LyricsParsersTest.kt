package com.vmtube.app

import com.vmtube.app.core.model.LyricLine
import com.vmtube.app.core.model.LyricsCandidate
import com.vmtube.app.core.model.LyricsSyncType
import com.vmtube.app.core.model.SyncedLyrics
import com.vmtube.app.core.util.LyricsParsers
import com.vmtube.app.data.network.LyricsRepository
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater

class LyricsParsersTest {

    @Test
    fun parsesLyricsPlusV2SyllableJson() {
        val rawJson = """
            {
              "type": "Word",
              "metadata": {"source": "Apple"},
              "lyrics": [
                {
                  "time": 1540,
                  "duration": 3551,
                  "text": "時間が止まってしまったようだった",
                  "syllabus": [
                    {"time": 1540, "duration": 628, "text": "時間が"},
                    {"time": 2168, "duration": 758, "text": "止まって"}
                  ],
                  "element": {"singer": "v1"}
                }
              ]
            }
        """.trimIndent()
        val root = Json.parseToJsonElement(rawJson).jsonObject
        val parsed = LyricsParsers.parseLyricsPlusV2Json(root, "G6g57cwKcG4")
        assertNotNull(parsed)
        assertEquals("Apple", parsed?.source)
        assertEquals(LyricsSyncType.SYLLABLE, parsed?.syncType)
        assertEquals(1, parsed?.lines?.size)
        assertEquals(2, parsed?.lines?.first()?.syllables?.size)
        assertEquals(1540L, parsed?.lines?.first()?.syllables?.get(0)?.startMs)
        assertEquals(2168L, parsed?.lines?.first()?.syllables?.get(0)?.endMs)
    }

    @Test
    fun decryptsAndParsesKugouKrcWithNativeRomaji() {
        val langPayload = """{"content":[{"type":0,"lyricContent":[["ji ","kan ","ga "]]}]}"""
        val langB64 = Base64.getEncoder().encodeToString(langPayload.toByteArray(Charsets.UTF_8))
        val plainKrc = """
            [ti:Kaibutsu]
            [language:$langB64]
            [1540,3500]<0,600,0>時間<600,400,0>が<1000,900,0>止まって
        """.trimIndent()

        val deflater = Deflater()
        val inputBytes = plainKrc.toByteArray(Charsets.UTF_8)
        deflater.setInput(inputBytes)
        deflater.finish()
        val compressedOut = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            compressedOut.write(buf, 0, n)
        }
        deflater.end()
        val compressed = compressedOut.toByteArray()

        val key = byteArrayOf(
            64, 71, 97, 119, 94, 50, 116, 71,
            81, 54, 49, 45, 206.toByte(), 210.toByte(), 110, 105
        )
        val out = ByteArray(4 + compressed.size)
        out[0] = 'k'.code.toByte()
        out[1] = 'r'.code.toByte()
        out[2] = 'c'.code.toByte()
        out[3] = '1'.code.toByte()
        for (i in compressed.indices) {
            out[4 + i] = (compressed[i].toInt() xor key[i % key.size].toInt()).toByte()
        }
        val krcB64 = Base64.getEncoder().encodeToString(out)

        val parsed = LyricsParsers.decryptAndParseKugouKrc(krcB64, "kugou_test")
        assertNotNull(parsed)
        assertEquals("Kugou KRC", parsed?.source)
        assertEquals(LyricsSyncType.SYLLABLE, parsed?.syncType)
        assertEquals("時間が止まって", parsed?.lines?.first()?.text)
        assertEquals("ji kan ga", parsed?.lines?.first()?.romaji)
        assertEquals(3, parsed?.lines?.first()?.syllables?.size)
        assertEquals(1540L, parsed?.lines?.first()?.syllables?.get(0)?.startMs)
        assertEquals(2540L, parsed?.lines?.first()?.syllables?.get(2)?.startMs)
    }

    @Test
    fun parsesNetEaseYrcAndLrcWithRomajiAlignment() {
        val yrc = "[1540,3500](1540,620,0)First (2160,700,0)word"
        val romaLrc = "[00:01.550]first word romaji"
        val parsedYrc = LyricsParsers.parseNetEaseYrc(yrc, romaLrc, "ne_1")
        assertNotNull(parsedYrc)
        assertEquals(LyricsSyncType.SYLLABLE, parsedYrc?.syncType)
        assertEquals("first word romaji", parsedYrc?.lines?.first()?.romaji)

        val lrc = """
            [00:12.15]First things first
            [00:15.40]Second line
        """.trimIndent()
        val parsedLrc = LyricsParsers.parseLrc(lrc, "LRCLIB", "lrc_1")
        assertNotNull(parsedLrc)
        assertEquals(LyricsSyncType.LINE, parsedLrc?.syncType)
        assertEquals(12150L, parsedLrc?.lines?.get(0)?.startMs)
        assertEquals(15400L, parsedLrc?.lines?.get(0)?.endMs)
    }

    @Test
    fun parsesMusixmatchRichSyncAndCleansPlainDisclaimer() {
        val richJson = """
            [
              {
                "ts": 12.5,
                "te": 15.8,
                "l": [
                  {"c": "Let", "o": 0.0},
                  {"c": " ", "o": 0.35},
                  {"c": "you", "o": 0.4},
                  {"c": " ", "o": 0.75},
                  {"c": "down", "o": 0.8}
                ],
                "x": "Let you down"
              }
            ]
        """.trimIndent()
        val parsed = LyricsParsers.parseMusixmatchRichSync(richJson, "mxm_1")
        assertNotNull(parsed)
        assertEquals("Musixmatch", parsed?.source)
        assertEquals(LyricsSyncType.WORD, parsed?.syncType)
        assertEquals(1, parsed?.lines?.size)
        val line = parsed!!.lines.first()
        assertEquals("Let you down", line.text)
        assertEquals(12500L, line.startMs)
        assertEquals(15800L, line.endMs)
        assertEquals(5, line.syllables.size)
        assertEquals(12500L, line.syllables[0].startMs)
        assertEquals(13300L, line.syllables[4].startMs)
        assertEquals(15800L, line.syllables[4].endMs)

        val cleaned = LyricsParsers.cleanMusixmatchPlainLyrics(
            "Line one\nLine two\n...\n******* This Lyrics is NOT for Commercial use *******\n(1409624410681)"
        )
        assertEquals("Line one\nLine two", cleaned)
    }

    @Test
    fun classifiesZeroTimestampLyricsPlusResponseAsPlain() {
        val rawJson = """
            {
              "type": "None",
              "metadata": {"source": "Deezer"},
              "lyrics": [
                {"time": 0, "duration": 0, "text": "白も黒もない世界"},
                {"time": 0, "duration": 0, "text": "憎しみの奥で泣いていた"}
              ]
            }
        """.trimIndent()
        val root = Json.parseToJsonElement(rawJson).jsonObject
        val parsed = LyricsParsers.parseLyricsPlusV2Json(root, "bokurano")
        assertNotNull(parsed)
        assertEquals("Deezer", parsed?.source)
        assertEquals(LyricsSyncType.PLAIN, parsed?.syncType)
        assertEquals(2, parsed?.lines?.size)
        assertEquals(0L, parsed?.lines?.first()?.startMs)
    }

    @Test
    fun classifiesSpaceDelimitedLyricsPlusAsWordAndSortsStrictlyTopToBottom() {
        val wordJson = """
            {
              "type": "Word",
              "metadata": {"source": "Apple"},
              "lyrics": [
                {
                  "time": 1000,
                  "duration": 2000,
                  "text": "Hello world tonight",
                  "syllabus": [
                    {"time": 1000, "duration": 600, "text": "Hello "},
                    {"time": 1600, "duration": 600, "text": "world "},
                    {"time": 2200, "duration": 800, "text": "tonight"}
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsedWord = LyricsParsers.parseLyricsPlusV2Json(Json.parseToJsonElement(wordJson).jsonObject, "en_1")
        assertNotNull(parsedWord)
        assertEquals(LyricsSyncType.WORD, parsedWord?.syncType)

        fun cand(id: String, provider: String, title: String, artist: String, type: LyricsSyncType): LyricsCandidate {
            return LyricsCandidate(
                id = id,
                provider = provider,
                matchedTitle = title,
                matchedArtist = artist,
                lyrics = SyncedLyrics(
                    mediaId = "m1",
                    source = provider,
                    syncType = type,
                    lines = listOf(LyricLine(0L, 1000L, "line"))
                )
            )
        }

        // Even if PLAIN/LINE has exact artist+title match and SYLLABLE has weaker metadata,
        // strict top-to-bottom order MUST remain: SYLLABLE -> WORD -> LINE -> PLAIN
        val unsorted = listOf(
            cand("p1", "Deezer", "Bokurano", "Eve", LyricsSyncType.PLAIN),
            cand("l1", "NetEase", "Bokurano", "Eve", LyricsSyncType.LINE),
            cand("w1", "Musixmatch", "Bokurano", "Eve", LyricsSyncType.WORD),
            cand("s1", "Kugou KRC", "Other", "Other", LyricsSyncType.SYLLABLE),
            cand("s2", "Apple", "Bokurano", "Eve", LyricsSyncType.SYLLABLE),
            cand("l2", "LRCLIB", "Other", "Other", LyricsSyncType.LINE)
        )

        val sorted = LyricsRepository.sortCandidates(unsorted, listOf("Bokurano", "ぼくらの"), "Eve")
        assertEquals(
            listOf(
                LyricsSyncType.SYLLABLE,
                LyricsSyncType.SYLLABLE,
                LyricsSyncType.WORD,
                LyricsSyncType.LINE,
                LyricsSyncType.LINE,
                LyricsSyncType.PLAIN
            ),
            sorted.map { it.lyrics.syncType }
        )
        // Within the same sync tier, exact artist+title match ranks ahead of weaker match
        assertEquals("s2", sorted[0].id)
        assertEquals("s1", sorted[1].id)
        assertEquals("l1", sorted[3].id)
        assertEquals("l2", sorted[4].id)
    }
}
