package com.bettertube.app.ui.page.account

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bettertube.app.R
import com.bettertube.app.data.FeedCacheStore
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

    private fun scopeKey(): String {
        val state = AccountAuthManager.accountState.value
        return FeedCacheStore.authScopeKey(state.isSignedIn, state.restrictedModeEnabled)
    }

    fun ensureLibraryLoaded(type: YouTubeLibraryType) {
        val key = scopeKey()
        when (type) {
            YouTubeLibraryType.History -> {
                val cached = FeedCacheStore.get<List<FeedVideoItem>>("yt_hist_$key")
                if (cached != null && cached.data.isNotEmpty() && _historyState.value !is FeedUiState.Success) {
                    _historyState.value = FeedUiState.Success(cached.data)
                }
                if (_historyState.value is FeedUiState.Idle || (cached != null && !cached.isFresh)) {
                    refreshLibrary(type)
                }
            }
            YouTubeLibraryType.Playlists -> {
                val cached = FeedCacheStore.get<List<FeedPlaylistItem>>("yt_pl_$key")
                if (cached != null && cached.data.isNotEmpty() && _playlistsState.value !is FeedUiState.Success) {
                    _playlistsState.value = FeedUiState.Success(cached.data)
                }
                if (_playlistsState.value is FeedUiState.Idle || (cached != null && !cached.isFresh)) {
                    refreshLibrary(type)
                }
            }
            YouTubeLibraryType.WatchLater -> {
                val cached = FeedCacheStore.get<List<FeedVideoItem>>("yt_wl_$key")
                if (cached != null && cached.data.isNotEmpty() && _watchLaterState.value !is FeedUiState.Success) {
                    _watchLaterState.value = FeedUiState.Success(cached.data)
                }
                if (_watchLaterState.value is FeedUiState.Idle || (cached != null && !cached.isFresh)) {
                    refreshLibrary(type)
                }
            }
        }
    }

    fun refreshLibrary(type: YouTubeLibraryType) {
        viewModelScope.launch {
            when (type) {
                YouTubeLibraryType.History -> {
                    if (_historyState.value !is FeedUiState.Success) {
                        _historyState.value = FeedUiState.Loading
                    }
                    feedRepository
                        .youtubeHistory()
                        .onSuccess { items -> _historyState.value = FeedUiState.Success(items) }
                        .onFailure { err ->
                            if (_historyState.value !is FeedUiState.Success) {
                                _historyState.value =
                                    FeedUiState.Error(
                                        BrokenSiteReportUtil.formatUserFriendlyError(
                                            appContext,
                                            err.message,
                                        )
                                    )
                            }
                        }
                }

                YouTubeLibraryType.Playlists -> {
                    if (_playlistsState.value !is FeedUiState.Success) {
                        _playlistsState.value = FeedUiState.Loading
                    }
                    feedRepository
                        .youtubePlaylists()
                        .onSuccess { items -> _playlistsState.value = FeedUiState.Success(items) }
                        .onFailure { err ->
                            if (_playlistsState.value !is FeedUiState.Success) {
                                _playlistsState.value =
                                    FeedUiState.Error(
                                        BrokenSiteReportUtil.formatUserFriendlyError(
                                            appContext,
                                            err.message,
                                        )
                                    )
                            }
                        }
                }

                YouTubeLibraryType.WatchLater -> {
                    if (_watchLaterState.value !is FeedUiState.Success) {
                        _watchLaterState.value = FeedUiState.Loading
                    }
                    feedRepository
                        .youtubeWatchLater()
                        .onSuccess { items -> _watchLaterState.value = FeedUiState.Success(items) }
                        .onFailure { err ->
                            if (_watchLaterState.value !is FeedUiState.Success) {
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
    }

    private fun invalidateLibraryCaches() {
        FeedCacheStore.clearSessionScopedFeeds()
        _historyState.value = FeedUiState.Idle
        _playlistsState.value = FeedUiState.Idle
        _watchLaterState.value = FeedUiState.Idle
    }
}
