package com.vmtube.app

import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.data.network.InnertubeClient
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlaylistPaginationTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun testLogger(): AppLogger =
        AppLogger(File(System.getProperty("java.io.tmpdir"), "vmtube_playlist_pagination_test_logs"))

    private fun jsonResponse(req: okhttp3.Request, body: String): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    private fun lockupVideoJson(id: String, title: String): String = """
        {
          "lockupViewModel": {
            "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
            "contentId": "$id",
            "metadata": {
              "lockupMetadataViewModel": {
                "title": { "content": "$title" },
                "metadata": {
                  "contentMetadataViewModel": {
                    "metadataRows": [
                      { "metadataParts": [ { "text": { "content": "Artist" } } ] }
                    ]
                  }
                }
              }
            }
          }
        }
    """.trimIndent()

    private fun ytmListItemJson(id: String, title: String): String = """
        {
          "musicResponsiveListItemRenderer": {
            "playlistItemData": { "videoId": "$id" },
            "flexColumns": [
              {
                "musicResponsiveListItemFlexColumnRenderer": {
                  "text": {
                    "runs": [
                      {
                        "text": "$title",
                        "navigationEndpoint": { "watchEndpoint": { "videoId": "$id" } }
                      }
                    ]
                  }
                }
              },
              {
                "musicResponsiveListItemFlexColumnRenderer": {
                  "text": { "runs": [ { "text": "Artist" } ] }
                }
              }
            ]
          }
        }
    """.trimIndent()

    @Test
    fun parseBrowsePlaylist_extractsYtWebLockupViewModelAndContinuationItemViewModelIgnoringRelatedShelf() {
        val client = InnertubeClient(OkHttpClient(), testLogger())
        val itemsJson = listOf(
            lockupVideoJson("vid001", "Track 1"),
            lockupVideoJson("vid002", "Track 2"),
            """
            {
              "continuationItemViewModel": {
                "continuationCommand": {
                  "innertubeCommand": {
                    "continuationCommand": { "token": "TOKEN_TRACKS_P2" }
                  }
                }
              }
            }
            """.trimIndent()
        ).joinToString(",")

        val browseWithTracksCont = """
            {
              "header": { "playlistHeaderRenderer": { "title": { "simpleText": "Big YT Mix" } } },
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              { "itemSectionRenderer": { "contents": [ $itemsJson ] } },
                              {
                                "continuationItemViewModel": {
                                  "continuationCommand": {
                                    "innertubeCommand": {
                                      "continuationCommand": { "token": "TOKEN_RELATED_IGNORE" }
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val parsedWith = client.parseBrowsePlaylist(
            root = json.parseToJsonElement(browseWithTracksCont).jsonObject,
            playlistId = "PLBIGTEST1",
            mode = ContentMode.YOUTUBE,
            isMix = false
        )
        assertEquals(2, parsedWith.items.size)
        assertEquals("vid001", parsedWith.items[0].id)
        assertEquals("TOKEN_TRACKS_P2", parsedWith.continuationToken)

        val browseWithoutTracksCont = browseWithTracksCont.replace(
            """
            ,{
              "continuationItemViewModel": {
                "continuationCommand": {
                  "innertubeCommand": {
                    "continuationCommand": { "token": "TOKEN_TRACKS_P2" }
                  }
                }
              }
            }
            """.trimIndent().trimStart(','),
            ""
        ).let { s ->
            // Simpler: build clean JSON without track continuation
            """
            {
              "header": { "playlistHeaderRenderer": { "title": { "simpleText": "Short YT Playlist" } } },
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              { "itemSectionRenderer": { "contents": [ ${lockupVideoJson("vid001", "Track 1")} ] } },
                              {
                                "continuationItemViewModel": {
                                  "continuationCommand": {
                                    "innertubeCommand": {
                                      "continuationCommand": { "token": "TOKEN_RELATED_IGNORE" }
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent()
        }

        val parsedWithout = client.parseBrowsePlaylist(
            root = json.parseToJsonElement(browseWithoutTracksCont).jsonObject,
            playlistId = "PLSHORTTEST1",
            mode = ContentMode.YOUTUBE,
            isMix = false
        )
        assertEquals(1, parsedWithout.items.size)
        assertNull(parsedWithout.continuationToken)
    }

    @Test
    fun parseBrowsePlaylist_extractsYtmMusicPlaylistShelfContinuationIgnoringSectionNextContinuation() {
        val client = InnertubeClient(OkHttpClient(), testLogger())
        val ytmWithCont = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "musicPlaylistShelfRenderer": {
                            "contents": [
                              ${ytmListItemJson("ytm001", "Song 1")},
                              {
                                "continuationItemRenderer": {
                                  "continuationEndpoint": {
                                    "continuationCommand": { "token": "TOKEN_YTM_P2" }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      ],
                      "continuations": [
                        { "nextContinuationData": { "continuation": "TOKEN_RELATED_SHELF" } }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val parsedWith = client.parseBrowsePlaylist(
            root = json.parseToJsonElement(ytmWithCont).jsonObject,
            playlistId = "PLYTM1",
            mode = ContentMode.YOUTUBE_MUSIC,
            isMix = false
        )
        assertEquals(1, parsedWith.items.size)
        assertEquals("ytm001", parsedWith.items[0].id)
        assertEquals("TOKEN_YTM_P2", parsedWith.continuationToken)

        val ytmWithoutCont = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "musicPlaylistShelfRenderer": {
                            "contents": [ ${ytmListItemJson("ytm001", "Song 1")} ]
                          }
                        }
                      ],
                      "continuations": [
                        { "nextContinuationData": { "continuation": "TOKEN_RELATED_SHELF" } }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val parsedWithout = client.parseBrowsePlaylist(
            root = json.parseToJsonElement(ytmWithoutCont).jsonObject,
            playlistId = "PLYTM2",
            mode = ContentMode.YOUTUBE_MUSIC,
            isMix = false
        )
        assertEquals(1, parsedWithout.items.size)
        assertNull(parsedWithout.continuationToken)
    }

    @Test
    fun fetchFullPlaylistOrMix_followsMultiplePagesPast100TracksAndStopsOnCycle() = runBlocking {
        fun pageItems(startIdx: Int, count: Int, nextTok: String?): String {
            val vids = (startIdx until (startIdx + count)).map { idx ->
                val id = "vid_%03d".format(idx)
                lockupVideoJson(id, "Track $idx")
            }
            val cont = if (nextTok != null) {
                listOf(
                    """
                    {
                      "continuationItemViewModel": {
                        "continuationCommand": {
                          "innertubeCommand": { "continuationCommand": { "token": "$nextTok" } }
                        }
                      }
                    }
                    """.trimIndent()
                )
            } else {
                emptyList()
            }
            return (vids + cont).joinToString(",")
        }

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body?.writeTo(buf)
            val bodyObj = json.parseToJsonElement(buf.readUtf8()).jsonObject
            val cont = bodyObj["continuation"]?.toString()?.trim('"')

            val jsonBody = when (cont) {
                null -> """
                    {
                      "header": { "playlistHeaderRenderer": { "title": { "simpleText": "245 Tracks" } } },
                      "contents": {
                        "twoColumnBrowseResultsRenderer": {
                          "tabs": [{
                            "tabRenderer": {
                              "content": {
                                "sectionListRenderer": {
                                  "contents": [{ "itemSectionRenderer": { "contents": [ ${pageItems(1, 100, "T2")} ] } }]
                                }
                              }
                            }
                          }]
                        }
                      }
                    }
                """.trimIndent()
                "T2" -> """
                    {
                      "onResponseReceivedActions": [{
                        "appendContinuationItemsAction": {
                          "continuationItems": [ ${pageItems(101, 100, "T3")} ]
                        }
                      }]
                    }
                """.trimIndent()
                "T3" -> """
                    {
                      "onResponseReceivedActions": [{
                        "appendContinuationItemsAction": {
                          "continuationItems": [ ${pageItems(201, 45, null)} ]
                        }
                      }]
                    }
                """.trimIndent()
                "T_CYCLE" -> """
                    {
                      "onResponseReceivedActions": [{
                        "appendContinuationItemsAction": {
                          "continuationItems": [ ${pageItems(2, 1, "T_CYCLE")} ]
                        }
                      }]
                    }
                """.trimIndent()
                else -> """{}"""
            }
            jsonResponse(req, jsonBody)
        }

        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val client = InnertubeClient(http, testLogger())
        val appendedChunks = mutableListOf<List<MediaItem>>()

        val full = client.fetchFullPlaylistOrMix(
            playlistId = "PL245",
            seedVideoId = null,
            mode = ContentMode.YOUTUBE,
            language = "fr",
            cookieHeader = null,
            onPageAppended = { added, _ -> appendedChunks.add(added) }
        )

        assertEquals(245, full.items.size)
        assertEquals("vid_001", full.items.first().id)
        assertEquals("vid_245", full.items.last().id)
        assertNull(full.continuationToken)
        assertEquals(listOf(100, 45), appendedChunks.map { it.size })

        // Verify cycle token protection
        val cyclicClient = InnertubeClient(
            OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                val buf = Buffer()
                req.body?.writeTo(buf)
                val bodyObj = json.parseToJsonElement(buf.readUtf8()).jsonObject
                val cont = bodyObj["continuation"]?.toString()?.trim('"')
                val body = if (cont == null) {
                    """
                    {
                      "contents": {
                        "twoColumnBrowseResultsRenderer": {
                          "tabs": [{
                            "tabRenderer": {
                              "content": {
                                "sectionListRenderer": {
                                  "contents": [{ "itemSectionRenderer": { "contents": [ ${pageItems(1, 1, "T_CYCLE")} ] } }]
                                }
                              }
                            }
                          }]
                        }
                      }
                    }
                    """.trimIndent()
                } else {
                    """
                    {
                      "onResponseReceivedActions": [{
                        "appendContinuationItemsAction": {
                          "continuationItems": [ ${pageItems(2, 1, "T_CYCLE")} ]
                        }
                      }]
                    }
                    """.trimIndent()
                }
                jsonResponse(req, body)
            }.build(),
            testLogger()
        )
        val cyclicFull = cyclicClient.fetchFullPlaylistOrMix(
            playlistId = "PLCYCLE",
            seedVideoId = null,
            mode = ContentMode.YOUTUBE,
            language = "fr",
            cookieHeader = null
        )
        assertEquals(2, cyclicFull.items.size)
        assertTrue(cyclicFull.continuationToken == null)
    }
}
