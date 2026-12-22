package com.vmtube.tvreceiver

import java.net.URLDecoder
import java.net.URLEncoder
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

data class TvAtomReleaseEntry(
    val tagName: String,
    val versionName: String,
    val releasePageUrl: String,
    val changelog: String
)

/**
 * Pure parser for Android TV (`tv-v*`) GitHub releases inside the shared VMTube monorepo.
 */
object TvUpdateParser {

    const val TV_RELEASES_API_URL = "https://api.github.com/repos/Mandingam2/VMTube/releases?per_page=50"
    const val TV_RELEASES_PAGE_URL = "https://github.com/Mandingam2/VMTube/releases"
    const val TV_RELEASES_ATOM_URL = "https://github.com/Mandingam2/VMTube/releases.atom"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val TV_TAG_REGEX = Regex("""^tv-v(\d+(?:\.\d+)*(?:-[0-9A-Za-z.-]+)?)$""", RegexOption.IGNORE_CASE)
    private val TV_APK_HINT_REGEX = Regex("""(^|[-_.\s])(tv|tvreceiver|cast|androidtv)([-_.\s]|$)""", RegexOption.IGNORE_CASE)
    private val SHA256_REGEX = Regex("""(?:sha256[:=]\s*)?([a-fA-F0-9]{64})""")
    private val ATOM_ENTRY_REGEX = Regex("""<entry\b[^>]*>([\s\S]*?)</entry>""", RegexOption.IGNORE_CASE)
    private val ATOM_LINK_HREF_REGEX = Regex("""<link\b[^>]*href=["']([^"']*/releases/tag/([^"'\s<>#?]+))["']""", RegexOption.IGNORE_CASE)
    private val ATOM_CONTENT_REGEX = Regex("""<content\b[^>]*>([\s\S]*?)</content>""", RegexOption.IGNORE_CASE)
    private val HTML_LI_REGEX = Regex("""<li\b[^>]*>([\s\S]*?)</li>""", RegexOption.IGNORE_CASE)
    private val HTML_APK_HREF_REGEX = Regex("""<a\b[^>]*href=["']([^"']*?/releases/download/[^"']+\.apk(?:\?[^"']*)?)["']""", RegexOption.IGNORE_CASE)
    private val HTML_SHA256_REGEX = Regex("""sha256[:=]\s*([a-fA-F0-9]{64})""", RegexOption.IGNORE_CASE)
    private val HTML_SIZE_REGEX = Regex("""\b(\d+(?:[.,]\d+)?)\s*(GiB|MiB|KiB|GB|MB|KB|B)\b""", RegexOption.IGNORE_CASE)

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

    fun expandedAssetsUrl(tagName: String): String {
        val encodedTag = URLEncoder.encode(tagName, "UTF-8").replace("+", "%20")
        return "https://github.com/Mandingam2/VMTube/releases/expanded_assets/$encodedTag"
    }

    fun parseGitHubAtomTvEntries(atomXml: String): List<TvAtomReleaseEntry> {
        if (atomXml.isBlank()) return emptyList()
        return ATOM_ENTRY_REGEX.findAll(atomXml)
            .mapNotNull { entryMatch ->
                val entryXml = entryMatch.groupValues[1]
                val linkMatch = ATOM_LINK_HREF_REGEX.find(entryXml) ?: return@mapNotNull null
                val releasePageUrl = linkMatch.groupValues[1]
                val rawTag = linkMatch.groupValues[2]
                val tagName = runCatching { URLDecoder.decode(rawTag, "UTF-8") }.getOrDefault(rawTag)
                val versionName = extractTvVersionFromTag(tagName) ?: return@mapNotNull null
                if (versionName.contains('-')) return@mapNotNull null

                val rawContent = ATOM_CONTENT_REGEX.find(entryXml)?.groupValues?.getOrNull(1).orEmpty()
                val changelog = unescapeHtmlToPlainText(rawContent)
                TvAtomReleaseEntry(
                    tagName = tagName,
                    versionName = versionName,
                    releasePageUrl = releasePageUrl,
                    changelog = changelog
                )
            }
            .sortedWith { a, b -> compareSemVer(b.versionName, a.versionName) }
            .toList()
    }

    fun parseExpandedAssetsHtml(html: String, changelogHint: String = ""): List<TvReleaseApkAsset> {
        if (html.isBlank()) return emptyList()
        return HTML_LI_REGEX.findAll(html)
            .mapNotNull { liMatch ->
                val liHtml = liMatch.groupValues[1]
                val rawHref = HTML_APK_HREF_REGEX.find(liHtml)?.groupValues?.getOrNull(1) ?: return@mapNotNull null
                val downloadUrl = if (rawHref.startsWith("/")) "https://github.com$rawHref" else rawHref
                val rawName = downloadUrl.substringAfterLast('/').substringBefore('?')
                val fileName = runCatching { URLDecoder.decode(rawName, "UTF-8") }.getOrDefault(rawName)
                if (!fileName.endsWith(".apk", ignoreCase = true)) return@mapNotNull null

                val sha256 = HTML_SHA256_REGEX.find(liHtml)?.groupValues?.getOrNull(1)?.lowercase()
                    ?: extractSha256ForFile(changelogHint, fileName)
                val plainRowText = liHtml.replace(Regex("<[^>]+>"), " ")
                val sizeBytes = parseApproximateByteSize(plainRowText)
                TvReleaseApkAsset(
                    name = fileName,
                    downloadUrl = downloadUrl,
                    sizeBytes = sizeBytes,
                    sha256 = sha256
                )
            }
            .toList()
    }

    fun buildTvUpdateFromAtomAndAssets(
        entry: TvAtomReleaseEntry,
        assets: List<TvReleaseApkAsset>,
        supportedAbis: List<String> = emptyList()
    ): TvUpdateInfo? {
        val selected = selectBestTvApkAsset(assets, supportedAbis) ?: return null
        val sha256 = selected.sha256 ?: extractSha256ForFile(entry.changelog, selected.name)
        return TvUpdateInfo(
            versionName = entry.versionName,
            tagName = entry.tagName,
            apkDownloadUrl = selected.downloadUrl,
            releasePageUrl = entry.releasePageUrl.ifBlank { TV_RELEASES_PAGE_URL },
            changelog = entry.changelog,
            apkSizeBytes = selected.sizeBytes,
            sha256 = sha256
        )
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

    private fun unescapeHtmlToPlainText(rawContent: String): String {
        if (rawContent.isBlank()) return ""
        val decodedHtml = decodeBasicEntities(rawContent)
        val withLineBreaks = decodedHtml
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</(?:p|div|h[1-6]|li)>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<li\b[^>]*>""", RegexOption.IGNORE_CASE), "- ")
            .replace(Regex("""<[^>]+>"""), "")
        return decodeBasicEntities(withLineBreaks)
            .lines()
            .joinToString("\n") { it.trim() }
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun decodeBasicEntities(text: String): String {
        return text
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
    }

    private fun parseApproximateByteSize(text: String): Long? {
        val match = HTML_SIZE_REGEX.find(text) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val unit = match.groupValues[2].lowercase()
        val multiplier = when (unit) {
            "b" -> 1.0
            "kb" -> 1_000.0
            "mb" -> 1_000_000.0
            "gb" -> 1_000_000_000.0
            "kib" -> 1_024.0
            "mib" -> 1_048_576.0
            "gib" -> 1_073_741_824.0
            else -> return null
        }
        return (value * multiplier).toLong().takeIf { it > 0L }
    }
}
