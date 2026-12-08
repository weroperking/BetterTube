package com.bettertube.app

import android.app.Application
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.bettertube.app.ui.components.InternalMediaViewerDialog
import com.bettertube.app.ui.components.MediaViewerItem
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.VaultShareHelper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VaultShareAndMediaViewerTests {

    @get:Rule val composeTestRule = createComposeRule()

    @Test
    fun versionBaseline_is1_2_3() {
        assertEquals("1.2.3", BuildConfig.VERSION_NAME)
        assertEquals(10203, BuildConfig.VERSION_CODE)
    }

    @Test
    fun vaultShareHelper_extractsAndDeduplicatesSingleAndMultipleUris() {
        val uri1 = Uri.parse("content://media/external/images/media/101.jpg")
        val uri2 = Uri.parse("content://media/external/video/media/202.mp4")
        val uri3 = Uri.parse("content://media/external/audio/media/303.mp3")

        val singleIntent =
            Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri1)
                clipData = ClipData.newRawUri("img", uri1)
            }
        assertEquals(listOf(uri1), VaultShareHelper.extractSharedMediaUris(singleIntent))

        val multiIntent =
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(uri1, uri2, uri3))
            }
        assertEquals(
            listOf(uri1, uri2, uri3),
            VaultShareHelper.extractSharedMediaUris(multiIntent),
        )
    }

    @Test
    fun vaultShareHelper_classifiesImageAudioAndVideoCorrectly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(
            MediaItemCategory.Picture,
            VaultShareHelper.resolveCategory(
                context,
                Uri.parse("file:///storage/emulated/0/Pictures/sunset.png"),
                "*/*",
            ),
        )
        assertEquals(
            MediaItemCategory.Music,
            VaultShareHelper.resolveCategory(
                context,
                Uri.parse("file:///storage/emulated/0/Music/track.mp3"),
                "*/*",
            ),
        )
        assertEquals(
            MediaItemCategory.Video,
            VaultShareHelper.resolveCategory(
                context,
                Uri.parse("file:///storage/emulated/0/Movies/clip.mp4"),
                "*/*",
            ),
        )
    }

    @Test
    fun manifest_registersLockIntoVaultForMediaSendAndSendMultiple() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val queries =
            listOf(
                Intent(Intent.ACTION_SEND).apply { type = "image/*" },
                Intent(Intent.ACTION_SEND).apply { type = "video/*" },
                Intent(Intent.ACTION_SEND).apply { type = "audio/*" },
                Intent(Intent.ACTION_SEND_MULTIPLE).apply { type = "image/*" },
                Intent(Intent.ACTION_SEND_MULTIPLE).apply { type = "video/*" },
                Intent(Intent.ACTION_SEND_MULTIPLE).apply { type = "audio/*" },
            )

        queries.forEach { intent ->
            val resolved =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(intent, 0)
                }
            val vaultEntry =
                resolved.firstOrNull {
                    it.activityInfo?.name == VaultShareReceiverActivity::class.java.name
                }
            assertTrue(
                "Expected VaultShareReceiverActivity for ${intent.action} (${intent.type})",
                vaultEntry != null,
            )
            assertEquals(
                context.getString(R.string.share_lock_in_vault),
                vaultEntry?.loadLabel(pm)?.toString(),
            )
        }
    }

    @Test
    fun internalMediaViewerDialog_opensPausedHolderWithoutAutoPlay() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tmpDir = File(context.cacheDir, "viewer_test").apply { mkdirs() }
        val videoFile = File(tmpDir, "clip.mp4").apply { writeBytes(ByteArray(0)) }
        val photoFile = File(tmpDir, "photo.jpg").apply { writeBytes(ByteArray(0)) }
        val audioFile = File(tmpDir, "song.mp3").apply { writeBytes(ByteArray(0)) }

        val items =
            listOf(
                MediaViewerItem(
                    id = "1",
                    mediaPath = videoFile.absolutePath,
                    title = "Clip",
                    category = MediaItemCategory.Video,
                ),
                MediaViewerItem(
                    id = "2",
                    mediaPath = photoFile.absolutePath,
                    title = "Photo",
                    category = MediaItemCategory.Picture,
                ),
                MediaViewerItem(
                    id = "3",
                    mediaPath = audioFile.absolutePath,
                    title = "Song",
                    category = MediaItemCategory.Music,
                ),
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

        composeTestRule.onNodeWithTag("media_viewer_pager").assertIsDisplayed()
        composeTestRule
            .onAllNodesWithTag("media_viewer_counter_badge", useUnmergedTree = true)
            .onFirst()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("1 / 3", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_center_play_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("player_play_pause_button").assertIsDisplayed()
        composeTestRule
            .onNodeWithContentDescription(context.getString(R.string.player_pause))
            .assertDoesNotExist()
    }
}
