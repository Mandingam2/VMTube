package com.vmtube.app.core.util

import kotlinx.serialization.Serializable

@Serializable
data class StoryboardLevel(
    val baseUrl: String,
    val width: Int,
    val height: Int,
    val count: Int,
    val cols: Int,
    val rows: Int,
    val intervalMs: Long,
    val name: String,
    val sigh: String
)

@Serializable
data class StoryboardSpec(
    val levels: List<StoryboardLevel>
)

data class StoryboardFrameRef(
    val sheetUrl: String,
    val col: Int,
    val row: Int,
    val cellWidth: Int,
    val cellHeight: Int,
    val cols: Int,
    val rows: Int
)

object StoryboardParser {

    fun parseSpec(rawSpec: String?): StoryboardSpec? {
        val raw = rawSpec?.trim().orEmpty()
        if (raw.isEmpty() || '|' !in raw) return null
        val parts = raw.split('|')
        val baseUrl = parts.firstOrNull()?.trim().orEmpty()
        if (baseUrl.isEmpty() || parts.size < 2) return null

        val levels = mutableListOf<StoryboardLevel>()
        for (i in 1 until parts.size) {
            val fields = parts[i].split('#')
            if (fields.size < 8) continue
            val width = fields[0].toIntOrNull() ?: continue
            val height = fields[1].toIntOrNull() ?: continue
            val count = fields[2].toIntOrNull() ?: continue
            val cols = fields[3].toIntOrNull() ?: continue
            val rows = fields[4].toIntOrNull() ?: continue
            val intervalMs = fields[5].toLongOrNull() ?: 0L
            val name = fields[6].trim()
            val sigh = fields[7].trim()
            if (width <= 0 || height <= 0 || count <= 0 || cols <= 0 || rows <= 0) continue
            levels += StoryboardLevel(
                baseUrl = baseUrl,
                width = width,
                height = height,
                count = count,
                cols = cols,
                rows = rows,
                intervalMs = intervalMs,
                name = name,
                sigh = sigh
            )
        }
        return if (levels.isEmpty()) null else StoryboardSpec(levels)
    }

    fun resolveFrame(
        spec: StoryboardSpec?,
        positionMs: Long,
        durationMs: Long
    ): StoryboardFrameRef? {
        if (spec == null || spec.levels.isEmpty()) return null
        // Prefer tiled levels ("M$M") with high resolution, falling back to largest valid level
        val indexedCandidates = spec.levels.mapIndexed { idx, lvl -> idx to lvl }
        val preferredTiled = indexedCandidates.filter { (_, lvl) -> lvl.name.contains("\$M") }
        val (levelIndex, level) = (preferredTiled.ifEmpty { indexedCandidates })
            .sortedBy { (_, lvl) -> lvl.width * lvl.height }
            .let { sorted ->
                // Prefer sharpest level up to ~320px wide, or largest available
                sorted.lastOrNull { (_, lvl) -> lvl.width <= 360 } ?: sorted.last()
            }

        val safePos = positionMs.coerceAtLeast(0L)
        val frameIndex = when {
            level.intervalMs > 0L -> (safePos / level.intervalMs).toInt()
            durationMs > 0L && level.count > 1 ->
                ((safePos.toDouble() / durationMs.toDouble()) * (level.count - 1)).toInt()
            else -> 0
        }.coerceIn(0, level.count - 1)

        val framesPerSheet = (level.cols * level.rows).coerceAtLeast(1)
        val sheetIndex = frameIndex / framesPerSheet
        val inSheetIndex = frameIndex % framesPerSheet
        val row = inSheetIndex / level.cols
        val col = inSheetIndex % level.cols

        val resolvedName = level.name.replace("\$M", sheetIndex.toString())
        var sheetUrl = level.baseUrl
            .replace("\$L", levelIndex.toString())
            .replace("\$N", resolvedName)
        if (level.sigh.isNotBlank() && !sheetUrl.contains("sigh=", ignoreCase = true)) {
            val sep = if ('?' in sheetUrl) "&" else "?"
            sheetUrl = "${sheetUrl}${sep}sigh=${level.sigh}"
        }

        return StoryboardFrameRef(
            sheetUrl = sheetUrl,
            col = col,
            row = row,
            cellWidth = level.width,
            cellHeight = level.height,
            cols = level.cols,
            rows = level.rows
        )
    }
}
