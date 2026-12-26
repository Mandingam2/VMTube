package com.vmtube.app.tv

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

enum class TvPairScope(val wire: String) {
    GOOGLE("google"),
    DISCORD("discord"),
    ALL("all");

    companion object {
        fun fromWire(raw: String?): TvPairScope =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: ALL
    }
}

data class TvPairDeepLink(
    val host: String,
    val port: Int,
    val token: String,
    val scope: TvPairScope
) {
    companion object {
        fun parseUrl(raw: String?): TvPairDeepLink? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            if (!"vmtube".equals(uri.scheme, ignoreCase = true)) return null
            if (!"tv-pair".equals(uri.host, ignoreCase = true)) return null

            val params = parseQueryParams(uri.rawQuery)
            val host = params["host"]?.trim().orEmpty()
            val port = params["port"]?.trim()?.toIntOrNull() ?: return null
            val token = params["token"]?.trim().orEmpty()
            if (host.isBlank() || port !in 1..65535 || token.isBlank()) return null
            val scope = TvPairScope.fromWire(params["scope"])
            return TvPairDeepLink(
                host = host,
                port = port,
                token = token,
                scope = scope
            )
        }
    }
}

@Serializable
data class TvGoogleSessionPayload(
    val cookieHeader: String,
    val accountName: String,
    val accountEmail: String,
    val avatarUrl: String
)

@Serializable
data class TvDiscordSessionPayload(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtMs: Long,
    val username: String,
    val displayName: String,
    val avatarUrl: String?
)

@Serializable
data class TvAccountPairRequest(
    val token: String,
    val google: TvGoogleSessionPayload? = null,
    val discord: TvDiscordSessionPayload? = null
)

data class TvAccountPairingSession(
    val host: String,
    val port: Int,
    val token: String,
    val pin: String,
    val scope: TvPairScope,
    val qrUrl: String,
    val deepLinkUrl: String,
    val expiresAtMs: Long
)

/**
 * Ephemeral single-use HTTP server on the TV LAN interface so VMTube Mobile can hand off
 * Google cookies and/or Discord OAuth tokens directly over local Wi-Fi without cloud storage.
 */
class TvAccountPairingServer(
    private val callbackDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val onCredentialsReceived: (TvGoogleSessionPayload?, TvDiscordSessionPayload?) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val random = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var acceptLoopJob: Job? = null

    @Volatile
    private var activeToken: String = ""
    @Volatile
    private var activePin: String = ""
    @Volatile
    private var activeDeepLinkUrl: String = ""
    @Volatile
    private var activeHost: String = ""
    @Volatile
    private var activePort: Int = 0
    @Volatile
    private var expiresAtMs: Long = 0L
    private val consumed = AtomicBoolean(false)

    fun start(
        pairScope: TvPairScope,
        preferredPort: Int = TV_ACCOUNT_PAIRING_PORT,
        hostOverride: String? = null,
        ttlMs: Long = DEFAULT_TTL_MS
    ): Result<TvAccountPairingSession> {
        stop()
        val host = hostOverride?.trim()?.takeIf { it.isNotEmpty() } ?: resolveLanIpv4Address()
        if (host.isBlank()) {
            return Result.failure(IllegalStateException("No local LAN IPv4 address"))
        }

        val tokenBytes = ByteArray(16).also { random.nextBytes(it) }
        val token = tokenBytes.joinToString("") { "%02x".format(it) }
        val pin = "%06d".format(random.nextInt(1_000_000))

        val srv = runCatching {
            runCatching {
                ServerSocket(preferredPort).apply { reuseAddress = true }
            }.getOrElse {
                if (preferredPort != 0) ServerSocket(0).apply { reuseAddress = true } else throw it
            }
        }.getOrElse { err ->
            return Result.failure(err)
        }

        val boundPort = srv.localPort
        val deepLinkUrl = buildString {
            append("vmtube://tv-pair?host=")
            append(urlEncode(host))
            append("&port=").append(boundPort)
            append("&token=").append(urlEncode(token))
            append("&scope=").append(urlEncode(pairScope.wire))
        }
        val qrUrl = "http://$host:$boundPort/pair?t=${urlEncode(token)}&scope=${urlEncode(pairScope.wire)}"
        val expiry = System.currentTimeMillis() + ttlMs.coerceAtLeast(1_000L)

        activeHost = host
        activePort = boundPort
        activeToken = token
        activePin = pin
        activeDeepLinkUrl = deepLinkUrl
        expiresAtMs = expiry
        consumed.set(false)
        serverSocket = srv

        acceptLoopJob = scope.launch {
            while (isActive && !srv.isClosed) {
                val client = runCatching { srv.accept() }.getOrNull() ?: break
                launch {
                    handleClient(client)
                }
            }
        }

        return Result.success(
            TvAccountPairingSession(
                host = host,
                port = boundPort,
                token = token,
                pin = pin,
                scope = pairScope,
                qrUrl = qrUrl,
                deepLinkUrl = deepLinkUrl,
                expiresAtMs = expiry
            )
        )
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = SOCKET_TIMEOUT_MS
            val input = BufferedInputStream(socket.getInputStream())
            val out = socket.getOutputStream()

            val headerBytes = readUntilHeaderEnd(input) ?: run {
                writeHttpResponse(out, 400, "Bad Request", "text/plain; charset=utf-8", "Bad request")
                return
            }
            val headerText = headerBytes.toString(Charsets.ISO_8859_1)
            val headerLines = headerText.split("\r\n")
            val requestLine = headerLines.firstOrNull().orEmpty()
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                writeHttpResponse(out, 400, "Bad Request", "text/plain; charset=utf-8", "Invalid request line")
                return
            }

            val method = parts[0].uppercase()
            val rawTarget = parts[1]
            val qIdx = rawTarget.indexOf('?')
            val path = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
            val query = if (qIdx >= 0) parseQueryParams(rawTarget.substring(qIdx + 1)) else emptyMap()

            val headers = mutableMapOf<String, String>()
            for (i in 1 until headerLines.size) {
                val line = headerLines[i]
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim().lowercase()
                    val value = line.substring(colon + 1).trim()
                    headers[key] = value
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            if (contentLength < 0 || contentLength > MAX_BODY_BYTES) {
                writeHttpResponse(out, 413, "Payload Too Large", "text/plain; charset=utf-8", "Payload too large")
                return
            }

            when {
                method == "GET" && path == "/pair" -> {
                    val queryToken = query["t"].orEmpty()
                    if (!isSessionActive() || !constantTimeEquals(queryToken, activeToken)) {
                        writeHttpResponse(out, 403, "Forbidden", "text/plain; charset=utf-8", "Pairing code invalid or expired")
                        return
                    }
                    writeHttpResponse(
                        out = out,
                        statusCode = 200,
                        reason = "OK",
                        contentType = "text/html; charset=utf-8",
                        body = buildLandingHtml(activeDeepLinkUrl, activePin, activeHost)
                    )
                }

                method == "POST" && path == "/api/pair" -> {
                    val bodyBytes = readExactBytes(input, contentLength) ?: run {
                        writeHttpResponse(out, 400, "Bad Request", "text/plain; charset=utf-8", "Incomplete body")
                        return
                    }
                    val req = runCatching {
                        json.decodeFromString<TvAccountPairRequest>(bodyBytes.toString(Charsets.UTF_8))
                    }.getOrNull() ?: run {
                        writeHttpResponse(out, 400, "Bad Request", "text/plain; charset=utf-8", "Malformed JSON")
                        return
                    }

                    val candidate = req.token.trim()
                    val tokenOk = constantTimeEquals(candidate, activeToken) || constantTimeEquals(candidate, activePin)
                    if (!isSessionActive() || !tokenOk) {
                        writeHttpResponse(out, 403, "Forbidden", "text/plain; charset=utf-8", "Invalid or expired pairing code")
                        return
                    }

                    val validGoogle = req.google?.takeIf { it.cookieHeader.isNotBlank() }
                    val validDiscord = req.discord?.takeIf { it.accessToken.isNotBlank() }
                    if (validGoogle == null && validDiscord == null) {
                        writeHttpResponse(out, 400, "Bad Request", "text/plain; charset=utf-8", "No credentials provided")
                        return
                    }

                    if (!consumed.compareAndSet(false, true)) {
                        writeHttpResponse(out, 403, "Forbidden", "text/plain; charset=utf-8", "Session already used")
                        return
                    }

                    writeHttpResponse(out, 200, "OK", "application/json; charset=utf-8", """{"ok":true}""")
                    runCatching { out.flush() }
                    runCatching { socket.close() }

                    CoroutineScope(SupervisorJob() + callbackDispatcher).launch {
                        onCredentialsReceived(validGoogle, validDiscord)
                    }
                    stop()
                }

                else -> {
                    writeHttpResponse(out, 404, "Not Found", "text/plain; charset=utf-8", "Not found")
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun isSessionActive(): Boolean =
        !consumed.get() && System.currentTimeMillis() < expiresAtMs && activeToken.isNotEmpty()

    private fun readUntilHeaderEnd(input: BufferedInputStream): ByteArray? {
        val buf = ByteArrayOutputStream()
        var matched = 0
        while (buf.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) return null
            buf.write(b)
            matched = when {
                matched == 0 && b == '\r'.code -> 1
                matched == 1 && b == '\n'.code -> 2
                matched == 2 && b == '\r'.code -> 3
                matched == 3 && b == '\n'.code -> 4
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) {
                val all = buf.toByteArray()
                return all.copyOf(all.size - 4)
            }
        }
        return null
    }

    private fun readExactBytes(input: BufferedInputStream, length: Int): ByteArray? {
        if (length == 0) return ByteArray(0)
        val result = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(result, offset, length - offset)
            if (read < 0) return null
            offset += read
        }
        return result
    }

    private fun writeHttpResponse(
        out: java.io.OutputStream,
        statusCode: Int,
        reason: String,
        contentType: String,
        body: String
    ) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(statusCode).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.ISO_8859_1))
        out.write(bodyBytes)
        out.flush()
    }

    private fun buildLandingHtml(deepLinkUrl: String, pin: String, host: String): String {
        val escapedHref = deepLinkUrl
            .replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
        val jsEscaped = deepLinkUrl
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        return """
            <!doctype html>
            <html lang="fr">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>VMTube TV</title>
              <style>
                body{margin:0;padding:24px;background:#0e0e12;color:#f5f5f7;font-family:system-ui,-apple-system,sans-serif;display:flex;min-height:100vh;align-items:center;justify-content:center;box-sizing:border-box}
                .card{max-width:420px;width:100%;background:#18181f;border:1px solid #2b2b36;border-radius:18px;padding:24px;text-align:center}
                h1{margin:0 0 8px;font-size:22px}
                p{margin:8px 0;color:#b8b8c4;font-size:14px;line-height:1.45}
                .btn{display:inline-block;margin:18px 0 14px;padding:14px 22px;background:#ff2d55;color:#fff;text-decoration:none;font-weight:700;border-radius:12px;font-size:16px}
                .pin{margin-top:12px;padding:10px 14px;background:#101016;border-radius:10px;font-family:monospace;font-size:20px;letter-spacing:3px;color:#fff}
              </style>
            </head>
            <body>
              <div class="card">
                <h1>VMTube TV</h1>
                <p>Appuyez ci-dessous pour transférer vos comptes Google / Discord depuis VMTube Mobile.</p>
                <a class="btn" href="$escapedHref">Ouvrir dans VMTube Mobile</a>
                <p>Si l'app ne s'ouvre pas automatiquement : dans VMTube Mobile, allez dans Paramètres &gt; Comptes &gt; Envoyer vers une TV avec :</p>
                <div class="pin">$pin</div>
                <p>IP TV : $host</p>
              </div>
              <script>setTimeout(function(){ window.location.href = "$jsEscaped"; }, 120);</script>
            </body>
            </html>
        """.trimIndent()
    }

    fun stop() {
        acceptLoopJob?.cancel()
        acceptLoopJob = null
        val srv = serverSocket
        serverSocket = null
        if (srv != null) {
            runCatching { srv.close() }
        }
    }

    companion object {
        const val TV_ACCOUNT_PAIRING_PORT = 18767
        const val DEFAULT_TTL_MS = 5 * 60 * 1000L
        const val MAX_BODY_BYTES = 256 * 1024
        private const val MAX_HEADER_BYTES = 8 * 1024
        private const val SOCKET_TIMEOUT_MS = 8_000

        fun resolveLanIpv4Address(): String {
            val allInterfaces = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
            val fallback = mutableListOf<String>()
            for (iface in allInterfaces) {
                val isUp = runCatching { iface.isUp && !iface.isLoopback }.getOrDefault(false)
                if (!isUp) continue
                val name = iface.name.lowercase()
                for (addr in iface.inetAddresses.toList()) {
                    val ipv4 = addr as? Inet4Address ?: continue
                    if (ipv4.isLoopbackAddress) continue
                    val hostAddr = ipv4.hostAddress ?: continue
                    if (ipv4.isSiteLocalAddress) {
                        if (name.startsWith("eth") || name.startsWith("wlan")) {
                            return hostAddr
                        }
                        fallback.add(hostAddr)
                    }
                }
            }
            return fallback.firstOrNull() ?: ""
        }
    }
}

object TvAccountPairingClient {
    private val json = Json { ignoreUnknownKeys = true }

    fun isAllowedLocalHost(host: String): Boolean {
        val trimmed = host.trim()
        if (trimmed.isEmpty()) return false
        val addr = runCatching { InetAddress.getByName(trimmed) }.getOrNull() ?: return false
        return addr.isSiteLocalAddress || addr.isLoopbackAddress
    }

    suspend fun sendCredentials(
        host: String,
        port: Int,
        tokenOrPin: String,
        google: TvGoogleSessionPayload?,
        discord: TvDiscordSessionPayload?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val trimmedHost = host.trim()
        val trimmedToken = tokenOrPin.trim()
        if (trimmedHost.isEmpty() || port !in 1..65535 || trimmedToken.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Adresse IP, port ou code invalide"))
        }
        if (google == null && discord == null) {
            return@withContext Result.failure(IllegalArgumentException("Aucun compte sélectionné"))
        }
        if (!isAllowedLocalHost(trimmedHost)) {
            return@withContext Result.failure(IllegalArgumentException("Seules les adresses réseau locales (Wi-Fi/LAN) sont autorisées"))
        }

        runCatching {
            val payload = TvAccountPairRequest(
                token = trimmedToken,
                google = google,
                discord = discord
            )
            val bodyBytes = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
            Socket().use { socket ->
                socket.connect(InetSocketAddress(trimmedHost, port), 5_000)
                socket.soTimeout = 8_000
                val out = socket.getOutputStream()
                val header = buildString {
                    append("POST /api/pair HTTP/1.1\r\n")
                    append("Host: ").append(trimmedHost).append(':').append(port).append("\r\n")
                    append("Content-Type: application/json; charset=utf-8\r\n")
                    append("Content-Length: ").append(bodyBytes.size).append("\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray(Charsets.ISO_8859_1))
                out.write(bodyBytes)
                out.flush()

                val statusLine = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1).readLine().orEmpty()
                val statusParts = statusLine.split(' ')
                val code = statusParts.getOrNull(1)?.toIntOrNull()
                    ?: throw IllegalStateException("Réponse TV invalide")
                when (code) {
                    in 200..299 -> Unit
                    403 -> throw IllegalStateException("Code ou PIN invalide / expiré (HTTP 403)")
                    else -> throw IllegalStateException("Échec du transfert (HTTP $code)")
                }
            }
        }
    }
}

private fun constantTimeEquals(a: String, b: String): Boolean {
    if (a.isEmpty() || b.isEmpty()) return false
    return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
}

private fun urlEncode(value: String): String =
    URLEncoder.encode(value, "UTF-8")

private fun parseQueryParams(rawQuery: String?): Map<String, String> {
    val q = rawQuery?.trim().orEmpty()
    if (q.isEmpty()) return emptyMap()
    val result = linkedMapOf<String, String>()
    for (pair in q.split('&')) {
        if (pair.isEmpty()) continue
        val eq = pair.indexOf('=')
        val rawKey = if (eq >= 0) pair.substring(0, eq) else pair
        val rawVal = if (eq >= 0) pair.substring(eq + 1) else ""
        val key = runCatching { URLDecoder.decode(rawKey, "UTF-8") }.getOrDefault(rawKey)
        val value = runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrDefault(rawVal)
        result[key] = value
    }
    return result
}
