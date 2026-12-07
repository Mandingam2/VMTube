package com.vmtube.app

import com.vmtube.app.core.util.SubtitleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleParserTest {

    @Test
    fun parsesYouTubeTimedTextFormat3WithNestedSpansAndEntities() {
        val xml = """
            <?xml version="1.0" encoding="utf-8" ?>
            <timedtext format="3">
            <body>
                <p t="1360" d="1680">[♪♪♪]</p>
                <p t="18640" d="3240">♪ We&#39;re no strangers &amp; friends ♪</p>
                <p t="22640" d="4320"><s t="0">You know</s><s t="500"> the rules</s></p>
            </body>
            </timedtext>
        """.trimIndent()

        val cues = SubtitleParser.parse(xml)
        assertEquals(3, cues.size)
        assertEquals("[♪♪♪]", cues[0].text)
        assertEquals(1360L, cues[0].startMs)
        assertEquals(3040L, cues[0].endMs)
        assertEquals("♪ We're no strangers & friends ♪", cues[1].text)
        assertEquals("You know the rules", cues[2].text)

        assertEquals("♪ We're no strangers & friends ♪", SubtitleParser.findActiveCueText(cues, 19500L))
        assertNull(SubtitleParser.findActiveCueText(cues, 10000L))
    }

    @Test
    fun parsesWebVttAndSrtCleanly() {
        val vtt = """
            WEBVTT

            00:00:01.000 --> 00:00:03.500
            <b>Bonjour</b> le monde

            00:00:04.000 --> 00:00:06.200
            Deuxième ligne
        """.trimIndent()
        val cuesVtt = SubtitleParser.parse(vtt)
        assertEquals(2, cuesVtt.size)
        assertEquals("Bonjour le monde", cuesVtt[0].text)
        assertEquals(1000L, cuesVtt[0].startMs)
        assertEquals(3500L, cuesVtt[0].endMs)

        val srt = """
            1
            00:00:10,250 --> 00:00:12,750
            Ligne SRT test
        """.trimIndent()
        val cuesSrt = SubtitleParser.parse(srt)
        assertEquals(1, cuesSrt.size)
        assertEquals(10250L, cuesSrt[0].startMs)
        assertEquals(12750L, cuesSrt[0].endMs)
        assertEquals("Ligne SRT test", cuesSrt[0].text)
    }
}
