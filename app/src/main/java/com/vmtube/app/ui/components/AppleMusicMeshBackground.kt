package com.vmtube.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import com.vmtube.cast.protocol.CastAmbientMeshMath
import com.vmtube.cast.protocol.CastPaletteColors
import com.vmtube.cast.protocol.CastPaletteExtractor
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Animated multicolor ambient gradient backdrop inspired by Apple Music.
 * Frame phase advances inside [drawBehind] to avoid recomposing child layouts every frame.
 */
@Composable
fun AppleMusicMeshBackground(
    palette: CastPaletteColors,
    isPlaying: Boolean,
    isDarkMode: Boolean,
    baseBackground: Color,
    modifier: Modifier = Modifier
) {
    val meshArgbs = remember(palette) { CastPaletteExtractor.resolveMeshColors(palette) }
    val rawC0 = Color(meshArgbs[0].toInt())
    val rawC1 = Color(meshArgbs[1].toInt())
    val rawC2 = Color(meshArgbs[2].toInt())
    val rawC3 = Color(meshArgbs[3].toInt())

    val targetC0 = if (isDarkMode) rawC0 else lerp(rawC0, Color.White, 0.22f)
    val targetC1 = if (isDarkMode) rawC1 else lerp(rawC1, Color.White, 0.22f)
    val targetC2 = if (isDarkMode) rawC2 else lerp(rawC2, Color.White, 0.22f)
    val targetC3 = if (isDarkMode) rawC3 else lerp(rawC3, Color.White, 0.22f)

    val c0 by animateColorAsState(targetC0, animationSpec = tween(durationMillis = 950), label = "mesh_c0")
    val c1 by animateColorAsState(targetC1, animationSpec = tween(durationMillis = 950), label = "mesh_c1")
    val c2 by animateColorAsState(targetC2, animationSpec = tween(durationMillis = 950), label = "mesh_c2")
    val c3 by animateColorAsState(targetC3, animationSpec = tween(durationMillis = 950), label = "mesh_c3")

    val phaseState = remember { mutableFloatStateOf(0f) }
    val playingNow by rememberUpdatedState(isPlaying)

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nowNanos ->
                if (lastNanos != 0L) {
                    val dtSec = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val speed = if (playingNow) 1.0f else 0.24f
                    phaseState.floatValue = (phaseState.floatValue + dtSec * speed) % 628.31853f
                }
                lastNanos = nowNanos
            }
        }
    }

    val baseGradStart = if (isDarkMode) lerp(baseBackground, c0, 0.48f) else lerp(baseBackground, c0, 0.22f)
    val baseGradEnd = if (isDarkMode) lerp(baseBackground, c1, 0.38f) else lerp(baseBackground, c1, 0.16f)
    val blendBridge0 = lerp(c0, c2, 0.45f)
    val blendBridge1 = lerp(c1, c3, 0.45f)
    val blobColors = listOf(c0, c1, c2, c3, blendBridge0, blendBridge1)
    val peakAlphas = if (isDarkMode) {
        floatArrayOf(0.94f, 0.90f, 0.82f, 0.86f, 0.42f, 0.38f)
    } else {
        floatArrayOf(0.64f, 0.60f, 0.54f, 0.56f, 0.38f, 0.34f)
    }

    Box(
        modifier = modifier.drawBehind {
            val phase = phaseState.floatValue
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@drawBehind
            val maxDim = max(w, h)

            val angle = phase * 0.22f
            val dx = cos(angle) * w * 0.48f
            val dy = sin(angle) * h * 0.48f
            val mid = Offset(w * 0.5f, h * 0.5f)
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(baseGradStart, baseGradEnd),
                    start = Offset(mid.x - dx, mid.y - dy),
                    end = Offset(mid.x + dx, mid.y + dy)
                )
            )

            for (i in 0 until CastAmbientMeshMath.BLOB_COUNT) {
                val pose = CastAmbientMeshMath.computeBlobPose(i, phase)
                val cx = pose.centerXFraction * w
                val cy = pose.centerYFraction * h
                val radius = max(1f, pose.radiusFraction * maxDim)
                val col = blobColors[i]
                val peak = peakAlphas[i]
                withTransform({
                    translate(left = cx, top = cy)
                    rotate(degrees = pose.rotationDeg, pivot = Offset.Zero)
                    scale(scaleX = pose.scaleX, scaleY = pose.scaleY, pivot = Offset.Zero)
                }) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.00f to col.copy(alpha = peak),
                            0.36f to col.copy(alpha = peak * 0.86f),
                            0.66f to col.copy(alpha = peak * 0.38f),
                            0.88f to col.copy(alpha = peak * 0.09f),
                            1.00f to Color.Transparent,
                            center = Offset.Zero,
                            radius = radius
                        ),
                        radius = radius,
                        center = Offset.Zero,
                        blendMode = if (isDarkMode && i >= 4) BlendMode.Screen else BlendMode.SrcOver
                    )
                }
            }

            if (isDarkMode) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0.00f to Color.Black.copy(alpha = 0.08f),
                        0.52f to Color.Black.copy(alpha = 0.14f),
                        1.00f to Color.Black.copy(alpha = 0.30f)
                    )
                )
            } else {
                drawRect(
                    brush = Brush.verticalGradient(
                        0.00f to baseBackground.copy(alpha = 0.14f),
                        0.52f to baseBackground.copy(alpha = 0.18f),
                        1.00f to baseBackground.copy(alpha = 0.24f)
                    )
                )
            }
        }
    )
}
