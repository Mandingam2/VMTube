package com.vmtube.app.data.network

import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.SponsorBlockCategory
import com.vmtube.app.core.model.SponsorBlockSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

class SponsorBlockClient(
    baseClient: OkHttpClient,
    private val logger: AppLogger
) {
    private val client: OkHttpClient = baseClient.newBuilder()
        .callTimeout(5, TimeUnit.SECONDS)
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    suspend fun fetchSkipSegments(
        videoId: String,
        enabledCategories: Set<SponsorBlockCategory>
    ): List<SponsorBlockSegment> = withContext(Dispatchers.IO) {
        val cleanId = videoId.trim()
        if (cleanId.isEmpty() || !cleanId.all { it.isLetterOrDigit() || it == '-' || it == '_' }) {
            return@withContext emptyList()
        }
        val categoriesList = SponsorBlockCategory.entries.map { it.wireKey }
        val url = "https://sponsor.ajay.app/api/skipSegments".toHttpUrl().newBuilder()
            .addQueryParameter("videoID", cleanId)
            .addQueryParameter("categories", Json.encodeToString(categoriesList))
            .build()

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "VMTube/1.0 (Android SponsorBlock)")
            .get()
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.code == 404 || !resp.isSuccessful) {
                    return@runCatching emptyList()
                }
                val raw = resp.body?.string().orEmpty()
                parseSegmentsJson(raw, enabledCategories)
            }
        }.onFailure {
            logger.warn("SponsorBlock", "Skip segment fetch failed for $cleanId", it)
        }.getOrDefault(emptyList())
    }

    @Serializable
    private data class ApiSegment(
        val UUID: String = "",
        val category: String = "",
        val segment: List<Double> = emptyList(),
        val actionType: String = "",
        val votes: Long = 0L
    )

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun parseSegmentsJson(
            rawJson: String,
            enabledCategories: Set<SponsorBlockCategory>
        ): List<SponsorBlockSegment> {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return emptyList()
            val parsed = runCatching { json.decodeFromString<List<ApiSegment>>(trimmed) }
                .getOrNull() ?: return emptyList()

            val out = mutableListOf<SponsorBlockSegment>()
            parsed.forEachIndexed { idx, seg ->
                if (seg.actionType.isNotBlank() && !seg.actionType.equals("skip", ignoreCase = true)) {
                    return@forEachIndexed
                }
                if (seg.segment.size < 2) return@forEachIndexed
                val start = seg.segment[0].coerceAtLeast(0.0)
                val end = seg.segment[1]
                if (!start.isFinite() || !end.isFinite() || end <= start + 0.25) {
                    return@forEachIndexed
                }
                val category = SponsorBlockCategory.fromWireKey(seg.category) ?: return@forEachIndexed
                val id = seg.UUID.trim().ifEmpty { "sb_${idx}_${(start * 10.0).roundToLong()}" }
                out.add(
                    SponsorBlockSegment(
                        id = id,
                        category = category,
                        startSec = (start * 10.0).roundToLong() / 10.0,
                        endSec = (end * 10.0).roundToLong() / 10.0,
                        votes = seg.votes,
                        enabled = category in enabledCategories
                    )
                )
            }
            out.sortBy { it.startSec }
            return out
        }
    }
}
