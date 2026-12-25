@file:OptIn(UnstableApi::class)

package com.vmtube.tvreceiver.ui

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.vmtube.cast.protocol.CastAmbientMeshMath
import com.vmtube.cast.protocol.CastLyricsPayload
import com.vmtube.cast.protocol.CastPaletteColors
import com.vmtube.cast.protocol.CastPaletteExtractor
import com.vmtube.cast.protocol.CastTrackPayload
import com.vmtube.cast.protocol.CastTransitionMath
import com.vmtube.tvreceiver.BuildConfig
import com.vmtube.tvreceiver.R
import com.vmtube.tvreceiver.TvReceiverUiState
import com.vmtube.tvreceiver.TvUpdateParser
import com.vmtube.tvreceiver.TvUpdateStatus
import com.vmtube.tvreceiver.TvUpdateUiState
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@Composable
fun TvReceiverScreen(
    state: TvReceiverUiState,
    activeExoPlayer: ExoPlayer,
    updateState: TvUpdateUiState = TvUpdateUiState(),
    onCheckUpdates: () -> Unit = {},
    onDownloadAndInstall: () -> Unit = {},
    onCancelUpdate: () -> Unit = {}
) {
    val track = state.currentTrack
    if (state.isIdle || track == null) {
        TvIdleScreen(
            state = state,
            updateState = updateState,
            onCheckUpdates = onCheckUpdates,
            onDownloadAndInstall = onDownloadAndInstall,
            onCancelUpdate = onCancelUpdate
        )
    } else if (state.playbackMode == "VIDEO") {
        TvVideoStage(
            state = state,
            track = track,
            activeExoPlayer = activeExoPlayer
        )
    } else {
        TvMusicStage(
            state = state,
            track = track
        )
    }
}

@Composable
private fun TvIdleScreen(
    state: TvReceiverUiState,
    updateState: TvUpdateUiState,
    onCheckUpdates: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onCancelUpdate: () -> Unit
) {
    val bgBrush = Brush.radialGradient(
        colors = listOf(
            Color(0xFF2B121B),
            Color(0xFF130B0F),
            Color(0xFF070709)
        ),
        radius = 1200f
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_logo_foreground),
                contentDescription = "VMTube Cast",
                modifier = Modifier.size(84.dp)
            )
            Text(
                text = "VMTube Cast",
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Prêt à recevoir depuis VMTube sur votre téléphone",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 16.sp
            )
            Surface(
                color = Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.border(
                    1.dp,
                    Color.White.copy(alpha = 0.16f),
                    RoundedCornerShape(16.dp)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cast,
                        contentDescription = null,
                        tint = Color(0xFFE63946),
                        modifier = Modifier.size(20.dp)
                    )
                    val addrLabel = if (state.localIpAddress.isNotBlank()) {
                        "${state.deviceName}  •  ${state.localIpAddress}:${state.port}"
                    } else {
                        state.deviceName
                    }
                    Text(
                        text = addrLabel,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            TvUpdatePanel(
                updateState = updateState,
                onCheckUpdates = onCheckUpdates,
                onDownloadAndInstall = onDownloadAndInstall,
                onCancelUpdate = onCancelUpdate
            )
        }
    }
}

@Composable
private fun TvUpdatePanel(
    updateState: TvUpdateUiState,
    onCheckUpdates: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onCancelUpdate: () -> Unit
) {
    val primaryFocusRequester = remember { FocusRequester() }
    val installedVersion = TvUpdateParser.normalizeInstalledVersion(BuildConfig.VERSION_NAME)
    val update = updateState.availableUpdate

    LaunchedEffect(updateState.status) {
        if (updateState.status != TvUpdateStatus.CHECKING) {
            runCatching { primaryFocusRequester.requestFocus() }
        }
    }

    val statusText: String
    val statusColor: Color
    when (updateState.status) {
        TvUpdateStatus.IDLE -> {
            statusText = "Mises à jour TV"
            statusColor = Color.White.copy(alpha = 0.72f)
        }
        TvUpdateStatus.CHECKING -> {
            statusText = "Vérification en cours..."
            statusColor = Color.White.copy(alpha = 0.85f)
        }
        TvUpdateStatus.UP_TO_DATE -> {
            statusText = "À jour"
            statusColor = Color(0xFF4ADE80)
        }
        TvUpdateStatus.UPDATE_AVAILABLE -> {
            statusText = "Mise à jour v${update?.versionName.orEmpty()} disponible"
            statusColor = Color(0xFFFB7185)
        }
        TvUpdateStatus.DOWNLOADING -> {
            val pct = (updateState.downloadProgress * 100f).toInt().coerceIn(0, 100)
            statusText = "Téléchargement... $pct %"
            statusColor = Color(0xFFFBBF24)
        }
        TvUpdateStatus.VERIFYING -> {
            statusText = "Vérification de l'intégrité SHA-256..."
            statusColor = Color(0xFFFBBF24)
        }
        TvUpdateStatus.READY_TO_INSTALL -> {
            statusText = "Mise à jour prête à installer"
            statusColor = Color(0xFF4ADE80)
        }
        TvUpdateStatus.ERROR -> {
            statusText = "Échec de mise à jour"
            statusColor = Color(0xFFF87171)
        }
    }

    Surface(
        color = Color.White.copy(alpha = 0.08f),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .widthIn(min = 420.dp, max = 620.dp)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val versionBadge = if (BuildConfig.DEBUG) {
                    "VMTube Cast v$installedVersion (debug)"
                } else {
                    "VMTube Cast v$installedVersion"
                }
                Text(
                    text = versionBadge,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val statusIcon = when (updateState.status) {
                        TvUpdateStatus.UP_TO_DATE,
                        TvUpdateStatus.READY_TO_INSTALL -> Icons.Rounded.CheckCircle
                        TvUpdateStatus.UPDATE_AVAILABLE -> Icons.Rounded.SystemUpdate
                        TvUpdateStatus.ERROR -> Icons.Rounded.ErrorOutline
                        else -> null
                    }
                    if (statusIcon != null) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = statusText,
                        color = statusColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (updateState.status == TvUpdateStatus.UPDATE_AVAILABLE &&
                update != null &&
                update.changelog.isNotBlank()
            ) {
                Text(
                    text = update.changelog,
                    color = Color.White.copy(alpha = 0.74f),
                    fontSize = 13.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            if (updateState.status == TvUpdateStatus.DOWNLOADING ||
                updateState.status == TvUpdateStatus.VERIFYING
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (updateState.status == TvUpdateStatus.VERIFYING || updateState.totalBytes <= 0L) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50)),
                            color = Color(0xFFE63946),
                            trackColor = Color.White.copy(alpha = 0.16f)
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { updateState.downloadProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50)),
                            color = Color(0xFFE63946),
                            trackColor = Color.White.copy(alpha = 0.16f)
                        )
                    }
                    if (updateState.totalBytes > 0L) {
                        Text(
                            text = "${formatTvMb(updateState.downloadedBytes)} / ${formatTvMb(updateState.totalBytes)}",
                            color = Color.White.copy(alpha = 0.74f),
                            fontSize = 12.sp
                        )
                    }
                }
            }

            if (updateState.needsInstallPermission) {
                Text(
                    text = "Autorisez « Sources inconnues » pour VMTube Cast dans les paramètres TV puis revenez.",
                    color = Color(0xFFFBBF24),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            if (updateState.status == TvUpdateStatus.ERROR && !updateState.errorMessage.isNullOrBlank()) {
                Text(
                    text = updateState.errorMessage,
                    color = Color(0xFFFCA5A5),
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (updateState.status) {
                    TvUpdateStatus.IDLE,
                    TvUpdateStatus.UP_TO_DATE -> {
                        TvFocusActionButton(
                            label = "Vérifier les mises à jour",
                            icon = Icons.Rounded.Refresh,
                            primary = true,
                            focusRequester = primaryFocusRequester,
                            onClick = onCheckUpdates
                        )
                    }
                    TvUpdateStatus.CHECKING -> {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFFE63946)
                            )
                            Text(
                                text = "Recherche...",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    TvUpdateStatus.UPDATE_AVAILABLE -> {
                        val verLabel = update?.versionName.orEmpty()
                        TvFocusActionButton(
                            label = "Télécharger v$verLabel",
                            icon = Icons.Rounded.Download,
                            primary = true,
                            focusRequester = primaryFocusRequester,
                            onClick = onDownloadAndInstall
                        )
                        TvFocusActionButton(
                            label = "Revérifier",
                            icon = Icons.Rounded.Refresh,
                            primary = false,
                            onClick = onCheckUpdates
                        )
                    }
                    TvUpdateStatus.DOWNLOADING,
                    TvUpdateStatus.VERIFYING -> {
                        TvFocusActionButton(
                            label = "Annuler",
                            icon = Icons.Rounded.Close,
                            primary = true,
                            focusRequester = primaryFocusRequester,
                            onClick = onCancelUpdate
                        )
                    }
                    TvUpdateStatus.READY_TO_INSTALL -> {
                        val installLabel = if (updateState.needsInstallPermission) {
                            "Autoriser et installer"
                        } else {
                            "Installer maintenant"
                        }
                        TvFocusActionButton(
                            label = installLabel,
                            icon = Icons.Rounded.SystemUpdate,
                            primary = true,
                            focusRequester = primaryFocusRequester,
                            onClick = onDownloadAndInstall
                        )
                        TvFocusActionButton(
                            label = "Revérifier",
                            icon = Icons.Rounded.Refresh,
                            primary = false,
                            onClick = onCheckUpdates
                        )
                    }
                    TvUpdateStatus.ERROR -> {
                        if (update != null) {
                            TvFocusActionButton(
                                label = "Réessayer le téléchargement",
                                icon = Icons.Rounded.Download,
                                primary = true,
                                focusRequester = primaryFocusRequester,
                                onClick = onDownloadAndInstall
                            )
                            TvFocusActionButton(
                                label = "Revérifier",
                                icon = Icons.Rounded.Refresh,
                                primary = false,
                                onClick = onCheckUpdates
                            )
                        } else {
                            TvFocusActionButton(
                                label = "Réessayer",
                                icon = Icons.Rounded.Refresh,
                                primary = true,
                                focusRequester = primaryFocusRequester,
                                onClick = onCheckUpdates
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvFocusActionButton(
    label: String,
    icon: ImageVector,
    primary: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "tv_btn_scale"
    )
    val bgColor = when {
        primary && isFocused -> Color(0xFFFF4D5A)
        primary -> Color(0xFFE63946)
        isFocused -> Color.White.copy(alpha = 0.24f)
        else -> Color.White.copy(alpha = 0.12f)
    }
    val borderStroke = if (isFocused) {
        BorderStroke(2.dp, Color.White)
    } else {
        BorderStroke(1.dp, Color.White.copy(alpha = if (primary) 0.28f else 0.20f))
    }

    val focusModifier = if (focusRequester != null) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }

    Surface(
        onClick = onClick,
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        border = borderStroke,
        modifier = focusModifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { isFocused = it.isFocused }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

private fun formatTvMb(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.FRANCE, "%.1f Mo", mb)
}

@Composable
private fun TvAppleMusicMeshBackground(
    palette: CastPaletteColors,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val meshArgbs = remember(palette) { CastPaletteExtractor.resolveMeshColors(palette) }
    val c0 by animateColorAsState(Color(meshArgbs[0].toInt()), animationSpec = tween(durationMillis = 950), label = "tv_mesh_0")
    val c1 by animateColorAsState(Color(meshArgbs[1].toInt()), animationSpec = tween(durationMillis = 950), label = "tv_mesh_1")
    val c2 by animateColorAsState(Color(meshArgbs[2].toInt()), animationSpec = tween(durationMillis = 950), label = "tv_mesh_2")
    val c3 by animateColorAsState(Color(meshArgbs[3].toInt()), animationSpec = tween(durationMillis = 950), label = "tv_mesh_3")
    val bgEnd by animateColorAsState(Color(palette.bgEndArgb.toInt()), animationSpec = tween(durationMillis = 950), label = "tv_mesh_end")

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

    val baseDark0 = lerp(bgEnd, c0, 0.54f)
    val baseDark1 = lerp(bgEnd, c1, 0.44f)
    val blendBridge0 = lerp(c0, c2, 0.45f)
    val blendBridge1 = lerp(c1, c3, 0.45f)
    val blobColors = listOf(c0, c1, c2, c3, blendBridge0, blendBridge1)
    val peakAlphas = floatArrayOf(0.95f, 0.92f, 0.84f, 0.88f, 0.44f, 0.40f)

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
                    colors = listOf(baseDark0, baseDark1),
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
                        blendMode = if (i >= 4) BlendMode.Screen else BlendMode.SrcOver
                    )
                }
            }

            drawRect(
                brush = Brush.verticalGradient(
                    0.00f to Color.Black.copy(alpha = 0.06f),
                    0.50f to Color.Black.copy(alpha = 0.10f),
                    1.00f to Color.Black.copy(alpha = 0.26f)
                )
            )
        }
    )
}

@Composable
private fun TvMusicStage(
    state: TvReceiverUiState,
    track: CastTrackPayload
) {
    val accent by animateColorAsState(
        targetValue = Color(state.palette.accentArgb.toInt()),
        animationSpec = tween(durationMillis = 850),
        label = "tv_accent"
    )

    val lyricsLines = state.lyrics?.lines.orEmpty()
    val hasDisplayableLyrics = state.showLyricsOnTv && lyricsLines.isNotEmpty()

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {
        val screenWidth = maxWidth
        val screenHeight = maxHeight

        TvAppleMusicMeshBackground(
            palette = state.palette,
            isPlaying = state.isPlaying,
            modifier = Modifier.fillMaxSize()
        )

        // Top-right discrete "À suivre" pill
        TvUpNextPill(
            visible = state.showUpNextBadge && !state.upNextTitle.isNullOrBlank(),
            title = state.upNextTitle.orEmpty(),
            author = state.upNextAuthor.orEmpty(),
            artworkUrl = state.upNextArtworkUrl.orEmpty(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 32.dp, end = 48.dp)
        )

        AnimatedContent(
            targetState = hasDisplayableLyrics,
            transitionSpec = {
                fadeIn(tween(320)) togetherWith fadeOut(tween(240))
            },
            label = "tv_music_layout",
            modifier = Modifier.fillMaxSize()
        ) { withLyrics ->
            if (withLyrics) {
                val leftColWidth = (screenWidth * 0.32f).coerceIn(248.dp, 340.dp)
                val coverSize = (screenHeight * 0.44f)
                    .coerceIn(196.dp, 268.dp)
                    .coerceAtMost(leftColWidth)

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 52.dp, vertical = 34.dp),
                    horizontalArrangement = Arrangement.spacedBy(48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.width(leftColWidth),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.Start
                    ) {
                        TvArtworkCard(
                            artworkUrl = track.artworkUrl,
                            title = track.title,
                            size = coverSize,
                            accent = accent,
                            cornerRadius = 22.dp
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            text = track.title,
                            color = Color.White,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 26.sp,
                            textAlign = TextAlign.Start,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (track.author.isNotBlank()) {
                            Text(
                                text = track.author,
                                color = Color.White.copy(alpha = 0.86f),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Start,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        track.album?.takeIf { it.isNotBlank() }?.let { albumName ->
                            Text(
                                text = albumName,
                                color = Color.White.copy(alpha = 0.64f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Normal,
                                textAlign = TextAlign.Start,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        TvPlaybackProgressBlock(
                            state = state,
                            accent = accent,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        state.lyrics?.let { lyr ->
                            TvLyricsColumn(
                                trackId = track.trackId,
                                lyrics = lyr,
                                activeIndex = state.activeLyricIndex,
                                showRomaji = state.showRomaji,
                                accent = accent
                            )
                        }
                    }
                }
            } else {
                val coverSize = (screenHeight * 0.56f).coerceIn(260.dp, 320.dp)
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 52.dp, end = 52.dp, top = 42.dp, bottom = 118.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TvArtworkCard(
                            artworkUrl = track.artworkUrl,
                            title = track.title,
                            size = coverSize,
                            accent = accent,
                            cornerRadius = 26.dp
                        )
                    }

                    TvPlaybackProgressBlock(
                        state = state,
                        accent = accent,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 52.dp, bottom = 36.dp)
                            .widthIn(min = 260.dp, max = 380.dp)
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 52.dp, bottom = 34.dp)
                            .widthIn(max = 540.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = track.title,
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.End,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (track.author.isNotBlank()) {
                            Text(
                                text = track.author,
                                color = Color.White.copy(alpha = 0.86f),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        track.album?.takeIf { it.isNotBlank() }?.let { albumName ->
                            Text(
                                text = albumName,
                                color = Color.White.copy(alpha = 0.64f),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Normal,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvArtworkCard(
    artworkUrl: String,
    title: String,
    size: Dp,
    accent: Color,
    cornerRadius: Dp = 26.dp
) {
    val shape = RoundedCornerShape(cornerRadius)
    AnimatedContent(
        targetState = artworkUrl,
        transitionSpec = {
            (fadeIn(tween(340)) + slideInHorizontally(tween(340)) { it / 8 }) togetherWith
                (fadeOut(tween(240)) + slideOutHorizontally(tween(240)) { -it / 8 })
        },
        label = "tv_music_cover"
    ) { artUrl ->
        Surface(
            shape = shape,
            color = Color.Black.copy(alpha = 0.35f),
            modifier = Modifier
                .size(size)
                .shadow(22.dp, shape)
                .clip(shape)
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.14f),
                    shape = shape
                )
        ) {
            if (artUrl.isNotBlank()) {
                AsyncImage(
                    model = artUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(84.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvPlaybackProgressBlock(
    state: TvReceiverUiState,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.isBuffering) {
                CircularProgressIndicator(
                    color = accent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(18.dp)
                )
            } else if (!state.isPlaying) {
                Surface(
                    color = Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "En pause",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Text(
                text = "${formatTvTime(state.positionMs)} / ${formatTvTime(state.durationMs)}",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }
        TvProgressBar(
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            accent = accent
        )
    }
}

@Composable
private fun TvLyricsColumn(
    trackId: String,
    lyrics: CastLyricsPayload,
    activeIndex: Int,
    showRomaji: Boolean,
    accent: Color
) {
    val listState = rememberLazyListState()
    var lastScrolledLyricsKey by remember { mutableStateOf<Any?>(null) }
    val isPlain = lyrics.syncType.equals("PLAIN", ignoreCase = true) ||
        (lyrics.lines.size > 1 && lyrics.lines.all { it.startMs <= 0L })
    val firstLineText = lyrics.lines.firstOrNull()?.text
    val lyricsKey = remember(
        trackId,
        lyrics.mediaId,
        lyrics.source,
        lyrics.syncType,
        lyrics.lines.size,
        firstLineText
    ) {
        listOf(
            trackId,
            lyrics.mediaId,
            lyrics.source,
            lyrics.syncType,
            lyrics.lines.size,
            firstLineText
        )
    }

    LaunchedEffect(lyricsKey, activeIndex) {
        val lyricsChanged = lastScrolledLyricsKey != lyricsKey
        lastScrolledLyricsKey = lyricsKey
        val target = CastTransitionMath.computeLyricScrollTargetIndex(activeIndex, isPlain)
        runCatching {
            if (isPlain) {
                if (lyricsChanged) listState.scrollToItem(0)
            } else if (lyricsChanged) {
                listState.scrollToItem(target)
            } else {
                listState.animateScrollToItem(target)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (lyrics.source.isNotBlank()) {
            Surface(
                color = Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(50),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Text(
                    text = lyrics.source,
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 36.dp, bottom = 52.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.11f to Color.Black,
                            0.86f to Color.Black,
                            1.00f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            itemsIndexed(lyrics.lines) { idx, line ->
                val isActive = !isPlain && idx == activeIndex
                val isPast = !isPlain && activeIndex >= 0 && idx < activeIndex
                val mainAlpha = when {
                    isPlain -> 0.90f
                    isActive -> 1.0f
                    isPast -> 0.42f
                    else -> 0.56f
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = line.text,
                        color = Color.White.copy(alpha = mainAlpha),
                        fontSize = if (isActive) 28.sp else 21.sp,
                        fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                        lineHeight = if (isActive) 34.sp else 26.sp
                    )
                    if (showRomaji && !line.romaji.isNullOrBlank()) {
                        Text(
                            text = line.romaji.orEmpty(),
                            color = if (isActive) accent.copy(alpha = 0.95f) else Color.White.copy(alpha = mainAlpha * 0.82f),
                            fontSize = if (isActive) 18.sp else 15.sp,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvVideoStage(
    state: TvReceiverUiState,
    track: CastTrackPayload,
    activeExoPlayer: ExoPlayer
) {
    var hudVisible by remember { mutableStateOf(true) }
    LaunchedEffect(track.trackId, state.playbackMode, state.isPlaying, state.hudTriggerTick) {
        hudVisible = true
        if (state.isPlaying) {
            delay(4_000L)
            hudVisible = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        key(state.videoSessionKey) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        player = activeExoPlayer
                    }
                },
                update = { view ->
                    if (view.player !== activeExoPlayer) {
                        runCatching { view.player = activeExoPlayer }
                    }
                },
                onRelease = { view ->
                    runCatching { view.player = null }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Centered bottom TV-readable subtitles overlay
        val subText = state.currentSubtitleText
        if (state.subtitlesEnabled && !subText.isNullOrBlank()) {
            Surface(
                color = Color.Black.copy(alpha = 0.74f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 64.dp, vertical = if (hudVisible) 114.dp else 44.dp)
            ) {
                Text(
                    text = subText,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    lineHeight = 30.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }
        }

        // Top-right "À suivre" pill
        TvUpNextPill(
            visible = state.showUpNextBadge && !state.upNextTitle.isNullOrBlank(),
            title = state.upNextTitle.orEmpty(),
            author = state.upNextAuthor.orEmpty(),
            artworkUrl = state.upNextArtworkUrl.orEmpty(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 28.dp, end = 40.dp)
        )

        // Minimal auto-hiding video HUD
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(380)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                        )
                    )
                    .padding(horizontal = 48.dp, vertical = 28.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (track.author.isNotBlank()) {
                                Text(
                                    text = track.author,
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "${formatTvTime(state.positionMs)} / ${formatTvTime(state.durationMs)}",
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    TvProgressBar(
                        positionMs = state.positionMs,
                        durationMs = state.durationMs,
                        accent = Color(state.palette.accentArgb.toInt())
                    )
                }
            }
        }
    }
}

@Composable
private fun TvUpNextPill(
    visible: Boolean,
    title: String,
    author: String,
    artworkUrl: String,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(300)),
        exit = fadeOut(tween(300)),
        modifier = modifier
    ) {
        Surface(
            color = Color.Black.copy(alpha = 0.68f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (artworkUrl.isNotBlank()) {
                    AsyncImage(
                        model = artworkUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                }
                Column(modifier = Modifier.widthIn(max = 260.dp)) {
                    Text(
                        text = "À suivre",
                        color = Color.White.copy(alpha = 0.68f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (author.isNotBlank()) {
                        Text(
                            text = author,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvProgressBar(
    positionMs: Long,
    durationMs: Long,
    accent: Color
) {
    val fraction = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.18f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(accent)
        )
    }
}

private fun formatTvTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
