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

    @Test
    fun parsesGitHubAtomTvEntriesIgnoringNonTvAndPrereleaseTags() {
        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/v1.2.4"/>
                <content type="html">&lt;p&gt;Mobile release&lt;/p&gt;</content>
              </entry>
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/tv-latest"/>
                <content type="html">&lt;p&gt;Rolling tag&lt;/p&gt;</content>
              </entry>
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/pc-v1.0.0"/>
                <content type="html">&lt;p&gt;PC release&lt;/p&gt;</content>
              </entry>
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/tv-v2.0.0-rc1"/>
                <content type="html">&lt;p&gt;TV prerelease&lt;/p&gt;</content>
              </entry>
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/tv-v1.0.0"/>
                <content type="html">&lt;p&gt;TV 1.0.0&lt;/p&gt;</content>
              </entry>
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/tv-v1.0.1"/>
                <content type="html">&lt;ul&gt;&lt;li&gt;Fix HUD &amp;amp; audio&lt;/li&gt;&lt;/ul&gt;</content>
              </entry>
            </feed>
        """.trimIndent()

        val entries = TvUpdateParser.parseGitHubAtomTvEntries(atomXml)
        assertEquals(2, entries.size)
        assertEquals("tv-v1.0.1", entries[0].tagName)
        assertEquals("1.0.1", entries[0].versionName)
        assertEquals("https://github.com/Mandingam2/VMTube/releases/tag/tv-v1.0.1", entries[0].releasePageUrl)
        assertEquals("- Fix HUD & audio", entries[0].changelog)
        assertEquals("tv-v1.0.0", entries[1].tagName)
    }

    @Test
    fun parsesExpandedAssetsHtmlAndBuildsTvUpdateInfo() {
        val entry = TvAtomReleaseEntry(
            tagName = "tv-v1.0.1",
            versionName = "1.0.1",
            releasePageUrl = "https://github.com/Mandingam2/VMTube/releases/tag/tv-v1.0.1",
            changelog = "Nouveau lecteur TV"
        )
        val expandedHtml = """
            <ul>
              <li class="Box-row">
                <a href="/Mandingam2/VMTube/releases/download/tv-v1.0.1/VMTube-Cast.apk">VMTube-Cast.apk</a>
                <code>sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef</code>
                <span>15.1 MB</span>
              </li>
              <li class="Box-row">
                <a href="/Mandingam2/VMTube/archive/refs/tags/tv-v1.0.1.zip">Source code (zip)</a>
              </li>
              <li class="Box-row">
                <a href="/Mandingam2/VMTube/archive/refs/tags/tv-v1.0.1.tar.gz">Source code (tar.gz)</a>
              </li>
            </ul>
        """.trimIndent()

        val assets = TvUpdateParser.parseExpandedAssetsHtml(expandedHtml, entry.changelog)
        assertEquals(1, assets.size)
        assertEquals("VMTube-Cast.apk", assets[0].name)

        val update = TvUpdateParser.buildTvUpdateFromAtomAndAssets(entry, assets, listOf("arm64-v8a"))
        assertNotNull(update)
        assertEquals("1.0.1", update?.versionName)
        assertEquals("tv-v1.0.1", update?.tagName)
        assertEquals("https://github.com/Mandingam2/VMTube/releases/download/tv-v1.0.1/VMTube-Cast.apk", update?.apkDownloadUrl)
        assertEquals("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", update?.sha256)
        assertEquals(15_100_000L, update?.apkSizeBytes)
        assertEquals("https://github.com/Mandingam2/VMTube/releases/expanded_assets/tv-v1.0.1", TvUpdateParser.expandedAssetsUrl("tv-v1.0.1"))
    }
}
