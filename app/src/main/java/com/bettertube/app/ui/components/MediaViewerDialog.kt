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
import com.bettertube.app.R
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
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val safeInitial = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { items.size })
    var hasSwipedBetweenPages by remember { mutableStateOf(false) }
    var isActivePageZoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage) {
        isActivePageZoomed = false
        if (pagerState.currentPage != safeInitial) {
            hasSwipedBetweenPages = true
        }
    }

    fun shareItem(item: MediaViewerItem) {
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
                key = { page -> items[page].id },
                userScrollEnabled = !isActivePageZoomed,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize().testTag("media_viewer_pager"),
            ) { pageIndex ->
                val item = items[pageIndex]
                val isCurrentPage = pagerState.currentPage == pageIndex
                val counterLabel =
                    if (items.size > 1) {
                        stringResource(R.string.media_viewer_counter, pageIndex + 1, items.size)
                    } else {
                        null
                    }
                val autoPlayOnOpen =
                    autoPlayInitialItem && pageIndex == safeInitial && !hasSwipedBetweenPages

                val hasPrev = pageIndex > 0
                val hasNext = pageIndex < items.lastIndex

                when (item.category) {
                    MediaItemCategory.Picture -> {
                        ImageViewerContent(
                            mediaPath = item.mediaPath,
                            title = item.title,
                            pageCounterLabel = counterLabel,
                            isCurrentPage = isCurrentPage,
                            onZoomStateChanged = { zoomed ->
                                if (isCurrentPage) isActivePageZoomed = zoomed
                            },
                            onShareMedia = { shareItem(item) },
                            onDismiss = onDismiss,
                        )
                    }
                    MediaItemCategory.Video -> {
                        VideoPlayerContent(
                            mediaPath = item.mediaPath,
                            title = item.title,
                            subtitle = item.subtitle,
                            thumbnailUrl = item.thumbnailUrl,
                            isCurrentPage = isCurrentPage,
                            autoPlayOnOpen = autoPlayOnOpen,
                            pageCounterLabel = counterLabel,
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
                            onShareMedia = { shareItem(item) },
                            onDismiss = onDismiss,
                        )
                    }
                    MediaItemCategory.Music -> {
                        AudioPlayerContent(
                            mediaPath = item.mediaPath,
                            title = item.title,
                            subtitle = item.subtitle,
                            thumbnailUrl = item.thumbnailUrl,
                            isCurrentPage = isCurrentPage,
                            autoPlayOnOpen = autoPlayOnOpen,
                            pageCounterLabel = counterLabel,
                            allTracks = items,
                            currentIndex = pageIndex,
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
                            onShareMedia = { shareItem(item) },
                            onDismiss = onDismiss,
                        )
                    }
                }
            }
        }
    }
}
