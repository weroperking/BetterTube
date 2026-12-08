package com.bettertube.app.ui.page.download

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.data.FeedMusicItem
import com.bettertube.app.data.FeedVideoItem
import com.bettertube.app.data.LibraryPlaylistCollage
import com.bettertube.app.data.MusicFeedContent
import com.bettertube.app.data.SubscribedChannel
import com.bettertube.app.data.SubscriptionFeedContent
import com.bettertube.app.ui.components.OfflineState
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.SongRow
import com.bettertube.app.ui.components.VideoCard
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors

@Composable
fun YouTubeFeedTab(
    state: FeedUiState<List<FeedVideoItem>>,
    isOnline: Boolean,
    onEnsureLoaded: () -> Unit,
    onRetry: () -> Unit,
    onVideoClick: (FeedVideoItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(isOnline) {
        if (isOnline) {
            onEnsureLoaded()
        }
    }

    if (!isOnline || state is FeedUiState.Error) {
        OfflineState(onRetry = onRetry, modifier = modifier)
        return
    }

    when (state) {
        FeedUiState.Idle,
        FeedUiState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.betterTubeColors.accent)
            }
        }

        is FeedUiState.Success -> {
            if (state.data.isEmpty()) {
                EmptyFeedMessage(onRefresh = onRetry, modifier = modifier)
            } else {
                LazyColumn(
                    modifier = modifier.fillMaxSize().testTag("youtube_feed_list"),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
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
                            testTag = "youtube_video_${video.id}",
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MusicFeedTab(
    state: FeedUiState<MusicFeedContent>,
    mixesExpanded: Boolean,
    isOnline: Boolean,
    onEnsureLoaded: () -> Unit,
    onRetry: () -> Unit,
    onToggleMixes: () -> Unit,
    onSongClick: (FeedMusicItem) -> Unit,
    onPlaylistClick: (LibraryPlaylistCollage) -> Unit = {},
    onImportPlaylistClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(isOnline) {
        if (isOnline) {
            onEnsureLoaded()
        }
    }

    if (!isOnline || state is FeedUiState.Error) {
        OfflineState(onRetry = onRetry, modifier = modifier)
        return
    }

    when (state) {
        FeedUiState.Idle,
        FeedUiState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.betterTubeColors.accent)
            }
        }

        is FeedUiState.Success -> {
            val mixes = state.data.songMixes
            val libraryPlaylists = state.data.libraryPlaylists
            val trending = state.data.trendingSongs
            if (mixes.isEmpty() && libraryPlaylists.isEmpty() && trending.isEmpty() && onImportPlaylistClick == null) {
                EmptyFeedMessage(onRefresh = onRetry, modifier = modifier)
            } else {
                val visibleMixes = if (mixesExpanded) mixes else mixes.take(4)
                LazyColumn(
                    modifier = modifier.fillMaxSize().testTag("music_feed_list"),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
                ) {
                    if (onImportPlaylistClick != null) {
                        item(key = "import_playlist_card") {
                            PlaylistImportBanner(
                                onClick = onImportPlaylistClick,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (mixes.isNotEmpty()) {
                        item(key = "header_mixes") {
                            Text(
                                text = stringResource(R.string.music_section_mixes),
                                style =
                                    MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        items(items = visibleMixes, key = { "mix_${it.id}" }) { song ->
                            SongRow(
                                title = song.title,
                                artistAndPlays = song.playCountText.ifEmpty { song.artistName },
                                artworkUrl = song.artworkUrl,
                                onClick = { onSongClick(song) },
                                onDownloadClick = { onSongClick(song) },
                                testTag = "music_mix_row_${song.id}",
                            )
                        }
                        if (mixes.size > 4) {
                            item(key = "expand_mixes_chevron") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    IconButton(
                                        onClick = onToggleMixes,
                                        modifier =
                                            Modifier.size(48.dp).testTag("music_mixes_expand"),
                                    ) {
                                        Icon(
                                            imageVector =
                                                if (mixesExpanded) Icons.Outlined.KeyboardArrowUp
                                                else Icons.Outlined.KeyboardArrowDown,
                                            contentDescription =
                                                stringResource(
                                                    if (mixesExpanded) R.string.music_collapse_mixes
                                                    else R.string.music_expand_mixes
                                                ),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (libraryPlaylists.isNotEmpty()) {
                        item(key = "header_from_library") {
                            Text(
                                text = stringResource(R.string.music_section_from_library),
                                style =
                                    MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                        item(key = "library_playlist_row") {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth().testTag("music_library_row"),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(
                                    items = libraryPlaylists,
                                    key = { "lib_pl_${it.id}" },
                                ) { playlist ->
                                    LibraryPlaylistCollageCard(
                                        playlist = playlist,
                                        onClick = { onPlaylistClick(playlist) },
                                    )
                                }
                            }
                        }
                    } else if (trending.isNotEmpty()) {
                        item(key = "header_trending") {
                            Text(
                                text = stringResource(R.string.music_section_trending),
                                style =
                                    MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                        items(items = trending, key = { "trending_${it.id}" }) { song ->
                            SongRow(
                                title = song.title,
                                artistAndPlays = song.playCountText.ifEmpty { song.artistName },
                                artworkUrl = song.artworkUrl,
                                onClick = { onSongClick(song) },
                                onDownloadClick = { onSongClick(song) },
                                testTag = "music_trending_row_${song.id}",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistImportBanner(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().testTag("music_import_playlist_card"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier.size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.betterTubeColors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.FileOpen,
                    contentDescription = null,
                    tint = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.playlist_import_action),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.metrolist_sync_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = stringResource(R.string.cd_chevron_right),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun LibraryPlaylistCollageCard(
    playlist: LibraryPlaylistCollage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val thumbs = playlist.thumbnailUrls
    Column(
        modifier =
            modifier
                .width(156.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .testTag("music_library_card_${playlist.id}")
    ) {
        Box(
            modifier =
                Modifier.size(156.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    CollageTile(
                        url = thumbs.getOrNull(0),
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                    CollageTile(
                        url = thumbs.getOrNull(1) ?: thumbs.getOrNull(0),
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                }
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    CollageTile(
                        url = thumbs.getOrNull(2) ?: thumbs.getOrNull(0),
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                    CollageTile(
                        url = thumbs.getOrNull(3) ?: thumbs.getOrNull(1) ?: thumbs.getOrNull(0),
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                }
            }

            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(54.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors =
                                    listOf(
                                        Color.Transparent,
                                        MaterialTheme.betterTubeColors.scrim,
                                    )
                            )
                        )
            )
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.PlaylistPlay,
                contentDescription = playlist.title,
                tint = MaterialTheme.betterTubeColors.badgeContent,
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = 8.dp, bottom = 6.dp)
                        .size(28.dp),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = playlist.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CollageTile(
    url: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
fun SubFeedTab(
    state: FeedUiState<SubscriptionFeedContent>,
    isOnline: Boolean,
    selectedChannelId: String? = null,
    onEnsureLoaded: () -> Unit,
    onRetry: () -> Unit,
    onChannelClick: (SubscribedChannel) -> Unit = {},
    onSignInClick: () -> Unit = {},
    onVideoClick: (FeedVideoItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(isOnline) {
        if (isOnline) {
            onEnsureLoaded()
        }
    }

    if (!isOnline) {
        OfflineState(onRetry = onRetry, modifier = modifier)
        return
    }

    when (state) {
        FeedUiState.Idle,
        FeedUiState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.betterTubeColors.accent)
            }
        }

        is FeedUiState.Error -> {
            Box(
                modifier = modifier.fillMaxSize().padding(horizontal = 28.dp),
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
                        style =
                            MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    PrimaryButton(
                        text = stringResource(R.string.retry),
                        onClick = onRetry,
                        modifier = Modifier.widthIn(max = 220.dp),
                        testTag = "sub_error_retry_button",
                    )
                    OutlinedButton(
                        onClick = onSignInClick,
                        modifier = Modifier.testTag("sub_error_signin_button"),
                    ) {
                        Text(text = stringResource(R.string.account_switch_account))
                    }
                }
            }
        }

        is FeedUiState.Success -> {
            val content = state.data
            val selectedChannelName =
                remember(content.channels, selectedChannelId) {
                    content.channels.find { it.id == selectedChannelId }?.name
                }
            val visibleVideos =
                remember(content.videos, selectedChannelName) {
                    if (selectedChannelName.isNullOrBlank()) {
                        content.videos
                    } else {
                        content.videos.filter {
                            it.channelName.equals(selectedChannelName, ignoreCase = true)
                        }
                    }
                }

            Column(modifier = modifier.fillMaxSize()) {
                SubscribedChannelAvatarRow(
                    channels = content.channels,
                    selectedChannelId = selectedChannelId,
                    onChannelClick = onChannelClick,
                )
                AnimatedVisibility(visible = content.requiresSignIn) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(72.dp),
                            )
                            Text(
                                text = stringResource(R.string.sub_signin_title),
                                style =
                                    MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(R.string.sub_signin_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            PrimaryButton(
                                text = stringResource(R.string.account_sign_in),
                                onClick = onSignInClick,
                                modifier = Modifier.widthIn(max = 220.dp),
                                testTag = "sub_signin_button",
                            )
                        }
                    }
                }
                if (!content.requiresSignIn) {
                    if (visibleVideos.isEmpty()) {
                        EmptyFeedMessage(onRefresh = onRetry, modifier = Modifier.weight(1f))
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().testTag("sub_feed_list"),
                            contentPadding = PaddingValues(bottom = 16.dp),
                        ) {
                            items(items = visibleVideos, key = { it.id }) { video ->
                                VideoCard(
                                    title = video.title,
                                    channelName = video.channelName,
                                    durationText = video.durationText,
                                    thumbnailUrl = video.thumbnailUrl,
                                    avatarUrl = null,
                                    onClick = { onVideoClick(video) },
                                    onDownloadClick = { onVideoClick(video) },
                                    testTag = "sub_video_${video.id}",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubscribedChannelAvatarRow(
    channels: List<SubscribedChannel>,
    selectedChannelId: String?,
    onChannelClick: (SubscribedChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth().padding(vertical = 12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (channels.isEmpty()) {
            items(6) {
                Box(
                    modifier =
                        Modifier.size(54.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = stringResource(R.string.sub_channel_slot_label),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        } else {
            items(items = channels, key = { it.id }) { channel ->
                val selected = channel.id == selectedChannelId
                Column(
                    modifier =
                        Modifier.width(64.dp)
                            .clickable(role = Role.Button) { onChannelClick(channel) }
                            .testTag("sub_channel_${channel.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        modifier = Modifier.size(54.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border =
                            BorderStroke(
                                width = if (selected) 2.dp else 1.dp,
                                color =
                                    if (selected) MaterialTheme.betterTubeColors.accent
                                    else MaterialTheme.colorScheme.outlineVariant,
                            ),
                    ) {
                        if (!channel.avatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = channel.avatarUrl,
                                contentDescription = channel.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = channel.name.take(1).uppercase(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.labelSmall,
                        color =
                            if (selected) MaterialTheme.betterTubeColors.accent
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyFeedMessage(
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.feed_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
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

@Preview(showBackground = true)
@Composable
private fun SubFeedSignInPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            SubFeedTab(
                state =
                    FeedUiState.Success(
                        SubscriptionFeedContent(
                            channels = emptyList(),
                            videos = emptyList(),
                            requiresSignIn = true,
                        )
                    ),
                isOnline = true,
                onEnsureLoaded = {},
                onRetry = {},
                onVideoClick = {},
            )
        }
    }
}
