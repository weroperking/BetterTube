package com.bettertube.app.ui.page.download

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bettertube.app.download.DownloaderV2
import com.bettertube.app.util.ImportedPlaylistDocument
import kotlinx.coroutines.flow.StateFlow

class ShareOverlayViewModel(
    private val savedStateHandle: SavedStateHandle,
    downloader: DownloaderV2,
) : ViewModel() {

    private companion object {
        const val KEY_SHARED_URL = "shared_url"
    }

    private val coordinator = QualityPickerCoordinator(viewModelScope, downloader)

    val savedUrl: StateFlow<String?> = savedStateHandle.getStateFlow(KEY_SHARED_URL, null)
    val qualitySheetState = coordinator.qualitySheetState
    val playlistSelectionState = coordinator.playlistSelectionState
    val qualitySheetStep = coordinator.qualitySheetStep
    val selectedFormat = coordinator.selectedFormat
    val selectedSubtitleCodes = coordinator.selectedSubtitleCodes
    val showDownloadStartedDialog = coordinator.showDownloadStartedDialog

    init {
        val restoredUrl = savedStateHandle.get<String>(KEY_SHARED_URL)
        if (!restoredUrl.isNullOrBlank()) {
            coordinator.fetchAndOpen(url = restoredUrl, preferAudio = false)
        }
    }

    fun loadImportedPlaylist(document: ImportedPlaylistDocument) {
        savedStateHandle[KEY_SHARED_URL] = null
        coordinator.loadImportedPlaylist(document)
    }

    fun loadSharedUrl(url: String, forceRefresh: Boolean = false) {
        val previousUrl = savedStateHandle.get<String>(KEY_SHARED_URL)
        savedStateHandle[KEY_SHARED_URL] = url
        val hasActiveSheet =
            qualitySheetState.value !is QualitySheetState.Hidden ||
                playlistSelectionState.value != null
        if (!forceRefresh && previousUrl == url && hasActiveSheet) {
            return
        }
        coordinator.fetchAndOpen(
            url = url,
            preferAudio = false,
            forceRefresh = forceRefresh,
        )
    }

    fun selectFormatOption(option: DownloadFormatOption) {
        coordinator.selectFormatOption(option)
    }

    fun openMoreFormats() = coordinator.openMoreFormats()

    fun openSubtitles() = coordinator.openSubtitles()

    fun navigateBackInSheet(): Boolean = coordinator.navigateBackInSheet()

    fun toggleSubtitleLanguage(code: String) = coordinator.toggleSubtitleLanguage(code)

    fun clearSelectedSubtitles() = coordinator.clearSelectedSubtitles()

    fun dismissQualitySheet() = coordinator.dismissQualitySheet()

    fun startSelectedDownload() = coordinator.startSelectedDownload()

    fun dismissDownloadStartedDialog() = coordinator.dismissDownloadStartedDialog()

    fun togglePlaylistSelectAll() = coordinator.togglePlaylistSelectAll()

    fun togglePlaylistItem(playlistIndex: Int) = coordinator.togglePlaylistItem(playlistIndex)

    fun openPlaylistQualitySheet() = coordinator.openPlaylistQualitySheet()

    fun closePlaylistScreen() = coordinator.closePlaylistScreen()

    fun toggleGalleryItem(itemId: String) = coordinator.toggleGalleryItem(itemId)

    fun toggleGallerySelectAll() = coordinator.toggleGallerySelectAll()

    fun toggleGalleryConvertToGif() = coordinator.toggleGalleryConvertToGif()

    fun toggleGalleryIncludeAudio() = coordinator.toggleGalleryIncludeAudio()
}
