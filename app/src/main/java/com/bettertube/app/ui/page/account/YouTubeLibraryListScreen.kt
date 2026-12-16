package com.bettertube.app.ui.page.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.data.FeedPlaylistItem
import com.bettertube.app.data.FeedVideoItem
import com.bettertube.app.ui.components.PaperclipCard
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.VideoCard
import com.bettertube.app.ui.page.download.FeedUiState
import com.bettertube.app.ui.page.settings.SettingsTopBar
import com.bettertube.app.ui.theme.betterTubeColors

@Composable
fun YouTubeLibraryListScreen(
    libraryType: YouTubeLibraryType,
    videosState: FeedUiState<List<FeedVideoItem>>,
    playlistsState: FeedUiState<List<FeedPlaylistItem>>,
    onEnsureLoaded: () -> Unit,
    onRefresh: () -> Unit,
    onOpenUrlForDownload: (String) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(libraryType) {
        onEnsureLoaded()
    }

    val titleRes =
        when (libraryType) {
            YouTubeLibraryType.History -> R.string.account_library_history
            YouTubeLibraryType.Playlists -> R.string.account_library_playlists
            YouTubeLibraryType.WatchLater -> R.string.account_library_watch_later
        }

    Column(modifier = modifier.fillMaxSize().navigationBarsPadding()) {
        SettingsTopBar(
            title = stringResource(titleRes),
            onNavigateBack = onNavigateBack,
            backTestTag = "yt_library_back_button",
            trailingContent = {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("yt_library_refresh_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.feed_refresh),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
        )

        if (libraryType == YouTubeLibraryType.Playlists) {
            PlaylistsBody(
                state = playlistsState,
                onRetry = onRefresh,
                onPlaylistClick = { onOpenUrlForDownload(it.url) },
            )
        } else {
            VideosBody(
                state = videosState,
                onRetry = onRefresh,
                onVideoClick = { onOpenUrlForDownload(it.url) },
            )
        }
    }
}

@Composable
private fun VideosBody(
    state: FeedUiState<List<FeedVideoItem>>,
    onRetry: () -> Unit,
    onVideoClick: (FeedVideoItem) -> Unit,
) {
    when (state) {
        FeedUiState.Idle,
        FeedUiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.betterTubeColors.accent)
            }
        }

        is FeedUiState.Error -> {
            LibraryErrorState(message = state.message, onRetry = onRetry)
        }

        is FeedUiState.Success -> {
            if (state.data.isEmpty()) {
                LibraryEmptyState(onRefresh = onRetry)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("yt_library_video_list"),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp),
                ) {
                    items(items = state.data, key = { it.id }) { video ->
                        VideoCard(
                            title = video.title,
                            channelName = video.channelName,
                            durationText = video.durationText,
                            thumbnailUrl = video.thumbnailUrl,
                            avatarUrl = null,
                            onClick = { onVideoClick(video) },
                            onDownloadClick = { onVideoClick(video) },
                            testTag = "yt_library_video_${video.id}",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistsBody(
    state: FeedUiState<List<FeedPlaylistItem>>,
    onRetry: () -> Unit,
    onPlaylistClick: (FeedPlaylistItem) -> Unit,
) {
    when (state) {
        FeedUiState.Idle,
        FeedUiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.betterTubeColors.accent)
            }
        }

        is FeedUiState.Error -> {
            LibraryErrorState(message = state.message, onRetry = onRetry)
        }

        is FeedUiState.Success -> {
            if (state.data.isEmpty()) {
                LibraryEmptyState(onRefresh = onRetry)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("yt_library_playlist_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items = state.data, key = { it.id }) { playlist ->
                        PlaylistRow(
                            item = playlist,
                            onClick = { onPlaylistClick(playlist) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistRow(
    item: FeedPlaylistItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PaperclipCard(
        onClick = onClick,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(12.dp),
        modifier = modifier.fillMaxWidth().testTag("yt_library_playlist_${item.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(width = 106.dp, height = 60.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.betterTubeColors.surfaceElevated,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (!item.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = item.thumbnailUrl,
                            contentDescription = stringResource(R.string.cd_video_thumbnail),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.PlaylistPlay,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            IconButton(
                onClick = onClick,
                modifier = Modifier.testTag("yt_library_playlist_download_${item.id}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = stringResource(R.string.cd_download_action),
                    tint = MaterialTheme.betterTubeColors.accent,
                )
            }
        }
    }
}

@Composable
private fun LibraryErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(64.dp),
            )
            Text(
                text = stringResource(R.string.account_feed_unavailable_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            PrimaryButton(
                text = stringResource(R.string.retry),
                onClick = onRetry,
                modifier = Modifier.widthIn(max = 220.dp),
                testTag = "yt_library_retry_button",
            )
        }
    }
}

@Composable
private fun LibraryEmptyState(onRefresh: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.VideoLibrary,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(56.dp),
            )
            Text(
                text = stringResource(R.string.feed_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = onRefresh) {
                Text(
                    text = stringResource(R.string.feed_refresh),
                    color = MaterialTheme.betterTubeColors.accent,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
