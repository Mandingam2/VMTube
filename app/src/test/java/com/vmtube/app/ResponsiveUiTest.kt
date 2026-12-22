package com.vmtube.app

import com.vmtube.app.ui.components.ResponsiveLayoutMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponsiveUiTest {

    @Test
    fun detectsCompactAndUltraCompactWidthsIncludingHighFontScale() {
        val standard = ResponsiveLayoutMath.createMetrics(412f, 915f, 1.0f)
        assertFalse(standard.isCompactWidth)
        assertFalse(standard.isUltraCompactWidth)
        assertFalse(standard.isCompactHeight)
        assertFalse(standard.isTabletWidth)

        // Normal 384dp phone with enlarged system font scale behaves as compact width
        val scaledPhone = ResponsiveLayoutMath.createMetrics(384f, 820f, 1.2f)
        assertTrue(scaledPhone.isCompactWidth)
        assertFalse(scaledPhone.isUltraCompactWidth)

        // Narrow phone with large font triggers ultra-compact protections
        val tightPhone = ResponsiveLayoutMath.createMetrics(360f, 760f, 1.3f)
        assertTrue(tightPhone.isCompactWidth)
        assertTrue(tightPhone.isUltraCompactWidth)
    }

    @Test
    fun detectsSplitScreenAndTabletBreakpoints() {
        val splitScreen = ResponsiveLayoutMath.createMetrics(392f, 440f, 1.0f)
        assertTrue(splitScreen.isCompactHeight)
        assertTrue(splitScreen.isShortScrollHeight)

        val tablet = ResponsiveLayoutMath.createMetrics(840f, 1100f, 1.0f)
        assertTrue(tablet.isTabletWidth)
        assertFalse(tablet.isCompactWidth)
    }

    @Test
    fun computesArtworkSizeRespectingBounds() {
        val compact = ResponsiveLayoutMath.computeArtworkSizeDp(
            availableWidthDp = 320f,
            availableHeightDp = 220f,
            isCompactHeight = true
        )
        assertEquals(220f * 0.88f, compact, 0.01f)

        val roomy = ResponsiveLayoutMath.computeArtworkSizeDp(
            availableWidthDp = 600f,
            availableHeightDp = 500f,
            isCompactHeight = false
        )
        assertEquals(310f, roomy, 0.01f)

        val tiny = ResponsiveLayoutMath.computeArtworkSizeDp(
            availableWidthDp = 120f,
            availableHeightDp = 80f,
            isCompactHeight = true
        )
        assertEquals(112f, tiny, 0.01f)
    }

    @Test
    fun centersTopBarSlotAndClampsWithoutOverlap() {
        // Roomy width keeps center slot cleanly centered
        val centered = ResponsiveLayoutMath.computeCenteredSlotX(
            totalWidthPx = 1000,
            leftWidthPx = 110,
            centerWidthPx = 350,
            rightWidthPx = 240,
            gapPx = 12
        )
        assertEquals(325, centered)

        // Asymmetric tight right cluster nudges center left just enough to avoid overlap
        val tightRight = ResponsiveLayoutMath.computeCenteredSlotX(
            totalWidthPx = 900,
            leftWidthPx = 100,
            centerWidthPx = 380,
            rightWidthPx = 290,
            gapPx = 12
        )
        assertEquals(218, tightRight)
        assertTrue(tightRight + 380 + 12 <= 900 - 290)

        // Asymmetric tight left cluster nudges center right just enough to avoid overlap
        val tightLeft = ResponsiveLayoutMath.computeCenteredSlotX(
            totalWidthPx = 900,
            leftWidthPx = 290,
            centerWidthPx = 380,
            rightWidthPx = 100,
            gapPx = 12
        )
        assertEquals(302, tightLeft)
        assertTrue(tightLeft >= 290 + 12)
    }
}
