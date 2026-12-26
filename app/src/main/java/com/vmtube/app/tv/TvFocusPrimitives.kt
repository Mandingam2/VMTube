@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.vmtube.app.tv

import android.view.KeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vmtube.app.R
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.ui.theme.YouTubeRed

@Composable
fun TvLogoHeader(
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.vmtube_logo_mark),
            contentDescription = "VMTube",
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
        )
        Text(
            text = "VMTube",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
fun TvFocusableButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    selectedColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    selectedContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    shape: Shape = RoundedCornerShape(14.dp),
    content: @Composable RowScope.() -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "tv_btn_scale")
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> containerColor.copy(alpha = 0.45f)
            selected -> selectedColor
            focused -> MaterialTheme.colorScheme.surfaceContainerHighest
            else -> containerColor
        },
        label = "tv_btn_bg"
    )
    val fg = when {
        !enabled -> contentColor.copy(alpha = 0.45f)
        selected -> selectedContentColor
        else -> contentColor
    }
    val border = if (focused) {
        BorderStroke(2.5.dp, Color.White)
    } else if (selected) {
        BorderStroke(1.5.dp, selectedColor.copy(alpha = 0.65f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    }

    Surface(
        color = bg,
        contentColor = fg,
        shape = shape,
        border = border,
        modifier = modifier
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
}

@Composable
fun TvFocusableIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    selected: Boolean = false,
    prominent: Boolean = false,
    containerColor: Color = Color.White.copy(alpha = 0.14f),
    selectedColor: Color = MaterialTheme.colorScheme.primary
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.1f else 1f, label = "tv_icon_scale")
    val bg by animateColorAsState(
        targetValue = when {
            prominent && focused -> Color.White
            prominent -> MaterialTheme.colorScheme.primary
            selected -> selectedColor
            focused -> Color.White.copy(alpha = 0.30f)
            else -> containerColor
        },
        label = "tv_icon_bg"
    )
    val tint = when {
        prominent && focused -> Color.Black
        prominent -> MaterialTheme.colorScheme.onPrimary
        selected -> MaterialTheme.colorScheme.onPrimary
        else -> Color.White
    }
    Surface(
        color = bg,
        shape = CircleShape,
        border = if (focused) BorderStroke(2.5.dp, Color.White) else null,
        modifier = modifier
            .size(size)
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun TvFocusableCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(14.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    content: @Composable () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, label = "tv_card_scale")
    val border = if (focused) {
        BorderStroke(3.dp, Color.White)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
    }

    Surface(
        color = containerColor,
        shape = shape,
        border = border,
        modifier = modifier
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { ev ->
                if (onLongClick != null &&
                    ev.nativeKeyEvent.action == KeyEvent.ACTION_UP &&
                    ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_MENU
                ) {
                    onLongClick()
                    true
                } else {
                    false
                }
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        content()
    }
}

@Composable
fun TvMediaCard(
    item: MediaItem,
    watchProgress: VideoWatchProgress? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    forceSquare: Boolean? = null
) {
    val isSquare = forceSquare ?: (item.contentMode == ContentMode.YOUTUBE_MUSIC && !item.isPlaylist)
    val cardWidth = if (isSquare) 182.dp else 264.dp
    val thumbHeight = if (isSquare) 182.dp else 148.dp

    val progressFraction = remember(watchProgress, item.durationSeconds) {
        val wp = watchProgress ?: return@remember 0f
        if (wp.completed) return@remember 1f
        val dur = wp.durationMs.takeIf { it > 0L }
            ?: item.durationSeconds?.let { it * 1000L }
            ?: 0L
        if (dur <= 0L) 0f else (wp.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    }

    Column(
        modifier = modifier.width(cardWidth),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TvFocusableCard(
            onClick = onClick,
            onLongClick = onLongClick,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(thumbHeight)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.45f))
                            )
                        )
                )
                val badge = when {
                    item.isPlaylist -> "PLAYLIST"
                    item.durationText.isNotBlank() -> item.durationText
                    else -> ""
                }
                if (badge.isNotBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (progressFraction > 0.02f && !item.isPlaylist) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(Color.White.copy(alpha = 0.30f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction)
                                .height(4.dp)
                                .background(YouTubeRed)
                        )
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground
            )
            val subtitle = listOfNotNull(
                item.author.takeIf { it.isNotBlank() },
                item.album?.takeIf { it.isNotBlank() } ?: item.viewsText.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
