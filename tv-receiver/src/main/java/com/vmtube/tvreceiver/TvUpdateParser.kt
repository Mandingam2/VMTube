package com.vmtube.tvreceiver

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class TvUpdateInfo(
    val versionName: String,
    val tagName: String,
    val apkDownloadUrl: String,
    val releasePageUrl: String,
    val changelog: String,
    val apkSizeBytes: Long? = null,
    val sha256: String? = null
)

data class TvReleaseApkAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long? = null,
    val sha256: String? = null
)

/**
 * Pure parser for Android TV (`tv-v*`) GitHub releases inside the shared VMTube monorepo.
 */
object TvUpdateParser {

    const val TV_RELEASES_API_URL = "https://api.github.com/repos/Mandingam2/VMTube/releases?per_page=50"
    const val TV_RELEASES_PAGE_URL = "https://github.com/Mandingam2/VMTube/releases"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val TV_TAG_REGEX = Regex("""^tv-v(\d+(?:\.\d+)*(?:-[0-9A-Za-z.-]+)?)$""", RegexOption.IGNORE_CASE)
    private val TV_APK_HINT_REGEX = Regex("""(^|[-_.\s])(tv|tvreceiver|cast|androidtv)([-_.\s]|$)""", RegexOption.IGNORE_CASE)
    private val SHA256_REGEX = Regex("""(?:sha256[:=]\s*)?([a-fA-F0-9]{64})""")

    fun extractTvVersionFromTag(rawTag: String): String? {
        return TV_TAG_REGEX.matchEntire(rawTag.trim())
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    fun parseTvReleases(rawBody: String, supportedAbis: List<String>): TvUpdateInfo? {
        val element = runCatching { json.parseToJsonElement(rawBody) }.getOrNull() ?: return null
        val releaseObjects = when (element) {
            is JsonArray -> element.mapNotNull { it as? JsonObject }
            is JsonObject -> listOf(element)
            else -> emptyList()
        }
        return releaseObjects.mapNotNull { obj ->
            parseSingleRelease(obj, supportedAbis)
        }.maxWithOrNull { a, b -> compareSemVer(a.versionName, b.versionName) }
    }

    private fun parseSingleRelease(obj: JsonObject, supportedAbis: List<String>): TvUpdateInfo? {
        if (obj["draft"]?.jsonPrimitive?.booleanOrNull == true) return null
        if (obj["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return null

        val tagName = obj["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val versionName = extractTvVersionFromTag(tagName) ?: return null

        val assetsArr = obj["assets"] as? JsonArray ?: return null
        val apkAssets = assetsArr.mapNotNull { el ->
            val assetObj = el as? JsonObject ?: return@mapNotNull null
            val name = assetObj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val dlUrl = assetObj["browser_download_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (!name.endsWith(".apk", ignoreCase = true) || dlUrl.isBlank()) return@mapNotNull null
            val size = assetObj["size"]?.jsonPrimitive?.longOrNull
            val sha = assetObj["digest"]?.jsonPrimitive?.contentOrNull?.trim()?.let { extractSha256(it) }
            TvReleaseApkAsset(name = name, downloadUrl = dlUrl, sizeBytes = size, sha256 = sha)
        }

        val chosen = selectBestTvApkAsset(apkAssets, supportedAbis) ?: return null
        val body = obj["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() } ?: TV_RELEASES_PAGE_URL
        val sha256 = chosen.sha256 ?: extractSha256ForFile(body, chosen.name)

        return TvUpdateInfo(
            versionName = versionName,
            tagName = tagName,
            apkDownloadUrl = chosen.downloadUrl,
            releasePageUrl = htmlUrl,
            changelog = body,
            apkSizeBytes = chosen.sizeBytes,
            sha256 = sha256
        )
    }

    fun selectBestTvApkAsset(assets: List<TvReleaseApkAsset>, supportedAbis: List<String>): TvReleaseApkAsset? {
        if (assets.isEmpty()) return null
        val nonDebug = assets.filterNot { it.name.contains("debug", ignoreCase = true) }
        val pool0 = nonDebug.ifEmpty { assets }
        val tvLabeled = pool0.filter { TV_APK_HINT_REGEX.containsMatchIn(it.name) }
        val pool = tvLabeled.ifEmpty { pool0 }

        for (abi in supportedAbis) {
            val match = pool.firstOrNull { it.name.contains(abi, ignoreCase = true) }
            if (match != null) return match
        }

        val knownAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        val universal = pool.firstOrNull { asset ->
            asset.name.contains("universal", ignoreCase = true) ||
                knownAbis.none { abi -> asset.name.contains(abi, ignoreCase = true) }
        }
        return universal ?: pool.first()
    }

    fun normalizeInstalledVersion(raw: String): String {
        var v = raw.trim()
        if (v.startsWith("tv-v", ignoreCase = true)) {
            v = v.substring(4)
        } else if (v.startsWith("v", ignoreCase = true)) {
            v = v.substring(1)
        }
        v = v.trim()
        if (v.endsWith("-debug", ignoreCase = true)) {
            v = v.dropLast(6).trim()
        }
        return v
    }

    fun isNewerVersion(currentVersionName: String, remoteVersionName: String): Boolean {
        val current = normalizeInstalledVersion(currentVersionName)
        val remote = normalizeInstalledVersion(remoteVersionName)
        if (current.isBlank() || remote.isBlank()) return false
        return compareSemVer(remote, current) > 0
    }

    fun compareSemVer(a: String, b: String): Int {
        val cleanA = normalizeInstalledVersion(a)
        val cleanB = normalizeInstalledVersion(b)
        val partsA = extractNumericVersionParts(cleanA)
        val partsB = extractNumericVersionParts(cleanB)
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        val preA = cleanA.contains('-')
        val preB = cleanB.contains('-')
        return when {
            !preA && preB -> 1
            preA && !preB -> -1
            else -> 0
        }
    }

    private fun extractNumericVersionParts(raw: String): List<Int> {
        val core = raw.substringBefore('-').substringBefore('+')
        return core.split('.')
            .mapNotNull { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() }
    }

    private fun extractSha256(raw: String): String? {
        return SHA256_REGEX.find(raw)?.groupValues?.getOrNull(1)?.lowercase()
    }

    private fun extractSha256ForFile(body: String, fileName: String): String? {
        if (body.isBlank()) return null
        val matchingLine = body.lines().firstOrNull { line ->
            line.contains(fileName, ignoreCase = true) && SHA256_REGEX.containsMatchIn(line)
        }
        return matchingLine?.let { extractSha256(it) }
    }
}
