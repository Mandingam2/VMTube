package com.vmtube.app

import com.vmtube.app.core.model.UpdateProviderKind
import com.vmtube.app.core.util.AppUpdateParser
import com.vmtube.app.core.util.ReleaseApkAsset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateParserTest {

    @Test
    fun resolvesIzzyOnDroidCodebergGitHubAndJsonEndpoints() {
        val izzy = AppUpdateParser.resolveEndpoint("https://apt.izzysoft.de/fdroid/repo")
        assertNotNull(izzy)
        assertEquals(UpdateProviderKind.IZZY_ON_DROID, izzy?.providerKind)
        assertEquals("https://apt.izzysoft.de/fdroid/repo/index-v2.json", izzy?.apiUrl)
        assertEquals("IzzyOnDroid", izzy?.providerLabel)

        val gh = AppUpdateParser.resolveEndpoint("https://github.com/alice/VMTube")
        assertNotNull(gh)
        assertEquals(UpdateProviderKind.GITHUB, gh?.providerKind)
        assertEquals("https://api.github.com/repos/alice/VMTube/releases?per_page=50", gh?.apiUrl)

        val cb = AppUpdateParser.resolveEndpoint("https://codeberg.org/alice/VMTube")
        assertNotNull(cb)
        assertEquals(UpdateProviderKind.CODEBERG, cb?.providerKind)
        assertEquals("https://codeberg.org/api/v1/repos/alice/VMTube/releases?limit=50", cb?.apiUrl)

        val custom = AppUpdateParser.resolveEndpoint("https://example.org/vmtube/version.json")
        assertNotNull(custom)
        assertEquals(UpdateProviderKind.CUSTOM_JSON, custom?.providerKind)
    }

    @Test
    fun parsesIzzyOnDroidFdroidIndexV2WithLocalizedChangelogAndSha256() {
        val indexV2 = """
            {
              "repo": {
                "address": "https://apt.izzysoft.de/fdroid/repo"
              },
              "packages": {
                "com.vmtube.app": {
                  "versions": {
                    "oldHash": {
                      "file": {
                        "name": "/com.vmtube.app_1.apk",
                        "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                        "size": 42000000
                      },
                      "manifest": {
                        "versionName": "1.0.0",
                        "versionCode": 1
                      }
                    },
                    "newHash": {
                      "file": {
                        "name": "/com.vmtube.app_2.apk",
                        "sha256": "1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef",
                        "size": 45123456
                      },
                      "manifest": {
                        "versionName": "1.1.0",
                        "versionCode": 2,
                        "nativecode": ["arm64-v8a", "armeabi-v7a"]
                      },
                      "whatsNew": {
                        "fr-FR": "Nouveau lecteur custom YouTube",
                        "en-US": "New custom YouTube player"
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val endpoint = AppUpdateParser.resolveEndpoint("https://apt.izzysoft.de/fdroid/repo")!!
        val parsed = AppUpdateParser.parseUpdatePayload(
            rawBody = indexV2,
            endpoint = endpoint,
            packageName = "com.vmtube.app",
            preferredLanguage = "fr",
            supportedAbis = listOf("arm64-v8a")
        )
        assertNotNull(parsed)
        assertEquals("1.1.0", parsed?.versionName)
        assertEquals(2, parsed?.versionCode)
        assertEquals("https://apt.izzysoft.de/fdroid/repo/com.vmtube.app_2.apk", parsed?.apkDownloadUrl)
        assertEquals("Nouveau lecteur custom YouTube", parsed?.changelog)
        assertEquals("1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef", parsed?.sha256)
        assertTrue(AppUpdateParser.isNewerVersion("1.0.0", 1, parsed!!.versionName, parsed.versionCode))
    }

    @Test
    fun parsesGitHubReleaseAndPicksBestAbiApk() {
        val ghRelease = """
            {
              "tag_name": "v1.2.0",
              "html_url": "https://github.com/alice/VMTube/releases/tag/v1.2.0",
              "body": "Améliorations diverses\nVMTube-1.2.0-arm64-v8a.apk sha256:abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
              "assets": [
                {
                  "name": "VMTube-1.2.0-debug.apk",
                  "size": 50000000,
                  "browser_download_url": "https://github.com/alice/VMTube/releases/download/v1.2.0/VMTube-1.2.0-debug.apk"
                },
                {
                  "name": "VMTube-1.2.0-armeabi-v7a.apk",
                  "size": 41000000,
                  "browser_download_url": "https://github.com/alice/VMTube/releases/download/v1.2.0/VMTube-1.2.0-armeabi-v7a.apk"
                },
                {
                  "name": "VMTube-1.2.0-arm64-v8a.apk",
                  "size": 43000000,
                  "browser_download_url": "https://github.com/alice/VMTube/releases/download/v1.2.0/VMTube-1.2.0-arm64-v8a.apk"
                }
              ]
            }
        """.trimIndent()

        val endpoint = AppUpdateParser.resolveEndpoint("https://github.com/alice/VMTube")!!
        val parsed = AppUpdateParser.parseUpdatePayload(
            rawBody = ghRelease,
            endpoint = endpoint,
            packageName = "com.vmtube.app",
            preferredLanguage = "fr",
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a")
        )
        assertNotNull(parsed)
        assertEquals("1.2.0", parsed?.versionName)
        assertTrue(parsed!!.apkDownloadUrl.endsWith("VMTube-1.2.0-arm64-v8a.apk"))
        assertEquals("abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789", parsed.sha256)
    }

    @Test
    fun comparesVersionsAndSelectsUniversalFallback() {
        assertTrue(AppUpdateParser.isNewerVersion("1.2.0", 2, "1.10.0", null))
        assertTrue(AppUpdateParser.isNewerVersion("1.1.0-beta1", 1, "1.1.0", null))
        assertFalse(AppUpdateParser.isNewerVersion("1.2.0", 5, "1.2.0", 5))
        assertFalse(AppUpdateParser.isNewerVersion("2.0.0", 10, "1.9.9", null))

        val assets = listOf(
            ReleaseApkAsset("VMTube-1.1.0-x86_64.apk", "https://example.org/x86.apk"),
            ReleaseApkAsset("VMTube-1.1.0-universal.apk", "https://example.org/uni.apk")
        )
        val picked = AppUpdateParser.selectBestApkAsset(assets, listOf("arm64-v8a"))
        assertEquals("VMTube-1.1.0-universal.apk", picked?.name)
    }

    @Test
    fun filtersMobileReleasesFromMultiPlatformGitHubListAndSkipsTvAssets() {
        val ghReleasesList = """
            [
              {
                "tag_name": "tv-v2.0.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/alice/VMTube/releases/tag/tv-v2.0.0",
                "assets": [
                  {
                    "name": "VMTube-Cast-2.0.0.apk",
                    "size": 22000000,
                    "browser_download_url": "https://github.com/alice/VMTube/releases/download/tv-v2.0.0/VMTube-Cast-2.0.0.apk"
                  }
                ]
              },
              {
                "tag_name": "pc-v5.0.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/alice/VMTube/releases/tag/pc-v5.0.0",
                "assets": [
                  {
                    "name": "VMTube-PC-5.0.0.exe",
                    "size": 85000000,
                    "browser_download_url": "https://github.com/alice/VMTube/releases/download/pc-v5.0.0/VMTube-PC-5.0.0.exe"
                  }
                ]
              },
              {
                "tag_name": "v9.0.0",
                "draft": true,
                "prerelease": false,
                "html_url": "https://github.com/alice/VMTube/releases/tag/v9.0.0",
                "assets": [
                  {
                    "name": "VMTube-9.0.0-arm64-v8a.apk",
                    "size": 44000000,
                    "browser_download_url": "https://github.com/alice/VMTube/releases/download/v9.0.0/VMTube-9.0.0-arm64-v8a.apk"
                  }
                ]
              },
              {
                "tag_name": "v2.1.0-rc1",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/alice/VMTube/releases/tag/v2.1.0-rc1",
                "assets": [
                  {
                    "name": "VMTube-2.1.0-rc1-arm64-v8a.apk",
                    "size": 44000000,
                    "browser_download_url": "https://github.com/alice/VMTube/releases/download/v2.1.0-rc1/VMTube-2.1.0-rc1-arm64-v8a.apk"
                  }
                ]
              },
              {
                "tag_name": "v1.2.4",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/alice/VMTube/releases/tag/v1.2.4",
                "body": "Mobile release",
                "assets": [
                  {
                    "name": "VMTube-Cast-1.0.1.apk",
                    "size": 21000000,
                    "browser_download_url": "https://github.com/alice/VMTube/releases/download/v1.2.4/VMTube-Cast-1.0.1.apk"
                  },
                  {
                    "name": "VMTube-1.2.4-arm64-v8a.apk",
                    "size": 44000000,
                    "browser_download_url": "https://github.com/alice/VMTube/releases/download/v1.2.4/VMTube-1.2.4-arm64-v8a.apk"
                  }
                ]
              },
              {
                "tag_name": "v1.2.3",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/alice/VMTube/releases/tag/v1.2.3",
                "assets": [
                  {
                    "name": "VMTube-1.2.3-arm64-v8a.apk",
                    "size": 43000000,
                    "browser_download_url": "https://github.com/alice/VMTube/releases/download/v1.2.3/VMTube-1.2.3-arm64-v8a.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val endpoint = AppUpdateParser.resolveEndpoint("https://github.com/alice/VMTube")!!
        val parsed = AppUpdateParser.parseUpdatePayload(
            rawBody = ghReleasesList,
            endpoint = endpoint,
            packageName = "com.vmtube.app",
            preferredLanguage = "fr",
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a")
        )
        assertNotNull(parsed)
        assertEquals("1.2.4", parsed?.versionName)
        assertTrue(parsed!!.apkDownloadUrl.endsWith("VMTube-1.2.4-arm64-v8a.apk"))

        assertNull(
            AppUpdateParser.selectBestApkAsset(
                assets = listOf(
                    ReleaseApkAsset("VMTube-Cast-1.0.0.apk", "https://example.org/cast.apk"),
                    ReleaseApkAsset("tv-receiver-release.apk", "https://example.org/tv.apk")
                ),
                supportedAbis = listOf("arm64-v8a")
            )
        )
    }

    @Test
    fun parsesGitHubAtomAndExpandedAssetsForMobileRelease() {
        val endpoint = AppUpdateParser.resolveEndpoint("https://github.com/Mandingam2/VMTube")!!
        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/tv-latest"/>
                <content type="html">&lt;p&gt;TV latest&lt;/p&gt;</content>
              </entry>
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/tv-v1.0.0"/>
                <content type="html">&lt;p&gt;TV receiver&lt;/p&gt;</content>
              </entry>
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/pc-v2.0.0"/>
                <content type="html">&lt;p&gt;PC build&lt;/p&gt;</content>
              </entry>
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/v2.0.0-rc1"/>
                <content type="html">&lt;p&gt;Mobile prerelease&lt;/p&gt;</content>
              </entry>
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/v1.2.3"/>
                <content type="html">&lt;p&gt;Old release&lt;/p&gt;</content>
              </entry>
              <entry>
                <link rel="alternate" type="text/html" href="https://github.com/Mandingam2/VMTube/releases/tag/v1.2.4"/>
                <content type="html">&lt;p&gt;UI responsive &amp;amp; correctifs&lt;/p&gt;</content>
              </entry>
            </feed>
        """.trimIndent()

        val entries = AppUpdateParser.parseGitHubAtomMobileEntries(atomXml)
        assertEquals(2, entries.size)
        assertEquals("v1.2.4", entries[0].tagName)
        assertEquals("1.2.4", entries[0].versionName)
        assertEquals("UI responsive & correctifs", entries[0].changelog)
        assertEquals("v1.2.3", entries[1].tagName)

        val expandedHtml = """
            <ul>
              <li class="Box-row">
                <a href="/Mandingam2/VMTube/releases/download/v1.2.4/VMTube-Cast.apk">VMTube-Cast.apk</a>
                <code>sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa</code>
              </li>
              <li class="Box-row">
                <a href="/Mandingam2/VMTube/releases/download/v1.2.4/VMTube-1.2.4.apk">VMTube-1.2.4.apk</a>
                <code>sha256:1111111111111111111111111111111111111111111111111111111111111111</code>
                <span>42.5 MB</span>
              </li>
            </ul>
        """.trimIndent()

        val assets = AppUpdateParser.parseGitHubExpandedAssetsHtml(expandedHtml, entries[0].changelog)
        assertEquals(2, assets.size)

        val update = AppUpdateParser.buildUpdateFromGitHubAtomAndAssets(
            entry = entries[0],
            assets = assets,
            endpoint = endpoint,
            supportedAbis = listOf("arm64-v8a")
        )
        assertNotNull(update)
        assertEquals("1.2.4", update?.versionName)
        assertEquals("https://github.com/Mandingam2/VMTube/releases/download/v1.2.4/VMTube-1.2.4.apk", update?.apkDownloadUrl)
        assertEquals("1111111111111111111111111111111111111111111111111111111111111111", update?.sha256)
        assertEquals(42_500_000L, update?.apkSizeBytes)
        assertEquals(
            "https://github.com/Mandingam2/VMTube/releases/expanded_assets/v1.2.4",
            AppUpdateParser.githubExpandedAssetsUrl(endpoint, "v1.2.4")
        )
        assertEquals(
            "https://github.com/Mandingam2/VMTube/releases.atom",
            AppUpdateParser.githubReleasesAtomUrl(endpoint)
        )
    }
}
