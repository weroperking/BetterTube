package com.bettertube.app.ui.page.download

import android.content.Intent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.data.FeedVideoItem
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.DownloadUtil
import com.bettertube.app.util.FastExtractResult
import com.bettertube.app.util.FastMediaExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
@Composable
fun YouTubeWatchScreen(
    video: FeedVideoItem,
    relatedVideos: List<FeedVideoItem>,
    onSelectRelated: (FeedVideoItem) -> Unit,
    onDownloadClick: (FeedVideoItem) -> Unit,
    onDownloadAudioClick: (FeedVideoItem) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var isFullscreen by remember { mutableStateOf(false) }
    var isLoadingStream by remember(video.url) { mutableStateOf(true) }
    var streamUrl by remember(video.url) { mutableStateOf<String?>(null) }
    var streamError by remember(video.url) { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableStateOf(0) }
    var menuExpanded by remember { mutableStateOf(false) }

    BackHandler {
        if (isFullscreen) {
            isFullscreen = false
        } else {
            onClose()
        }
    }

    LaunchedEffect(video.url, retryTick) {
        isLoadingStream = true
        streamError = null
        streamUrl = null
        val resolved =
            withContext(Dispatchers.IO) {
                resolvePlayableStreamUrl(video.url)
            }
        if (resolved != null) {
            streamUrl = resolved
        } else {
            streamError = context.getString(R.string.youtube_watch_stream_error)
        }
        isLoadingStream = false
    }

    val player =
        remember(context) {
            ExoPlayer.Builder(context).build().apply {
                playWhenReady = true
            }
        }

    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    streamError =
                        context.getString(R.string.youtube_watch_stream_error)
                    isLoadingStream = false
                }
            }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(streamUrl) {
        val url = streamUrl
        if (!url.isNullOrBlank()) {
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.play()
        } else {
            player.stop()
            player.clearMediaItems()
        }
    }

    val playerBoxModifier =
        if (isFullscreen) {
            Modifier.fillMaxSize().background(Color.Black)
        } else {
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.betterTubeColors.canvas)
                .then(if (!isFullscreen) Modifier.statusBarsPadding() else Modifier)
                .testTag("youtube_watch_screen"),
    ) {
        Box(modifier = playerBoxModifier) {
            if (streamUrl != null && streamError == null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = true
                            layoutParams =
                                ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                        }
                    },
                    update = { view ->
                        if (view.player !== player) view.player = player
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (!video.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = stringResource(R.string.cd_video_thumbnail),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier =
                        Modifier.fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.55f))
                )
            }

            if (isLoadingStream) {
                CircularProgressIndicator(
                    color = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.align(Alignment.Center).size(36.dp),
                )
            } else if (streamError != null) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = streamError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Surface(
                        onClick = { retryTick += 1 },
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.betterTubeColors.accent,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("youtube_watch_retry"),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.retry),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.betterTubeColors.onAccent,
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = {
                    if (isFullscreen) isFullscreen = false else onClose()
                },
                modifier =
                    Modifier.align(Alignment.TopStart)
                        .padding(4.dp)
                        .testTag("youtube_watch_back"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = Color.White,
                )
            }

            IconButton(
                onClick = { isFullscreen = !isFullscreen },
                modifier =
                    Modifier.align(Alignment.TopEnd)
                        .padding(4.dp)
                        .testTag("youtube_watch_fullscreen"),
            ) {
                Icon(
                    imageVector =
                        if (isFullscreen) Icons.Filled.FullscreenExit
                        else Icons.Filled.Fullscreen,
                    contentDescription = stringResource(R.string.youtube_watch_fullscreen_cd),
                    tint = Color.White,
                )
            }
        }

        if (isFullscreen) return@Column

        LazyColumn(
            modifier = Modifier.fillMaxSize().weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "watch_header") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier =
                                Modifier.size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.betterTubeColors.surfaceElevated),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!video.channelAvatarUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = video.channelAvatarUrl,
                                    contentDescription = stringResource(R.string.cd_channel_avatar),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Person,
                                    contentDescription = stringResource(R.string.cd_channel_avatar),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Text(
                            text = video.title,
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onDownloadClick(video) },
                            shape = RoundedCornerShape(999.dp),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.betterTubeColors.accent,
                                    contentColor = MaterialTheme.betterTubeColors.onAccent,
                                ),
                            modifier =
                                Modifier.weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("youtube_watch_download_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.youtube_watch_download),
                                style =
                                    MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                maxLines = 1,
                            )
                        }

                        IconButton(
                            onClick = { onDownloadAudioClick(video) },
                            modifier = Modifier.testTag("youtube_watch_audio_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Headphones,
                                contentDescription = stringResource(R.string.youtube_watch_audio_cd),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("youtube_watch_more_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = stringResource(R.string.cd_more_options),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.youtube_watch_open_browser)) },
                                    onClick = {
                                        menuExpanded = false
                                        onOpenInBrowser(video.url)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.youtube_watch_share)) },
                                    onClick = {
                                        menuExpanded = false
                                        val shareIntent =
                                            Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, video.url)
                                            }
                                        context.startActivity(
                                            Intent.createChooser(
                                                shareIntent,
                                                context.getString(R.string.youtube_watch_share),
                                            )
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.betterTubeColors.borderSubtle,
                )
            }

            if (relatedVideos.isNotEmpty()) {
                item(key = "watch_related_header") {
                    Text(
                        text = stringResource(R.string.youtube_watch_related),
                        style =
                            MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }

                items(items = relatedVideos, key = { it.id }) { related ->
                    RelatedVideoRow(
                        video = related,
                        onClick = { onSelectRelated(related) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RelatedVideoRow(
    video: FeedVideoItem,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("youtube_watch_related_${video.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier.width(128.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.betterTubeColors.surfaceElevated),
        ) {
            if (!video.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = stringResource(R.string.cd_video_thumbnail),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (video.durationText.isNotBlank()) {
                Box(
                    modifier =
                        Modifier.align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.betterTubeColors.badgeOverlay)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = video.durationText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.betterTubeColors.badgeContent,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (video.channelName.isNotBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = video.channelName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private suspend fun resolvePlayableStreamUrl(watchUrl: String): String? {
    val fast =
        runCatching { FastMediaExtractor.tryFastExtractBeforeYtDlp(watchUrl) }.getOrNull()
    val info =
        when (fast) {
            is FastExtractResult.SingleInfo -> fast.info
            else -> {
                val res =
                    runCatching {
                        DownloadUtil.getPlaylistOrVideoInfo(
                            playlistURL = watchUrl,
                            downloadPreferences = DownloadUtil.DownloadPreferences.createFromPreferences(),
                        ).getOrNull()
                    }.getOrNull()
                res as? com.bettertube.app.util.VideoInfo
            }
        } ?: return null

    val formats = info.formats.orEmpty()
    val progressive =
        formats
            .filter {
                !it.url.isNullOrBlank() &&
                    it.containsVideo() &&
                    it.containsAudio()
            }
            .maxByOrNull { it.height ?: 0.0 }
    return progressive?.url
        ?: formats.firstOrNull { !it.url.isNullOrBlank() && it.containsVideo() }?.url
        ?: formats.firstOrNull { !it.url.isNullOrBlank() && it.containsAudio() }?.url
        ?: info.requestedFormats?.firstOrNull { !it.url.isNullOrBlank() && it.containsVideo() }?.url
        ?: info.requestedDownloads?.firstOrNull { !it.url.isNullOrBlank() }?.url
}
