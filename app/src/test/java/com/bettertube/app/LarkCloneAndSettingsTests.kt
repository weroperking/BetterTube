package com.bettertube.app

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.bettertube.app.ui.components.InternalMediaViewerDialog
import com.bettertube.app.ui.components.MediaViewerItem
import com.bettertube.app.ui.components.player.EqualizerSheet
import com.bettertube.app.ui.components.player.LARK_EQ_PRESETS
import com.bettertube.app.ui.components.player.LarkSleepTimerSheet
import com.bettertube.app.ui.components.player.LarkSpeedSheet
import com.bettertube.app.ui.components.player.resolveEqBandsForSelection
import com.bettertube.app.ui.page.settings.AboutScreen
import com.bettertube.app.ui.page.settings.DownloadSettingsScreen
import com.bettertube.app.ui.page.settings.PlaybackSettingsScreen
import com.bettertube.app.ui.page.settings.PlaytimeScreen
import com.bettertube.app.ui.page.settings.ThemeSettingsScreen
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.DarkThemePreference
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.UpdateUtil
import java.io.File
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
class LarkCloneAndSettingsTests {

    @get:Rule val composeTestRule = createComposeRule()

    @Test
    fun themeSettingsScreen_lightThemeCardOpensUserJotFeedbackBottomSheet() {
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                ThemeSettingsScreen(onNavigateBack = {})
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("theme_option_dark").assertIsDisplayed()
        composeTestRule.onNodeWithTag("theme_option_light").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("light_theme_unsupported_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("light_theme_feedback_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Send feedback on UserJot").assertIsDisplayed()
        assertEquals(DarkThemePreference.ON, DarkThemePreference().darkThemeValue)
    }

    @Test
    fun downloadSettingsScreen_showsOrganizedBetterTubeFoldersWithoutPicker() {
        assertEquals("BetterTube", FileUtil.BETTERTUBE_ROOT_FOLDER)
        assertEquals("Videos", FileUtil.BETTERTUBE_VIDEOS_FOLDER)
        assertEquals("Audios", FileUtil.BETTERTUBE_AUDIOS_FOLDER)
        assertEquals("Images", FileUtil.BETTERTUBE_IMAGES_FOLDER)

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                DownloadSettingsScreen(
                    appSettings = PreferenceUtil.AppSettings(),
                    onNavigateBack = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("download_path_row").assertIsDisplayed()
        composeTestRule.onNodeWithText("Downloads/BetterTube").assertIsDisplayed()
        composeTestRule.onNodeWithText("Videos").assertIsDisplayed()
        composeTestRule.onNodeWithText("Audios").assertIsDisplayed()
        composeTestRule.onNodeWithText("Images").assertIsDisplayed()
        composeTestRule.onNodeWithText("Browse", substring = true).assertDoesNotExist()
        assertTrue(
            composeTestRule
                .onAllNodesWithTag("grant_bettertube_folder_button")
                .fetchSemanticsNodes()
                .isEmpty()
        )
    }

    @Test
    fun aboutScreen_componentsSheetDisplaysResponsiveYtDlpRowAndStatusBanner() {
        var updateYtDlpClicks = 0
        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                AboutScreen(
                    updateCheckResult = UpdateUtil.UpdateCheckResult.UpToDate("1.3.0"),
                    ytDlpVersion = "2026.02.10",
                    isUpdatingYtDlp = false,
                    onCheckForUpdates = {},
                    onUpdateYtDlp = { updateYtDlpClicks++ },
                    onOpenPolicies = {},
                    onOpenCredits = {},
                    onNavigateBack = {},
                    ytDlpUpdateStatus = true to "yt-dlp updated to 2026.02.14",
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("about_check_updates_row").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("about_components_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_ytdlp_row").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_ytdlp_status_banner").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("yt-dlp updated to 2026.02.14").assertIsDisplayed()
        composeTestRule.onNodeWithTag("about_update_ytdlp_button").performScrollTo().performClick()
        assertEquals(1, updateYtDlpClicks)
    }

    @Test
    fun playbackSettingsScreen_togglesOptionsAndShowsCrossfadeSlider() {
        var settingsState by mutableStateOf(PreferenceUtil.AppSettings())

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                PlaybackSettingsScreen(
                    appSettings = settingsState,
                    onNavigateBack = {},
                    onPlayTogetherChanged = { enabled ->
                        settingsState = settingsState.copy(playTogetherWithOtherApps = enabled)
                    },
                    onGaplessChanged = { enabled ->
                        settingsState = settingsState.copy(gaplessPlayback = enabled)
                    },
                    onCrossfadeChanged = { enabled, secs ->
                        settingsState =
                            settingsState.copy(crossfadeEnabled = enabled, crossfadeSeconds = secs)
                    },
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("playback_settings_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("playback_crossfade_slider").assertDoesNotExist()

        composeTestRule.onNodeWithTag("playback_gapless_switch").performClick()
        composeTestRule.onNodeWithTag("playback_crossfade_switch").performClick()
        composeTestRule.waitForIdle()

        assertTrue(settingsState.gaplessPlayback)
        assertTrue(settingsState.crossfadeEnabled)
        composeTestRule.onNodeWithTag("playback_crossfade_seconds_label").assertIsDisplayed()
        composeTestRule.onNodeWithText("3s").assertIsDisplayed()
        composeTestRule.onNodeWithTag("playback_crossfade_slider").assertIsDisplayed()
    }

    @Test
    fun playtimeScreen_displaysTotalsAndMemoriesCard() {
        val sampleSettings =
            PreferenceUtil.AppSettings(
                playtimeMusicSeconds = 5400L, // 1h 30m
                playtimeVideoSeconds = 1800L, // 30m
                playtimeSessionsCount = 12,
                playtimeLastTitle = "Midnight Drive",
                playtimeTopArtist = "BetterTube Audio",
            )

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                PlaytimeScreen(appSettings = sampleSettings, onNavigateBack = {})
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("playtime_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("playtime_total_value").assertIsDisplayed()
        composeTestRule.onNodeWithText("2h 0m").assertIsDisplayed()
        composeTestRule.onNodeWithTag("playtime_music_value").assertIsDisplayed()
        composeTestRule.onNodeWithTag("playtime_video_value").assertIsDisplayed()
        composeTestRule
            .onNodeWithTag("playtime_screen")
            .performScrollToNode(hasTestTag("playtime_memories_card"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("playtime_memories_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Midnight Drive").assertIsDisplayed()
    }

    @Test
    fun audioPlayerAndLarkSheets_renderClonedControlsAndEqualizerPresets() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tmpDir = File(context.cacheDir, "lark_audio_test").apply { mkdirs() }
        val dummyAudio = File(tmpDir, "song.mp3").apply { writeBytes(ByteArray(0)) }

        val items =
            listOf(
                MediaViewerItem(
                    id = "a1",
                    mediaPath = dummyAudio.absolutePath,
                    title = "Broke Boi (Remix)",
                    subtitle = "BetterTube Studio",
                    category = MediaItemCategory.Music,
                )
            )

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                InternalMediaViewerDialog(
                    items = items,
                    initialIndex = 0,
                    onDismiss = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("audio_player_gold_title").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_favorite_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_eq_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("player_equalizer_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_eq_master_switch").assertIsDisplayed()
        assertEquals(16, LARK_EQ_PRESETS.size)
        assertEquals(
            listOf(4, 7, 6, -1, -2, 0, 5, 8, 3, 5),
            resolveEqBandsForSelection(8, emptyList()),
        )
    }

    @Test
    fun larkSpeedSheet_rendersAndSelectsSpeed() {
        var selectedSpeed = 1.0f

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                LarkSpeedSheet(
                    currentSpeed = selectedSpeed,
                    onSpeedSelected = { selectedSpeed = it },
                    onDismiss = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("player_speed_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("speed_option_1.25").performClick()
        assertEquals(1.25f, selectedSpeed)
    }

    @Test
    fun larkSleepTimerSheet_rendersAndSelectsMinutes() {
        var selectedMinutes = 0
        var endOfTrack = false

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                LarkSleepTimerSheet(
                    selectedMinutes = selectedMinutes,
                    playLastOneToEnd = endOfTrack,
                    onSelectMinutes = { selectedMinutes = it },
                    onToggleEndOfTrack = { endOfTrack = it },
                    onDismiss = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("player_sleep_timer_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("sleep_option_20").performClick()
        assertEquals(20, selectedMinutes)
    }

    @Test
    fun equalizerSheet_selectsPresetAndUpdatesState() {
        var eqPreset by mutableIntStateOf(1)

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                EqualizerSheet(
                    title = "Track",
                    subtitle = "Artist",
                    thumbnailUrl = null,
                    mediaPath = "",
                    isPlaying = false,
                    progressFraction = 0.25f,
                    eqEnabled = true,
                    selectedPresetIndex = eqPreset,
                    bandsDb = resolveEqBandsForSelection(eqPreset, emptyList()),
                    onTogglePlayPause = {},
                    onToggleEnabled = {},
                    onSelectPreset = { eqPreset = it },
                    onBandChanged = { _, _ -> },
                    onDismiss = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("eq_preset_8").performScrollTo().performClick()
        assertEquals(8, eqPreset)
        assertFalse(eqPreset == 0)
    }

    @Test
    fun imageViewerControls_renderLarkDarkChrome() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tmpDir = File(context.cacheDir, "lark_img_test").apply { mkdirs() }
        val dummyImg = File(tmpDir, "cover.jpg").apply { writeBytes(ByteArray(0)) }

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                InternalMediaViewerDialog(
                    items =
                        listOf(
                            MediaViewerItem(
                                id = "p1",
                                mediaPath = dummyImg.absolutePath,
                                title = "Album Art",
                                category = MediaItemCategory.Picture,
                            )
                        ),
                    initialIndex = 0,
                    onDismiss = {},
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("image_viewer_close_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_viewer_more_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_viewer_share_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_viewer_hide_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("image_viewer_delete_button").assertIsDisplayed()
    }
}
