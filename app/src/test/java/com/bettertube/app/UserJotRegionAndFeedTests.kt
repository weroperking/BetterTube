package com.bettertube.app

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.bettertube.app.data.FastInnerTubeFeedEngine
import com.bettertube.app.data.FeedMusicItem
import com.bettertube.app.data.FeedVideoItem
import com.bettertube.app.data.LibraryPlaylistCollage
import com.bettertube.app.data.MusicFeedContent
import com.bettertube.app.data.MusicMoodCategory
import com.bettertube.app.data.MusicSearchResult
import com.bettertube.app.data.SubscribedChannel
import com.bettertube.app.data.SubscriptionFeedContent
import com.bettertube.app.ui.components.BugReportChoiceDialog
import com.bettertube.app.ui.components.UserJotFooterLinksRow
import com.bettertube.app.ui.page.download.FeedUiState
import com.bettertube.app.ui.page.download.MusicFeedTab
import com.bettertube.app.ui.page.download.MusicSearchUiState
import com.bettertube.app.ui.page.download.SubFeedTab
import com.bettertube.app.ui.page.download.YouTubeFeedTab
import com.bettertube.app.ui.page.settings.AboutScreen
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.AccountSessionState
import com.bettertube.app.util.RegionCatalog
import com.bettertube.app.util.UpdateUtil
import com.bettertube.app.util.UserJotManager
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class UserJotRegionAndFeedTests {

    @get:Rule val composeTestRule = createComposeRule()

    @Test
    fun userJotManager_buildsProjectIdAndConditionalCompanyTraits() {
        assertEquals("cmxg9d3lo0f7r0kmwf8f9mpwk", UserJotManager.PROJECT_ID)
        assertEquals("https://bettertube.userjot.com/feedback", UserJotManager.FEEDBACK_URL)
        assertEquals("https://bettertube.userjot.com/roadmap", UserJotManager.ROADMAP_URL)
        assertEquals("https://bettertube.userjot.com/updates", UserJotManager.UPDATES_URL)

        val accountWithCompany =
            AccountSessionState(
                isSignedIn = true,
                displayName = "Alex Tester",
                avatarUrl = "https://yt3.ggpht.com/avatar.jpg",
                companyId = "comp_42",
                companyName = "BetterTube Labs",
                plan = "pro",
                monthlySpend = 19.99,
                isTrialing = true,
            )
        val withCompany = UserJotManager.buildIdentifyPayload(accountWithCompany)
        val userTraits = withCompany.getJSONObject("user").getJSONObject("traits")
        assertEquals("pro", userTraits.getString("plan"))
        assertEquals(19.99, userTraits.getDouble("monthlySpend"), 0.001)
        assertTrue(userTraits.getBoolean("isTrialing"))

        assertTrue(withCompany.has("company"))
        val companyObj = withCompany.getJSONObject("company")
        assertEquals("comp_42", companyObj.getString("id"))
        assertEquals("BetterTube Labs", companyObj.getString("name"))
        val companyTraits = companyObj.getJSONObject("traits")
        assertEquals("pro", companyTraits.getString("plan"))
        assertEquals(19.99, companyTraits.getDouble("monthlySpend"), 0.001)
        assertTrue(companyTraits.getBoolean("isTrialing"))

        val personalAccount = accountWithCompany.copy(companyId = null, companyName = null, plan = "free", monthlySpend = 0.0, isTrialing = false)
        val withoutCompany = UserJotManager.buildIdentifyPayload(personalAccount)
        assertFalse(withoutCompany.has("company"))
        val personalTraits = withoutCompany.getJSONObject("user").getJSONObject("traits")
        assertEquals("free", personalTraits.getString("plan"))
        assertFalse(personalTraits.getBoolean("isTrialing"))

        val html = UserJotManager.buildWidgetHtml(accountWithCompany)
        assertTrue(html.contains("cmxg9d3lo0f7r0kmwf8f9mpwk"))
        assertTrue(html.contains("window.uj('identify'"))
    }

    @Test
    fun bugReportChoiceDialog_andUserJotFooterLinks_routeCorrectly() {
        var userJotClicks = 0
        var githubClicks = 0
        var feedbackClicks = 0
        var roadmapClicks = 0
        var updatesClicks = 0

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                UserJotFooterLinksRow(
                    onOpenFeedback = { feedbackClicks++ },
                    onOpenRoadmap = { roadmapClicks++ },
                    onOpenUpdates = { updatesClicks++ },
                )
                BugReportChoiceDialog(
                    onDismiss = {},
                    onSelectUserJot = { userJotClicks++ },
                    onSelectGitHub = { githubClicks++ },
                )
            }
        }

        composeTestRule.onNodeWithTag("userjot_link_feedback").performClick()
        composeTestRule.onNodeWithTag("userjot_link_roadmap").performClick()
        composeTestRule.onNodeWithTag("userjot_link_updates").performClick()
        assertEquals(1, feedbackClicks)
        assertEquals(1, roadmapClicks)
        assertEquals(1, updatesClicks)

        composeTestRule.onNodeWithTag("bug_report_userjot_option").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("bug_report_github_option").assertIsDisplayed().performClick()
        assertEquals(1, userJotClicks)
        assertEquals(1, githubClicks)
    }

    @Test
    fun aboutScreen_footerShowsFeedbackRoadmapAndUpdatesLinks() {
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                AboutScreen(
                    updateCheckResult = UpdateUtil.UpdateCheckResult.UpToDate("1.2.3"),
                    ytDlpVersion = "2026.04.01",
                    isUpdatingYtDlp = false,
                    onCheckForUpdates = {},
                    onUpdateYtDlp = {},
                    onOpenPolicies = {},
                    onOpenCredits = {},
                    onNavigateBack = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("userjot_link_feedback").assertExists()
        composeTestRule.onNodeWithTag("userjot_link_roadmap").assertExists()
        composeTestRule.onNodeWithTag("userjot_link_updates").assertExists()
    }

    @Test
    fun youtubeFeedTab_separatesOnlineErrorFromOfflineState() {
        var ytRetryCount = 0
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                YouTubeFeedTab(
                    state = FeedUiState.Error("HTTP 503 upstream"),
                    isOnline = true,
                    onEnsureLoaded = {},
                    onRetry = { ytRetryCount++ },
                    onVideoClick = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("youtube_error_retry_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("offline_retry_button").assertDoesNotExist()
        assertEquals(1, ytRetryCount)
    }

    @Test
    fun musicFeedTab_separatesOnlineErrorFromOfflineState() {
        var musicRetryCount = 0
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                MusicFeedTab(
                    state = FeedUiState.Error("Music browse timed out"),
                    mixesExpanded = false,
                    isOnline = true,
                    activeRegionLabel = "Egypt (EG)",
                    onEnsureLoaded = {},
                    onRetry = { musicRetryCount++ },
                    onToggleMixes = {},
                    onSongClick = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("music_error_retry_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("offline_retry_button").assertDoesNotExist()
        assertEquals(1, musicRetryCount)
    }

    @Test
    fun musicFeedTab_displaysRegionPillSearchMoodChipsAndTrendingEvenWithLibrary() {
        var regionClicks = 0
        var selectedMood: MusicMoodCategory? = null
        var submittedQuery = ""

        val content =
            MusicFeedContent(
                songMixes =
                    listOf(
                        FeedMusicItem("m1", "Quick Pick Song", "Artist A", "1M plays", null, "https://music.youtube.com/watch?v=m1", "3:20"),
                    ),
                libraryPlaylists =
                    listOf(
                        LibraryPlaylistCollage("pl1", "Saved Mix", "https://music.youtube.com/playlist?list=PL1", emptyList()),
                    ),
                trendingSongs =
                    listOf(
                        FeedMusicItem("t1", "Regional Hit Song", "Star Singer", "12M plays", null, "https://music.youtube.com/watch?v=t1", "2:55"),
                    ),
                newReleases =
                    listOf(
                        LibraryPlaylistCollage("rel1", "Friday Album", "https://music.youtube.com/playlist?list=PLREL", emptyList()),
                    ),
                charts =
                    listOf(
                        FeedMusicItem("c1", "Chart Topper #1", "Top Artist", "25M plays", null, "https://music.youtube.com/watch?v=c1", "3:05"),
                    ),
                moods =
                    listOf(
                        MusicMoodCategory("chill", "Chill", "chill music mix"),
                        MusicMoodCategory("workout", "Workout", "workout hits"),
                    ),
                regionCode = "EG",
                regionDisplayName = "Egypt",
            )

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                MusicFeedTab(
                    state = FeedUiState.Success(content),
                    mixesExpanded = false,
                    isOnline = true,
                    activeRegionLabel = "Egypt (EG)",
                    onEnsureLoaded = {},
                    onRetry = {},
                    onToggleMixes = {},
                    onSongClick = {},
                    onMusicQueryChanged = { submittedQuery = it },
                    onSubmitMusicSearch = {},
                    onSelectMood = { selectedMood = it },
                    onOpenRegionSettings = { regionClicks++ },
                )
            }
        }

        composeTestRule.onNodeWithTag("music_search_input").assertIsDisplayed().performTextInput("synthwave")
        assertEquals("synthwave", submittedQuery)

        composeTestRule.onNodeWithTag("music_region_chip").assertIsDisplayed().performClick()
        assertEquals(1, regionClicks)

        composeTestRule.onNodeWithTag("music_mood_chill").assertIsDisplayed().performClick()
        assertEquals("chill", selectedMood?.id)

        composeTestRule.onNodeWithTag("music_release_card_rel1").assertExists()
        composeTestRule.onNodeWithTag("music_feed_list").performScrollToNode(hasTestTag("music_library_row"))
        composeTestRule.onNodeWithTag("music_library_card_pl1").assertExists()
        composeTestRule.onNodeWithTag("music_feed_list").performScrollToNode(hasTestTag("music_chart_row_c1"))
        composeTestRule.onNodeWithTag("music_chart_row_c1").assertExists()
        composeTestRule.onNodeWithTag("music_feed_list").performScrollToNode(hasTestTag("music_trending_row_t1"))
        composeTestRule.onNodeWithTag("music_trending_row_t1").assertExists()
    }

    @Test
    fun musicFeedTab_rendersSearchResultsAndRegionCatalogHasExpectedRegions() {
        assertNotNull(RegionCatalog.findByCode("EG"))
        assertNotNull(RegionCatalog.findByCode("US"))
        assertNotNull(RegionCatalog.findByCode("JP"))
        assertEquals("Egypt", RegionCatalog.findByCode("EG")?.fallbackName)

        val searchResult =
            MusicSearchResult(
                query = "Cairokee",
                songs =
                    listOf(
                        FeedMusicItem("s1", "Samurai", "Cairokee", "4.2M plays", null, "https://music.youtube.com/watch?v=s1", "3:45"),
                    ),
                albumsAndPlaylists =
                    listOf(
                        LibraryPlaylistCollage("alb1", "Roma", "https://music.youtube.com/playlist?list=OLAK", emptyList()),
                    ),
            )
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                MusicFeedTab(
                    state = FeedUiState.Loading,
                    mixesExpanded = false,
                    isOnline = true,
                    musicSearchQuery = "Cairokee",
                    musicSearchState = MusicSearchUiState.Results(searchResult),
                    activeRegionLabel = "Egypt (EG)",
                    onEnsureLoaded = {},
                    onRetry = {},
                    onToggleMixes = {},
                    onSongClick = {},
                )
            }
        }

        composeTestRule.onNodeWithTag("music_search_results_list").assertIsDisplayed()
        composeTestRule.onNodeWithTag("music_search_album_alb1").assertExists()
        composeTestRule
            .onNodeWithTag("music_search_results_list")
            .performScrollToNode(hasTestTag("music_search_song_s1"))
        composeTestRule.onNodeWithTag("music_search_song_s1").assertExists()
    }

    @Test
    fun fastInnerTubeFeedEngine_extractsChannelAvatarsForYouTubeAndSubFeeds() {
        val ytWithAvatarsJson =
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
                                      "title": { "runs": [ { "text": "Avatar Test Video" } ] },
                                      "ownerText": {
                                        "runs": [
                                          {
                                            "text": "Avatar Channel",
                                            "navigationEndpoint": { "browseEndpoint": { "browseId": "UC123" } }
                                          }
                                        ]
                                      },
                                      "channelThumbnailSupportedRenderers": {
                                        "channelThumbnailWithLinkRenderer": {
                                          "thumbnail": {
                                            "thumbnails": [ { "url": "//yt3.ggpht.com/ch_avatar_1.jpg" } ]
                                          }
                                        }
                                      },
                                      "lengthText": { "simpleText": "5:00" },
                                      "thumbnail": { "thumbnails": [ { "url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg" } ] }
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
                                          "title": { "content": "Lockup Avatar Video" },
                                          "image": {
                                            "decoratedAvatarViewModel": {
                                              "avatar": {
                                                "avatarViewModel": {
                                                  "image": {
                                                    "sources": [ { "url": "https://yt3.ggpht.com/ch_avatar_2.jpg" } ]
                                                  }
                                                }
                                              }
                                            }
                                          },
                                          "metadata": {
                                            "contentMetadataViewModel": {
                                              "metadataRows": [
                                                { "metadataParts": [ { "text": { "content": "Lockup Creator" } } ] }
                                              ]
                                            }
                                          }
                                        }
                                      },
                                      "contentImage": {
                                        "thumbnailViewModel": {
                                          "image": { "sources": [ { "url": "https://i.ytimg.com/vi/9bZkp7q19f0/hq720.jpg" } ] }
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

        val items = FastInnerTubeFeedEngine.parseVideoItemsFromJson(JSONObject(ytWithAvatarsJson), 10)
        assertEquals(2, items.size)
        assertEquals("https://yt3.ggpht.com/ch_avatar_1.jpg", items[0].channelAvatarUrl)
        assertEquals("UC123", items[0].channelId)
        assertEquals("https://yt3.ggpht.com/ch_avatar_2.jpg", items[1].channelAvatarUrl)

        val subContent =
            SubscriptionFeedContent(
                channels = listOf(SubscribedChannel("UC123", "Avatar Channel", "https://yt3.ggpht.com/ch_avatar_1.jpg")),
                videos =
                    listOf(
                        FeedVideoItem(
                            id = "dQw4w9WgXcQ",
                            title = "Sub Video Title",
                            channelName = "Avatar Channel",
                            durationSeconds = 300,
                            durationText = "05:00",
                            thumbnailUrl = null,
                            url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                            viewCount = 1000L,
                            channelAvatarUrl = "https://yt3.ggpht.com/ch_avatar_1.jpg",
                            channelId = "UC123",
                        )
                    ),
                requiresSignIn = false,
            )

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                SubFeedTab(
                    state = FeedUiState.Success(subContent),
                    isOnline = true,
                    onEnsureLoaded = {},
                    onRetry = {},
                    onVideoClick = {},
                )
            }
        }
        composeTestRule.onNodeWithTag("sub_channel_UC123").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sub_video_dQw4w9WgXcQ").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sub Video Title").assertIsDisplayed()
    }
}
