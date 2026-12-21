package com.vmtube.app.cast

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.vmtube.app.core.log.AppLogger
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

class LocalCastMediaServer(
    private val context: Context?,
    private val logger: AppLogger? = null
) {
    private sealed interface SourceEntry {
        val mimeType: String
    }

    private data class UriSourceEntry(
        val uri: Uri,
        override val mimeType: String
    ) : SourceEntry

    private data class FileSourceEntry(
        val file: File,
        override val mimeType: String
    ) : SourceEntry

    private val entries = ConcurrentHashMap<String, SourceEntry>()
    private val lock = Any()
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var sessionToken: String = ""
    @Volatile
    private var running = false

    val listeningPort: Int
        get() = serverSocket?.localPort ?: 0

    fun startIfNeeded(): Int {
        synchronized(lock) {
            if (running && serverSocket?.isClosed == false) {
                return serverSocket!!.localPort
            }
            val srv = ServerSocket(0)
            sessionToken = UUID.randomUUID().toString().replace("-", "")
            serverSocket = srv
            running = true
            executor.execute { acceptLoop(srv) }
            logger?.info("LocalCastMediaServer", "Started HTTP media server on port ${srv.localPort}")
            return srv.localPort
        }
    }

    fun registerUri(mediaKey: String, uri: Uri, mimeType: String): String? {
        val port = startIfNeeded()
        val ip = resolveLanIpv4Address() ?: return null
        entries[mediaKey] = UriSourceEntry(uri, mimeType)
        val encoded = URLEncoder.encode(mediaKey, "UTF-8")
        return "http://$ip:$port/media/$sessionToken/$encoded"
    }

    internal fun registerFileForTest(mediaKey: String, file: File, mimeType: String): String {
        val port = startIfNeeded()
        entries[mediaKey] = FileSourceEntry(file, mimeType)
        val encoded = URLEncoder.encode(mediaKey, "UTF-8")
        return "http://127.0.0.1:$port/media/$sessionToken/$encoded"
    }

    fun stop() {
        synchronized(lock) {
            running = false
            entries.clear()
            runCatching { serverSocket?.close() }
            serverSocket = null
        }
    }

    private fun acceptLoop(srv: ServerSocket) {
        while (running && !srv.isClosed) {
            val socket = runCatching { srv.accept() }.getOrNull() ?: break
            executor.execute { handleClient(socket) }
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 15_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.US_ASCII))
            val out = socket.getOutputStream()

            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                writeStatusOnly(out, 400, "Bad Request")
                return
            }
            val method = parts[0].uppercase()
            val rawPath = parts[1].substringBefore("?")
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            if (method != "GET" && method != "HEAD") {
                writeStatusOnly(out, 405, "Method Not Allowed")
                return
            }

            val prefix = "/media/$sessionToken/"
            if (!rawPath.startsWith(prefix) || sessionToken.isBlank()) {
                writeStatusOnly(out, 404, "Not Found")
                return
            }
            val key = URLDecoder.decode(rawPath.removePrefix(prefix), "UTF-8")
            val entry = entries[key]
            if (entry == null) {
                writeStatusOnly(out, 404, "Not Found")
                return
            }

            when (entry) {
                is FileSourceEntry -> serveFile(entry, method, headers["range"], out)
                is UriSourceEntry -> serveUri(entry, method, headers["range"], out)
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun serveFile(
        entry: FileSourceEntry,
        method: String,
        rangeHeader: String?,
        out: OutputStream
    ) {
        val file = entry.file
        if (!file.exists() || !file.isFile) {
            writeStatusOnly(out, 404, "Not Found")
            return
        }
        val totalLen = file.length()
        val range = if (!rangeHeader.isNullOrBlank()) {
            val parsed = parseByteRangeHeader(rangeHeader, totalLen)
            if (parsed == null) {
                out.write(
                    (
                        "HTTP/1.1 416 Range Not Satisfiable\r\n" +
                            "Content-Range: bytes */$totalLen\r\n" +
                            "Connection: close\r\n\r\n"
                        ).toByteArray(Charsets.US_ASCII)
                )
                out.flush()
                return
            }
            parsed
        } else {
            null
        }

        val start = range?.first ?: 0L
        val end = range?.last ?: (totalLen - 1L).coerceAtLeast(0L)
        val contentLen = if (totalLen == 0L) 0L else (end - start + 1L)

        val headerStr = buildString {
            if (range != null) {
                append("HTTP/1.1 206 Partial Content\r\n")
                append("Content-Range: bytes $start-$end/$totalLen\r\n")
            } else {
                append("HTTP/1.1 200 OK\r\n")
            }
            append("Content-Type: ${entry.mimeType}\r\n")
            append("Content-Length: $contentLen\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headerStr.toByteArray(Charsets.US_ASCII))
        if (method == "HEAD" || contentLen <= 0L) {
            out.flush()
            return
        }

        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            val buf = ByteArray(64 * 1024)
            var remaining = contentLen
            while (remaining > 0L) {
                val read = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (read <= 0) break
                out.write(buf, 0, read)
                remaining -= read
            }
        }
        out.flush()
    }

    private fun serveUri(
        entry: UriSourceEntry,
        method: String,
        rangeHeader: String?,
        out: OutputStream
    ) {
        val ctx = context ?: run {
            writeStatusOnly(out, 500, "No Context")
            return
        }
        val resolver = ctx.contentResolver
        val afd = runCatching { resolver.openAssetFileDescriptor(entry.uri, "r") }.getOrNull()
        val totalLen = afd?.length?.takeIf { it > 0L } ?: queryContentSize(ctx, entry.uri)
        if (afd == null) {
            if (entry.uri.scheme.equals("file", ignoreCase = true) && !entry.uri.path.isNullOrBlank()) {
                serveFile(FileSourceEntry(File(entry.uri.path!!), entry.mimeType), method, rangeHeader, out)
                return
            }
            writeStatusOnly(out, 404, "Not Found")
            return
        }

        afd.use { descriptor ->
            val range = if (!rangeHeader.isNullOrBlank() && totalLen != null && totalLen > 0L) {
                val parsed = parseByteRangeHeader(rangeHeader, totalLen)
                if (parsed == null) {
                    out.write(
                        (
                            "HTTP/1.1 416 Range Not Satisfiable\r\n" +
                                "Content-Range: bytes */$totalLen\r\n" +
                                "Connection: close\r\n\r\n"
                            ).toByteArray(Charsets.US_ASCII)
                    )
                    out.flush()
                    return
                }
                parsed
            } else {
                null
            }

            val start = range?.first ?: 0L
            val knownTotal = totalLen ?: -1L
            val end = if (range != null) range.last else if (knownTotal > 0L) knownTotal - 1L else -1L
            val contentLen = when {
                range != null -> (range.last - range.first + 1L)
                knownTotal >= 0L -> knownTotal
                else -> -1L
            }

            val headerStr = buildString {
                if (range != null && knownTotal > 0L) {
                    append("HTTP/1.1 206 Partial Content\r\n")
                    append("Content-Range: bytes $start-$end/$knownTotal\r\n")
                } else {
                    append("HTTP/1.1 200 OK\r\n")
                }
                append("Content-Type: ${entry.mimeType}\r\n")
                if (contentLen >= 0L) {
                    append("Content-Length: $contentLen\r\n")
                }
                append("Accept-Ranges: bytes\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(headerStr.toByteArray(Charsets.US_ASCII))
            if (method == "HEAD") {
                out.flush()
                return
            }

            descriptor.createInputStream().use { rawStream ->
                val bis = BufferedInputStream(rawStream, 64 * 1024)
                var toSkip = start
                while (toSkip > 0L) {
                    val skipped = bis.skip(toSkip)
                    if (skipped > 0L) {
                        toSkip -= skipped
                    } else {
                        if (bis.read() == -1) break
                        toSkip -= 1L
                    }
                }
                val buf = ByteArray(64 * 1024)
                var remaining = contentLen
                while (true) {
                    val toRead = if (remaining >= 0L) {
                        if (remaining == 0L) break
                        minOf(buf.size.toLong(), remaining).toInt()
                    } else {
                        buf.size
                    }
                    val read = bis.read(buf, 0, toRead)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    if (remaining > 0L) remaining -= read
                }
            }
            out.flush()
        }
    }

    private fun queryContentSize(ctx: Context, uri: Uri): Long? {
        return runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && c.moveToFirst()) c.getLong(idx).takeIf { it > 0L } else null
            }
        }.getOrNull()
    }

    private fun writeStatusOnly(out: OutputStream, code: Int, reason: String) {
        val resp = "HTTP/1.1 $code $reason\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    fun resolveLanIpv4Address(): String? {
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
        val fallback = mutableListOf<String>()
        for (iface in interfaces) {
            val isUp = runCatching { iface.isUp && !iface.isLoopback }.getOrDefault(false)
            if (!isUp) continue
            val name = iface.name.lowercase()
            for (addr in iface.inetAddresses.toList()) {
                val ipv4 = addr as? Inet4Address ?: continue
                if (ipv4.isLoopbackAddress) continue
                val host = ipv4.hostAddress ?: continue
                if (ipv4.isSiteLocalAddress) {
                    if (name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("ap")) {
                        return host
                    }
                    fallback.add(host)
                }
            }
        }
        return fallback.firstOrNull()
    }

    companion object {
        fun parseByteRangeHeader(rangeHeader: String?, totalLength: Long): LongRange? {
            if (rangeHeader.isNullOrBlank() || totalLength <= 0L) return null
            val trimmed = rangeHeader.trim()
            if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
            val spec = trimmed.substring(6).substringBefore(',').trim()
            val dashIdx = spec.indexOf('-')
            if (dashIdx < 0) return null

            val startPart = spec.substring(0, dashIdx).trim()
            val endPart = spec.substring(dashIdx + 1).trim()
            return if (startPart.isEmpty()) {
                val suffixLen = endPart.toLongOrNull()?.takeIf { it > 0L } ?: return null
                val start = (totalLength - suffixLen).coerceAtLeast(0L)
                start..(totalLength - 1L)
            } else {
                val start = startPart.toLongOrNull()?.takeIf { it >= 0L } ?: return null
                if (start >= totalLength) return null
                val end = if (endPart.isEmpty()) {
                    totalLength - 1L
                } else {
                    val parsedEnd = endPart.toLongOrNull() ?: return null
                    if (parsedEnd < start) return null
                    minOf(parsedEnd, totalLength - 1L)
                }
                start..end
            }
        }
    }
}
