package com.bettertube.app

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import com.bettertube.app.ui.components.OtaUpdateScreen
import com.bettertube.app.ui.components.WelcomeScreen
import com.bettertube.app.ui.page.settings.AboutScreen
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.UpdateHighlightCategory
import com.bettertube.app.util.UpdateNotesFormatter
import com.bettertube.app.util.UpdateUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class WelcomeAndUpdateScreenTests {

    @get:Rule val composeTestRule = createComposeRule()

    @Test
    fun updateNotesFormatter_stripsGitHubCommitClutterAndPreservesPillLink() {
        val release =
            UpdateUtil.Release(
                htmlUrl = "https://github.com/weroperking/BetterTube-sync/releases/tag/v1.2.4",
                tagName = "v1.2.4",
                targetCommitish = "9f8e7d6c5b4a",
                name = "v1.2.4",
                body =
                    """
                    ## What's Changed
                    * feat(yt): playlists and albums now download in ordered sequence by @weroperking in https://github.com/weroperking/BetterTube-sync/pull/42
                    * [a1b2c3d] fix: faster audio track switching for music & multi-language streams (a1b2c3d)
                    * [998877a] add native extraction support for Twitch and Kick
                    **Full Changelog**: https://github.com/weroperking/BetterTube-sync/compare/v1.2.3...v1.2.4
                    """.trimIndent(),
            )

        val formatted =
            UpdateNotesFormatter.format(
                release = release,
                fallbackHighlight = "General stability improvements.",
            )

        assertEquals(3, formatted.highlights.size)
        assertEquals(UpdateHighlightCategory.DOWNLOADS, formatted.highlights[0].category)
        assertEquals(UpdateHighlightCategory.AUDIO, formatted.highlights[1].category)
        assertEquals(UpdateHighlightCategory.PLATFORMS, formatted.highlights[2].category)

        formatted.highlights.forEach { item ->
            assertFalse(item.text.contains("https://"))
            assertFalse(item.text.contains("@weroperking"))
            assertFalse(item.text.contains("a1b2c3d"))
            assertFalse(item.text.contains("998877a"))
            assertFalse(item.text.contains("Full Changelog", ignoreCase = true))
        }

        assertEquals(
            "https://github.com/weroperking/BetterTube-sync/releases/tag/v1.2.4",
            formatted.githubUrl,
        )
        assertEquals("v1.2.4 · 9f8e7d6", formatted.githubPillLabel)
    }

    @Test
    fun updateNotesFormatter_parsesMarkdownTableAndVerificationFooter() {
        val release =
            UpdateUtil.Release(
                tagName = "v1.2.9",
                name = "v1.2.9",
                body =
                    """
                    | Target | Artifact |
                    |--------|----------|
                    | ARMv8 / arm64 (most modern phones) | BetterTube-armv8-1.2.9.apk |
                    | ARMv7 (older 32-bit phones) | BetterTube-armv7-1.2.9.apk |
                    | Universal (works on every device) | BetterTube-universal-1.2.9.apk |

                    All APKs are signed, zipaligned, and verified.
                    """.trimIndent(),
            )

        val formatted =
            UpdateNotesFormatter.format(
                release = release,
                fallbackHighlight = "General stability improvements.",
            )

        assertTrue(formatted.highlights.isEmpty())
        assertEquals(1, formatted.tables.size)
        assertEquals(listOf("Target", "Artifact"), formatted.tables[0].headers)
        assertEquals(3, formatted.tables[0].rows.size)
        assertEquals(
            listOf("ARMv8 / arm64 (most modern phones)", "BetterTube-armv8-1.2.9.apk"),
            formatted.tables[0].rows[0],
        )
        assertEquals(
            listOf("All APKs are signed, zipaligned, and verified."),
            formatted.footerNotes,
        )
    }

    @Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
    @Test
    fun otaUpdateScreen_rendersStructuredBuildTableWithoutRawPipes() {
        val release =
            UpdateUtil.Release(
                tagName = "v1.2.9",
                name = "v1.2.9",
                body =
                    """
                    | Target | Artifact |
                    |--------|----------|
                    | ARMv8 / arm64 (most modern phones) | BetterTube-armv8-1.2.9.apk |
                    | Universal (works on every device) | BetterTube-universal-1.2.9.apk |

                    All APKs are signed, zipaligned, and verified.
                    """.trimIndent(),
            )

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                OtaUpdateScreen(
                    state =
                        UpdateUtil.MandatoryUpdateUiState.Available(
                            release = release,
                            currentVersion = "1.2.8",
                            latestVersion = "1.2.9",
                            readyApkFile = java.io.File("latest.apk"),
                            downloadsFileName = "BetterTube-v1.2.9.apk",
                        ),
                    onStartUpdate = {},
                    onInstallOrGrantPermission = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("ota_builds_table").assertIsDisplayed()
        composeTestRule.onNodeWithText("ARMv8 / arm64").assertIsDisplayed()
        composeTestRule.onNodeWithText("BetterTube-armv8-1.2.9.apk").assertIsDisplayed()
        composeTestRule.onNodeWithText("All APKs are signed, zipaligned, and verified.").assertIsDisplayed()
        composeTestRule.onNodeWithText("|", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag("ota_install_update_button").assertIsDisplayed()
    }

    @Test
    fun otaUpdateScreen_rendersFullScreenHighlightsAndHandlesActions() {
        var started = 0
        var dismissed = 0
        val release =
            UpdateUtil.Release(
                htmlUrl = "https://github.com/weroperking/BetterTube-sync/releases/tag/v1.2.4",
                tagName = "v1.2.4",
                name = "v1.2.4",
                body =
                    "* feat: playlists download in ordered sequence by @dev in https://github.com/weroperking/BetterTube-sync/pull/7\n" +
                        "* fix: faster audio track switching",
            )

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                OtaUpdateScreen(
                    state =
                        UpdateUtil.MandatoryUpdateUiState.Available(
                            release = release,
                            currentVersion = "1.2.3",
                            latestVersion = "1.2.4",
                        ),
                    onStartUpdate = { started++ },
                    onInstallOrGrantPermission = {},
                    onDismiss = { dismissed++ },
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("ota_mandatory_update_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ota_mascot_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText("Discover new\nversion v1.2.4").assertIsDisplayed()
        composeTestRule.onNodeWithText("New version of BetterTube:").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ota_version_badge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ota_highlight_list").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ota_github_release_pill").assertDoesNotExist()
        composeTestRule.onNodeWithTag("ota_update_now_button").performClick()
        composeTestRule.onNodeWithTag("ota_not_now_button").performClick()

        assertEquals(1, started)
        assertEquals(1, dismissed)
    }

    @Test
    fun otaUpdateScreen_showsPublicDownloadsLocationWhenApkIsReady() {
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                OtaUpdateScreen(
                    state =
                        UpdateUtil.MandatoryUpdateUiState.Available(
                            release = UpdateUtil.Release(tagName = "v1.2.4", name = "v1.2.4"),
                            currentVersion = "1.2.3",
                            latestVersion = "1.2.4",
                            readyApkFile = java.io.File("latest.apk"),
                            downloadsFileName = "BetterTube-v1.2.4.apk",
                        ),
                    onStartUpdate = {},
                    onInstallOrGrantPermission = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("ota_downloads_saved_hint").assertIsDisplayed()
        composeTestRule.onNodeWithText("Saved to Downloads/BetterTube-v1.2.4.apk", substring = true).assertIsDisplayed()
    }

    @Test
    fun otaUpdateScreen_mandatoryHidesNotNowButton() {
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                OtaUpdateScreen(
                    state =
                        UpdateUtil.MandatoryUpdateUiState.Available(
                            release = UpdateUtil.Release(tagName = "v1.2.4", name = "v1.2.4"),
                            currentVersion = "1.2.3",
                            latestVersion = "1.2.4",
                        ),
                    onStartUpdate = {},
                    onInstallOrGrantPermission = {},
                    onDismiss = null,
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("ota_update_now_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ota_not_now_button").assertDoesNotExist()
    }

    @Test
    fun welcomeScreen_rendersFiveStepOnboardingPlayStoreDiagramAndTriggersGetStarted() {
        var clicks = 0
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                WelcomeScreen(onGetStarted = { clicks++ })
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("first_launch_welcome_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("welcome_onboarding_pager").assertIsDisplayed()
        composeTestRule.onNodeWithTag("welcome_mascot_hero").assertIsDisplayed()

        // Navigate to Page 3 (Play Store explanation + diagram)
        composeTestRule.onNodeWithTag("welcome_next_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("welcome_next_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("welcome_play_store_diagram").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("$50", substring = true).onFirst().assertIsDisplayed()

        // Navigate to Page 5 and finish onboarding
        composeTestRule.onNodeWithTag("welcome_next_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("welcome_next_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("welcome_get_started_button").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun aboutScreen_tappingUpdateOpensFullScreenOtaDialog() {
        val release =
            UpdateUtil.Release(
                htmlUrl = "https://github.com/weroperking/BetterTube-sync/releases/tag/v1.3.0",
                tagName = "v1.3.0",
                name = "v1.3.0",
                body = "* [abc1234] feat: 20x faster native browser extraction",
            )

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                AboutScreen(
                    updateCheckResult = UpdateUtil.UpdateCheckResult.UpdateAvailable(release),
                    ytDlpVersion = "2026.01.01",
                    isUpdatingYtDlp = false,
                    onCheckForUpdates = {},
                    onUpdateYtDlp = {},
                    onOpenPolicies = {},
                    onOpenCredits = {},
                    onNavigateBack = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("about_check_updates_row").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("about_components_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_sheet_update_action").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("ota_mandatory_update_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Discover new\nversion v1.3.0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ota_not_now_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("ota_mandatory_update_dialog").assertDoesNotExist()
        assertTrue(true)
    }
}
