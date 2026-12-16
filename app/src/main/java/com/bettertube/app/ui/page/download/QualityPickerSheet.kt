@file:OptIn(ExperimentalMaterial3Api::class)

package com.bettertube.app.ui.page.download

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GifBox
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterBottomSheet
import com.bettertube.app.ui.components.BetterDialog
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.BugReportChoiceDialog
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.components.OfflineState
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.RadioRow
import com.bettertube.app.ui.components.WireframePaperclip
import com.bettertube.app.ui.theme.BetterTubeHandwriting
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.BrokenSiteReportUtil
import com.bettertube.app.util.GalleryMediaItem
import com.bettertube.app.util.NetworkUtil
import com.bettertube.app.util.VideoInfo
import com.bettertube.app.util.resolveBestThumbnailUrl
import com.bettertube.app.util.toFileSizeText

@Composable
fun QualityPickerSheet(
    state: QualitySheetState,
    currentStep: QualitySheetStep,
    selectedOption: DownloadFormatOption,
    selectedSubtitleCodes: Set<String>,
    onSelectOption: (DownloadFormatOption) -> Unit,
    onOpenMoreFormats: () -> Unit,
    onOpenSubtitles: () -> Unit,
    onNavigateBackInSheet: () -> Boolean,
    onToggleSubtitle: (String) -> Unit,
    onClearSubtitles: () -> Unit,
    onDownloadClick: () -> Unit,
    onRetryFetch: (String) -> Unit,
    onOpenInBrowser: ((String) -> Unit)? = null,
    onToggleGalleryItem: (String) -> Unit = {},
    onToggleGallerySelectAll: () -> Unit = {},
    onToggleGalleryConvertToGif: () -> Unit = {},
    onToggleGalleryIncludeAudio: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    if (state is QualitySheetState.Hidden) return

    val context = LocalContext.current
    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            onDownloadClick()
        }
    val startDownloadWithPermissionCheck = {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onDownloadClick()
        }
    }

    var showBugReportDialog by rememberSaveable { mutableStateOf(false) }

    if (showBugReportDialog && state is QualitySheetState.Error) {
        BugReportChoiceDialog(
            onDismiss = { showBugReportDialog = false },
            failedUrl = state.url,
            errorMessage = state.rawError ?: state.message,
        )
    }

    BetterBottomSheet(
        onDismissRequest = {
            if (!onNavigateBackInSheet()) {
                onDismiss()
            }
        },
        mascotPose = MascotPose.GrippingSheet,
    ) {
        BackHandler(enabled = currentStep != QualitySheetStep.Quick) {
            onNavigateBackInSheet()
        }

        when (state) {
            is QualitySheetState.Loading -> {
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.betterTubeColors.accent,
                        strokeWidth = 3.5.dp,
                        modifier = Modifier.size(44.dp),
                    )
                    Text(
                        text = stringResource(R.string.quality_fetching_metadata),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.quality_fetching_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.betterTubeColors.surfaceElevated,
                        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.url,
                            style = BetterTubeHandwriting.Annotation,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier =
                            Modifier.heightIn(min = 48.dp).testTag("quality_cancel_loading"),
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.betterTubeColors.accent,
                        )
                    }
                }
            }

            is QualitySheetState.Error -> {
                val isOnline = remember(state.url, state.message) { NetworkUtil.isOnline(context) }
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = 16.dp)
                ) {
                    if (!isOnline) {
                        OfflineState(onRetry = { onRetryFetch(state.url) })
                    } else {
                        val browserUrl =
                            remember(state.url, state.rawError) {
                                BrokenSiteReportUtil.suggestedBrowserUrl(state.url, state.rawError)
                            }
                        val offerBrowser =
                            remember(state.rawError) {
                                onOpenInBrowser != null &&
                                    (BrokenSiteReportUtil.shouldOfferBrowserFallback(state.rawError) ||
                                        state.rawError.isBlank())
                            }
                        ExtractionErrorSheetContent(
                            failedUrl = state.url,
                            friendlyMessage = state.message,
                            onRetry = { onRetryFetch(state.url) },
                            onOpenInBrowser =
                                if (offerBrowser && onOpenInBrowser != null) {
                                    {
                                        onDismiss()
                                        onOpenInBrowser(browserUrl)
                                    }
                                } else null,
                            onReportBrokenSite = {
                                showBugReportDialog = true
                            },
                        )
                    }
                }
            }

            is QualitySheetState.Ready -> {
                val info = state.info
                val subtitleCatalog = remember(info) { FormatCatalog.extractSubtitleCatalog(info) }
                when (currentStep) {
                    QualitySheetStep.Quick ->
                        QuickQualitySheetContent(
                            title = info.title.ifBlank { state.url },
                            subtitle = info.uploader ?: info.channel,
                            info = info,
                            hasPartialFormatWarning = state.hasPartialFormatWarning,
                            selectedOption = selectedOption,
                            onSelectOption = onSelectOption,
                            onMoreFormatsClick = onOpenMoreFormats,
                            onDownloadClick = startDownloadWithPermissionCheck,
                            showSubtitlesRow = !subtitleCatalog.isEmpty,
                            selectedSubtitlesCount = selectedSubtitleCodes.size,
                            onOpenSubtitles = onOpenSubtitles,
                        )

                    QualitySheetStep.MoreFormats ->
                        MoreFormatsPageContent(
                            info = info,
                            selectedOption = selectedOption,
                            selectedSubtitlesCount = selectedSubtitleCodes.size,
                            onSelectOption = onSelectOption,
                            onOpenSubtitles = onOpenSubtitles,
                            onBack = { onNavigateBackInSheet() },
                            onDownloadClick = startDownloadWithPermissionCheck,
                        )

                    QualitySheetStep.Subtitles ->
                        SubtitlesPickerPageContent(
                            catalog = subtitleCatalog,
                            selectedCodes = selectedSubtitleCodes,
                            onToggleLanguage = onToggleSubtitle,
                            onClearAll = onClearSubtitles,
                            onBack = { onNavigateBackInSheet() },
                        )
                }
            }

            is QualitySheetState.Playlist -> {
                val itemCount = state.selectedCount
                val showSubs = state.isImportedPlaylist || !state.subtitleCatalog.isEmpty
                val subHint =
                    if (state.isImportedPlaylist) {
                        stringResource(R.string.playlist_subtitles_hint)
                    } else null
                val subtitleRes =
                    if (state.isImportedPlaylist) R.string.playlist_selected_tracks_subtitle
                    else R.string.playlist_selected_subtitle
                when (currentStep) {
                    QualitySheetStep.Quick ->
                        QuickQualitySheetContent(
                            title = state.result.title ?: state.url,
                            subtitle = stringResource(subtitleRes, itemCount),
                            info = null,
                            selectedOption = selectedOption,
                            onSelectOption = onSelectOption,
                            onMoreFormatsClick = onOpenMoreFormats,
                            onDownloadClick = startDownloadWithPermissionCheck,
                            showSubtitlesRow = showSubs,
                            selectedSubtitlesCount = selectedSubtitleCodes.size,
                            subtitlesHint = subHint,
                            onOpenSubtitles = onOpenSubtitles,
                        )

                    QualitySheetStep.MoreFormats ->
                        MoreFormatsPageContent(
                            info = null,
                            selectedOption = selectedOption,
                            selectedSubtitlesCount = selectedSubtitleCodes.size,
                            onSelectOption = onSelectOption,
                            onOpenSubtitles = onOpenSubtitles,
                            onBack = { onNavigateBackInSheet() },
                            onDownloadClick = startDownloadWithPermissionCheck,
                            showSubtitlesRow = showSubs,
                            subtitlesHint = subHint,
                        )

                    QualitySheetStep.Subtitles ->
                        SubtitlesPickerPageContent(
                            catalog = state.subtitleCatalog,
                            selectedCodes = selectedSubtitleCodes,
                            onToggleLanguage = onToggleSubtitle,
                            onClearAll = onClearSubtitles,
                            onBack = { onNavigateBackInSheet() },
                        )
                }
            }

            is QualitySheetState.ImageGallery -> {
                ImageGallerySheetContent(
                    state = state,
                    onToggleItem = onToggleGalleryItem,
                    onToggleSelectAll = onToggleGallerySelectAll,
                    onToggleConvertToGif = onToggleGalleryConvertToGif,
                    onToggleIncludeAudio = onToggleGalleryIncludeAudio,
                    onDownloadClick = startDownloadWithPermissionCheck,
                )
            }

            is QualitySheetState.DrmProtected -> {
                DrmProtectedSheetContent(
                    platformName = state.platformName,
                    message = state.message,
                    onDismiss = onDismiss,
                )
            }

            QualitySheetState.Hidden -> Unit
        }
    }
}

@Composable
private fun ImageGallerySheetContent(
    state: QualitySheetState.ImageGallery,
    onToggleItem: (String) -> Unit,
    onToggleSelectAll: () -> Unit,
    onToggleConvertToGif: () -> Unit,
    onToggleIncludeAudio: () -> Unit,
    onDownloadClick: () -> Unit,
) {
    val gallery = state.gallery
    val hasMotionGifs = remember(gallery.items) { gallery.items.any { it.isMotionGif } }
    val hasOptionalAudio = !gallery.optionalAudioUrl.isNullOrBlank()

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
                .testTag("image_gallery_sheet")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.gallery_sheet_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = gallery.title.ifBlank { gallery.sourceUrl },
                    style = BetterTubeHandwriting.Subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text =
                        stringResource(
                            R.string.gallery_selected_count,
                            state.selectedIds.size,
                            gallery.items.size,
                        ),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.betterTubeColors.accent,
                )
            }

            if (gallery.items.size > 1) {
                TextButton(
                    onClick = onToggleSelectAll,
                    modifier =
                        Modifier.heightIn(min = 48.dp)
                            .testTag("gallery_select_all_button"),
                ) {
                    Text(
                        text =
                            stringResource(
                                if (state.allSelected) R.string.gallery_deselect_all
                                else R.string.gallery_select_all
                            ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.betterTubeColors.accent,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(
            color = MaterialTheme.betterTubeColors.borderSubtle,
            thickness = 1.dp,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(modifier = Modifier.height(14.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("gallery_horizontal_strip"),
        ) {
            itemsIndexed(
                items = gallery.items,
                key = { _, item -> item.id },
            ) { index, item ->
                val isSelected = item.id in state.selectedIds
                GalleryThumbnailCard(
                    index = index,
                    totalCount = gallery.items.size,
                    item = item,
                    selected = isSelected,
                    onClick = { onToggleItem(item.id) },
                )
            }
        }

        if (hasMotionGifs || hasOptionalAudio) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.betterTubeColors.surfaceElevated,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (hasMotionGifs) {
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .toggleable(
                                        value = state.convertMotionToGif,
                                        role = Role.Switch,
                                        onValueChange = { onToggleConvertToGif() },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .testTag("gallery_convert_gif_row"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GifBox,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.gallery_convert_gif_toggle),
                                    style =
                                        MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Medium
                                        ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.gallery_convert_gif_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = state.convertMotionToGif,
                                onCheckedChange = { onToggleConvertToGif() },
                                colors =
                                    SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = MaterialTheme.betterTubeColors.accent,
                                        checkedBorderColor = Color.Transparent,
                                        uncheckedThumbColor = Color.White,
                                        uncheckedTrackColor = MaterialTheme.betterTubeColors.surfaceCard,
                                        uncheckedBorderColor = MaterialTheme.betterTubeColors.borderSubtle,
                                    ),
                            )
                        }
                    }

                    if (hasMotionGifs && hasOptionalAudio) {
                        HorizontalDivider(
                            color = MaterialTheme.betterTubeColors.borderSubtle,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }

                    if (hasOptionalAudio) {
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .toggleable(
                                        value = state.includeAudio,
                                        role = Role.Switch,
                                        onValueChange = { onToggleIncludeAudio() },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("gallery_include_audio_row"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.gallery_include_audio_toggle),
                                style =
                                    MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Medium
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = state.includeAudio,
                                onCheckedChange = { onToggleIncludeAudio() },
                                colors =
                                    SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = MaterialTheme.betterTubeColors.accent,
                                        checkedBorderColor = Color.Transparent,
                                        uncheckedThumbColor = Color.White,
                                        uncheckedTrackColor = MaterialTheme.betterTubeColors.surfaceCard,
                                        uncheckedBorderColor = MaterialTheme.betterTubeColors.borderSubtle,
                                    ),
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        PrimaryButton(
            text =
                if (gallery.items.size == 1 && !hasOptionalAudio) {
                    stringResource(R.string.download)
                } else {
                    stringResource(R.string.gallery_download_count, state.selectedCount)
                },
            enabled = state.selectedCount > 0,
            leadingIcon = Icons.Filled.Download,
            onClick = onDownloadClick,
            modifier = Modifier.padding(horizontal = 20.dp),
            testTag = "gallery_download_button",
        )
    }
}

@Composable
private fun GalleryThumbnailCard(
    index: Int,
    totalCount: Int,
    item: GalleryMediaItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val imageModel =
        remember(item.thumbnailUrl, item.refererUrl, item.cookieHeader, item.userAgent) {
            ImageRequest.Builder(context)
                .data(item.thumbnailUrl)
                .apply {
                    if (item.refererUrl.isNotBlank()) addHeader("Referer", item.refererUrl)
                    if (item.cookieHeader.isNotBlank()) addHeader("Cookie", item.cookieHeader)
                    if (item.userAgent.isNotBlank()) addHeader("User-Agent", item.userAgent)
                }
                .crossfade(true)
                .build()
        }

    val shape = RoundedCornerShape(18.dp)
    val borderStroke =
        if (selected) {
            BorderStroke(2.dp, MaterialTheme.betterTubeColors.accent)
        } else {
            BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle)
        }

    Box(
        modifier =
            Modifier.width(126.dp)
                .height(164.dp)
                .clip(shape)
                .border(borderStroke, shape)
                .background(MaterialTheme.betterTubeColors.surfaceElevated)
                .toggleable(
                    value = selected,
                    role = Role.Checkbox,
                    onValueChange = { onClick() },
                )
                .testTag("gallery_card_$index")
    ) {
        AsyncImage(
            model = imageModel,
            contentDescription = stringResource(R.string.gallery_slide_cd, index + 1),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // Top-right wireframe paperclip accent (IMG-02 05)
        Box(
            modifier =
                Modifier.align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.betterTubeColors.badgeOverlay),
            contentAlignment = Alignment.Center,
        ) {
            WireframePaperclip(
                tint = Color.White,
                modifier = Modifier.size(15.dp),
            )
        }

        val badgeLabel =
            when {
                item.isGif -> stringResource(R.string.gallery_badge_gif)
                item.isVideo -> stringResource(R.string.gallery_badge_video)
                totalCount > 1 -> "${index + 1}/$totalCount"
                else -> item.fileExtension.uppercase()
            }

        // Bottom-left format badge pill (IMG-02 05)
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.betterTubeColors.badgeOverlay,
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
        ) {
            Text(
                text = badgeLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.betterTubeColors.badgeContent,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }

        // Bottom-right selection checkmark circle (IMG-02 05)
        Box(
            modifier =
                Modifier.align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.betterTubeColors.accent
                        else MaterialTheme.betterTubeColors.badgeOverlay
                    )
                    .border(
                        width = if (selected) 0.dp else 1.5.dp,
                        color =
                            if (selected) MaterialTheme.betterTubeColors.accent
                            else MaterialTheme.betterTubeColors.badgeContent,
                        shape = CircleShape,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = stringResource(R.string.cd_selected),
                    tint = MaterialTheme.betterTubeColors.onAccent,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickQualitySheetContent(
    title: String,
    subtitle: String?,
    info: VideoInfo?,
    hasPartialFormatWarning: Boolean = false,
    selectedOption: DownloadFormatOption,
    onSelectOption: (DownloadFormatOption) -> Unit,
    onMoreFormatsClick: () -> Unit,
    onDownloadClick: () -> Unit,
    showSubtitlesRow: Boolean = false,
    selectedSubtitlesCount: Int = 0,
    subtitlesHint: String? = null,
    onOpenSubtitles: () -> Unit = {},
) {
    val quickMusic = FormatCatalog.quickMusicOptions
    val quickVideo = remember(info) { FormatCatalog.quickVideoOptions(info) }

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 18.dp)
    ) {
        val previewThumbnail = remember(info) { info?.resolveBestThumbnailUrl()?.takeIf { it.isNotBlank() } }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (previewThumbnail != null) {
                Box(
                    modifier =
                        Modifier.size(width = 88.dp, height = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                1.dp,
                                MaterialTheme.betterTubeColors.borderSubtle,
                                RoundedCornerShape(12.dp),
                            )
                            .background(MaterialTheme.betterTubeColors.surfaceElevated),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model =
                            ImageRequest.Builder(LocalContext.current)
                                .data(previewThumbnail)
                                .crossfade(true)
                                .build(),
                        contentDescription = stringResource(R.string.cd_video_thumbnail),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().testTag("quality_sheet_thumbnail"),
                    )
                    Box(
                        modifier =
                            Modifier.size(26.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.betterTubeColors.badgeOverlay),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.quality_sheet_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.16f),
                        border =
                            BorderStroke(
                                1.dp,
                                MaterialTheme.betterTubeColors.accent.copy(alpha = 0.40f),
                            ),
                    ) {
                        Text(
                            text = subtitle,
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.betterTubeColors.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }

        if (hasPartialFormatWarning) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.betterTubeColors.surfaceElevated,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .testTag("quality_partial_format_notice"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.betterTubeColors.warningOrange,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.warning_partial_formats_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        QualitySectionHeader(title = stringResource(R.string.quality_section_music))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.betterTubeColors.surfaceElevated,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                quickMusic.forEachIndexed { index, option ->
                    val estimatedSize =
                        FormatCatalog.estimateAudioBytes(info, option)?.toFileSizeText()
                    RadioRow(
                        title = stringResource(option.quickTitleRes ?: option.titleRes),
                        trailingText = estimatedSize,
                        leadingIcon = Icons.Outlined.MusicNote,
                        selected = selectedOption.id == option.id,
                        onClick = { onSelectOption(option) },
                        testTag = "quality_preset_${option.id}",
                    )
                    if (index < quickMusic.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.betterTubeColors.borderSubtle,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        QualitySectionHeader(title = stringResource(R.string.quality_section_video))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.betterTubeColors.surfaceElevated,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                quickVideo.forEachIndexed { index, option ->
                    RadioRow(
                        title = stringResource(option.titleRes),
                        trailingText = option.estimatedBytes?.toFileSizeText(),
                        leadingIcon = Icons.Outlined.SmartDisplay,
                        selected = selectedOption.id == option.id,
                        onClick = { onSelectOption(option) },
                        testTag = "quality_preset_${option.id}",
                    )
                    if (index < quickVideo.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.betterTubeColors.borderSubtle,
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.betterTubeColors.surfaceElevated,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable(role = Role.Button, onClick = onMoreFormatsClick)
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                            .testTag("quality_more_formats_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.more_formats),
                        style =
                            MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.more_formats_all),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.cd_chevron_right),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }

                if (showSubtitlesRow) {
                    HorizontalDivider(
                        color = MaterialTheme.betterTubeColors.borderSubtle,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    SubtitlesEntryRow(
                        selectedCount = selectedSubtitlesCount,
                        subtitleHint = subtitlesHint,
                        onClick = onOpenSubtitles,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        val selectedOptionRes =
            when (selectedOption) {
                is DownloadFormatOption.Audio ->
                    selectedOption.quickTitleRes ?: selectedOption.titleRes
                is DownloadFormatOption.Video -> selectedOption.titleRes
            }
        Text(
            text =
                stringResource(
                    R.string.quality_selected_summary,
                    stringResource(selectedOptionRes),
                ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
                    .testTag("quality_selected_summary"),
        )
        Spacer(modifier = Modifier.height(6.dp))
        PrimaryButton(
            text = stringResource(R.string.download),
            onClick = onDownloadClick,
            modifier = Modifier.padding(horizontal = 20.dp),
            testTag = "quality_download_button",
        )
    }
}

@Composable
private fun ExtractionErrorSheetContent(
    failedUrl: String,
    friendlyMessage: String,
    onRetry: () -> Unit,
    onOpenInBrowser: (() -> Unit)?,
    onReportBrokenSite: () -> Unit,
) {
    val host = remember(failedUrl) { BrokenSiteReportUtil.extractHostOnly(failedUrl) }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.extraction_error_title),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.extraction_error_host, host),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.betterTubeColors.accent,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.betterTubeColors.surfaceElevated,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            modifier = Modifier.fillMaxWidth().testTag("quality_error_message_box"),
        ) {
            Text(
                text = friendlyMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(14.dp),
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        PrimaryButton(
            text = stringResource(R.string.retry),
            onClick = onRetry,
            leadingIcon = Icons.Outlined.Refresh,
            testTag = "quality_error_retry_button",
        )
        if (onOpenInBrowser != null) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onOpenInBrowser,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("quality_error_browser_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Public,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_open_in_browser),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onReportBrokenSite,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            colors =
                ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("quality_error_report_button"),
        ) {
            Icon(
                imageVector = Icons.Outlined.BugReport,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.report_broken_site),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun DrmProtectedSheetContent(
    platformName: String,
    message: String,
    onDismiss: () -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .testTag("quality_drm_sheet"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.betterTubeColors.warningOrange.copy(alpha = 0.14f),
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.betterTubeColors.warningOrange,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.drm_protected_title),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.betterTubeColors.surfaceElevated,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        ) {
            Text(
                text = platformName,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.betterTubeColors.accent,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.betterTubeColors.surfaceElevated,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            modifier = Modifier.fillMaxWidth().testTag("quality_drm_message_box"),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(14.dp),
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        PrimaryButton(
            text = stringResource(R.string.drm_protected_dismiss),
            onClick = onDismiss,
            testTag = "quality_drm_dismiss_button",
        )
    }
}

@Composable
private fun QualitySectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
    )
}

@Composable
fun DownloadStartedDialog(
    onViewDownloads: () -> Unit,
    onDismiss: () -> Unit,
) {
    BetterDialog(
        title = stringResource(R.string.download_started_title),
        message = stringResource(R.string.download_started_message),
        icon = Icons.Filled.Download,
        primaryText = stringResource(R.string.view_action),
        secondaryText = stringResource(R.string.not_now),
        onPrimaryClick = onViewDownloads,
        onSecondaryClick = onDismiss,
        onDismissRequest = onDismiss,
        headerContent = {
            BetterTubeMascot(
                pose = MascotPose.DownloadBadge,
                contentDescription = stringResource(R.string.cd_mascot_hero),
                modifier = Modifier.size(92.dp),
            )
        },
    )
}

@Preview(showBackground = true)
@Composable
private fun QuickQualitySheetPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            QuickQualitySheetContent(
                title = "Big Buck Bunny 60fps 4K",
                subtitle = "Blender Foundation",
                info = null,
                selectedOption = FormatCatalog.quickVideoOptions(null).first(),
                onSelectOption = {},
                onMoreFormatsClick = {},
                onDownloadClick = {},
            )
        }
    }
}
