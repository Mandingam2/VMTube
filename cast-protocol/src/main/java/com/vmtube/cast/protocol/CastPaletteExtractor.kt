package com.vmtube.cast.protocol

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object CastPaletteExtractor {
    private const val HUE_BUCKETS = 36

    val DEFAULT_PALETTE = CastPaletteColors(
        accentArgb = 0xFFE63946L,
        bgStartArgb = 0xFF231015L,
        bgMidArgb = 0xFF140B0EL,
        bgEndArgb = 0xFF090708L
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
            if (valNorm < 0.08 || satNorm < 0.14) continue

            chromaticCount++
            val hueDeg = when {
                delta < 1e-6 -> 0.0
                cMax == r -> 60.0 * (((g - b) / delta) % 6.0)
                cMax == g -> 60.0 * (((b - r) / delta) + 2.0)
                else -> 60.0 * (((r - g) / delta) + 4.0)
            }.let { if (it < 0.0) it + 360.0 else it }

            val bucket = ((hueDeg / 360.0) * HUE_BUCKETS).toInt().coerceIn(0, HUE_BUCKETS - 1)
            val lumaWeight = if (valNorm > 0.18 && valNorm < 0.92) 1.25 else 0.65
            val weight = (satNorm * satNorm + 0.12) * lumaWeight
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
                bgEndArgb = 0xFF090A0DL
            )
        }

        var bestBucket = 0
        for (i in 1 until HUE_BUCKETS) {
            if (weights[i] > weights[bestBucket]) bestBucket = i
        }
        val bestWeight = weights[bestBucket]
        if (bestWeight <= 1e-6) return DEFAULT_PALETTE

        val avgHue = ((atan2(sumSin[bestBucket], sumCos[bestBucket]) * 180.0 / PI) + 360.0) % 360.0
        val avgSat = (sumSat[bestBucket] / bestWeight).coerceIn(0.28, 0.92)
        val avgVal = (sumVal[bestBucket] / bestWeight).coerceIn(0.35, 0.90)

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

        return CastPaletteColors(
            accentArgb = accent,
            bgStartArgb = bgStart,
            bgMidArgb = bgMid,
            bgEndArgb = bgEnd
        )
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
