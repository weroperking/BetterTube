package com.bettertube.app.data

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FastInnerTubeFeedEngineTest {

    @Test
    fun parseVideoItemsFromJson_parsesVideoRendererAndLockupViewModel() {
        val sampleJson =
            """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "richGridRenderer": {
                            "contents": [
                              {
                                "richItemRenderer": {
                                  "content": {
                                    "videoRenderer": {
                                      "videoId": "dQw4w9WgXcQ",
                                      "title": { "runs": [ { "text": "Classic 4K Test Video" } ] },
                                      "ownerText": { "runs": [ { "text": "BetterTube Channel" } ] },
                                      "lengthText": { "simpleText": "3:33" },
                                      "viewCountText": { "simpleText": "1.2M views" },
                                      "thumbnail": {
                                        "thumbnails": [
                                          { "url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg" },
                                          { "url": "//i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg" }
                                        ]
                                      }
                                    }
                                  }
                                }
                              },
                              {
                                "richItemRenderer": {
                                  "content": {
                                    "lockupViewModel": {
                                      "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                                      "contentId": "9bZkp7q19f0",
                                      "metadata": {
                                        "lockupMetadataViewModel": {
                                          "title": { "content": "Modern Lockup Card Video" },
                                          "metadata": {
                                            "contentMetadataViewModel": {
                                              "metadataRows": [
                                                { "metadataParts": [ { "text": { "content": "Official Artist" } } ] },
                                                { "metadataParts": [ { "text": { "content": "450K views" } } ] }
                                              ]
                                            }
                                          }
                                        }
                                      },
                                      "contentImage": {
                                        "thumbnailViewModel": {
                                          "image": {
                                            "sources": [
                                              { "url": "https://i.ytimg.com/vi/9bZkp7q19f0/hq720.jpg" }
                                            ]
                                          }
                                        }
                                      }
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

        val items = FastInnerTubeFeedEngine.parseVideoItemsFromJson(JSONObject(sampleJson), 20)
        assertEquals(2, items.size)

        assertEquals("dQw4w9WgXcQ", items[0].id)
        assertEquals("Classic 4K Test Video", items[0].title)
        assertEquals("BetterTube Channel", items[0].channelName)
        assertEquals("03:33", items[0].durationText)
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg", items[0].thumbnailUrl)
        assertEquals(1_200_000L, items[0].viewCount)

        assertEquals("9bZkp7q19f0", items[1].id)
        assertEquals("Modern Lockup Card Video", items[1].title)
        assertEquals("Official Artist", items[1].channelName)
        assertEquals(450_000L, items[1].viewCount)
    }

    @Test
    fun parseMusicSongsFromJson_parsesMusicResponsiveListItemRenderer() {
        val sampleMusic =
            """
            {
              "contents": {
                "musicShelfRenderer": {
                  "contents": [
                    {
                      "musicResponsiveListItemRenderer": {
                        "playlistItemData": { "videoId": "kJQP7kiw5Fk" },
                        "flexColumns": [
                          {
                            "musicResponsiveListItemFlexColumnRenderer": {
                              "text": { "runs": [ { "text": "Midnight Synthwave" } ] }
                            }
                          },
                          {
                            "musicResponsiveListItemFlexColumnRenderer": {
                              "text": { "runs": [ { "text": "Neon Dreams • 8.9M plays" } ] }
                            }
                          }
                        ],
                        "fixedColumns": [
                          {
                            "musicResponsiveListItemFixedColumnRenderer": {
                              "text": { "runs": [ { "text": "4:12" } ] }
                            }
                          }
                        ],
                        "thumbnail": {
                          "musicThumbnailRenderer": {
                            "thumbnail": {
                              "thumbnails": [
                                { "url": "https://lh3.googleusercontent.com/art_hq.jpg" }
                              ]
                            }
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent()

        val songs = FastInnerTubeFeedEngine.parseMusicSongsFromJson(JSONObject(sampleMusic), 10)
        assertEquals(1, songs.size)
        assertEquals("kJQP7kiw5Fk", songs[0].id)
        assertEquals("Midnight Synthwave", songs[0].title)
        assertEquals("Neon Dreams", songs[0].artistName)
        assertEquals("04:12", songs[0].durationText)
        assertTrue(songs[0].url.contains("music.youtube.com/watch?v=kJQP7kiw5Fk"))
    }
}
