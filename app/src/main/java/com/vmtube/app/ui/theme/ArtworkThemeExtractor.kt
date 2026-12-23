package com.vmtube.app.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import com.vmtube.app.core.model.AppColorTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

object ArtworkThemeExtractor {

    private const val HUE_BUCKETS = 36
    private const val MAX_CACHE_SIZE = 32

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, ColorThemePalette>(MAX_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ColorThemePalette>?): Boolean =
            size > MAX_CACHE_SIZE
    }

    fun getCached(url: String?): ColorThemePalette? {
        if (url.isNullOrBlank()) return null
        synchronized(cacheLock) {
            return cache[url]
        }
    }

    fun putCached(url: String?, palette: ColorThemePalette) {
        if (url.isNullOrBlank()) return
        synchronized(cacheLock) {
            cache[url] = palette
        }
    }

    fun extractPaletteFromBytes(
        bytes: ByteArray,
        fallback: ColorThemePalette = paletteFor(AppColorTheme.CRIMSON_PULSE)
    ): ColorThemePalette? {
        if (bytes.isEmpty()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            val maxDim = max(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > 96) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: return@runCatching null
            try {
                val targetW = decoded.width.coerceAtMost(48).coerceAtLeast(1)
                val targetH = decoded.height.coerceAtMost(48).coerceAtLeast(1)
                val scaled = if (decoded.width != targetW || decoded.height != targetH) {
                    Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                } else {
                    decoded
                }
                try {
                    val pixels = IntArray(targetW * targetH)
                    scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                    extractPaletteFromPixels(pixels, targetW, targetH, fallback)
                } finally {
                    if (scaled !== decoded) {
                        scaled.recycle()
                    }
                }
            } finally {
                decoded.recycle()
            }
        }.getOrNull()
    }

    fun extractPaletteFromPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        fallback: ColorThemePalette = paletteFor(AppColorTheme.CRIMSON_PULSE)
    ): ColorThemePalette {
        if (pixels.isEmpty() || width <= 0 || height <= 0) return fallback

        val weights = DoubleArray(HUE_BUCKETS)
        val sumCos = DoubleArray(HUE_BUCKETS)
        val sumSin = DoubleArray(HUE_BUCKETS)
        val sumSat = DoubleArray(HUE_BUCKETS)
        val sumVal = DoubleArray(HUE_BUCKETS)

        var validCount = 0
        var chromaticCount = 0
        val innerMinX = (width * 0.12f).toInt()
        val innerMaxX = (width * 0.88f).toInt()
        val innerMinY = (height * 0.12f).toInt()
        val innerMaxY = (height * 0.88f).toInt()

        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val idx = rowOffset + x
                if (idx >= pixels.size) break
                val argb = pixels[idx]
                val a = (argb ushr 24) and 0xFF
                if (a < 128) continue
                validCount++

                val r = ((argb ushr 16) and 0xFF) / 255f
                val g = ((argb ushr 8) and 0xFF) / 255f
                val b = (argb and 0xFF) / 255f

                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val delta = maxC - minC
                val s = if (maxC <= 0f) 0f else delta / maxC
                val v = maxC

                if (s < 0.16f || v < 0.12f || v > 0.96f || delta < 0.07f) continue
                chromaticCount++

                val h = computeHueDegrees(r, g, b, maxC, delta)
                val regionWeight = if (x in innerMinX..innerMaxX && y in innerMinY..innerMaxY) 1.5 else 1.0
                val chromaWeight = regionWeight * (0.20 + delta * 1.80 + s * 0.85) * (1.0 - abs(v - 0.58) * 0.65)
                if (chromaWeight <= 0.0) continue

                val bucket = (((h / 10f).toInt() % HUE_BUCKETS) + HUE_BUCKETS) % HUE_BUCKETS
                val rad = h.toDouble() * PI / 180.0
                weights[bucket] += chromaWeight
                sumCos[bucket] += cos(rad) * chromaWeight
                sumSin[bucket] += sin(rad) * chromaWeight
                sumSat[bucket] += s * chromaWeight
                sumVal[bucket] += v * chromaWeight
            }
        }

        if (validCount == 0) return fallback
        val chromaticRatio = chromaticCount.toFloat() / validCount.toFloat()
        if (chromaticRatio < 0.04f) {
            return buildMonochromeAdaptivePalette()
        }

        var bestBucket = 0
        var bestWeight = -1.0
        for (i in 0 until HUE_BUCKETS) {
            if (weights[i] > bestWeight) {
                bestWeight = weights[i]
                bestBucket = i
            }
        }
        if (bestWeight <= 0.0) {
            return buildMonochromeAdaptivePalette()
        }

        val (primaryHue, primaryRawSat) = circularMergeBucket(
            center = bestBucket,
            weights = weights,
            sumCos = sumCos,
            sumSin = sumSin,
            sumSat = sumSat
        )
        val primarySat = primaryRawSat.coerceIn(0.45f, 0.92f)

        var secBucket = -1
        var secWeight = -1.0
        for (i in 0 until HUE_BUCKETS) {
            val diff = abs(i - bestBucket)
            val dist = min(diff, HUE_BUCKETS - diff)
            if (dist >= 3 && weights[i] > secWeight) {
                secWeight = weights[i]
                secBucket = i
            }
        }
        val (secondaryHue, secondarySat) = if (secBucket >= 0 && secWeight >= bestWeight * 0.12) {
            val (h2, s2) = circularMergeBucket(secBucket, weights, sumCos, sumSin, sumSat)
            h2 to s2.coerceIn(0.38f, 0.88f)
        } else {
            ((primaryHue + 28f) % 360f) to (primarySat * 0.85f).coerceIn(0.35f, 0.85f)
        }

        return buildChromaticPalette(
            primaryHue = primaryHue,
            primarySat = primarySat,
            secondaryHue = secondaryHue,
            secondarySat = secondarySat
        )
    }

    private fun computeHueDegrees(r: Float, g: Float, b: Float, maxC: Float, delta: Float): Float {
        if (delta <= 1e-6f) return 0f
        val h6 = when (maxC) {
            r -> ((g - b) / delta) % 6f
            g -> ((b - r) / delta) + 2f
            else -> ((r - g) / delta) + 4f
        }
        val deg = h6 * 60f
        return if (deg < 0f) deg + 360f else deg
    }

    private fun circularMergeBucket(
        center: Int,
        weights: DoubleArray,
        sumCos: DoubleArray,
        sumSin: DoubleArray,
        sumSat: DoubleArray
    ): Pair<Float, Float> {
        var totalW = 0.0
        var c = 0.0
        var s = 0.0
        var sat = 0.0
        for (delta in -1..1) {
            val b = (center + delta + HUE_BUCKETS) % HUE_BUCKETS
            totalW += weights[b]
            c += sumCos[b]
            s += sumSin[b]
            sat += sumSat[b]
        }
        if (totalW <= 0.0) return (center * 10f) to 0.6f
        var deg = (atan2(s, c) * 180.0 / PI).toFloat()
        if (deg < 0f) deg += 360f
        return deg to (sat / totalW).toFloat()
    }

    private fun buildChromaticPalette(
        primaryHue: Float,
        primarySat: Float,
        secondaryHue: Float,
        secondarySat: Float
    ): ColorThemePalette {
        val isRedHue = primaryHue < 18f || primaryHue > 342f
        val isHighLumHue = primaryHue in 42f..190f
        val darkL = if (isRedHue) 0.54f else if (isHighLumHue) 0.56f else 0.61f
        val lightL = if (isHighLumHue) 0.34f else 0.43f

        val musicHue = if (isRedHue) (primaryHue + 356f) % 360f else (primaryHue + 8f) % 360f
        val musicIsHighLum = musicHue in 42f..190f
        val musicDarkL = if (isRedHue) 0.54f else if (musicIsHighLum) 0.56f else 0.62f
        val musicLightL = if (musicIsHighLum) 0.34f else 0.43f

        val primaryYouTubeDark = hslToColor(primaryHue, primarySat, darkL)
        val primaryMusicDark = hslToColor(musicHue, primarySat, musicDarkL)
        val primaryYouTubeLight = hslToColor(primaryHue, primarySat, lightL)
        val primaryMusicLight = hslToColor(musicHue, primarySat, musicLightL)

        val onPrimaryDark = contrastInkFor(primaryYouTubeDark)
        val onPrimaryLight = contrastInkFor(primaryYouTubeLight)

        val darkSurfaceSat = (primarySat * 0.30f).coerceIn(0.06f, 0.28f)
        val lightSurfaceSat = (primarySat * 0.35f).coerceIn(0.08f, 0.32f)

        val secondary = hslToColor(
            h = secondaryHue,
            s = secondarySat,
            l = if (secondaryHue in 42f..190f) 0.54f else 0.60f
        )

        return ColorThemePalette(
            theme = AppColorTheme.CRIMSON_PULSE,
            primaryYouTubeDark = primaryYouTubeDark,
            primaryMusicDark = primaryMusicDark,
            onPrimaryDark = onPrimaryDark,
            primaryYouTubeLight = primaryYouTubeLight,
            primaryMusicLight = primaryMusicLight,
            onPrimaryLight = onPrimaryLight,
            primaryContainerDark = hslToColor(primaryHue, (primarySat * 0.55f).coerceIn(0.20f, 0.55f), 0.22f),
            onPrimaryContainerDark = hslToColor(primaryHue, 0.70f, 0.90f),
            primaryContainerLight = hslToColor(primaryHue, (primarySat * 0.65f).coerceIn(0.25f, 0.75f), 0.89f),
            onPrimaryContainerLight = hslToColor(primaryHue, (primarySat * 0.80f).coerceIn(0.30f, 0.85f), 0.18f),
            secondary = secondary,
            darkBg = hslToColor(primaryHue, darkSurfaceSat, 0.055f),
            darkSurface = hslToColor(primaryHue, darkSurfaceSat, 0.105f),
            darkSurfaceVariant = hslToColor(primaryHue, darkSurfaceSat, 0.155f),
            darkOutline = hslToColor(primaryHue, darkSurfaceSat, 0.25f),
            lightBg = hslToColor(primaryHue, lightSurfaceSat, 0.972f),
            lightSurface = Color.White,
            lightSurfaceVariant = hslToColor(primaryHue, lightSurfaceSat, 0.935f),
            lightOutline = hslToColor(primaryHue, (lightSurfaceSat * 0.8f).coerceIn(0.06f, 0.26f), 0.83f),
            previewStart = primaryYouTubeDark,
            previewEnd = secondary
        )
    }

    private fun buildMonochromeAdaptivePalette(): ColorThemePalette = ColorThemePalette(
        theme = AppColorTheme.MIDNIGHT_MONO,
        primaryYouTubeDark = Color(0xFFE6EAF2),
        primaryMusicDark = Color(0xFFD5DCE8),
        onPrimaryDark = Color(0xFF0E1016),
        primaryYouTubeLight = Color(0xFF252A36),
        primaryMusicLight = Color(0xFF343B4D),
        onPrimaryLight = Color.White,
        primaryContainerDark = Color(0xFF262B36),
        onPrimaryContainerDark = Color(0xFFF3F6FB),
        primaryContainerLight = Color(0xFFE1E5EE),
        onPrimaryContainerLight = Color(0xFF141821),
        secondary = Color(0xFF94A3B8),
        darkBg = Color(0xFF0A0B0F),
        darkSurface = Color(0xFF13161D),
        darkSurfaceVariant = Color(0xFF1C202B),
        darkOutline = Color(0xFF2F3545),
        lightBg = Color(0xFFF7F8FB),
        lightSurface = Color.White,
        lightSurfaceVariant = Color(0xFFECEDF3),
        lightOutline = Color(0xFFD3D7E2),
        previewStart = Color(0xFF252A36),
        previewEnd = Color(0xFF94A3B8)
    )

    internal fun hslToColor(h: Float, s: Float, l: Float): Color {
        val hh = ((h % 360f) + 360f) % 360f
        val ss = s.coerceIn(0f, 1f)
        val ll = l.coerceIn(0f, 1f)
        val c = (1f - abs(2f * ll - 1f)) * ss
        val x = c * (1f - abs((hh / 60f) % 2f - 1f))
        val m = ll - c / 2f
        val (rp, gp, bp) = when {
            hh < 60f -> Triple(c, x, 0f)
            hh < 120f -> Triple(x, c, 0f)
            hh < 180f -> Triple(0f, c, x)
            hh < 240f -> Triple(0f, x, c)
            hh < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (rp + m).coerceIn(0f, 1f),
            green = (gp + m).coerceIn(0f, 1f),
            blue = (bp + m).coerceIn(0f, 1f),
            alpha = 1f
        )
    }

    internal fun relativeLuminance(color: Color): Float {
        fun lin(c: Float): Float =
            if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
        return 0.2126f * lin(color.red) + 0.7152f * lin(color.green) + 0.0722f * lin(color.blue)
    }

    private fun contrastInkFor(background: Color): Color =
        if (relativeLuminance(background) > 0.42f) Color(0xFF0B0C10) else Color.White
}
