package com.bettertube.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bettertube.app.ui.BottomTab
import com.bettertube.app.ui.common.LocalDarkTheme
import com.bettertube.app.ui.common.SettingsProvider
import com.bettertube.app.ui.page.download.DownloadStartedDialog
import com.bettertube.app.ui.page.download.PlaylistDownloadScreen
import com.bettertube.app.ui.page.download.QualityPickerSheet
import com.bettertube.app.ui.page.download.QualitySheetState
import com.bettertube.app.ui.page.download.ShareOverlayViewModel
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.MetroListPlaylistParser
import com.bettertube.app.util.extractUrlFromSharedText
import com.bettertube.app.util.makeToast
import org.koin.androidx.viewmodel.ext.android.viewModel

class ShareReceiverActivity : AppCompatActivity() {

    private val shareViewModel: ShareOverlayViewModel by viewModel()

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        val restoredImported =
            savedInstanceState != null &&
                shareViewModel.playlistSelectionState.value?.isImportedPlaylist == true
        if (!restoredImported) {
            val importedPlaylist = MetroListPlaylistParser.tryExtractFromIntent(this, intent)
            if (importedPlaylist != null) {
                shareViewModel.loadImportedPlaylist(importedPlaylist)
            } else {
                val savedOrIntentUrl =
                    extractUrlFromIntent(intent)
                        ?: shareViewModel.savedUrl.value
                        ?: savedInstanceState?.getString(KEY_SAVED_SHARED_URL)
                if (savedOrIntentUrl == null) {
                    makeToast(R.string.share_fail_msg)
                    finish()
                    return
                }
                shareViewModel.loadSharedUrl(savedOrIntentUrl)
            }
        }

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            SettingsProvider(windowWidthSizeClass = windowSizeClass.widthSizeClass) {
                BetterTubeTheme(darkTheme = LocalDarkTheme.current.isDarkTheme()) {
                    val qualitySheetState by
                        shareViewModel.qualitySheetState.collectAsStateWithLifecycle()
                    val playlistSelectionState by
                        shareViewModel.playlistSelectionState.collectAsStateWithLifecycle()
                    val qualitySheetStep by
                        shareViewModel.qualitySheetStep.collectAsStateWithLifecycle()
                    val selectedFormat by
                        shareViewModel.selectedFormat.collectAsStateWithLifecycle()
                    val selectedSubtitleCodes by
                        shareViewModel.selectedSubtitleCodes.collectAsStateWithLifecycle()
                    val showDownloadStartedDialog by
                        shareViewModel.showDownloadStartedDialog.collectAsStateWithLifecycle()

                    LaunchedEffect(
                        qualitySheetState,
                        playlistSelectionState,
                        showDownloadStartedDialog,
                    ) {
                        if (
                            qualitySheetState is QualitySheetState.Hidden &&
                                playlistSelectionState == null &&
                                !showDownloadStartedDialog
                        ) {
                            finish()
                        }
                    }

                    Box(
                        modifier =
                            Modifier.fillMaxSize()
                                .background(
                                    if (showDownloadStartedDialog) {
                                        MaterialTheme.betterTubeColors.scrim
                                    } else {
                                        androidx.compose.ui.graphics.Color.Transparent
                                    }
                                )
                    ) {
                        playlistSelectionState?.let { playlistState ->
                            PlaylistDownloadScreen(
                                state = playlistState,
                                onClose = {
                                    shareViewModel.closePlaylistScreen()
                                    finish()
                                },
                                onToggleSelectAll = shareViewModel::togglePlaylistSelectAll,
                                onToggleItem = shareViewModel::togglePlaylistItem,
                                onDownloadClick = shareViewModel::openPlaylistQualitySheet,
                            )
                        }

                        QualityPickerSheet(
                            state = qualitySheetState,
                            currentStep = qualitySheetStep,
                            selectedOption = selectedFormat,
                            selectedSubtitleCodes = selectedSubtitleCodes,
                            onSelectOption = shareViewModel::selectFormatOption,
                            onOpenMoreFormats = shareViewModel::openMoreFormats,
                            onOpenSubtitles = shareViewModel::openSubtitles,
                            onNavigateBackInSheet = shareViewModel::navigateBackInSheet,
                            onToggleSubtitle = shareViewModel::toggleSubtitleLanguage,
                            onClearSubtitles = shareViewModel::clearSelectedSubtitles,
                            onDownloadClick = shareViewModel::startSelectedDownload,
                            onRetryFetch = { url ->
                                shareViewModel.loadSharedUrl(url, forceRefresh = true)
                            },
                            onToggleGalleryItem = shareViewModel::toggleGalleryItem,
                            onToggleGallerySelectAll = shareViewModel::toggleGallerySelectAll,
                            onToggleGalleryConvertToGif = shareViewModel::toggleGalleryConvertToGif,
                            onToggleGalleryIncludeAudio = shareViewModel::toggleGalleryIncludeAudio,
                            onDismiss = {
                                val hasPlaylist = playlistSelectionState != null
                                shareViewModel.dismissQualitySheet()
                                if (!hasPlaylist) {
                                    finish()
                                }
                            },
                        )

                        if (showDownloadStartedDialog) {
                            DownloadStartedDialog(
                                onViewDownloads = {
                                    shareViewModel.dismissDownloadStartedDialog()
                                    openMainAppOnPlayTab()
                                },
                                onDismiss = {
                                    shareViewModel.dismissDownloadStartedDialog()
                                    finish()
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val importedPlaylist = MetroListPlaylistParser.tryExtractFromIntent(this, intent)
        if (importedPlaylist != null) {
            shareViewModel.loadImportedPlaylist(importedPlaylist)
            return
        }
        val url = extractUrlFromIntent(intent)
        if (url == null) {
            makeToast(R.string.share_fail_msg)
            return
        }
        shareViewModel.loadSharedUrl(url, forceRefresh = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val urlToPersist = shareViewModel.savedUrl.value ?: extractUrlFromIntent(intent)
        if (!urlToPersist.isNullOrBlank()) {
            outState.putString(KEY_SAVED_SHARED_URL, urlToPersist)
        }
    }

    private fun extractUrlFromIntent(intent: Intent?): String? {
        if (intent == null) return null
        val action = intent.action
        if (action == Intent.ACTION_VIEW) {
            intent.dataString?.let { dataStr ->
                extractUrlFromSharedText(dataStr)?.let { return it }
            }
        }
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return null

        val candidateTexts = buildList {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let(::add)
            intent.getStringExtra(Intent.EXTRA_SUBJECT)?.let(::add)
            intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.let(::add)
            val clipData = intent.clipData
            if (clipData != null) {
                for (i in 0 until clipData.itemCount) {
                    val item = clipData.getItemAt(i)
                    item.text?.toString()?.let(::add)
                    item.uri?.toString()?.let(::add)
                }
            }
        }
        for (candidate in candidateTexts) {
            extractUrlFromSharedText(candidate)?.let { return it }
        }
        return null
    }

    private fun openMainAppOnPlayTab() {
        val launchIntent =
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_OPEN_TAB, BottomTab.Play.name)
                flags =
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        startActivity(launchIntent)
        finish()
    }

    private companion object {
        const val KEY_SAVED_SHARED_URL = "saved_shared_url"
    }
}
