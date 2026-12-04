package com.bettertube.app.ui.page.download

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bettertube.app.R
import com.bettertube.app.data.FeedVideoItem
import com.bettertube.app.ui.components.BetterTubeWordmark
import com.bettertube.app.ui.components.OfflineState
import com.bettertube.app.ui.components.SearchBackgroundMosaic
import com.bettertube.app.ui.components.VideoCard
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors

@Composable
fun SearchTabScreen(
    query: String,
    searchState: SearchUiState,
    clipboardBannerUrl: String?,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: () -> Unit,
    onClearSearch: () -> Unit,
    onDismissClipboardBanner: () -> Unit,
    onAcceptClipboardBanner: () -> Unit,
    onVideoClick: (FeedVideoItem) -> Unit,
    onRetrySearch: () -> Unit,
    onOpenInBrowser: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val submitAction = {
        keyboardController?.hide()
        onSubmitQuery()
    }
    val openBrowserAction = {
        keyboardController?.hide()
        onOpenInBrowser(query.trim())
    }

    if (searchState is SearchUiState.Idle) {
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val topHeroPadding =
                if (maxHeight > 520.dp) (maxHeight * 0.19f).coerceIn(72.dp, 148.dp) else 24.dp

            SearchBackgroundMosaic(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp)
            )

            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .align(Alignment.TopCenter)
                        .padding(
                            top = topHeroPadding,
                            start = 24.dp,
                            end = 24.dp,
                            bottom = 16.dp,
                        ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BetterTubeWordmark()
                Spacer(modifier = Modifier.height(30.dp))
                SearchPillBar(
                    query = query,
                    onQueryChange = onQueryChange,
                    onClear = onClearSearch,
                    onOpenBrowser = openBrowserAction,
                    onSubmit = submitAction,
                )
                AnimatedVisibility(visible = !clipboardBannerUrl.isNullOrBlank()) {
                    clipboardBannerUrl?.let { url ->
                        ClipboardDownloadBanner(
                            url = url,
                            onDownload = onAcceptClipboardBanner,
                            onDismiss = onDismissClipboardBanner,
                            modifier = Modifier.padding(top = 14.dp),
                        )
                    }
                }
            }
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                SearchPillBar(
                    query = query,
                    onQueryChange = onQueryChange,
                    onClear = onClearSearch,
                    onOpenBrowser = openBrowserAction,
                    onSubmit = submitAction,
                )
                AnimatedVisibility(visible = !clipboardBannerUrl.isNullOrBlank()) {
                    clipboardBannerUrl?.let { url ->
                        ClipboardDownloadBanner(
                            url = url,
                            onDownload = onAcceptClipboardBanner,
                            onDismiss = onDismissClipboardBanner,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                }
            }

            when (searchState) {
                is SearchUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.betterTubeColors.accent)
                    }
                }

                is SearchUiState.Error -> {
                    OfflineState(onRetry = onRetrySearch)
                }

                is SearchUiState.Results -> {
                    if (searchState.items.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.search_empty_results, searchState.query),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().testTag("search_results_list"),
                            contentPadding = PaddingValues(bottom = 16.dp),
                        ) {
                            items(
                                items = searchState.items,
                                key = { it.id },
                            ) { video ->
                                VideoCard(
                                    title = video.title,
                                    channelName = video.channelName,
                                    durationText = video.durationText,
                                    thumbnailUrl = video.thumbnailUrl,
                                    avatarUrl = null,
                                    onClick = { onVideoClick(video) },
                                    onDownloadClick = { onVideoClick(video) },
                                    testTag = "search_video_card_${video.id}",
                                )
                            }
                        }
                    }
                }

                SearchUiState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun SearchPillBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onOpenBrowser: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().heightIn(min = 54.dp),
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier.weight(1f).padding(vertical = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle =
                        MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                    cursorBrush = SolidColor(MaterialTheme.betterTubeColors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth().testTag("search_input_field"),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(48.dp).testTag("search_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.search_clear),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            IconButton(
                onClick = onOpenBrowser,
                modifier = Modifier.size(48.dp).testTag("search_open_browser_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Public,
                    contentDescription = stringResource(R.string.search_open_browser),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Box(
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.betterTubeColors.accent)
                        .clickable(onClick = onSubmit)
                        .testTag("search_submit_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = stringResource(R.string.cd_search_button),
                    tint = MaterialTheme.betterTubeColors.onAccent,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun ClipboardDownloadBanner(
    url: String,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag("clipboard_banner"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.accent.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.ContentPaste,
                contentDescription = null,
                tint = MaterialTheme.betterTubeColors.accent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.clipboard_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.betterTubeColors.accent,
                modifier =
                    Modifier.heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onDownload)
                        .testTag("clipboard_banner_download"),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.download),
                        style =
                            MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.betterTubeColors.onAccent,
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp).testTag("clipboard_banner_dismiss"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.clipboard_banner_dismiss),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SearchTabHomePreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            SearchTabScreen(
                query = "",
                searchState = SearchUiState.Idle,
                clipboardBannerUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                onQueryChange = {},
                onSubmitQuery = {},
                onClearSearch = {},
                onDismissClipboardBanner = {},
                onAcceptClipboardBanner = {},
                onVideoClick = {},
                onRetrySearch = {},
            )
        }
    }
}
