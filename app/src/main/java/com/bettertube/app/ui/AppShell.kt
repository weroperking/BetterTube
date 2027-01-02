package com.bettertube.app.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bettertube.app.R
import com.bettertube.app.data.FeedMusicItem
import com.bettertube.app.data.FeedVideoItem
import com.bettertube.app.data.LibraryPlaylistCollage
import com.bettertube.app.data.MusicFeedContent
import com.bettertube.app.data.MusicMoodCategory
import com.bettertube.app.data.PlatformCatalog
import com.bettertube.app.data.PlatformInfo
import com.bettertube.app.data.SubscribedChannel
import com.bettertube.app.data.SubscriptionFeedContent
import com.bettertube.app.ui.common.LocalWindowWidthState
import com.bettertube.app.ui.page.account.AccountUiEvent
import com.bettertube.app.ui.page.account.AccountViewModel
import com.bettertube.app.ui.page.account.YouTubeSignInScreen
import com.bettertube.app.ui.page.browser.InAppBrowserScreen
import com.bettertube.app.ui.page.browser.SniffedMediaItem
import com.bettertube.app.ui.page.download.BrowserHeaderOverrides
import com.bettertube.app.ui.page.download.DownloadFormatOption
import com.bettertube.app.ui.page.download.DownloadStartedDialog
import com.bettertube.app.ui.page.download.DownloadTabViewModel
import com.bettertube.app.ui.page.download.FeedUiState
import com.bettertube.app.ui.page.download.FormatCatalog
import com.bettertube.app.ui.page.download.HowToDownloadScreen
import com.bettertube.app.ui.page.download.MorePlatformsTab
import com.bettertube.app.ui.page.download.MusicFeedTab
import com.bettertube.app.ui.page.download.MusicSearchUiState
import com.bettertube.app.ui.page.download.PlaylistDownloadScreen
import com.bettertube.app.ui.page.download.PlaylistSelectionState
import com.bettertube.app.ui.page.download.QualityPickerSheet
import com.bettertube.app.ui.page.download.QualitySheetState
import com.bettertube.app.ui.page.download.QualitySheetStep
import com.bettertube.app.ui.page.download.SearchTabScreen
import com.bettertube.app.ui.page.download.SearchUiState
import com.bettertube.app.ui.page.download.SubFeedTab
import com.bettertube.app.ui.page.download.YouTubeFeedTab
import com.bettertube.app.ui.page.play.PlayTabScreen
import com.bettertube.app.ui.page.settings.RegionSettingsScreen
import com.bettertube.app.ui.page.settings.SettingsTabRoot
import com.bettertube.app.ui.components.AppOpenMascotOverlay
import com.bettertube.app.ui.components.InternalMediaViewerDialog
import com.bettertube.app.ui.components.MediaViewerItem
import com.bettertube.app.ui.components.OtaUpdateDialog
import com.bettertube.app.ui.components.SearchBackgroundMosaic
import com.bettertube.app.ui.components.UserJotWidgetView
import com.bettertube.app.ui.components.player.BetterTubeMiniPlayerBar
import com.bettertube.app.ui.page.download.YouTubeWatchScreen
import com.bettertube.app.player.AudioStreamCache
import com.bettertube.app.player.BetterTubePlayerController
import com.bettertube.app.player.MiniPlayerTrack
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.AccountAuthManager
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MetroListPlaylistParser
import com.bettertube.app.util.NetworkUtil
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.PreferenceUtil.getInt
import com.bettertube.app.util.PreferenceUtil.updateInt
import com.bettertube.app.util.RegionCatalog
import com.bettertube.app.util.UpdateUtil
import com.bettertube.app.util.UserJotManager
import com.bettertube.app.util.WELCOME_DIALOG
import com.bettertube.app.util.telemetry.BetterTubeTelemetry
import com.bettertube.app.util.telemetry.TelemetryConfusionSignal
import com.bettertube.app.util.telemetry.TelemetryFlowName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel

enum class BottomTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    Download(
        labelRes = R.string.nav_download,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search,
        testTag = "bottom_tab_download",
    ),
    Play(
        labelRes = R.string.nav_play,
        selectedIcon = Icons.Filled.VideoLibrary,
        unselectedIcon = Icons.Outlined.VideoLibrary,
        testTag = "bottom_tab_play",
    ),
    Settings(
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "bottom_tab_settings",
    ),
}

enum class DownloadTopTab(
    val labelRes: Int,
    val testTag: String,
) {
    Search(R.string.tab_search, "top_tab_search"),
    YouTube(R.string.tab_youtube, "top_tab_youtube"),
    Music(R.string.tab_music, "top_tab_music"),
    More(R.string.tab_more, "top_tab_more"),
    Sub(R.string.tab_sub, "top_tab_sub"),
}

@Composable
fun BetterTubeAppShell(
    modifier: Modifier = Modifier,
    requestedTab: BottomTab? = null,
    onRequestedTabConsumed: () -> Unit = {},
    requestedUrl: String? = null,
    onRequestedUrlConsumed: () -> Unit = {},
    requestedVaultToken: Int = 0,
    requestedVaultCategory: MediaItemCategory? = null,
    onRequestedVaultConsumed: () -> Unit = {},
    requestedOpenAudioPlayerToken: Int = 0,
    onRequestedOpenAudioPlayerConsumed: () -> Unit = {},
    downloadTabViewModel: DownloadTabViewModel = koinViewModel(),
    accountViewModel: AccountViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val windowInfo = LocalWindowInfo.current
    val shellScope = rememberCoroutineScope()
    var hasRequestedAudioNotifPerm by rememberSaveable { mutableStateOf(false) }
    val audioNotificationPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }
    val ensureAudioNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasRequestedAudioNotifPerm) {
            val granted =
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                hasRequestedAudioNotifPerm = true
                runCatching {
                    audioNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }
    var showYouTubeSignIn by rememberSaveable { mutableStateOf(false) }
    var signInClearExisting by rememberSaveable { mutableStateOf(false) }
    val showWelcomeDialog = false
    var showAppOpenSplash by rememberSaveable { mutableStateOf(false) }

    val mandatoryUpdateState by UpdateUtil.mandatoryUpdateState.collectAsStateWithLifecycle()
    val isMandatoryUpdateBlocking =
        mandatoryUpdateState is UpdateUtil.MandatoryUpdateUiState.Available
    val qualitySheetState by downloadTabViewModel.qualitySheetState.collectAsStateWithLifecycle()
    val playlistSelectionState by
        downloadTabViewModel.playlistSelectionState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        UpdateUtil.checkMandatoryUpdateIfNeeded(context)
    }

    LaunchedEffect(requestedUrl, isMandatoryUpdateBlocking) {
        if (!isMandatoryUpdateBlocking) {
            val target = requestedUrl?.trim().orEmpty()
            if (target.isNotEmpty()) {
                showAppOpenSplash = false
                downloadTabViewModel.fetchAndOpenQualitySheet(target)
                onRequestedUrlConsumed()
            }
        }
    }

    LaunchedEffect(
        windowInfo.isWindowFocused,
        showAppOpenSplash,
        showWelcomeDialog,
        showYouTubeSignIn,
        isMandatoryUpdateBlocking,
        qualitySheetState,
        playlistSelectionState,
    ) {
        if (
            windowInfo.isWindowFocused &&
                !isMandatoryUpdateBlocking &&
                !showAppOpenSplash &&
                !showWelcomeDialog &&
                !showYouTubeSignIn &&
                qualitySheetState is QualitySheetState.Hidden &&
                playlistSelectionState == null
        ) {
            val clipboard =
                context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val autoUrl = downloadTabViewModel.consumeClipboardForAutoPrompt(clipboard)
            if (autoUrl != null) {
                downloadTabViewModel.fetchAndOpenQualitySheet(autoUrl)
            }
        }
    }

    DisposableEffect(
        lifecycleOwner,
        downloadTabViewModel,
        showWelcomeDialog,
        showYouTubeSignIn,
        isMandatoryUpdateBlocking,
    ) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                UpdateUtil.onResumeCheckInstallPermission(context)
                shellScope.launch { UpdateUtil.checkMandatoryUpdateIfNeeded(context) }

                val clipboard =
                    context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val blocking =
                    isMandatoryUpdateBlocking ||
                        (UpdateUtil.mandatoryUpdateState.value is
                            UpdateUtil.MandatoryUpdateUiState.Available)
                val canAutoPrompt =
                    !blocking &&
                        !showAppOpenSplash &&
                        !showWelcomeDialog &&
                        !showYouTubeSignIn &&
                        downloadTabViewModel.qualitySheetState.value is QualitySheetState.Hidden &&
                        downloadTabViewModel.playlistSelectionState.value == null
                if (canAutoPrompt) {
                    val autoUrl = downloadTabViewModel.consumeClipboardForAutoPrompt(clipboard)
                    if (autoUrl != null) {
                        downloadTabViewModel.fetchAndOpenQualitySheet(autoUrl)
                        return@LifecycleEventObserver
                    }
                }
                downloadTabViewModel.checkClipboardOnResume(clipboard)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(accountViewModel) {
        accountViewModel.events.collect { event ->
            when (event) {
                is AccountUiEvent.ToastMessage -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }
                AccountUiEvent.SignInSucceeded -> {
                    showYouTubeSignIn = false
                    downloadTabViewModel.refreshSubFeed()
                }
                AccountUiEvent.SignedOut -> {
                    downloadTabViewModel.refreshSubFeed()
                }
            }
        }
    }

    val searchQuery by downloadTabViewModel.searchQuery.collectAsStateWithLifecycle()
    val clipboardBannerUrl by downloadTabViewModel.clipboardBannerUrl.collectAsStateWithLifecycle()
    val searchState by downloadTabViewModel.searchState.collectAsStateWithLifecycle()
    val youtubeFeedState by downloadTabViewModel.youtubeFeedState.collectAsStateWithLifecycle()
    val musicFeedState by downloadTabViewModel.musicFeedState.collectAsStateWithLifecycle()
    val mixesExpanded by downloadTabViewModel.mixesExpanded.collectAsStateWithLifecycle()
    val subFeedState by downloadTabViewModel.subFeedState.collectAsStateWithLifecycle()
    val selectedSubChannelId by
        downloadTabViewModel.selectedSubChannelId.collectAsStateWithLifecycle()
    val isSavingAccountSession by accountViewModel.isSavingSession.collectAsStateWithLifecycle()
    val qualitySheetStep by downloadTabViewModel.qualitySheetStep.collectAsStateWithLifecycle()
    val selectedOption by downloadTabViewModel.selectedFormat.collectAsStateWithLifecycle()
    val selectedSubtitleCodes by
        downloadTabViewModel.selectedSubtitleCodes.collectAsStateWithLifecycle()
    val showDownloadStartedDialog by
        downloadTabViewModel.showDownloadStartedDialog.collectAsStateWithLifecycle()
    val isSearchActive by downloadTabViewModel.isSearchActive.collectAsStateWithLifecycle()
    val hotSearches by downloadTabViewModel.hotSearches.collectAsStateWithLifecycle()
    val searchSuggestions by downloadTabViewModel.searchSuggestions.collectAsStateWithLifecycle()
    val musicSearchQuery by downloadTabViewModel.musicSearchQuery.collectAsStateWithLifecycle()
    val musicSearchState by downloadTabViewModel.musicSearchState.collectAsStateWithLifecycle()
    val selectedMusicMoodId by downloadTabViewModel.selectedMusicMoodId.collectAsStateWithLifecycle()
    val appSettings by PreferenceUtil.AppSettingsStateFlow.collectAsStateWithLifecycle()
    val activeRegionLabel =
        remember(appSettings.contentRegion) {
            RegionCatalog.displayNameForCode(PreferenceUtil.resolveEffectiveRegionCode())
        }

    val importPlaylistLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                shellScope.launch {
                    val parsed =
                        withContext(Dispatchers.IO) {
                            MetroListPlaylistParser.parseFromUri(context, uri)
                        }
                    if (parsed != null && parsed.tracks.isNotEmpty()) {
                        downloadTabViewModel.loadImportedPlaylist(parsed)
                    } else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.playlist_import_empty_error),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }

    BetterTubeShellContent(
        modifier = modifier,
        requestedTab = requestedTab,
        onRequestedTabConsumed = onRequestedTabConsumed,
        requestedVaultToken = requestedVaultToken,
        requestedVaultCategory = requestedVaultCategory,
        onRequestedVaultConsumed = onRequestedVaultConsumed,
        requestedOpenAudioPlayerToken = requestedOpenAudioPlayerToken,
        onRequestedOpenAudioPlayerConsumed = onRequestedOpenAudioPlayerConsumed,
        showWelcomeDialog = false,
        showAppOpenSplash = showAppOpenSplash && !isMandatoryUpdateBlocking,
        onFinishAppOpenSplash = { showAppOpenSplash = false },
        onDismissWelcomeDialog = {
            WELCOME_DIALOG.updateInt(0)
            showAppOpenSplash = false
        },
        mandatoryUpdateState = mandatoryUpdateState,
        onStartMandatoryUpdate = { UpdateUtil.startMandatoryApkDownload(context) },
        onInstallMandatoryUpdate = {
            val apkFile =
                (mandatoryUpdateState as? UpdateUtil.MandatoryUpdateUiState.Available)
                    ?.readyApkFile
            UpdateUtil.triggerInstallOrRequestPermission(context, apkFile)
        },
        searchQuery = searchQuery,
        clipboardBannerUrl = clipboardBannerUrl,
        searchState = searchState,
        youtubeFeedState = youtubeFeedState,
        musicFeedState = musicFeedState,
        mixesExpanded = mixesExpanded,
        subFeedState = subFeedState,
        selectedSubChannelId = selectedSubChannelId,
        isSearchActive = isSearchActive,
        hotSearches = hotSearches,
        searchSuggestions = searchSuggestions,
        musicSearchQuery = musicSearchQuery,
        musicSearchState = musicSearchState,
        selectedMusicMoodId = selectedMusicMoodId,
        activeRegionLabel = activeRegionLabel,
        qualitySheetState = qualitySheetState,
        playlistSelectionState = playlistSelectionState,
        qualitySheetStep = qualitySheetStep,
        selectedOption = selectedOption,
        selectedSubtitleCodes = selectedSubtitleCodes,
        showDownloadStartedDialog = showDownloadStartedDialog,
        showYouTubeSignIn = showYouTubeSignIn,
        signInClearExisting = signInClearExisting,
        isSavingAccountSession = isSavingAccountSession,
        onQueryChange = downloadTabViewModel::onQueryChanged,
        onSubmitQuery = { downloadTabViewModel.submitQuery() },
        onClearSearch = downloadTabViewModel::clearSearch,
        onActivateSearch = downloadTabViewModel::activateSearch,
        onDeactivateSearch = downloadTabViewModel::deactivateSearch,
        onSelectHotSearch = { selected ->
            downloadTabViewModel.onQueryChanged(selected)
            downloadTabViewModel.submitQuery()
        },
        onDismissClipboardBanner = downloadTabViewModel::dismissClipboardBanner,
        onAcceptClipboardBanner = downloadTabViewModel::downloadFromClipboardBanner,
        onEnsureYouTubeLoaded = downloadTabViewModel::ensureYouTubeLoaded,
        onRefreshYouTube = downloadTabViewModel::refreshYouTubeFeed,
        onEnsureMusicLoaded = downloadTabViewModel::ensureMusicLoaded,
        onRefreshMusic = downloadTabViewModel::refreshMusicFeed,
        onToggleMixes = downloadTabViewModel::toggleMixesExpanded,
        onMusicQueryChanged = downloadTabViewModel::onMusicQueryChanged,
        onSubmitMusicSearch = { downloadTabViewModel.submitMusicSearch() },
        onClearMusicSearch = downloadTabViewModel::clearMusicSearch,
        onSelectMusicMood = downloadTabViewModel::selectMusicMood,
        onEnsureSubLoaded = downloadTabViewModel::ensureSubLoaded,
        onRefreshSub = downloadTabViewModel::refreshSubFeed,
        onSubChannelClick = downloadTabViewModel::toggleSelectedSubChannel,
        onOpenYouTubeSignIn = { clearExisting ->
            signInClearExisting = clearExisting
            showYouTubeSignIn = true
        },
        onCompleteYouTubeSignIn = accountViewModel::completeWebViewSignIn,
        onCloseYouTubeSignIn = { showYouTubeSignIn = false },
        onVideoClick = downloadTabViewModel::openQualitySheetForVideo,
        onSongClick = downloadTabViewModel::openQualitySheetForSong,
        onPlayMusicSong = { song ->
            ensureAudioNotificationPermission()
            val cached = AudioStreamCache.get(song.url)
            val track =
                MiniPlayerTrack(
                    id = song.id,
                    title = song.title,
                    artist = song.artistName.ifBlank { song.playCountText },
                    artworkUrl = song.artworkUrl.orEmpty(),
                    sourceUri = cached?.url ?: AudioStreamCache.buildLazyMusicUri(song.url),
                    pageUrl = song.url,
                    httpHeaders = cached?.headers.orEmpty(),
                )
            BetterTubeTelemetry.trackFeatureUsed("audio_player_play", surface = "music_feed")
            BetterTubePlayerController.playTrack(
                context = context,
                track = track,
                queue = listOf(track),
                autoPlay = true,
            )
        },
        onPlayMusicSongQueue = { song, queueSongs ->
            ensureAudioNotificationPermission()
            val sourceList = if (queueSongs.any { it.id == song.id }) queueSongs else listOf(song)
            val miniQueue =
                sourceList.map { entry ->
                    val cached = AudioStreamCache.get(entry.url)
                    MiniPlayerTrack(
                        id = entry.id,
                        title = entry.title,
                        artist = entry.artistName.ifBlank { entry.playCountText },
                        artworkUrl = entry.artworkUrl.orEmpty(),
                        sourceUri = cached?.url ?: AudioStreamCache.buildLazyMusicUri(entry.url),
                        pageUrl = entry.url,
                        httpHeaders = cached?.headers.orEmpty(),
                    )
                }
            val activeTrack = miniQueue.firstOrNull { it.id == song.id } ?: miniQueue.first()
            BetterTubePlayerController.playTrack(
                context = context,
                track = activeTrack,
                queue = miniQueue,
                autoPlay = true,
            )
        },
        onOpenUrlForDownload = downloadTabViewModel::fetchAndOpenQualitySheet,
        onOpenUrlFromBrowser = downloadTabViewModel::fetchAndOpenFromBrowser,
        onDirectDownloadFromBrowser = { item, headers ->
            downloadTabViewModel.startDirectBrowserDownload(
                mediaUrl = item.url,
                title = item.title,
                extension = item.mediaType.defaultExtension,
                isAudioOnly = item.mediaType.isAudioOnly,
                sizeBytes = item.sizeBytes,
                headers = headers,
            )
        },
        onSelectOption = downloadTabViewModel::selectFormatOption,
        onOpenMoreFormats = downloadTabViewModel::openMoreFormats,
        onOpenSubtitles = downloadTabViewModel::openSubtitles,
        onNavigateBackInSheet = downloadTabViewModel::navigateBackInSheet,
        onToggleSubtitle = downloadTabViewModel::toggleSubtitleLanguage,
        onClearSubtitles = downloadTabViewModel::clearSelectedSubtitles,
        onDownloadSelected = downloadTabViewModel::startSelectedDownload,
        onRetryFetchMetadata = downloadTabViewModel::retryFetchQualitySheet,
        onDismissQualitySheet = downloadTabViewModel::dismissQualitySheet,
        onDismissDownloadStartedDialog = downloadTabViewModel::dismissDownloadStartedDialog,
        onClosePlaylist = downloadTabViewModel::closePlaylistScreen,
        onTogglePlaylistSelectAll = downloadTabViewModel::togglePlaylistSelectAll,
        onTogglePlaylistItem = downloadTabViewModel::togglePlaylistItem,
        onOpenPlaylistQualitySheet = downloadTabViewModel::openPlaylistQualitySheet,
        onToggleGalleryItem = downloadTabViewModel::toggleGalleryItem,
        onToggleGallerySelectAll = downloadTabViewModel::toggleGallerySelectAll,
        onToggleGalleryConvertToGif = downloadTabViewModel::toggleGalleryConvertToGif,
        onToggleGalleryIncludeAudio = downloadTabViewModel::toggleGalleryIncludeAudio,
        onImportPlaylistClick = {
            importPlaylistLauncher.launch(
                arrayOf(
                    "text/csv",
                    "text/comma-separated-values",
                    "application/csv",
                    "audio/x-mpegurl",
                    "audio/mpegurl",
                    "application/x-mpegurl",
                    "application/vnd.apple.mpegurl",
                    "text/plain",
                    "*/*",
                )
            )
        },
    )
}

@Composable
private fun BetterTubeShellContent(
    searchQuery: String,
    clipboardBannerUrl: String?,
    searchState: SearchUiState,
    youtubeFeedState: FeedUiState<List<FeedVideoItem>>,
    musicFeedState: FeedUiState<MusicFeedContent>,
    mixesExpanded: Boolean,
    subFeedState: FeedUiState<SubscriptionFeedContent>,
    selectedSubChannelId: String?,
    isSearchActive: Boolean = false,
    hotSearches: List<String> = emptyList(),
    searchSuggestions: List<String> = emptyList(),
    musicSearchQuery: String = "",
    musicSearchState: MusicSearchUiState = MusicSearchUiState.Idle,
    selectedMusicMoodId: String? = null,
    activeRegionLabel: String = "",
    qualitySheetState: QualitySheetState,
    playlistSelectionState: PlaylistSelectionState?,
    qualitySheetStep: QualitySheetStep,
    selectedOption: DownloadFormatOption,
    selectedSubtitleCodes: Set<String>,
    showDownloadStartedDialog: Boolean,
    showYouTubeSignIn: Boolean,
    signInClearExisting: Boolean,
    isSavingAccountSession: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: () -> Unit,
    onClearSearch: () -> Unit,
    onActivateSearch: () -> Unit = {},
    onDeactivateSearch: () -> Unit = {},
    onSelectHotSearch: (String) -> Unit = {},
    onDismissClipboardBanner: () -> Unit,
    onAcceptClipboardBanner: () -> Unit,
    onEnsureYouTubeLoaded: () -> Unit,
    onRefreshYouTube: () -> Unit,
    onEnsureMusicLoaded: () -> Unit,
    onRefreshMusic: () -> Unit,
    onToggleMixes: () -> Unit,
    onMusicQueryChanged: (String) -> Unit = {},
    onSubmitMusicSearch: () -> Unit = {},
    onClearMusicSearch: () -> Unit = {},
    onSelectMusicMood: (MusicMoodCategory?) -> Unit = {},
    onEnsureSubLoaded: () -> Unit,
    onRefreshSub: () -> Unit,
    onSubChannelClick: (SubscribedChannel) -> Unit,
    onOpenYouTubeSignIn: (clearExisting: Boolean) -> Unit,
    onCompleteYouTubeSignIn: (displayName: String?, avatarUrl: String?) -> Unit,
    onCloseYouTubeSignIn: () -> Unit,
    onVideoClick: (FeedVideoItem) -> Unit,
    onSongClick: (FeedMusicItem) -> Unit,
    onPlayMusicSong: (FeedMusicItem) -> Unit = onSongClick,
    onPlayMusicSongQueue: ((FeedMusicItem, List<FeedMusicItem>) -> Unit)? = null,
    onOpenUrlForDownload: (String) -> Unit,
    onOpenUrlFromBrowser: (url: String, preferAudio: Boolean, headers: BrowserHeaderOverrides) -> Unit,
    onDirectDownloadFromBrowser: (item: SniffedMediaItem, headers: BrowserHeaderOverrides) -> Unit,
    onSelectOption: (DownloadFormatOption) -> Unit,
    onOpenMoreFormats: () -> Unit,
    onOpenSubtitles: () -> Unit,
    onNavigateBackInSheet: () -> Boolean,
    onToggleSubtitle: (String) -> Unit,
    onClearSubtitles: () -> Unit,
    onDownloadSelected: () -> Unit,
    onRetryFetchMetadata: (String) -> Unit,
    onDismissQualitySheet: () -> Unit,
    onDismissDownloadStartedDialog: () -> Unit,
    onClosePlaylist: () -> Unit,
    onTogglePlaylistSelectAll: () -> Unit,
    onTogglePlaylistItem: (Int) -> Unit,
    onOpenPlaylistQualitySheet: () -> Unit,
    onToggleGalleryItem: (String) -> Unit = {},
    onToggleGallerySelectAll: () -> Unit = {},
    onToggleGalleryConvertToGif: () -> Unit = {},
    onToggleGalleryIncludeAudio: () -> Unit = {},
    onImportPlaylistClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    requestedTab: BottomTab? = null,
    onRequestedTabConsumed: () -> Unit = {},
    requestedVaultToken: Int = 0,
    requestedVaultCategory: MediaItemCategory? = null,
    onRequestedVaultConsumed: () -> Unit = {},
    requestedOpenAudioPlayerToken: Int = 0,
    onRequestedOpenAudioPlayerConsumed: () -> Unit = {},
    showWelcomeDialog: Boolean = false,
    showAppOpenSplash: Boolean = false,
    onFinishAppOpenSplash: () -> Unit = {},
    onDismissWelcomeDialog: () -> Unit = {},
    mandatoryUpdateState: UpdateUtil.MandatoryUpdateUiState =
        UpdateUtil.MandatoryUpdateUiState.Hidden,
    onStartMandatoryUpdate: () -> Unit = {},
    onInstallMandatoryUpdate: () -> Unit = {},
) {
    var selectedTab by rememberSaveable { mutableStateOf(BottomTab.Download) }
    var activeHowToPlatformName by rememberSaveable { mutableStateOf<String?>(null) }
    var activeBrowserUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var activeWatchVideo by remember { mutableStateOf<FeedVideoItem?>(null) }
    var showRegionSettingsOverlay by rememberSaveable { mutableStateOf(false) }
    var settingsShowsBottomBar by rememberSaveable { mutableStateOf(true) }
    var settingsVaultToken by remember { mutableIntStateOf(0) }
    var settingsVaultCategory by remember { mutableStateOf<MediaItemCategory?>(null) }
    var showActiveAudioViewer by rememberSaveable { mutableStateOf(false) }
    val miniPlayerState by BetterTubePlayerController.state.collectAsStateWithLifecycle()
    val shellContext = LocalContext.current

    LaunchedEffect(requestedOpenAudioPlayerToken) {
        if (requestedOpenAudioPlayerToken > 0) {
            if (BetterTubePlayerController.state.value != null) {
                showActiveAudioViewer = true
            }
            onRequestedOpenAudioPlayerConsumed()
        }
    }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            activeHowToPlatformName = null
            activeBrowserUrl = null
            showRegionSettingsOverlay = false
            onClosePlaylist()
            selectedTab = requestedTab
            onRequestedTabConsumed()
        }
    }

    LaunchedEffect(requestedVaultToken) {
        if (requestedVaultToken > 0) {
            activeHowToPlatformName = null
            activeBrowserUrl = null
            showRegionSettingsOverlay = false
            onClosePlaylist()
            selectedTab = BottomTab.Settings
            settingsVaultCategory = requestedVaultCategory
            settingsVaultToken += 1
            onRequestedVaultConsumed()
        }
    }
    val activeHowToPlatform =
        remember(activeHowToPlatformName) {
            activeHowToPlatformName?.let { idName ->
                PlatformCatalog.platforms.find { it.id.name == idName }
            }
        }
    val saveableStateHolder = rememberSaveableStateHolder()
    val widthSizeClass = LocalWindowWidthState.current
    val useRail = widthSizeClass == WindowWidthSizeClass.Expanded
    val globalAccountState by AccountAuthManager.accountState.collectAsStateWithLifecycle()

    LaunchedEffect(
        selectedTab,
        showYouTubeSignIn,
        activeBrowserUrl,
        activeWatchVideo,
        playlistSelectionState,
        activeHowToPlatform,
        showRegionSettingsOverlay,
        showActiveAudioViewer,
    ) {
        val activeScreen =
            when {
                showYouTubeSignIn -> "youtube_signin"
                activeBrowserUrl != null -> "in_app_browser"
                activeWatchVideo != null -> "youtube_watch"
                playlistSelectionState != null -> "playlist_download"
                activeHowToPlatform != null -> "how_to_download"
                showRegionSettingsOverlay -> "settings_region"
                showActiveAudioViewer -> "audio_player"
                else -> selectedTab.name.lowercase()
            }
        BetterTubeTelemetry.enterScreen(activeScreen)
    }

    LaunchedEffect(showYouTubeSignIn) {
        if (showYouTubeSignIn) {
            BetterTubeTelemetry.startFlow(TelemetryFlowName.YouTubeSignIn, initialStep = "webview_opened")
        }
    }

    // Global UserJot widget mounted across all pages (project ID cmxg9d3lo0f7r0kmwf8f9mpwk)
    Box(modifier = Modifier.size(1.dp).alpha(0f)) {
        UserJotWidgetView(
            accountState = globalAccountState,
            modifier = Modifier.size(1.dp).testTag("global_userjot_widget"),
        )
    }

    if (showYouTubeSignIn) {
        YouTubeSignInScreen(
            clearExistingSession = signInClearExisting,
            isSavingSession = isSavingAccountSession,
            onCompleteSignIn = { name, avatar ->
                BetterTubeTelemetry.completeFlow(TelemetryFlowName.YouTubeSignIn, finalStep = "signed_in")
                BetterTubeTelemetry.trackFeatureUsed("youtube_account_connect", surface = "youtube_signin")
                onCompleteYouTubeSignIn(name, avatar)
            },
            onClose = {
                BetterTubeTelemetry.abandonFlow(TelemetryFlowName.YouTubeSignIn, reason = "closed")
                onCloseYouTubeSignIn()
            },
            modifier = modifier,
        )
    } else if (activeBrowserUrl != null) {
        InAppBrowserScreen(
            initialUrl = activeBrowserUrl.orEmpty(),
            onOpenQualitySheet = onOpenUrlFromBrowser,
            onDirectDownload = onDirectDownloadFromBrowser,
            onClose = {
                BetterTubeTelemetry.abandonFlow(TelemetryFlowName.BrowserSniffer, reason = "closed")
                activeBrowserUrl = null
            },
            modifier = modifier,
        )
    } else if (activeWatchVideo != null) {
        val currentWatch = activeWatchVideo!!
        val allYouTubeVideos =
            (youtubeFeedState as? FeedUiState.Success)?.data.orEmpty()
        val related =
            remember(currentWatch.id, allYouTubeVideos) {
                allYouTubeVideos.filter { it.id != currentWatch.id && !it.isShort }
            }
        YouTubeWatchScreen(
            video = currentWatch,
            relatedVideos = related,
            onSelectRelated = { next -> activeWatchVideo = next },
            onDownloadClick = { target -> onVideoClick(target) },
            onDownloadAudioClick = { target ->
                onOpenUrlFromBrowser(target.url, true, BrowserHeaderOverrides())
            },
            onOpenInBrowser = { rawUrl ->
                activeWatchVideo = null
                activeBrowserUrl = rawUrl
            },
            onClose = { activeWatchVideo = null },
            modifier = modifier,
        )
    } else if (playlistSelectionState != null) {
        PlaylistDownloadScreen(
            state = playlistSelectionState,
            onClose = onClosePlaylist,
            onToggleSelectAll = onTogglePlaylistSelectAll,
            onToggleItem = onTogglePlaylistItem,
            onDownloadClick = onOpenPlaylistQualitySheet,
            modifier = modifier,
        )
    } else if (activeHowToPlatform != null) {
        HowToDownloadScreen(
            platform = activeHowToPlatform,
            onNavigateBack = { activeHowToPlatformName = null },
            onOpenInBrowser = { platform ->
                activeHowToPlatformName = null
                activeBrowserUrl = platform.fallbackUrl
            },
            modifier = modifier,
        )
    } else if (showRegionSettingsOverlay) {
        BackHandler { showRegionSettingsOverlay = false }
        RegionSettingsScreen(
            onNavigateBack = { showRegionSettingsOverlay = false },
            modifier =
                modifier
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding(),
        )
    } else {
        Row(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (useRail) {
                BetterTubeNavRail(
                    selectedTab = selectedTab,
                    onSelectTab = { nextTab ->
                        if (nextTab != selectedTab) BetterTubeTelemetry.recordTabSwitch(nextTab.name.lowercase())
                        selectedTab = nextTab
                    },
                )
            }

            Scaffold(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    val showBottomBar =
                        !useRail && (selectedTab != BottomTab.Settings || settingsShowsBottomBar)
                    Column {
                        val activeMini = miniPlayerState
                        if (activeMini != null) {
                            BetterTubeMiniPlayerBar(
                                state = activeMini,
                                onTogglePlayPause = {
                                    BetterTubePlayerController.togglePlayPause()
                                },
                                onNext = {
                                    BetterTubePlayerController.skipNext()
                                },
                                onDismiss = {
                                    showActiveAudioViewer = false
                                    BetterTubePlayerController.stopAndClear(shellContext)
                                },
                                onOpenFullPlayer = {
                                    showActiveAudioViewer = true
                                },
                            )
                        }
                        if (showBottomBar) {
                            BetterTubeBottomBar(
                                selectedTab = selectedTab,
                                onSelectTab = { nextTab ->
                                    if (nextTab != selectedTab) BetterTubeTelemetry.recordTabSwitch(nextTab.name.lowercase())
                                    selectedTab = nextTab
                                },
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    saveableStateHolder.SaveableStateProvider(key = selectedTab.name) {
                        when (selectedTab) {
                            BottomTab.Download ->
                                DownloadTabContent(
                                    searchQuery = searchQuery,
                                    clipboardBannerUrl = clipboardBannerUrl,
                                    searchState = searchState,
                                    youtubeFeedState = youtubeFeedState,
                                    musicFeedState = musicFeedState,
                                    mixesExpanded = mixesExpanded,
                                    subFeedState = subFeedState,
                                    selectedSubChannelId = selectedSubChannelId,
                                    isSearchActive = isSearchActive,
                                    hotSearches = hotSearches,
                                    searchSuggestions = searchSuggestions,
                                    musicSearchQuery = musicSearchQuery,
                                    musicSearchState = musicSearchState,
                                    selectedMusicMoodId = selectedMusicMoodId,
                                    activeRegionLabel = activeRegionLabel,
                                    onQueryChange = onQueryChange,
                                    onSubmitQuery = onSubmitQuery,
                                    onClearSearch = onClearSearch,
                                    onActivateSearch = onActivateSearch,
                                    onDeactivateSearch = onDeactivateSearch,
                                    onSelectHotSearch = onSelectHotSearch,
                                    onDismissClipboardBanner = onDismissClipboardBanner,
                                    onAcceptClipboardBanner = onAcceptClipboardBanner,
                                    onEnsureYouTubeLoaded = onEnsureYouTubeLoaded,
                                    onRefreshYouTube = onRefreshYouTube,
                                    onEnsureMusicLoaded = onEnsureMusicLoaded,
                                    onRefreshMusic = onRefreshMusic,
                                    onToggleMixes = onToggleMixes,
                                    onMusicQueryChanged = onMusicQueryChanged,
                                    onSubmitMusicSearch = onSubmitMusicSearch,
                                    onClearMusicSearch = onClearMusicSearch,
                                    onSelectMusicMood = onSelectMusicMood,
                                    onOpenRegionSettings = { showRegionSettingsOverlay = true },
                                    onEnsureSubLoaded = onEnsureSubLoaded,
                                    onRefreshSub = onRefreshSub,
                                    onSubChannelClick = onSubChannelClick,
                                    onSignInClick = { onOpenYouTubeSignIn(false) },
                                    onVideoClick = onVideoClick,
                                    onYouTubeVideoWatch = { video -> activeWatchVideo = video },
                                    onSongClick = onSongClick,
                                    onPlayMusicSong = onPlayMusicSong,
                                    onPlayMusicSongQueue = onPlayMusicSongQueue,
                                    onOpenPlatformHowTo = { platform ->
                                        activeHowToPlatformName = platform.id.name
                                    },
                                    onOpenPlatformInBrowser = { platform ->
                                        activeBrowserUrl = platform.fallbackUrl
                                    },
                                    onOpenUrlInBrowser = { rawUrl ->
                                        activeBrowserUrl = rawUrl
                                    },
                                    onPlaylistClick = { playlist ->
                                        onOpenUrlForDownload(playlist.url)
                                    },
                                    onImportPlaylistClick = onImportPlaylistClick,
                                )

                            BottomTab.Play ->
                                PlayTabScreen(
                                    onOpenUrlInBrowser = { rawUrl ->
                                        activeBrowserUrl = rawUrl
                                    },
                                    onDiscoverAndDownload = {
                                        selectedTab = BottomTab.Download
                                    },
                                )
                            BottomTab.Settings ->
                                SettingsTabRoot(
                                    onBottomBarVisibilityChanged = { visible ->
                                        settingsShowsBottomBar = visible
                                    },
                                    onOpenYouTubeSignIn = onOpenYouTubeSignIn,
                                    onOpenUrlForDownload = onOpenUrlForDownload,
                                    requestedVaultToken = settingsVaultToken,
                                    requestedVaultCategory = settingsVaultCategory,
                                    onRequestedVaultConsumed = {
                                        settingsVaultToken = 0
                                        settingsVaultCategory = null
                                    },
                                )
                        }
                    }
                }
            }
        }
    }

    QualityPickerSheet(
        state = qualitySheetState,
        currentStep = qualitySheetStep,
        selectedOption = selectedOption,
        selectedSubtitleCodes = selectedSubtitleCodes,
        onSelectOption = onSelectOption,
        onOpenMoreFormats = onOpenMoreFormats,
        onOpenSubtitles = onOpenSubtitles,
        onNavigateBackInSheet = onNavigateBackInSheet,
        onToggleSubtitle = onToggleSubtitle,
        onClearSubtitles = onClearSubtitles,
        onDownloadClick = onDownloadSelected,
        onRetryFetch = onRetryFetchMetadata,
        onOpenInBrowser = { rawUrl ->
            BetterTubeTelemetry.recordConfusionSignal(
                signal = TelemetryConfusionSignal.SearchErrorToBrowser,
                screenName = "quality_picker",
                targetTag = "open_in_browser_fallback",
            )
            onDismissQualitySheet()
            activeBrowserUrl = rawUrl
        },
        onToggleGalleryItem = onToggleGalleryItem,
        onToggleGallerySelectAll = onToggleGallerySelectAll,
        onToggleGalleryConvertToGif = onToggleGalleryConvertToGif,
        onToggleGalleryIncludeAudio = onToggleGalleryIncludeAudio,
        onDismiss = onDismissQualitySheet,
    )

    val isMandatoryUpdateBlocking =
        mandatoryUpdateState is UpdateUtil.MandatoryUpdateUiState.Available

    if (showDownloadStartedDialog && !isMandatoryUpdateBlocking) {
        DownloadStartedDialog(
            onViewDownloads = {
                onDismissDownloadStartedDialog()
                activeBrowserUrl = null
                selectedTab = BottomTab.Play
            },
            onDismiss = onDismissDownloadStartedDialog,
        )
    }

    if (mandatoryUpdateState is UpdateUtil.MandatoryUpdateUiState.Available) {
        OtaUpdateDialog(
            state = mandatoryUpdateState,
            onStartUpdate = onStartMandatoryUpdate,
            onInstallOrGrantPermission = onInstallMandatoryUpdate,
        )
    }

    AppOpenMascotOverlay(
        visible = showAppOpenSplash,
        onFinished = onFinishAppOpenSplash,
        modifier = Modifier.fillMaxSize(),
    )

    val openMiniState = miniPlayerState
    if (showActiveAudioViewer && openMiniState != null) {
        val viewerItems =
            remember(openMiniState.queue) {
                openMiniState.queue.map { t ->
                    MediaViewerItem(
                        id = t.id,
                        mediaPath = t.sourceUri,
                        title = t.title,
                        subtitle = t.artist.ifBlank { null },
                        category = MediaItemCategory.Music,
                        thumbnailUrl = t.artworkUrl.ifBlank { null },
                    )
                }
            }
        InternalMediaViewerDialog(
            items = viewerItems,
            initialIndex = openMiniState.currentIndex,
            autoPlayInitialItem = openMiniState.isPlaying || openMiniState.isBuffering,
            onDismiss = { showActiveAudioViewer = false },
        )
    } else if (showActiveAudioViewer) {
        showActiveAudioViewer = false
    }
}

@Composable
private fun BetterTubeBottomBar(
    selectedTab: BottomTab,
    onSelectTab: (BottomTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.betterTubeColors.canvas,
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.betterTubeColors.borderSubtle,
            )
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BottomTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val tint =
                        if (selected) MaterialTheme.betterTubeColors.accent
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        modifier =
                            Modifier.weight(1f)
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .selectable(
                                    selected = selected,
                                    role = Role.Tab,
                                    onClick = { onSelectTab(tab) },
                                )
                                .padding(vertical = 8.dp)
                                .testTag(tab.testTag),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = stringResource(tab.labelRes),
                            tint = tint,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(tab.labelRes),
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight =
                                        if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BetterTubeNavRail(
    selectedTab: BottomTab,
    onSelectTab: (BottomTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    NavigationRail(
        modifier = modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding(),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        BottomTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            val tint =
                if (selected) MaterialTheme.betterTubeColors.accent
                else MaterialTheme.colorScheme.onSurfaceVariant
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                modifier = Modifier.testTag(tab.testTag),
                colors =
                    NavigationRailItemDefaults.colors(
                        indicatorColor = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.14f),
                        selectedIconColor = MaterialTheme.betterTubeColors.accent,
                        selectedTextColor = MaterialTheme.betterTubeColors.accent,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                icon = {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = stringResource(tab.labelRes),
                    )
                },
                label = {
                    Text(
                        text = stringResource(tab.labelRes),
                        color = tint,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                },
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        HorizontalDivider(
            modifier = Modifier.width(40.dp).padding(vertical = 8.dp),
            thickness = 1.dp,
            color = MaterialTheme.betterTubeColors.borderSubtle,
        )
        NavigationRailItem(
            selected = false,
            onClick = { UserJotManager.openFeedback(context) },
            modifier = Modifier.testTag("nav_rail_feedback"),
            colors =
                NavigationRailItemDefaults.colors(
                    indicatorColor = Color.Transparent,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            icon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Comment,
                    contentDescription = stringResource(R.string.userjot_footer_feedback),
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.userjot_footer_feedback),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
        NavigationRailItem(
            selected = false,
            onClick = { UserJotManager.openRoadmap(context) },
            modifier = Modifier.testTag("nav_rail_roadmap"),
            colors =
                NavigationRailItemDefaults.colors(
                    indicatorColor = Color.Transparent,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            icon = {
                Icon(
                    imageVector = Icons.Outlined.AltRoute,
                    contentDescription = stringResource(R.string.userjot_footer_roadmap),
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.userjot_footer_roadmap),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
        NavigationRailItem(
            selected = false,
            onClick = { UserJotManager.openUpdates(context) },
            modifier = Modifier.testTag("nav_rail_updates"),
            colors =
                NavigationRailItemDefaults.colors(
                    indicatorColor = Color.Transparent,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            icon = {
                Icon(
                    imageVector = Icons.Outlined.Campaign,
                    contentDescription = stringResource(R.string.userjot_footer_updates),
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.userjot_footer_updates),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun DownloadTabContent(
    searchQuery: String,
    clipboardBannerUrl: String?,
    searchState: SearchUiState,
    youtubeFeedState: FeedUiState<List<FeedVideoItem>>,
    musicFeedState: FeedUiState<MusicFeedContent>,
    mixesExpanded: Boolean,
    subFeedState: FeedUiState<SubscriptionFeedContent>,
    selectedSubChannelId: String?,
    isSearchActive: Boolean,
    hotSearches: List<String>,
    searchSuggestions: List<String> = emptyList(),
    musicSearchQuery: String = "",
    musicSearchState: MusicSearchUiState = MusicSearchUiState.Idle,
    selectedMusicMoodId: String? = null,
    activeRegionLabel: String = "",
    onQueryChange: (String) -> Unit,
    onSubmitQuery: () -> Unit,
    onClearSearch: () -> Unit,
    onActivateSearch: () -> Unit,
    onDeactivateSearch: () -> Unit,
    onSelectHotSearch: (String) -> Unit,
    onDismissClipboardBanner: () -> Unit,
    onAcceptClipboardBanner: () -> Unit,
    onEnsureYouTubeLoaded: () -> Unit,
    onRefreshYouTube: () -> Unit,
    onEnsureMusicLoaded: () -> Unit,
    onRefreshMusic: () -> Unit,
    onToggleMixes: () -> Unit,
    onMusicQueryChanged: (String) -> Unit = {},
    onSubmitMusicSearch: () -> Unit = {},
    onClearMusicSearch: () -> Unit = {},
    onSelectMusicMood: (MusicMoodCategory?) -> Unit = {},
    onOpenRegionSettings: (() -> Unit)? = null,
    onEnsureSubLoaded: () -> Unit,
    onRefreshSub: () -> Unit,
    onSubChannelClick: (SubscribedChannel) -> Unit,
    onSignInClick: () -> Unit,
    onVideoClick: (FeedVideoItem) -> Unit,
    onYouTubeVideoWatch: (FeedVideoItem) -> Unit = onVideoClick,
    onSongClick: (FeedMusicItem) -> Unit,
    onPlayMusicSong: (FeedMusicItem) -> Unit = onSongClick,
    onPlayMusicSongQueue: ((FeedMusicItem, List<FeedMusicItem>) -> Unit)? = null,
    onOpenPlatformHowTo: (PlatformInfo) -> Unit,
    onOpenPlatformInBrowser: (PlatformInfo) -> Unit,
    onOpenUrlInBrowser: (String) -> Unit,
    onPlaylistClick: (LibraryPlaylistCollage) -> Unit = {},
    onImportPlaylistClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val initialOnline = remember(context) { NetworkUtil.isOnline(context) }
    val networkOnline by
        remember(context) { NetworkUtil.observeConnectivity(context) }
            .collectAsStateWithLifecycle(initialValue = initialOnline)
    var retryTick by rememberSaveable { mutableIntStateOf(0) }
    val isOnline =
        remember(networkOnline, retryTick) { networkOnline && NetworkUtil.isOnline(context) }

    val topTabs = DownloadTopTab.entries
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { topTabs.size })
    val scope = rememberCoroutineScope()

    if (isSearchActive) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            SearchTabScreen(
                query = searchQuery,
                searchState = searchState,
                clipboardBannerUrl = clipboardBannerUrl,
                onQueryChange = onQueryChange,
                onSubmitQuery = onSubmitQuery,
                onClearSearch = onClearSearch,
                onDismissClipboardBanner = onDismissClipboardBanner,
                onAcceptClipboardBanner = onAcceptClipboardBanner,
                onVideoClick = onVideoClick,
                onRetrySearch = onSubmitQuery,
                onOpenInBrowser = onOpenUrlInBrowser,
                isSearchActive = true,
                hotSearches = hotSearches,
                searchSuggestions = searchSuggestions,
                onActivateSearch = onActivateSearch,
                onDeactivateSearch = onDeactivateSearch,
                onSelectHotSearch = onSelectHotSearch,
                onViewAllSites = {
                    onDeactivateSearch()
                    scope.launch { pagerState.animateScrollToPage(topTabs.indexOf(DownloadTopTab.More)) }
                },
            )
        }
    } else {
        val showSearchHomeBackdrop =
            pagerState.currentPage == 0 && searchState is SearchUiState.Idle
        Box(modifier = Modifier.fillMaxSize()) {
            if (showSearchHomeBackdrop) {
                SearchBackgroundMosaic(
                    modifier =
                        Modifier.align(Alignment.TopCenter)
                            .testTag("search_hero_backdrop")
                )
            }
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                DownloadTopTabRow(
                    tabs = topTabs,
                    selectedIndex = pagerState.currentPage,
                    onTabSelected = { index ->
                        scope.launch { pagerState.animateScrollToPage(index) }
                    },
                    modifier = Modifier.padding(top = 12.dp),
                )

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize().weight(1f).testTag("download_top_pager"),
                ) { page ->
                    when (topTabs[page]) {
                        DownloadTopTab.Search ->
                            SearchTabScreen(
                                query = searchQuery,
                                searchState = searchState,
                                clipboardBannerUrl = clipboardBannerUrl,
                                onQueryChange = onQueryChange,
                                onSubmitQuery = onSubmitQuery,
                                onClearSearch = onClearSearch,
                                onDismissClipboardBanner = onDismissClipboardBanner,
                                onAcceptClipboardBanner = onAcceptClipboardBanner,
                                onVideoClick = onVideoClick,
                                onRetrySearch = onSubmitQuery,
                                onOpenInBrowser = onOpenUrlInBrowser,
                                isSearchActive = false,
                                hotSearches = hotSearches,
                                searchSuggestions = searchSuggestions,
                                onActivateSearch = onActivateSearch,
                                onDeactivateSearch = onDeactivateSearch,
                                onSelectHotSearch = onSelectHotSearch,
                                onViewAllSites = {
                                    scope.launch { pagerState.animateScrollToPage(topTabs.indexOf(DownloadTopTab.More)) }
                                },
                                showBackdrop = false,
                            )

                    DownloadTopTab.YouTube ->
                    YouTubeFeedTab(
                        state = youtubeFeedState,
                        isOnline = isOnline,
                        onEnsureLoaded = onEnsureYouTubeLoaded,
                        onRetry = {
                            retryTick++
                            if (NetworkUtil.isOnline(context)) {
                                onRefreshYouTube()
                            }
                        },
                        onVideoClick = onYouTubeVideoWatch,
                        onVideoDownloadClick = onVideoClick,
                    )

                DownloadTopTab.Music ->
                    MusicFeedTab(
                        state = musicFeedState,
                        mixesExpanded = mixesExpanded,
                        isOnline = isOnline,
                        onEnsureLoaded = onEnsureMusicLoaded,
                        onRetry = {
                            retryTick++
                            if (NetworkUtil.isOnline(context)) {
                                onRefreshMusic()
                            }
                        },
                        onToggleMixes = onToggleMixes,
                        onSongClick = onSongClick,
                        onPlaySong = onPlayMusicSong,
                        onPlaySongQueue = onPlayMusicSongQueue,
                        onPlaylistClick = onPlaylistClick,
                        onImportPlaylistClick = onImportPlaylistClick,
                        musicSearchQuery = musicSearchQuery,
                        musicSearchState = musicSearchState,
                        selectedMoodId = selectedMusicMoodId,
                        activeRegionLabel = activeRegionLabel,
                        onMusicQueryChanged = onMusicQueryChanged,
                        onSubmitMusicSearch = onSubmitMusicSearch,
                        onClearMusicSearch = onClearMusicSearch,
                        onSelectMood = onSelectMusicMood,
                        onOpenRegionSettings = onOpenRegionSettings,
                    )

                DownloadTopTab.More ->
                    MorePlatformsTab(
                        platforms = PlatformCatalog.platforms,
                        onPlatformClick = onOpenPlatformHowTo,
                        onOpenPlatformInBrowser = onOpenPlatformInBrowser,
                    )

                DownloadTopTab.Sub ->
                    SubFeedTab(
                        state = subFeedState,
                        isOnline = isOnline,
                        selectedChannelId = selectedSubChannelId,
                        onEnsureLoaded = onEnsureSubLoaded,
                        onRetry = {
                            retryTick++
                            if (NetworkUtil.isOnline(context)) {
                                onRefreshSub()
                            }
                        },
                        onChannelClick = onSubChannelClick,
                        onSignInClick = onSignInClick,
                        onVideoClick = onVideoClick,
                    )
                }
            }
        }
    }
}
}

@Composable
private fun DownloadTopTabRow(
    tabs: List<DownloadTopTab>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = index == selectedIndex
            Column(
                modifier =
                    Modifier.heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onTabSelected(index) },
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag(tab.testTag),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(tab.labelRes),
                    style =
                        MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                    color =
                        if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier =
                        Modifier.width(32.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (selected) MaterialTheme.betterTubeColors.accent
                                else Color.Transparent
                            )
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun BetterTubeAppShellPreview() {
    BetterTubeTheme(darkTheme = true) {
        BetterTubeShellContent(
            searchQuery = "",
            clipboardBannerUrl = null,
            searchState = SearchUiState.Idle,
            youtubeFeedState = FeedUiState.Idle,
            musicFeedState = FeedUiState.Idle,
            mixesExpanded = false,
            subFeedState = FeedUiState.Idle,
            selectedSubChannelId = null,
            qualitySheetState = QualitySheetState.Hidden,
            playlistSelectionState = null,
            qualitySheetStep = QualitySheetStep.Quick,
            selectedOption = FormatCatalog.quickVideoOptions(null).first(),
            selectedSubtitleCodes = emptySet(),
            showDownloadStartedDialog = false,
            showYouTubeSignIn = false,
            signInClearExisting = false,
            isSavingAccountSession = false,
            onQueryChange = {},
            onSubmitQuery = {},
            onClearSearch = {},
            onDismissClipboardBanner = {},
            onAcceptClipboardBanner = {},
            onEnsureYouTubeLoaded = {},
            onRefreshYouTube = {},
            onEnsureMusicLoaded = {},
            onRefreshMusic = {},
            onToggleMixes = {},
            onEnsureSubLoaded = {},
            onRefreshSub = {},
            onSubChannelClick = {},
            onOpenYouTubeSignIn = {},
            onCompleteYouTubeSignIn = { _, _ -> },
            onCloseYouTubeSignIn = {},
            onVideoClick = {},
            onSongClick = {},
            onOpenUrlForDownload = {},
            onOpenUrlFromBrowser = { _, _, _ -> },
            onDirectDownloadFromBrowser = { _, _ -> },
            onSelectOption = {},
            onOpenMoreFormats = {},
            onOpenSubtitles = {},
            onNavigateBackInSheet = { false },
            onToggleSubtitle = {},
            onClearSubtitles = {},
            onDownloadSelected = {},
            onRetryFetchMetadata = {},
            onDismissQualitySheet = {},
            onDismissDownloadStartedDialog = {},
            onClosePlaylist = {},
            onTogglePlaylistSelectAll = {},
            onTogglePlaylistItem = {},
            onOpenPlaylistQualitySheet = {},
        )
    }
}
