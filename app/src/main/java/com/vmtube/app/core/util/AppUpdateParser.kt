package com.vmtube.app.core.util

import com.vmtube.app.core.model.AppUpdateInfo
import com.vmtube.app.core.model.UpdateProviderKind
import java.net.URLDecoder
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class ResolvedUpdateEndpoint(
    val apiUrl: String,
    val baseRepoUrl: String,
    val providerKind: UpdateProviderKind,
    val providerLabel: String
)

data class ReleaseApkAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long? = null,
    val sha256: String? = null
)

data class GitHubAtomReleaseEntry(
    val tagName: String,
    val versionName: String,
    val releasePageUrl: String,
    val changelog: String
)

/**
 * Pure multi-source update parser supporting:
 * - IzzyOnDroid / F-Droid `index-v2.json` repositories
 * - Codeberg / Forgejo / Gitea Releases API
 * - GitHub Releases API (also compatible with GitHub Store / Obtainium)
 * - Custom `version.json` manifests
 */
object AppUpdateParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val GITHUB_REPO_REGEX = Regex("""^https?://(?:www\.)?github\.com/([^/\s]+)/([^/\s#?]+).*$""", RegexOption.IGNORE_CASE)
    private val GITHUB_API_REGEX = Regex("""^https?://api\.github\.com/repos/([^/\s]+)/([^/\s/]+)/releases.*$""", RegexOption.IGNORE_CASE)
    private val CODEBERG_REPO_REGEX = Regex("""^https?://(?:www\.)?codeberg\.org/([^/\s]+)/([^/\s#?]+).*$""", RegexOption.IGNORE_CASE)
    private val CODEBERG_API_REGEX = Regex("""^https?://codeberg\.org/api/v1/repos/([^/\s]+)/([^/\s/]+)/releases.*$""", RegexOption.IGNORE_CASE)
    private val SHA256_REGEX = Regex("""(?:sha256[:=]\s*)?([a-fA-F0-9]{64})""")
    private val MOBILE_TAG_REGEX = Regex("""^v?(\d+(?:\.\d+)*(?:-[0-9A-Za-z.-]+)?)$""", RegexOption.IGNORE_CASE)
    private val NON_MOBILE_APK_REGEX = Regex("""(^|[-_.\s])(tv|tvreceiver|cast|androidtv)([-_.\s]|$)""", RegexOption.IGNORE_CASE)
    private val ATOM_ENTRY_REGEX = Regex("""<entry\b[^>]*>([\s\S]*?)</entry>""", RegexOption.IGNORE_CASE)
    private val ATOM_LINK_HREF_REGEX = Regex("""<link\b[^>]*href=["']([^"']*/releases/tag/([^"'\s<>#?]+))["']""", RegexOption.IGNORE_CASE)
    private val ATOM_CONTENT_REGEX = Regex("""<content\b[^>]*>([\s\S]*?)</content>""", RegexOption.IGNORE_CASE)
    private val HTML_LI_REGEX = Regex("""<li\b[^>]*>([\s\S]*?)</li>""", RegexOption.IGNORE_CASE)
    private val HTML_APK_HREF_REGEX = Regex("""<a\b[^>]*href=["']([^"']*?/releases/download/[^"']+\.apk(?:\?[^"']*)?)["']""", RegexOption.IGNORE_CASE)
    private val HTML_SHA256_REGEX = Regex("""sha256[:=]\s*([a-fA-F0-9]{64})""", RegexOption.IGNORE_CASE)
    private val HTML_SIZE_REGEX = Regex("""\b(\d+(?:[.,]\d+)?)\s*(GiB|MiB|KiB|GB|MB|KB|B)\b""", RegexOption.IGNORE_CASE)

    fun resolveEndpoint(rawSource: String): ResolvedUpdateEndpoint? {
        val trimmed = rawSource.trim().removeSuffix("/")
        if (trimmed.isEmpty()) return null

        // Shorthand for IzzyOnDroid
        if (trimmed.equals("izzyondroid", ignoreCase = true) ||
            trimmed.equals("izzy", ignoreCase = true)
        ) {
            val base = "https://apt.izzysoft.de/fdroid/repo"
            return ResolvedUpdateEndpoint(
                apiUrl = "$base/index-v2.json",
                baseRepoUrl = base,
                providerKind = UpdateProviderKind.IZZY_ON_DROID,
                providerLabel = "IzzyOnDroid"
            )
        }

        // GitHub API URL
        GITHUB_API_REGEX.matchEntire(trimmed)?.let { m ->
            val owner = m.groupValues[1]
            val repo = m.groupValues[2].removeSuffix(".git")
            return ResolvedUpdateEndpoint(
                apiUrl = "https://api.github.com/repos/$owner/$repo/releases?per_page=50",
                baseRepoUrl = "https://github.com/$owner/$repo/releases",
                providerKind = UpdateProviderKind.GITHUB,
                providerLabel = "GitHub"
            )
        }

        // GitHub Repo URL
        GITHUB_REPO_REGEX.matchEntire(trimmed)?.let { m ->
            val owner = m.groupValues[1]
            val repo = m.groupValues[2].removeSuffix(".git")
            return ResolvedUpdateEndpoint(
                apiUrl = "https://api.github.com/repos/$owner/$repo/releases?per_page=50",
                baseRepoUrl = "https://github.com/$owner/$repo/releases",
                providerKind = UpdateProviderKind.GITHUB,
                providerLabel = "GitHub"
            )
        }

        // Codeberg API URL
        CODEBERG_API_REGEX.matchEntire(trimmed)?.let { m ->
            val owner = m.groupValues[1]
            val repo = m.groupValues[2].removeSuffix(".git")
            return ResolvedUpdateEndpoint(
                apiUrl = "https://codeberg.org/api/v1/repos/$owner/$repo/releases?limit=50",
                baseRepoUrl = "https://codeberg.org/$owner/$repo/releases",
                providerKind = UpdateProviderKind.CODEBERG,
                providerLabel = "Codeberg"
            )
        }

        // Codeberg Repo URL
        CODEBERG_REPO_REGEX.matchEntire(trimmed)?.let { m ->
            val owner = m.groupValues[1]
            val repo = m.groupValues[2].removeSuffix(".git")
            return ResolvedUpdateEndpoint(
                apiUrl = "https://codeberg.org/api/v1/repos/$owner/$repo/releases?limit=50",
                baseRepoUrl = "https://codeberg.org/$owner/$repo/releases",
                providerKind = UpdateProviderKind.CODEBERG,
                providerLabel = "Codeberg"
            )
        }

        // IzzyOnDroid / F-Droid repo URL or index-v2.json
        val lower = trimmed.lowercase()
        if ("izzysoft.de" in lower || lower.endsWith("/fdroid/repo") || lower.endsWith("/index-v2.json")) {
            val isIndex = lower.endsWith(".json")
            val base = if (isIndex) trimmed.substringBeforeLast("/") else trimmed
            val apiUrl = if (isIndex) trimmed else "$base/index-v2.json"
            val label = if ("izzysoft.de" in lower) "IzzyOnDroid" else "F-Droid"
            return ResolvedUpdateEndpoint(
                apiUrl = apiUrl,
                baseRepoUrl = base,
                providerKind = UpdateProviderKind.IZZY_ON_DROID,
                providerLabel = label
            )
        }

        // Custom JSON manifest URL
        if (lower.startsWith("https://") || lower.startsWith("http://")) {
            return ResolvedUpdateEndpoint(
                apiUrl = trimmed,
                baseRepoUrl = trimmed.substringBeforeLast("/"),
                providerKind = UpdateProviderKind.CUSTOM_JSON,
                providerLabel = "Custom JSON"
            )
        }

        return null
    }

    fun parseUpdatePayload(
        rawBody: String,
        endpoint: ResolvedUpdateEndpoint,
        packageName: String,
        preferredLanguage: String,
        supportedAbis: List<String>
    ): AppUpdateInfo? {
        val rootElement = runCatching { json.parseToJsonElement(rawBody) }.getOrNull() ?: return null
        return when (endpoint.providerKind) {
            UpdateProviderKind.IZZY_ON_DROID -> {
                val root = rootElement as? JsonObject ?: return null
                parseFdroidIndexV2(
                    root = root,
                    endpoint = endpoint,
                    packageName = packageName,
                    preferredLanguage = preferredLanguage,
                    supportedAbis = supportedAbis
                )
            }
            UpdateProviderKind.GITHUB, UpdateProviderKind.CODEBERG -> when (rootElement) {
                is JsonArray -> parseForgeReleaseList(
                    releases = rootElement,
                    endpoint = endpoint,
                    supportedAbis = supportedAbis
                )
                is JsonObject -> parseForgeRelease(
                    root = rootElement,
                    endpoint = endpoint,
                    supportedAbis = supportedAbis
                )
                else -> null
            }
            UpdateProviderKind.CUSTOM_JSON -> {
                val root = rootElement as? JsonObject ?: return null
                parseCustomJson(root, endpoint)
            }
        }
    }

    /**
     * Parses F-Droid / IzzyOnDroid `index-v2.json` for [packageName].
     */
    fun parseFdroidIndexV2(
        root: JsonObject,
        endpoint: ResolvedUpdateEndpoint,
        packageName: String,
        preferredLanguage: String,
        supportedAbis: List<String>
    ): AppUpdateInfo? {
        val packages = root["packages"] as? JsonObject ?: return null
        val pkgObj = packages[packageName] as? JsonObject ?: return null
        val versionsObj = pkgObj["versions"] as? JsonObject ?: return null

        val repoAddress = (root["repo"] as? JsonObject)
            ?.get("address")?.jsonPrimitive?.contentOrNull
            ?.removeSuffix("/")
            ?: endpoint.baseRepoUrl.removeSuffix("/")

        data class ParsedFdroidVersion(
            val versionName: String,
            val versionCode: Int,
            val fileName: String,
            val size: Long?,
            val sha256: String?,
            val changelog: String,
            val nativeCodes: List<String>
        )

        val candidates = versionsObj.values.mapNotNull { el ->
            val vObj = el as? JsonObject ?: return@mapNotNull null
            val manifest = vObj["manifest"] as? JsonObject ?: return@mapNotNull null
            val fileObj = vObj["file"] as? JsonObject ?: return@mapNotNull null
            val vName = manifest["versionName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val vCode = manifest["versionCode"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val fileName = fileObj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (vName.isBlank() || fileName.isBlank()) return@mapNotNull null
            val size = fileObj["size"]?.jsonPrimitive?.longOrNull
            val sha256 = fileObj["sha256"]?.jsonPrimitive?.contentOrNull?.trim()
            val nativeCodes = (manifest["nativecode"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
                .orEmpty()
            val whatsNewObj = vObj["whatsNew"] as? JsonObject
            val changelog = pickLocalizedText(whatsNewObj, preferredLanguage)
            ParsedFdroidVersion(vName, vCode, fileName, size, sha256, changelog, nativeCodes)
        }.filter { cand ->
            cand.nativeCodes.isEmpty() || supportedAbis.isEmpty() ||
                cand.nativeCodes.any { abi -> supportedAbis.any { it.equals(abi, ignoreCase = true) } }
        }

        val best = candidates.maxWithOrNull(
            compareBy<ParsedFdroidVersion> { it.versionCode }
                .thenBy { cand ->
                    if (cand.nativeCodes.isEmpty()) 0
                    else supportedAbis.indexOfFirst { abi -> cand.nativeCodes.any { it.equals(abi, ignoreCase = true) } }
                        .let { idx -> if (idx < 0) -1 else (100 - idx) }
                }
        ) ?: return null

        val cleanPath = best.fileName.removePrefix("/")
        val apkUrl = "$repoAddress/$cleanPath"
        val releasePage = if (endpoint.providerLabel.equals("IzzyOnDroid", ignoreCase = true)) {
            "https://apt.izzysoft.de/fdroid/index/apk/$packageName"
        } else {
            endpoint.baseRepoUrl
        }

        return AppUpdateInfo(
            versionName = normalizeVersionString(best.versionName),
            versionCode = best.versionCode,
            apkDownloadUrl = apkUrl,
            releasePageUrl = releasePage,
            changelog = best.changelog,
            apkSizeBytes = best.size,
            sha256 = best.sha256,
            providerKind = endpoint.providerKind,
            providerLabel = endpoint.providerLabel
        )
    }

    fun extractMobileVersionFromTag(raw: String): String? {
        return MOBILE_TAG_REGEX.matchEntire(raw.trim())
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    fun parseForgeReleaseList(
        releases: JsonArray,
        endpoint: ResolvedUpdateEndpoint,
        supportedAbis: List<String>
    ): AppUpdateInfo? {
        return releases.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            if (obj["draft"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
            if (obj["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
            parseForgeRelease(obj, endpoint, supportedAbis)
        }.maxWithOrNull { a, b -> compareSemVer(a.versionName, b.versionName) }
    }

    /**
     * Parses GitHub or Codeberg/Gitea single release JSON responses, filtering to mobile `v*` tags.
     */
    fun parseForgeRelease(
        root: JsonObject,
        endpoint: ResolvedUpdateEndpoint,
        supportedAbis: List<String>
    ): AppUpdateInfo? {
        if (root["draft"]?.jsonPrimitive?.booleanOrNull == true) return null
        val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val releaseName = root["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val versionName = extractMobileVersionFromTag(tagName.ifBlank { releaseName }) ?: return null

        val body = root["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val htmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull?.trim() ?: endpoint.baseRepoUrl
        val assetsArr = root["assets"] as? JsonArray ?: return null

        val apkAssets = assetsArr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val dlUrl = obj["browser_download_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (!name.endsWith(".apk", ignoreCase = true) || dlUrl.isBlank()) return@mapNotNull null
            val size = obj["size"]?.jsonPrimitive?.longOrNull
            val digestRaw = obj["digest"]?.jsonPrimitive?.contentOrNull?.trim()
            val sha = digestRaw?.let { extractSha256(it) }
            ReleaseApkAsset(name = name, downloadUrl = dlUrl, sizeBytes = size, sha256 = sha)
        }

        val chosen = selectBestApkAsset(apkAssets, supportedAbis) ?: return null
        val shaFromBody = chosen.sha256 ?: extractSha256ForFile(body, chosen.name)

        return AppUpdateInfo(
            versionName = versionName,
            versionCode = null,
            apkDownloadUrl = chosen.downloadUrl,
            releasePageUrl = htmlUrl,
            changelog = body,
            apkSizeBytes = chosen.sizeBytes,
            sha256 = shaFromBody,
            providerKind = endpoint.providerKind,
            providerLabel = endpoint.providerLabel
        )
    }

    /**
     * Parses a lightweight custom `version.json` / `update.json` manifest.
     */
    fun parseCustomJson(root: JsonObject, endpoint: ResolvedUpdateEndpoint): AppUpdateInfo? {
        val rawVersion = (root["versionName"] ?: root["version"] ?: root["tag_name"])
            ?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val versionName = normalizeVersionString(rawVersion)
        val versionCode = (root["versionCode"] ?: root["build"])?.jsonPrimitive?.intOrNull
        val apkUrl = (root["apkUrl"] ?: root["downloadUrl"] ?: root["url"])
            ?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (versionName.isBlank() || apkUrl.isBlank()) return null

        val changelog = (root["changelog"] ?: root["notes"] ?: root["body"])
            ?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val releaseUrl = (root["releaseUrl"] ?: root["html_url"])
            ?.jsonPrimitive?.contentOrNull?.trim()
        val sizeBytes = (root["sizeBytes"] ?: root["size"])?.jsonPrimitive?.longOrNull
        val sha256 = (root["sha256"])?.jsonPrimitive?.contentOrNull?.trim()?.let { extractSha256(it) }

        return AppUpdateInfo(
            versionName = versionName,
            versionCode = versionCode,
            apkDownloadUrl = apkUrl,
            releasePageUrl = releaseUrl,
            changelog = changelog,
            apkSizeBytes = sizeBytes,
            sha256 = sha256,
            providerKind = UpdateProviderKind.CUSTOM_JSON,
            providerLabel = endpoint.providerLabel
        )
    }

    fun selectBestApkAsset(assets: List<ReleaseApkAsset>, supportedAbis: List<String>): ReleaseApkAsset? {
        if (assets.isEmpty()) return null
        val mobileOnly = assets.filterNot { NON_MOBILE_APK_REGEX.containsMatchIn(it.name) }
        if (mobileOnly.isEmpty()) return null
        val nonDebug = mobileOnly.filterNot { it.name.contains("debug", ignoreCase = true) }
        val pool = nonDebug.ifEmpty { mobileOnly }

        // 1. Prefer exact ABI match in priority order (e.g. arm64-v8a first on modern Android)
        for (abi in supportedAbis) {
            val match = pool.firstOrNull { it.name.contains(abi, ignoreCase = true) }
            if (match != null) return match
        }
        // 2. Prefer universal / generic APK without an incompatible ABI suffix
        val knownAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        val universal = pool.firstOrNull { asset ->
            asset.name.contains("universal", ignoreCase = true) ||
                knownAbis.none { abi -> asset.name.contains(abi, ignoreCase = true) }
        }
        return universal ?: pool.first()
    }

    fun normalizeVersionString(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .trim()
    }

    /**
     * Returns `true` when the remote release is strictly newer than the installed app.
     */
    fun isNewerVersion(
        currentVersionName: String,
        currentVersionCode: Int,
        remoteVersionName: String,
        remoteVersionCode: Int?
    ): Boolean {
        if (remoteVersionCode != null && remoteVersionCode > 0) {
            if (remoteVersionCode > currentVersionCode) return true
            if (remoteVersionCode < currentVersionCode) return false
        }
        return compareSemVer(remoteVersionName, currentVersionName) > 0
    }

    fun compareSemVer(a: String, b: String): Int {
        val partsA = extractNumericVersionParts(a)
        val partsB = extractNumericVersionParts(b)
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        val preA = a.contains('-')
        val preB = b.contains('-')
        return when {
            !preA && preB -> 1   // stable 1.1.0 > 1.1.0-beta1
            preA && !preB -> -1
            else -> 0
        }
    }

    private fun extractNumericVersionParts(raw: String): List<Int> {
        val core = normalizeVersionString(raw).substringBefore('-').substringBefore('+')
        return core.split('.')
            .mapNotNull { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() }
    }

    private fun pickLocalizedText(obj: JsonObject?, preferredLanguage: String): String {
        if (obj == null || obj.isEmpty()) return ""
        val lang = preferredLanguage.lowercase()
        val preferredKeys = when {
            lang.startsWith("fr") -> listOf("fr-FR", "fr", "en-US", "en")
            else -> listOf("en-US", "en", "fr-FR", "fr")
        }
        for (k in preferredKeys) {
            val value = (obj[k] as? JsonPrimitive)?.contentOrNull?.trim()
            if (!value.isNullOrBlank()) return value
        }
        return obj.values.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
            .orEmpty()
    }

    fun githubReleasesAtomUrl(endpoint: ResolvedUpdateEndpoint): String {
        return "${githubReleasesBaseUrl(endpoint)}.atom"
    }

    fun githubExpandedAssetsUrl(endpoint: ResolvedUpdateEndpoint, tagName: String): String {
        val encodedTag = URLEncoder.encode(tagName, "UTF-8").replace("+", "%20")
        return "${githubReleasesBaseUrl(endpoint)}/expanded_assets/$encodedTag"
    }

    fun parseGitHubAtomMobileEntries(atomXml: String): List<GitHubAtomReleaseEntry> {
        if (atomXml.isBlank()) return emptyList()
        return ATOM_ENTRY_REGEX.findAll(atomXml)
            .mapNotNull { entryMatch ->
                val entryXml = entryMatch.groupValues[1]
                val linkMatch = ATOM_LINK_HREF_REGEX.find(entryXml) ?: return@mapNotNull null
                val releasePageUrl = linkMatch.groupValues[1]
                val rawTag = linkMatch.groupValues[2]
                val tagName = runCatching { URLDecoder.decode(rawTag, "UTF-8") }.getOrDefault(rawTag)
                val versionName = extractMobileVersionFromTag(tagName) ?: return@mapNotNull null
                if (versionName.contains('-')) return@mapNotNull null

                val rawContent = ATOM_CONTENT_REGEX.find(entryXml)?.groupValues?.getOrNull(1).orEmpty()
                val changelog = unescapeHtmlToPlainText(rawContent)
                GitHubAtomReleaseEntry(
                    tagName = tagName,
                    versionName = versionName,
                    releasePageUrl = releasePageUrl,
                    changelog = changelog
                )
            }
            .sortedWith { a, b -> compareSemVer(b.versionName, a.versionName) }
            .toList()
    }

    fun parseGitHubExpandedAssetsHtml(html: String, changelogHint: String = ""): List<ReleaseApkAsset> {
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
                ReleaseApkAsset(
                    name = fileName,
                    downloadUrl = downloadUrl,
                    sizeBytes = sizeBytes,
                    sha256 = sha256
                )
            }
            .toList()
    }

    fun buildUpdateFromGitHubAtomAndAssets(
        entry: GitHubAtomReleaseEntry,
        assets: List<ReleaseApkAsset>,
        endpoint: ResolvedUpdateEndpoint,
        supportedAbis: List<String> = emptyList()
    ): AppUpdateInfo? {
        val chosen = selectBestApkAsset(assets, supportedAbis) ?: return null
        val shaFromBody = chosen.sha256 ?: extractSha256ForFile(entry.changelog, chosen.name)
        return AppUpdateInfo(
            versionName = entry.versionName,
            versionCode = null,
            apkDownloadUrl = chosen.downloadUrl,
            releasePageUrl = entry.releasePageUrl.ifBlank { endpoint.baseRepoUrl },
            changelog = entry.changelog,
            apkSizeBytes = chosen.sizeBytes,
            sha256 = shaFromBody,
            providerKind = endpoint.providerKind,
            providerLabel = endpoint.providerLabel
        )
    }

    private fun githubReleasesBaseUrl(endpoint: ResolvedUpdateEndpoint): String {
        val trimmed = endpoint.baseRepoUrl.trimEnd('/')
        return if (trimmed.endsWith("/releases", ignoreCase = true)) trimmed else "$trimmed/releases"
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
