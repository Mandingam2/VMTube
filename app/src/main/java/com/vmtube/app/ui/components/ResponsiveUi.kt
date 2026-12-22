package com.vmtube.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Snapshot of current container dimensions and accessibility font scale used
 * to keep phones, foldables, split-screen windows, and tablets legible without clipping.
 */
data class UiWindowMetrics(
    val widthDp: Float,
    val heightDp: Float,
    val fontScale: Float
) {
    val safeFontScale: Float get() = fontScale.coerceAtLeast(1f)
    val effectiveWidthDp: Float get() = widthDp / safeFontScale
    val effectiveHeightDp: Float get() = heightDp / safeFontScale

    val isUltraCompactWidth: Boolean get() = widthDp < 345f || effectiveWidthDp < 310f
    val isCompactWidth: Boolean get() = widthDp < 390f || effectiveWidthDp < 355f
    val isCompactHeight: Boolean get() = heightDp < 690f || effectiveHeightDp < 610f
    val isShortScrollHeight: Boolean get() = heightDp < 540f
    val isTabletWidth: Boolean get() = widthDp >= 600f

    val playerHorizontalPadding: Dp
        get() = when {
            isUltraCompactWidth -> 12.dp
            isCompactWidth -> 14.dp
            isTabletWidth -> 28.dp
            else -> 18.dp
        }

    val playerVerticalGap: Dp
        get() = if (isCompactHeight) 6.dp else 10.dp

    val playerMaxContentWidth: Dp
        get() = if (isTabletWidth) 560.dp else Dp.Unspecified
}

object ResponsiveLayoutMath {

    fun createMetrics(widthDp: Float, heightDp: Float, fontScale: Float): UiWindowMetrics {
        return UiWindowMetrics(
            widthDp = widthDp.coerceAtLeast(0f),
            heightDp = heightDp.coerceAtLeast(0f),
            fontScale = fontScale.coerceAtLeast(0.85f)
        )
    }

    fun computeArtworkSizeDp(
        availableWidthDp: Float,
        availableHeightDp: Float,
        isCompactHeight: Boolean
    ): Float {
        val maxCap = if (isCompactHeight) 248f else 310f
        val candidate = minOf(
            availableWidthDp * 0.78f,
            availableHeightDp * 0.88f,
            maxCap
        )
        return candidate.coerceAtLeast(112f)
    }

    fun computeCenteredSlotX(
        totalWidthPx: Int,
        leftWidthPx: Int,
        centerWidthPx: Int,
        rightWidthPx: Int,
        gapPx: Int
    ): Int {
        val minX = leftWidthPx + gapPx
        val maxX = (totalWidthPx - rightWidthPx - gapPx - centerWidthPx).coerceAtLeast(minX)
        val idealX = (totalWidthPx - centerWidthPx) / 2
        return idealX.coerceIn(minX, maxX)
    }
}

@Composable
fun CenteredTopBarRow(
    leading: @Composable () -> Unit,
    center: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    gap: Dp = 4.dp
) {
    Layout(
        content = {
            Box { leading() }
            Box { center() }
            Box { trailing() }
        },
        modifier = modifier
    ) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val left = measurables[0].measure(childConstraints)
        val right = measurables[2].measure(childConstraints)
        val gapPx = gap.roundToPx()
        val centerMaxWidth = if (constraints.hasBoundedWidth) {
            (constraints.maxWidth - left.width - right.width - gapPx * 2).coerceAtLeast(0)
        } else {
            constraints.maxWidth
        }
        val center = measurables[1].measure(childConstraints.copy(maxWidth = centerMaxWidth))
        val width = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            left.width + center.width + right.width + gapPx * 2
        }
        val height = maxOf(left.height, center.height, right.height, constraints.minHeight)
        layout(width, height) {
            left.placeRelative(0, (height - left.height) / 2)
            val centerX = ResponsiveLayoutMath.computeCenteredSlotX(
                totalWidthPx = width,
                leftWidthPx = left.width,
                centerWidthPx = center.width,
                rightWidthPx = right.width,
                gapPx = gapPx
            )
            center.placeRelative(centerX, (height - center.height) / 2)
            right.placeRelative((width - right.width).coerceAtLeast(0), (height - right.height) / 2)
        }
    }
}

@Composable
fun rememberUiWindowMetrics(
    overrideWidthDp: Float? = null,
    overrideHeightDp: Float? = null
): UiWindowMetrics {
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val widthDp = overrideWidthDp ?: config.screenWidthDp.toFloat()
    val heightDp = overrideHeightDp ?: config.screenHeightDp.toFloat()
    val fontScale = maxOf(config.fontScale, density.fontScale)
    return ResponsiveLayoutMath.createMetrics(
        widthDp = widthDp,
        heightDp = heightDp,
        fontScale = fontScale
    )
}
