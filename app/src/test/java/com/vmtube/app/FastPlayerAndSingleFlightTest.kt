package com.vmtube.app

import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.data.engine.SingleFlightResolver
import com.vmtube.app.data.network.InnertubeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class FastPlayerAndSingleFlightTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun testLogger(): AppLogger =
        AppLogger(File(System.getProperty("java.io.tmpdir"), "vmtube_fast_player_test_logs"))

    private fun jsonResponse(req: okhttp3.Request, body: String, code: Int = 200): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Error")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    private fun adaptivePlayerJson(videoId: String = "UprcpdwuwCg"): String = """
        {
          "playabilityStatus": {"status": "OK"},
          "videoDetails": {
            "videoId": "$videoId",
            "title": "Heathens",
            "author": "twenty one pilots",
            "lengthSeconds": "217"
          },
          "streamingData": {
            "adaptiveFormats": [
              {
                "itag": 248,
                "url": "https://rr1.example.com/vp9_1080.webm",
                "mimeType": "video/webm; codecs=\"vp09.00.40.08\"",
                "height": 1080,
                "fps": 24,
                "bitrate": 1494427
              },
              {
                "itag": 399,
                "url": "https://rr1.example.com/av01_1080.mp4",
                "mimeType": "video/mp4; codecs=\"av01.0.08M.08\"",
                "height": 1080,
                "fps": 24,
                "bitrate": 1409638
              },
              {
                "itag": 137,
                "url": "https://rr1.example.com/avc1_1080.mp4",
                "mimeType": "video/mp4; codecs=\"avc1.640028\"",
                "height": 1080,
                "fps": 24,
                "bitrate": 3141208
              },
              {
                "itag": 140,
                "url": "https://rr1.example.com/audio_140.m4a",
                "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                "averageBitrate": 128000
              }
            ]
          }
        }
    """.trimIndent()

    private fun hlsPlayerJson(videoId: String = "UprcpdwuwCg"): String = """
        {
          "playabilityStatus": {"status": "OK"},
          "videoDetails": {
            "videoId": "$videoId",
            "title": "Heathens",
            "author": "twenty one pilots",
            "lengthSeconds": "217"
          },
          "streamingData": {
            "hlsManifestUrl": "https://manifest.example.com/$videoId/index.m3u8"
          }
        }
    """.trimIndent()

    private fun loginRequiredJson(): String = """
        {
          "playabilityStatus": {
            "status": "LOGIN_REQUIRED",
            "reason": "Connectez-vous pour confirmer que vous n'êtes pas un robot"
          }
        }
    """.trimIndent()

    @Test
    fun parseFastPlayerResponse_acceptsAdaptivePairWithoutHls() {
        val client = InnertubeClient(OkHttpClient(), testLogger())
        val root = json.parseToJsonElement(adaptivePlayerJson("UprcpdwuwCg")).jsonObject

        val parsed = client.parseFastPlayerResponse(
            root = root,
            requestedId = "UprcpdwuwCg",
            contentMode = ContentMode.YOUTUBE,
            preferredLang = "fr",
            streamUserAgent = "TestUA"
        )

        assertNotNull(parsed)
        assertNull(parsed!!.hlsManifestUrl)
        assertEquals("UprcpdwuwCg", parsed.id)
        assertEquals(3, parsed.videoOptions.size)
        assertEquals(1, parsed.audioOptions.size)
        // avc1 ranks first above vp09 and av01 when height & fps are tied
        assertEquals("137", parsed.videoOptions.first().id)
        assertEquals("140", parsed.audioOptions.first().id)
    }

    @Test
    fun parseFastPlayerResponse_rejectsNonOkStatus() {
        val client = InnertubeClient(OkHttpClient(), testLogger())
        val root = json.parseToJsonElement(loginRequiredJson()).jsonObject

        val parsed = client.parseFastPlayerResponse(
            root = root,
            requestedId = "UprcpdwuwCg",
            contentMode = ContentMode.YOUTUBE,
            preferredLang = "fr",
            streamUserAgent = "TestUA"
        )

        assertNull(parsed)
    }

    @Test
    fun fetchPlayerStreamsFast_refreshesVisitorDataAndRetriesVisionOsOnLoginRequired() = runBlocking {
        val visitorCalls = AtomicInteger(0)
        val playerCalls = AtomicInteger(0)
        val seenVisitorData = mutableListOf<String>()

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body?.writeTo(buf)
            val bodyObj = json.parseToJsonElement(buf.readUtf8()).jsonObject
            val clientObj = bodyObj["context"]!!.jsonObject["client"]!!.jsonObject
            val clientName = clientObj["clientName"]?.toString()?.trim('"').orEmpty()

            if (req.url.encodedPath.endsWith("/visitor_id")) {
                val n = visitorCalls.incrementAndGet()
                val vd = if (n == 1) "VD_OLD" else "VD_FRESH"
                jsonResponse(req, """{"responseContext":{"visitorData":"$vd"}}""")
            } else {
                playerCalls.incrementAndGet()
                val vd = clientObj["visitorData"]?.toString()?.trim('"').orEmpty()
                seenVisitorData.add("$clientName:$vd")
                if (clientName == "VISIONOS" && vd == "VD_OLD") {
                    jsonResponse(req, loginRequiredJson())
                } else {
                    jsonResponse(req, hlsPlayerJson("UprcpdwuwCg"))
                }
            }
        }

        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val client = InnertubeClient(http, testLogger())

        val first = client.fetchPlayerStreamsFast("UprcpdwuwCg", "fr", ContentMode.YOUTUBE)
        assertNotNull(first)
        assertEquals("https://manifest.example.com/UprcpdwuwCg/index.m3u8", first!!.hlsManifestUrl)
        assertEquals(2, visitorCalls.get())
        assertEquals(listOf("VISIONOS:VD_OLD", "VISIONOS:VD_FRESH"), seenVisitorData)

        // Subsequent call hits fastPlayerCache without network traffic
        val second = client.fetchPlayerStreamsFast("UprcpdwuwCg", "fr", ContentMode.YOUTUBE)
        assertNotNull(second)
        assertEquals(2, playerCalls.get())
    }

    @Test
    fun fetchPlayerStreamsFast_fallsBackToIosWhenVisionOsFails() = runBlocking {
        val seenClients = mutableListOf<String>()

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body?.writeTo(buf)
            val bodyObj = json.parseToJsonElement(buf.readUtf8()).jsonObject
            val clientName = bodyObj["context"]!!.jsonObject["client"]!!.jsonObject["clientName"]
                ?.toString()?.trim('"').orEmpty()

            if (req.url.encodedPath.endsWith("/visitor_id")) {
                jsonResponse(req, """{"responseContext":{"visitorData":"VD_$clientName"}}""")
            } else {
                seenClients.add(clientName)
                if (clientName == "VISIONOS") {
                    jsonResponse(req, loginRequiredJson())
                } else {
                    jsonResponse(req, adaptivePlayerJson("pXRviuL6vMY"))
                }
            }
        }

        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val client = InnertubeClient(http, testLogger())

        val info = client.fetchPlayerStreamsFast("pXRviuL6vMY", "fr", ContentMode.YOUTUBE)
        assertNotNull(info)
        assertEquals("137", info!!.videoOptions.first().id)
        assertEquals("140", info.audioOptions.first().id)
        assertEquals(listOf("VISIONOS", "VISIONOS", "IOS"), seenClients)
    }

    @Test
    fun fetchPlayerStreamsFast_fallsBackToAndroidVrWhenVisionOsAndIosFail() = runBlocking {
        val seenClients = mutableListOf<String>()

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body?.writeTo(buf)
            val bodyObj = json.parseToJsonElement(buf.readUtf8()).jsonObject
            val clientName = bodyObj["context"]!!.jsonObject["client"]!!.jsonObject["clientName"]
                ?.toString()?.trim('"').orEmpty()

            if (req.url.encodedPath.endsWith("/visitor_id")) {
                jsonResponse(req, """{"responseContext":{"visitorData":"VD_$clientName"}}""")
            } else {
                seenClients.add(clientName)
                when (clientName) {
                    "VISIONOS" -> jsonResponse(req, loginRequiredJson())
                    "IOS" -> jsonResponse(req, """{"playabilityStatus":{"status":"UNPLAYABLE"}}""")
                    else -> jsonResponse(req, adaptivePlayerJson("2MYF2sOcVkE"))
                }
            }
        }

        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val client = InnertubeClient(http, testLogger())

        val info = client.fetchPlayerStreamsFast("2MYF2sOcVkE", "fr", ContentMode.YOUTUBE_MUSIC)
        assertNotNull(info)
        assertEquals("2MYF2sOcVkE", info!!.id)
        assertEquals(listOf("VISIONOS", "VISIONOS", "IOS", "ANDROID_VR"), seenClients)
    }

    @Test
    fun singleFlight_cancelledPreloadHandedOffToPlayItemWithoutDuplicateWork() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val resolver = SingleFlightResolver<String>(scope, orphanGraceMs = 300L)
            val executions = AtomicInteger(0)
            val orphanCancels = AtomicInteger(0)

            val preloadJob = launch {
                try {
                    resolver.execute(
                        key = "track1",
                        onOrphanCancel = { orphanCancels.incrementAndGet() }
                    ) {
                        executions.incrementAndGet()
                        delay(180L)
                        "resolved-track1"
                    }
                } catch (_: CancellationException) {
                }
            }

            delay(40L)
            preloadJob.cancel()

            // PlayItem picks up same key within grace window before orphan cancel fires
            delay(40L)
            val result = resolver.execute(
                key = "track1",
                onOrphanCancel = { orphanCancels.incrementAndGet() }
            ) {
                executions.incrementAndGet()
                delay(180L)
                "duplicate-should-not-run"
            }

            assertEquals("resolved-track1", result)
            assertEquals(1, executions.get())
            assertEquals(0, orphanCancels.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun singleFlight_orphanCancelsProcessAfterGracePeriod() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val resolver = SingleFlightResolver<String>(scope, orphanGraceMs = 120L)
            val orphanCancels = AtomicInteger(0)
            val innerCancelled = AtomicInteger(0)

            val caller = launch {
                resolver.execute(
                    key = "track2",
                    onOrphanCancel = { orphanCancels.incrementAndGet() }
                ) {
                    try {
                        delay(2_000L)
                        "never"
                    } catch (c: CancellationException) {
                        innerCancelled.incrementAndGet()
                        throw c
                    }
                }
            }

            delay(30L)
            caller.cancelAndJoin()
            assertEquals(0, orphanCancels.get())

            delay(250L)
            assertEquals(1, orphanCancels.get())
            assertEquals(1, innerCancelled.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun singleFlight_concurrentCallersShareSingleExecution() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val resolver = SingleFlightResolver<String>(scope, orphanGraceMs = 200L)
            val executions = AtomicInteger(0)

            val a = async {
                resolver.execute(key = "shared") {
                    executions.incrementAndGet()
                    delay(120L)
                    "shared-result"
                }
            }
            val b = async {
                resolver.execute(key = "shared") {
                    executions.incrementAndGet()
                    delay(120L)
                    "should-not-run"
                }
            }

            assertEquals("shared-result", a.await())
            assertEquals("shared-result", b.await())
            assertEquals(1, executions.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun singleFlight_forceFreshBypassesExistingInFlight() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val resolver = SingleFlightResolver<String>(scope, orphanGraceMs = 200L)
            val executions = AtomicInteger(0)

            val first = async {
                resolver.execute(key = "same") {
                    val n = executions.incrementAndGet()
                    delay(120L)
                    "first-$n"
                }
            }
            delay(20L)
            val forced = resolver.execute(key = "same", forceFresh = true) {
                val n = executions.incrementAndGet()
                "forced-$n"
            }

            assertFalse(first.isCompleted)
            assertEquals("forced-2", forced)
            assertEquals("first-1", first.await())
            assertEquals(2, executions.get())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun fetchPlayerStreamsFast_usesAuthenticatedVisionOsOnBotGateAndCachesAuthPreference() = runBlocking {
        val playerRequests = mutableListOf<Triple<String, Boolean, Boolean>>()
        val probedUrls = mutableListOf<String>()
        val sampleCookie = "SAPISID=test_sapisid; SID=test_sid; __Secure-3PAPISID=test_3p"

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            if (req.method == "GET") {
                probedUrls.add(req.url.toString())
                jsonResponse(req, "", code = 200)
            } else if (req.url.encodedPath.endsWith("/visitor_id")) {
                jsonResponse(req, """{"responseContext":{"visitorData":"VD_BOT"}}""")
            } else {
                val buf = Buffer()
                req.body?.writeTo(buf)
                val bodyObj = json.parseToJsonElement(buf.readUtf8()).jsonObject
                val clientObj = bodyObj["context"]!!.jsonObject["client"]!!.jsonObject
                val clientName = clientObj["clientName"]?.toString()?.trim('"').orEmpty()
                val videoId = bodyObj["videoId"]?.toString()?.trim('"').orEmpty()
                val authHdr = req.header("Authorization").orEmpty()
                val hasAuth = authHdr.startsWith("SAPISIDHASH ") && !req.header("Cookie").isNullOrBlank()
                val sentGuestVd = clientObj.containsKey("visitorData") || !req.header("X-Goog-Visitor-Id").isNullOrBlank()
                playerRequests.add(Triple(clientName, hasAuth, sentGuestVd))

                if (hasAuth && clientName == "VISIONOS") {
                    assertFalse("Authenticated request must omit guest visitorData", sentGuestVd)
                    jsonResponse(req, hlsPlayerJson(videoId))
                } else {
                    jsonResponse(req, loginRequiredJson())
                }
            }
        }

        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val client = InnertubeClient(http, testLogger())

        // Track 1: guest VISIONOS hits LOGIN_REQUIRED ("robot"), recovers via auth VISIONOS
        val first = client.fetchPlayerStreamsFast(
            videoId = "track_bot_1",
            language = "fr",
            contentMode = ContentMode.YOUTUBE,
            cookieHeader = sampleCookie
        )
        assertNotNull(first)
        assertEquals(2, playerRequests.size)
        assertEquals(Triple("VISIONOS", false, true), playerRequests[0])
        assertEquals(Triple("VISIONOS", true, false), playerRequests[1])
        assertEquals(listOf("https://manifest.example.com/track_bot_1/index.m3u8"), probedUrls)

        // Track 2: goes straight to auth VISIONOS without wasting guest attempts during cooldown
        playerRequests.clear()
        val second = client.fetchPlayerStreamsFast(
            videoId = "track_bot_2",
            language = "fr",
            contentMode = ContentMode.YOUTUBE,
            cookieHeader = sampleCookie
        )
        assertNotNull(second)
        assertEquals(listOf(Triple("VISIONOS", true, false)), playerRequests)
    }

    @Test
    fun parseFastPlayerResponse_rejectsProgressiveOnlyItag18WithoutAdaptiveOrHls() {
        val client = InnertubeClient(OkHttpClient(), testLogger())
        val progressiveOnlyJson = """
            {
              "playabilityStatus": {"status": "OK"},
              "videoDetails": {
                "videoId": "XpQIpvcU6UA",
                "title": "Test Video",
                "author": "Test Author",
                "lengthSeconds": "200"
              },
              "streamingData": {
                "formats": [
                  {
                    "itag": 18,
                    "url": "https://rr1.example.com/itag18.mp4",
                    "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"",
                    "height": 360,
                    "fps": 30
                  }
                ],
                "adaptiveFormats": []
              }
            }
        """.trimIndent()

        val root = json.parseToJsonElement(progressiveOnlyJson).jsonObject
        val parsed = client.parseFastPlayerResponse(
            root = root,
            requestedId = "XpQIpvcU6UA",
            contentMode = ContentMode.YOUTUBE,
            preferredLang = "fr",
            streamUserAgent = "TestUA"
        )

        assertNull(parsed)
    }

    @Test
    fun fetchPlayerStreamsFast_rejectsAuthenticatedClientWhenStreamProbeReturns403() = runBlocking {
        var allowCleanGuest = false
        val playerCalls = mutableListOf<Pair<String, Boolean>>()
        val probedRanges = mutableListOf<String?>()
        val sampleCookie = "SAPISID=test_sapisid; SID=test_sid; __Secure-3PAPISID=test_3p"

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            if (req.method == "GET") {
                probedRanges.add(req.header("Range"))
                jsonResponse(req, "", code = 403)
            } else if (req.url.encodedPath.endsWith("/visitor_id")) {
                jsonResponse(req, """{"responseContext":{"visitorData":"VD_GUEST"}}""")
            } else {
                val buf = Buffer()
                req.body?.writeTo(buf)
                val bodyObj = json.parseToJsonElement(buf.readUtf8()).jsonObject
                val clientName = bodyObj["context"]!!.jsonObject["client"]!!.jsonObject["clientName"]
                    ?.toString()?.trim('"').orEmpty()
                val videoId = bodyObj["videoId"]?.toString()?.trim('"').orEmpty()
                val hasAuth = req.header("Authorization").orEmpty().startsWith("SAPISIDHASH ")
                playerCalls.add(clientName to hasAuth)

                when {
                    allowCleanGuest && !hasAuth && clientName == "VISIONOS" -> jsonResponse(req, hlsPlayerJson(videoId))
                    hasAuth && clientName == "VISIONOS" -> jsonResponse(req, hlsPlayerJson(videoId))
                    hasAuth && clientName == "IOS" -> jsonResponse(req, adaptivePlayerJson(videoId))
                    else -> jsonResponse(req, loginRequiredJson())
                }
            }
        }

        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val client = InnertubeClient(http, testLogger())

        val failed = client.fetchPlayerStreamsFast(
            videoId = "probe_403_1",
            language = "fr",
            contentMode = ContentMode.YOUTUBE,
            cookieHeader = sampleCookie
        )
        assertNull(failed)
        // Probed HLS manifest (null Range) on VISIONOS and audio byte range (bytes=0-0) on IOS
        assertTrue(probedRanges.contains(null))
        assertTrue(probedRanges.contains("bytes=0-0"))

        // Auth cooldown must NOT have been set; subsequent call starts on guest VISIONOS
        allowCleanGuest = true
        playerCalls.clear()
        val clean = client.fetchPlayerStreamsFast(
            videoId = "probe_403_2",
            language = "fr",
            contentMode = ContentMode.YOUTUBE,
            cookieHeader = sampleCookie
        )
        assertNotNull(clean)
        assertEquals(listOf("VISIONOS" to false), playerCalls)
    }

    @Test
    fun evictFastPlayerCache_forcesFreshNetworkFetch() = runBlocking {
        val playerCalls = AtomicInteger(0)

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            if (req.url.encodedPath.endsWith("/visitor_id")) {
                jsonResponse(req, """{"responseContext":{"visitorData":"VD_EVICT"}}""")
            } else {
                playerCalls.incrementAndGet()
                jsonResponse(req, hlsPlayerJson("evict_id"))
            }
        }

        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val client = InnertubeClient(http, testLogger())

        assertNotNull(client.fetchPlayerStreamsFast("evict_id", "fr", ContentMode.YOUTUBE))
        assertEquals(1, playerCalls.get())

        // Cached hit
        assertNotNull(client.fetchPlayerStreamsFast("evict_id", "fr", ContentMode.YOUTUBE))
        assertEquals(1, playerCalls.get())

        // Evict forces fresh network resolution
        client.evictFastPlayerCache("evict_id")
        assertNotNull(client.fetchPlayerStreamsFast("evict_id", "fr", ContentMode.YOUTUBE))
        assertEquals(2, playerCalls.get())
    }

    @Test
    fun fetchPlayerStreamsFast_recoversToGuestWhenAuthFailsDuringCooldown() = runBlocking {
        var rejectAuth = false
        val calls = mutableListOf<Pair<String, Boolean>>()
        val sampleCookie = "SAPISID=test_sapisid; SID=test_sid; __Secure-3PAPISID=test_3p"

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            if (req.method == "GET") {
                jsonResponse(req, "", code = 200)
            } else if (req.url.encodedPath.endsWith("/visitor_id")) {
                jsonResponse(req, """{"responseContext":{"visitorData":"VD_OK"}}""")
            } else {
                val buf = Buffer()
                req.body?.writeTo(buf)
                val bodyObj = json.parseToJsonElement(buf.readUtf8()).jsonObject
                val clientName = bodyObj["context"]!!.jsonObject["client"]!!.jsonObject["clientName"]
                    ?.toString()?.trim('"').orEmpty()
                val videoId = bodyObj["videoId"]?.toString()?.trim('"').orEmpty()
                val hasAuth = req.header("Authorization").orEmpty().startsWith("SAPISIDHASH ")
                calls.add(clientName to hasAuth)

                if (rejectAuth) {
                    if (hasAuth) {
                        jsonResponse(req, """{"error":{"code":401}}""", code = 401)
                    } else {
                        jsonResponse(req, hlsPlayerJson(videoId))
                    }
                } else {
                    if (hasAuth && clientName == "VISIONOS") {
                        jsonResponse(req, hlsPlayerJson(videoId))
                    } else {
                        jsonResponse(req, loginRequiredJson())
                    }
                }
            }
        }

        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val client = InnertubeClient(http, testLogger())

        // Trigger auth cooldown via bot gate on track 1
        assertNotNull(
            client.fetchPlayerStreamsFast("cool_1", "fr", ContentMode.YOUTUBE, cookieHeader = sampleCookie)
        )

        // Expire/revoke cookies: auth clients return 401 -> clears cooldown -> recovers on guest VISIONOS
        rejectAuth = true
        calls.clear()
        val recovered = client.fetchPlayerStreamsFast(
            videoId = "cool_2",
            language = "fr",
            contentMode = ContentMode.YOUTUBE,
            cookieHeader = sampleCookie
        )
        assertNotNull(recovered)
        assertEquals(
            listOf(
                "VISIONOS" to true,
                "IOS" to true,
                "VISIONOS" to false
            ),
            calls
        )
    }
}
