package com.vmtube.app

import com.vmtube.app.cast.LocalCastMediaServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class LocalCastMediaServerTest {

    @Test
    fun parseByteRangeHeaderHandlesStandardSuffixClampedAndInvalidRanges() {
        assertEquals(0L..9L, LocalCastMediaServer.parseByteRangeHeader("bytes=0-9", 20L))
        assertEquals(5L..19L, LocalCastMediaServer.parseByteRangeHeader("bytes=5-", 20L))
        assertEquals(16L..19L, LocalCastMediaServer.parseByteRangeHeader("bytes=-4", 20L))
        assertEquals(8L..19L, LocalCastMediaServer.parseByteRangeHeader("bytes=8-999", 20L))
        assertEquals(0L..9L, LocalCastMediaServer.parseByteRangeHeader("bytes=-50", 10L))

        assertNull(LocalCastMediaServer.parseByteRangeHeader("bytes=100-120", 20L))
        assertNull(LocalCastMediaServer.parseByteRangeHeader("bytes=10-5", 20L))
        assertNull(LocalCastMediaServer.parseByteRangeHeader(null, 20L))
        assertNull(LocalCastMediaServer.parseByteRangeHeader("", 20L))
        assertNull(LocalCastMediaServer.parseByteRangeHeader("items=0-5", 20L))
        assertNull(LocalCastMediaServer.parseByteRangeHeader("bytes=0-0", 0L))
    }

    @Test
    fun httpServerServesFullRangeHeadInvalidRangeAnd404Correctly() {
        val payload = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toByteArray(Charsets.UTF_8)
        val tmpFile = File.createTempFile("vmtube_cast_srv_", ".bin").apply {
            writeBytes(payload)
        }
        val server = LocalCastMediaServer(context = null)
        try {
            val mediaUrl = server.registerFileForTest("track key/1", tmpFile, "video/mp4")

            // 1. Full GET -> 200 OK
            val fullConn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            try {
                assertEquals(200, fullConn.responseCode)
                assertEquals("bytes", fullConn.getHeaderField("Accept-Ranges"))
                assertEquals("video/mp4", fullConn.getHeaderField("Content-Type"))
                val body = fullConn.inputStream.use { it.readBytes() }
                assertArrayEquals(payload, body)
            } finally {
                fullConn.disconnect()
            }

            // 2. Partial Range GET bytes=4-11 -> 206 Partial Content
            val rangeConn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Range", "bytes=4-11")
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            try {
                assertEquals(206, rangeConn.responseCode)
                assertEquals("bytes 4-11/${payload.size}", rangeConn.getHeaderField("Content-Range"))
                val slice = rangeConn.inputStream.use { it.readBytes() }
                assertArrayEquals(payload.copyOfRange(4, 12), slice)
            } finally {
                rangeConn.disconnect()
            }

            // 3. HEAD request -> 200 OK with Content-Length and empty body
            val headConn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            try {
                assertEquals(200, headConn.responseCode)
                assertEquals(payload.size.toString(), headConn.getHeaderField("Content-Length"))
                val headBody = headConn.inputStream.use { it.readBytes() }
                assertEquals(0, headBody.size)
            } finally {
                headConn.disconnect()
            }

            // 4. Out-of-bounds Range -> 416 Range Not Satisfiable
            val invalidRangeConn = (URL(mediaUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Range", "bytes=999-1000")
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            try {
                assertEquals(416, invalidRangeConn.responseCode)
            } finally {
                invalidRangeConn.disconnect()
            }

            // 5. Wrong session token -> 404 Not Found
            val wrongTokenUrl = mediaUrl.replaceFirst("/media/", "/media/bad_")
            val badTokenConn = (URL(wrongTokenUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            try {
                assertEquals(404, badTokenConn.responseCode)
            } finally {
                badTokenConn.disconnect()
            }

            // 6. Unknown media key -> 404 Not Found
            val unknownKeyUrl = mediaUrl.substringBeforeLast("/") + "/missing_key"
            val unknownKeyConn = (URL(unknownKeyUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            try {
                assertEquals(404, unknownKeyConn.responseCode)
            } finally {
                unknownKeyConn.disconnect()
            }
        } finally {
            server.stop()
            tmpFile.delete()
        }
    }
}
