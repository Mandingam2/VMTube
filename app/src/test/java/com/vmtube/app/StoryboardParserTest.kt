package com.vmtube.app

import com.vmtube.app.core.util.StoryboardParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryboardParserTest {

    @Test
    fun parseSpecHandlesMultipleLevelsAndExtractsTiledGridMetrics() {
        val raw = "https://i.ytimg.com/sb/dQw4w9WgXcQ/storyboard3_L\$L/\$N.jpg?sqp=-oaymwE" +
            "|48#27#100#10#10#0#default#rs\$abc" +
            "|160#90#100#10#10#2000#M\$M#rs\$def" +
            "|320#180#100#5#5#2000#M\$M#rs\$ghi"

        val spec = StoryboardParser.parseSpec(raw)
        assertNotNull(spec)
        assertEquals(3, spec!!.levels.size)

        val frameStart = StoryboardParser.resolveFrame(spec, positionMs = 0L, durationMs = 200_000L)
        assertNotNull(frameStart)
        assertEquals(2, frameStart!!.let { spec.levels.indexOfFirst { l -> l.width == it.cellWidth } })
        assertEquals(320, frameStart.cellWidth)
        assertEquals(180, frameStart.cellHeight)
        assertEquals(5, frameStart.cols)
        assertEquals(5, frameStart.rows)
        assertEquals(0, frameStart.col)
        assertEquals(0, frameStart.row)
        assertEquals(
            "https://i.ytimg.com/sb/dQw4w9WgXcQ/storyboard3_L2/M0.jpg?sqp=-oaymwE&sigh=rs\$ghi",
            frameStart.sheetUrl
        )

        // Position 54s at 2000ms interval -> frameIndex = 27 -> 5x5 sheet holds 25 frames -> sheet M1, inSheetIndex 2 -> row 0, col 2
        val frameSheet2 = StoryboardParser.resolveFrame(spec, positionMs = 54_000L, durationMs = 200_000L)
        assertNotNull(frameSheet2)
        assertEquals(0, frameSheet2!!.row)
        assertEquals(2, frameSheet2.col)
        assertTrue(frameSheet2.sheetUrl.contains("/storyboard3_L2/M1.jpg"))
    }

    @Test
    fun parseSpecReturnsNullOnBlankOrMalformedSpecs() {
        assertNull(StoryboardParser.parseSpec(null))
        assertNull(StoryboardParser.parseSpec(""))
        assertNull(StoryboardParser.parseSpec("https://example.com/no-pipes"))
        assertNull(StoryboardParser.parseSpec("https://example.com/bad|1#2#3"))
    }
}
