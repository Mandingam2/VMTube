package com.vmtube.app

import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.MusicSearchFilter
import com.vmtube.app.core.model.PlaylistDetails
import com.vmtube.app.data.network.InnertubeClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlaylistParsingTest {

    @Test
    fun parsesModernLockupCollectionThumbnailAndYtmListPlaylists() {
        val sampleJson = """
            {
              "contents": [
                {
                  "lockupViewModel": {
                    "contentType": "LOCKUP_CONTENT_TYPE_PLAYLIST",
                    "contentId": "PL1234567890",
                    "contentImage": {
                      "collectionThumbnailViewModel": {
                        "primaryThumbnail": {
                          "thumbnailViewModel": {
                            "image": {
                              "sources": [
                                {"url": "https://i.ytimg.com/vi/BnnbP7pCIvQ/hqdefault.jpg?sqp=-oaymwEbCKgBEF5", "width": 168, "height": 94}
                              ]
                            }
                          }
                        }
                      }
                    },
                    "metadata": {
                      "lockupMetadataViewModel": {
                        "title": {"content": "Ma Playlist Anime"},
                        "metadata": {
                          "contentMetadataViewModel": {
                            "metadataRows": [
                              {"metadataParts": [{"text": {"content": "Privée"}}, {"text": {"content": "24 vidéos"}}]}
                            ]
                          }
                        }
                      }
                    }
                  }
                },
                {
                  "musicResponsiveListItemRenderer": {
                    "navigationEndpoint": {
                      "browseEndpoint": {
                        "browseId": "VLPLMusic999",
                        "browseEndpointContextSupportedConfigs": {
                          "browseEndpointContextMusicConfig": {
                            "pageType": "MUSIC_PAGE_TYPE_PLAYLIST"
                          }
                        }
                      }
                    },
                    "thumbnail": {
                      "musicThumbnailRenderer": {
                        "thumbnail": {
                          "thumbnails": [
                            {"url": "https://lh3.googleusercontent.com/plart=w120-h120-l90-rj", "width": 120, "height": 120}
                          ]
                        }
                      }
                    },
                    "flexColumns": [
                      {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Electro Chill"}]}}},
                      {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "42 titres"}]}}}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val tempDir = File(System.getProperty("java.io.tmpdir"), "vmtube_test_logs")
        val client = InnertubeClient(OkHttpClient(), AppLogger(tempDir))
        val root = Json.parseToJsonElement(sampleJson).jsonObject
        val out = linkedMapOf<String, PlaylistDetails>()

        client.collectPlaylistsFromRoot(root, out)

        assertEquals(2, out.size)
        val anime = out["PL1234567890"]!!
        assertEquals("Ma Playlist Anime", anime.title)
        assertEquals("https://i.ytimg.com/vi/BnnbP7pCIvQ/hqdefault.jpg", anime.thumbnailUrl)
        assertTrue(anime.author.contains("24 vidéos"))

        val musicPl = out["PLMusic999"]!!
        assertEquals("Electro Chill", musicPl.title)
        assertEquals("https://lh3.googleusercontent.com/plart=w544-h544-l90-rj", musicPl.thumbnailUrl)
    }

    @Test
    fun collectMusicPanelEntries_prefersAtvSongOverOmvVideoAndDeduplicatesCounterparts() {
        val panelJson = """
            {
              "contents": [
                {
                  "playlistPanelVideoWrapperRenderer": {
                    "primaryRenderer": {
                      "playlistPanelVideoRenderer": {
                        "videoId": "seed_vid_omv",
                        "title": {"runs": [{"text": "Seed Track MV"}]},
                        "shortBylineText": {"runs": [{"text": "Artist Zero"}]},
                        "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/seed_vid_omv/hqdefault.jpg", "width": 480, "height": 360}]},
                        "navigationEndpoint": {
                          "watchEndpoint": {
                            "videoId": "seed_vid_omv",
                            "watchEndpointMusicSupportedConfigs": {
                              "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_OMV"}
                            }
                          }
                        }
                      }
                    },
                    "counterpart": [
                      {
                        "counterpartRenderer": {
                          "playlistPanelVideoRenderer": {
                            "videoId": "seed_song_atv",
                            "title": {"runs": [{"text": "Seed Track"}]},
                            "shortBylineText": {"runs": [{"text": "Artist Zero"}]},
                            "thumbnail": {"thumbnails": [{"url": "https://lh3.googleusercontent.com/seed=w120-h120-l90-rj", "width": 120, "height": 120}]},
                            "navigationEndpoint": {
                              "watchEndpoint": {
                                "videoId": "seed_song_atv",
                                "watchEndpointMusicSupportedConfigs": {
                                  "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_ATV"}
                                }
                              }
                            }
                          }
                        }
                      }
                    ]
                  }
                },
                {
                  "playlistPanelVideoWrapperRenderer": {
                    "primaryRenderer": {
                      "playlistPanelVideoRenderer": {
                        "videoId": "mv_track_1",
                        "title": {"runs": [{"text": "Idol (Official MV)"}]},
                        "shortBylineText": {"runs": [{"text": "YOASOBI"}]},
                        "lengthText": {"runs": [{"text": "3:45"}]},
                        "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/mv_track_1/hqdefault.jpg", "width": 480, "height": 360}]},
                        "navigationEndpoint": {
                          "watchEndpoint": {
                            "videoId": "mv_track_1",
                            "watchEndpointMusicSupportedConfigs": {
                              "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_OMV"}
                            }
                          }
                        }
                      }
                    },
                    "counterpart": [
                      {
                        "counterpartRenderer": {
                          "playlistPanelVideoRenderer": {
                            "videoId": "atv_track_1",
                            "title": {"runs": [{"text": "Idol"}]},
                            "shortBylineText": {"runs": [{"text": "YOASOBI"}]},
                            "longBylineText": {
                              "runs": [
                                {"text": "YOASOBI"},
                                {"text": " • "},
                                {
                                  "text": "THE BOOK 3",
                                  "navigationEndpoint": {
                                    "browseEndpoint": {
                                      "browseEndpointContextSupportedConfigs": {
                                        "browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ALBUM"}
                                      }
                                    }
                                  }
                                }
                              ]
                            },
                            "lengthText": {"runs": [{"text": "3:33"}]},
                            "thumbnail": {"thumbnails": [{"url": "https://lh3.googleusercontent.com/idolart=w120-h120-l90-rj", "width": 120, "height": 120}]},
                            "navigationEndpoint": {
                              "watchEndpoint": {
                                "videoId": "atv_track_1",
                                "watchEndpointMusicSupportedConfigs": {
                                  "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_ATV"}
                                }
                              }
                            }
                          }
                        }
                      }
                    ]
                  }
                },
                {
                  "playlistPanelVideoWrapperRenderer": {
                    "primaryRenderer": {
                      "playlistPanelVideoRenderer": {
                        "videoId": "atv_track_2",
                        "title": {"runs": [{"text": "Bokurano"}]},
                        "shortBylineText": {"runs": [{"text": "Eve"}]},
                        "lengthText": {"runs": [{"text": "3:36"}]},
                        "thumbnail": {"thumbnails": [{"url": "https://lh3.googleusercontent.com/bokurano=w120-h120-l90-rj", "width": 120, "height": 120}]},
                        "navigationEndpoint": {
                          "watchEndpoint": {
                            "videoId": "atv_track_2",
                            "watchEndpointMusicSupportedConfigs": {
                              "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_ATV"}
                            }
                          }
                        }
                      }
                    },
                    "counterpart": [
                      {
                        "counterpartRenderer": {
                          "playlistPanelVideoRenderer": {
                            "videoId": "mv_track_2",
                            "title": {"runs": [{"text": "Bokurano MV"}]},
                            "shortBylineText": {"runs": [{"text": "Eve"}]},
                            "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/mv_track_2/hqdefault.jpg", "width": 480, "height": 360}]},
                            "navigationEndpoint": {
                              "watchEndpoint": {
                                "videoId": "mv_track_2",
                                "watchEndpointMusicSupportedConfigs": {
                                  "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_OMV"}
                                }
                              }
                            }
                          }
                        }
                      }
                    ]
                  }
                },
                {
                  "playlistPanelVideoRenderer": {
                    "videoId": "standalone_mv_3",
                    "title": {"runs": [{"text": "Standalone Clip"}]},
                    "shortBylineText": {"runs": [{"text": "Creator"}]},
                    "lengthText": {"runs": [{"text": "4:02"}]},
                    "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/standalone_mv_3/hqdefault.jpg", "width": 480, "height": 360}]},
                    "navigationEndpoint": {
                      "watchEndpoint": {
                        "videoId": "standalone_mv_3",
                        "watchEndpointMusicSupportedConfigs": {
                          "watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_OMV"}
                        }
                      }
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val tempDir = File(System.getProperty("java.io.tmpdir"), "vmtube_test_logs")
        val client = InnertubeClient(OkHttpClient(), AppLogger(tempDir))
        val root = Json.parseToJsonElement(panelJson).jsonObject
        val out = mutableListOf<MediaItem>()
        val seen = hashSetOf("seed_vid_omv")

        client.collectMusicPanelEntries(root, out, seen)

        // Seed counterpart pair must be skipped; remaining 3 entries should emit once each
        assertEquals(3, out.size)

        val idol = out[0]
        assertEquals("atv_track_1", idol.id)
        assertEquals(MediaKind.SONG, idol.mediaKind)
        assertEquals("Idol", idol.title)
        assertEquals("THE BOOK 3", idol.album)
        assertEquals("https://lh3.googleusercontent.com/idolart=w544-h544-l90-rj", idol.thumbnailUrl)
        assertEquals("atv_track_1", idol.counterpartAudioId)
        assertEquals("mv_track_1", idol.counterpartVideoId)

        val bokurano = out[1]
        assertEquals("atv_track_2", bokurano.id)
        assertEquals(MediaKind.SONG, bokurano.mediaKind)
        assertEquals("atv_track_2", bokurano.counterpartAudioId)
        assertEquals("mv_track_2", bokurano.counterpartVideoId)

        val standaloneMv = out[2]
        assertEquals("standalone_mv_3", standaloneMv.id)
        assertEquals(MediaKind.VIDEO, standaloneMv.mediaKind)
        assertEquals(null, standaloneMv.counterpartAudioId)
        assertEquals("standalone_mv_3", standaloneMv.counterpartVideoId)
    }

    @Test
    fun parseHomeResponsePage_detectsYouTubeMixesPodcastsPlaylistsAndBottomContinuationToken() {
        val homeJson = """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "richGridRenderer": {
                            "header": {
                              "feedFilterChipBarRenderer": {
                                "contents": [
                                  {
                                    "chipCloudChipRenderer": {
                                      "text": {"runs": [{"text": "All"}]},
                                      "navigationEndpoint": {
                                        "continuationCommand": {
                                          "token": "HEADER_CHIP_SHOULD_BE_IGNORED"
                                        }
                                      }
                                    }
                                  }
                                ]
                              }
                            },
                            "contents": [
                              {
                                "richItemRenderer": {
                                  "content": {
                                    "lockupViewModel": {
                                      "contentType": "LOCKUP_CONTENT_TYPE_MIX",
                                      "contentId": "RDMMabc1234567890",
                                      "metadata": {
                                        "lockupMetadataViewModel": {
                                          "title": {"content": "Mon Mix"},
                                          "metadata": {"contentMetadataViewModel": {"metadataRows": [{"metadataParts": [{"text": {"content": "YouTube"}}]}]}}
                                        }
                                      },
                                      "rendererContext": {
                                        "commandContext": {
                                          "onTap": {
                                            "innertubeCommand": {
                                              "watchEndpoint": {
                                                "videoId": "dQw4w9WgXcQ",
                                                "playlistId": "RDMMabc1234567890"
                                              }
                                            }
                                          }
                                        }
                                      }
                                    }
                                  }
                                }
                              },
                              {
                                "richItemRenderer": {
                                  "content": {
                                    "lockupViewModel": {
                                      "contentType": "LOCKUP_CONTENT_TYPE_PODCAST",
                                      "contentId": "PLPod123456789012",
                                      "metadata": {
                                        "lockupMetadataViewModel": {
                                          "title": {"content": "Tech Podcast"}
                                        }
                                      }
                                    }
                                  }
                                }
                              },
                              {
                                "richItemRenderer": {
                                  "content": {
                                    "radioRenderer": {
                                      "playlistId": "RD_radio_123456",
                                      "title": {"simpleText": "Radio Mix"},
                                      "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/seedVid99999/hqdefault.jpg"}]},
                                      "navigationEndpoint": {
                                        "watchEndpoint": {
                                          "videoId": "seedVid99999",
                                          "playlistId": "RD_radio_123456"
                                        }
                                      }
                                    }
                                  }
                                }
                              },
                              {
                                "richItemRenderer": {
                                  "content": {
                                    "playlistRenderer": {
                                      "playlistId": "PLEVgQsTBmqy91U5wXbxgYkEa4KysOJmLU",
                                      "title": {"simpleText": "Classic Playlist"},
                                      "longBylineText": {"runs": [{"text": "Creator"}]},
                                      "thumbnails": [{"thumbnails": [{"url": "https://i.ytimg.com/vi/vidA1234567/hqdefault.jpg"}]}]
                                    }
                                  }
                                }
                              },
                              {
                                "continuationItemRenderer": {
                                  "continuationEndpoint": {
                                    "continuationCommand": {
                                      "token": "HOME_BOTTOM_TOKEN_123"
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

        val tempDir = File(System.getProperty("java.io.tmpdir"), "vmtube_test_logs")
        val client = InnertubeClient(OkHttpClient(), AppLogger(tempDir))
        val root = Json.parseToJsonElement(homeJson).jsonObject

        val page = client.parseHomeResponsePage(root, ContentMode.YOUTUBE)
        assertEquals("HOME_BOTTOM_TOKEN_123", page.continuationToken)
        assertEquals(1, page.shelves.size)

        val items = page.shelves[0].items
        assertEquals(4, items.size)
        assertTrue(items.all { it.isPlaylist })
        assertEquals("RDMMabc1234567890", items[0].playlistId)
        assertEquals("PLPod123456789012", items[1].playlistId)
        assertEquals("RD_radio_123456", items[2].playlistId)
        assertEquals("PLEVgQsTBmqy91U5wXbxgYkEa4KysOJmLU", items[3].playlistId)
    }

    @Test
    fun parseSearchResponsePage_parsesYouTubePlaylistsAndYtmCommunityPlaylistsWithTokens() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "vmtube_test_logs")
        val client = InnertubeClient(OkHttpClient(), AppLogger(tempDir))

        val ytSearchJson = """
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
                                "lockupViewModel": {
                                  "contentType": "LOCKUP_CONTENT_TYPE_PLAYLIST",
                                  "contentId": "PLSearchYt12345678",
                                  "metadata": {
                                    "lockupMetadataViewModel": {
                                      "title": {"content": "Lofi Chill Playlist"}
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        },
                        {
                          "continuationItemRenderer": {
                            "continuationEndpoint": {
                              "continuationCommand": {
                                "token": "YT_SEARCH_NEXT_456"
                              }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val ytPage = client.parseSearchResponsePage(
            root = Json.parseToJsonElement(ytSearchJson).jsonObject,
            mode = ContentMode.YOUTUBE,
            musicFilter = MusicSearchFilter.PLAYLISTS,
            query = "lofi"
        )
        assertEquals("YT_SEARCH_NEXT_456", ytPage.continuationToken)
        assertEquals(1, ytPage.items.size)
        assertTrue(ytPage.items[0].isPlaylist)
        assertEquals("PLSearchYt12345678", ytPage.items[0].playlistId)

        val ytmSearchJson = """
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
                                        "thumbnail": {
                                          "musicThumbnailRenderer": {
                                            "thumbnail": {
                                              "thumbnails": [{"url": "https://lh3.googleusercontent.com/comm_pl=w120-h120-l90-rj"}]
                                            }
                                          }
                                        },
                                        "navigationEndpoint": {
                                          "browseEndpoint": {
                                            "browseId": "VLPLmusic_comm_123",
                                            "browseEndpointContextSupportedConfigs": {
                                              "browseEndpointContextMusicConfig": {
                                                "pageType": "MUSIC_PAGE_TYPE_PLAYLIST"
                                              }
                                            }
                                          }
                                        },
                                        "flexColumns": [
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": {"runs": [{"text": "Community Anime Mix"}]}
                                            }
                                          },
                                          {
                                            "musicResponsiveListItemFlexColumnRenderer": {
                                              "text": {"runs": [{"text": "CuratorName"}, {"text": " • "}, {"text": "50 titres"}]}
                                            }
                                          }
                                        ]
                                      }
                                    }
                                  ],
                                  "continuations": [
                                    {
                                      "nextContinuationData": {
                                        "continuation": "YTM_SEARCH_NEXT_789"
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

        val ytmPage = client.parseSearchResponsePage(
            root = Json.parseToJsonElement(ytmSearchJson).jsonObject,
            mode = ContentMode.YOUTUBE_MUSIC,
            musicFilter = MusicSearchFilter.PLAYLISTS,
            query = "anime"
        )
        assertEquals("YTM_SEARCH_NEXT_789", ytmPage.continuationToken)
        assertEquals(1, ytmPage.items.size)
        assertTrue(ytmPage.items[0].isPlaylist)
        assertEquals("PLmusic_comm_123", ytmPage.items[0].playlistId)
        assertEquals("Community Anime Mix", ytmPage.items[0].title)
    }

    @Test
    fun parseSearchResponsePage_ignoresNonContinuationOnResponseReceivedCommandsOnInitialSearch() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "vmtube_test_logs")
        val client = InnertubeClient(OkHttpClient(), AppLogger(tempDir))

        val initialJson = """
            {
              "onResponseReceivedCommands": [
                {
                  "clickTrackingParams": "abc",
                  "openPopupAction": {}
                }
              ],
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
                                  "videoId": "k8otG7pjZ50",
                                  "title": {"runs": [{"text": "Ninjaxx et Nino Video"}]},
                                  "ownerText": {"runs": [{"text": "Ninjaxx"}]},
                                  "lengthText": {"simpleText": "12:34"},
                                  "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/k8otG7pjZ50/hqdefault.jpg"}]}
                                }
                              },
                              {
                                "lockupViewModel": {
                                  "contentType": "LOCKUP_CONTENT_TYPE_PLAYLIST",
                                  "contentId": "PLIAHZC1mRVa2D3dIDLJ9_toKyXqImrKx8",
                                  "metadata": {
                                    "lockupMetadataViewModel": {
                                      "title": {"content": "Ninjaxx et Nino"}
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        },
                        {
                          "continuationItemRenderer": {
                            "continuationEndpoint": {
                              "continuationCommand": {
                                "token": "YT_MULTIWORD_NEXT_123"
                              }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val root = Json.parseToJsonElement(initialJson).jsonObject
        val allPage = client.parseSearchResponsePage(
            root = root,
            mode = ContentMode.YOUTUBE,
            musicFilter = MusicSearchFilter.ALL,
            query = "ninjaxx et ninho",
            isContinuation = false
        )
        assertEquals(2, allPage.items.size)
        assertEquals("k8otG7pjZ50", allPage.items[0].id)
        assertFalse(allPage.items[0].isPlaylist)
        assertEquals("PLIAHZC1mRVa2D3dIDLJ9_toKyXqImrKx8", allPage.items[1].playlistId)
        assertTrue(allPage.items[1].isPlaylist)
        assertEquals("YT_MULTIWORD_NEXT_123", allPage.continuationToken)

        val plPage = client.parseSearchResponsePage(
            root = root,
            mode = ContentMode.YOUTUBE,
            musicFilter = MusicSearchFilter.PLAYLISTS,
            query = "ninjaxx et ninho",
            isContinuation = false
        )
        assertEquals(1, plPage.items.size)
        assertEquals("PLIAHZC1mRVa2D3dIDLJ9_toKyXqImrKx8", plPage.items[0].playlistId)
        assertEquals("YT_MULTIWORD_NEXT_123", plPage.continuationToken)
    }

    @Test
    fun parseSearchResponsePage_extractsContinuationItemsWhenIsContinuationTrue() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "vmtube_test_logs")
        val client = InnertubeClient(OkHttpClient(), AppLogger(tempDir))

        val contJson = """
            {
              "onResponseReceivedCommands": [
                {
                  "appendContinuationItemsAction": {
                    "continuationItems": [
                      {
                        "itemSectionRenderer": {
                          "contents": [
                            {
                              "videoRenderer": {
                                "videoId": "rkI1Awk9-1A",
                                "title": {"runs": [{"text": "Continuation Video"}]},
                                "ownerText": {"runs": [{"text": "Ninjaxx"}]},
                                "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/rkI1Awk9-1A/hqdefault.jpg"}]}
                              }
                            }
                          ]
                        }
                      },
                      {
                        "continuationItemRenderer": {
                          "continuationEndpoint": {
                            "continuationCommand": {
                              "token": "YT_CONT_PAGE_2"
                            }
                          }
                        }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val contPage = client.parseSearchResponsePage(
            root = Json.parseToJsonElement(contJson).jsonObject,
            mode = ContentMode.YOUTUBE,
            musicFilter = MusicSearchFilter.ALL,
            isContinuation = true
        )
        assertEquals(1, contPage.items.size)
        assertEquals("rkI1Awk9-1A", contPage.items[0].id)
        assertEquals("YT_CONT_PAGE_2", contPage.continuationToken)
    }

    @Test
    fun searchSuggestionsParsers_parseYouTubeAndYouTubeMusicSuggestionsCleanly() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "vmtube_test_logs")
        val client = InnertubeClient(OkHttpClient(), AppLogger(tempDir))

        val ytSuggest = client.parseYouTubeSuggestResponse(
            """["musique été",["musique été","musique été 2026","Musique Été",""],[],{}]"""
        )
        assertEquals(listOf("musique été", "musique été 2026"), ytSuggest)

        val ytmRoot = Json.parseToJsonElement(
            """
            {
              "contents": [
                {
                  "searchSuggestionsSectionRenderer": {
                    "contents": [
                      {
                        "historySuggestionRenderer": {
                          "suggestion": {"runs": [{"text": "ninho"}]},
                          "navigationEndpoint": {"searchEndpoint": {"query": "ninho"}}
                        }
                      },
                      {
                        "searchSuggestionRenderer": {
                          "suggestion": {"runs": [{"text": "Ninho"}]},
                          "navigationEndpoint": {"searchEndpoint": {"query": "Ninho"}}
                        }
                      },
                      {
                        "searchSuggestionRenderer": {
                          "suggestion": {"runs": [{"text": "ninho la vie qu'on mène"}]},
                          "navigationEndpoint": {"searchEndpoint": {"query": "ninho la vie qu'on mène"}}
                        }
                      }
                    ]
                  }
                }
              ]
            }
            """.trimIndent()
        ).jsonObject

        val ytmSuggest = client.parseYouTubeMusicSuggestionsResponse(ytmRoot)
        assertEquals(listOf("ninho", "ninho la vie qu'on mène"), ytmSuggest)
    }
}
