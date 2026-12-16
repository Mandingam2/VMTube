package com.vmtube.app

import com.vmtube.app.core.util.PlayerGestureMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerGestureMathTest {

    @Test
    fun computeHorizontalThresholdPx_respectsFractionMinAndMaxCap() {
        // Normal phone width: 25% of 1000 = 250
        assertEquals(
            250f,
            PlayerGestureMath.computeHorizontalThresholdPx(1000f),
            0.01f
        )

        // Medium narrow width: 25% of 300 = 75 -> clamped up to min 96, which is <= 45% (135)
        assertEquals(
            96f,
            PlayerGestureMath.computeHorizontalThresholdPx(300f),
            0.01f
        )

        // Very narrow container: capped at 45% of width (180 * 0.45 = 81 < 96)
        assertEquals(
            81f,
            PlayerGestureMath.computeHorizontalThresholdPx(180f),
            0.01f
        )

        // Zero or negative width falls back safely to minThresholdPx
        assertEquals(
            96f,
            PlayerGestureMath.computeHorizontalThresholdPx(0f),
            0.01f
        )
        assertEquals(
            72f,
            PlayerGestureMath.computeHorizontalThresholdPx(-50f, minThresholdPx = 72f),
            0.01f
        )
    }

    @Test
    fun applyHorizontalRubberBand_clampsAllowedAndDampsBlockedDirections() {
        // Zero inputs return 0
        assertEquals(
            0f,
            PlayerGestureMath.applyHorizontalRubberBand(0f, canSkipNext = true, canSkipPrevious = true, maxDragPx = 300f),
            0.01f
        )
        assertEquals(
            0f,
            PlayerGestureMath.applyHorizontalRubberBand(-120f, canSkipNext = true, canSkipPrevious = true, maxDragPx = 0f),
            0.01f
        )

        // Allowed next (negative drag) passes through up to maxDragPx then clamps
        assertEquals(
            -180f,
            PlayerGestureMath.applyHorizontalRubberBand(-180f, canSkipNext = true, canSkipPrevious = false, maxDragPx = 300f),
            0.01f
        )
        assertEquals(
            -300f,
            PlayerGestureMath.applyHorizontalRubberBand(-450f, canSkipNext = true, canSkipPrevious = false, maxDragPx = 300f),
            0.01f
        )

        // Allowed previous (positive drag) clamps cleanly at +maxDragPx
        assertEquals(
            300f,
            PlayerGestureMath.applyHorizontalRubberBand(500f, canSkipNext = false, canSkipPrevious = true, maxDragPx = 300f),
            0.01f
        )

        // Blocked next (negative drag) is damped to 22% and capped at 28% of maxDragPx
        assertEquals(
            -44f,
            PlayerGestureMath.applyHorizontalRubberBand(-200f, canSkipNext = false, canSkipPrevious = true, maxDragPx = 300f),
            0.01f
        )
        assertEquals(
            -84f,
            PlayerGestureMath.applyHorizontalRubberBand(-600f, canSkipNext = false, canSkipPrevious = true, maxDragPx = 300f),
            0.01f
        )

        // Blocked previous (positive drag) is similarly damped
        assertEquals(
            84f,
            PlayerGestureMath.applyHorizontalRubberBand(600f, canSkipNext = true, canSkipPrevious = false, maxDragPx = 300f),
            0.01f
        )
    }

    @Test
    fun evaluateHorizontalSkipRelease_triggersOnlyWhenReleasedPastThresholdAndAllowed() {
        val width = 1000f // 25% threshold = 250f

        // Swipe right-to-left (negative) at/past -250 -> Next (+1)
        assertEquals(
            1,
            PlayerGestureMath.evaluateHorizontalSkipRelease(-250f, width, canSkipNext = true, canSkipPrevious = true)
        )
        assertEquals(
            1,
            PlayerGestureMath.evaluateHorizontalSkipRelease(-360f, width, canSkipNext = true, canSkipPrevious = false)
        )

        // Swipe left-to-right (positive) at/past +250 -> Previous (-1)
        assertEquals(
            -1,
            PlayerGestureMath.evaluateHorizontalSkipRelease(250f, width, canSkipNext = true, canSkipPrevious = true)
        )
        assertEquals(
            -1,
            PlayerGestureMath.evaluateHorizontalSkipRelease(400f, width, canSkipNext = false, canSkipPrevious = true)
        )

        // Pulled back below 25% before release -> canceled (0)
        assertEquals(
            0,
            PlayerGestureMath.evaluateHorizontalSkipRelease(-249f, width, canSkipNext = true, canSkipPrevious = true)
        )
        assertEquals(
            0,
            PlayerGestureMath.evaluateHorizontalSkipRelease(249f, width, canSkipNext = true, canSkipPrevious = true)
        )
        assertEquals(
            0,
            PlayerGestureMath.evaluateHorizontalSkipRelease(0f, width, canSkipNext = true, canSkipPrevious = true)
        )

        // Blocked direction past threshold -> canceled (0)
        assertEquals(
            0,
            PlayerGestureMath.evaluateHorizontalSkipRelease(-350f, width, canSkipNext = false, canSkipPrevious = true)
        )
        assertEquals(
            0,
            PlayerGestureMath.evaluateHorizontalSkipRelease(350f, width, canSkipNext = true, canSkipPrevious = false)
        )
    }

    @Test
    fun shouldExpandAfterVerticalDrag_handlesFlingAndThresholdFromBothStates() {
        // Starting collapsed (from MiniPlayerBar)
        assertTrue(PlayerGestureMath.shouldExpandAfterVerticalDrag(progress = 0.05f, velocityY = -700f, startedExpanded = false))
        assertTrue(PlayerGestureMath.shouldExpandAfterVerticalDrag(progress = 0.22f, velocityY = 0f, startedExpanded = false))
        assertFalse(PlayerGestureMath.shouldExpandAfterVerticalDrag(progress = 0.21f, velocityY = 0f, startedExpanded = false))
        assertFalse(PlayerGestureMath.shouldExpandAfterVerticalDrag(progress = 0.50f, velocityY = 700f, startedExpanded = false))

        // Starting expanded (from FullPlayerSheet)
        assertFalse(PlayerGestureMath.shouldExpandAfterVerticalDrag(progress = 0.95f, velocityY = 700f, startedExpanded = true))
        assertFalse(PlayerGestureMath.shouldExpandAfterVerticalDrag(progress = 0.78f, velocityY = 0f, startedExpanded = true))
        assertTrue(PlayerGestureMath.shouldExpandAfterVerticalDrag(progress = 0.79f, velocityY = 0f, startedExpanded = true))
        assertTrue(PlayerGestureMath.shouldExpandAfterVerticalDrag(progress = 0.40f, velocityY = -700f, startedExpanded = true))

        // Out-of-bounds progress values clamp cleanly
        assertTrue(PlayerGestureMath.shouldExpandAfterVerticalDrag(progress = 1.4f, velocityY = 0f, startedExpanded = false))
        assertFalse(PlayerGestureMath.shouldExpandAfterVerticalDrag(progress = -0.2f, velocityY = 0f, startedExpanded = true))
    }

    @Test
    fun computeSlidingIndicatorOffsetPx_computesAndClampsTabOffsets() {
        val totalWidth = 800f
        assertEquals(0f, PlayerGestureMath.computeSlidingIndicatorOffsetPx(0, 4, totalWidth), 0.01f)
        assertEquals(200f, PlayerGestureMath.computeSlidingIndicatorOffsetPx(1, 4, totalWidth), 0.01f)
        assertEquals(400f, PlayerGestureMath.computeSlidingIndicatorOffsetPx(2, 4, totalWidth), 0.01f)
        assertEquals(600f, PlayerGestureMath.computeSlidingIndicatorOffsetPx(3, 4, totalWidth), 0.01f)

        // Out-of-range selectedIndex clamps safely
        assertEquals(0f, PlayerGestureMath.computeSlidingIndicatorOffsetPx(-2, 4, totalWidth), 0.01f)
        assertEquals(600f, PlayerGestureMath.computeSlidingIndicatorOffsetPx(9, 4, totalWidth), 0.01f)

        // Zero/negative itemCount or width returns 0
        assertEquals(0f, PlayerGestureMath.computeSlidingIndicatorOffsetPx(1, 0, totalWidth), 0.01f)
        assertEquals(0f, PlayerGestureMath.computeSlidingIndicatorOffsetPx(1, 4, 0f), 0.01f)
    }

    @Test
    fun resolveSwipeNextIndex_handlesQueueEndRepeatAndShuffle() {
        // Normal advancement inside queue
        assertEquals(
            1,
            PlayerGestureMath.resolveSwipeNextIndex(
                queueSize = 3,
                currentIndex = 0,
                repeatAll = false,
                repeatOne = false,
                shuffleEnabled = false
            )
        )

        // End of queue with repeatOff returns null
        assertNull(
            PlayerGestureMath.resolveSwipeNextIndex(
                queueSize = 3,
                currentIndex = 2,
                repeatAll = false,
                repeatOne = false,
                shuffleEnabled = false
            )
        )

        // End of queue with repeatAll wraps to 0
        assertEquals(
            0,
            PlayerGestureMath.resolveSwipeNextIndex(
                queueSize = 3,
                currentIndex = 2,
                repeatAll = true,
                repeatOne = false,
                shuffleEnabled = false
            )
        )

        // RepeatOne blocks next swipe preview
        assertNull(
            PlayerGestureMath.resolveSwipeNextIndex(
                queueSize = 3,
                currentIndex = 1,
                repeatAll = false,
                repeatOne = true,
                shuffleEnabled = false
            )
        )

        // Shuffle at end picks another valid track when queueSize > 1
        assertEquals(
            0,
            PlayerGestureMath.resolveSwipeNextIndex(
                queueSize = 3,
                currentIndex = 2,
                repeatAll = false,
                repeatOne = false,
                shuffleEnabled = true
            )
        )

        // Empty or invalid index returns null
        assertNull(PlayerGestureMath.resolveSwipeNextIndex(0, 0, repeatAll = true, repeatOne = false, shuffleEnabled = true))
        assertNull(PlayerGestureMath.resolveSwipeNextIndex(2, 5, repeatAll = true, repeatOne = false, shuffleEnabled = false))
    }

    @Test
    fun resolveSwipePreviousIndex_prefersPreviousItemOverRewindThreshold() {
        // Always goes to currentIndex - 1 when queueIndex > 0, regardless of playback position
        assertEquals(1, PlayerGestureMath.resolveSwipePreviousIndex(queueSize = 3, currentIndex = 2, positionMs = 0L))
        assertEquals(1, PlayerGestureMath.resolveSwipePreviousIndex(queueSize = 3, currentIndex = 2, positionMs = 15_000L))

        // At queueIndex == 0: restarts current track only when positionMs > 4000ms
        assertEquals(0, PlayerGestureMath.resolveSwipePreviousIndex(queueSize = 3, currentIndex = 0, positionMs = 4_001L))
        assertNull(PlayerGestureMath.resolveSwipePreviousIndex(queueSize = 3, currentIndex = 0, positionMs = 4_000L))
        assertNull(PlayerGestureMath.resolveSwipePreviousIndex(queueSize = 3, currentIndex = 0, positionMs = 1_200L))

        // Empty queue or invalid index returns null
        assertNull(PlayerGestureMath.resolveSwipePreviousIndex(queueSize = 0, currentIndex = 0, positionMs = 9_000L))
        assertNull(PlayerGestureMath.resolveSwipePreviousIndex(queueSize = 2, currentIndex = -1, positionMs = 9_000L))
    }
}
