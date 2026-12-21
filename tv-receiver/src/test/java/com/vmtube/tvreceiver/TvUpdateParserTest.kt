package com.vmtube.tvreceiver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvUpdateParserTest {

    @Test
    fun filtersTvReleasesIgnoringMobilePcDraftAndPrerelease() {
        val payload = """
            [
              {
                "tag_name": "v2.0.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/Mandingam2/VMTube/releases/tag/v2.0.0",
                "assets": [
                  {
                    "name": "VMTube-2.0.0-universal.apk",
                    "size": 45000000,
                    "browser_download_url": "https://example.org/VMTube-2.0.0-universal.apk"
                  }
                ]
              },
              {
                "tag_name": "pc-v3.0.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/Mandingam2/VMTube/releases/tag/pc-v3.0.0",
                "assets": [
                  {
                    "name": "VMTube-PC-3.0.0.exe",
                    "size": 90000000,
                    "browser_download_url": "https://example.org/VMTube-PC-3.0.0.exe"
                  }
                ]
              },
              {
                "tag_name": "tv-v9.0.0",
                "draft": true,
                "prerelease": false,
                "html_url": "https://github.com/Mandingam2/VMTube/releases/tag/tv-v9.0.0",
                "assets": [
                  {
                    "name": "VMTube-Cast-9.0.0.apk",
                    "size": 22000000,
                    "browser_download_url": "https://example.org/VMTube-Cast-9.0.0.apk"
                  }
                ]
              },
              {
                "tag_name": "tv-v2.0.0-rc1",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/Mandingam2/VMTube/releases/tag/tv-v2.0.0-rc1",
                "assets": [
                  {
                    "name": "VMTube-Cast-2.0.0-rc1.apk",
                    "size": 22000000,
                    "browser_download_url": "https://example.org/VMTube-Cast-2.0.0-rc1.apk"
                  }
                ]
              },
              {
                "tag_name": "tv-v1.0.1",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/Mandingam2/VMTube/releases/tag/tv-v1.0.1",
                "body": "Correctif TV Cast",
                "assets": [
                  {
                    "name": "VMTube-Cast-1.0.1-universal.apk",
                    "size": 22600000,
                    "digest": "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                    "browser_download_url": "https://example.org/VMTube-Cast-1.0.1-universal.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val parsed = TvUpdateParser.parseTvReleases(payload, listOf("armeabi-v7a"))
        assertNotNull(parsed)
        assertEquals("1.0.1", parsed?.versionName)
        assertEquals("tv-v1.0.1", parsed?.tagName)
        assertEquals("Correctif TV Cast", parsed?.changelog)
        assertEquals("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", parsed?.sha256)
        assertEquals("https://example.org/VMTube-Cast-1.0.1-universal.apk", parsed?.apkDownloadUrl)
    }

    @Test
    fun picksHighestTvSemVerAmongMultipleTvReleases() {
        val payload = """
            [
              {
                "tag_name": "tv-v1.2.0",
                "assets": [
                  {
                    "name": "tv-receiver-1.2.0.apk",
                    "browser_download_url": "https://example.org/tv-1.2.0.apk"
                  }
                ]
              },
              {
                "tag_name": "tv-v1.10.0",
                "body": "tv-receiver-1.10.0.apk sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                "assets": [
                  {
                    "name": "tv-receiver-1.10.0.apk",
                    "browser_download_url": "https://example.org/tv-1.10.0.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val parsed = TvUpdateParser.parseTvReleases(payload, listOf("arm64-v8a"))
        assertNotNull(parsed)
        assertEquals("1.10.0", parsed?.versionName)
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", parsed?.sha256)
    }

    @Test
    fun selectsBestTvAssetByAbiUniversalAndNonDebug() {
        val freeboxAssets = listOf(
            TvReleaseApkAsset("tv-receiver-debug.apk", "https://example.org/debug.apk"),
            TvReleaseApkAsset("VMTube-arm64-v8a.apk", "https://example.org/mobile-arm64.apk"),
            TvReleaseApkAsset("VMTube-Cast-arm64-v8a.apk", "https://example.org/tv-arm64.apk"),
            TvReleaseApkAsset("VMTube-Cast-armeabi-v7a.apk", "https://example.org/tv-armv7.apk")
        )
        val pickedFreebox = TvUpdateParser.selectBestTvApkAsset(freeboxAssets, listOf("armeabi-v7a"))
        assertEquals("VMTube-Cast-armeabi-v7a.apk", pickedFreebox?.name)

        val universalFallbackAssets = listOf(
            TvReleaseApkAsset("VMTube-Cast-debug.apk", "https://example.org/debug.apk"),
            TvReleaseApkAsset("VMTube-Cast-x86_64.apk", "https://example.org/x86_64.apk"),
            TvReleaseApkAsset("VMTube-Cast-universal.apk", "https://example.org/universal.apk")
        )
        val pickedUniversal = TvUpdateParser.selectBestTvApkAsset(universalFallbackAssets, listOf("armeabi-v7a"))
        assertEquals("VMTube-Cast-universal.apk", pickedUniversal?.name)

        assertNull(TvUpdateParser.extractTvVersionFromTag("v1.0.1"))
        assertNull(TvUpdateParser.extractTvVersionFromTag("pc-v1.0.0"))
        assertEquals("1.0.1", TvUpdateParser.extractTvVersionFromTag("tv-v1.0.1"))
    }

    @Test
    fun stripsDebugSuffixWhenComparingInstalledVersion() {
        assertFalse(TvUpdateParser.isNewerVersion("1.0.0-debug", "1.0.0"))
        assertTrue(TvUpdateParser.isNewerVersion("1.0.0-debug", "1.0.1"))
        assertTrue(TvUpdateParser.isNewerVersion("1.0.0-beta1", "1.0.0"))
        assertFalse(TvUpdateParser.isNewerVersion("1.0.2", "1.0.1"))
    }
}
