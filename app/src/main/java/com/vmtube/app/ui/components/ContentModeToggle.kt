package com.vmtube.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.ui.theme.LocalThemePalette
import kotlin.math.roundToInt

@Composable
fun ContentModeToggle(
    mode: ContentMode,
    onModeChange: (ContentMode) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val strings = LocalAppStrings.current
    val density = LocalDensity.current
    val palette = LocalThemePalette.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val metrics = rememberUiWindowMetrics()
    val ultraCompactPill = compact && metrics.isUltraCompactWidth

    val ytColor = if (isDark) palette.primaryYouTubeDark else palette.primaryYouTubeLight
    val ytmColor = if (isDark) palette.primaryMusicDark else palette.primaryMusicLight
    val activeContentColor = if (isDark) palette.onPrimaryDark else palette.onPrimaryLight

    var ytWidthPx by remember { mutableFloatStateOf(0f) }
    var ytmWidthPx by remember { mutableFloatStateOf(0f) }
    var pillHeightPx by remember { mutableFloatStateOf(0f) }

    val gapPx = with(density) { 2.dp.toPx() }
    val targetOffsetPx = if (mode == ContentMode.YOUTUBE) 0f else ytWidthPx + gapPx
    val targetWidthPx = if (mode == ContentMode.YOUTUBE) ytWidthPx else ytmWidthPx

    val indicatorOffsetPx by animateFloatAsState(
        targetValue = targetOffsetPx,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "modePillOffset"
    )
    val indicatorWidthPx by animateFloatAsState(
        targetValue = targetWidthPx,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "modePillWidth"
    )
    val indicatorColor by animateColorAsState(
        targetValue = if (mode == ContentMode.YOUTUBE) ytColor else ytmColor,
        animationSpec = tween(durationMillis = 240),
        label = "modePillColor"
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 2.dp
    ) {
        Box(modifier = Modifier.padding(if (compact) 2.dp else 3.dp)) {
            if (ytWidthPx > 0f && ytmWidthPx > 0f && pillHeightPx > 0f) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(indicatorOffsetPx.roundToInt(), 0) }
                        .width(with(density) { indicatorWidthPx.toDp() })
                        .height(with(density) { pillHeightPx.toDp() })
                        .clip(RoundedCornerShape(50))
                        .background(indicatorColor)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ModePillSegment(
                    label = strings.modeYouTube,
                    icon = Icons.Rounded.PlayCircle,
                    selected = mode == ContentMode.YOUTUBE,
                    fallbackSelectedBg = if (ytWidthPx <= 0f) ytColor else Color.Transparent,
                    activeContentColor = activeContentColor,
                    compact = compact,
                    ultraCompact = ultraCompactPill,
                    onClick = { onModeChange(ContentMode.YOUTUBE) },
                    modifier = Modifier.onSizeChanged { sz ->
                        ytWidthPx = sz.width.toFloat()
                        if (sz.height > 0) pillHeightPx = sz.height.toFloat()
                    }
                )
                ModePillSegment(
                    label = strings.modeYouTubeMusic,
                    icon = Icons.Rounded.MusicNote,
                    selected = mode == ContentMode.YOUTUBE_MUSIC,
                    fallbackSelectedBg = if (ytmWidthPx <= 0f) ytmColor else Color.Transparent,
                    activeContentColor = activeContentColor,
                    compact = compact,
                    ultraCompact = ultraCompactPill,
                    onClick = { onModeChange(ContentMode.YOUTUBE_MUSIC) },
                    modifier = Modifier.onSizeChanged { sz ->
                        ytmWidthPx = sz.width.toFloat()
                        if (sz.height > 0) pillHeightPx = sz.height.toFloat()
                    }
                )
            }
        }
    }
}

@Composable
private fun ModePillSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    fallbackSelectedBg: Color,
    activeContentColor: Color,
    compact: Boolean = false,
    ultraCompact: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor by animateColorAsState(
        targetValue = if (selected) activeContentColor else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 200),
        label = "modePillFg"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) fallbackSelectedBg else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(
                horizontal = when {
                    ultraCompact -> 7.dp
                    compact -> 7.dp
                    else -> 12.dp
                },
                vertical = if (compact) 5.dp else 6.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (ultraCompact) 0.dp else if (compact) 3.dp else 5.dp)
    ) {
        if (!ultraCompact) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(if (compact) 14.dp else 16.dp)
            )
        }
        Text(
            text = label,
            color = contentColor,
            style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}
