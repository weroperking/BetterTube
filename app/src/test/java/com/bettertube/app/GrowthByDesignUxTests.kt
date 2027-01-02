package com.bettertube.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelectable
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsToggleable
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.bettertube.app.download.Task
import com.bettertube.app.ui.components.RadioRow
import com.bettertube.app.ui.components.ToggleRow
import com.bettertube.app.ui.components.WelcomeScreen
import com.bettertube.app.ui.page.download.FormatCatalog
import com.bettertube.app.ui.page.download.QualityPickerSheet
import com.bettertube.app.ui.page.download.QualitySheetState
import com.bettertube.app.ui.page.download.QualitySheetStep
import com.bettertube.app.ui.page.download.SearchTabScreen
import com.bettertube.app.ui.page.download.SearchUiState
import com.bettertube.app.ui.page.play.DownloadingTaskStatus
import com.bettertube.app.ui.page.play.DownloadingUiItem
import com.bettertube.app.ui.page.play.LibraryMediaFilter
import com.bettertube.app.ui.page.play.PlayTabContent
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.VideoInfo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class GrowthByDesignUxTests {

    @get:Rule val composeTestRule = createComposeRule()

    private fun setSimulatedOnline(online: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val caps =
            if (online) {
                ShadowNetworkCapabilities.newInstance().also {
                    val shadow = Shadows.shadowOf(it)
                    shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    shadow.addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                }
            } else {
                ShadowNetworkCapabilities.newInstance()
            }
        Shadows.shadowOf(cm).setNetworkCapabilities(activeNetwork, caps)
    }

    @Test
    fun searchTabHero_rendersMinimalistBackdropLogoAndSearchPill() {
        var activateCount = 0
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                SearchTabScreen(
                    query = "",
                    searchState = SearchUiState.Idle,
                    clipboardBannerUrl = null,
                    onQueryChange = {},
                    onSubmitQuery = {},
                    onClearSearch = {},
                    onDismissClipboardBanner = {},
                    onAcceptClipboardBanner = {},
                    onVideoClick = {},
                    onRetrySearch = {},
                    onActivateSearch = { activateCount++ },
                    isSearchActive = false,
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("search_hero_backdrop").assertIsDisplayed()
        composeTestRule.onNodeWithTag("search_hero_mascot").assertIsDisplayed()
        composeTestRule.onNodeWithTag("search_input_field").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("search_submit_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("search_hero_sites_card").assertDoesNotExist()
        assertEquals(1, activateCount)
    }

    @Test
    fun searchTabError_whenOnlineShowsHonestErrorAndBrowserFallbackForLinks() {
        setSimulatedOnline(true)
        var retries = 0
        val browserUrls = mutableListOf<String>()

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                SearchTabScreen(
                    query = "https://example.com/watch?v=123",
                    searchState =
                        SearchUiState.Error(
                            query = "https://example.com/watch?v=123",
                            message = "Extractor timed out",
                        ),
                    clipboardBannerUrl = null,
                    onQueryChange = {},
                    onSubmitQuery = {},
                    onClearSearch = {},
                    onDismissClipboardBanner = {},
                    onAcceptClipboardBanner = {},
                    onVideoClick = {},
                    onRetrySearch = { retries++ },
                    onOpenInBrowser = { browserUrls.add(it) },
                    isSearchActive = true,
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("search_error_retry_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("search_error_browser_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("offline_retry_button").assertDoesNotExist()
        assertEquals(1, retries)
        assertEquals(listOf("https://example.com/watch?v=123"), browserUrls)
    }

    @Test
    fun searchTabError_whenOfflineShowsOfflineState() {
        setSimulatedOnline(false)
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                SearchTabScreen(
                    query = "music",
                    searchState = SearchUiState.Error(query = "music", message = "No network"),
                    clipboardBannerUrl = null,
                    onQueryChange = {},
                    onSubmitQuery = {},
                    onClearSearch = {},
                    onDismissClipboardBanner = {},
                    onAcceptClipboardBanner = {},
                    onVideoClick = {},
                    onRetrySearch = {},
                    isSearchActive = true,
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("offline_retry_button").assertIsDisplayed()
    }

    @Test
    fun playTabEmptyState_unfilteredShowsDiscoverAndRestoreActions() {
        var discoverClicks = 0

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                PlayTabContent(
                    downloadingItems = emptyList(),
                    libraryItems = emptyList(),
                    totalLibraryCount = 0,
                    activeFilter = LibraryMediaFilter.All,
                    isSearchExpanded = false,
                    searchQuery = "",
                    isMultiSelectMode = false,
                    selectedItemIds = emptySet(),
                    convertingItemId = null,
                    onDownloadingItemClick = {},
                    onFilterSelected = {},
                    onToggleSearch = {},
                    onSearchQueryChange = {},
                    onEnterMultiSelect = {},
                    onExitMultiSelect = {},
                    onToggleSelectAll = {},
                    onToggleItemSelection = {},
                    onDeleteSelected = {},
                    onDiscoverAndDownload = { discoverClicks++ },
                    onLibraryItemClick = {},
                    onLibraryItemMoreClick = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("play_empty_discover_button").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("play_empty_restore_button").assertIsDisplayed()
        assertEquals(1, discoverClicks)
    }

    @Test
    fun playTabFilteredEmptyAndFailedTask_surfaceResetCtaAndInlineError() {
        var resetClicks = 0
        val failedTask =
            Task(
                url = "https://youtube.com/watch?v=fail",
                preferences = DownloadUtil.DownloadPreferences.EMPTY,
            )

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                PlayTabContent(
                    downloadingItems =
                        listOf(
                            DownloadingUiItem(
                                task = failedTask,
                                title = "Failed Stream",
                                thumbnailUrl = null,
                                progress = 0f,
                                speedText = "Failed",
                                percentText = "0.0%",
                                status = DownloadingTaskStatus.Failed,
                                errorMessage = "Video requires sign-in",
                            )
                        ),
                    libraryItems = emptyList(),
                    totalLibraryCount = 2,
                    activeFilter = LibraryMediaFilter.MusicOnly,
                    isSearchExpanded = false,
                    searchQuery = "",
                    isMultiSelectMode = false,
                    selectedItemIds = emptySet(),
                    convertingItemId = null,
                    onDownloadingItemClick = {},
                    onFilterSelected = {},
                    onToggleSearch = {},
                    onSearchQueryChange = {},
                    onEnterMultiSelect = {},
                    onExitMultiSelect = {},
                    onToggleSelectAll = {},
                    onToggleItemSelection = {},
                    onDeleteSelected = {},
                    onResetFilters = { resetClicks++ },
                    onLibraryItemClick = {},
                    onLibraryItemMoreClick = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag("downloading_error_${failedTask.id}", useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Video requires sign-in", substring = true)
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("play_tab_list")
            .performScrollToNode(hasTestTag("play_empty_reset_filter_button"))
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag("play_empty_reset_filter_button", useUnmergedTree = true)
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, resetClicks)
    }

    @Test
    fun qualityPickerSheet_showsSubtitlesRowAndSelectedSummaryOnQuickStep() {
        val infoWithSubs =
            VideoInfo(
                id = "vid1",
                title = "Sample Documentary",
                subtitles = mapOf("en" to emptyList()),
            )
        var subtitlesClicked = 0

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                QualityPickerSheet(
                    state = QualitySheetState.Ready(url = "https://youtu.be/vid1", info = infoWithSubs),
                    currentStep = QualitySheetStep.Quick,
                    selectedOption = FormatCatalog.quickVideoOptions(infoWithSubs).first(),
                    selectedSubtitleCodes = setOf("en"),
                    onSelectOption = {},
                    onOpenMoreFormats = {},
                    onOpenSubtitles = { subtitlesClicked++ },
                    onNavigateBackInSheet = { false },
                    onToggleSubtitle = {},
                    onClearSubtitles = {},
                    onDownloadClick = {},
                    onRetryFetch = {},
                    onDismiss = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("more_formats_subtitles_row").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("quality_selected_summary").performScrollTo().assertIsDisplayed()
        assertEquals(1, subtitlesClicked)
    }

    @Test
    fun welcomeScreen_exposesOnboardingPagerTaglineAndMascotContentDescription() {
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                WelcomeScreen(onGetStarted = {})
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("welcome_onboarding_pager").assertIsDisplayed()
        composeTestRule.onNodeWithTag("welcome_footer_tagline").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("BetterTube mascot").assertExists()
    }

    @Test
    fun selectionRows_exposeSelectableAndToggleableAccessibilitySemantics() {
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                Column {
                    RadioRow(
                        title = "1080p HD",
                        selected = true,
                        onClick = {},
                        testTag = "test_radio",
                    )
                    ToggleRow(
                        title = "Wi-Fi only",
                        checked = true,
                        onCheckedChange = {},
                        testTag = "test_toggle",
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("test_radio").assertIsSelectable().assertIsSelected()
        composeTestRule.onNodeWithTag("test_toggle").assertIsToggleable()
    }
}
