package com.bettertube.app.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bettertube.app.R
import com.bettertube.app.player.BetterTubePlayerController
import com.bettertube.app.ui.components.player.AudioPlayerContent
import com.bettertube.app.ui.components.player.ImageViewerContent
import com.bettertube.app.ui.components.player.VideoPlayerContent
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.MediaItemCategory
import kotlinx.coroutines.launch

@Immutable
data class MediaViewerItem(
    val id: String,
    val mediaPath: String,
    val title: String,
    val subtitle: String? = null,
    val category: MediaItemCategory,
    val thumbnailUrl: String? = null,
)

@Composable
fun InternalMediaViewerDialog(
    mediaPath: String,
    title: String,
    subtitle: String? = null,
    category: MediaItemCategory,
    onDismiss: () -> Unit,
) {
    InternalMediaViewerDialog(
        items =
            listOf(
                MediaViewerItem(
                    id = mediaPath,
                    mediaPath = mediaPath,
                    title = title,
                    subtitle = subtitle,
                    category = category,
                )
            ),
        initialIndex = 0,
        onDismiss = onDismiss,
    )
}

@Composable
fun InternalMediaViewerDialog(
    items: List<MediaViewerItem>,
    initialIndex: Int = 0,
    autoPlayInitialItem: Boolean = false,
    onDismiss: () -> Unit,
) {
    val mutableItems = remember(items) { mutableStateListOf<MediaViewerItem>().apply { addAll(items) } }
    if (mutableItems.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val safeInitial = initialIndex.coerceIn(0, mutableItems.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { mutableItems.size })
    var hasSwipedBetweenPages by remember { mutableStateOf(false) }
    var isActivePageZoomed by remember { mutableStateOf(false) }
    val audioModeOverrides = remember { mutableStateMapOf<String, Boolean>() }
    val savedPositionsMs = remember { mutableStateMapOf<String, Long>() }
    val resumeAutoPlayIds = remember { mutableStateMapOf<String, Boolean>() }

    val controllerState by BetterTubePlayerController.state.collectAsStateWithLifecycle()

    LaunchedEffect(pagerState.currentPage) {
        isActivePageZoomed = false
        if (pagerState.currentPage != safeInitial) {
            hasSwipedBetweenPages = true
        }
    }

    LaunchedEffect(controllerState?.track?.id, controllerState?.track?.sourceUri) {
        val activeTrack = controllerState?.track ?: return@LaunchedEffect
        val targetIndex =
            mutableItems.indexOfFirst {
                it.id == activeTrack.id ||
                    it.mediaPath == activeTrack.sourceUri ||
                    (activeTrack.pageUrl.isNotBlank() && it.mediaPath == activeTrack.pageUrl)
            }
        if (targetIndex in mutableItems.indices && targetIndex != pagerState.currentPage) {
            pagerState.animateScrollToPage(targetIndex)
        }
    }

    fun shareItem(item: MediaViewerItem) {
        val isRemote =
            item.mediaPath.startsWith("http://") ||
                item.mediaPath.startsWith("https://") ||
                item.mediaPath.startsWith("btmusic://")
        if (isRemote) {
            val activeTrack = controllerState?.track
            val shareUrl =
                when {
                    activeTrack?.pageUrl?.isNotBlank() == true &&
                        (activeTrack.id == item.id || activeTrack.sourceUri == item.mediaPath) ->
                        activeTrack.pageUrl
                    item.mediaPath.startsWith("btmusic://") ->
                        android.net.Uri.parse(item.mediaPath).getQueryParameter("url").orEmpty()
                    else -> item.mediaPath
                }
            val textIntent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, item.title)
                    putExtra(Intent.EXTRA_TEXT, shareUrl)
                }
            context.startActivity(
                Intent.createChooser(textIntent, context.getString(R.string.player_share_media))
            )
            return
        }
        val shareIntent =
            FileUtil.createIntentForSharingFile(
                path = item.mediaPath,
                hintTitle = item.title,
                hintQualityTag = "",
            )
        if (shareIntent != null) {
            val chooser =
                Intent.createChooser(
                    shareIntent,
                    context.getString(R.string.player_share_media),
                )
            context.startActivity(chooser)
        } else {
            Toast.makeText(
                    context,
                    context.getString(R.string.file_unavailable),
                    Toast.LENGTH_SHORT,
                )
                .show()
        }
    }

    fun handleRenamed(index: Int, newTitle: String, newPath: String) {
        if (index in mutableItems.indices) {
            mutableItems[index] =
                mutableItems[index].copy(title = newTitle, mediaPath = newPath)
        }
    }

    fun handleRemoved(index: Int) {
        if (index in mutableItems.indices) {
            mutableItems.removeAt(index)
            if (mutableItems.isEmpty()) {
                onDismiss()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black,
        ) {
            BackHandler(onBack = onDismiss)

            HorizontalPager(
                state = pagerState,
                key = { page -> mutableItems[page].id },
                userScrollEnabled = !isActivePageZoomed,
                beyondViewportPageCount = 0,
                modifier = Modifier.fillMaxSize().testTag("media_viewer_pager"),
            ) { pageIndex ->
                val item = mutableItems[pageIndex]
                val isCurrentPage = pagerState.currentPage == pageIndex
                val counterLabel =
                    if (mutableItems.size > 1) {
                        stringResource(
                            R.string.media_viewer_counter,
                            pageIndex + 1,
                            mutableItems.size,
                        )
                    } else {
                        null
                    }
                val autoPlayOnOpen =
                    (autoPlayInitialItem && pageIndex == safeInitial && !hasSwipedBetweenPages) ||
                        (resumeAutoPlayIds[item.id] == true)
                val initialPositionMs = savedPositionsMs[item.id] ?: 0L

                val hasPrev = pageIndex > 0
                val hasNext = pageIndex < mutableItems.lastIndex
                val canHideToVault = !item.id.startsWith("vault_")
                val isVideoSwitchedToAudio =
                    item.category == MediaItemCategory.Video &&
                        (audioModeOverrides[item.id] == true)

                val effectiveCategory =
                    if (isVideoSwitchedToAudio) MediaItemCategory.Music else item.category

                when (effectiveCategory) {
                    MediaItemCategory.Picture -> {
                        ImageViewerContent(
                            itemId = item.id,
                            mediaPath = item.mediaPath,
                            title = item.title,
                            pageCounterLabel = counterLabel,
                            isCurrentPage = isCurrentPage,
                            canHideToVault = canHideToVault,
                            onZoomStateChanged = { zoomed ->
                                if (isCurrentPage) isActivePageZoomed = zoomed
                            },
                            onShareMedia = { shareItem(item) },
                            onItemRenamed = { newTitle, newPath ->
                                handleRenamed(pageIndex, newTitle, newPath)
                            },
                            onItemRemoved = { handleRemoved(pageIndex) },
                            onDismiss = onDismiss,
                        )
                    }
                    MediaItemCategory.Video -> {
                        VideoPlayerContent(
                            itemId = item.id,
                            mediaPath = item.mediaPath,
                            title = item.title,
                            subtitle = item.subtitle,
                            thumbnailUrl = item.thumbnailUrl,
                            isCurrentPage = isCurrentPage,
                            autoPlayOnOpen = autoPlayOnOpen,
                            initialPositionMs = initialPositionMs,
                            pageCounterLabel = counterLabel,
                            allTracks = mutableItems,
                            currentIndex = pageIndex,
                            canHideToVault = canHideToVault,
                            hasPrev = hasPrev,
                            hasNext = hasNext,
                            onPrevTrack = {
                                if (hasPrev) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(pageIndex - 1)
                                    }
                                }
                            },
                            onNextTrack = {
                                if (hasNext) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(pageIndex + 1)
                                    }
                                }
                            },
                            onSelectTrack = { targetIdx ->
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(targetIdx)
                                }
                            },
                            onSwitchToAudioMode = { positionMs, wasPlaying ->
                                savedPositionsMs[item.id] = positionMs
                                resumeAutoPlayIds[item.id] = wasPlaying
                                audioModeOverrides[item.id] = true
                            },
                            onShareMedia = { shareItem(item) },
                            onItemRenamed = { newTitle, newPath ->
                                handleRenamed(pageIndex, newTitle, newPath)
                            },
                            onItemRemoved = { handleRemoved(pageIndex) },
                            onDismiss = onDismiss,
                        )
                    }
                    MediaItemCategory.Music -> {
                        AudioPlayerContent(
                            itemId = item.id,
                            mediaPath = item.mediaPath,
                            title = item.title,
                            subtitle = item.subtitle,
                            thumbnailUrl = item.thumbnailUrl,
                            isCurrentPage = isCurrentPage,
                            autoPlayOnOpen = autoPlayOnOpen,
                            initialPositionMs = initialPositionMs,
                            pageCounterLabel = counterLabel,
                            allTracks = mutableItems,
                            currentIndex = pageIndex,
                            isFromVideoMode = isVideoSwitchedToAudio,
                            canHideToVault = canHideToVault,
                            hasPrev = hasPrev,
                            hasNext = hasNext,
                            onBackToVideo =
                                if (isVideoSwitchedToAudio) {
                                    { positionMs, wasPlaying ->
                                        savedPositionsMs[item.id] = positionMs
                                        resumeAutoPlayIds[item.id] = wasPlaying
                                        audioModeOverrides[item.id] = false
                                    }
                                } else {
                                    null
                                },
                            onPrevTrack = {
                                if (hasPrev) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(pageIndex - 1)
                                    }
                                }
                            },
                            onNextTrack = {
                                if (hasNext) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(pageIndex + 1)
                                    }
                                }
                            },
                            onSelectTrack = { targetIdx ->
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(targetIdx)
                                }
                            },
                            onShareMedia = { shareItem(item) },
                            onItemRenamed = { newTitle, newPath ->
                                handleRenamed(pageIndex, newTitle, newPath)
                            },
                            onItemRemoved = { handleRemoved(pageIndex) },
                            onDismiss = onDismiss,
                        )
                    }
                }
            }
        }
    }
}
