package com.vmtube.app

import com.vmtube.app.tv.TvAccountPairingClient
import com.vmtube.app.tv.TvAccountPairingServer
import com.vmtube.app.tv.TvDiscordSessionPayload
import com.vmtube.app.tv.TvGoogleSessionPayload
import com.vmtube.app.tv.TvPairDeepLink
import com.vmtube.app.tv.TvPairScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class TvAccountPairingTest {

    @Test
    fun parseUrlHandlesValidAndMalformedDeepLinks() {
        val valid = TvPairDeepLink.parseUrl("vmtube://tv-pair?host=192.168.1.42&port=18767&token=deadbeef01&scope=google")
        assertNotNull(valid)
        assertEquals("192.168.1.42", valid!!.host)
        assertEquals(18767, valid.port)
        assertEquals("deadbeef01", valid.token)
        assertEquals(TvPairScope.GOOGLE, valid.scope)

        val unknownScope = TvPairDeepLink.parseUrl("vmtube://tv-pair?host=10.0.0.9&port=1234&token=t1&scope=weird")
        assertNotNull(unknownScope)
        assertEquals(TvPairScope.ALL, unknownScope!!.scope)

        assertNull(TvPairDeepLink.parseUrl(null))
        assertNull(TvPairDeepLink.parseUrl(""))
        assertNull(TvPairDeepLink.parseUrl("https://tv-pair?host=192.168.1.2&port=18767&token=abc"))
        assertNull(TvPairDeepLink.parseUrl("vmtube://other?host=192.168.1.2&port=18767&token=abc"))
        assertNull(TvPairDeepLink.parseUrl("vmtube://tv-pair?host=&port=18767&token=abc"))
        assertNull(TvPairDeepLink.parseUrl("vmtube://tv-pair?host=192.168.1.2&port=99999&token=abc"))
        assertNull(TvPairDeepLink.parseUrl("vmtube://tv-pair?host=192.168.1.2&port=18767&token="))
    }

    @Test
    fun clientAllowsPrivateLanAndRejectsPublicIps() {
        assertTrue(TvAccountPairingClient.isAllowedLocalHost("127.0.0.1"))
        assertTrue(TvAccountPairingClient.isAllowedLocalHost("192.168.1.10"))
        assertTrue(TvAccountPairingClient.isAllowedLocalHost("10.0.0.5"))
        assertFalse(TvAccountPairingClient.isAllowedLocalHost("8.8.8.8"))

        val publicAttempt = runBlocking {
            TvAccountPairingClient.sendCredentials(
                host = "8.8.8.8",
                port = 18767,
                tokenOrPin = "123456",
                google = TvGoogleSessionPayload("SID=1", "User", "u@example.com", ""),
                discord = null
            )
        }
        assertTrue(publicAttempt.isFailure)
    }

    @Test
    fun getPairServesHtmlOnlyWithValidToken() {
        val server = TvAccountPairingServer(callbackDispatcher = Dispatchers.Unconfined) { _, _ -> }
        try {
            val session = server.start(
                pairScope = TvPairScope.ALL,
                preferredPort = 0,
                hostOverride = "127.0.0.1"
            ).getOrThrow()

            val okConn = URL(session.qrUrl).openConnection() as HttpURLConnection
            assertEquals(200, okConn.responseCode)
            val html = okConn.inputStream.bufferedReader(Charsets.UTF_8).readText()
            assertTrue(html.contains("vmtube://tv-pair?"))
            assertTrue(html.contains(session.pin))
            okConn.disconnect()

            val wrongUrl = "http://127.0.0.1:${session.port}/pair?t=wrongtoken&scope=all"
            val badConn = URL(wrongUrl).openConnection() as HttpURLConnection
            assertEquals(403, badConn.responseCode)
            badConn.disconnect()
        } finally {
            server.stop()
        }
    }

    @Test
    fun postPairEnforcesTokenSingleUseAndDeliversGoogleAndDiscordPayloads() {
        val latch = CountDownLatch(1)
        val received = AtomicReference<Pair<TvGoogleSessionPayload?, TvDiscordSessionPayload?>?>()
        val server = TvAccountPairingServer(callbackDispatcher = Dispatchers.Unconfined) { google, discord ->
            received.set(google to discord)
            latch.countDown()
        }
        try {
            val session = server.start(
                pairScope = TvPairScope.ALL,
                preferredPort = 0,
                hostOverride = "127.0.0.1"
            ).getOrThrow()

            val google = TvGoogleSessionPayload(
                cookieHeader = "SAPISID=abc; SID=def",
                accountName = "Tester",
                accountEmail = "tester@example.com",
                avatarUrl = "https://example.com/a.jpg"
            )
            val discord = TvDiscordSessionPayload(
                accessToken = "disc_access",
                refreshToken = "disc_refresh",
                expiresAtMs = 9_999_999L,
                username = "tester",
                displayName = "TesterDisplay",
                avatarUrl = null
            )

            // Wrong token fails with 403 and must NOT consume the session
            val badResult = runBlocking {
                TvAccountPairingClient.sendCredentials("127.0.0.1", session.port, "wrong", google, discord)
            }
            assertTrue(badResult.isFailure)

            // Valid token succeeds
            val goodResult = runBlocking {
                TvAccountPairingClient.sendCredentials("127.0.0.1", session.port, session.token, google, discord)
            }
            assertTrue(goodResult.isSuccess)
            assertTrue(latch.await(3, TimeUnit.SECONDS))
            val pair = received.get()
            assertNotNull(pair)
            assertEquals(google, pair!!.first)
            assertEquals(discord, pair.second)

            // Replay with same token must fail (single-use / server stopped)
            val replay = runBlocking {
                TvAccountPairingClient.sendCredentials("127.0.0.1", session.port, session.token, google, null)
            }
            assertTrue(replay.isFailure)
        } finally {
            server.stop()
        }
    }

    @Test
    fun postPairWithSixDigitPinSucceeds() {
        val latch = CountDownLatch(1)
        val receivedGoogle = AtomicReference<TvGoogleSessionPayload?>()
        val server = TvAccountPairingServer(callbackDispatcher = Dispatchers.Unconfined) { google, _ ->
            receivedGoogle.set(google)
            latch.countDown()
        }
        try {
            val session = server.start(
                pairScope = TvPairScope.GOOGLE,
                preferredPort = 0,
                hostOverride = "127.0.0.1"
            ).getOrThrow()

            assertEquals(6, session.pin.length)
            assertTrue(session.pin.all { it.isDigit() })

            val payload = TvGoogleSessionPayload("SID=pin_ok", "PinUser", "pin@example.com", "")
            val res = runBlocking {
                TvAccountPairingClient.sendCredentials("127.0.0.1", session.port, session.pin, payload, null)
            }
            assertTrue(res.isSuccess)
            assertTrue(latch.await(3, TimeUnit.SECONDS))
            assertEquals(payload, receivedGoogle.get())
        } finally {
            server.stop()
        }
    }
}
