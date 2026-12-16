package com.vmtube.app.core.util

/**
 * Pure gesture thresholds, rubber-band resistance, fling snap logic, and sliding indicator
 * geometry used by MiniPlayerBar, FullPlayerSheet, CustomVideoPlayer, and AnimatedNavigationBar.
 */
object PlayerGestureMath {

    const val DEFAULT_SKIP_THRESHOLD_FRACTION = 0.25f
    const val DEFAULT_MIN_SKIP_THRESHOLD_PX = 96f
    const val VERTICAL_FLING_VELOCITY_THRESHOLD_PX_S = 650f

    fun computeHorizontalThresholdPx(
        containerWidthPx: Float,
        thresholdFraction: Float = DEFAULT_SKIP_THRESHOLD_FRACTION,
        minThresholdPx: Float = DEFAULT_MIN_SKIP_THRESHOLD_PX
    ): Float {
        if (containerWidthPx <= 0f) return minThresholdPx
        val raw = (containerWidthPx * thresholdFraction).coerceAtLeast(minThresholdPx)
        return raw.coerceAtMost(containerWidthPx * 0.45f)
    }

    fun applyHorizontalRubberBand(
        rawOffsetX: Float,
        canSkipNext: Boolean,
        canSkipPrevious: Boolean,
        maxDragPx: Float
    ): Float {
        if (maxDragPx <= 0f || rawOffsetX == 0f) return 0f
        val allowed = if (rawOffsetX < 0f) canSkipNext else canSkipPrevious
        return if (allowed) {
            rawOffsetX.coerceIn(-maxDragPx, maxDragPx)
        } else {
            val dampedLimit = maxDragPx * 0.28f
            (rawOffsetX * 0.22f).coerceIn(-dampedLimit, dampedLimit)
        }
    }

    /**
     * Evaluates a completed horizontal swipe on pointer release:
     * returns `+1` for next, `-1` for previous, or `0` if below threshold / pulled back / blocked.
     */
    fun evaluateHorizontalSkipRelease(
        offsetX: Float,
        containerWidthPx: Float,
        canSkipNext: Boolean,
        canSkipPrevious: Boolean,
        thresholdFraction: Float = DEFAULT_SKIP_THRESHOLD_FRACTION,
        minThresholdPx: Float = DEFAULT_MIN_SKIP_THRESHOLD_PX
    ): Int {
        val threshold = computeHorizontalThresholdPx(containerWidthPx, thresholdFraction, minThresholdPx)
        return when {
            offsetX <= -threshold && canSkipNext -> 1
            offsetX >= threshold && canSkipPrevious -> -1
            else -> 0
        }
    }

    fun shouldExpandAfterVerticalDrag(
        progress: Float,
        velocityY: Float,
        startedExpanded: Boolean
    ): Boolean {
        val clamped = progress.coerceIn(0f, 1f)
        return if (!startedExpanded) {
            velocityY < -VERTICAL_FLING_VELOCITY_THRESHOLD_PX_S ||
                (velocityY <= VERTICAL_FLING_VELOCITY_THRESHOLD_PX_S && clamped >= 0.22f)
        } else {
            !(velocityY > VERTICAL_FLING_VELOCITY_THRESHOLD_PX_S ||
                (velocityY >= -VERTICAL_FLING_VELOCITY_THRESHOLD_PX_S && clamped <= 0.78f))
        }
    }

    fun computeSlidingIndicatorOffsetPx(
        selectedIndex: Int,
        itemCount: Int,
        totalWidthPx: Float
    ): Float {
        if (itemCount <= 0 || totalWidthPx <= 0f) return 0f
        val clampedIndex = selectedIndex.coerceIn(0, itemCount - 1)
        return (totalWidthPx / itemCount.toFloat()) * clampedIndex
    }

    fun resolveSwipeNextIndex(
        queueSize: Int,
        currentIndex: Int,
        repeatAll: Boolean,
        repeatOne: Boolean,
        shuffleEnabled: Boolean
    ): Int? {
        if (queueSize <= 0 || currentIndex !in 0 until queueSize || repeatOne) return null
        if (currentIndex + 1 < queueSize) return currentIndex + 1
        if (repeatAll) return 0
        if (shuffleEnabled && queueSize > 1) return if (currentIndex > 0) 0 else 1
        return null
    }

    fun resolveSwipePreviousIndex(
        queueSize: Int,
        currentIndex: Int,
        positionMs: Long
    ): Int? {
        if (queueSize <= 0 || currentIndex !in 0 until queueSize) return null
        if (currentIndex > 0) return currentIndex - 1
        if (positionMs > 4000L) return currentIndex
        return null
    }
}
