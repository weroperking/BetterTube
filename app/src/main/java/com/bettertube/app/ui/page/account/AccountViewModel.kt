package com.bettertube.app.ui.page.account

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bettertube.app.R
import com.bettertube.app.data.FeedPlaylistItem
import com.bettertube.app.data.FeedRepository
import com.bettertube.app.data.FeedVideoItem
import com.bettertube.app.ui.page.download.FeedUiState
import com.bettertube.app.util.AccountAuthManager
import com.bettertube.app.util.AccountSessionState
import com.bettertube.app.util.BrokenSiteReportUtil
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

enum class YouTubeLibraryType {
    History,
    Playlists,
    WatchLater,
}

sealed interface AccountUiEvent {
    data class ToastMessage(val message: String) : AccountUiEvent

    data object SignInSucceeded : AccountUiEvent

    data object SignedOut : AccountUiEvent
}

class AccountViewModel(
    private val appContext: Context,
    private val feedRepository: FeedRepository,
) : ViewModel() {

    val accountState: StateFlow<AccountSessionState> = AccountAuthManager.accountState

    private val _isSavingSession = MutableStateFlow(false)
    val isSavingSession: StateFlow<Boolean> = _isSavingSession.asStateFlow()

    private val _historyState =
        MutableStateFlow<FeedUiState<List<FeedVideoItem>>>(FeedUiState.Idle)
    val historyState: StateFlow<FeedUiState<List<FeedVideoItem>>> = _historyState.asStateFlow()

    private val _playlistsState =
        MutableStateFlow<FeedUiState<List<FeedPlaylistItem>>>(FeedUiState.Idle)
    val playlistsState: StateFlow<FeedUiState<List<FeedPlaylistItem>>> =
        _playlistsState.asStateFlow()

    private val _watchLaterState =
        MutableStateFlow<FeedUiState<List<FeedVideoItem>>>(FeedUiState.Idle)
    val watchLaterState: StateFlow<FeedUiState<List<FeedVideoItem>>> =
        _watchLaterState.asStateFlow()

    private val _events = Channel<AccountUiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            AccountAuthManager.syncProfileIfNeeded(appContext)
        }
    }

    fun completeWebViewSignIn(
        extractedDisplayName: String?,
        extractedAvatarUrl: String?,
    ) {
        if (_isSavingSession.value) return
        viewModelScope.launch {
            _isSavingSession.value = true
            AccountAuthManager.exportCookiesAndCompleteSignIn(
                    context = appContext,
                    extractedDisplayName = extractedDisplayName,
                    extractedAvatarUrl = extractedAvatarUrl,
                )
                .onSuccess {
                    invalidateLibraryCaches()
                    _events.send(
                        AccountUiEvent.ToastMessage(
                            appContext.getString(R.string.account_signed_in_toast)
                        )
                    )
                    _events.send(AccountUiEvent.SignInSucceeded)
                }
                .onFailure { error ->
                    _events.send(
                        AccountUiEvent.ToastMessage(
                            error.message ?: appContext.getString(R.string.account_signin_failed)
                        )
                    )
                }
            _isSavingSession.value = false
        }
    }

    fun setRestrictedMode(enabled: Boolean) {
        viewModelScope.launch {
            AccountAuthManager.setRestrictedMode(appContext, enabled)
            invalidateLibraryCaches()
        }
    }

    fun signOut() {
        viewModelScope.launch {
            AccountAuthManager.signOut(appContext)
            invalidateLibraryCaches()
            _events.send(
                AccountUiEvent.ToastMessage(
                    appContext.getString(R.string.account_signed_out_toast)
                )
            )
            _events.send(AccountUiEvent.SignedOut)
        }
    }

    fun ensureLibraryLoaded(type: YouTubeLibraryType) {
        when (type) {
            YouTubeLibraryType.History -> {
                if (_historyState.value is FeedUiState.Idle) refreshLibrary(type)
            }
            YouTubeLibraryType.Playlists -> {
                if (_playlistsState.value is FeedUiState.Idle) refreshLibrary(type)
            }
            YouTubeLibraryType.WatchLater -> {
                if (_watchLaterState.value is FeedUiState.Idle) refreshLibrary(type)
            }
        }
    }

    fun refreshLibrary(type: YouTubeLibraryType) {
        viewModelScope.launch {
            when (type) {
                YouTubeLibraryType.History -> {
                    _historyState.value = FeedUiState.Loading
                    feedRepository
                        .youtubeHistory()
                        .onSuccess { items -> _historyState.value = FeedUiState.Success(items) }
                        .onFailure { err ->
                            _historyState.value =
                                FeedUiState.Error(
                                    BrokenSiteReportUtil.formatUserFriendlyError(
                                        appContext,
                                        err.message,
                                    )
                                )
                        }
                }

                YouTubeLibraryType.Playlists -> {
                    _playlistsState.value = FeedUiState.Loading
                    feedRepository
                        .youtubePlaylists()
                        .onSuccess { items -> _playlistsState.value = FeedUiState.Success(items) }
                        .onFailure { err ->
                            _playlistsState.value =
                                FeedUiState.Error(
                                    BrokenSiteReportUtil.formatUserFriendlyError(
                                        appContext,
                                        err.message,
                                    )
                                )
                        }
                }

                YouTubeLibraryType.WatchLater -> {
                    _watchLaterState.value = FeedUiState.Loading
                    feedRepository
                        .youtubeWatchLater()
                        .onSuccess { items -> _watchLaterState.value = FeedUiState.Success(items) }
                        .onFailure { err ->
                            _watchLaterState.value =
                                FeedUiState.Error(
                                    BrokenSiteReportUtil.formatUserFriendlyError(
                                        appContext,
                                        err.message,
                                    )
                                )
                        }
                }
            }
        }
    }

    private fun invalidateLibraryCaches() {
        _historyState.value = FeedUiState.Idle
        _playlistsState.value = FeedUiState.Idle
        _watchLaterState.value = FeedUiState.Idle
    }
}
