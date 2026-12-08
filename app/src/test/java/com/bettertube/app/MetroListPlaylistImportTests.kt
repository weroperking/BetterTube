package com.bettertube.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.bettertube.app.download.TaskFactory
import com.bettertube.app.ui.page.download.FormatCatalog
import com.bettertube.app.ui.page.download.PlaylistDownloadScreen
import com.bettertube.app.ui.page.download.PlaylistEntryUiItem
import com.bettertube.app.ui.page.download.PlaylistSelectionState
import com.bettertube.app.ui.page.download.PlaylistSyncStatus
import com.bettertube.app.ui.page.download.QualityPickerSheet
import com.bettertube.app.ui.page.download.QualitySheetState
import com.bettertube.app.ui.page.download.QualitySheetStep
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.CONVERT_M4A
import com.bettertube.app.util.CONVERT_SRT
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.ImportedPlaylistDocument
import com.bettertube.app.util.MetroListPlaylistParser
import com.bettertube.app.util.PlaylistResult
import com.bettertube.app.util.YouTubeMusicSyncHelper
import java.io.File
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
@Config(sdk = [34], application = Application::class)
class MetroListPlaylistImportTests {

    @get:Rule val composeTestRule = createComposeRule()

    @Test
    fun parser_handlesMetroListCsvWithQuotedCommasArabicAndEmptyFields() {
        val q = '"'
        val csv =
            "\uFEFF" +
                """
                Title,Artist,Album,URL
                ${q}3la Bali (Acoustic Version) (feat. Karim)$q,$q$q, ,https://music.youtube.com/watch?v=xQ6vE-n79lM
                حب ايه - Oum Kalthoum,أم كلثوم,,https://music.youtube.com/watch?v=abc123XYZ09
                ${q}Hello, World$q,${q}Artist $q${q}A$q$q$q,Greatest Hits,https://music.youtube.com/watch?v=dQw4w9WgXcQ
                """.trimIndent()

        val doc =
            MetroListPlaylistParser.parseRawContent(
                rawText = csv,
                fileNameHint = "Downloaded",
                extensionHint = "csv",
            )
        assertNotNull(doc)
        doc!!
        assertEquals(ImportedPlaylistDocument.SourceFormat.CSV, doc.sourceFormat)
        assertTrue(doc.isMetroListExport)
        assertEquals("Downloaded", doc.playlistTitle)
        assertEquals(3, doc.tracks.size)

        assertEquals("3la Bali (Acoustic Version) (feat. Karim)", doc.tracks[0].title)
        assertEquals("", doc.tracks[0].artist)
        assertEquals("https://music.youtube.com/watch?v=xQ6vE-n79lM", doc.tracks[0].url)
        assertEquals(
            "https://i.ytimg.com/vi/xQ6vE-n79lM/hqdefault.jpg",
            doc.tracks[0].thumbnailUrl,
        )

        assertEquals("حب ايه - Oum Kalthoum", doc.tracks[1].title)
        assertEquals("أم كلثوم", doc.tracks[1].artist)

        assertEquals("Hello, World", doc.tracks[2].title)
        assertEquals("Artist \"A\"", doc.tracks[2].artist)
        assertEquals("Greatest Hits", doc.tracks[2].album)
    }

    @Test
    fun parser_handlesM3uAndRenamedTxtPlaylistExports() {
        val m3u =
            """
            #EXTM3U
            #EXTINF:215,Amr Diab - Tamally Maak
            https://music.youtube.com/watch?v=m3uTrack001
            #EXTINF:184,Simple Instrumental
            https://music.youtube.com/watch?v=m3uTrack002
            """.trimIndent()

        val fromM3u = MetroListPlaylistParser.parseRawContent(m3u, "MyMix", "m3u")
        val fromTxt = MetroListPlaylistParser.parseRawContent(m3u, "Downloaded", "txt")

        assertNotNull(fromM3u)
        assertNotNull(fromTxt)
        assertEquals(ImportedPlaylistDocument.SourceFormat.M3U, fromM3u!!.sourceFormat)
        assertEquals(ImportedPlaylistDocument.SourceFormat.M3U, fromTxt!!.sourceFormat)
        assertTrue(fromTxt.isMetroListExport)
        assertEquals(2, fromTxt.tracks.size)
        assertEquals("Tamally Maak", fromTxt.tracks[0].title)
        assertEquals("Amr Diab", fromTxt.tracks[0].artist)
        assertEquals(215, fromTxt.tracks[0].durationSeconds)
        assertEquals("Simple Instrumental", fromTxt.tracks[1].title)
        assertEquals("", fromTxt.tracks[1].artist)
        assertEquals(184, fromTxt.tracks[1].durationSeconds)
    }

    @Test
    fun tryExtractFromIntent_supportsSendFileAndViewM3u() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempCsv = File(context.cacheDir, "MetroExport.csv")
        tempCsv.writeText(
            "Title,Artist,Album,URL\nSong One,Singer,,https://music.youtube.com/watch?v=vidOne12345\n",
            Charsets.UTF_8,
        )

        val sendIntent =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, Uri.fromFile(tempCsv))
            }
        val parsedSend = MetroListPlaylistParser.tryExtractFromIntent(context, sendIntent)
        assertNotNull(parsedSend)
        assertEquals("MetroExport", parsedSend!!.playlistTitle)
        assertEquals(1, parsedSend.tracks.size)
        assertEquals("Song One", parsedSend.tracks[0].title)

        val tempM3uTxt = File(context.cacheDir, "download.txt")
        tempM3uTxt.writeText(
            "#EXTM3U\n#EXTINF:200,Track Two\nhttps://music.youtube.com/watch?v=vidTwo12345\n",
            Charsets.UTF_8,
        )
        val viewIntent =
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.fromFile(tempM3uTxt), "text/plain")
            }
        val parsedView = MetroListPlaylistParser.tryExtractFromIntent(context, viewIntent)
        assertNotNull(parsedView)
        assertEquals(ImportedPlaylistDocument.SourceFormat.M3U, parsedView!!.sourceFormat)
        assertEquals("Track Two", parsedView.tracks[0].title)
    }

    @Test
    fun strictTrackPreferencesAndFilenameSanitization_preserveSongAndSubtitleNames() {
        assertEquals(
            "Oum Kalthoum - Alf Leila (Live)",
            DownloadUtil.sanitizeStrictTrackFilename("Oum Kalthoum - Alf Leila (Live)"),
        )
        assertEquals(
            "Track_1_ Special",
            DownloadUtil.sanitizeStrictTrackFilename("Track/1: Special?*"),
        )

        val configuredPrefs =
            FormatCatalog.applyFormatAndSubtitlesToPreferences(
                basePreferences = DownloadUtil.DownloadPreferences.EMPTY,
                option = FormatCatalog.AudioM4a256,
                selectedSubtitleCodes = setOf("en", "ar"),
                isPlaylist = false,
            )
        assertTrue(configuredPrefs.extractAudio)
        assertTrue(configuredPrefs.convertAudio)
        assertEquals(CONVERT_M4A, configuredPrefs.audioConvertFormat)
        assertEquals("256K", configuredPrefs.audioBitrate)
        assertTrue(configuredPrefs.downloadSubtitle)
        assertTrue(configuredPrefs.keepSubtitle)
        assertFalse(configuredPrefs.embedSubtitle)
        assertFalse(configuredPrefs.mergeToMkv)
        assertEquals(CONVERT_SRT, configuredPrefs.convertSubtitle)
        assertTrue(configuredPrefs.subtitleLanguage.contains("en"))

        val tasks =
            TaskFactory.createForPlaylistItems(
                playlistUrl = "metrolist://import/Favorites",
                items =
                    listOf(
                        TaskFactory.PlaylistTaskItem(
                            playlistIndex = 1,
                            title = "Exact Song Title",
                            durationSeconds = 210,
                            uploader = "Artist Name",
                            thumbnailUrl = null,
                            watchUrl = "https://music.youtube.com/watch?v=abc12345678",
                            album = "Album",
                            strictTrackNaming = true,
                        )
                    ),
                preferences = configuredPrefs,
            )
        assertEquals(1, tasks.size)
        val taskPrefs = tasks.first().task.preferences
        assertTrue(taskPrefs.strictTrackNaming)
        assertEquals("Exact Song Title", taskPrefs.newTitle)
        assertFalse(taskPrefs.downloadPlaylist)
    }

    @Test
    fun subtitleConverters_produceCleanSrtAndLrcFromWebVtt() {
        val sampleVtt =
            """
            WEBVTT
            Kind: captions
            Language: en

            00:01.200 --> 00:04.500 align:start position:0%
            <c>First</c> line here

            00:05.000 --> 00:08.100
            Second line
            """.trimIndent()

        val srt = YouTubeMusicSyncHelper.convertWebVttToSrt(sampleVtt)
        assertTrue(srt.contains("1\n00:00:01,200 --> 00:00:04,500\nFirst line here"))
        assertTrue(srt.contains("2\n00:00:05,000 --> 00:00:08,100\nSecond line"))

        val lrc = YouTubeMusicSyncHelper.convertWebVttToLrc(sampleVtt)
        assertTrue(lrc.contains("[00:01.20] First line here"))
        assertTrue(lrc.contains("[00:05.00] Second line"))
    }

    @Test
    fun manifest_registersShareReceiverForCsvAndM3u() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val sendQueries =
            listOf(
                Intent(Intent.ACTION_SEND).apply { type = "text/csv" },
                Intent(Intent.ACTION_SEND).apply { type = "audio/x-mpegurl" },
                Intent(Intent.ACTION_SEND).apply { type = "text/plain" },
                Intent(Intent.ACTION_SEND_MULTIPLE).apply { type = "text/csv" },
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse("content://docs/Downloaded.csv"), "text/csv")
                },
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse("content://docs/Downloaded.m3u"), "audio/x-mpegurl")
                },
            )

        sendQueries.forEach { intent ->
            val resolved =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(intent, 0)
                }
            val matched =
                resolved.any { it.activityInfo?.name == ShareReceiverActivity::class.java.name }
            assertTrue(
                "Expected ShareReceiverActivity to match ${intent.action} (${intent.type})",
                matched,
            )
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp-xxhdpi")
    fun playlistDownloadScreen_rendersMetroListBannerAndSyncStatus_andSheetShowsSubtitles() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleItems =
            listOf(
                PlaylistEntryUiItem(
                    playlistIndex = 1,
                    displayNumber = 1,
                    title = "Tamally Maak",
                    durationText = "03:35",
                    durationSeconds = 215,
                    thumbnailUrl = null,
                    watchUrl = "https://music.youtube.com/watch?v=abc12345678",
                    uploader = "Amr Diab",
                )
            )
        val selectionState =
            PlaylistSelectionState(
                playlistUrl = "metrolist://import/Downloaded",
                playlistTitle = "Downloaded",
                playlistChannel = "",
                rawResult = PlaylistResult(title = "Downloaded", type = "playlist"),
                items = sampleItems,
                selectedIndexes = setOf(1),
                showQualitySheet = true,
                isImportedPlaylist = true,
                isMetroListSource = true,
                syncStatus = PlaylistSyncStatus.Connected(readyCount = 1),
                subtitleCatalog = YouTubeMusicSyncHelper.buildFallbackSubtitleCatalog(),
            )

        composeTestRule.setContent {
            BetterTubeTheme(darkTheme = true) {
                PlaylistDownloadScreen(
                    state = selectionState,
                    onClose = {},
                    onToggleSelectAll = {},
                    onToggleItem = {},
                    onDownloadClick = {},
                )
                QualityPickerSheet(
                    state =
                        QualitySheetState.Playlist(
                            url = selectionState.playlistUrl,
                            result = selectionState.rawResult,
                            selectedCount = 1,
                            isImportedPlaylist = true,
                            subtitleCatalog = selectionState.subtitleCatalog,
                        ),
                    currentStep = QualitySheetStep.Quick,
                    selectedOption = FormatCatalog.AudioM4a256,
                    selectedSubtitleCodes = setOf("en"),
                    onSelectOption = {},
                    onOpenMoreFormats = {},
                    onOpenSubtitles = {},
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

        composeTestRule.onNodeWithTag("metrolist_sync_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("metrolist_sync_headline").assertIsDisplayed()
        composeTestRule
            .onNodeWithText(context.getString(R.string.metrolist_sync_subtitle))
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText(context.getString(R.string.metrolist_status_connected, 1))
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("more_formats_subtitles_row").assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.subtitles_cc)).assertIsDisplayed()
    }
}
