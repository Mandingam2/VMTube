package com.vmtube.cast.protocol

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class MeshBlobPose(
    val centerXFraction: Float,
    val centerYFraction: Float,
    val radiusFraction: Float,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationDeg: Float = 0f
)

object CastAmbientMeshMath {
    const val BLOB_COUNT = 6

    fun computeBlobPose(index: Int, phaseSec: Float): MeshBlobPose {
        val t = if (phaseSec.isFinite()) phaseSec else 0f
        return when (index.coerceIn(0, BLOB_COUNT - 1)) {
            0 -> MeshBlobPose(
                centerXFraction = 0.50f + 0.32f * sin(t * 0.46f + 0.2f) + 0.12f * cos(t * 0.31f + 0.8f),
                centerYFraction = 0.50f + 0.34f * cos(t * 0.41f + 0.3f) - 0.10f * sin(t * 0.29f),
                radiusFraction = 0.64f + 0.10f * sin(t * 0.27f + 0.4f),
                scaleX = 1.50f + 0.16f * sin(t * 0.23f),
                scaleY = 0.78f + 0.14f * cos(t * 0.19f + 0.7f),
                rotationDeg = (t * 16f + 15f) % 360f
            )
            1 -> MeshBlobPose(
                centerXFraction = 0.50f - 0.34f * sin(t * 0.49f + 0.1f) + 0.10f * sin(t * 0.27f + 1.5f),
                centerYFraction = 0.48f + 0.32f * sin(t * 0.44f + 0.2f) + 0.12f * cos(t * 0.33f + 2.1f),
                radiusFraction = 0.68f + 0.10f * cos(t * 0.24f + 1.1f),
                scaleX = 1.56f + 0.15f * cos(t * 0.21f + 1.2f),
                scaleY = 0.76f + 0.14f * sin(t * 0.25f + 0.4f),
                rotationDeg = (-t * 19f + 110f) % 360f
            )
            2 -> MeshBlobPose(
                centerXFraction = 0.48f + 0.30f * cos(t * 0.52f + 1.1f) + 0.12f * sin(t * 0.37f),
                centerYFraction = 0.52f - 0.32f * cos(t * 0.39f + 0.5f) + 0.10f * sin(t * 0.47f + 1.2f),
                radiusFraction = 0.62f + 0.09f * sin(t * 0.31f + 2.0f),
                scaleX = 1.44f + 0.14f * sin(t * 0.28f + 2.2f),
                scaleY = 0.80f + 0.12f * cos(t * 0.22f + 1.6f),
                rotationDeg = (t * 14f + 205f) % 360f
            )
            3 -> MeshBlobPose(
                centerXFraction = 0.52f + 0.35f * sin(t * 0.38f + 2.4f) - 0.10f * cos(t * 0.56f + 0.4f),
                centerYFraction = 0.48f + 0.30f * sin(t * 0.55f + 0.6f) * cos(t * 0.28f + 0.3f) + 0.14f * cos(t * 0.35f),
                radiusFraction = 0.70f + 0.10f * cos(t * 0.26f + 0.5f),
                scaleX = 1.58f + 0.14f * cos(t * 0.24f + 0.9f),
                scaleY = 0.74f + 0.14f * sin(t * 0.29f + 1.8f),
                rotationDeg = (-t * 22f + 45f) % 360f
            )
            4 -> MeshBlobPose(
                centerXFraction = 0.50f + 0.36f * sin(t * 0.43f + 3.6f) + 0.10f * cos(t * 0.32f),
                centerYFraction = 0.50f + 0.35f * cos(t * 0.48f + 2.0f) + 0.10f * sin(t * 0.34f + 1.0f),
                radiusFraction = 0.58f + 0.08f * sin(t * 0.33f + 1.4f),
                scaleX = 1.62f + 0.10f * sin(t * 0.20f + 1.0f),
                scaleY = 0.72f + 0.10f * cos(t * 0.26f + 2.4f),
                rotationDeg = (t * 18f + 290f) % 360f
            )
            else -> MeshBlobPose(
                centerXFraction = 0.50f - 0.35f * cos(t * 0.45f + 1.7f) + 0.11f * sin(t * 0.36f + 2.5f),
                centerYFraction = 0.50f - 0.33f * sin(t * 0.51f + 2.9f) + 0.11f * cos(t * 0.29f + 0.7f),
                radiusFraction = 0.60f + 0.09f * cos(t * 0.30f + 0.2f),
                scaleX = 1.48f + 0.14f * cos(t * 0.22f + 2.7f),
                scaleY = 0.82f + 0.12f * sin(t * 0.27f + 0.8f),
                rotationDeg = (-t * 15f + 165f) % 360f
            )
        }
    }
}

object CastPaletteExtractor {
    private const val HUE_BUCKETS = 36
    private const val MIN_PEAK_BUCKET_DISTANCE = 3

    private data class HuePeak(
        val bucket: Int,
        val hueDeg: Double,
        val sat: Double,
        val valNorm: Double,
        val weight: Double
    )

    private val MONOCHROME_MESH_COLORS = listOf(
        0xFF585C63L,
        0xFF2F3238L,
        0xFF727780L,
        0xFF1C1E22L
    )

    val DEFAULT_PALETTE = CastPaletteColors(
        accentArgb = 0xFFE63946L,
        bgStartArgb = 0xFF231015L,
        bgMidArgb = 0xFF140B0EL,
        bgEndArgb = 0xFF090708L,
        meshColorsArgb = listOf(
            0xFFC41E3AL,
            0xFF1A4FB8L,
            0xFF8E1D68L,
            0xFF152E6EL
        )
    )

    fun extractFromPixels(pixels: IntArray): CastPaletteColors {
        if (pixels.isEmpty()) return DEFAULT_PALETTE

        val weights = DoubleArray(HUE_BUCKETS)
        val sumCos = DoubleArray(HUE_BUCKETS)
        val sumSin = DoubleArray(HUE_BUCKETS)
        val sumSat = DoubleArray(HUE_BUCKETS)
        val sumVal = DoubleArray(HUE_BUCKETS)

        var validCount = 0
        var chromaticCount = 0
        var darkCount = 0

        for (argb in pixels) {
            val a = (argb ushr 24) and 0xFF
            if (a < 110) continue
            val r = ((argb ushr 16) and 0xFF) / 255.0
            val g = ((argb ushr 8) and 0xFF) / 255.0
            val b = (argb and 0xFF) / 255.0

            val cMax = max(r, max(g, b))
            val cMin = min(r, min(g, b))
            val delta = cMax - cMin
            val valNorm = cMax
            val satNorm = if (cMax > 1e-4) delta / cMax else 0.0
            validCount++
            if (valNorm < 0.16) darkCount++
            if (valNorm < 0.10 || satNorm < 0.16 || delta < 0.07) continue

            chromaticCount++
            val hueDeg = when {
                delta < 1e-6 -> 0.0
                cMax == r -> 60.0 * (((g - b) / delta) % 6.0)
                cMax == g -> 60.0 * (((b - r) / delta) + 2.0)
                else -> 60.0 * (((r - g) / delta) + 4.0)
            }.let { if (it < 0.0) it + 360.0 else it }

            val bucket = ((hueDeg / 360.0) * HUE_BUCKETS).toInt().coerceIn(0, HUE_BUCKETS - 1)
            val lumaWeight = if (valNorm in 0.18..0.92) 1.25 else 0.70
            val weight = (delta * delta * 2.2 + satNorm * delta * 0.8 + 0.02) * lumaWeight
            val rad = hueDeg * PI / 180.0

            weights[bucket] += weight
            sumCos[bucket] += cos(rad) * weight
            sumSin[bucket] += sin(rad) * weight
            sumSat[bucket] += satNorm * weight
            sumVal[bucket] += valNorm * weight
        }

        if (validCount == 0 || chromaticCount < (validCount * 0.05)) {
            return CastPaletteColors(
                accentArgb = 0xFFD0D5DDL,
                bgStartArgb = 0xFF20242BL,
                bgMidArgb = 0xFF13161BL,
                bgEndArgb = 0xFF090A0DL,
                meshColorsArgb = MONOCHROME_MESH_COLORS
            )
        }

        var bestBucket = 0
        for (i in 1 until HUE_BUCKETS) {
            if (weights[i] > weights[bestBucket]) bestBucket = i
        }
        val bestWeight = weights[bestBucket]
        if (bestWeight <= 1e-6) return DEFAULT_PALETTE

        val peak0 = mergeBucketWindow(bestBucket, weights, sumCos, sumSin, sumSat, sumVal)
        val peaks = mutableListOf(peak0)
        val minRatios = doubleArrayOf(0.08, 0.05, 0.04)

        for (minRatio in minRatios) {
            var candBucket = -1
            var candWeight = bestWeight * minRatio
            for (b in 0 until HUE_BUCKETS) {
                val farEnough = peaks.all { picked -> circularBucketDistance(b, picked.bucket) >= MIN_PEAK_BUCKET_DISTANCE }
                if (farEnough && weights[b] >= candWeight) {
                    candWeight = weights[b]
                    candBucket = b
                }
            }
            if (candBucket < 0) break
            peaks += mergeBucketWindow(candBucket, weights, sumCos, sumSin, sumSat, sumVal)
        }

        val avgHue = peak0.hueDeg
        val avgSat = peak0.sat.coerceIn(0.28, 0.92)
        val avgVal = peak0.valNorm.coerceIn(0.35, 0.90)

        val accent = hsvToArgb(
            hue = avgHue,
            sat = (avgSat * 1.05).coerceIn(0.35, 0.92),
            value = max(0.72, avgVal).coerceIn(0.68, 0.96)
        )
        val bgStart = hsvToArgb(
            hue = avgHue,
            sat = (avgSat * 0.72).coerceIn(0.22, 0.70),
            value = 0.24
        )
        val bgMid = hsvToArgb(
            hue = (avgHue + 12.0) % 360.0,
            sat = (avgSat * 0.62).coerceIn(0.18, 0.60),
            value = 0.14
        )
        val bgEnd = hsvToArgb(
            hue = avgHue,
            sat = (avgSat * 0.45).coerceIn(0.10, 0.45),
            value = 0.06
        )

        val darkRatio = darkCount.toDouble() / validCount.toDouble()
        val meshColors = buildMeshColors(peaks, darkRatio)

        return CastPaletteColors(
            accentArgb = accent,
            bgStartArgb = bgStart,
            bgMidArgb = bgMid,
            bgEndArgb = bgEnd,
            meshColorsArgb = meshColors
        )
    }

    fun resolveMeshColors(palette: CastPaletteColors): List<Long> {
        if (palette.meshColorsArgb.size >= 4) {
            return palette.meshColorsArgb.take(4).map { it or 0xFF000000L }
        }
        return listOf(
            scaleArgbBrightness(palette.bgStartArgb, 2.0, minChannel = 52),
            scaleArgbBrightness(palette.accentArgb, 0.72, minChannel = 48),
            scaleArgbBrightness(palette.bgMidArgb, 2.1, minChannel = 44),
            scaleArgbBrightness(palette.bgEndArgb, 2.6, minChannel = 34)
        )
    }

    private fun circularBucketDistance(a: Int, b: Int): Int {
        val diff = abs(a - b)
        return min(diff, HUE_BUCKETS - diff)
    }

    private fun mergeBucketWindow(
        center: Int,
        weights: DoubleArray,
        sumCos: DoubleArray,
        sumSin: DoubleArray,
        sumSat: DoubleArray,
        sumVal: DoubleArray
    ): HuePeak {
        var totalW = 0.0
        var c = 0.0
        var s = 0.0
        var sat = 0.0
        var v = 0.0
        for (delta in -1..1) {
            val b = (center + delta + HUE_BUCKETS) % HUE_BUCKETS
            totalW += weights[b]
            c += sumCos[b]
            s += sumSin[b]
            sat += sumSat[b]
            v += sumVal[b]
        }
        if (totalW <= 1e-6) {
            return HuePeak(center, (center * 360.0) / HUE_BUCKETS, 0.55, 0.55, 0.0)
        }
        val hueDeg = ((atan2(s, c) * 180.0 / PI) + 360.0) % 360.0
        return HuePeak(
            bucket = center,
            hueDeg = hueDeg,
            sat = (sat / totalW).coerceIn(0.28, 0.92),
            valNorm = (v / totalW).coerceIn(0.25, 0.92),
            weight = totalW
        )
    }

    private fun buildMeshColors(peaks: List<HuePeak>, darkRatio: Double): List<Long> {
        val p0 = peaks[0]
        return when (peaks.size) {
            4 -> listOf(
                meshCloudColor(peaks[0].hueDeg, peaks[0].sat, 0.80),
                meshCloudColor(peaks[1].hueDeg, peaks[1].sat, 0.76),
                meshCloudColor(peaks[2].hueDeg, peaks[2].sat, 0.68),
                meshCloudColor(peaks[3].hueDeg, peaks[3].sat, if (darkRatio >= 0.65) 0.38 else 0.58)
            )
            3 -> listOf(
                meshCloudColor(peaks[0].hueDeg, peaks[0].sat, 0.80),
                meshCloudColor(peaks[1].hueDeg, peaks[1].sat, 0.76),
                meshCloudColor(peaks[2].hueDeg, peaks[2].sat, 0.64),
                meshCloudColor(peaks[0].hueDeg, peaks[0].sat * 0.82, if (darkRatio >= 0.60) 0.24 else 0.42)
            )
            2 -> {
                val p1 = peaks[1]
                val midHue = shortestArcMidHue(p0.hueDeg, p1.hueDeg)
                val midSat = (p0.sat + p1.sat) * 0.5
                listOf(
                    meshCloudColor(p0.hueDeg, p0.sat, 0.80),
                    meshCloudColor(p1.hueDeg, p1.sat, 0.78),
                    meshCloudColor(midHue, midSat, 0.64),
                    meshCloudColor(p1.hueDeg, p1.sat * 0.84, if (darkRatio >= 0.60) 0.24 else 0.46)
                )
            }
            else -> if (darkRatio >= 0.60) {
                listOf(
                    meshCloudColor(p0.hueDeg, p0.sat, 0.72),
                    meshCloudColor((p0.hueDeg + 354.0) % 360.0, p0.sat * 0.85, 0.26),
                    meshCloudColor((p0.hueDeg + 5.0) % 360.0, p0.sat * 0.92, 0.50),
                    meshCloudColor((p0.hueDeg + 357.0) % 360.0, p0.sat * 0.65, 0.16)
                )
            } else {
                listOf(
                    meshCloudColor(p0.hueDeg, p0.sat, 0.80),
                    meshCloudColor((p0.hueDeg + 352.0) % 360.0, p0.sat, 0.56),
                    meshCloudColor((p0.hueDeg + 8.0) % 360.0, p0.sat * 0.92, 0.68),
                    meshCloudColor((p0.hueDeg + 356.0) % 360.0, p0.sat * 0.82, 0.36)
                )
            }
        }
    }

    private fun meshCloudColor(hue: Double, rawSat: Double, targetVal: Double): Long {
        val h = ((hue % 360.0) + 360.0) % 360.0
        val sat = (rawSat * 1.18).coerceIn(0.42, 0.96)
        val value = if (h in 45.0..165.0) {
            min(targetVal, 0.64).coerceIn(0.14, 0.64)
        } else {
            targetVal.coerceIn(0.14, 0.82)
        }
        return hsvToArgb(h, sat, value)
    }

    private fun shortestArcMidHue(h1: Double, h2: Double): Double {
        val diff = ((h2 - h1 + 540.0) % 360.0) - 180.0
        return ((h1 + diff * 0.5) + 360.0) % 360.0
    }

    private fun scaleArgbBrightness(argb: Long, factor: Double, minChannel: Int): Long {
        val r = (((argb ushr 16) and 0xFF) * factor).roundToInt().coerceIn(minChannel, 235)
        val g = (((argb ushr 8) and 0xFF) * factor).roundToInt().coerceIn(minChannel, 235)
        val b = ((argb and 0xFF) * factor).roundToInt().coerceIn(minChannel, 235)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    private fun hsvToArgb(hue: Double, sat: Double, value: Double): Long {
        val h = ((hue % 360.0) + 360.0) % 360.0
        val c = value * sat
        val x = c * (1.0 - abs((h / 60.0) % 2.0 - 1.0))
        val m = value - c
        val (r1, g1, b1) = when {
            h < 60.0 -> Triple(c, x, 0.0)
            h < 120.0 -> Triple(x, c, 0.0)
            h < 180.0 -> Triple(0.0, c, x)
            h < 240.0 -> Triple(0.0, x, c)
            h < 300.0 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        val r = ((r1 + m) * 255.0).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255.0).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255.0).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }
}
