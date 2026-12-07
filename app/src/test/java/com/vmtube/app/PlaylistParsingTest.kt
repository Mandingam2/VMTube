package com.vmtube.app

import com.vmtube.app.core.log.AppLogger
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
}
