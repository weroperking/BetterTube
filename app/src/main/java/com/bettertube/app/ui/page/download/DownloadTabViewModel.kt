package com.bettertube.app.ui.page.download

import android.content.ClipboardManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bettertube.app.App
import com.bettertube.app.R
import com.bettertube.app.data.FeedCacheStore
import com.bettertube.app.data.FeedMusicItem
import com.bettertube.app.data.FeedRepository
import com.bettertube.app.data.FeedVideoItem
import com.bettertube.app.data.MusicFeedContent
import com.bettertube.app.data.MusicMoodCategory
import com.bettertube.app.data.MusicSearchResult
import com.bettertube.app.data.SubscribedChannel
import com.bettertube.app.data.SubscriptionFeedContent
import com.bettertube.app.data.YtDlpFeedRepository
import com.bettertube.app.download.DownloaderV2
import com.bettertube.app.util.AccountAuthManager
import com.bettertube.app.util.BrokenSiteReportUtil
import com.bettertube.app.util.ImportedPlaylistDocument
import com.bettertube.app.util.MediaGalleryResult
import com.bettertube.app.util.NotificationUtil
import com.bettertube.app.util.PlaylistResult
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.VideoInfo
import com.bettertube.app.util.extractUrlFromSharedText
import com.bettertube.app.util.telemetry.BetterTubeTelemetry
import com.bettertube.app.util.telemetry.TelemetrySourceSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface SearchUiState {
    data object Idle : SearchUiState

    data class Loading(val query: String) : SearchUiState

    data class Results(val query: String, val items: List<FeedVideoItem>) : SearchUiState

    data class Error(val query: String, val message: String) : SearchUiState
}

sealed interface MusicSearchUiState {
    data object Idle : MusicSearchUiState

    data class Loading(val query: String) : MusicSearchUiState

    data class Results(val result: MusicSearchResult) : MusicSearchUiState

    data class Error(val query: String, val message: String) : MusicSearchUiState
}

sealed interface FeedUiState<out T> {
    data object Idle : FeedUiState<Nothing>

    data object Loading : FeedUiState<Nothing>

    data class Success<T>(val data: T) : FeedUiState<T>

    data class Error(val message: String) : FeedUiState<Nothing>
}

sealed interface QualitySheetState {
    data object Hidden : QualitySheetState

    data class Loading(val url: String) : QualitySheetState

    data class Ready(
        val url: String,
        val info: VideoInfo,
        val hasPartialFormatWarning: Boolean = false,
    ) : QualitySheetState

    data class Playlist(
        val url: String,
        val result: PlaylistResult,
        val selectedCount: Int = result.entries?.size ?: 0,
        val isImportedPlaylist: Boolean = false,
        val subtitleCatalog: SubtitleCatalog = SubtitleCatalog(),
    ) : QualitySheetState

    data class ImageGallery(
        val url: String,
        val gallery: MediaGalleryResult,
        val selectedIds: Set<String>,
        val convertMotionToGif: Boolean = false,
        val includeAudio: Boolean = false,
    ) : QualitySheetState {
        val selectedCount: Int
            get() =
                selectedIds.size +
                    if (includeAudio && !gallery.optionalAudioUrl.isNullOrBlank()) 1 else 0

        val allSelected: Boolean
            get() = gallery.items.isNotEmpty() && selectedIds.size == gallery.items.size
    }

    data class Error(
        val url: String,
        val message: String,
        val rawError: String = message,
    ) : QualitySheetState

    data class DrmProtected(
        val url: String,
        val platformName: String,
        val message: String,
    ) : QualitySheetState
}

class DownloadTabViewModel(
    private val feedRepository: FeedRepository,
    downloader: DownloaderV2,
) : ViewModel() {

    private val qualityCoordinator = QualityPickerCoordinator(viewModelScope, downloader)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    private val _clipboardBannerUrl = MutableStateFlow<String?>(null)
    val clipboardBannerUrl = _clipboardBannerUrl.asStateFlow()

    private val _searchState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val searchState = _searchState.asStateFlow()

    private val _searchSuggestions = MutableStateFlow<List<String>>(emptyList())
    val searchSuggestions = _searchSuggestions.asStateFlow()

    private val _musicSearchQuery = MutableStateFlow("")
    val musicSearchQuery = _musicSearchQuery.asStateFlow()

    private val _musicSearchState = MutableStateFlow<MusicSearchUiState>(MusicSearchUiState.Idle)
    val musicSearchState = _musicSearchState.asStateFlow()

    private val _selectedMusicMoodId = MutableStateFlow<String?>(null)
    val selectedMusicMoodId = _selectedMusicMoodId.asStateFlow()

    private val _youtubeFeedState =
        MutableStateFlow<FeedUiState<List<FeedVideoItem>>>(FeedUiState.Idle)
    val youtubeFeedState = _youtubeFeedState.asStateFlow()

    private val _musicFeedState =
        MutableStateFlow<FeedUiState<MusicFeedContent>>(FeedUiState.Idle)
    val musicFeedState = _musicFeedState.asStateFlow()

    private val _mixesExpanded = MutableStateFlow(false)
    val mixesExpanded = _mixesExpanded.asStateFlow()

    private val _subFeedState =
        MutableStateFlow<FeedUiState<SubscriptionFeedContent>>(FeedUiState.Idle)
    val subFeedState = _subFeedState.asStateFlow()

    private val _selectedSubChannelId = MutableStateFlow<String?>(null)
    val selectedSubChannelId = _selectedSubChannelId.asStateFlow()

    val qualitySheetState = qualityCoordinator.qualitySheetState
    val playlistSelectionState = qualityCoordinator.playlistSelectionState
    val qualitySheetStep = qualityCoordinator.qualitySheetStep
    val selectedFormat = qualityCoordinator.selectedFormat
    val selectedSubtitleCodes = qualityCoordinator.selectedSubtitleCodes
    val showDownloadStartedDialog = qualityCoordinator.showDownloadStartedDialog

    private val _isSearchActive = MutableStateFlow(false)
    val isSearchActive = _isSearchActive.asStateFlow()

    private val _hotSearches = MutableStateFlow<List<String>>(emptyList())
    val hotSearches = _hotSearches.asStateFlow()

    private var dismissedClipboardUrl: String? = null
    private var lastAutoPromptedClipboardUrl: String? = null
    private var searchJob: Job? = null
    private var suggestJob: Job? = null
    private var musicSearchJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            hydrateFromCache()
            prefetchAllFeeds()
        }
        viewModelScope.launch {
            AccountAuthManager.accountState
                .map { it.isSignedIn to it.restrictedModeEnabled }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    FeedCacheStore.clearSessionScopedFeeds()
                    _selectedSubChannelId.value = null
                    refreshYouTubeFeed(forceRefresh = true)
                    refreshSubFeed(forceRefresh = true)
                    refreshMusicFeed(forceRefresh = true)
                }
        }
        viewModelScope.launch {
            PreferenceUtil.AppSettingsStateFlow
                .map { it.contentRegion }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    FeedCacheStore.clearRegionScopedFeeds()
                    _youtubeFeedState.value = FeedUiState.Loading
                    _musicFeedState.value = FeedUiState.Loading
                    refreshYouTubeFeed(forceRefresh = true)
                    refreshMusicFeed(forceRefresh = true)
                    val activeMusicQuery = _musicSearchQuery.value.trim()
                    if (activeMusicQuery.isNotEmpty()) {
                        runMusicSearch(activeMusicQuery)
                    }
                }
        }
    }

    private fun currentScopeKey(): String {
        val state = AccountAuthManager.accountState.value
        val region = PreferenceUtil.resolveEffectiveRegionCode()
        return FeedCacheStore.authScopeKey(state.isSignedIn, state.restrictedModeEnabled, region)
    }

    private fun hydrateFromCache() {
        val scopeKey = currentScopeKey()
        FeedCacheStore.getHotSearches()?.data?.takeIf { it.isNotEmpty() }?.let { cachedHot ->
            if (_hotSearches.value.isEmpty()) _hotSearches.value = cachedHot
        }
        FeedCacheStore.get<List<FeedVideoItem>>("${YtDlpFeedRepository.YOUTUBE_CACHE_PREFIX}$scopeKey")?.data?.takeIf { it.isNotEmpty() }?.let { cachedYt ->
            if (_youtubeFeedState.value is FeedUiState.Idle) _youtubeFeedState.value = FeedUiState.Success(cachedYt)
        }
        FeedCacheStore.get<MusicFeedContent>("${YtDlpFeedRepository.MUSIC_CACHE_PREFIX}$scopeKey")?.data?.let { cachedMusic ->
            if (_musicFeedState.value is FeedUiState.Idle) _musicFeedState.value = FeedUiState.Success(cachedMusic)
        }
        FeedCacheStore.get<SubscriptionFeedContent>("${YtDlpFeedRepository.SUB_CACHE_PREFIX}$scopeKey")?.data?.let { cachedSub ->
            if (_subFeedState.value is FeedUiState.Idle) _subFeedState.value = FeedUiState.Success(cachedSub)
        }
    }

    private fun prefetchAllFeeds() {
        loadHotSearches()
        ensureYouTubeLoaded()
        ensureMusicLoaded()
        ensureSubLoaded()
    }

    fun activateSearch() {
        _isSearchActive.value = true
        if (_hotSearches.value.isEmpty()) {
            loadHotSearches()
        }
    }

    fun deactivateSearch() {
        _isSearchActive.value = false
        clearSearch()
    }

    fun loadHotSearches() {
        viewModelScope.launch {
            val cached = FeedCacheStore.getHotSearches()
            if (cached != null && cached.data.isNotEmpty()) {
                _hotSearches.value = cached.data
                if (cached.isFresh) return@launch
            }
            feedRepository.hotSearches()
                .onSuccess { list ->
                    if (list.isNotEmpty()) _hotSearches.value = list
                }
        }
    }

    fun onQueryChanged(value: String) {
        _searchQuery.value = value
        if (value.isBlank()) {
            suggestJob?.cancel()
            _searchSuggestions.value = emptyList()
            if (_searchState.value !is SearchUiState.Idle) {
                _searchState.value = SearchUiState.Idle
            }
            return
        }
        val trimmed = value.trim()
        if (extractSupportedUrl(trimmed) != null) {
            suggestJob?.cancel()
            _searchSuggestions.value = emptyList()
            return
        }
        val instantCached = FeedCacheStore.getSearchSuggestions(trimmed)
        if (!instantCached.isNullOrEmpty()) {
            _searchSuggestions.value = instantCached
        }
        suggestJob?.cancel()
        suggestJob =
            viewModelScope.launch {
                delay(110L)
                feedRepository.searchSuggestions(trimmed)
                    .onSuccess { list ->
                        if (_searchQuery.value.trim() == trimmed) {
                            _searchSuggestions.value = list
                        }
                    }
            }
    }

    fun clearSearch() {
        searchJob?.cancel()
        suggestJob?.cancel()
        _searchQuery.value = ""
        _searchSuggestions.value = emptyList()
        _searchState.value = SearchUiState.Idle
    }

    fun submitQuery(rawInput: String = _searchQuery.value) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        suggestJob?.cancel()
        _searchSuggestions.value = emptyList()
        _isSearchActive.value = true
        val extractedUrl = extractSupportedUrl(trimmed)
        if (extractedUrl != null) {
            BetterTubeTelemetry.registerSourceSurface(extractedUrl, TelemetrySourceSurface.Search)
            BetterTubeTelemetry.trackFeatureUsed("search_direct_url", surface = "search")
            fetchAndOpenQualitySheet(extractedUrl)
        } else {
            BetterTubeTelemetry.trackFeatureUsed("search_keyword", surface = "search")
            runKeywordSearch(trimmed)
        }
    }

    private fun runKeywordSearch(query: String) {
        searchJob?.cancel()
        searchJob =
            viewModelScope.launch {
                val cached = FeedCacheStore.getSearchResults(query)
                if (cached != null && cached.data.isNotEmpty()) {
                    _searchState.value = SearchUiState.Results(query = query, items = cached.data)
                    if (cached.isFresh) return@launch
                } else {
                    _searchState.value = SearchUiState.Loading(query)
                }

                feedRepository
                    .searchVideos(query)
                    .onSuccess { items ->
                        _searchState.value = SearchUiState.Results(query = query, items = items)
                    }
                    .onFailure { throwable ->
                        if (_searchState.value !is SearchUiState.Results) {
                            _searchState.value =
                                SearchUiState.Error(
                                    query = query,
                                    message =
                                        BrokenSiteReportUtil.formatUserFriendlyError(
                                            App.context,
                                            throwable.message,
                                        ),
                                )
                        }
                    }
            }
    }

    private fun readClipboardSupportedUrl(clipboard: ClipboardManager?): String? {
        val text =
            runCatching {
                    val clip = clipboard?.primaryClip
                    if (clip != null && clip.itemCount > 0) {
                        clip.getItemAt(0).text?.toString()
                    } else null
                }
                .getOrNull()
                ?.trim()
                ?: return null
        return extractSupportedUrl(text)
    }

    fun checkClipboardOnResume(clipboard: ClipboardManager?) {
        val detectedUrl = readClipboardSupportedUrl(clipboard) ?: return
        if (detectedUrl != dismissedClipboardUrl && detectedUrl != _searchQuery.value.trim()) {
            _clipboardBannerUrl.value = detectedUrl
        }
    }

    fun consumeClipboardForAutoPrompt(clipboard: ClipboardManager?): String? {
        val detectedUrl = readClipboardSupportedUrl(clipboard) ?: return null
        if (
            detectedUrl == lastAutoPromptedClipboardUrl ||
                detectedUrl == dismissedClipboardUrl ||
                detectedUrl == _searchQuery.value.trim()
        ) {
            return null
        }
        lastAutoPromptedClipboardUrl = detectedUrl
        dismissedClipboardUrl = detectedUrl
        _clipboardBannerUrl.value = null
        return detectedUrl
    }

    fun dismissClipboardBanner() {
        dismissedClipboardUrl = _clipboardBannerUrl.value
        _clipboardBannerUrl.value = null
    }

    fun downloadFromClipboardBanner() {
        val url = _clipboardBannerUrl.value ?: return
        dismissedClipboardUrl = url
        _clipboardBannerUrl.value = null
        _searchQuery.value = url
        BetterTubeTelemetry.registerSourceSurface(url, TelemetrySourceSurface.ClipboardBanner)
        BetterTubeTelemetry.trackFeatureUsed("clipboard_banner_download", surface = "search")
        fetchAndOpenQualitySheet(url)
    }

    fun ensureYouTubeLoaded() {
        val scopeKey = currentScopeKey()
        val cached = FeedCacheStore.get<List<FeedVideoItem>>("${YtDlpFeedRepository.YOUTUBE_CACHE_PREFIX}$scopeKey")
        if (cached != null && cached.data.isNotEmpty() && _youtubeFeedState.value !is FeedUiState.Success) {
            _youtubeFeedState.value = FeedUiState.Success(cached.data)
        }
        if (_youtubeFeedState.value is FeedUiState.Idle || (cached != null && !cached.isFresh)) {
            refreshYouTubeFeed(forceRefresh = false)
        }
    }

    fun refreshYouTubeFeed(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            val hasData = _youtubeFeedState.value is FeedUiState.Success
            if (!hasData || forceRefresh) {
                if (!hasData) _youtubeFeedState.value = FeedUiState.Loading
            }
            feedRepository
                .youtubeFeed()
                .onSuccess { items ->
                    _youtubeFeedState.value = FeedUiState.Success(items)
                    items.firstOrNull()?.let { featured ->
                        NotificationUtil.notifyRecommendedContent(
                            title = App.context.getString(R.string.notification_recommended_title),
                            text = featured.title,
                            targetUrl = featured.url,
                        )
                    }
                }
                .onFailure { th ->
                    if (_youtubeFeedState.value !is FeedUiState.Success || forceRefresh) {
                        _youtubeFeedState.value =
                            FeedUiState.Error(
                                BrokenSiteReportUtil.formatUserFriendlyError(App.context, th.message)
                            )
                    }
                }
        }
    }

    fun ensureMusicLoaded() {
        val scopeKey = currentScopeKey()
        val cached = FeedCacheStore.get<MusicFeedContent>("${YtDlpFeedRepository.MUSIC_CACHE_PREFIX}$scopeKey")
        if (cached != null && _musicFeedState.value !is FeedUiState.Success) {
            _musicFeedState.value = FeedUiState.Success(cached.data)
        }
        if (_musicFeedState.value is FeedUiState.Idle || (cached != null && !cached.isFresh)) {
            refreshMusicFeed(forceRefresh = false)
        }
    }

    fun refreshMusicFeed(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            val hasData = _musicFeedState.value is FeedUiState.Success
            if (!hasData) _musicFeedState.value = FeedUiState.Loading
            feedRepository
                .musicFeed()
                .onSuccess { content ->
                    _musicFeedState.value = FeedUiState.Success(content)
                    val featured =
                        content.charts.firstOrNull()
                            ?: content.songMixes.firstOrNull()
                            ?: content.trendingSongs.firstOrNull()
                    featured?.let { song ->
                        NotificationUtil.notifyRecommendedContent(
                            title = App.context.getString(R.string.notification_recommended_title),
                            text = song.title,
                            targetUrl = song.url,
                        )
                    }
                }
                .onFailure { th ->
                    if (_musicFeedState.value !is FeedUiState.Success || forceRefresh) {
                        _musicFeedState.value =
                            FeedUiState.Error(
                                BrokenSiteReportUtil.formatUserFriendlyError(App.context, th.message)
                            )
                    }
                }
        }
    }

    fun onMusicQueryChanged(value: String) {
        _musicSearchQuery.value = value
        if (value.isBlank()) {
            musicSearchJob?.cancel()
            _selectedMusicMoodId.value = null
            _musicSearchState.value = MusicSearchUiState.Idle
        }
    }

    fun submitMusicSearch(rawInput: String = _musicSearchQuery.value) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            clearMusicSearch()
            return
        }
        val extractedUrl = extractSupportedUrl(trimmed)
        if (extractedUrl != null) {
            fetchAndOpenQualitySheet(extractedUrl)
            return
        }
        _selectedMusicMoodId.value = null
        runMusicSearch(trimmed)
    }

    fun selectMusicMood(mood: MusicMoodCategory?) {
        if (mood == null || _selectedMusicMoodId.value == mood.id) {
            clearMusicSearch()
            return
        }
        BetterTubeTelemetry.trackFeatureUsed("music_mood_filter", surface = "music_feed")
        _selectedMusicMoodId.value = mood.id
        _musicSearchQuery.value = mood.query
        runMusicSearch(mood.query)
    }

    fun clearMusicSearch() {
        musicSearchJob?.cancel()
        _selectedMusicMoodId.value = null
        _musicSearchQuery.value = ""
        _musicSearchState.value = MusicSearchUiState.Idle
    }

    private fun runMusicSearch(query: String) {
        musicSearchJob?.cancel()
        musicSearchJob =
            viewModelScope.launch {
                _musicSearchState.value = MusicSearchUiState.Loading(query)
                feedRepository
                    .searchMusic(query)
                    .onSuccess { result ->
                        _musicSearchState.value = MusicSearchUiState.Results(result)
                    }
                    .onFailure { th ->
                        _musicSearchState.value =
                            MusicSearchUiState.Error(
                                query = query,
                                message =
                                    BrokenSiteReportUtil.formatUserFriendlyError(
                                        App.context,
                                        th.message,
                                    ),
                            )
                    }
            }
    }

    fun toggleMixesExpanded() {
        _mixesExpanded.update { !it }
    }

    fun ensureSubLoaded() {
        val scopeKey = currentScopeKey()
        val cached = FeedCacheStore.get<SubscriptionFeedContent>("${YtDlpFeedRepository.SUB_CACHE_PREFIX}$scopeKey")
        if (cached != null && _subFeedState.value !is FeedUiState.Success) {
            _subFeedState.value = FeedUiState.Success(cached.data)
        }
        if (_subFeedState.value is FeedUiState.Idle || (cached != null && !cached.isFresh)) {
            refreshSubFeed(forceRefresh = false)
        }
    }

    fun refreshSubFeed(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            val hasData = _subFeedState.value is FeedUiState.Success
            if (!hasData) _subFeedState.value = FeedUiState.Loading
            feedRepository
                .subscriptions()
                .onSuccess { content -> _subFeedState.value = FeedUiState.Success(content) }
                .onFailure { th ->
                    if (_subFeedState.value !is FeedUiState.Success || forceRefresh) {
                        _subFeedState.value =
                            FeedUiState.Error(
                                BrokenSiteReportUtil.formatUserFriendlyError(App.context, th.message)
                            )
                    }
                }
        }
    }

    fun toggleSelectedSubChannel(channel: SubscribedChannel) {
        _selectedSubChannelId.update { current ->
            if (current == channel.id) null else channel.id
        }
    }

    fun openQualitySheetForVideo(item: FeedVideoItem) {
        BetterTubeTelemetry.registerSourceSurface(item.url, TelemetrySourceSurface.YouTubeFeed)
        qualityCoordinator.fetchAndOpen(item.url, preferAudio = false)
    }

    fun openQualitySheetForSong(item: FeedMusicItem) {
        BetterTubeTelemetry.registerSourceSurface(item.url, TelemetrySourceSurface.MusicFeed)
        qualityCoordinator.fetchAndOpen(item.url, preferAudio = true)
    }

    fun fetchAndOpenQualitySheet(url: String) {
        qualityCoordinator.fetchAndOpen(url, preferAudio = false)
    }

    fun retryFetchQualitySheet(url: String) {
        qualityCoordinator.fetchAndOpen(url, preferAudio = false, forceRefresh = true)
    }

    fun loadImportedPlaylist(document: ImportedPlaylistDocument) {
        BetterTubeTelemetry.trackFeatureUsed("playlist_import_metrolist", surface = "download_tab")
        qualityCoordinator.loadImportedPlaylist(document)
    }

    fun fetchAndOpenFromBrowser(
        url: String,
        preferAudio: Boolean,
        headers: BrowserHeaderOverrides,
    ) {
        BetterTubeTelemetry.registerSourceSurface(url, TelemetrySourceSurface.InAppBrowser)
        BetterTubeTelemetry.trackFeatureUsed("in_app_browser_capture", surface = "in_app_browser")
        qualityCoordinator.fetchAndOpen(
            url = url,
            preferAudio = preferAudio,
            headers = headers,
        )
    }

    fun startDirectBrowserDownload(
        mediaUrl: String,
        title: String,
        extension: String,
        isAudioOnly: Boolean,
        sizeBytes: Long?,
        headers: BrowserHeaderOverrides,
    ) {
        qualityCoordinator.startDirectBrowserDownload(
            mediaUrl = mediaUrl,
            title = title,
            extension = extension,
            isAudioOnly = isAudioOnly,
            sizeBytes = sizeBytes,
            headers = headers,
        )
    }

    fun selectFormatOption(option: DownloadFormatOption) {
        qualityCoordinator.selectFormatOption(option)
    }

    fun openMoreFormats() = qualityCoordinator.openMoreFormats()

    fun openSubtitles() = qualityCoordinator.openSubtitles()

    fun navigateBackInSheet(): Boolean = qualityCoordinator.navigateBackInSheet()

    fun toggleSubtitleLanguage(code: String) = qualityCoordinator.toggleSubtitleLanguage(code)

    fun clearSelectedSubtitles() = qualityCoordinator.clearSelectedSubtitles()

    fun dismissQualitySheet() = qualityCoordinator.dismissQualitySheet()

    fun startSelectedDownload() = qualityCoordinator.startSelectedDownload()

    fun dismissDownloadStartedDialog() = qualityCoordinator.dismissDownloadStartedDialog()

    fun togglePlaylistSelectAll() = qualityCoordinator.togglePlaylistSelectAll()

    fun togglePlaylistItem(playlistIndex: Int) =
        qualityCoordinator.togglePlaylistItem(playlistIndex)

    fun openPlaylistQualitySheet() = qualityCoordinator.openPlaylistQualitySheet()

    fun closePlaylistScreen() = qualityCoordinator.closePlaylistScreen()

    fun toggleGalleryItem(itemId: String) = qualityCoordinator.toggleGalleryItem(itemId)

    fun toggleGallerySelectAll() = qualityCoordinator.toggleGallerySelectAll()

    fun toggleGalleryConvertToGif() = qualityCoordinator.toggleGalleryConvertToGif()

    fun toggleGalleryIncludeAudio() = qualityCoordinator.toggleGalleryIncludeAudio()

    private fun extractSupportedUrl(input: String): String? =
        extractUrlFromSharedText(input)
}
