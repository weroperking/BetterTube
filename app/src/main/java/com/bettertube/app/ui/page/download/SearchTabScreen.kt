package com.bettertube.app.ui.page.download

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bettertube.app.R
import com.bettertube.app.data.FeedVideoItem
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.BetterTubeWordmark
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.components.OfflineState
import com.bettertube.app.ui.components.VideoCard
import com.bettertube.app.ui.components.rememberMascotGazeController
import com.bettertube.app.ui.components.trackMascotGaze
import com.bettertube.app.ui.theme.BetterTubeColors
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.NetworkUtil
import com.bettertube.app.util.extractUrlFromSharedText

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
    isSearchActive: Boolean = false,
    hotSearches: List<String> = emptyList(),
    searchSuggestions: List<String> = emptyList(),
    onActivateSearch: () -> Unit = {},
    onDeactivateSearch: () -> Unit = {},
    onSelectHotSearch: (String) -> Unit = {},
    onSelectSuggestion: (String) -> Unit = onSelectHotSearch,
    onViewAllSites: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val gazeController = rememberMascotGazeController(initialX = 0f, initialY = 0.1f)
    val submitAction = {
        keyboardController?.hide()
        onSubmitQuery()
    }
    val openBrowserAction = {
        keyboardController?.hide()
        onOpenInBrowser(query.trim())
    }
    val pasteFromClipboard: () -> Unit = {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val rawClip =
            cm?.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()
                ?.trim()
                .orEmpty()
        val extracted = extractUrlFromSharedText(rawClip)
        val candidate = extracted ?: rawClip
        if (candidate.isNotBlank()) {
            onQueryChange(candidate)
            onActivateSearch()
            if (extracted != null) {
                keyboardController?.hide()
                onSubmitQuery()
            }
        } else {
            Toast.makeText(
                    context,
                    context.getString(R.string.search_clipboard_empty),
                    Toast.LENGTH_SHORT,
                )
                .show()
        }
    }

    if (!isSearchActive && searchState is SearchUiState.Idle) {
        // IMG-04 (11 / Home Hub): Pure OLED canvas + docked mascot above wordmark + pill search + quick chips
        BoxWithConstraints(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(MaterialTheme.betterTubeColors.canvas)
                    .trackMascotGaze(gazeController)
        ) {
            val topHeroPadding =
                if (maxHeight > 540.dp) (maxHeight * 0.15f).coerceIn(56.dp, 128.dp) else 20.dp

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
                BetterTubeMascot(
                    pose = MascotPose.Peeking,
                    gazeX = gazeController.targetX,
                    gazeY = gazeController.targetY,
                    modifier = Modifier.size(width = 112.dp, height = 64.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                BetterTubeWordmark()
                Spacer(modifier = Modifier.height(26.dp))
                SearchPillBar(
                    query = query,
                    onQueryChange = {
                        onQueryChange(it)
                        onActivateSearch()
                    },
                    onClear = onClearSearch,
                    onOpenBrowser = openBrowserAction,
                    onSubmit = {
                        onActivateSearch()
                        submitAction()
                    },
                    onClick = onActivateSearch,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.testTag("search_hero_quick_actions"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HeroQuickChip(
                        icon = Icons.Outlined.ContentPaste,
                        label = stringResource(R.string.search_hero_paste),
                        onClick = pasteFromClipboard,
                        testTag = "search_hero_paste_chip",
                    )
                    HeroQuickChip(
                        icon = Icons.Outlined.Public,
                        label = stringResource(R.string.search_hero_sites),
                        onClick = onViewAllSites,
                        testTag = "search_hero_sites_chip",
                    )
                }
                AnimatedVisibility(visible = !clipboardBannerUrl.isNullOrBlank()) {
                    clipboardBannerUrl?.let { url ->
                        ClipboardDownloadBanner(
                            url = url,
                            onDownload = onAcceptClipboardBanner,
                            onDismiss = onDismissClipboardBanner,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                }
            }
        }
    } else {
        // IMG-04 (12 / Active Search): Orange-focused pill search bar + Hot searches + View sites
        BackHandler(enabled = true) {
            onDeactivateSearch()
        }

        Column(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(MaterialTheme.betterTubeColors.canvas)
                    .trackMascotGaze(gazeController)
        ) {
            DedicatedSearchTopBar(
                query = query,
                onQueryChange = onQueryChange,
                onPasteClick = pasteFromClipboard,
                onClear = onClearSearch,
                onBack = onDeactivateSearch,
                onSubmit = submitAction,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )

            AnimatedVisibility(visible = !clipboardBannerUrl.isNullOrBlank()) {
                clipboardBannerUrl?.let { url ->
                    ClipboardDownloadBanner(
                        url = url,
                        onDownload = onAcceptClipboardBanner,
                        onDismiss = onDismissClipboardBanner,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                    )
                }
            }

            when (searchState) {
                is SearchUiState.Idle -> {
                    Column(
                        modifier =
                            Modifier.fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        if (query.isNotBlank() && searchSuggestions.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.betterTubeColors.surfaceCard,
                                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
                            ) {
                                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                    searchSuggestions.forEach { suggestion ->
                                        Row(
                                            modifier =
                                                Modifier.fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        keyboardController?.hide()
                                                        onSelectSuggestion(suggestion)
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                                    .testTag("search_suggestion_${suggestion.hashCode()}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Search,
                                                contentDescription = null,
                                                tint = MaterialTheme.betterTubeColors.accent,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(
                                                text = suggestion,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (hotSearches.isNotEmpty()) {
                            HotSearchesSection(
                                hotSearches = hotSearches,
                                onSelectSearch = { selected ->
                                    onSelectHotSearch(selected)
                                    submitAction()
                                },
                            )
                            Spacer(modifier = Modifier.height(28.dp))
                        }

                        ViewSitesSection(
                            onOpenInBrowser = onOpenInBrowser,
                            onViewAll = onViewAllSites,
                        )
                    }
                }

                is SearchUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.betterTubeColors.accent)
                    }
                }

                is SearchUiState.Error -> {
                    val isOnline =
                        remember(searchState.message, query) { NetworkUtil.isOnline(context) }
                    if (!isOnline) {
                        OfflineState(onRetry = onRetrySearch)
                    } else {
                        val trimmedQuery = query.trim()
                        val looksLikeLink =
                            trimmedQuery.contains("://") ||
                                (trimmedQuery.contains('.') && !trimmedQuery.contains(' '))
                        FeedErrorState(
                            title = stringResource(R.string.search_error_title),
                            message = searchState.message,
                            onRetry = onRetrySearch,
                            retryTestTag = "search_error_retry_button",
                            secondaryActionLabel =
                                if (looksLikeLink) stringResource(R.string.action_open_in_browser)
                                else null,
                            onSecondaryAction =
                                if (looksLikeLink) {
                                    { openBrowserAction() }
                                } else null,
                            secondaryTestTag =
                                if (looksLikeLink) "search_error_browser_button" else null,
                        )
                    }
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
                            contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp),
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
            }
        }
    }
}

@Composable
private fun DedicatedSearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onPasteClick: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        if (query.isEmpty()) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth().heightIn(min = 54.dp),
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.5.dp, MaterialTheme.betterTubeColors.accent),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("search_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.search_navigate_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }

            Box(
                modifier = Modifier.weight(1f).padding(vertical = 12.dp, horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_to_download),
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
                    modifier =
                        Modifier.fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag("dedicated_search_input_field"),
                )
            }

            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("search_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.search_clear),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                IconButton(
                    onClick = onPasteClick,
                    modifier = Modifier.testTag("search_paste_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentPaste,
                        contentDescription = stringResource(R.string.search_paste_link),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            IconButton(
                onClick = onSubmit,
                modifier = Modifier.testTag("search_submit_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = stringResource(R.string.cd_search_button),
                    tint = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HotSearchesSection(
    hotSearches: List<String>,
    onSelectSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.LocalFireDepartment,
                contentDescription = null,
                tint = MaterialTheme.betterTubeColors.accent,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.search_hot_searches),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            hotSearches.forEach { search ->
                Surface(
                    onClick = { onSelectSearch(search) },
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.betterTubeColors.surfaceCard,
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                    modifier =
                        Modifier.heightIn(min = 48.dp)
                            .testTag("hot_search_chip_$search"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocalOffer,
                            contentDescription = null,
                            tint = MaterialTheme.betterTubeColors.accent,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = search,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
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
private fun ViewSitesSection(
    onOpenInBrowser: (String) -> Unit,
    onViewAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.search_view_sites),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 16.dp),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            SiteCircleShortcut(
                name = stringResource(R.string.site_youtube),
                backgroundColor = BetterTubeColors.SiteYoutubeRed,
                icon = Icons.Filled.PlayArrow,
                onClick = { onOpenInBrowser("https://www.youtube.com") },
                testTag = "site_shortcut_youtube",
                modifier = Modifier.weight(1f),
            )

            SiteCircleShortcut(
                name = stringResource(R.string.site_instagram),
                brush =
                    Brush.linearGradient(
                        listOf(
                            BetterTubeColors.SiteInstagramStart,
                            BetterTubeColors.SiteInstagramMid,
                            BetterTubeColors.SiteInstagramEnd,
                        )
                    ),
                icon = Icons.Filled.CameraAlt,
                onClick = { onOpenInBrowser("https://www.instagram.com") },
                testTag = "site_shortcut_instagram",
                modifier = Modifier.weight(1f),
            )

            SiteCircleShortcut(
                name = stringResource(R.string.site_status_saver),
                backgroundColor = BetterTubeColors.SiteStatusGreen,
                icon = Icons.Filled.Chat,
                onClick = { onOpenInBrowser("https://web.whatsapp.com") },
                testTag = "site_shortcut_status_saver",
                modifier = Modifier.weight(1f),
            )

            SiteCircleShortcut(
                name = stringResource(R.string.site_facebook),
                backgroundColor = BetterTubeColors.BrandFacebook,
                letterGlyph = "f",
                onClick = { onOpenInBrowser("https://www.facebook.com") },
                testTag = "site_shortcut_facebook",
                modifier = Modifier.weight(1f),
            )

            SiteCircleShortcut(
                name = stringResource(R.string.site_view_all),
                backgroundColor = MaterialTheme.betterTubeColors.accent,
                icon = Icons.Outlined.GridView,
                onClick = onViewAll,
                testTag = "site_shortcut_view_all",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SiteCircleShortcut(
    name: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    backgroundColor: Color = Color.Transparent,
    brush: Brush? = null,
    icon: ImageVector? = null,
    letterGlyph: String? = null,
) {
    Column(
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 4.dp)
                .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val backgroundModifier =
            if (brush != null) {
                Modifier.background(brush, CircleShape)
            } else {
                Modifier.background(backgroundColor, CircleShape)
            }

        Box(
            modifier =
                Modifier.size(52.dp)
                    .clip(CircleShape)
                    .then(backgroundModifier),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = name,
                    tint = Color.White,
                    modifier = Modifier.size(25.dp),
                )
            } else if (!letterGlyph.isNullOrBlank()) {
                Text(
                    text = letterGlyph,
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SearchPillBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onOpenBrowser: () -> Unit,
    onSubmit: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier =
                    Modifier.weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onClick)
                        .padding(vertical = 14.dp)
                        .testTag("search_input_field"),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = query.ifEmpty { stringResource(R.string.search_hint) },
                    style = MaterialTheme.typography.bodyLarge,
                    color =
                        if (query.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.testTag("search_clear_button"),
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
                modifier = Modifier.testTag("search_open_browser_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Public,
                    contentDescription = stringResource(R.string.search_open_browser),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onSubmit,
                modifier = Modifier.testTag("search_submit_button"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = stringResource(R.string.cd_search_button),
                            tint = MaterialTheme.betterTubeColors.onAccent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroQuickChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        tonalElevation = 0.dp,
        modifier = Modifier.heightIn(min = 48.dp).testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.betterTubeColors.accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.5.dp, MaterialTheme.betterTubeColors.accent.copy(alpha = 0.55f)),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.ContentPaste,
                contentDescription = null,
                tint = MaterialTheme.betterTubeColors.accent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.clipboard_banner_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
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
                onClick = onDownload,
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.betterTubeColors.accent,
                modifier =
                    Modifier.heightIn(min = 48.dp)
                        .testTag("clipboard_banner_download"),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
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
                modifier = Modifier.testTag("clipboard_banner_dismiss"),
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
        Surface(color = MaterialTheme.betterTubeColors.canvas) {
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
