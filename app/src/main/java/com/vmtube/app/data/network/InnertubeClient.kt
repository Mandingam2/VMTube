package com.vmtube.app.data.network

import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.AudioStreamOption
import com.vmtube.app.core.model.AudioTrackOption
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.FeedShelf
import com.vmtube.app.core.model.GoogleAccountInfo
import com.vmtube.app.core.model.HomeFeedPage
import com.vmtube.app.core.model.LikeRating
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.MediaSearchPage
import com.vmtube.app.core.model.MusicSearchFilter
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.PlaylistDetails
import com.vmtube.app.core.model.ResolvedMediaInfo
import com.vmtube.app.core.model.SubtitleCue
import com.vmtube.app.core.model.SubtitleTrackOption
import com.vmtube.app.core.model.VideoStreamOption
import com.vmtube.app.core.util.CounterpartMatcher
import com.vmtube.app.core.util.MusicSearchRanker
import com.vmtube.app.core.util.ParsedInput
import com.vmtube.app.core.util.StoryboardParser
import com.vmtube.app.core.util.SubtitleParser
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.core.util.YouTubeCookieSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

class InnertubeAuthException(message: String) : IllegalStateException(message)

data class CounterpartMatch(
    val audioId: String? = null,
    val audioThumbnailUrl: String? = null,
    val videoId: String? = null,
    val videoThumbnailUrl: String? = null,
    val album: String? = null
)

class InnertubeClient(
    private val httpClient: OkHttpClient,
    private val logger: AppLogger
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private data class CachedFastPlayer(
        val info: ResolvedMediaInfo,
        val expiresAtMs: Long
    )

    private data class VisitorContext(
        val visitorData: String,
        val apiKey: String,
        val expiresAtMs: Long
    )

    private data class FastPlayerClientSpec(
        val clientName: String,
        val clientVersion: String,
        val clientId: String,
        val deviceMake: String,
        val deviceModel: String,
        val osName: String,
        val osVersion: String,
        val userAgent: String,
        val androidSdkVersion: Int? = null,
        val sendOriginReferer: Boolean = false
    )

    private data class FastPlayerAttemptResult(
        val info: ResolvedMediaInfo?,
        val diagnostic: String
    )

    private val fastPlayerCache = ConcurrentHashMap<String, CachedFastPlayer>()
    private val clientVisitorCache = ConcurrentHashMap<String, Pair<String, Long>>()
    private val counterpartCache = ConcurrentHashMap<String, CounterpartMatch>()
    private val visitorContextLock = Any()
    @Volatile
    private var cachedVisitorContext: VisitorContext? = null
    @Volatile
    private var preferAuthFastPlayerUntilMs: Long = 0L

    suspend fun warmUp() {
        withContext(Dispatchers.IO) {
            runCatching { ensureVisitorContext() }
        }
    }

    private fun invalidateVisitorContext(failedVisitorData: String?) {
        synchronized(visitorContextLock) {
            val cur = cachedVisitorContext ?: return
            if (failedVisitorData.isNullOrBlank() || cur.visitorData == failedVisitorData) {
                cachedVisitorContext = null
            }
        }
    }

    private fun fetchVisitorDataForClient(
        clientName: String,
        clientVersion: String,
        userAgent: String,
        hl: String,
        gl: String
    ): String? = runCatching {
        val payload = buildJsonObject {
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", clientName)
                    put("clientVersion", clientVersion)
                    put("hl", hl)
                    put("gl", gl)
                })
            })
        }
        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
            .header("User-Agent", userAgent)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            root["responseContext"]?.objOrNull()?.get("visitorData")?.strOrNull()?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    private fun getOrFetchClientVisitorData(
        spec: FastPlayerClientSpec,
        hl: String,
        gl: String,
        fallbackVisitorData: String?
    ): String? {
        val now = System.currentTimeMillis()
        val cacheKey = "${spec.clientName}:$hl:$gl"
        clientVisitorCache[cacheKey]?.let { (vd, expiresAt) ->
            if (now < expiresAt && vd.isNotBlank()) return vd
        }
        val fresh = fetchVisitorDataForClient(spec.clientName, spec.clientVersion, spec.userAgent, hl, gl)
        if (!fresh.isNullOrBlank()) {
            clientVisitorCache[cacheKey] = fresh to (System.currentTimeMillis() + VISITOR_CONTEXT_TTL_MS)
            return fresh
        }
        return fallbackVisitorData?.takeIf { it.isNotBlank() }
    }

    private fun ensureVisitorContext(forceRefresh: Boolean = false): VisitorContext? {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            cachedVisitorContext?.let { existing ->
                if (now < existing.expiresAtMs && existing.visitorData.isNotBlank()) {
                    return existing
                }
            }
        }
        synchronized(visitorContextLock) {
            val checkTime = System.currentTimeMillis()
            if (!forceRefresh) {
                cachedVisitorContext?.let { existing ->
                    if (checkTime < existing.expiresAtMs && existing.visitorData.isNotBlank()) {
                        return existing
                    }
                }
            }

            // Primary fast path: lightweight ~500-byte JSON visitor_id endpoint
            val fastContext = fetchVisitorDataForClient(
                clientName = "VISIONOS",
                clientVersion = VISIONOS_CLIENT_VERSION,
                userAgent = VISIONOS_USER_AGENT,
                hl = "fr",
                gl = "FR"
            )?.let { vd ->
                VisitorContext(
                    visitorData = vd,
                    apiKey = cachedVisitorContext?.apiKey.orEmpty(),
                    expiresAtMs = System.currentTimeMillis() + VISITOR_CONTEXT_TTL_MS
                )
            }

            if (fastContext != null) {
                cachedVisitorContext = fastContext
                return fastContext
            }

            // Secondary HTML fallback: read at most the first ~200 KB and stop as soon as visitorData + apiKey appear
            val htmlFallback = runCatching {
                val req = Request.Builder()
                    .url("https://www.youtube.com/")
                    .header("User-Agent", DESKTOP_USER_AGENT)
                    .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val reader = resp.body?.charStream() ?: return@use null
                    reader.use { r ->
                        val maxChars = 200 * 1024
                        val sb = StringBuilder(65536)
                        val buf = CharArray(8192)
                        var vd = ""
                        var key = ""
                        while (sb.length < maxChars) {
                            val n = r.read(buf)
                            if (n <= 0) break
                            sb.append(buf, 0, n)
                            val chunk = sb.toString()
                            if (vd.isBlank()) {
                                vd = (VISITOR_DATA_REGEX.find(chunk) ?: VISITOR_DATA_ALT_REGEX.find(chunk))
                                    ?.groupValues?.getOrNull(1).orEmpty()
                            }
                            if (key.isBlank()) {
                                key = API_KEY_REGEX.find(chunk)?.groupValues?.getOrNull(1).orEmpty()
                            }
                            if (vd.isNotBlank() && key.isNotBlank()) break
                        }
                        if (vd.isNotBlank()) {
                            VisitorContext(
                                visitorData = vd,
                                apiKey = key,
                                expiresAtMs = System.currentTimeMillis() + VISITOR_CONTEXT_TTL_MS
                            )
                        } else null
                    }
                }
            }.getOrNull()

            if (htmlFallback != null) {
                cachedVisitorContext = htmlFallback
            }
            return htmlFallback ?: cachedVisitorContext
        }
    }

    suspend fun fetchHomeFeed(
        mode: ContentMode,
        language: String,
        cookieHeader: String?
    ): List<FeedShelf> = fetchHomeFeedPage(mode, language, cookieHeader).shelves

    suspend fun fetchHomeFeedPage(
        mode: ContentMode,
        language: String,
        cookieHeader: String?
    ): HomeFeedPage = withContext(Dispatchers.IO) {
        val browseId = if (mode == ContentMode.YOUTUBE_MUSIC) "FEmusic_home" else "FEwhat_to_watch"
        val body = buildClientPayload(mode, language) {
            put("browseId", browseId)
        }
        val cleanCookie = YouTubeCookieSanitizer.sanitize(cookieHeader).takeIf { it.isNotBlank() }
        val response = runCatching {
            postInnertube(mode, "browse", body, cleanCookie, language)
        }.onFailure { err ->
            logger.warn("InnertubeClient", "Home browse $browseId failed for $mode (auth=${cleanCookie != null})", err)
        }.getOrNull()
        val parsed = if (response != null) parseHomeResponsePage(response, mode) else HomeFeedPage()
        if (parsed.shelves.isNotEmpty()) {
            logger.info(
                "InnertubeClient",
                "Home feed $browseId ($mode, auth=${cleanCookie != null}) -> ${parsed.shelves.size} shelves (hasCont=${parsed.continuationToken != null})"
            )
            return@withContext parsed
        }

        // If authenticated browse failed (e.g. HTTP 401), try guest home browse before trending/topic fallback
        if (cleanCookie != null) {
            val guestResp = runCatching {
                postInnertube(mode, "browse", body, null, language)
            }.getOrNull()
            val guestParsed = if (guestResp != null) parseHomeResponsePage(guestResp, mode) else HomeFeedPage()
            if (guestParsed.shelves.isNotEmpty()) {
                return@withContext guestParsed
            }
        }

        // Guest fallback: populate shelves via explore/trending or curated topic searches
        val fallbackBrowseId = if (mode == ContentMode.YOUTUBE_MUSIC) "FEmusic_explore" else "FEtrending"
        val exploreResp = runCatching {
            postInnertube(mode, "browse", buildClientPayload(mode, language) {
                put("browseId", fallbackBrowseId)
            }, cleanCookie, language, fallbackUnauthenticatedOn401 = true)
        }.getOrNull()
        val exploreParsed = if (exploreResp != null) parseHomeResponsePage(exploreResp, mode) else HomeFeedPage()
        if (exploreParsed.shelves.isNotEmpty()) {
            return@withContext exploreParsed
        }

        val topicQueries = if (mode == ContentMode.YOUTUBE_MUSIC) {
            if (language == "fr") {
                listOf("Top Hits France" to "hits france", "Chill & Lo-Fi" to "lofi beats", "Rap & Pop" to "pop rap 2026")
            } else {
                listOf("Top Hits" to "top music hits 2026", "Chill & Lo-Fi" to "lofi chill beats", "Electronic & Pop" to "new pop electronic")
            }
        } else {
            if (language == "fr") {
                listOf("Tendances & Clips" to "clips musique tendances", "Tech & Découvertes" to "high tech test fr", "Podcasts & Gaming" to "gaming france")
            } else {
                listOf("Trending Videos" to "trending music video 2026", "Tech & Science" to "tech review 2026", "Gaming & Live" to "gaming highlights")
            }
        }

        val topicShelves = topicQueries.map { (shelfTitle, q) ->
            async {
                val items = runCatching { search(q, mode, language, cleanCookie).take(12) }
                    .getOrDefault(emptyList())
                if (items.isNotEmpty()) {
                    FeedShelf(
                        id = "topic_${q.hashCode()}",
                        title = shelfTitle,
                        items = items,
                        isHorizontal = true
                    )
                } else null
            }
        }.awaitAll().filterNotNull()
        HomeFeedPage(shelves = topicShelves, continuationToken = null)
    }

    suspend fun fetchHomeFeedContinuation(
        continuationToken: String,
        mode: ContentMode,
        language: String,
        cookieHeader: String?
    ): HomeFeedPage = withContext(Dispatchers.IO) {
        val cleanToken = continuationToken.trim()
        if (cleanToken.isEmpty()) return@withContext HomeFeedPage()
        val body = buildClientPayload(mode, language) {
            put("continuation", cleanToken)
        }
        val cleanCookie = YouTubeCookieSanitizer.sanitize(cookieHeader).takeIf { it.isNotBlank() }
        val root = runCatching {
            postInnertube(
                mode = mode,
                endpoint = "browse",
                payload = body,
                cookieHeader = cleanCookie,
                language = language,
                fallbackUnauthenticatedOn401 = true
            )
        }.onFailure { err ->
            logger.warn("InnertubeClient", "Home continuation failed for $mode", err)
        }.getOrNull() ?: return@withContext HomeFeedPage()

        parseHomeContinuationResponse(root, mode)
    }

    /**
     * Fetches related / up-next videos or tracks for a given [videoId] via Innertube `/next`,
     * used to build personalized local-history recommendations.
     */
    suspend fun fetchRelatedItems(
        videoId: String,
        mode: ContentMode,
        language: String,
        cookieHeader: String? = null,
        limit: Int = 14
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext emptyList()
        runCatching {
            val body = buildClientPayload(mode, language) {
                put("videoId", videoId)
                if (mode == ContentMode.YOUTUBE_MUSIC) {
                    put("playlistId", "RDAMVM$videoId")
                    put("isAudioOnly", true)
                }
            }
            val root = postInnertube(
                mode = mode,
                endpoint = "next",
                payload = body,
                cookieHeader = cookieHeader,
                language = language,
                fallbackUnauthenticatedOn401 = true
            )
            val out = mutableListOf<MediaItem>()
            val seen = hashSetOf(videoId)
            if (mode == ContentMode.YOUTUBE_MUSIC) {
                collectMusicPanelEntries(root, out, seen, limit)
                if (out.isEmpty()) {
                    collectMusicListItems(root, out, seen, ContentMode.YOUTUBE_MUSIC, MediaKind.UNKNOWN)
                    collectMusicTwoRowItems(root, out, seen, ContentMode.YOUTUBE_MUSIC, MediaKind.UNKNOWN)
                }
            } else {
                collectYouTubeItems(root, out, seen, ContentMode.YOUTUBE)
            }
            out.filterNot { it.isPlaylist || it.id == videoId }.take(limit)
        }.onFailure { err ->
            logger.warn("InnertubeClient", "fetchRelatedItems failed for $videoId ($mode)", err)
        }.getOrDefault(emptyList())
    }

    /**
     * Officially reports playback to YouTube / YouTube Music watch history using the
     * authenticated Innertube `/player` `playbackTracking` endpoints (`videostatsPlaybackUrl`
     * + `videostatsWatchtimeUrl`) so Google recommendations adapt to videos watched in VMTube.
     */
    suspend fun reportWatchHistory(
        videoId: String,
        mode: ContentMode,
        language: String,
        cookieHeader: String?,
        watchedSeconds: Long = 15L,
        durationSeconds: Long? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanCookie = YouTubeCookieSanitizer.sanitize(cookieHeader).takeIf { it.isNotBlank() }
            ?: return@withContext false
        if (videoId.isBlank()) return@withContext false

        runCatching {
            val payload = buildClientPayload(mode, language) {
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
            val root = postInnertube(
                mode = mode,
                endpoint = "player",
                payload = payload,
                cookieHeader = cleanCookie,
                language = language,
                fallbackUnauthenticatedOn401 = false
            )
            val tracking = root["playbackTracking"]?.objOrNull() ?: return@runCatching false
            val playbackBase = tracking["videostatsPlaybackUrl"]?.objOrNull()?.get("baseUrl")?.strOrNull().orEmpty()
            val watchtimeBase = tracking["videostatsWatchtimeUrl"]?.objOrNull()?.get("baseUrl")?.strOrNull().orEmpty()
            if (playbackBase.isBlank() && watchtimeBase.isBlank()) return@runCatching false

            val origin = if (mode == ContentMode.YOUTUBE_MUSIC) "https://music.youtube.com" else "https://www.youtube.com"
            val clientName = if (mode == ContentMode.YOUTUBE_MUSIC) "WEB_REMIX" else "WEB"
            val clientVer = if (mode == ContentMode.YOUTUBE_MUSIC) YTM_CLIENT_VERSION else YT_CLIENT_VERSION
            val cpn = buildClientPlaybackNonce()
            val totalLen = (durationSeconds ?: root["videoDetails"]?.objOrNull()?.get("lengthSeconds")?.strOrNull()?.toLongOrNull() ?: 180L)
                .coerceAtLeast(1L)
            val etSec = watchedSeconds.coerceIn(5L, totalLen)

            var anyOk = false
            if (playbackBase.isNotBlank()) {
                val sep = if ('?' in playbackBase) "&" else "?"
                val url = "${playbackBase}${sep}ver=2&c=$clientName&cver=$clientVer&cpn=$cpn&hl=$language"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", DESKTOP_USER_AGENT)
                    .header("Origin", origin)
                    .header("Referer", "$origin/watch?v=$videoId")
                    .header("Cookie", cleanCookie)
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful || resp.code == 204) anyOk = true
                }
            }
            if (watchtimeBase.isNotBlank()) {
                val sep = if ('?' in watchtimeBase) "&" else "?"
                val url = "${watchtimeBase}${sep}ver=2&c=$clientName&cver=$clientVer&cpn=$cpn&st=0&et=$etSec&cmt=$etSec&len=$totalLen&state=playing&final=1&hl=$language"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", DESKTOP_USER_AGENT)
                    .header("Origin", origin)
                    .header("Referer", "$origin/watch?v=$videoId")
                    .header("Cookie", cleanCookie)
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful || resp.code == 204) anyOk = true
                }
            }
            if (anyOk) {
                logger.info("InnertubeClient", "Synced watch history to Google for $videoId ($mode, ${etSec}s)")
            }
            anyOk
        }.onFailure { err ->
            logger.warn("InnertubeClient", "reportWatchHistory failed for $videoId", err)
        }.getOrDefault(false)
    }

    private fun buildClientPlaybackNonce(): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val rnd = java.security.SecureRandom()
        return buildString(16) {
            repeat(16) { append(alphabet[rnd.nextInt(alphabet.length)]) }
        }
    }

    suspend fun search(
        query: String,
        mode: ContentMode,
        language: String,
        cookieHeader: String?,
        musicFilter: MusicSearchFilter = MusicSearchFilter.ALL,
        allowYouTubeFallback: Boolean = true
    ): List<MediaItem> = searchPage(query, mode, language, cookieHeader, musicFilter, allowYouTubeFallback).items

    suspend fun searchPage(
        query: String,
        mode: ContentMode,
        language: String,
        cookieHeader: String?,
        musicFilter: MusicSearchFilter = MusicSearchFilter.ALL,
        allowYouTubeFallback: Boolean = true
    ): MediaSearchPage = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().replace(Regex("\\s+"), " ")
        if (cleanQuery.isEmpty()) return@withContext MediaSearchPage()

        fun buildSearchBody(
            q: String,
            targetMode: ContentMode = mode,
            targetFilter: MusicSearchFilter = musicFilter,
            overrideParams: String? = null
        ) = buildClientPayload(targetMode, language) {
            put("query", q)
            if (overrideParams != null) {
                put("params", overrideParams)
            } else if (targetMode == ContentMode.YOUTUBE_MUSIC) {
                when (targetFilter) {
                    MusicSearchFilter.SONGS -> put("params", YTM_SEARCH_PARAMS_SONGS)
                    MusicSearchFilter.VIDEOS -> put("params", YTM_SEARCH_PARAMS_VIDEOS)
                    MusicSearchFilter.PLAYLISTS -> put("params", YTM_SEARCH_PARAMS_PLAYLISTS)
                    MusicSearchFilter.ALL -> Unit
                }
            } else if (targetFilter == MusicSearchFilter.PLAYLISTS) {
                put("params", YT_SEARCH_PARAMS_PLAYLISTS)
            }
        }

        val cleanCookie = YouTubeCookieSanitizer.sanitize(cookieHeader).takeIf { it.isNotBlank() }

        if (mode == ContentMode.YOUTUBE_MUSIC && musicFilter != MusicSearchFilter.PLAYLISTS) {
            val page = searchYouTubeMusicPage(
                cleanQuery = cleanQuery,
                musicFilter = musicFilter,
                language = language,
                cleanCookie = cleanCookie,
                allowYouTubeFallback = allowYouTubeFallback
            )
            logger.info(
                "InnertubeClient",
                "Search '$cleanQuery' ($mode, filter=$musicFilter, auth=${cleanCookie != null}) -> ${page.items.size} items (hasCont=${page.continuationToken != null})"
            )
            return@withContext page
        }

        val body = buildSearchBody(cleanQuery, mode, musicFilter, null)
        var root = postInnertube(
            mode = mode,
            endpoint = "search",
            payload = body,
            cookieHeader = cleanCookie,
            language = language,
            fallbackUnauthenticatedOn401 = true
        )
        var page = parseSearchResponsePage(root, mode, musicFilter, cleanQuery, isContinuation = false)

        if (mode == ContentMode.YOUTUBE_MUSIC && musicFilter == MusicSearchFilter.PLAYLISTS && page.items.isEmpty()) {
            val featuredRoot = runCatching {
                postInnertube(
                    mode = mode,
                    endpoint = "search",
                    payload = buildSearchBody(cleanQuery, mode, musicFilter, YTM_SEARCH_PARAMS_FEATURED_PLAYLISTS),
                    cookieHeader = cleanCookie,
                    language = language,
                    fallbackUnauthenticatedOn401 = true
                )
            }.getOrNull()
            if (featuredRoot != null) {
                root = featuredRoot
                page = parseSearchResponsePage(featuredRoot, mode, musicFilter, cleanQuery, isContinuation = false)
            }
        }

        if (page.items.isEmpty() && cleanCookie != null) {
            val guestRoot = runCatching {
                postInnertube(
                    mode = mode,
                    endpoint = "search",
                    payload = body,
                    cookieHeader = null,
                    language = language,
                    fallbackUnauthenticatedOn401 = false
                )
            }.getOrNull()
            if (guestRoot != null) {
                val guestPage = parseSearchResponsePage(guestRoot, mode, musicFilter, cleanQuery, isContinuation = false)
                if (guestPage.items.isNotEmpty()) {
                    root = guestRoot
                    page = guestPage
                }
            }
        }

        if (page.items.isEmpty()) {
            val corrected = extractCorrectedSearchQuery(root)
            if (!corrected.isNullOrBlank() && !corrected.equals(cleanQuery, ignoreCase = true)) {
                val correctedRoot = runCatching {
                    postInnertube(
                        mode = mode,
                        endpoint = "search",
                        payload = buildSearchBody(corrected, mode, musicFilter, null),
                        cookieHeader = cleanCookie,
                        language = language,
                        fallbackUnauthenticatedOn401 = true
                    )
                }.getOrNull()
                if (correctedRoot != null) {
                    val correctedPage = parseSearchResponsePage(
                        correctedRoot,
                        mode,
                        musicFilter,
                        corrected,
                        isContinuation = false
                    )
                    if (correctedPage.items.isNotEmpty()) {
                        page = correctedPage
                    }
                }
            }
        }

        logger.info(
            "InnertubeClient",
            "Search '$cleanQuery' ($mode, filter=$musicFilter, auth=${cleanCookie != null}) -> ${page.items.size} items (hasCont=${page.continuationToken != null})"
        )
        page
    }

    internal suspend fun searchYouTubeMusicPage(
        cleanQuery: String,
        musicFilter: MusicSearchFilter,
        language: String,
        cleanCookie: String?,
        allowYouTubeFallback: Boolean = true
    ): MediaSearchPage = withContext(Dispatchers.IO) {
        fun buildSearchBody(q: String, targetFilter: MusicSearchFilter): JsonObject =
            buildClientPayload(ContentMode.YOUTUBE_MUSIC, language) {
                put("query", q)
                when (targetFilter) {
                    MusicSearchFilter.SONGS -> put("params", YTM_SEARCH_PARAMS_SONGS)
                    MusicSearchFilter.VIDEOS -> put("params", YTM_SEARCH_PARAMS_VIDEOS)
                    MusicSearchFilter.PLAYLISTS -> put("params", YTM_SEARCH_PARAMS_PLAYLISTS)
                    MusicSearchFilter.ALL -> Unit
                }
            }

        suspend fun fetchYtmPair(
            q: String,
            cookie: String?
        ): Pair<JsonObject, JsonObject?> {
            if (musicFilter == MusicSearchFilter.ALL) {
                val allDef = async {
                    postInnertube(
                        mode = ContentMode.YOUTUBE_MUSIC,
                        endpoint = "search",
                        payload = buildSearchBody(q, MusicSearchFilter.ALL),
                        cookieHeader = cookie,
                        language = language,
                        fallbackUnauthenticatedOn401 = cookie != null
                    )
                }
                val songsDef = async {
                    runCatching {
                        postInnertube(
                            mode = ContentMode.YOUTUBE_MUSIC,
                            endpoint = "search",
                            payload = buildSearchBody(q, MusicSearchFilter.SONGS),
                            cookieHeader = cookie,
                            language = language,
                            fallbackUnauthenticatedOn401 = cookie != null
                        )
                    }.getOrNull()
                }
                return allDef.await() to songsDef.await()
            } else {
                val single = postInnertube(
                    mode = ContentMode.YOUTUBE_MUSIC,
                    endpoint = "search",
                    payload = buildSearchBody(q, musicFilter),
                    cookieHeader = cookie,
                    language = language,
                    fallbackUnauthenticatedOn401 = cookie != null
                )
                return single to null
            }
        }

        fun parsePair(
            primaryRoot: JsonObject,
            songsRoot: JsonObject?,
            q: String
        ): Pair<ParsedMusicSearchPage, ParsedMusicSearchPage?> {
            val primaryDetailed = parseMusicSearchResponseDetailed(
                root = primaryRoot,
                musicFilter = musicFilter,
                query = q,
                isContinuation = false
            )
            val songsDetailed = songsRoot?.let {
                parseMusicSearchResponseDetailed(
                    root = it,
                    musicFilter = MusicSearchFilter.SONGS,
                    query = q,
                    isContinuation = false
                )
            }
            return primaryDetailed to songsDetailed
        }

        fun hasAny(pair: Pair<ParsedMusicSearchPage, ParsedMusicSearchPage?>): Boolean {
            return pair.first.isNotEmpty() || (pair.second?.isNotEmpty() == true)
        }

        var effectiveQuery = cleanQuery
        var (primaryRoot, songsRoot) = fetchYtmPair(effectiveQuery, cleanCookie)
        var parsedPair = parsePair(primaryRoot, songsRoot, effectiveQuery)

        if (!hasAny(parsedPair) && cleanCookie != null) {
            runCatching { fetchYtmPair(effectiveQuery, null) }.getOrNull()?.let { (guestPrimary, guestSongs) ->
                val guestParsed = parsePair(guestPrimary, guestSongs, effectiveQuery)
                if (hasAny(guestParsed)) {
                    primaryRoot = guestPrimary
                    songsRoot = guestSongs
                    parsedPair = guestParsed
                }
            }
        }

        if (!hasAny(parsedPair)) {
            val corrected = extractCorrectedSearchQuery(primaryRoot)
                ?: songsRoot?.let(::extractCorrectedSearchQuery)
            if (!corrected.isNullOrBlank() && !corrected.equals(effectiveQuery, ignoreCase = true)) {
                runCatching { fetchYtmPair(corrected, cleanCookie) }.getOrNull()?.let { (corrPrimary, corrSongs) ->
                    val corrParsed = parsePair(corrPrimary, corrSongs, corrected)
                    if (hasAny(corrParsed)) {
                        effectiveQuery = corrected
                        parsedPair = corrParsed
                    }
                }
            }
        }

        val (primaryDetailed, songsDetailed) = parsedPair
        val candidateMap = linkedMapOf<String, MusicSearchRanker.MusicSearchCandidate>()

        fun upsertCandidate(
            item: MediaItem,
            serverIndex: Int,
            isFromSongsShelf: Boolean = false,
            isCardMain: Boolean = false,
            isCardSubRow: Boolean = false
        ) {
            val existing = candidateMap[item.id]
            if (existing == null) {
                candidateMap[item.id] = MusicSearchRanker.MusicSearchCandidate(
                    item = item,
                    serverIndex = serverIndex,
                    isFromSongsShelf = isFromSongsShelf,
                    isCardMain = isCardMain,
                    isCardSubRow = isCardSubRow
                )
            } else if (!isCardSubRow) {
                val mergedItem = MusicSearchRanker.mergeItemMetadata(existing.item, item)
                candidateMap[item.id] = existing.copy(
                    item = mergedItem,
                    isFromSongsShelf = existing.isFromSongsShelf || isFromSongsShelf,
                    isCardMain = existing.isCardMain || isCardMain,
                    isCardSubRow = false
                )
            }
        }

        if (musicFilter == MusicSearchFilter.ALL) {
            songsDetailed?.primaryItems?.forEachIndexed { idx, item ->
                upsertCandidate(item, serverIndex = idx, isFromSongsShelf = true)
            }
            primaryDetailed.cardMainItems.forEachIndexed { idx, item ->
                upsertCandidate(item, serverIndex = idx, isCardMain = true)
            }
            primaryDetailed.primaryItems.forEachIndexed { idx, item ->
                upsertCandidate(item, serverIndex = idx)
            }
            primaryDetailed.cardSubItems.forEachIndexed { idx, item ->
                if (item.id !in candidateMap) {
                    upsertCandidate(item, serverIndex = idx, isCardSubRow = true)
                }
            }
        } else {
            val isSongs = musicFilter == MusicSearchFilter.SONGS
            primaryDetailed.cardMainItems.forEachIndexed { idx, item ->
                upsertCandidate(item, serverIndex = idx, isCardMain = true)
            }
            primaryDetailed.primaryItems.forEachIndexed { idx, item ->
                upsertCandidate(item, serverIndex = idx, isFromSongsShelf = isSongs)
            }
            primaryDetailed.cardSubItems.forEachIndexed { idx, item ->
                if (item.id !in candidateMap) {
                    upsertCandidate(item, serverIndex = idx, isCardSubRow = true)
                }
            }
        }

        if (allowYouTubeFallback && !MusicSearchRanker.hasStrongOfficialMatch(candidateMap.values.toList(), effectiveQuery)) {
            val ytItems = runCatching {
                fetchYouTubeFallbackItems(effectiveQuery, language, cleanCookie)
            }.getOrDefault(emptyList())
            val fallbacks = MusicSearchRanker.selectOfficialYouTubeFallbacks(ytItems, effectiveQuery)
            val fallbackKind = if (musicFilter == MusicSearchFilter.SONGS) MediaKind.SONG else MediaKind.VIDEO
            fallbacks.forEachIndexed { idx, fb ->
                val ytmFallbackItem = fb.copy(
                    contentMode = ContentMode.YOUTUBE_MUSIC,
                    mediaKind = fallbackKind,
                    url = MediaItem.buildWatchUrl(fb.id, ContentMode.YOUTUBE_MUSIC, null)
                )
                val existing = candidateMap[ytmFallbackItem.id]
                if (existing == null || existing.isCardSubRow) {
                    candidateMap[ytmFallbackItem.id] = MusicSearchRanker.MusicSearchCandidate(
                        item = existing?.let { MusicSearchRanker.mergeItemMetadata(ytmFallbackItem, it.item) }
                            ?: ytmFallbackItem,
                        serverIndex = idx,
                        isYouTubeFallback = true
                    )
                }
            }
        }

        val ranked = MusicSearchRanker.rank(
            candidates = candidateMap.values.toList(),
            query = effectiveQuery,
            filter = musicFilter
        ).take(40)

        val nextToken = if (musicFilter == MusicSearchFilter.ALL && songsDetailed != null) {
            songsDetailed.continuationToken ?: primaryDetailed.continuationToken?.takeUnless {
                it.startsWith(YTM_ALL_CHAIN_SONGS_PREFIX)
            }
        } else {
            primaryDetailed.continuationToken
        }

        MediaSearchPage(items = ranked, continuationToken = nextToken)
    }

    private fun fetchYouTubeFallbackItems(
        query: String,
        language: String,
        cleanCookie: String?
    ): List<MediaItem> {
        val payload = buildClientPayload(ContentMode.YOUTUBE, language) {
            put("query", query)
        }
        val ytRoot = postInnertube(
            mode = ContentMode.YOUTUBE,
            endpoint = "search",
            payload = payload,
            cookieHeader = cleanCookie,
            language = language,
            fallbackUnauthenticatedOn401 = true
        )
        return parseSearchResponsePage(
            root = ytRoot,
            mode = ContentMode.YOUTUBE,
            musicFilter = MusicSearchFilter.ALL,
            query = query,
            isContinuation = false
        ).items
    }

    suspend fun searchContinuation(
        continuationToken: String,
        mode: ContentMode,
        language: String,
        cookieHeader: String?,
        musicFilter: MusicSearchFilter = MusicSearchFilter.ALL
    ): MediaSearchPage = withContext(Dispatchers.IO) {
        val cleanToken = continuationToken.trim()
        if (cleanToken.isEmpty()) return@withContext MediaSearchPage()
        if (cleanToken.startsWith(YTM_ALL_CHAIN_SONGS_PREFIX)) {
            val chainedQuery = cleanToken.removePrefix(YTM_ALL_CHAIN_SONGS_PREFIX).trim()
            if (chainedQuery.isEmpty()) return@withContext MediaSearchPage()
            return@withContext searchPage(
                query = chainedQuery,
                mode = ContentMode.YOUTUBE_MUSIC,
                language = language,
                cookieHeader = cookieHeader,
                musicFilter = MusicSearchFilter.SONGS
            )
        }
        val body = buildClientPayload(mode, language) {
            put("continuation", cleanToken)
        }
        val root = postInnertube(
            mode = mode,
            endpoint = "search",
            payload = body,
            cookieHeader = cookieHeader,
            language = language,
            fallbackUnauthenticatedOn401 = true
        )
        val effectiveFilter = if (mode == ContentMode.YOUTUBE_MUSIC && musicFilter == MusicSearchFilter.ALL) {
            MusicSearchFilter.SONGS
        } else {
            musicFilter
        }
        parseSearchResponsePage(root, mode, effectiveFilter, query = "", isContinuation = true)
    }

    private data class ParsedMusicSearchPage(
        val cardMainItems: List<MediaItem>,
        val primaryItems: List<MediaItem>,
        val cardSubItems: List<MediaItem>,
        val continuationToken: String?
    ) {
        fun isNotEmpty(): Boolean =
            cardMainItems.isNotEmpty() || primaryItems.isNotEmpty() || cardSubItems.isNotEmpty()
    }

    private fun isPodcastQuery(query: String): Boolean {
        val lower = query.lowercase()
        return "podcast" in lower || "episode" in lower || "épisode" in lower
    }

    private fun parseMusicSearchResponseDetailed(
        root: JsonObject,
        musicFilter: MusicSearchFilter,
        query: String = "",
        isContinuation: Boolean = false
    ): ParsedMusicSearchPage {
        val seenIds = hashSetOf<String>()
        val includePodcasts = isPodcastQuery(query)
        val defaultKindHint = when (musicFilter) {
            MusicSearchFilter.SONGS -> MediaKind.SONG
            MusicSearchFilter.VIDEOS -> MediaKind.VIDEO
            MusicSearchFilter.ALL, MusicSearchFilter.PLAYLISTS -> MediaKind.UNKNOWN
        }
        val cardMainRaw = mutableListOf<MediaItem>()
        collectMusicCardShelfItems(
            element = root,
            out = cardMainRaw,
            seen = seenIds,
            defaultMode = ContentMode.YOUTUBE_MUSIC,
            fallbackKind = defaultKindHint,
            includePodcasts = includePodcasts
        )

        val primaryRaw = mutableListOf<MediaItem>()
        collectMusicListItems(
            element = root,
            out = primaryRaw,
            seen = seenIds,
            defaultMode = ContentMode.YOUTUBE_MUSIC,
            fallbackKind = defaultKindHint,
            excludedKeys = setOf("musicCardShelfRenderer"),
            includePodcasts = includePodcasts
        )
        collectMusicTwoRowItems(
            element = root,
            out = primaryRaw,
            seen = seenIds,
            defaultMode = ContentMode.YOUTUBE_MUSIC,
            fallbackKind = defaultKindHint
        )

        val cardSubRaw = mutableListOf<MediaItem>()
        val cardShelves = mutableListOf<JsonObject>()
        findObjectsByKey(root, "musicCardShelfRenderer", cardShelves)
        for (card in cardShelves) {
            card["contents"]?.let { subContents ->
                collectMusicListItems(
                    element = subContents,
                    out = cardSubRaw,
                    seen = seenIds,
                    defaultMode = ContentMode.YOUTUBE_MUSIC,
                    fallbackKind = defaultKindHint,
                    includePodcasts = includePodcasts
                )
            }
        }

        fun filterItems(list: List<MediaItem>): List<MediaItem> = when (musicFilter) {
            MusicSearchFilter.SONGS -> list.filter { !it.isPlaylist && it.mediaKind == MediaKind.SONG }
            MusicSearchFilter.VIDEOS -> list.filter { !it.isPlaylist && it.mediaKind == MediaKind.VIDEO }
            MusicSearchFilter.PLAYLISTS -> list.filter { UrlParser.isPlaylistMediaItem(it) }
            MusicSearchFilter.ALL -> list
        }

        val cardMainFiltered = filterItems(cardMainRaw)
        val primaryFiltered = filterItems(primaryRaw)
        val cardSubFiltered = filterItems(cardSubRaw)

        val serverToken = extractPaginationToken(
            root = root,
            preferredContainerKeys = listOf("musicShelfContinuation", "musicShelfRenderer", "sectionListContinuation", "sectionListRenderer")
        )
        val anyCount = cardMainFiltered.size + primaryFiltered.size + cardSubFiltered.size
        val resolvedToken = serverToken ?: if (
            !isContinuation &&
            musicFilter == MusicSearchFilter.ALL &&
            anyCount > 0 &&
            query.isNotBlank()
        ) {
            "$YTM_ALL_CHAIN_SONGS_PREFIX${query.trim()}"
        } else {
            null
        }
        return ParsedMusicSearchPage(
            cardMainItems = cardMainFiltered,
            primaryItems = primaryFiltered,
            cardSubItems = cardSubFiltered,
            continuationToken = resolvedToken
        )
    }

    internal fun parseSearchResponsePage(
        root: JsonObject,
        mode: ContentMode,
        musicFilter: MusicSearchFilter,
        query: String = "",
        isContinuation: Boolean = false
    ): MediaSearchPage {
        val out = mutableListOf<MediaItem>()
        val seenIds = hashSetOf<String>()
        if (mode == ContentMode.YOUTUBE_MUSIC) {
            val detailed = parseMusicSearchResponseDetailed(
                root = root,
                musicFilter = musicFilter,
                query = query,
                isContinuation = isContinuation
            )
            val orderedItems = if (!isContinuation &&
                musicFilter != MusicSearchFilter.PLAYLISTS &&
                query.isNotBlank()
            ) {
                val isSongs = musicFilter == MusicSearchFilter.SONGS
                val candidates = buildList {
                    detailed.cardMainItems.forEachIndexed { idx, item ->
                        add(MusicSearchRanker.MusicSearchCandidate(item, serverIndex = idx, isCardMain = true))
                    }
                    detailed.primaryItems.forEachIndexed { idx, item ->
                        add(MusicSearchRanker.MusicSearchCandidate(item, serverIndex = idx, isFromSongsShelf = isSongs))
                    }
                    detailed.cardSubItems.forEachIndexed { idx, item ->
                        add(MusicSearchRanker.MusicSearchCandidate(item, serverIndex = idx, isCardSubRow = true))
                    }
                }
                MusicSearchRanker.rank(candidates, query, musicFilter)
            } else {
                detailed.cardMainItems + detailed.primaryItems + detailed.cardSubItems
            }
            return MediaSearchPage(items = orderedItems.take(40), continuationToken = detailed.continuationToken)
        } else {
            if (isContinuation) {
                val actions = root["onResponseReceivedCommands"]?.arrOrNull()
                    ?: root["onResponseReceivedActions"]?.arrOrNull()
                    .orEmpty()
                for (actionEl in actions) {
                    val actionObj = actionEl.objOrNull() ?: continue
                    val itemsNode = actionObj["appendContinuationItemsAction"]?.objOrNull()?.get("continuationItems")
                        ?: actionObj["reloadContinuationItemsCommand"]?.objOrNull()?.get("continuationItems")
                    if (itemsNode != null) {
                        collectYouTubeItems(itemsNode, out, seenIds, defaultMode = ContentMode.YOUTUBE)
                    }
                }
                if (out.isEmpty()) {
                    collectYouTubeItems(root, out, seenIds, defaultMode = ContentMode.YOUTUBE)
                }
            } else {
                val primaryRoot = root["contents"] ?: root
                collectYouTubeItems(primaryRoot, out, seenIds, defaultMode = ContentMode.YOUTUBE)
                if (out.isEmpty()) {
                    val actions = root["onResponseReceivedCommands"]?.arrOrNull()
                        ?: root["onResponseReceivedActions"]?.arrOrNull()
                    if (actions != null) {
                        collectYouTubeItems(actions, out, seenIds, defaultMode = ContentMode.YOUTUBE)
                    }
                }
            }
            val filtered = if (musicFilter == MusicSearchFilter.PLAYLISTS) {
                out.filter { UrlParser.isPlaylistMediaItem(it) }
            } else {
                out
            }
            val nextToken = extractPaginationToken(
                root = root,
                preferredContainerKeys = if (isContinuation) {
                    listOf(
                        "appendContinuationItemsAction",
                        "reloadContinuationItemsCommand",
                        "itemSectionContinuation",
                        "sectionListContinuation"
                    )
                } else {
                    listOf(
                        "twoColumnSearchResultsRenderer",
                        "sectionListRenderer",
                        "itemSectionRenderer",
                        "appendContinuationItemsAction"
                    )
                }
            )
            return MediaSearchPage(items = filtered.take(40), continuationToken = nextToken)
        }
    }

    private fun extractCorrectedSearchQuery(root: JsonObject): String? {
        for (key in listOf("didYouMeanRenderer", "showingResultsForRenderer")) {
            val matches = mutableListOf<JsonObject>()
            findObjectsByKey(root, key, matches)
            for (obj in matches) {
                val corrected = extractText(obj["correctedQuery"]).trim()
                if (corrected.isNotBlank()) return corrected
            }
        }
        return null
    }

    suspend fun fetchSearchSuggestions(
        query: String,
        mode: ContentMode,
        language: String,
        cookieHeader: String?,
        limit: Int = 10
    ): List<String> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val hl = if (language.equals("en", ignoreCase = true)) "en" else "fr"
        val gl = if (hl == "fr") "FR" else "US"

        if (mode == ContentMode.YOUTUBE_MUSIC) {
            val ytmRoot = runCatching {
                postInnertube(
                    mode = ContentMode.YOUTUBE_MUSIC,
                    endpoint = "music/get_search_suggestions",
                    payload = buildClientPayload(ContentMode.YOUTUBE_MUSIC, language) {
                        put("input", trimmed)
                    },
                    cookieHeader = cookieHeader,
                    language = language,
                    fallbackUnauthenticatedOn401 = true
                )
            }.getOrNull()
            if (ytmRoot != null) {
                val ytmList = parseYouTubeMusicSuggestionsResponse(ytmRoot, limit)
                if (ytmList.isNotEmpty()) return@withContext ytmList
            }
        }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val url = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&ie=utf-8&oe=utf-8&hl=$hl&gl=$gl&q=$encoded"
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_USER_AGENT)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val rawBody = resp.body?.string().orEmpty()
                parseYouTubeSuggestResponse(rawBody, limit)
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseYouTubeSuggestResponse(rawBody: String, limit: Int = 10): List<String> {
        if (rawBody.isBlank()) return emptyList()
        val arr = runCatching { json.parseToJsonElement(rawBody).jsonArray }.getOrNull() ?: return emptyList()
        val candidates = arr.getOrNull(1)?.arrOrNull() ?: return emptyList()
        val out = mutableListOf<String>()
        val seenLower = hashSetOf<String>()
        for (el in candidates) {
            val text = el.strOrNull()?.trim().orEmpty()
            if (text.isNotEmpty() && seenLower.add(text.lowercase())) {
                out.add(text)
                if (out.size >= limit) break
            }
        }
        return out
    }

    internal fun parseYouTubeMusicSuggestionsResponse(root: JsonObject, limit: Int = 10): List<String> {
        val out = mutableListOf<String>()
        val seenLower = hashSetOf<String>()
        val candidates = mutableListOf<JsonObject>()
        findObjectsByKey(root, "historySuggestionRenderer", candidates)
        findObjectsByKey(root, "searchSuggestionRenderer", candidates)
        for (obj in candidates) {
            val epQuery = obj["navigationEndpoint"]?.objOrNull()
                ?.get("searchEndpoint")?.objOrNull()
                ?.get("query")?.strOrNull()?.trim().orEmpty()
            val text = epQuery.ifEmpty { extractText(obj["suggestion"]).trim() }
            if (text.isNotEmpty() && seenLower.add(text.lowercase())) {
                out.add(text)
                if (out.size >= limit) break
            }
        }
        return out
    }

    suspend fun fetchPlaylistContinuation(
        continuationToken: String,
        mode: ContentMode,
        language: String,
        cookieHeader: String?
    ): MediaSearchPage = withContext(Dispatchers.IO) {
        val cleanToken = continuationToken.trim()
        if (cleanToken.isEmpty()) return@withContext MediaSearchPage()
        val body = buildClientPayload(mode, language) {
            put("continuation", cleanToken)
        }
        val root = postInnertube(
            mode = mode,
            endpoint = "browse",
            payload = body,
            cookieHeader = cookieHeader,
            language = language,
            fallbackUnauthenticatedOn401 = true
        )
        val items = mutableListOf<MediaItem>()
        val seen = hashSetOf<String>()
        collectPlaylistVideoRenderers(root, items, seen, defaultAuthor = "", mode = mode)
        if (items.isEmpty()) {
            collectMusicListItems(root, items, seen, mode)
        }
        if (items.isEmpty()) {
            collectYouTubeItems(root, items, seen, mode)
        }
        val nextToken = extractPaginationToken(
            root = root,
            preferredContainerKeys = listOf(
                "appendContinuationItemsAction",
                "reloadContinuationItemsCommand",
                "musicPlaylistShelfContinuation",
                "musicShelfContinuation",
                "playlistVideoListContinuation",
                "playlistVideoListRenderer"
            ),
            allowRootFallback = false
        )
        MediaSearchPage(items = items.filterNot { UrlParser.isPlaylistMediaItem(it) }, continuationToken = nextToken)
    }

    suspend fun fetchFullPlaylistOrMix(
        playlistId: String,
        seedVideoId: String?,
        mode: ContentMode,
        language: String,
        cookieHeader: String?,
        maxPages: Int = MAX_PLAYLIST_PAGES,
        onPageAppended: ((List<MediaItem>, String?) -> Unit)? = null
    ): PlaylistDetails = withContext(Dispatchers.IO) {
        val first = fetchPlaylistOrMix(
            playlistId = playlistId,
            seedVideoId = seedVideoId,
            mode = mode,
            language = language,
            cookieHeader = cookieHeader
        )
        if (first.isMix || first.isLocal || first.continuationToken.isNullOrBlank() || maxPages <= 1) {
            return@withContext first
        }
        val allItems = first.items.toMutableList()
        val seenIds = allItems.mapTo(HashSet()) { it.id }
        val seenTokens = hashSetOf<String>()
        var nextToken: String? = first.continuationToken
        var pageCount = 1
        while (nextToken != null && pageCount < maxPages && seenTokens.add(nextToken)) {
            val page = runCatching {
                fetchPlaylistContinuation(
                    continuationToken = nextToken,
                    mode = mode,
                    language = language,
                    cookieHeader = cookieHeader
                )
            }.getOrElse { err ->
                logger.warn("InnertubeClient", "Playlist continuation stopped at page $pageCount for $playlistId", err)
                break
            }
            pageCount++
            val added = page.items.filter { it.id.isNotBlank() && seenIds.add(it.id) }
            if (added.isEmpty()) {
                nextToken = null
                break
            }
            allItems.addAll(added)
            val candidateNext = page.continuationToken?.takeIf { it.isNotBlank() && it !in seenTokens }
            nextToken = candidateNext
            onPageAppended?.invoke(added, candidateNext)
        }
        first.copy(items = allItems, continuationToken = nextToken)
    }

    suspend fun fetchPlaylistOrMix(
        playlistId: String,
        seedVideoId: String?,
        mode: ContentMode,
        language: String,
        cookieHeader: String?
    ): PlaylistDetails = withContext(Dispatchers.IO) {
        val isMix = UrlParser.isMixPlaylistId(playlistId)
        if (isMix) {
            val nextBody = buildClientPayload(mode, language) {
                put("playlistId", playlistId)
                if (!seedVideoId.isNullOrBlank()) {
                    put("videoId", seedVideoId)
                }
            }
            val nextRoot = runCatching {
                postInnertube(mode, "next", nextBody, cookieHeader, language, fallbackUnauthenticatedOn401 = true)
            }.getOrNull()
            if (nextRoot != null) {
                val details = parseNextPlaylistPanel(nextRoot, playlistId, mode, isMix = true)
                if (details.items.isNotEmpty()) {
                    return@withContext details
                }
            }
        }

        val browseId = if (playlistId.startsWith("VL")) playlistId else "VL$playlistId"
        val browseBody = buildClientPayload(mode, language) {
            put("browseId", browseId)
        }
        val isPrivateSpecial = playlistId in setOf("LL", "WL", "LM")
        val browseRoot = runCatching {
            postInnertube(mode, "browse", browseBody, cookieHeader, language, fallbackUnauthenticatedOn401 = !isPrivateSpecial)
        }.getOrNull()
        if (browseRoot != null) {
            val details = parseBrowsePlaylist(browseRoot, playlistId, mode, isMix)
            if (details.items.isNotEmpty()) {
                return@withContext details
            }
        }

        // Secondary attempt with raw next endpoint even for regular playlists if browse didn't return items
        val nextBody = buildClientPayload(mode, language) {
            put("playlistId", playlistId)
            if (!seedVideoId.isNullOrBlank()) {
                put("videoId", seedVideoId)
            }
        }
        val nextRoot = runCatching {
            postInnertube(mode, "next", nextBody, cookieHeader, language, fallbackUnauthenticatedOn401 = !isPrivateSpecial)
        }.getOrNull()
        if (nextRoot != null) {
            val details = parseNextPlaylistPanel(nextRoot, playlistId, mode, isMix = isMix)
            if (details.items.isNotEmpty()) {
                return@withContext details
            }
        }

        PlaylistDetails(
            id = playlistId,
            title = if (isMix) "Mix YouTube" else "Playlist",
            author = "",
            isMix = isMix,
            items = emptyList()
        )
    }

    private fun isBotGateDiagnostic(diag: String): Boolean =
        diag.contains("LOGIN_REQUIRED", ignoreCase = true) &&
            (diag.contains("robot", ignoreCase = true) || diag.contains("bot", ignoreCase = true))

    fun evictFastPlayerCache(videoId: String) {
        if (videoId.isNotBlank()) {
            fastPlayerCache.remove(videoId)
        }
    }

    /**
     * Fast direct OkHttp Innertube `/youtubei/v1/player` resolution (~150-350ms) using
     * `VISIONOS` (unthrottled HLS) with automatic `visitorData` refresh, authenticated
     * `Cookie` + `SAPISIDHASH` recovery on bot-gate `LOGIN_REQUIRED`, and fallback to
     * `IOS` and `ANDROID_VR`.
     */
    suspend fun fetchPlayerStreamsFast(
        videoId: String,
        language: String,
        contentMode: ContentMode = ContentMode.YOUTUBE,
        forceRefresh: Boolean = false,
        cookieHeader: String? = null
    ): ResolvedMediaInfo? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            fastPlayerCache[videoId]?.let { cached ->
                if (now < cached.expiresAtMs) {
                    return@withContext cached.info
                }
            }
        }

        val hl = if (language.equals("en", ignoreCase = true)) "en" else "fr"
        val gl = if (hl == "fr") "FR" else "US"
        val cleanCookie = YouTubeCookieSanitizer.sanitize(cookieHeader).takeIf { it.isNotBlank() }
        val startedMs = System.currentTimeMillis()

        var winningSpec: FastPlayerClientSpec? = null
        var winningInfo: ResolvedMediaInfo? = null
        var usedAuth = false
        var sawBotGate = false
        var authTriedAll = false
        val diagList = mutableListOf<String>()

        fun tryAuthClients(apiKey: String): Pair<FastPlayerClientSpec, ResolvedMediaInfo>? {
            if (cleanCookie == null) return null
            for (spec in listOf(VISIONOS_SPEC, IOS_SPEC)) {
                val attempt = executeFastPlayerRequest(
                    spec = spec,
                    videoId = videoId,
                    contentMode = contentMode,
                    hl = hl,
                    gl = gl,
                    visitorData = null,
                    apiKey = apiKey,
                    authCookie = cleanCookie
                )
                if (attempt.info != null) {
                    return spec to attempt.info
                }
                diagList.add("${spec.clientName}_auth:${attempt.diagnostic}")
            }
            return null
        }

        if (cleanCookie != null && now < preferAuthFastPlayerUntilMs) {
            val authWin = tryAuthClients(cachedVisitorContext?.apiKey.orEmpty())
            if (authWin != null) {
                winningSpec = authWin.first
                winningInfo = authWin.second
                usedAuth = true
            } else {
                preferAuthFastPlayerUntilMs = 0L
                authTriedAll = true
                logger.warn(
                    "InnertubeClient",
                    "Fast /player auth cooldown failed for $videoId (${diagList.joinToString("; ")}); retrying guest clients"
                )
            }
        }

        var activeVc: VisitorContext? = null
        var triedVisionOsAuth = authTriedAll
        var triedIosAuth = authTriedAll

        if (winningInfo == null) {
            val initialVc = ensureVisitorContext(forceRefresh = forceRefresh)
            activeVc = initialVc

            if (initialVc != null) {
                val attempt1 = executeFastPlayerRequest(
                    spec = VISIONOS_SPEC,
                    videoId = videoId,
                    contentMode = contentMode,
                    hl = hl,
                    gl = gl,
                    visitorData = initialVc.visitorData,
                    apiKey = initialVc.apiKey
                )
                if (attempt1.info != null) {
                    winningSpec = VISIONOS_SPEC
                    winningInfo = attempt1.info
                } else {
                    diagList.add("VISIONOS:${attempt1.diagnostic}")
                    if (isBotGateDiagnostic(attempt1.diagnostic)) sawBotGate = true

                    if (!authTriedAll &&
                        cleanCookie != null &&
                        attempt1.diagnostic.contains("LOGIN_REQUIRED", ignoreCase = true)
                    ) {
                        triedVisionOsAuth = true
                        val authAttempt = executeFastPlayerRequest(
                            spec = VISIONOS_SPEC,
                            videoId = videoId,
                            contentMode = contentMode,
                            hl = hl,
                            gl = gl,
                            visitorData = null,
                            apiKey = initialVc.apiKey,
                            authCookie = cleanCookie
                        )
                        if (authAttempt.info != null) {
                            winningSpec = VISIONOS_SPEC
                            winningInfo = authAttempt.info
                            usedAuth = true
                        } else {
                            diagList.add("VISIONOS_auth:${authAttempt.diagnostic}")
                        }
                    }

                    if (winningInfo == null && !forceRefresh) {
                        invalidateVisitorContext(initialVc.visitorData)
                        logger.warn(
                            "InnertubeClient",
                            "Fast /player VISIONOS failed for $videoId (${attempt1.diagnostic}); refreshing visitorData"
                        )
                        val refreshedVc = ensureVisitorContext(forceRefresh = true)
                        if (refreshedVc != null) {
                            activeVc = refreshedVc
                            val attempt2 = executeFastPlayerRequest(
                                spec = VISIONOS_SPEC,
                                videoId = videoId,
                                contentMode = contentMode,
                                hl = hl,
                                gl = gl,
                                visitorData = refreshedVc.visitorData,
                                apiKey = refreshedVc.apiKey
                            )
                            if (attempt2.info != null) {
                                winningSpec = VISIONOS_SPEC
                                winningInfo = attempt2.info
                            } else {
                                diagList.add("VISIONOS_refresh:${attempt2.diagnostic}")
                                if (isBotGateDiagnostic(attempt2.diagnostic)) sawBotGate = true
                            }
                        }
                    }
                }
            }
        }

        if (winningInfo == null) {
            val fallbackVd = activeVc?.visitorData
            val apiKey = activeVc?.apiKey ?: cachedVisitorContext?.apiKey.orEmpty()

            val iosVd = getOrFetchClientVisitorData(IOS_SPEC, hl, gl, fallbackVd)
            val iosAttempt = executeFastPlayerRequest(
                spec = IOS_SPEC,
                videoId = videoId,
                contentMode = contentMode,
                hl = hl,
                gl = gl,
                visitorData = iosVd,
                apiKey = apiKey
            )
            if (iosAttempt.info != null) {
                winningSpec = IOS_SPEC
                winningInfo = iosAttempt.info
            } else {
                clientVisitorCache.remove("${IOS_SPEC.clientName}:$hl:$gl")
                diagList.add("IOS:${iosAttempt.diagnostic}")
                if (isBotGateDiagnostic(iosAttempt.diagnostic)) sawBotGate = true

                if (!authTriedAll &&
                    cleanCookie != null &&
                    iosAttempt.diagnostic.contains("LOGIN_REQUIRED", ignoreCase = true)
                ) {
                    triedIosAuth = true
                    val iosAuth = executeFastPlayerRequest(
                        spec = IOS_SPEC,
                        videoId = videoId,
                        contentMode = contentMode,
                        hl = hl,
                        gl = gl,
                        visitorData = null,
                        apiKey = apiKey,
                        authCookie = cleanCookie
                    )
                    if (iosAuth.info != null) {
                        winningSpec = IOS_SPEC
                        winningInfo = iosAuth.info
                        usedAuth = true
                    } else {
                        diagList.add("IOS_auth:${iosAuth.diagnostic}")
                    }
                }
            }

            if (winningInfo == null) {
                val vrVd = getOrFetchClientVisitorData(ANDROID_VR_SPEC, hl, gl, fallbackVd)
                val vrAttempt = executeFastPlayerRequest(
                    spec = ANDROID_VR_SPEC,
                    videoId = videoId,
                    contentMode = contentMode,
                    hl = hl,
                    gl = gl,
                    visitorData = vrVd,
                    apiKey = apiKey
                )
                if (vrAttempt.info != null) {
                    winningSpec = ANDROID_VR_SPEC
                    winningInfo = vrAttempt.info
                } else {
                    clientVisitorCache.remove("${ANDROID_VR_SPEC.clientName}:$hl:$gl")
                    diagList.add("ANDROID_VR:${vrAttempt.diagnostic}")
                    if (isBotGateDiagnostic(vrAttempt.diagnostic)) sawBotGate = true
                }
            }

            if (winningInfo == null && cleanCookie != null && !authTriedAll) {
                for (spec in listOf(VISIONOS_SPEC, IOS_SPEC)) {
                    if ((spec === VISIONOS_SPEC && triedVisionOsAuth) ||
                        (spec === IOS_SPEC && triedIosAuth)
                    ) {
                        continue
                    }
                    val authAttempt = executeFastPlayerRequest(
                        spec = spec,
                        videoId = videoId,
                        contentMode = contentMode,
                        hl = hl,
                        gl = gl,
                        visitorData = null,
                        apiKey = apiKey,
                        authCookie = cleanCookie
                    )
                    if (authAttempt.info != null) {
                        winningSpec = spec
                        winningInfo = authAttempt.info
                        usedAuth = true
                        break
                    } else {
                        diagList.add("${spec.clientName}_auth:${authAttempt.diagnostic}")
                    }
                }
            }
        }

        if (winningInfo != null && winningSpec != null) {
            if (usedAuth && sawBotGate) {
                preferAuthFastPlayerUntilMs = System.currentTimeMillis() + BOT_GATE_AUTH_COOLDOWN_MS
            }
            val elapsed = System.currentTimeMillis() - startedMs
            logger.info(
                "InnertubeClient",
                "Fast /player ${winningSpec.clientName} resolved $videoId in ${elapsed}ms (auth=$usedAuth, hls=${!winningInfo.hlsManifestUrl.isNullOrBlank()}, v=${winningInfo.videoOptions.size}, a=${winningInfo.audioOptions.size}, subs=${winningInfo.subtitleTracks.size})"
            )
            fastPlayerCache[videoId] = CachedFastPlayer(
                info = winningInfo,
                expiresAtMs = System.currentTimeMillis() + 25L * 60L * 1000L
            )
            return@withContext winningInfo
        }

        logger.warn(
            "InnertubeClient",
            "All fast /player clients failed for $videoId (${diagList.joinToString("; ").ifBlank { "no_visitor_context" }}); falling back to yt-dlp"
        )
        null
    }

    private fun executeFastPlayerRequest(
        spec: FastPlayerClientSpec,
        videoId: String,
        contentMode: ContentMode,
        hl: String,
        gl: String,
        visitorData: String?,
        apiKey: String,
        authCookie: String? = null
    ): FastPlayerAttemptResult {
        val playerUrl = if (apiKey.isNotBlank()) {
            "https://www.youtube.com/youtubei/v1/player?key=$apiKey&prettyPrint=false"
        } else {
            "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
        }
        val cleanAuth = authCookie?.takeIf { it.isNotBlank() }
        return runCatching {
            val payload = buildJsonObject {
                put("context", buildJsonObject {
                    put("client", buildJsonObject {
                        put("clientName", spec.clientName)
                        put("clientVersion", spec.clientVersion)
                        if (spec.deviceMake.isNotBlank()) put("deviceMake", spec.deviceMake)
                        if (spec.deviceModel.isNotBlank()) put("deviceModel", spec.deviceModel)
                        put("userAgent", spec.userAgent)
                        if (spec.osName.isNotBlank()) put("osName", spec.osName)
                        if (spec.osVersion.isNotBlank()) put("osVersion", spec.osVersion)
                        spec.androidSdkVersion?.let { put("androidSdkVersion", it) }
                        if (cleanAuth == null && !visitorData.isNullOrBlank()) {
                            put("visitorData", visitorData)
                        }
                        put("hl", hl)
                        put("gl", gl)
                    })
                })
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }

            val reqBuilder = Request.Builder()
                .url(playerUrl)
                .header("User-Agent", spec.userAgent)
                .header("Content-Type", "application/json")
                .header("X-YouTube-Client-Name", spec.clientId)
                .header("X-YouTube-Client-Version", spec.clientVersion)
            if (cleanAuth != null) {
                reqBuilder
                    .header("Origin", "https://www.youtube.com")
                    .header("Referer", "https://www.youtube.com/")
                    .header("X-Origin", "https://www.youtube.com")
                    .header("X-Goog-AuthUser", "0")
                    .header("X-Youtube-Bootstrap-Logged-In", "true")
                    .header("Cookie", cleanAuth)
                buildSapisidAuthHeader(cleanAuth, "https://www.youtube.com")?.let { authHeader ->
                    reqBuilder.header("Authorization", authHeader)
                }
            } else {
                if (spec.sendOriginReferer) {
                    reqBuilder
                        .header("Origin", "https://www.youtube.com")
                        .header("Referer", "https://www.youtube.com/")
                }
                if (!visitorData.isNullOrBlank()) {
                    reqBuilder.header("X-Goog-Visitor-Id", visitorData)
                }
            }

            httpClient.newCall(reqBuilder.post(payload.toString().toRequestBody(JSON_MEDIA_TYPE)).build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@use FastPlayerAttemptResult(null, "HTTP ${resp.code}")
                }
                val bodyStr = resp.body?.string().orEmpty()
                if (bodyStr.isBlank()) {
                    return@use FastPlayerAttemptResult(null, "empty_body")
                }
                val root = json.parseToJsonElement(bodyStr).jsonObject
                val parsed = parseFastPlayerResponse(root, videoId, contentMode, hl, spec.userAgent)
                if (parsed != null) {
                    if (cleanAuth != null) {
                        val probeErr = probeStreamPlayable(parsed, spec.userAgent)
                        if (probeErr != null) {
                            return@use FastPlayerAttemptResult(null, probeErr)
                        }
                    }
                    FastPlayerAttemptResult(parsed, "OK")
                } else {
                    val ps = root["playabilityStatus"]?.objOrNull()
                    val status = ps?.get("status")?.strOrNull() ?: "UNKNOWN"
                    val reason = ps?.get("reason")?.strOrNull()?.take(80)
                    val diag = if (status != "OK") {
                        "status=$status${reason?.let { " ($it)" }.orEmpty()}"
                    } else {
                        "no_streams"
                    }
                    FastPlayerAttemptResult(null, diag)
                }
            }
        }.getOrElse { err ->
            FastPlayerAttemptResult(null, "${err.javaClass.simpleName}: ${err.message}")
        }
    }

    private fun probeStreamPlayable(info: ResolvedMediaInfo, userAgent: String): String? {
        val hlsUrl = info.hlsManifestUrl
        return runCatching {
            if (!hlsUrl.isNullOrBlank()) {
                val req = Request.Builder()
                    .url(hlsUrl)
                    .header("User-Agent", userAgent)
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.code in 200..299) null else "stream_probe_HTTP_${resp.code}"
                }
            } else {
                val targetUrl = info.audioOptions.firstOrNull()?.url
                    ?: info.videoOptions.firstOrNull()?.url
                    ?: return@runCatching "stream_probe_no_url"
                val req = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", userAgent)
                    .header("Range", "bytes=0-0")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.code == 200 || resp.code == 206) null else "stream_probe_HTTP_${resp.code}"
                }
            }
        }.getOrElse { err ->
            "stream_probe_${err.javaClass.simpleName}"
        }
    }

    internal fun parseFastPlayerResponse(
        root: JsonObject,
        requestedId: String,
        contentMode: ContentMode,
        preferredLang: String,
        streamUserAgent: String
    ): ResolvedMediaInfo? {
        val status = root["playabilityStatus"]?.objOrNull()?.get("status")?.strOrNull()
        if (status != "OK") return null

        val streamingData = root["streamingData"]?.objOrNull() ?: return null
        val hlsManifestUrl = streamingData["hlsManifestUrl"]?.strOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val videoDetails = root["videoDetails"]?.objOrNull()
        val vid = videoDetails?.get("videoId")?.strOrNull()?.ifBlank { null } ?: requestedId
        val title = videoDetails?.get("title")?.strOrNull().orEmpty().ifBlank { vid }
        val author = videoDetails?.get("author")?.strOrNull().orEmpty()
        val durSec = videoDetails?.get("lengthSeconds")?.strOrNull()?.toLongOrNull()
        val musicVideoType = videoDetails?.get("musicVideoType")?.strOrNull()
        val mediaKind = mediaKindFromMusicVideoType(musicVideoType)
        val rawThumb = extractBestThumbnail(videoDetails?.get("thumbnail"), vid)
        val thumbUrl = if (mediaKind == MediaKind.SONG) {
            CounterpartMatcher.upscaleGoogleThumbnail(rawThumb)
        } else {
            rawThumb
        }

        val subtitleTracks = parseCaptionTracks(root, preferredLang)
        val rawStoryboardSpec = root["storyboards"]?.objOrNull()
            ?.get("playerStoryboardSpecRenderer")?.objOrNull()
            ?.get("spec")?.strOrNull()
        val storyboardSpec = StoryboardParser.parseSpec(rawStoryboardSpec)
        val streamHeaders = mapOf("User-Agent" to streamUserAgent)
        val videoOnly = mutableListOf<VideoStreamOption>()
        val progressive = mutableListOf<VideoStreamOption>()
        val audioList = mutableListOf<AudioStreamOption>()
        val trackMap = linkedMapOf<String, AudioTrackOption>()

        val formats = streamingData["formats"]?.arrOrNull().orEmpty()
        for (el in formats) {
            val fmt = el.objOrNull() ?: continue
            val url = fmt["url"]?.strOrNull()?.trim().orEmpty()
            if (url.isEmpty()) continue
            val mime = fmt["mimeType"]?.strOrNull().orEmpty()
            if (!mime.startsWith("video/", ignoreCase = true)) continue
            val itag = fmt["itag"]?.jsonPrimitive?.intOrNull?.toString() ?: url.hashCode().toString()
            val height = fmt["height"]?.jsonPrimitive?.intOrNull ?: continue
            val fps = fmt["fps"]?.jsonPrimitive?.intOrNull
            val codec = extractMimeCodec(mime)
            val ext = if ("webm" in mime.lowercase()) "webm" else "mp4"
            val label = buildString {
                append("${height}p")
                if (fps != null && fps > 30) append("$fps")
                append(" ($ext)")
            }
            progressive.add(
                VideoStreamOption(
                    id = itag,
                    height = height,
                    fps = fps,
                    codec = codec,
                    ext = ext,
                    protocol = "https",
                    filesizeBytes = fmt["contentLength"]?.strOrNull()?.toLongOrNull(),
                    label = label,
                    url = url,
                    headers = streamHeaders,
                    hasAudio = true
                )
            )
        }

        val adaptive = streamingData["adaptiveFormats"]?.arrOrNull().orEmpty()
        for (el in adaptive) {
            val fmt = el.objOrNull() ?: continue
            val url = fmt["url"]?.strOrNull()?.trim().orEmpty()
            if (url.isEmpty()) continue
            val mime = fmt["mimeType"]?.strOrNull().orEmpty()
            val itag = fmt["itag"]?.jsonPrimitive?.intOrNull?.toString() ?: url.hashCode().toString()
            val tbr = fmt["averageBitrate"]?.jsonPrimitive?.intOrNull?.div(1000)
                ?: fmt["bitrate"]?.jsonPrimitive?.intOrNull?.div(1000)
            val codec = extractMimeCodec(mime)
            val filesize = fmt["contentLength"]?.strOrNull()?.toLongOrNull()

            if (mime.startsWith("video/", ignoreCase = true)) {
                val height = fmt["height"]?.jsonPrimitive?.intOrNull ?: continue
                val fps = fmt["fps"]?.jsonPrimitive?.intOrNull
                val ext = if ("webm" in mime.lowercase()) "webm" else "mp4"
                val label = buildString {
                    append("${height}p")
                    if (fps != null && fps > 30) append("$fps")
                    append(" ($ext)")
                }
                videoOnly.add(
                    VideoStreamOption(
                        id = itag,
                        height = height,
                        fps = fps,
                        codec = codec,
                        ext = ext,
                        protocol = "https",
                        filesizeBytes = filesize,
                        label = label,
                        url = url,
                        headers = streamHeaders,
                        hasAudio = false
                    )
                )
            } else if (mime.startsWith("audio/", ignoreCase = true)) {
                val ext = if ("webm" in mime.lowercase() || "opus" in codec.lowercase()) "webm" else "m4a"
                val audioTrackObj = fmt["audioTrack"]?.objOrNull()
                val langCode = audioTrackObj?.get("id")?.strOrNull()?.substringBefore('.')?.takeIf { it.isNotBlank() }
                val langDisplay = audioTrackObj?.get("displayName")?.strOrNull()?.takeIf { it.isNotBlank() }
                val isDefaultTrack = audioTrackObj?.get("audioIsDefault")?.jsonPrimitive?.booleanOrNull == true
                if (langCode != null && !trackMap.containsKey(langCode)) {
                    trackMap[langCode] = AudioTrackOption(
                        language = langCode,
                        label = langDisplay ?: langCode.uppercase(),
                        isDefault = isDefaultTrack,
                        isOriginal = langDisplay?.contains("original", ignoreCase = true) == true
                    )
                }
                val label = buildString {
                    append(if (tbr != null) "${tbr} kbps" else "Audio")
                    append(" ($ext)")
                    if (!langCode.isNullOrBlank()) append(" [$langCode]")
                }
                audioList.add(
                    AudioStreamOption(
                        id = itag,
                        abrKbps = tbr,
                        codec = codec,
                        ext = ext,
                        protocol = "https",
                        filesizeBytes = filesize,
                        label = label,
                        url = url,
                        headers = streamHeaders,
                        language = langCode,
                        languageLabel = langDisplay,
                        isDefaultAudio = isDefaultTrack
                    )
                )
            }
        }

        val hasAdaptivePair = videoOnly.isNotEmpty() && audioList.isNotEmpty()
        val hasAudioOnly = contentMode == ContentMode.YOUTUBE_MUSIC && audioList.isNotEmpty()
        if (hlsManifestUrl.isNullOrBlank() && !hasAdaptivePair && !hasAudioOnly) {
            return null
        }

        val sortedVideoOnly = videoOnly.sortedWith(
            compareByDescending<VideoStreamOption> { it.height }
                .thenByDescending { it.fps ?: 0 }
                .thenByDescending { fastCodecRank(it.codec) }
                .thenByDescending { it.filesizeBytes ?: 0L }
        )
        val sortedProgressive = progressive.sortedWith(
            compareByDescending<VideoStreamOption> { it.height }
                .thenByDescending { it.filesizeBytes ?: 0L }
        )
        val sortedAudio = audioList.sortedByDescending { it.abrKbps ?: 0 }

        return ResolvedMediaInfo(
            id = vid,
            title = title,
            author = author,
            durationSeconds = durSec,
            durationText = UrlParser.formatDuration(durSec),
            thumbnailUrl = thumbUrl,
            webpageUrl = MediaItem.buildWatchUrl(vid, contentMode),
            isMusic = mediaKind == MediaKind.SONG || mediaKind == MediaKind.VIDEO || contentMode == ContentMode.YOUTUBE_MUSIC,
            videoOptions = sortedVideoOnly,
            audioOptions = sortedAudio,
            progressiveVideoOptions = sortedProgressive,
            audioTracks = trackMap.values.toList(),
            mediaKind = mediaKind,
            hlsManifestUrl = hlsManifestUrl,
            hlsHeaders = if (hlsManifestUrl != null) streamHeaders else emptyMap(),
            subtitleTracks = subtitleTracks,
            storyboardSpec = storyboardSpec
        )
    }

    private fun parseCaptionTracks(root: JsonObject, preferredLang: String): List<SubtitleTrackOption> {
        val rawTracks = root["captions"]?.objOrNull()
            ?.get("playerCaptionsTracklistRenderer")?.objOrNull()
            ?.get("captionTracks")?.arrOrNull().orEmpty()
        val parsed = rawTracks.mapNotNull { el ->
            val t = el.objOrNull() ?: return@mapNotNull null
            val lang = t["languageCode"]?.strOrNull()?.trim().orEmpty()
            val url = t["baseUrl"]?.strOrNull()?.trim().orEmpty()
            if (lang.isEmpty() || url.isEmpty()) return@mapNotNull null
            val label = extractText(t["name"]).ifBlank { lang.uppercase() }
            val isAuto = t["kind"]?.strOrNull() == "asr"
            SubtitleTrackOption(
                languageCode = lang,
                label = label,
                baseUrl = normalizeUrl(url),
                isAutoGenerated = isAuto
            )
        }
        return parsed.sortedWith(
            compareBy<SubtitleTrackOption> { it.isAutoGenerated }
                .thenByDescending { it.languageCode.startsWith(preferredLang, ignoreCase = true) }
                .thenByDescending { it.languageCode.startsWith("fr", ignoreCase = true) }
                .thenByDescending { it.languageCode.startsWith("en", ignoreCase = true) }
                .thenBy { it.label }
        )
    }

    suspend fun fetchSubtitleCues(track: SubtitleTrackOption): List<SubtitleCue> = withContext(Dispatchers.IO) {
        if (track.baseUrl.isBlank()) return@withContext emptyList()
        runCatching {
            val req = Request.Builder()
                .url(track.baseUrl)
                .header("User-Agent", VISIONOS_USER_AGENT)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val raw = resp.body?.string().orEmpty()
                SubtitleParser.parse(raw)
            }
        }.onFailure {
            logger.warn("InnertubeClient", "Failed to fetch captions for ${track.languageCode}", it)
        }.getOrDefault(emptyList())
    }

    suspend fun fetchYtmLyrics(
        videoId: String,
        language: String,
        cookieHeader: String?
    ): String? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        runCatching {
            val nextBody = buildClientPayload(ContentMode.YOUTUBE_MUSIC, language) {
                put("videoId", videoId)
            }
            val nextRoot = postInnertube(
                ContentMode.YOUTUBE_MUSIC,
                "next",
                nextBody,
                cookieHeader,
                language,
                fallbackUnauthenticatedOn401 = true
            )
            val mplyMatch = MPLY_BROWSE_REGEX.find(nextRoot.toString())?.value ?: return@runCatching null
            val browseBody = buildClientPayload(ContentMode.YOUTUBE_MUSIC, language) {
                put("browseId", mplyMatch)
            }
            val browseRoot = postInnertube(
                ContentMode.YOUTUBE_MUSIC,
                "browse",
                browseBody,
                cookieHeader,
                language,
                fallbackUnauthenticatedOn401 = true
            )
            val descShelves = mutableListOf<JsonObject>()
            findObjectsByKey(browseRoot, "musicDescriptionShelfRenderer", descShelves)
            descShelves.firstNotNullOfOrNull { shelf ->
                extractText(shelf["description"]).takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun fastCodecRank(codec: String): Int {
        val lower = codec.lowercase()
        return when {
            lower.startsWith("avc") || lower.contains("h264") -> 3
            lower.startsWith("vp9") || lower.startsWith("vp09") -> 2
            lower.startsWith("av01") -> 1
            else -> 0
        }
    }

    private fun extractMimeCodec(mimeType: String): String {
        val match = Regex("""codecs="([^"]+)"""").find(mimeType)
        return match?.groupValues?.getOrNull(1)?.substringBefore('.') ?: ""
    }

    /**
     * Resolves bidirectional Audio (YouTube Music Song with square album cover) <-> Video
     * (Official Music Video clip) counterparts using Innertube `WEB_REMIX` wrappers (Tier 1)
     * plus targeted YTM `SONGS`/`VIDEOS` search and strict scoring (Tier 2).
     */
    suspend fun resolveCounterparts(
        item: MediaItem,
        language: String,
        cookieHeader: String?
    ): CounterpartMatch = withContext(Dispatchers.IO) {
        if (item.id.isBlank() || item.isPlaylist) return@withContext CounterpartMatch()

        val itemKind = inferItemKind(item)
        var resolvedAlbum: String? = item.album?.takeIf { it.isNotBlank() }

        counterpartCache[item.id]?.let { cached ->
            val needVideo = cached.videoId == null
            val needAudio = cached.audioId == null
            val hasRequiredAlbum = cached.album != null || itemKind != MediaKind.SONG
            if (!needVideo && !needAudio && hasRequiredAlbum) {
                return@withContext cached
            }
            if (resolvedAlbum == null) {
                resolvedAlbum = cached.album?.takeIf { it.isNotBlank() }
            }
        }

        var audioId: String? = item.counterpartAudioId ?: if (itemKind == MediaKind.SONG) item.id else null
        var audioThumb: String? = item.counterpartAudioThumbnailUrl
            ?: if (itemKind == MediaKind.SONG && item.thumbnailUrl.isNotBlank()) {
                CounterpartMatcher.upscaleGoogleThumbnail(item.thumbnailUrl)
            } else null
        var videoId: String? = item.counterpartVideoId ?: if (itemKind == MediaKind.VIDEO) item.id else null
        var videoThumb: String? = item.counterpartVideoThumbnailUrl
            ?: if (itemKind == MediaKind.VIDEO && item.thumbnailUrl.isNotBlank()) item.thumbnailUrl else null

        // Tier 1: Official WEB_REMIX next wrapper with RDAMVM panel
        runCatching {
            val body = buildClientPayload(ContentMode.YOUTUBE_MUSIC, language) {
                put("videoId", item.id)
                put("playlistId", "RDAMVM${item.id}")
                put("enablePersistentPlaylistPanel", true)
                put("isAudioOnly", true)
            }
            val root = postInnertube(
                ContentMode.YOUTUBE_MUSIC,
                "next",
                body,
                cookieHeader,
                language,
                fallbackUnauthenticatedOn401 = true
            )
            val wrappers = mutableListOf<JsonObject>()
            findObjectsByKey(root, "playlistPanelVideoWrapperRenderer", wrappers)
            for (wrapper in wrappers) {
                val primaryRenderer = wrapper["primaryRenderer"]?.objOrNull()
                    ?.get("playlistPanelVideoRenderer")?.objOrNull() ?: continue
                val primaryId = primaryRenderer["videoId"]?.strOrNull() ?: continue
                if (primaryId != item.id) continue

                val primaryThumb = extractBestThumbnail(primaryRenderer["thumbnail"], primaryId)
                val primaryType = extractMusicVideoType(primaryRenderer)
                val primaryKindByType = mediaKindFromMusicVideoType(primaryType)
                val primaryIsSong = primaryType == "MUSIC_VIDEO_TYPE_ATV" ||
                    (primaryKindByType != MediaKind.VIDEO && (
                        "googleusercontent.com" in primaryThumb ||
                            "ggpht.com" in primaryThumb ||
                            itemKind == MediaKind.SONG
                        ))
                if (primaryKindByType == MediaKind.VIDEO) {
                    if (videoId == null) {
                        videoId = primaryId
                        videoThumb = videoThumb ?: primaryThumb
                    }
                    if (audioId == item.id) {
                        audioId = null
                        audioThumb = null
                    }
                }
                if (primaryIsSong && resolvedAlbum == null) {
                    resolvedAlbum = extractAlbumFromRuns(
                        primaryRenderer["longBylineText"],
                        artistHint = item.author,
                        allowFallback = true
                    )
                }
                val counterparts = wrapper["counterpart"]?.arrOrNull().orEmpty()
                for (cp in counterparts) {
                    val cpRenderer = cp.objOrNull()
                        ?.get("counterpartRenderer")?.objOrNull()
                        ?.get("playlistPanelVideoRenderer")?.objOrNull() ?: continue
                    val cpId = cpRenderer["videoId"]?.strOrNull() ?: continue
                    if (cpId.isBlank() || cpId == item.id) continue

                    val cpThumb = extractBestThumbnail(cpRenderer["thumbnail"], cpId)
                    val cpType = extractMusicVideoType(cpRenderer)
                    val cpIsSong = cpType == "MUSIC_VIDEO_TYPE_ATV" ||
                        (primaryType != "MUSIC_VIDEO_TYPE_ATV" &&
                            ("googleusercontent.com" in cpThumb || "ggpht.com" in cpThumb))
                    if (cpIsSong) {
                        audioId = cpId
                        audioThumb = CounterpartMatcher.upscaleGoogleThumbnail(cpThumb)
                        if (resolvedAlbum == null) {
                            resolvedAlbum = extractAlbumFromRuns(
                                cpRenderer["longBylineText"],
                                artistHint = item.author,
                                allowFallback = true
                            )
                        }
                        if (videoId == null) {
                            videoId = primaryId
                            videoThumb = videoThumb ?: primaryThumb
                        }
                    } else {
                        videoId = cpId
                        videoThumb = cpThumb
                        if (audioId == null) {
                            audioId = primaryId
                            audioThumb = CounterpartMatcher.upscaleGoogleThumbnail(audioThumb ?: primaryThumb)
                        }
                    }
                    break
                }
            }
            if (resolvedAlbum == null) {
                val standaloneRenderers = mutableListOf<JsonObject>()
                findObjectsByKey(root, "playlistPanelVideoRenderer", standaloneRenderers)
                for (pv in standaloneRenderers) {
                    if (pv["videoId"]?.strOrNull() != item.id) continue
                    val pvThumb = extractBestThumbnail(pv["thumbnail"], item.id)
                    val pvType = extractMusicVideoType(pv)
                    val pvKindByType = mediaKindFromMusicVideoType(pvType)
                    if (pvKindByType == MediaKind.VIDEO) {
                        if (videoId == null) {
                            videoId = item.id
                            videoThumb = videoThumb ?: pvThumb
                        }
                        if (audioId == item.id) {
                            audioId = null
                            audioThumb = null
                        }
                    }
                    val pvIsSong = pvType == "MUSIC_VIDEO_TYPE_ATV" ||
                        (pvKindByType != MediaKind.VIDEO && (
                            "googleusercontent.com" in pvThumb ||
                                "ggpht.com" in pvThumb ||
                                itemKind == MediaKind.SONG
                            ))
                    if (pvIsSong) {
                        val extracted = extractAlbumFromRuns(
                            pv["longBylineText"],
                            artistHint = item.author,
                            allowFallback = true
                        )
                        if (!extracted.isNullOrBlank()) {
                            resolvedAlbum = extracted
                            break
                        }
                    }
                }
            }
        }.onFailure {
            logger.warn("InnertubeClient", "Tier 1 RDAMVM lookup failed for ${item.id}", it)
        }

        // Fill missing or subtitle-polluted metadata before Tier 2 (e.g. pasted link or TwoRow subtitle)
        var workingItem = item
        val authorHasNoise = "•" in workingItem.author || "·" in workingItem.author
        if (workingItem.title.isBlank() || workingItem.title == workingItem.id || workingItem.author.isBlank() || authorHasNoise || workingItem.durationSeconds == null) {
            fetchPlayerStreamsFast(item.id, language, item.contentMode)?.let { fast ->
                workingItem = item.copy(
                    title = if (item.title.isBlank() || item.title == item.id) fast.title else item.title,
                    author = if (item.author.isBlank() || authorHasNoise) fast.author.ifBlank { item.author } else item.author,
                    durationSeconds = item.durationSeconds ?: fast.durationSeconds,
                    thumbnailUrl = item.thumbnailUrl.ifBlank { fast.thumbnailUrl },
                    mediaKind = if (itemKind == MediaKind.UNKNOWN) fast.mediaKind else itemKind
                )
            }
        }

        // Tier 2: Targeted YouTube Music SONGS / VIDEOS search with strict CounterpartMatcher scoring
        val resolvedKind = inferItemKind(workingItem)
        if (audioId == null && resolvedKind == MediaKind.SONG && videoId != workingItem.id) {
            audioId = workingItem.id
            audioThumb = audioThumb ?: CounterpartMatcher.normalizeHighResThumbnail(workingItem.thumbnailUrl, workingItem.id)
        }
        if (videoId == null && resolvedKind == MediaKind.VIDEO) {
            videoId = workingItem.id
            videoThumb = videoThumb ?: CounterpartMatcher.normalizeHighResThumbnail(workingItem.thumbnailUrl, workingItem.id)
        }

        val needVideoSearch = videoId == null && workingItem.title.isNotBlank()
        val needAudioSearch = audioId == null && workingItem.title.isNotBlank() &&
            (workingItem.durationSeconds == null || workingItem.durationSeconds <= 1080L)

        if (needVideoSearch || needAudioSearch) {
            val videoDeferred = if (needVideoSearch) {
                async {
                    val ytmVideoQuery = CounterpartMatcher.buildVideoSearchQuery(workingItem.title, workingItem.author)
                    val ytmCandidates = runCatching {
                        search(ytmVideoQuery, ContentMode.YOUTUBE_MUSIC, language, cookieHeader, MusicSearchFilter.VIDEOS, allowYouTubeFallback = false)
                    }.getOrDefault(emptyList())
                    val pickedYtm = CounterpartMatcher.pickBestVideoCounterpart(workingItem, ytmCandidates)
                    if (pickedYtm != null) {
                        pickedYtm
                    } else {
                        // Many JP/FR official clips don't contain the words "official music video"
                        val plainQuery = CounterpartMatcher.buildSongSearchQuery(workingItem.title, workingItem.author)
                        val plainYtmCandidates = if (plainQuery.isNotBlank() && plainQuery != ytmVideoQuery) {
                            runCatching {
                                search(plainQuery, ContentMode.YOUTUBE_MUSIC, language, cookieHeader, MusicSearchFilter.VIDEOS, allowYouTubeFallback = false)
                            }.getOrDefault(emptyList())
                        } else emptyList()
                        val pickedPlain = CounterpartMatcher.pickBestVideoCounterpart(workingItem, plainYtmCandidates)
                        if (pickedPlain != null) {
                            pickedPlain
                        } else {
                            val ytCandidates = runCatching {
                                search(ytmVideoQuery, ContentMode.YOUTUBE, language, cookieHeader)
                            }.getOrDefault(emptyList())
                            CounterpartMatcher.pickBestVideoCounterpart(workingItem, ytCandidates)
                        }
                    }
                }
            } else null

            val songDeferred = if (needAudioSearch) {
                async {
                    val songQuery = CounterpartMatcher.buildSongSearchQuery(workingItem.title, workingItem.author)
                    val songCandidates = runCatching {
                        search(songQuery, ContentMode.YOUTUBE_MUSIC, language, cookieHeader, MusicSearchFilter.SONGS, allowYouTubeFallback = false)
                    }.getOrDefault(emptyList())
                    CounterpartMatcher.pickBestSongCounterpart(workingItem, songCandidates)
                }
            } else null

            videoDeferred?.await()?.let { mv ->
                videoId = mv.id
                videoThumb = CounterpartMatcher.normalizeHighResThumbnail(mv.thumbnailUrl, mv.id)
                if (audioId == null && resolvedKind == MediaKind.SONG) {
                    audioId = item.id
                    audioThumb = CounterpartMatcher.normalizeHighResThumbnail(workingItem.thumbnailUrl, item.id)
                }
            }

            songDeferred?.await()?.let { song ->
                audioId = song.id
                audioThumb = CounterpartMatcher.normalizeHighResThumbnail(song.thumbnailUrl, song.id)
                if (resolvedAlbum == null) {
                    resolvedAlbum = song.album?.takeIf { it.isNotBlank() }
                }
                if (videoId == null && (resolvedKind == MediaKind.VIDEO || workingItem.contentMode == ContentMode.YOUTUBE)) {
                    videoId = item.id
                    videoThumb = CounterpartMatcher.normalizeHighResThumbnail(workingItem.thumbnailUrl, item.id)
                }
            }
        }

        val result = CounterpartMatch(
            audioId = audioId,
            audioThumbnailUrl = audioThumb?.let { CounterpartMatcher.normalizeHighResThumbnail(it, audioId.orEmpty()) },
            videoId = videoId,
            videoThumbnailUrl = videoThumb?.let { CounterpartMatcher.normalizeHighResThumbnail(it, videoId.orEmpty()) },
            album = resolvedAlbum
        )
        counterpartCache[item.id] = result
        if (!result.audioId.isNullOrBlank() && result.audioId != item.id) {
            counterpartCache.putIfAbsent(result.audioId, result)
        }
        if (!result.videoId.isNullOrBlank() && result.videoId != item.id) {
            counterpartCache.putIfAbsent(result.videoId, result)
        }
        result
    }

    fun clearCounterpartCache(mediaId: String) {
        if (mediaId.isBlank()) return
        counterpartCache.remove(mediaId)
        val keysToDrop = counterpartCache.entries
            .filter { it.value.audioId == mediaId || it.value.videoId == mediaId }
            .map { it.key }
        keysToDrop.forEach { counterpartCache.remove(it) }
    }

    suspend fun searchCounterpartCandidates(
        query: String,
        targetMode: PlaybackMode,
        language: String,
        cookieHeader: String?,
        limit: Int = 18
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()

        val fallbackContentMode = if (targetMode == PlaybackMode.AUDIO) {
            ContentMode.YOUTUBE_MUSIC
        } else {
            ContentMode.YOUTUBE
        }
        val parsed = UrlParser.parse(trimmed, fallbackContentMode)
        if (parsed is ParsedInput.Video) {
            val fast = runCatching {
                fetchPlayerStreamsFast(parsed.videoId, language, parsed.contentMode)
            }.getOrNull()
            val candidate = MediaItem(
                id = parsed.videoId,
                title = fast?.title?.takeIf { it.isNotBlank() } ?: parsed.videoId,
                author = fast?.author.orEmpty(),
                album = CounterpartMatcher.sanitizeAlbumName(fast?.album),
                durationSeconds = fast?.durationSeconds,
                durationText = fast?.durationText.orEmpty(),
                thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(
                    fast?.thumbnailUrl.orEmpty(),
                    parsed.videoId
                ),
                contentMode = fallbackContentMode,
                mediaKind = if (targetMode == PlaybackMode.AUDIO) MediaKind.SONG else MediaKind.VIDEO,
                url = parsed.normalizedUrl
            )
            return@withContext listOf(candidate)
        }

        val rawCandidates: List<MediaItem> = if (targetMode == PlaybackMode.AUDIO) {
            val songs = runCatching {
                search(trimmed, ContentMode.YOUTUBE_MUSIC, language, cookieHeader, MusicSearchFilter.SONGS)
            }.getOrDefault(emptyList())
                .filter { !it.isPlaylist && it.id.isNotBlank() }
            if (songs.size >= 6) {
                songs
            } else {
                val allYtm = runCatching {
                    search(trimmed, ContentMode.YOUTUBE_MUSIC, language, cookieHeader, MusicSearchFilter.ALL)
                }.getOrDefault(emptyList())
                    .filter { !it.isPlaylist && it.id.isNotBlank() && it.mediaKind != MediaKind.VIDEO }
                songs + allYtm
            }
        } else {
            coroutineScope {
                val ytmDeferred = async {
                    runCatching {
                        search(trimmed, ContentMode.YOUTUBE_MUSIC, language, cookieHeader, MusicSearchFilter.VIDEOS, allowYouTubeFallback = false)
                    }.getOrDefault(emptyList())
                        .filter { !it.isPlaylist && it.id.isNotBlank() }
                }
                val ytDeferred = async {
                    runCatching {
                        search(trimmed, ContentMode.YOUTUBE, language, cookieHeader)
                    }.getOrDefault(emptyList())
                        .filter { !it.isPlaylist && it.id.isNotBlank() }
                }
                val ytmVideos = ytmDeferred.await()
                val ytVideos = ytDeferred.await()
                ytmVideos.take(5) + ytVideos + ytmVideos.drop(5)
            }
        }

        rawCandidates
            .distinctBy { it.id }
            .map { cand ->
                cand.copy(
                    album = CounterpartMatcher.sanitizeAlbumName(cand.album),
                    thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(cand.thumbnailUrl, cand.id),
                    mediaKind = if (targetMode == PlaybackMode.VIDEO) MediaKind.VIDEO else cand.mediaKind
                )
            }
            .take(limit)
    }

    private fun inferItemKind(item: MediaItem): MediaKind {
        if (item.mediaKind != MediaKind.UNKNOWN) return item.mediaKind
        val lowerThumb = item.thumbnailUrl.lowercase()
        return when {
            "googleusercontent.com" in lowerThumb || "ggpht.com" in lowerThumb -> MediaKind.SONG
            item.contentMode == ContentMode.YOUTUBE -> MediaKind.VIDEO
            "i.ytimg.com" in lowerThumb -> MediaKind.VIDEO
            else -> MediaKind.UNKNOWN
        }
    }

    /**
     * Legacy Pair helper delegating to [resolveCounterparts].
     */
    suspend fun findMusicCounterpart(
        videoId: String,
        cookieHeader: String?
    ): Pair<String?, String?> {
        val match = resolveCounterparts(
            item = MediaItem(
                id = videoId,
                title = "",
                author = "",
                contentMode = ContentMode.YOUTUBE_MUSIC
            ),
            language = "en",
            cookieHeader = cookieHeader
        )
        return match.audioId to match.videoId
    }

    suspend fun fetchAccountInfo(cookieHeader: String): GoogleAccountInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildClientPayload(ContentMode.YOUTUBE, "fr") {}
            val root = postInnertube(ContentMode.YOUTUBE, "account/account_menu", body, cookieHeader, "fr")
            val headers = mutableListOf<JsonObject>()
            findObjectsByKey(root, "activeAccountHeaderRenderer", headers)
            val header = headers.firstOrNull() ?: return@runCatching null
            val name = extractText(header["accountName"])
            val email = extractText(header["email"]).ifBlank { extractText(header["channelHandle"]) }
            val avatar = extractBestThumbnail(header["accountPhoto"], "")
            if (name.isBlank()) null else GoogleAccountInfo(name = name, email = email, avatarUrl = avatar)
        }.onFailure {
            logger.warn("InnertubeClient", "Failed to fetch Google account info", it)
        }.getOrNull()
    }

    suspend fun rateVideo(
        videoId: String,
        rating: LikeRating,
        mode: ContentMode,
        cookieHeader: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (videoId.isBlank() || cookieHeader.isBlank()) return@withContext false
        val endpoint = when (rating) {
            LikeRating.LIKE -> "like/like"
            LikeRating.DISLIKE -> "like/dislike"
            LikeRating.INDIFFERENT -> "like/removelike"
        }
        val body = buildClientPayload(mode, "fr") {
            put("target", buildJsonObject {
                put("videoId", videoId)
            })
        }
        runCatching {
            postInnertube(mode, endpoint, body, cookieHeader)
            logger.info("InnertubeClient", "Rated $videoId as $rating ($mode)")
            true
        }.onFailure {
            logger.warn("InnertubeClient", "Failed to rate $videoId as $rating", it)
        }.getOrDefault(false)
    }

    suspend fun fetchLikeStatus(
        videoId: String,
        mode: ContentMode,
        language: String,
        cookieHeader: String
    ): LikeRating = withContext(Dispatchers.IO) {
        if (videoId.isBlank() || cookieHeader.isBlank()) return@withContext LikeRating.INDIFFERENT
        runCatching {
            val body = buildClientPayload(ContentMode.YOUTUBE, language) {
                put("videoId", videoId)
            }
            val root = postInnertube(ContentMode.YOUTUBE, "next", body, cookieHeader, language)
            val raw = root.toString()
            when {
                raw.contains("\"likeStatus\":\"LIKE\"") -> LikeRating.LIKE
                raw.contains("\"likeStatus\":\"DISLIKE\"") -> LikeRating.DISLIKE
                else -> LikeRating.INDIFFERENT
            }
        }.getOrDefault(LikeRating.INDIFFERENT)
    }

    suspend fun fetchWritablePlaylists(
        mode: ContentMode,
        language: String,
        cookieHeader: String
    ): List<PlaylistDetails> = withContext(Dispatchers.IO) {
        val all = fetchSyncedPlaylists(mode, language, cookieHeader)
        all.filter { pl ->
            val id = pl.id.removePrefix("VL")
            when {
                id == "WL" -> mode == ContentMode.YOUTUBE
                id == "LL" || id == "LM" -> false
                id.startsWith("RD") || id.startsWith("OL") -> false
                else -> true
            }
        }
    }

    suspend fun addVideoToRemotePlaylist(
        playlistId: String,
        videoId: String,
        mode: ContentMode,
        cookieHeader: String
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanPlId = playlistId.removePrefix("VL").trim()
        if (cleanPlId.isBlank() || videoId.isBlank() || cookieHeader.isBlank()) return@withContext false
        val body = buildClientPayload(mode, "fr") {
            put("playlistId", cleanPlId)
            put("actions", buildJsonArray {
                add(buildJsonObject {
                    put("action", "ACTION_ADD_VIDEO")
                    put("addedVideoId", videoId)
                })
            })
        }
        runCatching {
            val resp = postInnertube(mode, "browse/edit_playlist", body, cookieHeader)
            val status = resp["status"]?.strOrNull().orEmpty()
            val ok = status.isBlank() || status.equals("STATUS_SUCCEEDED", ignoreCase = true)
            logger.info("InnertubeClient", "addVideoToRemotePlaylist $videoId -> $cleanPlId ($mode): status=$status ok=$ok")
            ok
        }.onFailure {
            logger.warn("InnertubeClient", "Failed to add $videoId to playlist $cleanPlId ($mode)", it)
        }.getOrDefault(false)
    }

    suspend fun createRemotePlaylist(
        title: String,
        firstVideoId: String?,
        mode: ContentMode,
        cookieHeader: String,
        initialVideoIds: List<String> = emptyList()
    ): PlaylistDetails? = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank() || cookieHeader.isBlank()) return@withContext null
        val allIds = (listOfNotNull(firstVideoId?.takeIf { it.isNotBlank() }) + initialVideoIds)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        val initialBatch = allIds.take(40)
        val remaining = allIds.drop(40)
        val body = buildClientPayload(mode, "fr") {
            put("title", cleanTitle)
            put("privacyStatus", "PRIVATE")
            if (initialBatch.isNotEmpty()) {
                put("videoIds", buildJsonArray {
                    initialBatch.forEach { add(it) }
                })
            }
        }
        val created = runCatching {
            val resp = postInnertube(mode, "playlist/create", body, cookieHeader)
            val plId = resp["playlistId"]?.strOrNull()?.trim().orEmpty()
            if (plId.isBlank()) null
            else PlaylistDetails(
                id = plId,
                title = cleanTitle,
                author = if (mode == ContentMode.YOUTUBE_MUSIC) "YouTube Music" else "YouTube"
            )
        }.onFailure {
            logger.warn("InnertubeClient", "Failed to create remote playlist '$cleanTitle' ($mode)", it)
        }.getOrNull()
        if (created != null && remaining.isNotEmpty()) {
            addVideosToRemotePlaylist(created.id, remaining, mode, cookieHeader)
        }
        created
    }

    suspend fun addVideosToRemotePlaylist(
        playlistId: String,
        videoIds: List<String>,
        mode: ContentMode,
        cookieHeader: String
    ): Int = withContext(Dispatchers.IO) {
        val cleanPlId = playlistId.removePrefix("VL").trim()
        val cleanIds = videoIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleanPlId.isBlank() || cleanIds.isEmpty() || cookieHeader.isBlank()) return@withContext 0
        var totalAdded = 0
        for (chunk in cleanIds.chunked(40)) {
            val body = buildClientPayload(mode, "fr") {
                put("playlistId", cleanPlId)
                put("actions", buildJsonArray {
                    chunk.forEach { vid ->
                        add(buildJsonObject {
                            put("action", "ACTION_ADD_VIDEO")
                            put("addedVideoId", vid)
                        })
                    }
                })
            }
            val ok = runCatching {
                val resp = postInnertube(mode, "browse/edit_playlist", body, cookieHeader)
                val status = resp["status"]?.strOrNull().orEmpty()
                status.isBlank() || status.equals("STATUS_SUCCEEDED", ignoreCase = true)
            }.onFailure {
                logger.warn("InnertubeClient", "Batch add failed for playlist $cleanPlId ($mode)", it)
            }.getOrDefault(false)
            if (ok) totalAdded += chunk.size
        }
        totalAdded
    }

    suspend fun saveCommunityPlaylistToLibrary(
        playlistId: String,
        mode: ContentMode,
        cookieHeader: String
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanPlId = playlistId.removePrefix("VL").trim()
        if (cleanPlId.isBlank() || cleanPlId.startsWith("RD") || cookieHeader.isBlank()) {
            return@withContext false
        }
        val likeBody = buildClientPayload(mode, "fr") {
            put("target", buildJsonObject {
                put("playlistId", cleanPlId)
            })
        }
        val likedOk = runCatching {
            val resp = postInnertube(mode, "like/like", likeBody, cookieHeader)
            val hasActions = resp["actions"] != null || resp["responseContext"] != null
            logger.info("InnertubeClient", "saveCommunityPlaylist (like/like) $cleanPlId ($mode) -> ok=$hasActions")
            hasActions
        }.onFailure {
            logger.warn("InnertubeClient", "like/like failed for playlist $cleanPlId ($mode)", it)
        }.getOrDefault(false)
        if (likedOk) return@withContext true

        val libBody = buildClientPayload(mode, "fr") {
            put("playlistId", cleanPlId)
        }
        runCatching {
            postInnertube(mode, "playlist/add_to_library", libBody, cookieHeader)
            logger.info("InnertubeClient", "saveCommunityPlaylist (add_to_library) $cleanPlId ($mode) -> ok")
            true
        }.onFailure {
            logger.warn("InnertubeClient", "playlist/add_to_library failed for $cleanPlId ($mode)", it)
        }.getOrDefault(false)
    }

    suspend fun fetchSyncedHistory(
        mode: ContentMode,
        language: String,
        cookieHeader: String
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val browseId = if (mode == ContentMode.YOUTUBE_MUSIC) "FEmusic_history" else "FEhistory"
        val body = buildClientPayload(mode, language) {
            put("browseId", browseId)
        }
        val root = postInnertube(mode, "browse", body, cookieHeader, language)
        val out = mutableListOf<MediaItem>()
        val seen = hashSetOf<String>()
        if (mode == ContentMode.YOUTUBE_MUSIC) {
            collectMusicListItems(root, out, seen, mode)
            collectMusicTwoRowItems(root, out, seen, mode)
        } else {
            collectYouTubeItems(root, out, seen, mode)
        }
        out
    }

    suspend fun fetchSyncedPlaylists(
        mode: ContentMode,
        language: String,
        cookieHeader: String
    ): List<PlaylistDetails> = withContext(Dispatchers.IO) {
        val cleanCookie = YouTubeCookieSanitizer.sanitize(cookieHeader).ifBlank { cookieHeader }
        val primaryQueries: List<Pair<ContentMode, String>> = if (mode == ContentMode.YOUTUBE_MUSIC) {
            listOf(
                ContentMode.YOUTUBE_MUSIC to "FEmusic_liked_playlists",
                ContentMode.YOUTUBE_MUSIC to "FEmusic_library_landing"
            )
        } else {
            listOf(
                ContentMode.YOUTUBE to "FEplaylist_aggregation",
                ContentMode.YOUTUBE to "FElibrary"
            )
        }

        val roots = primaryQueries.map { (qMode, bId) ->
            async {
                runCatching {
                    val body = buildClientPayload(qMode, language) {
                        put("browseId", bId)
                    }
                    postInnertube(qMode, "browse", body, cleanCookie, language)
                }.onFailure {
                    logger.warn("InnertubeClient", "Browse $bId failed for $qMode", it)
                }.getOrNull()
            }
        }.awaitAll().filterNotNull()

        val collected = linkedMapOf<String, PlaylistDetails>()
        for (root in roots) {
            collectPlaylistsFromRoot(root, collected)
        }

        // Cross-mode fallback if primary browse returned no custom user playlists
        val hasCustomPlaylists = collected.keys.any { it !in setOf("LL", "WL", "LM") }
        if (!hasCustomPlaylists) {
            val secondaryQueries = if (mode == ContentMode.YOUTUBE_MUSIC) {
                listOf(ContentMode.YOUTUBE to "FEplaylist_aggregation", ContentMode.YOUTUBE to "FElibrary")
            } else {
                listOf(ContentMode.YOUTUBE_MUSIC to "FEmusic_liked_playlists")
            }
            val extraRoots = secondaryQueries.map { (qMode, bId) ->
                async {
                    runCatching {
                        val body = buildClientPayload(qMode, language) {
                            put("browseId", bId)
                        }
                        postInnertube(qMode, "browse", body, cleanCookie, language)
                    }.onFailure {
                        logger.warn("InnertubeClient", "Fallback browse $bId failed for $qMode", it)
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull()
            for (root in extraRoots) {
                collectPlaylistsFromRoot(root, collected)
            }
        }

        // Build final ordered list: put mode's special playlists first (using real YouTube metadata/thumb if found!)
        val ordered = linkedMapOf<String, PlaylistDetails>()
        if (mode == ContentMode.YOUTUBE_MUSIC) {
            val likedTitle = if (language.equals("en", ignoreCase = true)) "Liked songs" else "Titres \"J'aime\""
            ordered["LM"] = collected["LM"] ?: PlaylistDetails(id = "LM", title = likedTitle, author = "YouTube Music")
        } else {
            val likedTitle = if (language.equals("en", ignoreCase = true)) "Liked videos" else "Vidéos \"J'aime\""
            val wlTitle = if (language.equals("en", ignoreCase = true)) "Watch later" else "À regarder plus tard"
            ordered["LL"] = collected["LL"] ?: PlaylistDetails(id = "LL", title = likedTitle, author = "YouTube")
            ordered["WL"] = collected["WL"] ?: PlaylistDetails(id = "WL", title = wlTitle, author = "YouTube")
        }
        for ((id, pl) in collected) {
            if (!ordered.containsKey(id)) {
                ordered[id] = pl
            }
        }

        // Enrich missing thumbnails (especially LL, WL, LM) by peeking playlist header / first item
        val missingThumbIds = ordered.values
            .filter { it.thumbnailUrl.isBlank() }
            .take(8)
            .map { it.id }

        if (missingThumbIds.isNotEmpty()) {
            val fetchedThumbs = missingThumbIds.map { plId ->
                async {
                    val fetchMode = if (plId == "LM") ContentMode.YOUTUBE_MUSIC else mode
                    val thumb = runCatching {
                        val browseId = if (plId.startsWith("VL")) plId else "VL$plId"
                        val body = buildClientPayload(fetchMode, language) {
                            put("browseId", browseId)
                        }
                        val root = postInnertube(fetchMode, "browse", body, cleanCookie, language)
                        parseBrowsePlaylist(root, plId, fetchMode, isMix = false).thumbnailUrl
                    }.getOrNull().orEmpty()
                    plId to thumb
                }
            }.awaitAll()

            for ((plId, thumb) in fetchedThumbs) {
                if (thumb.isNotBlank()) {
                    ordered[plId]?.let { existing ->
                        ordered[plId] = existing.copy(thumbnailUrl = CounterpartMatcher.normalizeHighResThumbnail(thumb))
                    }
                }
            }
        }

        logger.info(
            "InnertubeClient",
            "Synced playlists for $mode: ${ordered.size} total (${ordered.values.count { it.thumbnailUrl.isNotBlank() }} with thumbnails)"
        )
        ordered.values.toList()
    }

    internal fun collectPlaylistsFromRoot(
        root: JsonObject,
        out: MutableMap<String, PlaylistDetails>
    ) {
        fun putOrUpgrade(pl: PlaylistDetails) {
            val cleanId = pl.id.removePrefix("VL").trim()
            if (cleanId.isBlank()) return
            val normalizedThumb = CounterpartMatcher.normalizeHighResThumbnail(pl.thumbnailUrl)
            val normalizedPl = pl.copy(id = cleanId, thumbnailUrl = normalizedThumb)
            val existing = out[cleanId]
            if (existing == null) {
                out[cleanId] = normalizedPl
            } else if (existing.thumbnailUrl.isBlank() && normalizedThumb.isNotBlank()) {
                out[cleanId] = existing.copy(
                    thumbnailUrl = normalizedThumb,
                    title = existing.title.ifBlank { normalizedPl.title },
                    author = existing.author.ifBlank { normalizedPl.author }
                )
            }
        }

        // 1. YouTube Music two-row cards
        val twoRows = mutableListOf<JsonObject>()
        findObjectsByKey(root, "musicTwoRowItemRenderer", twoRows)
        for (item in twoRows) {
            val browseEp = item["navigationEndpoint"]?.objOrNull()
                ?.get("browseEndpoint")?.objOrNull()
            val pageType = browseEp?.get("browseEndpointContextSupportedConfigs")?.objOrNull()
                ?.get("browseEndpointContextMusicConfig")?.objOrNull()
                ?.get("pageType")?.strOrNull().orEmpty()
            val rawBrowseId = browseEp?.get("browseId")?.strOrNull() ?: continue
            val isPlaylistBrowse = pageType == "MUSIC_PAGE_TYPE_PLAYLIST" ||
                rawBrowseId.startsWith("VL") ||
                rawBrowseId == "LM"
            if (!isPlaylistBrowse) continue

            val cleanId = rawBrowseId.removePrefix("VL")
            if (cleanId.isBlank()) continue
            val title = extractText(item["title"]).ifBlank { "Playlist" }
            val sub = extractText(item["subtitle"])
            val thumb = extractBestThumbnail(
                item["thumbnailRenderer"]?.objOrNull()
                    ?.get("musicThumbnailRenderer")?.objOrNull()
                    ?.get("thumbnail"),
                ""
            )
            putOrUpgrade(PlaylistDetails(id = cleanId, title = title, author = sub, thumbnailUrl = thumb))
        }

        // 2. YouTube Music list-style library playlists
        val listRows = mutableListOf<JsonObject>()
        findObjectsByKey(root, "musicResponsiveListItemRenderer", listRows)
        for (row in listRows) {
            val browseEp = row["navigationEndpoint"]?.objOrNull()
                ?.get("browseEndpoint")?.objOrNull()
            val pageType = browseEp?.get("browseEndpointContextSupportedConfigs")?.objOrNull()
                ?.get("browseEndpointContextMusicConfig")?.objOrNull()
                ?.get("pageType")?.strOrNull().orEmpty()
            val rawBrowseId = browseEp?.get("browseId")?.strOrNull() ?: continue
            val isPlaylistBrowse = pageType == "MUSIC_PAGE_TYPE_PLAYLIST" ||
                rawBrowseId.startsWith("VL") ||
                rawBrowseId == "LM"
            if (!isPlaylistBrowse) continue

            val cleanId = rawBrowseId.removePrefix("VL")
            if (cleanId.isBlank()) continue
            val flexCols = row["flexColumns"]?.arrOrNull().orEmpty()
            val title = flexCols.firstOrNull()?.objOrNull()
                ?.get("musicResponsiveListItemFlexColumnRenderer")?.objOrNull()
                ?.get("text")?.let(::extractText)?.ifBlank { null } ?: "Playlist"
            val sub = flexCols.getOrNull(1)?.objOrNull()
                ?.get("musicResponsiveListItemFlexColumnRenderer")?.objOrNull()
                ?.get("text")?.let(::extractText).orEmpty()
            val thumb = extractBestThumbnail(
                row["thumbnail"]?.objOrNull()
                    ?.get("musicThumbnailRenderer")?.objOrNull()
                    ?.get("thumbnail"),
                ""
            )
            putOrUpgrade(PlaylistDetails(id = cleanId, title = title, author = sub, thumbnailUrl = thumb))
        }

        // 3. Classic YouTube playlist renderers
        val ytPlaylists = mutableListOf<JsonObject>()
        findObjectsByKey(root, "playlistRenderer", ytPlaylists)
        findObjectsByKey(root, "gridPlaylistRenderer", ytPlaylists)
        findObjectsByKey(root, "compactPlaylistRenderer", ytPlaylists)
        for (pl in ytPlaylists) {
            val id = pl["playlistId"]?.strOrNull()?.removePrefix("VL") ?: continue
            if (id.isBlank()) continue
            val title = extractText(pl["title"]).ifBlank { "Playlist" }
            val author = extractText(pl["shortBylineText"]).ifBlank { extractText(pl["longBylineText"]) }
            val thumb = extractBestThumbnail(
                pl["thumbnailRenderer"]?.objOrNull()
                    ?.get("playlistVideoThumbnailRenderer")?.objOrNull()
                    ?.get("thumbnail")
                    ?: pl["thumbnail"]
                    ?: pl["thumbnails"]?.arrOrNull()?.firstOrNull(),
                ""
            )
            putOrUpgrade(PlaylistDetails(id = id, title = title, author = author, thumbnailUrl = thumb))
        }

        // 4. Modern YouTube lockupViewModel (FElibrary & FEplaylist_aggregation)
        val lockups = mutableListOf<JsonObject>()
        findObjectsByKey(root, "lockupViewModel", lockups)
        for (lk in lockups) {
            val contentType = lk["contentType"]?.strOrNull().orEmpty()
            val rawId = lk["contentId"]?.strOrNull()?.removePrefix("VL").orEmpty()
            val looksPlaylist = contentType.contains("PLAYLIST", ignoreCase = true) ||
                rawId.startsWith("PL") || rawId.startsWith("OL") || rawId == "LL" || rawId == "WL" || rawId == "LM"
            if (!looksPlaylist || rawId.isBlank()) continue
            val meta = lk["metadata"]?.objOrNull()?.get("lockupMetadataViewModel")?.objOrNull()
            val title = extractText(meta?.get("title")).ifBlank { "Playlist" }
            val metaRows = meta?.get("metadata")?.objOrNull()
                ?.get("contentMetadataViewModel")?.objOrNull()
                ?.get("metadataRows")?.arrOrNull().orEmpty()
            val sub = metaRows.firstOrNull()?.objOrNull()?.get("metadataParts")?.arrOrNull()
                ?.mapNotNull { it.objOrNull()?.get("text")?.let(::extractText)?.takeIf { s -> s.isNotBlank() } }
                ?.joinToString(" • ")
                .orEmpty()
            val thumb = extractLockupThumb(lk, "")
            putOrUpgrade(PlaylistDetails(id = rawId, title = title, author = sub.ifBlank { "YouTube" }, thumbnailUrl = thumb))
        }
    }

    private fun buildClientPayload(
        mode: ContentMode,
        language: String,
        extra: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit
    ): JsonObject {
        val hl = if (language.equals("en", ignoreCase = true)) "en" else "fr"
        val gl = if (hl == "fr") "FR" else "US"
        return buildJsonObject {
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    if (mode == ContentMode.YOUTUBE_MUSIC) {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", YTM_CLIENT_VERSION)
                    } else {
                        put("clientName", "WEB")
                        put("clientVersion", YT_CLIENT_VERSION)
                    }
                    put("hl", hl)
                    put("gl", gl)
                })
            })
            extra()
        }
    }

    private fun postInnertube(
        mode: ContentMode,
        endpoint: String,
        payload: JsonObject,
        cookieHeader: String?,
        language: String = "fr",
        fallbackUnauthenticatedOn401: Boolean = false
    ): JsonObject {
        val origin = if (mode == ContentMode.YOUTUBE_MUSIC) {
            "https://music.youtube.com"
        } else {
            "https://www.youtube.com"
        }
        val clientId = if (mode == ContentMode.YOUTUBE_MUSIC) "67" else "1"
        val clientVersion = if (mode == ContentMode.YOUTUBE_MUSIC) YTM_CLIENT_VERSION else YT_CLIENT_VERSION
        val apiKey = cachedVisitorContext?.apiKey.orEmpty()
        val url = if (apiKey.isNotBlank()) {
            "$origin/youtubei/v1/$endpoint?key=$apiKey&prettyPrint=false"
        } else {
            "$origin/youtubei/v1/$endpoint?prettyPrint=false"
        }
        val acceptLang = if (language.equals("en", ignoreCase = true)) {
            "en-US,en;q=0.9,fr;q=0.8"
        } else {
            "fr-FR,fr;q=0.9,en-US;q=0.8,en;q=0.7"
        }
        val cleanCookies = YouTubeCookieSanitizer.sanitize(cookieHeader).takeIf { it.isNotBlank() }

        fun executeCall(withCookies: String?): Pair<Int, String> {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Accept-Language", acceptLang)
                .header("Content-Type", "application/json")
                .header("Origin", origin)
                .header("Referer", "$origin/")
                .header("X-YouTube-Client-Name", clientId)
                .header("X-YouTube-Client-Version", clientVersion)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))

            if (!withCookies.isNullOrBlank()) {
                reqBuilder.header("Cookie", withCookies)
                buildSapisidAuthHeader(withCookies, origin)?.let { auth ->
                    reqBuilder.header("Authorization", auth)
                }
                reqBuilder.header("X-Origin", origin)
                reqBuilder.header("X-Goog-AuthUser", "0")
                reqBuilder.header("X-Youtube-Bootstrap-Logged-In", "true")
            }

            return httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                resp.code to resp.body?.string().orEmpty()
            }
        }

        val (code, bodyStr) = executeCall(cleanCookies)
        if (code in 200..299) {
            return json.parseToJsonElement(bodyStr).jsonObject
        }
        if (code == 401 && cleanCookies != null && fallbackUnauthenticatedOn401) {
            val (guestCode, guestBody) = executeCall(null)
            if (guestCode in 200..299) {
                return json.parseToJsonElement(guestBody).jsonObject
            }
            throw IllegalStateException("Innertube HTTP $guestCode on $endpoint")
        }
        if (code == 401) {
            throw InnertubeAuthException("Innertube HTTP 401 on $endpoint")
        }
        throw IllegalStateException("Innertube HTTP $code on $endpoint")
    }

    private fun buildSapisidAuthHeader(cookieHeader: String, origin: String): String? {
        val cookies = linkedMapOf<String, String>()
        for (part in cookieHeader.split(";")) {
            val idx = part.indexOf('=')
            if (idx > 0) {
                val k = part.substring(0, idx).trim()
                val v = part.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) {
                    cookies[k] = v
                }
            }
        }
        val p3 = cookies["__Secure-3PAPISID"]
        val p1 = cookies["__Secure-1PAPISID"]
        val raw = cookies["SAPISID"] ?: p3 ?: p1
        val ts = System.currentTimeMillis() / 1000L

        fun sha1Hash(sid: String): String = MessageDigest.getInstance("SHA-1")
            .digest("$ts $sid $origin".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        val parts = mutableListOf<String>()
        raw?.let { parts.add("SAPISIDHASH ${ts}_${sha1Hash(it)}") }
        p1?.let { parts.add("SAPISID1PHASH ${ts}_${sha1Hash(it)}") }
        p3?.let { parts.add("SAPISID3PHASH ${ts}_${sha1Hash(it)}") }
        return if (parts.isEmpty()) null else parts.joinToString(" ")
    }

    internal fun parseHomeResponsePage(root: JsonObject, mode: ContentMode): HomeFeedPage {
        val shelves = mutableListOf<FeedShelf>()
        if (mode == ContentMode.YOUTUBE_MUSIC) {
            val carousels = mutableListOf<JsonObject>()
            findObjectsByKey(root, "musicCarouselShelfRenderer", carousels)
            for ((idx, carousel) in carousels.withIndex()) {
                val title = extractText(
                    carousel["header"]?.objOrNull()
                        ?.get("musicCarouselShelfBasicHeaderRenderer")?.objOrNull()
                        ?.get("title")
                ).ifBlank { "Music Picks" }
                val items = mutableListOf<MediaItem>()
                val seen = hashSetOf<String>()
                collectMusicTwoRowItems(carousel, items, seen, mode)
                collectMusicListItems(carousel, items, seen, mode)
                if (items.isNotEmpty()) {
                    shelves.add(FeedShelf(id = "ytm_c_$idx", title = title, items = items, isHorizontal = true))
                }
            }

            val musicShelves = mutableListOf<JsonObject>()
            findObjectsByKey(root, "musicShelfRenderer", musicShelves)
            for ((idx, shelf) in musicShelves.withIndex()) {
                val title = extractText(shelf["title"]).ifBlank { "Titres recommandés" }
                val items = mutableListOf<MediaItem>()
                val seen = hashSetOf<String>()
                collectMusicListItems(shelf, items, seen, mode)
                collectMusicTwoRowItems(shelf, items, seen, mode)
                if (items.isNotEmpty()) {
                    shelves.add(FeedShelf(id = "ytm_s_$idx", title = title, items = items, isHorizontal = false))
                }
            }
            if (shelves.isNotEmpty()) {
                val nextToken = extractPaginationToken(
                    root = root,
                    preferredContainerKeys = listOf("sectionListRenderer", "sectionListContinuation")
                )
                return HomeFeedPage(shelves = shelves, continuationToken = nextToken)
            }
        }

        // For standard YouTube Home (`FEwhat_to_watch`), extract ONLY genuine personalized
        // `richItemRenderer` entries from `richGridRenderer.contents` so generic promo sections
        // (Shorts, Breaking News, "Latest music releases" album dumps, Playables, ads) do NOT
        // pollute the user's personalized recommendations feed.
        val richGrids = mutableListOf<JsonObject>()
        findObjectsByKey(root, "richGridRenderer", richGrids)
        if (richGrids.isNotEmpty()) {
            val personalizedItems = mutableListOf<MediaItem>()
            val seenPersonalized = hashSetOf<String>()
            var gridContinuation: String? = null
            for (grid in richGrids) {
                val contents = grid["contents"]?.arrOrNull().orEmpty()
                for (entry in contents) {
                    val obj = entry.objOrNull() ?: continue
                    val contToken = extractContinuationItemToken(obj)
                    if (!contToken.isNullOrBlank()) {
                        gridContinuation = contToken
                        continue
                    }
                    val richItem = obj["richItemRenderer"]?.objOrNull() ?: continue
                    val itemContent = richItem["content"]?.objOrNull() ?: continue
                    // Skip inline ads, Shorts, posts, and radio/mix promos
                    if (itemContent.keys.any { it in IGNORED_AD_KEYS || it in IGNORED_HOME_CONTENT_KEYS }) {
                        continue
                    }
                    collectYouTubeItems(itemContent, personalizedItems, seenPersonalized, mode)
                }
            }
            if (personalizedItems.isNotEmpty()) {
                shelves.add(
                    FeedShelf(
                        id = "yt_main_feed",
                        title = if (mode == ContentMode.YOUTUBE_MUSIC) "Titres recommandés" else "Recommandations",
                        items = personalizedItems,
                        isHorizontal = false
                    )
                )
                return HomeFeedPage(shelves = shelves, continuationToken = gridContinuation)
            }
        }

        val richShelves = mutableListOf<JsonObject>()
        findObjectsByKey(root, "richShelfRenderer", richShelves)
        for ((idx, shelf) in richShelves.withIndex()) {
            val title = extractText(shelf["title"]).ifBlank { "Sélection" }
            val lowerTitle = title.lowercase()
            if (IGNORED_SHELF_TITLES.any { it in lowerTitle }) continue
            val items = mutableListOf<MediaItem>()
            val seen = hashSetOf<String>()
            collectYouTubeItems(shelf, items, seen, mode)
            if (items.isNotEmpty()) {
                shelves.add(FeedShelf(id = "yt_rs_$idx", title = title, items = items, isHorizontal = true))
            }
        }

        val allItems = mutableListOf<MediaItem>()
        val seenAll = hashSetOf<String>()
        collectYouTubeItems(root, allItems, seenAll, mode)
        val alreadyInShelves = shelves.flatMap { it.items }.map { it.id }.toHashSet()
        val remaining = allItems.filterNot { alreadyInShelves.contains(it.id) }
        if (remaining.isNotEmpty()) {
            shelves.add(
                FeedShelf(
                    id = "yt_main_feed",
                    title = if (mode == ContentMode.YOUTUBE_MUSIC) "Titres recommandés" else "Recommandations",
                    items = remaining,
                    isHorizontal = false
                )
            )
        }
        val fallbackCont = extractPaginationToken(
            root = root,
            preferredContainerKeys = listOf("richGridRenderer", "sectionListRenderer")
        )
        return HomeFeedPage(shelves = shelves, continuationToken = fallbackCont)
    }

    private fun parseHomeContinuationResponse(root: JsonObject, mode: ContentMode): HomeFeedPage {
        if (mode == ContentMode.YOUTUBE_MUSIC) {
            val contRoot = root["continuationContents"]?.objOrNull()
                ?.get("sectionListContinuation")?.objOrNull()
                ?: root
            val page = parseHomeResponsePage(contRoot, mode)
            if (page.shelves.isNotEmpty()) {
                return page
            }
        }

        val personalizedItems = mutableListOf<MediaItem>()
        val seen = hashSetOf<String>()
        val actions = root["onResponseReceivedActions"]?.arrOrNull().orEmpty()
        var nextToken: String? = null
        for (actEl in actions) {
            val contItems = actEl.objOrNull()
                ?.get("appendContinuationItemsAction")?.objOrNull()
                ?.get("continuationItems")?.arrOrNull().orEmpty()
            for (entry in contItems) {
                val obj = entry.objOrNull() ?: continue
                val tok = extractContinuationItemToken(obj)
                if (!tok.isNullOrBlank()) {
                    nextToken = tok
                    continue
                }
                val itemContent = obj["richItemRenderer"]?.objOrNull()?.get("content")?.objOrNull() ?: obj
                if (itemContent.keys.any { it in IGNORED_AD_KEYS || it in IGNORED_HOME_CONTENT_KEYS }) {
                    continue
                }
                collectYouTubeItems(itemContent, personalizedItems, seen, mode)
            }
        }
        if (personalizedItems.isEmpty()) {
            collectYouTubeItems(root, personalizedItems, seen, mode)
        }
        if (nextToken.isNullOrBlank()) {
            nextToken = extractPaginationToken(
                root = root,
                preferredContainerKeys = listOf("appendContinuationItemsAction", "sectionListContinuation", "richGridContinuation")
            )
        }
        val shelves = if (personalizedItems.isNotEmpty()) {
            listOf(
                FeedShelf(
                    id = "yt_main_feed",
                    title = if (mode == ContentMode.YOUTUBE_MUSIC) "Titres recommandés" else "Recommandations",
                    items = personalizedItems,
                    isHorizontal = false
                )
            )
        } else {
            emptyList()
        }
        return HomeFeedPage(shelves = shelves, continuationToken = nextToken)
    }

    private fun extractCommandContinuationToken(cmd: JsonObject?): String? {
        if (cmd == null) return null
        cmd["token"]?.strOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        cmd["continuationCommand"]?.objOrNull()
            ?.get("token")?.strOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        cmd["innertubeCommand"]?.objOrNull()?.let { inner ->
            extractCommandContinuationToken(inner)?.let { return it }
        }
        cmd["commandExecutorCommand"]?.objOrNull()
            ?.get("commands")?.arrOrNull()
            ?.forEach { el ->
                extractCommandContinuationToken(el.objOrNull())?.let { return it }
            }
        return null
    }

    private fun extractContinuationItemToken(obj: JsonObject): String? {
        val renderer = obj["continuationItemRenderer"]?.objOrNull()
            ?: obj.takeIf { it.containsKey("continuationEndpoint") }
        if (renderer != null) {
            extractCommandContinuationToken(renderer["continuationEndpoint"]?.objOrNull())?.let { return it }
        }
        val viewModel = obj["continuationItemViewModel"]?.objOrNull()
            ?: obj.takeIf { it.containsKey("continuationCommand") }
        if (viewModel != null) {
            extractCommandContinuationToken(viewModel["continuationCommand"]?.objOrNull())?.let { return it }
            extractCommandContinuationToken(viewModel["continuationEndpoint"]?.objOrNull())?.let { return it }
        }
        return null
    }

    internal fun extractPaginationToken(
        root: JsonObject,
        preferredContainerKeys: List<String> = emptyList(),
        allowRootFallback: Boolean = true
    ): String? {
        fun findTokenInSubtree(node: JsonElement): String? {
            val contItems = mutableListOf<JsonObject>()
            findObjectsByKey(node, "continuationItemRenderer", contItems)
            contItems.asReversed()
                .firstNotNullOfOrNull { extractContinuationItemToken(it) }
                ?.let { return it }

            val contViewModels = mutableListOf<JsonObject>()
            findObjectsByKey(node, "continuationItemViewModel", contViewModels)
            contViewModels.asReversed()
                .firstNotNullOfOrNull { extractContinuationItemToken(it) }
                ?.let { return it }

            val nextConts = mutableListOf<JsonObject>()
            findObjectsByKey(node, "nextContinuationData", nextConts)
            nextConts.asReversed()
                .firstNotNullOfOrNull { it["continuation"]?.strOrNull()?.takeIf { t -> t.isNotBlank() } }
                ?.let { return it }
            return null
        }

        var matchedPreferredContainer = false
        for (key in preferredContainerKeys) {
            val matches = mutableListOf<JsonObject>()
            findObjectsByKey(root, key, matches)
            if (matches.isNotEmpty()) matchedPreferredContainer = true
            for (match in matches.asReversed()) {
                findTokenInSubtree(match)?.let { return it }
            }
        }
        if (preferredContainerKeys.isNotEmpty() && matchedPreferredContainer && !allowRootFallback) {
            return null
        }
        return if (allowRootFallback || preferredContainerKeys.isEmpty()) {
            findTokenInSubtree(root)
        } else {
            null
        }
    }

    internal fun parseBrowsePlaylist(
        root: JsonObject,
        playlistId: String,
        mode: ContentMode,
        isMix: Boolean
    ): PlaylistDetails {
        val headerObj = root["header"]?.objOrNull()
        val plHeader = headerObj?.get("playlistHeaderRenderer")?.objOrNull()
        val musicHeader = headerObj?.get("musicDetailHeaderRenderer")?.objOrNull()
        val pageHeader = headerObj?.get("pageHeaderRenderer")?.objOrNull()

        val title = extractText(
            plHeader?.get("title")
                ?: musicHeader?.get("title")
                ?: pageHeader?.get("pageTitle")
        ).ifBlank { if (isMix) "Mix YouTube" else "Playlist" }

        val author = extractText(
            plHeader?.get("ownerText")
                ?: musicHeader?.get("subtitle")
        )

        val headerThumb = extractBestThumbnail(
            plHeader?.get("playlistHeaderBanner")?.objOrNull()
                ?.get("heroPlaylistThumbnailRenderer")?.objOrNull()
                ?.get("thumbnail")
                ?: musicHeader?.get("thumbnail")?.objOrNull()
                    ?.get("croppedSquareThumbnailRenderer")?.objOrNull()
                    ?.get("thumbnail")
                ?: musicHeader?.get("thumbnail")?.objOrNull()
                    ?.get("musicThumbnailRenderer")?.objOrNull()
                    ?.get("thumbnail"),
            ""
        ).ifBlank {
            val heroImgs = mutableListOf<JsonObject>()
            if (headerObj != null) findObjectsByKey(headerObj, "thumbnailViewModel", heroImgs)
            val heroUrl = heroImgs.firstOrNull()?.get("image")?.objOrNull()?.get("sources")?.arrOrNull()
                ?.maxByOrNull { s ->
                    val w = s.objOrNull()?.get("width")?.jsonPrimitive?.intOrNull ?: 0
                    val h = s.objOrNull()?.get("height")?.jsonPrimitive?.intOrNull ?: 0
                    w * h
                }?.objOrNull()?.get("url")?.strOrNull().orEmpty()
            if (heroUrl.isNotBlank()) CounterpartMatcher.normalizeHighResThumbnail(normalizeUrl(heroUrl)) else ""
        }

        val items = mutableListOf<MediaItem>()
        val seen = hashSetOf<String>()

        collectPlaylistVideoRenderers(root, items, seen, defaultAuthor = author, mode = mode)

        if (items.isEmpty()) {
            collectMusicListItems(root, items, seen, mode)
        }
        if (items.isEmpty()) {
            collectYouTubeItems(root, items, seen, mode)
        }

        val trackItems = items.filterNot { UrlParser.isPlaylistMediaItem(it) }
        val trackContainerKeys = listOf(
            "playlistVideoListRenderer",
            "musicPlaylistShelfRenderer",
            "musicShelfRenderer",
            "itemSectionRenderer"
        )
        val hasTrackContainer = trackContainerKeys.any { key ->
            val found = mutableListOf<JsonObject>()
            findObjectsByKey(root, key, found)
            found.isNotEmpty()
        }
        val plContinuation = if (hasTrackContainer) {
            extractPaginationToken(
                root = root,
                preferredContainerKeys = trackContainerKeys,
                allowRootFallback = false
            )
        } else {
            extractPaginationToken(
                root = root,
                preferredContainerKeys = listOf("sectionListRenderer"),
                allowRootFallback = true
            )
        }

        return PlaylistDetails(
            id = playlistId,
            title = title,
            author = author,
            thumbnailUrl = headerThumb.ifBlank { trackItems.firstOrNull()?.thumbnailUrl.orEmpty() },
            isMix = isMix,
            items = trackItems,
            continuationToken = plContinuation
        )
    }

    private fun collectPlaylistVideoRenderers(
        root: JsonElement,
        items: MutableList<MediaItem>,
        seen: MutableSet<String>,
        defaultAuthor: String,
        mode: ContentMode
    ) {
        val plRenderers = mutableListOf<JsonObject>()
        findObjectsByKey(root, "playlistVideoRenderer", plRenderers)
        for (r in plRenderers) {
            val vid = r["videoId"]?.strOrNull()?.trim().orEmpty()
            if (vid.isEmpty() || !seen.add(vid)) continue
            val t = extractText(r["title"]).ifBlank { vid }
            val a = extractText(r["shortBylineText"]).ifBlank { defaultAuthor }
            val durStr = extractText(r["lengthText"])
            val durSec = r["lengthSeconds"]?.strOrNull()?.toLongOrNull() ?: UrlParser.parseDurationText(durStr)
            val thumb = extractBestThumbnail(r["thumbnail"], vid)
            val watchedPct = extractThumbnailWatchedPercent(r["thumbnailOverlays"])
            items.add(
                MediaItem(
                    id = vid,
                    title = t,
                    author = a,
                    durationSeconds = durSec,
                    durationText = durStr.ifBlank { UrlParser.formatDuration(durSec) },
                    thumbnailUrl = thumb,
                    contentMode = mode,
                    watchedPercentHint = watchedPct
                )
            )
        }
    }

    private fun parseNextPlaylistPanel(
        root: JsonObject,
        playlistId: String,
        mode: ContentMode,
        isMix: Boolean
    ): PlaylistDetails {
        val panels = mutableListOf<JsonObject>()
        findObjectsByKey(root, "playlistPanelRenderer", panels)
        val panel = panels.firstOrNull()
        val title = extractText(panel?.get("title")).ifBlank {
            if (isMix) "Mix YouTube" else "Playlist"
        }

        val items = mutableListOf<MediaItem>()
        val seen = hashSetOf<String>()
        if (mode == ContentMode.YOUTUBE_MUSIC) {
            collectMusicPanelEntries(panel ?: root, items, seen)
        } else {
            val panelVideos = mutableListOf<JsonObject>()
            findObjectsByKey(panel ?: root, "playlistPanelVideoRenderer", panelVideos)
            for (pv in panelVideos) {
                val vid = pv["videoId"]?.strOrNull()?.trim().orEmpty()
                if (vid.isEmpty() || !seen.add(vid)) continue
                val t = extractText(pv["title"]).ifBlank { vid }
                val a = extractText(pv["shortBylineText"]).ifBlank { extractText(pv["longBylineText"]) }
                val durStr = extractText(pv["lengthText"])
                val durSec = UrlParser.parseDurationText(durStr)
                val thumb = extractBestThumbnail(pv["thumbnail"], vid)
                items.add(
                    MediaItem(
                        id = vid,
                        title = t,
                        author = a,
                        album = null,
                        durationSeconds = durSec,
                        durationText = durStr,
                        thumbnailUrl = thumb,
                        contentMode = mode
                    )
                )
            }
        }

        return PlaylistDetails(
            id = playlistId,
            title = title,
            author = if (isMix) "YouTube Mix" else "",
            thumbnailUrl = items.firstOrNull()?.thumbnailUrl.orEmpty(),
            isMix = isMix,
            items = items
        )
    }

    private fun collectYouTubeItems(
        element: JsonElement,
        out: MutableList<MediaItem>,
        seen: MutableSet<String>,
        defaultMode: ContentMode
    ) {
        when (element) {
            is JsonObject -> {
                element["videoRenderer"]?.objOrNull()?.let { r ->
                    parseVideoRenderer(r, defaultMode)?.let { item ->
                        if (seen.add(item.id)) out.add(item)
                    }
                    return
                }
                element["compactVideoRenderer"]?.objOrNull()?.let { r ->
                    parseVideoRenderer(r, defaultMode)?.let { item ->
                        if (seen.add(item.id)) out.add(item)
                    }
                    return
                }
                element["gridVideoRenderer"]?.objOrNull()?.let { r ->
                    parseVideoRenderer(r, defaultMode)?.let { item ->
                        if (seen.add(item.id)) out.add(item)
                    }
                    return
                }
                (element["playlistRenderer"]?.objOrNull()
                    ?: element["compactPlaylistRenderer"]?.objOrNull()
                    ?: element["gridPlaylistRenderer"]?.objOrNull()
                    ?: element["playlistCardRenderer"]?.objOrNull())?.let { pl ->
                    parseYtPlaylistOrRadioRenderer(pl, defaultMode)?.let { item ->
                        if (seen.add(item.id)) out.add(item)
                    }
                    return
                }
                (element["radioRenderer"]?.objOrNull()
                    ?: element["compactRadioRenderer"]?.objOrNull())?.let { rad ->
                    parseYtPlaylistOrRadioRenderer(rad, defaultMode)?.let { item ->
                        if (seen.add(item.id)) out.add(item)
                    }
                    return
                }
                element["lockupViewModel"]?.objOrNull()?.let { lk ->
                    parseLockupViewModel(lk, defaultMode)?.let { item ->
                        if (seen.add(item.id)) out.add(item)
                    }
                    return
                }
                for ((k, v) in element) {
                    if (k in IGNORED_AD_KEYS) continue
                    collectYouTubeItems(v, out, seen, defaultMode)
                }
            }
            is JsonArray -> {
                for (child in element) {
                    collectYouTubeItems(child, out, seen, defaultMode)
                }
            }
            else -> Unit
        }
    }

    private fun parseVideoRenderer(r: JsonObject, mode: ContentMode): MediaItem? {
        val vid = r["videoId"]?.strOrNull()?.trim().orEmpty()
        val nav = r["navigationEndpoint"]?.objOrNull()
        val watchPlEp = nav?.get("watchPlaylistEndpoint")?.objOrNull()
        val browseId = nav?.get("browseEndpoint")?.objOrNull()?.get("browseId")?.strOrNull()?.trim().orEmpty()
        val plFromNav = watchPlEp?.get("playlistId")?.strOrNull()?.trim()
            ?: browseId.takeIf { it.startsWith("VL", ignoreCase = true) }?.removePrefix("VL")

        if (vid.isEmpty() && plFromNav.isNullOrBlank()) return null
        val title = extractText(r["title"]).ifBlank { return null }
        val author = extractText(r["ownerText"])
            .ifBlank { extractText(r["longBylineText"]) }
            .ifBlank { extractText(r["shortBylineText"]) }
        val isPl = (vid.isEmpty() && !plFromNav.isNullOrBlank()) ||
            UrlParser.isProbablePlaylistId(vid) ||
            watchPlEp != null ||
            browseId.startsWith("VL", ignoreCase = true)
        if (isPl) {
            val cleanPl = (plFromNav ?: vid).removePrefix("VL").trim()
            if (cleanPl.isEmpty()) return null
            val seedVid = vid.takeUnless { it.isEmpty() || UrlParser.isProbablePlaylistId(it) }
            val thumb = extractBestThumbnail(r["thumbnail"], seedVid.orEmpty())
            val videoCount = extractText(r["videoCountText"])
            return MediaItem(
                id = cleanPl,
                title = title,
                author = listOfNotNull(author.takeIf { it.isNotBlank() }, videoCount.takeIf { it.isNotBlank() })
                    .joinToString(" • "),
                thumbnailUrl = thumb,
                contentMode = mode,
                isPlaylist = true,
                playlistId = cleanPl,
                url = MediaItem.buildWatchUrl(seedVid.orEmpty(), mode, cleanPl)
            )
        }
        val durStr = extractText(r["lengthText"])
        val durSec = UrlParser.parseDurationText(durStr)
        val views = extractText(r["shortViewCountText"]).ifBlank { extractText(r["viewCountText"]) }
        val thumb = extractBestThumbnail(r["thumbnail"], vid)
        val watchedPct = extractThumbnailWatchedPercent(r["thumbnailOverlays"])
        return MediaItem(
            id = vid,
            title = title,
            author = author,
            durationSeconds = durSec,
            durationText = durStr,
            viewsText = views,
            thumbnailUrl = thumb,
            contentMode = mode,
            watchedPercentHint = watchedPct
        )
    }

    private fun parseYtPlaylistOrRadioRenderer(r: JsonObject, mode: ContentMode): MediaItem? {
        val nav = r["navigationEndpoint"]?.objOrNull()
        val watchEp = nav?.get("watchEndpoint")?.objOrNull()
        val watchPlEp = nav?.get("watchPlaylistEndpoint")?.objOrNull()
        val browseId = nav?.get("browseEndpoint")?.objOrNull()?.get("browseId")?.strOrNull()?.trim().orEmpty()
        val rawPlId = r["playlistId"]?.strOrNull()?.trim()
            ?: watchPlEp?.get("playlistId")?.strOrNull()?.trim()
            ?: watchEp?.get("playlistId")?.strOrNull()?.trim()
            ?: browseId.takeIf { it.isNotEmpty() }
            ?: return null
        val plId = rawPlId.removePrefix("VL").trim()
        if (plId.isEmpty()) return null

        val title = extractText(r["title"]).ifBlank { return null }
        val author = extractText(r["shortBylineText"])
            .ifBlank { extractText(r["longBylineText"]) }
        val countText = extractText(r["videoCountShortText"])
            .ifBlank { extractText(r["videoCountText"]) }
            .ifBlank { extractText(r["secondaryText"]) }
        val seedVid = watchEp?.get("videoId")?.strOrNull()?.trim()
            ?.takeUnless { it.isEmpty() || UrlParser.isProbablePlaylistId(it) }
        val thumbNode = r["thumbnailRenderer"]?.objOrNull()
            ?.get("playlistVideoThumbnailRenderer")?.objOrNull()
            ?.get("thumbnail")
            ?: r["thumbnailRenderer"]?.objOrNull()
                ?.get("playlistCustomThumbnailRenderer")?.objOrNull()
                ?.get("thumbnail")
            ?: r["thumbnail"]
            ?: r["thumbnails"]?.arrOrNull()?.firstOrNull()
        val thumb = extractBestThumbnail(thumbNode, seedVid.orEmpty())
        return MediaItem(
            id = plId,
            title = title,
            author = author,
            viewsText = countText,
            thumbnailUrl = thumb,
            contentMode = mode,
            isPlaylist = true,
            playlistId = plId,
            url = MediaItem.buildWatchUrl(seedVid.orEmpty(), mode, plId)
        )
    }

    private fun parseLockupViewModel(lk: JsonObject, mode: ContentMode): MediaItem? {
        val contentType = lk["contentType"]?.strOrNull().orEmpty()
        val contentId = lk["contentId"]?.strOrNull()?.trim().orEmpty()

        val onTapCmd = lk["rendererContext"]?.objOrNull()
            ?.get("commandContext")?.objOrNull()
            ?.get("onTap")?.objOrNull()
            ?.get("innertubeCommand")?.objOrNull()
        val browseId = onTapCmd?.get("browseEndpoint")?.objOrNull()?.get("browseId")?.strOrNull()?.trim().orEmpty()
        val watchEp = onTapCmd?.get("watchEndpoint")?.objOrNull()
        val watchPlId = watchEp?.get("playlistId")?.strOrNull()?.trim().orEmpty()
        val watchVid = watchEp?.get("videoId")?.strOrNull()?.trim().orEmpty()
        val watchPlEpId = onTapCmd?.get("watchPlaylistEndpoint")?.objOrNull()?.get("playlistId")?.strOrNull()?.trim().orEmpty()

        val hasPlaylistType = contentType.contains("PLAYLIST", ignoreCase = true) ||
            contentType.contains("MIX", ignoreCase = true) ||
            contentType.contains("PODCAST", ignoreCase = true) ||
            contentType.contains("COURSE", ignoreCase = true)
        val isExplicitPlaylistTarget = hasPlaylistType ||
            browseId.startsWith("VL", ignoreCase = true) ||
            watchPlEpId.isNotEmpty() ||
            UrlParser.isProbablePlaylistId(contentId) ||
            (watchPlId.isNotEmpty() && (watchVid.isEmpty() || contentId == watchPlId))

        val effectiveId = if (isExplicitPlaylistTarget) {
            (watchPlId.ifEmpty { watchPlEpId }.ifEmpty { browseId }.ifEmpty { contentId }).removePrefix("VL").trim()
        } else {
            contentId
        }
        if (effectiveId.isEmpty()) return null

        val meta = lk["metadata"]?.objOrNull()?.get("lockupMetadataViewModel")?.objOrNull()
        val title = extractText(meta?.get("title")).ifBlank { return null }

        val metaRows = meta?.get("metadata")?.objOrNull()
            ?.get("contentMetadataViewModel")?.objOrNull()
            ?.get("metadataRows")?.arrOrNull().orEmpty()
        val parts = metaRows.mapNotNull { row ->
            row.objOrNull()?.get("metadataParts")?.arrOrNull()
                ?.mapNotNull { it.objOrNull()?.get("text")?.let(::extractText)?.takeIf { s -> s.isNotBlank() } }
                ?.joinToString(" • ")
                ?.takeIf { it.isNotBlank() }
        }
        val author = parts.firstOrNull().orEmpty()
        val views = parts.getOrNull(1).orEmpty()
        val durStr = if (isExplicitPlaylistTarget) "" else extractLockupDuration(lk)
        val durSec = UrlParser.parseDurationText(durStr)
        val fallbackThumbId = if (isExplicitPlaylistTarget) {
            watchVid.takeUnless { it.isEmpty() || UrlParser.isProbablePlaylistId(it) }.orEmpty()
        } else {
            effectiveId
        }
        val thumb = extractLockupThumb(lk, fallbackThumbId)
        val watchedPct = if (isExplicitPlaylistTarget) null else extractLockupWatchedPercent(lk)
        val watchUrl = if (isExplicitPlaylistTarget) {
            val seedVid = watchVid.takeUnless { it.isEmpty() || UrlParser.isProbablePlaylistId(it) }.orEmpty()
            MediaItem.buildWatchUrl(seedVid, mode, effectiveId)
        } else {
            MediaItem.buildWatchUrl(effectiveId, mode, null)
        }

        return MediaItem(
            id = effectiveId,
            title = title,
            author = author,
            durationSeconds = durSec,
            durationText = durStr,
            viewsText = views,
            thumbnailUrl = thumb,
            contentMode = mode,
            isPlaylist = isExplicitPlaylistTarget,
            playlistId = if (isExplicitPlaylistTarget) effectiveId else null,
            watchedPercentHint = watchedPct,
            url = watchUrl
        )
    }

    private fun extractThumbnailWatchedPercent(overlaysElement: JsonElement?): Int? {
        val overlays = overlaysElement?.arrOrNull().orEmpty()
        for (ov in overlays) {
            val resumeRenderer = ov.objOrNull()?.get("thumbnailOverlayResumePlaybackRenderer")?.objOrNull()
                ?: continue
            val pct = resumeRenderer["percentDurationWatched"]?.jsonPrimitive?.let { p ->
                p.intOrNull ?: p.doubleOrNull?.toInt()
            }
            if (pct != null && pct in 1..100) {
                return pct
            }
        }
        return null
    }

    private fun extractLockupWatchedPercent(lk: JsonObject): Int? {
        val contentImage = lk["contentImage"]?.objOrNull() ?: return null
        val bars = mutableListOf<JsonObject>()
        findObjectsByKey(contentImage, "thumbnailOverlayProgressBarViewModel", bars)
        for (bar in bars) {
            val pct = bar["startPercent"]?.jsonPrimitive?.let { p ->
                p.intOrNull ?: p.doubleOrNull?.toInt()
            }
            if (pct != null && pct in 1..100) {
                return pct
            }
        }
        return null
    }

    private fun extractLockupThumb(lk: JsonObject, fallbackVideoId: String): String {
        val contentImage = lk["contentImage"]?.objOrNull()
        val thumbVm = contentImage?.get("collectionThumbnailViewModel")?.objOrNull()
            ?.get("primaryThumbnail")?.objOrNull()
            ?.get("thumbnailViewModel")?.objOrNull()
            ?: contentImage?.get("thumbnailViewModel")?.objOrNull()
            ?: run {
                val nested = mutableListOf<JsonObject>()
                if (contentImage != null) findObjectsByKey(contentImage, "thumbnailViewModel", nested)
                nested.firstOrNull()
            }
        val sources = thumbVm?.get("image")?.objOrNull()?.get("sources")?.arrOrNull()
        val url = sources?.maxByOrNull { s ->
            val w = s.objOrNull()?.get("width")?.jsonPrimitive?.intOrNull ?: 0
            val h = s.objOrNull()?.get("height")?.jsonPrimitive?.intOrNull ?: 0
            w * h
        }?.objOrNull()?.get("url")?.strOrNull()
        if (!url.isNullOrBlank()) {
            return CounterpartMatcher.normalizeHighResThumbnail(normalizeUrl(url), fallbackVideoId)
        }
        return if (fallbackVideoId.isNotBlank()) "https://i.ytimg.com/vi/$fallbackVideoId/hqdefault.jpg" else ""
    }

    private fun extractLockupDuration(lk: JsonObject): String {
        val overlays = lk["contentImage"]?.objOrNull()
            ?.get("thumbnailViewModel")?.objOrNull()
            ?.get("overlays")?.arrOrNull().orEmpty()
        for (ov in overlays) {
            val badges = ov.objOrNull()
                ?.get("thumbnailOverlayBadgeViewModel")?.objOrNull()
                ?.get("thumbnailBadges")?.arrOrNull().orEmpty()
            for (b in badges) {
                val text = b.objOrNull()
                    ?.get("thumbnailBadgeViewModel")?.objOrNull()
                    ?.get("text")?.strOrNull()
                if (!text.isNullOrBlank() && text.contains(":")) {
                    return text.trim()
                }
            }
        }
        return ""
    }

    private fun collectMusicCardShelfItems(
        element: JsonElement,
        out: MutableList<MediaItem>,
        seen: MutableSet<String>,
        defaultMode: ContentMode,
        fallbackKind: MediaKind = MediaKind.UNKNOWN,
        includePodcasts: Boolean = true
    ) {
        val cardShelves = mutableListOf<JsonObject>()
        findObjectsByKey(element, "musicCardShelfRenderer", cardShelves)
        for (card in cardShelves) {
            val watchEp = card["onTap"]?.objOrNull()?.get("watchEndpoint")?.objOrNull()
                ?: card["title"]?.objOrNull()?.get("runs")?.arrOrNull()
                    ?.firstOrNull()?.objOrNull()?.get("navigationEndpoint")?.objOrNull()
                    ?.get("watchEndpoint")?.objOrNull()
                ?: card["thumbnailOverlay"]?.objOrNull()
                    ?.get("musicItemThumbnailOverlayRenderer")?.objOrNull()
                    ?.get("content")?.objOrNull()
                    ?.get("musicPlayButtonRenderer")?.objOrNull()
                    ?.get("playNavigationEndpoint")?.objOrNull()
                    ?.get("watchEndpoint")?.objOrNull()
                ?: card["buttons"]?.arrOrNull()
                    ?.firstNotNullOfOrNull { btn ->
                        btn.objOrNull()?.get("buttonRenderer")?.objOrNull()
                            ?.get("command")?.objOrNull()?.get("watchEndpoint")?.objOrNull()
                    }
            val vid = watchEp?.get("videoId")?.strOrNull()?.trim().orEmpty()
            if (vid.isEmpty()) continue

            val title = extractText(card["title"]).ifBlank { continue }
            val musicVideoType = watchEp
                ?.get("watchEndpointMusicSupportedConfigs")?.objOrNull()
                ?.get("watchEndpointMusicConfig")?.objOrNull()
                ?.get("musicVideoType")?.strOrNull()
            if (!includePodcasts && musicVideoType == "MUSIC_VIDEO_TYPE_PODCAST_EPISODE") continue

            val subRuns = card["subtitle"]?.objOrNull()?.get("runs")?.arrOrNull().orEmpty()
            val artists = mutableListOf<String>()
            val fallbackText = mutableListOf<String>()
            var album: String? = null
            var detectedLabelKind = MediaKind.UNKNOWN
            var isPodcastLabel = false
            var durStr = ""
            var durSec: Long? = null

            for (runEl in subRuns) {
                val run = runEl.objOrNull() ?: continue
                val txt = run["text"]?.strOrNull()?.trim().orEmpty()
                if (txt.isEmpty() || txt in SEPARATOR_TOKENS) continue
                val pageType = run["navigationEndpoint"]?.objOrNull()
                    ?.get("browseEndpoint")?.objOrNull()
                    ?.get("browseEndpointContextSupportedConfigs")?.objOrNull()
                    ?.get("browseEndpointContextMusicConfig")?.objOrNull()
                    ?.get("pageType")?.strOrNull().orEmpty()
                when (pageType) {
                    "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL" -> {
                        if (txt !in artists) artists.add(txt)
                    }
                    "MUSIC_PAGE_TYPE_ALBUM" -> {
                        if (album == null) album = txt
                    }
                    else -> {
                        val lower = txt.lowercase()
                        when {
                            lower in PODCAST_TYPE_LABELS -> isPodcastLabel = true
                            lower in SONG_TYPE_LABELS -> detectedLabelKind = MediaKind.SONG
                            lower in VIDEO_TYPE_LABELS -> detectedLabelKind = MediaKind.VIDEO
                            UrlParser.parseDurationText(txt) != null && durSec == null -> {
                                durSec = UrlParser.parseDurationText(txt)
                                durStr = txt
                            }
                            isMetricOrNoiseSubtitleToken(lower) -> Unit
                            lower !in TYPE_LABELS -> fallbackText.add(txt)
                        }
                    }
                }
            }
            if (!includePodcasts && isPodcastLabel) continue
            if (!seen.add(vid)) continue

            if (artists.isEmpty()) {
                fallbackText.firstOrNull()?.let { artists.add(it) }
            }
            val cleanAlbum = CounterpartMatcher.sanitizeAlbumName(album)

            val rawThumb = extractBestThumbnail(
                card["thumbnail"]?.objOrNull()
                    ?.get("musicThumbnailRenderer")?.objOrNull()
                    ?.get("thumbnail"),
                vid
            )
            val resolvedKind = resolveMusicMediaKind(musicVideoType, detectedLabelKind, fallbackKind, rawThumb)
            val finalThumb = if (resolvedKind == MediaKind.SONG) {
                CounterpartMatcher.upscaleGoogleThumbnail(rawThumb)
            } else {
                rawThumb
            }

            out.add(
                MediaItem(
                    id = vid,
                    title = title,
                    author = artists.take(2).joinToString(", "),
                    album = cleanAlbum,
                    durationSeconds = durSec,
                    durationText = durStr,
                    thumbnailUrl = finalThumb,
                    contentMode = defaultMode,
                    mediaKind = resolvedKind
                )
            )
        }
    }

    private fun isMetricOrNoiseSubtitleToken(lower: String): Boolean {
        if ("play" in lower || "view" in lower || "vue" in lower ||
            "écoute" in lower || "ecoute" in lower || "lecture" in lower ||
            "abonn" in lower || "subscriber" in lower || "auditeur" in lower
        ) {
            return true
        }
        return false
    }

    private fun collectMusicListItems(
        element: JsonElement,
        out: MutableList<MediaItem>,
        seen: MutableSet<String>,
        defaultMode: ContentMode,
        fallbackKind: MediaKind = MediaKind.UNKNOWN,
        excludedKeys: Set<String> = emptySet(),
        includePodcasts: Boolean = true
    ) {
        val listRenderers = mutableListOf<JsonObject>()
        findObjectsByKey(element, "musicResponsiveListItemRenderer", listRenderers, excludedKeys)
        for (r in listRenderers) {
            val playNav = r["overlay"]?.objOrNull()
                ?.get("musicItemThumbnailOverlayRenderer")?.objOrNull()
                ?.get("content")?.objOrNull()
                ?.get("musicPlayButtonRenderer")?.objOrNull()
                ?.get("playNavigationEndpoint")?.objOrNull()
            val playNavWatchEp = playNav?.get("watchEndpoint")?.objOrNull()
            val playNavPlaylistEp = playNav?.get("watchPlaylistEndpoint")?.objOrNull()

            val browseEp = r["navigationEndpoint"]?.objOrNull()
                ?.get("browseEndpoint")?.objOrNull()
            val navBrowseId = browseEp?.get("browseId")?.strOrNull()?.trim().orEmpty()
            val navPageType = browseEp?.get("browseEndpointContextSupportedConfigs")?.objOrNull()
                ?.get("browseEndpointContextMusicConfig")?.objOrNull()
                ?.get("pageType")?.strOrNull().orEmpty()
            val playlistIdFromRow = navBrowseId
                .takeIf { navPageType == "MUSIC_PAGE_TYPE_PLAYLIST" || it.startsWith("VL") }
                ?.removePrefix("VL")
                ?.trim()
                ?: playNavPlaylistEp?.get("playlistId")?.strOrNull()?.trim()

            val vid = r["playlistItemData"]?.objOrNull()?.get("videoId")?.strOrNull()?.trim()
                ?: playNavWatchEp?.get("videoId")?.strOrNull()?.trim()
            val isPlaylistRow = !playlistIdFromRow.isNullOrBlank() &&
                (vid.isNullOrBlank() || UrlParser.isProbablePlaylistId(vid))
            val resolvedItemId = if (isPlaylistRow) {
                playlistIdFromRow!!
            } else {
                vid.orEmpty()
            }
            if (resolvedItemId.isEmpty()) continue

            val flexCols = r["flexColumns"]?.arrOrNull().orEmpty()
            val titleCol = flexCols.firstOrNull()?.objOrNull()
                ?.get("musicResponsiveListItemFlexColumnRenderer")?.objOrNull()
            val title = titleCol?.get("text")?.let(::extractText)?.ifBlank { null } ?: continue

            val titleNavWatchEp = titleCol["text"]?.objOrNull()?.get("runs")?.arrOrNull()
                ?.firstOrNull()?.objOrNull()?.get("navigationEndpoint")?.objOrNull()
                ?.get("watchEndpoint")?.objOrNull()
            val musicVideoType = extractMusicVideoType(r)
                ?: extractWatchMusicVideoType(playNavWatchEp)
                ?: extractWatchMusicVideoType(titleNavWatchEp)
            if (!isPlaylistRow && !includePodcasts && musicVideoType == "MUSIC_VIDEO_TYPE_PODCAST_EPISODE") {
                continue
            }

            val artists = mutableListOf<String>()
            var album: String? = null
            var durationStr = ""
            var durationSec: Long? = null
            var viewsStr = ""
            val fallbackText = mutableListOf<String>()
            var detectedLabelKind = MediaKind.UNKNOWN
            var isPodcastLabel = false

            for (col in flexCols.drop(1)) {
                val runs = col.objOrNull()
                    ?.get("musicResponsiveListItemFlexColumnRenderer")?.objOrNull()
                    ?.get("text")?.objOrNull()
                    ?.get("runs")?.arrOrNull().orEmpty()
                for (runEl in runs) {
                    val run = runEl.objOrNull() ?: continue
                    val txt = run["text"]?.strOrNull()?.trim().orEmpty()
                    if (txt.isEmpty() || txt in SEPARATOR_TOKENS) continue
                    val pageType = run["navigationEndpoint"]?.objOrNull()
                        ?.get("browseEndpoint")?.objOrNull()
                        ?.get("browseEndpointContextSupportedConfigs")?.objOrNull()
                        ?.get("browseEndpointContextMusicConfig")?.objOrNull()
                        ?.get("pageType")?.strOrNull().orEmpty()
                    when (pageType) {
                        "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL" -> {
                            if (txt !in artists) artists.add(txt)
                        }
                        "MUSIC_PAGE_TYPE_ALBUM" -> {
                            if (album == null) album = txt
                        }
                        else -> {
                            val lower = txt.lowercase()
                            if (lower in PODCAST_TYPE_LABELS) {
                                isPodcastLabel = true
                            }
                            if (lower in SONG_TYPE_LABELS && detectedLabelKind == MediaKind.UNKNOWN) {
                                detectedLabelKind = MediaKind.SONG
                            } else if (lower in VIDEO_TYPE_LABELS && detectedLabelKind == MediaKind.UNKNOWN) {
                                detectedLabelKind = MediaKind.VIDEO
                            }
                            if (lower in TYPE_LABELS || lower in PODCAST_TYPE_LABELS) continue
                            val parsedDur = UrlParser.parseDurationText(txt)
                            if (parsedDur != null && durationSec == null) {
                                durationSec = parsedDur
                                durationStr = txt
                            } else if (lower.contains("play") ||
                                lower.contains("view") ||
                                lower.contains("vue") ||
                                lower.contains("écoute") ||
                                lower.contains("lecture") ||
                                lower.contains("abonn") ||
                                lower.contains("subscriber")
                            ) {
                                if (viewsStr.isEmpty()) viewsStr = txt
                            } else {
                                fallbackText.add(txt)
                            }
                        }
                    }
                }
            }
            if (!isPlaylistRow && !includePodcasts && isPodcastLabel) continue
            if (!seen.add(resolvedItemId)) continue

            if (artists.isEmpty()) {
                fallbackText.firstOrNull()?.let { artists.add(it) }
            }
            if (album == null) {
                album = fallbackText.firstNotNullOfOrNull { seg ->
                    val clean = CounterpartMatcher.sanitizeAlbumName(seg) ?: return@firstNotNullOfOrNull null
                    val isYear = clean.length == 4 && clean.all(Char::isDigit)
                    val isKnownArtist = artists.any { it.equals(clean, ignoreCase = true) }
                    if (isYear || isKnownArtist) null else clean
                }
            }
            val cleanAlbum = if (isPlaylistRow) null else CounterpartMatcher.sanitizeAlbumName(album)

            val fixedCols = r["fixedColumns"]?.arrOrNull().orEmpty()
            if (!isPlaylistRow && durationSec == null && fixedCols.isNotEmpty()) {
                val fixedTxt = fixedCols.firstOrNull()?.objOrNull()
                    ?.get("musicResponsiveListItemFixedColumnRenderer")?.objOrNull()
                    ?.get("text")?.let(::extractText).orEmpty()
                UrlParser.parseDurationText(fixedTxt)?.let {
                    durationSec = it
                    durationStr = fixedTxt
                }
            }

            val rawThumb = extractBestThumbnail(
                r["thumbnail"]?.objOrNull()
                    ?.get("musicThumbnailRenderer")?.objOrNull()
                    ?.get("thumbnail"),
                if (isPlaylistRow) "" else resolvedItemId
            )
            val mediaKind = if (isPlaylistRow) {
                MediaKind.UNKNOWN
            } else {
                resolveMusicMediaKind(musicVideoType, detectedLabelKind, fallbackKind, rawThumb)
            }
            val finalThumb = if (mediaKind == MediaKind.SONG || isPlaylistRow) {
                CounterpartMatcher.upscaleGoogleThumbnail(rawThumb)
            } else {
                rawThumb
            }
            val authorText = if (isPlaylistRow) {
                (artists + fallbackText).distinct().joinToString(" • ")
            } else {
                artists.joinToString(", ")
            }

            out.add(
                MediaItem(
                    id = resolvedItemId,
                    title = title,
                    author = authorText,
                    album = cleanAlbum,
                    durationSeconds = durationSec,
                    durationText = durationStr,
                    viewsText = viewsStr,
                    thumbnailUrl = finalThumb,
                    contentMode = defaultMode,
                    isPlaylist = isPlaylistRow,
                    playlistId = if (isPlaylistRow) resolvedItemId else null,
                    mediaKind = mediaKind,
                    url = if (isPlaylistRow) {
                        MediaItem.buildWatchUrl("", defaultMode, resolvedItemId)
                    } else {
                        MediaItem.buildWatchUrl(resolvedItemId, defaultMode, null)
                    }
                )
            )
        }
    }

    private fun collectMusicTwoRowItems(
        element: JsonElement,
        out: MutableList<MediaItem>,
        seen: MutableSet<String>,
        defaultMode: ContentMode,
        fallbackKind: MediaKind = MediaKind.UNKNOWN
    ) {
        val twoRows = mutableListOf<JsonObject>()
        findObjectsByKey(element, "musicTwoRowItemRenderer", twoRows)
        for (r in twoRows) {
            val nav = r["navigationEndpoint"]?.objOrNull()
            val watchEp = nav?.get("watchEndpoint")?.objOrNull()
            val watchPlaylistEp = nav?.get("watchPlaylistEndpoint")?.objOrNull()
            val browseEp = nav?.get("browseEndpoint")?.objOrNull()

            val browsePageType = browseEp?.get("browseEndpointContextSupportedConfigs")?.objOrNull()
                ?.get("browseEndpointContextMusicConfig")?.objOrNull()
                ?.get("pageType")?.strOrNull().orEmpty()
            val rawBrowseId = browseEp?.get("browseId")?.strOrNull().orEmpty()
            val videoId = watchEp?.get("videoId")?.strOrNull()
            val playlistId = watchEp?.get("playlistId")?.strOrNull()
                ?: watchPlaylistEp?.get("playlistId")?.strOrNull()
                ?: rawBrowseId.takeIf { it.startsWith("VL") || browsePageType == "MUSIC_PAGE_TYPE_PLAYLIST" }?.removePrefix("VL")

            val isPlaylistBrowse = browsePageType == "MUSIC_PAGE_TYPE_PLAYLIST" || rawBrowseId.startsWith("VL")
            val isPlaylistOnly = isPlaylistBrowse || (videoId.isNullOrBlank() && !playlistId.isNullOrBlank())
            val itemId = if (isPlaylistOnly) (playlistId ?: videoId ?: continue) else (videoId ?: playlistId ?: continue)
            if (!seen.add(itemId)) continue

            val title = extractText(r["title"]).ifBlank { continue }
            val subRuns = r["subtitle"]?.objOrNull()?.get("runs")?.arrOrNull().orEmpty()
            val artists = mutableListOf<String>()
            var album: String? = null
            val fallbackSubParts = mutableListOf<String>()
            var viewsStr = ""
            var detectedLabelKind = MediaKind.UNKNOWN
            for (runEl in subRuns) {
                val run = runEl.objOrNull() ?: continue
                val txt = run["text"]?.strOrNull()?.trim().orEmpty()
                if (txt.isEmpty() || txt in SEPARATOR_TOKENS) continue
                val pageType = run["navigationEndpoint"]?.objOrNull()
                    ?.get("browseEndpoint")?.objOrNull()
                    ?.get("browseEndpointContextSupportedConfigs")?.objOrNull()
                    ?.get("browseEndpointContextMusicConfig")?.objOrNull()
                    ?.get("pageType")?.strOrNull().orEmpty()
                val lower = txt.lowercase()
                when {
                    pageType == "MUSIC_PAGE_TYPE_ARTIST" || pageType == "MUSIC_PAGE_TYPE_USER_CHANNEL" -> {
                        if (txt !in artists) artists.add(txt)
                    }
                    pageType == "MUSIC_PAGE_TYPE_ALBUM" -> {
                        if (album == null) album = txt
                    }
                    lower in SONG_TYPE_LABELS -> detectedLabelKind = MediaKind.SONG
                    lower in VIDEO_TYPE_LABELS -> detectedLabelKind = MediaKind.VIDEO
                    lower in TYPE_LABELS -> Unit
                    lower.contains("play") || lower.contains("view") || lower.contains("vue") ||
                        lower.contains("lecture") || lower.contains("écoute") -> {
                        if (viewsStr.isEmpty()) viewsStr = txt
                    }
                    else -> fallbackSubParts.add(txt)
                }
            }
            val cleanAuthor = when {
                artists.isNotEmpty() -> artists.joinToString(", ")
                fallbackSubParts.isNotEmpty() -> fallbackSubParts.first()
                else -> extractText(r["subtitle"])
            }
            val musicVideoType = extractWatchMusicVideoType(watchEp)
            val rawThumb = extractBestThumbnail(
                r["thumbnailRenderer"]?.objOrNull()
                    ?.get("musicThumbnailRenderer")?.objOrNull()
                    ?.get("thumbnail"),
                videoId.orEmpty()
            )
            val mediaKind = if (isPlaylistOnly) {
                MediaKind.UNKNOWN
            } else {
                resolveMusicMediaKind(musicVideoType, detectedLabelKind, fallbackKind, rawThumb)
            }
            val finalThumb = CounterpartMatcher.normalizeHighResThumbnail(rawThumb, videoId.orEmpty())

            out.add(
                MediaItem(
                    id = itemId,
                    title = title,
                    author = cleanAuthor,
                    album = album,
                    viewsText = viewsStr,
                    thumbnailUrl = finalThumb,
                    contentMode = defaultMode,
                    isPlaylist = isPlaylistOnly,
                    playlistId = playlistId,
                    mediaKind = mediaKind
                )
            )
        }
    }

    private fun extractMusicVideoType(node: JsonElement): String? {
        val objs = mutableListOf<JsonObject>()
        findObjectsByKey(node, "watchEndpointMusicConfig", objs)
        return objs.firstNotNullOfOrNull { it["musicVideoType"]?.strOrNull() }
    }

    private fun extractWatchMusicVideoType(watchEp: JsonObject?): String? {
        return watchEp
            ?.get("watchEndpointMusicSupportedConfigs")?.objOrNull()
            ?.get("watchEndpointMusicConfig")?.objOrNull()
            ?.get("musicVideoType")?.strOrNull()
    }

    private fun mediaKindFromMusicVideoType(musicVideoType: String?): MediaKind = when (musicVideoType) {
        "MUSIC_VIDEO_TYPE_ATV" -> MediaKind.SONG
        "MUSIC_VIDEO_TYPE_OMV",
        "MUSIC_VIDEO_TYPE_UGC",
        "MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC" -> MediaKind.VIDEO
        else -> MediaKind.UNKNOWN
    }

    internal fun collectMusicPanelEntries(
        element: JsonElement,
        out: MutableList<MediaItem>,
        seen: MutableSet<String>,
        limit: Int = Int.MAX_VALUE
    ) {
        if (out.size >= limit) return
        data class PanelCand(
            val r: JsonObject,
            val vid: String,
            val thumb: String,
            val kind: MediaKind
        )

        fun buildCand(r: JsonObject): PanelCand? {
            val vid = r["videoId"]?.strOrNull()?.trim().orEmpty()
            if (vid.isBlank()) return null
            val thumb = extractBestThumbnail(r["thumbnail"], vid)
            val mvType = extractMusicVideoType(r)
            val kind = resolveMusicMediaKind(mvType, MediaKind.UNKNOWN, MediaKind.UNKNOWN, thumb)
            return PanelCand(r = r, vid = vid, thumb = thumb, kind = kind)
        }

        when (element) {
            is JsonObject -> {
                element["playlistPanelVideoWrapperRenderer"]?.objOrNull()?.let { wrapper ->
                    val candidates = mutableListOf<PanelCand>()
                    wrapper["primaryRenderer"]?.objOrNull()
                        ?.get("playlistPanelVideoRenderer")?.objOrNull()
                        ?.let(::buildCand)
                        ?.let { candidates.add(it) }
                    for (cp in wrapper["counterpart"]?.arrOrNull().orEmpty()) {
                        cp.objOrNull()
                            ?.get("counterpartRenderer")?.objOrNull()
                            ?.get("playlistPanelVideoRenderer")?.objOrNull()
                            ?.let(::buildCand)
                            ?.let { candidates.add(it) }
                    }
                    if (candidates.isEmpty()) return
                    if (candidates.any { it.vid in seen }) {
                        candidates.forEach { seen.add(it.vid) }
                        return
                    }
                    candidates.forEach { seen.add(it.vid) }

                    val songCand = candidates.firstOrNull { it.kind == MediaKind.SONG }
                    val videoCand = candidates.firstOrNull { it.kind == MediaKind.VIDEO && it.vid != songCand?.vid }
                        ?: candidates.firstOrNull { it.vid != songCand?.vid }
                    val chosen = songCand ?: candidates.firstOrNull() ?: return

                    val title = extractText(chosen.r["title"]).ifBlank { return }
                    val author = extractText(chosen.r["shortBylineText"])
                        .ifBlank { extractText(chosen.r["longBylineText"]) }
                    val album = extractAlbumFromRuns(chosen.r["longBylineText"], artistHint = author, allowFallback = true)
                        ?: songCand?.let { extractAlbumFromRuns(it.r["longBylineText"], artistHint = author, allowFallback = true) }
                    val durStr = extractText(chosen.r["lengthText"])
                    val finalThumb = if (chosen.kind == MediaKind.SONG) {
                        CounterpartMatcher.upscaleGoogleThumbnail(chosen.thumb)
                    } else {
                        chosen.thumb
                    }
                    val songThumb = songCand?.let { CounterpartMatcher.upscaleGoogleThumbnail(it.thumb) }
                    val videoThumb = videoCand?.thumb ?: if (chosen.kind == MediaKind.VIDEO) finalThumb else null

                    out.add(
                        MediaItem(
                            id = chosen.vid,
                            title = title,
                            author = author,
                            album = album,
                            durationSeconds = UrlParser.parseDurationText(durStr),
                            durationText = durStr,
                            thumbnailUrl = finalThumb,
                            contentMode = ContentMode.YOUTUBE_MUSIC,
                            mediaKind = chosen.kind,
                            counterpartAudioId = songCand?.vid,
                            counterpartAudioThumbnailUrl = songThumb,
                            counterpartVideoId = videoCand?.vid ?: if (chosen.kind == MediaKind.VIDEO) chosen.vid else null,
                            counterpartVideoThumbnailUrl = videoThumb
                        )
                    )
                    return
                }

                element["playlistPanelVideoRenderer"]?.objOrNull()?.let { r ->
                    val cand = buildCand(r) ?: return
                    if (!seen.add(cand.vid)) return
                    val title = extractText(r["title"]).ifBlank { return }
                    val author = extractText(r["shortBylineText"]).ifBlank { extractText(r["longBylineText"]) }
                    val album = extractAlbumFromRuns(r["longBylineText"], artistHint = author, allowFallback = true)
                    val durStr = extractText(r["lengthText"])
                    val finalThumb = if (cand.kind == MediaKind.SONG) {
                        CounterpartMatcher.upscaleGoogleThumbnail(cand.thumb)
                    } else {
                        cand.thumb
                    }
                    out.add(
                        MediaItem(
                            id = cand.vid,
                            title = title,
                            author = author,
                            album = album,
                            durationSeconds = UrlParser.parseDurationText(durStr),
                            durationText = durStr,
                            thumbnailUrl = finalThumb,
                            contentMode = ContentMode.YOUTUBE_MUSIC,
                            mediaKind = cand.kind,
                            counterpartAudioId = if (cand.kind == MediaKind.SONG) cand.vid else null,
                            counterpartAudioThumbnailUrl = if (cand.kind == MediaKind.SONG) finalThumb else null,
                            counterpartVideoId = if (cand.kind == MediaKind.VIDEO) cand.vid else null,
                            counterpartVideoThumbnailUrl = if (cand.kind == MediaKind.VIDEO) finalThumb else null
                        )
                    )
                    return
                }

                for ((k, v) in element) {
                    if (out.size >= limit) break
                    if (k !in IGNORED_AD_KEYS) {
                        collectMusicPanelEntries(v, out, seen, limit)
                    }
                }
            }
            is JsonArray -> {
                for (child in element) {
                    if (out.size >= limit) break
                    collectMusicPanelEntries(child, out, seen, limit)
                }
            }
            else -> Unit
        }
    }

    private fun resolveMusicMediaKind(
        musicVideoType: String?,
        labelKind: MediaKind,
        filterHint: MediaKind,
        thumbUrl: String
    ): MediaKind {
        val byType = mediaKindFromMusicVideoType(musicVideoType)
        if (byType != MediaKind.UNKNOWN) return byType
        if (labelKind != MediaKind.UNKNOWN) return labelKind
        if (filterHint != MediaKind.UNKNOWN) return filterHint
        val lower = thumbUrl.lowercase()
        return when {
            "googleusercontent.com" in lower || "ggpht.com" in lower -> MediaKind.SONG
            "i.ytimg.com" in lower -> MediaKind.VIDEO
            else -> MediaKind.SONG
        }
    }

    private fun findObjectsByKey(
        element: JsonElement,
        targetKey: String,
        out: MutableList<JsonObject>,
        excludedKeys: Set<String> = emptySet()
    ) {
        when (element) {
            is JsonObject -> {
                if (targetKey !in excludedKeys) {
                    element[targetKey]?.objOrNull()?.let { out.add(it) }
                }
                for ((k, v) in element) {
                    if (k != targetKey && k !in IGNORED_AD_KEYS && k !in excludedKeys) {
                        findObjectsByKey(v, targetKey, out, excludedKeys)
                    }
                }
            }
            is JsonArray -> {
                for (child in element) {
                    findObjectsByKey(child, targetKey, out, excludedKeys)
                }
            }
            else -> Unit
        }
    }

    private fun extractAlbumFromRuns(
        textNode: JsonElement?,
        artistHint: String = "",
        allowFallback: Boolean = false
    ): String? {
        val runs = textNode?.objOrNull()?.get("runs")?.arrOrNull().orEmpty()
        if (runs.isEmpty()) return null
        val artistHintLower = artistHint.trim().lowercase()
        val artistTokens = artistHint.split(',', '&')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
        val fallbackCandidates = mutableListOf<String>()

        for (runEl in runs) {
            val run = runEl.objOrNull() ?: continue
            val txt = run["text"]?.strOrNull()?.trim().orEmpty()
            if (txt.isEmpty() || txt in SEPARATOR_TOKENS) continue
            val pageType = run["navigationEndpoint"]?.objOrNull()
                ?.get("browseEndpoint")?.objOrNull()
                ?.get("browseEndpointContextSupportedConfigs")?.objOrNull()
                ?.get("browseEndpointContextMusicConfig")?.objOrNull()
                ?.get("pageType")?.strOrNull().orEmpty()
            when (pageType) {
                "MUSIC_PAGE_TYPE_ALBUM" -> CounterpartMatcher.sanitizeAlbumName(txt)?.let { return it }
                "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL" -> Unit
                else -> if (allowFallback && runs.size >= 3) {
                    val clean = CounterpartMatcher.sanitizeAlbumName(txt) ?: continue
                    val isYear = clean.length == 4 && clean.all { it.isDigit() }
                    val lower = clean.lowercase()
                    val isArtistMatch = lower == artistHintLower || lower in artistTokens
                    if (!isYear && !isArtistMatch) {
                        fallbackCandidates.add(clean)
                    }
                }
            }
        }
        return fallbackCandidates.firstOrNull()
    }

    private fun extractText(node: JsonElement?): String {
        val obj = node?.objOrNull() ?: return (node as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        obj["simpleText"]?.strOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        obj["content"]?.strOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val runs = obj["runs"]?.arrOrNull() ?: return ""
        return runs.mapNotNull { it.objOrNull()?.get("text")?.strOrNull() }
            .joinToString("")
            .trim()
    }

    private fun extractBestThumbnail(node: JsonElement?, fallbackVideoId: String): String {
        val obj = node?.objOrNull()
        val thumbs = obj?.get("thumbnails")?.arrOrNull() ?: node?.arrOrNull()
        val best = thumbs?.maxByOrNull { el ->
            val t = el.objOrNull()
            val w = t?.get("width")?.jsonPrimitive?.intOrNull ?: 0
            val h = t?.get("height")?.jsonPrimitive?.intOrNull ?: 0
            w * h
        }?.objOrNull()?.get("url")?.strOrNull()
        if (!best.isNullOrBlank()) {
            return CounterpartMatcher.normalizeHighResThumbnail(normalizeUrl(best), fallbackVideoId)
        }
        return if (fallbackVideoId.isNotBlank()) {
            "https://i.ytimg.com/vi/$fallbackVideoId/hqdefault.jpg"
        } else {
            ""
        }
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
    }

    private fun JsonElement.objOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement.arrOrNull(): JsonArray? = this as? JsonArray
    private fun JsonElement.strOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull

    companion object {
        private const val YT_CLIENT_VERSION = "2.20261203.03.00"
        private const val YTM_CLIENT_VERSION = "1.20261213.16.00"
        private const val YT_SEARCH_PARAMS_PLAYLISTS = "EgIQAw=="
        private const val YTM_SEARCH_PARAMS_SONGS = "EgWKAQIIAWoSEAQQAxAFEAoQCRAVEA4QEBAR"
        private const val YTM_SEARCH_PARAMS_VIDEOS = "EgWKAQIQAWoSEAQQAxAFEAoQCRAVEA4QEBAR"
        private const val YTM_SEARCH_PARAMS_PLAYLISTS = "EgeKAQQoAEABahIQBBADEAUQChAJEBUQDhAQEBE%3D"
        private const val YTM_SEARCH_PARAMS_FEATURED_PLAYLISTS = "EgeKAQQoADgBahIQBBADEAUQChAJEBUQDhAQEBE%3D"
        private const val MAX_PLAYLIST_PAGES = 50
        private const val YTM_ALL_CHAIN_SONGS_PREFIX = "__VMTUBE_YTM_ALL_SONGS__:"
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Safari/537.36"

        private const val VISITOR_CONTEXT_TTL_MS = 45L * 60L * 1000L

        private const val VISIONOS_CLIENT_ID = "101"
        private const val VISIONOS_CLIENT_VERSION = "1.02"
        private const val VISIONOS_OS_VERSION = "26.5.23O471"
        private const val VISIONOS_USER_AGENT =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"

        private val VISIONOS_SPEC = FastPlayerClientSpec(
            clientName = "VISIONOS",
            clientVersion = VISIONOS_CLIENT_VERSION,
            clientId = VISIONOS_CLIENT_ID,
            deviceMake = "Apple",
            deviceModel = "RealityDevice17,1",
            osName = "visionOS",
            osVersion = VISIONOS_OS_VERSION,
            userAgent = VISIONOS_USER_AGENT,
            androidSdkVersion = null,
            sendOriginReferer = true
        )

        private val IOS_SPEC = FastPlayerClientSpec(
            clientName = "IOS",
            clientVersion = "20.10.4",
            clientId = "5",
            deviceMake = "Apple",
            deviceModel = "iPhone16,2",
            osName = "iPhone",
            osVersion = "18.3.2.22D82",
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            androidSdkVersion = null,
            sendOriginReferer = false
        )

        private val ANDROID_VR_SPEC = FastPlayerClientSpec(
            clientName = "ANDROID_VR",
            clientVersion = "1.65.10",
            clientId = "28",
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            osName = "Android",
            osVersion = "12L",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            androidSdkVersion = 32,
            sendOriginReferer = false
        )

        private const val BOT_GATE_AUTH_COOLDOWN_MS = 20L * 60L * 1000L

        private val VISITOR_DATA_REGEX = Regex(""""visitorData":"([^"]+)"""")
        private val VISITOR_DATA_ALT_REGEX = Regex(""""VISITOR_DATA":"([^"]+)"""")
        private val API_KEY_REGEX = Regex(""""INNERTUBE_API_KEY":"([^"]+)"""")
        private val MPLY_BROWSE_REGEX = Regex("""MPLYt_[A-Za-z0-9_-]+""")

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val IGNORED_AD_KEYS = setOf(
            "promotedSparklesWebRenderer",
            "searchPyvRenderer",
            "adSlotRenderer",
            "promotedVideoRenderer",
            "displayAdRenderer",
            "inFeedAdLayoutRenderer",
            "brandVideoSingletonRenderer",
            "statementBannerRenderer",
            "feedNudgeRenderer",
            "reelShelfRenderer",
            "shortsLockupViewModel",
            "reelItemRenderer"
        )
        private val IGNORED_HOME_CONTENT_KEYS = setOf(
            "reelItemRenderer",
            "shortsLockupViewModel",
            "backstagePostThreadRenderer",
            "sharedPostRenderer",
            "miniGameCardViewModel"
        )
        private val IGNORED_SHELF_TITLES = listOf(
            "shorts", "breaking news", "dernières actualités", "playables", "jeux",
            "nouveautés musicales", "latest music", "promoted", "sponsorisé"
        )
        private val SEPARATOR_TOKENS = setOf("•", "·", "&", ",", "-")
        private val SONG_TYPE_LABELS = setOf("song", "titre", "chanson", "single", "ep")
        private val VIDEO_TYPE_LABELS = setOf("video", "vidéo", "clip")
        private val PODCAST_TYPE_LABELS = setOf("episode", "épisode", "podcast")
        private val TYPE_LABELS = SONG_TYPE_LABELS + VIDEO_TYPE_LABELS
    }
}
