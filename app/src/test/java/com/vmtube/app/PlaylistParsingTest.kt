package com.vmtube.app

import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.PlaylistDetails
import com.vmtube.app.data.network.InnertubeClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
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
}
