package com.vmtube.app

import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.MusicSearchFilter
import com.vmtube.app.core.util.MusicSearchRanker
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MusicSearchRankerTest {

    private fun testLogger(): AppLogger =
        AppLogger(File(System.getProperty("java.io.tmpdir"), "vmtube_test_logs"))

    private fun ytmTrack(
        id: String,
        title: String,
        author: String,
        album: String? = null,
        kind: MediaKind = MediaKind.SONG,
        thumb: String = if (kind == MediaKind.SONG) {
            "https://lh3.googleusercontent.com/${id}=w544-h544-l90-rj"
        } else {
            "https://i.ytimg.com/vi/${id}/hqdefault.jpg"
        },
        durationSec: Long = 240L
    ): MediaItem = MediaItem(
        id = id,
        title = title,
        author = author,
        album = album,
        durationSeconds = durationSec,
        thumbnailUrl = thumb,
        contentMode = ContentMode.YOUTUBE_MUSIC,
        mediaKind = kind
    )

    @Test
    fun titaniumDavidGuetta_allParsingPromotesOfficialSongAndFiltersPodcastAndCardViews() {
        val client = InnertubeClient(OkHttpClient(), testLogger())
        val ytmAllJson = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicCardShelfRenderer": {
                                  "thumbnail": {
                                    "musicThumbnailRenderer": {
                                      "thumbnail": {
                                        "thumbnails": [{"url": "https://i.ytimg.com/vi/JRfuAukYTKg/hqdefault.jpg", "width": 480, "height": 360}]
                                      }
                                    }
                                  },
                                  "title": {
                                    "runs": [
                                      {
                                        "text": "Titanium (avec Sia)",
                                        "navigationEndpoint": {
                                          "watchEndpoint": {
                                            "videoId": "JRfuAukYTKg",
                                            "watchEndpointMusicSupportedConfigs": {
                                              "watchEndpointMusicConfig": {
                                                "musicVideoType": "MUSIC_VIDEO_TYPE_OMV"
                                              }
                                            }
                                          }
                                        }
                                      }
                                    ]
                                  },
                                  "subtitle": {
                                    "runs": [
                                      {"text": "Vidéo"},
                                      {"text": " • "},
                                      {
                                        "text": "David Guetta",
                                        "navigationEndpoint": {
                                          "browseEndpoint": {
                                            "browseEndpointContextSupportedConfigs": {
                                              "browseEndpointContextMusicConfig": {
                                                "pageType": "MUSIC_PAGE_TYPE_ARTIST"
                                              }
                                            }
                                          }
                                        }
                                      },
                                      {"text": " • "},
                                      {"text": "2,2 Md de vues"},
                                      {"text": " • "},
                                      {"text": "4:06"}
                                    ]
                                  },
                                  "contents": [
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "playlistItemData": {"videoId": "Xn_kp8OZtc8"},
                                        "thumbnail": {
                                          "musicThumbnailRenderer": {
                                            "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/Xn_kp8OZtc8/hqdefault.jpg"}]}
                                          }
                                        },
                                        "flexColumns": [
                                          {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "David Guetta - Titanium (feat. Sia) | Lyrics"}]}}},
                                          {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Sunset Sounds"}, {"text": " • "}, {"text": "4:06"}]}}}
                                        ]
                                      }
                                    },
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "playlistItemData": {"videoId": "S69w0zMW-A0"},
                                        "thumbnail": {
                                          "musicThumbnailRenderer": {
                                            "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/S69w0zMW-A0/hqdefault.jpg"}]}
                                          }
                                        },
                                        "flexColumns": [
                                          {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "David Guetta ft Sia - Titanium (David Guetta & MORTEN Future Rave Remix) [Live Edit]"}]}}},
                                          {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "David Guetta"}, {"text": " • "}, {"text": "3:17"}]}}}
                                        ]
                                      }
                                    },
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "playlistItemData": {"videoId": "P-gWGlf_VrY"},
                                        "thumbnail": {
                                          "musicThumbnailRenderer": {
                                            "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/P-gWGlf_VrY/hqdefault.jpg"}]}
                                          }
                                        },
                                        "flexColumns": [
                                          {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "David Guetta - Titanium (Audio)"}]}}},
                                          {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "aa"}, {"text": " • "}, {"text": "4:06"}]}}}
                                        ]
                                      }
                                    }
                                  ]
                                }
                              },
                              {
                                "itemSectionRenderer": {
                                  "contents": [
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "playlistItemData": {"videoId": "LRPGqNeav_M"},
                                        "overlay": {
                                          "musicItemThumbnailOverlayRenderer": {
                                            "content": {
                                              "musicPlayButtonRenderer": {
                                                "playNavigationEndpoint": {
                                                  "watchEndpoint": {
                                                    "videoId": "LRPGqNeav_M",
                                                    "watchEndpointMusicSupportedConfigs": {
                                                      "watchEndpointMusicConfig": {
                                                        "musicVideoType": "MUSIC_VIDEO_TYPE_ATV"
                                                      }
                                                    }
                                                  }
                                                }
                                              }
                                            }
                                          }
                                        },
                                        "thumbnail": {
                                          "musicThumbnailRenderer": {
                                            "thumbnail": {"thumbnails": [{"url": "https://lh3.googleusercontent.com/titanium_atv=w120-h120-l90-rj", "width": 120, "height": 120}]}
                                          }
                                        },
                                        "flexColumns": [
                                          {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Titanium (avec Sia)"}]}}},
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": {
                                                "runs": [
                                                  {"text": "Titre"},
                                                  {"text": " • "},
                                                  {
                                                    "text": "David Guetta",
                                                    "navigationEndpoint": {
                                                      "browseEndpoint": {
                                                        "browseEndpointContextSupportedConfigs": {
                                                          "browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ARTIST"}
                                                        }
                                                      }
                                                    }
                                                  },
                                                  {"text": " • "},
                                                  {
                                                    "text": "Nothing but the Beat Ultimate",
                                                    "navigationEndpoint": {
                                                      "browseEndpoint": {
                                                        "browseEndpointContextSupportedConfigs": {
                                                          "browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ALBUM"}
                                                        }
                                                      }
                                                    }
                                                  },
                                                  {"text": " • "},
                                                  {"text": "4:06"}
                                                ]
                                              }
                                            }
                                          }
                                        ]
                                      }
                                    }
                                  ]
                                }
                              },
                              {
                                "itemSectionRenderer": {
                                  "contents": [
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "playlistItemData": {"videoId": "ZFQJciIfHkc"},
                                        "overlay": {
                                          "musicItemThumbnailOverlayRenderer": {
                                            "content": {
                                              "musicPlayButtonRenderer": {
                                                "playNavigationEndpoint": {
                                                  "watchEndpoint": {
                                                    "videoId": "ZFQJciIfHkc",
                                                    "watchEndpointMusicSupportedConfigs": {
                                                      "watchEndpointMusicConfig": {
                                                        "musicVideoType": "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"
                                                      }
                                                    }
                                                  }
                                                }
                                              }
                                            }
                                          }
                                        },
                                        "flexColumns": [
                                          {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "David Guetta feat. Sia - Titanium"}]}}},
                                          {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Épisode"}, {"text": " • "}, {"text": "RFM France"}]}}}
                                        ]
                                      }
                                    }
                                  ]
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

        val page = client.parseSearchResponsePage(
            root = Json.parseToJsonElement(ytmAllJson).jsonObject,
            mode = ContentMode.YOUTUBE_MUSIC,
            musicFilter = MusicSearchFilter.ALL,
            query = "titanium David guetta",
            isContinuation = false
        )

        assertFalse(page.items.any { it.id == "ZFQJciIfHkc" })
        val cardItem = page.items.first { it.id == "JRfuAukYTKg" }
        assertEquals("David Guetta", cardItem.author)

        assertEquals("LRPGqNeav_M", page.items[0].id)
        assertEquals(MediaKind.SONG, page.items[0].mediaKind)
        assertEquals("Nothing but the Beat Ultimate", page.items[0].album)
        assertEquals("JRfuAukYTKg", page.items[1].id)

        val lyricsIdx = page.items.indexOfFirst { it.id == "Xn_kp8OZtc8" }
        val aaIdx = page.items.indexOfFirst { it.id == "P-gWGlf_VrY" }
        assertTrue(lyricsIdx > 1 && aaIdx > 1)
    }

    @Test
    fun animalsMaroon5_missingFromYtmTriggersFallbackAndRanksOfficialTrackFirst() {
        val ytmCandidates = listOf(
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("XkYPPUK5jos", "Animals", "Architects", "For Those That Wish To Exist"),
                serverIndex = 0,
                isFromSongsShelf = true
            ),
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("Wq12LE_NSH4", "Animals x Starboy (slowed to perfection)", "TommyMuzzic", "Animals x Starboy"),
                serverIndex = 1,
                isFromSongsShelf = true
            ),
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("8UY5BGFLtK0", "Payphone", "Maroon 5", "Sing Along Bangers"),
                serverIndex = 2,
                isFromSongsShelf = true
            ),
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("UnDjQ-qtgYU", "Animals", "Ice Nine Kills", kind = MediaKind.SONG),
                serverIndex = 0,
                isCardMain = true
            ),
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("B7VFGKSgF-c", "Maroon 5 - Animals (Lyrics)", "NeonLyrics", kind = MediaKind.VIDEO),
                serverIndex = 1
            ),
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("Z9LZG2YLMZc", "Maroon 5 - Animals ( Miami remix )", "Miami", kind = MediaKind.VIDEO),
                serverIndex = 0,
                isCardSubRow = true
            )
        )

        val query = "animals maroon 5"
        assertFalse(MusicSearchRanker.hasStrongOfficialMatch(ytmCandidates, query))

        val ytItems = listOf(
            MediaItem(id = "0GVExpdmoDs", title = "Maroon 5 - Animals (Lyrics)", author = "7clouds", durationSeconds = 230L),
            MediaItem(id = "qpgTC9MDx1o", title = "Maroon 5 - Animals", author = "Maroon 5", durationSeconds = 281L),
            MediaItem(id = "Wi3F2eANa_g", title = "Maroon 5 - Animals (Lyrics)", author = "cold boy.", durationSeconds = 230L),
            MediaItem(id = "7BJ3ZXpserc", title = "Maroon 5 - Animals (Lyric Video)", author = "Maroon 5", durationSeconds = 230L),
            MediaItem(id = "UBNOY43FJH0", title = "Animals - Maroon 5 (Audio)", author = "John Ford", durationSeconds = 232L)
        )

        val selected = MusicSearchRanker.selectOfficialYouTubeFallbacks(ytItems, query)
        assertEquals(listOf("qpgTC9MDx1o", "7BJ3ZXpserc"), selected.map { it.id })

        val merged = ytmCandidates + selected.mapIndexed { idx, fb ->
            MusicSearchRanker.MusicSearchCandidate(
                item = fb.copy(contentMode = ContentMode.YOUTUBE_MUSIC, mediaKind = MediaKind.VIDEO),
                serverIndex = idx,
                isYouTubeFallback = true
            )
        }
        val ranked = MusicSearchRanker.rank(merged, query, MusicSearchFilter.ALL)
        assertEquals("qpgTC9MDx1o", ranked[0].id)
        assertEquals("7BJ3ZXpserc", ranked[1].id)
    }

    @Test
    fun crossScriptTopSong_yoasobiIdolStaysFirstWithoutFallback() {
        val candidates = listOf(
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("m9SMT5ipbxk", "アイドル", "YOASOBI", "アイドル"),
                serverIndex = 0,
                isFromSongsShelf = true
            ),
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("cov_1", "Idol (English Cover)", "CoverArtist", "Single", kind = MediaKind.VIDEO),
                serverIndex = 0
            )
        )

        val query = "yoasobi idol"
        assertTrue(MusicSearchRanker.hasStrongOfficialMatch(candidates, query))

        val ranked = MusicSearchRanker.rank(candidates, query, MusicSearchFilter.ALL)
        assertEquals("m9SMT5ipbxk", ranked.first().id)
    }

    @Test
    fun explicitModifierQuery_doesNotPenalizeRequestedRemixOrSlowed() {
        val slowedCandidates = listOf(
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("qpgTC9MDx1o", "Maroon 5 - Animals", "Maroon 5", kind = MediaKind.VIDEO),
                serverIndex = 0
            ),
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("slowed_1", "Maroon 5 - Animals (Slowed)", "Maroon 5", kind = MediaKind.SONG),
                serverIndex = 1,
                isFromSongsShelf = true
            )
        )
        val slowedRanked = MusicSearchRanker.rank(slowedCandidates, "animals maroon 5 slowed", MusicSearchFilter.ALL)
        assertEquals("slowed_1", slowedRanked.first().id)

        val remixCandidates = listOf(
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("orig_ti", "Titanium (avec Sia)", "David Guetta", "Nothing but the Beat"),
                serverIndex = 0,
                isFromSongsShelf = true
            ),
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("eU0gzQM5n2Q", "Titanium [David Guetta & MORTEN Future Rave Remix] (avec Sia)", "David Guetta", "Remix"),
                serverIndex = 1,
                isFromSongsShelf = true
            )
        )
        val remixRanked = MusicSearchRanker.rank(remixCandidates, "titanium david guetta remix", MusicSearchFilter.SONGS)
        assertEquals("eU0gzQM5n2Q", remixRanked.first().id)
    }

    @Test
    fun artistOnlyQuery_preservesNaturalOrderWithoutFallback() {
        val candidates = listOf(
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("s0", "Nothing Lasts Forever", "Maroon 5", "It Won't Be Soon Before Long"),
                serverIndex = 0,
                isFromSongsShelf = true
            ),
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("s1", "In Your Pocket", "Maroon 5", "V"),
                serverIndex = 1,
                isFromSongsShelf = true
            ),
            MusicSearchRanker.MusicSearchCandidate(
                item = ytmTrack("s2", "Daylight", "Maroon 5", "Overexposed"),
                serverIndex = 2,
                isFromSongsShelf = true
            )
        )

        val query = "maroon 5"
        assertTrue(MusicSearchRanker.hasStrongOfficialMatch(candidates, query))

        val ranked = MusicSearchRanker.rank(candidates, query, MusicSearchFilter.SONGS)
        assertEquals(listOf("s0", "s1", "s2"), ranked.map { it.id })
    }

    @Test
    fun mergeItemMetadata_keepsRicherSongsMetadata() {
        val songsItem = MediaItem(
            id = "LRPGqNeav_M",
            title = "Titanium (avec Sia)",
            author = "David Guetta",
            album = "Nothing but the Beat Ultimate",
            durationSeconds = 246L,
            durationText = "4:06",
            thumbnailUrl = "https://lh3.googleusercontent.com/abc=w544-h544-l90-rj",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.SONG
        )
        val sparseAllItem = MediaItem(
            id = "LRPGqNeav_M",
            title = "Titanium (avec Sia)",
            author = "David Guetta",
            album = null,
            durationSeconds = null,
            durationText = "",
            viewsText = "2,7 Md lectures",
            thumbnailUrl = "https://i.ytimg.com/vi/LRPGqNeav_M/hqdefault.jpg",
            contentMode = ContentMode.YOUTUBE_MUSIC,
            mediaKind = MediaKind.VIDEO
        )

        val mergedA = MusicSearchRanker.mergeItemMetadata(songsItem, sparseAllItem)
        assertEquals(MediaKind.SONG, mergedA.mediaKind)
        assertEquals("Nothing but the Beat Ultimate", mergedA.album)
        assertEquals(246L, mergedA.durationSeconds)
        assertTrue(mergedA.thumbnailUrl.contains("googleusercontent.com"))
        assertEquals("2,7 Md lectures", mergedA.viewsText)

        val mergedB = MusicSearchRanker.mergeItemMetadata(sparseAllItem, songsItem)
        assertEquals(MediaKind.SONG, mergedB.mediaKind)
        assertEquals("Nothing but the Beat Ultimate", mergedB.album)
        assertEquals(246L, mergedB.durationSeconds)
        assertTrue(mergedB.thumbnailUrl.contains("googleusercontent.com"))
    }

    @Test
    fun searchYouTubeMusicAll_blendsSongsAndFallsBackToYouTubeEndToEnd() = runBlocking {
        val ytmAllResponse = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicCardShelfRenderer": {
                                  "onTap": {"watchEndpoint": {"videoId": "UnDjQ-qtgYU", "watchEndpointMusicSupportedConfigs": {"watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_ATV"}}}},
                                  "title": {"runs": [{"text": "Animals"}]},
                                  "subtitle": {"runs": [{"text": "Titre"}, {"text": " • "}, {"text": "Ice Nine Kills"}]}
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
        val ytmSongsResponse = """
            {
              "contents": {
                "tabbedSearchResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicShelfRenderer": {
                                  "contents": [
                                    {
                                      "musicResponsiveListItemRenderer": {
                                        "playlistItemData": {"videoId": "XkYPPUK5jos"},
                                        "flexColumns": [
                                          {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Animals"}]}}},
                                          {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Architects"}]}}}
                                        ]
                                      }
                                    }
                                  ],
                                  "continuations": [{"nextContinuationData": {"continuation": "SONGS_NEXT_TOKEN"}}]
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
        val ytWebResponse = """
            {
              "contents": {
                "twoColumnSearchResultsRenderer": {
                  "primaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "itemSectionRenderer": {
                            "contents": [
                              {
                                "videoRenderer": {
                                  "videoId": "0GVExpdmoDs",
                                  "title": {"runs": [{"text": "Maroon 5 - Animals (Lyrics)"}]},
                                  "ownerText": {"runs": [{"text": "7clouds"}]},
                                  "lengthText": {"simpleText": "3:50"}
                                }
                              },
                              {
                                "videoRenderer": {
                                  "videoId": "qpgTC9MDx1o",
                                  "title": {"runs": [{"text": "Maroon 5 - Animals"}]},
                                  "ownerText": {"runs": [{"text": "Maroon 5"}]},
                                  "lengthText": {"simpleText": "4:41"}
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body?.writeTo(buf)
            val reqBody = buf.readUtf8()
            val host = req.url.host
            val jsonResp = when {
                host == "www.youtube.com" -> ytWebResponse
                "EgWKAQIIAW" in reqBody -> ytmSongsResponse
                else -> ytmAllResponse
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(jsonResp.toResponseBody("application/json; charset=utf-8".toMediaType()))
                .build()
        }

        val http = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val client = InnertubeClient(http, testLogger())
        val page = client.searchYouTubeMusicPage(
            cleanQuery = "animals maroon 5",
            musicFilter = MusicSearchFilter.ALL,
            language = "fr",
            cleanCookie = null,
            allowYouTubeFallback = true
        )

        assertEquals("qpgTC9MDx1o", page.items.first().id)
        assertEquals(ContentMode.YOUTUBE_MUSIC, page.items.first().contentMode)
        assertFalse(page.items.any { it.id == "0GVExpdmoDs" })
        assertEquals("SONGS_NEXT_TOKEN", page.continuationToken)
    }
}
