package com.bettertube.app.ui.page.download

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bettertube.app.R
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.VideoInfo
import com.bettertube.app.util.toFileSizeText

@Composable
fun MoreFormatsPageContent(
    info: VideoInfo?,
    selectedOption: DownloadFormatOption,
    selectedSubtitlesCount: Int,
    onSelectOption: (DownloadFormatOption) -> Unit,
    onOpenSubtitles: () -> Unit,
    onBack: () -> Unit,
    onDownloadClick: () -> Unit,
    modifier: Modifier = Modifier,
    showSubtitlesRow: Boolean = info != null,
    subtitlesHint: String? = null,
) {
    val musicOptions = FormatCatalog.allMusicOptions
    val videoOptions = FormatCatalog.availableVideoOptions(info)

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .navigationBarsPadding()
    ) {
        SheetSubPageTopBar(
            title = stringResource(R.string.more_formats),
            onBack = onBack,
            backTestTag = "more_formats_back",
        )

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("more_formats_list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "section_music") {
                Text(
                    text = stringResource(R.string.quality_section_music),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            item(key = "music_options_card") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.betterTubeColors.surfaceElevated,
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        musicOptions.forEachIndexed { index, option ->
                            val estimatedBytes = FormatCatalog.estimateAudioBytes(info, option)
                            FormatDetailRadioRow(
                                icon = Icons.Outlined.MusicNote,
                                title = stringResource(option.titleRes),
                                description = stringResource(option.descriptionRes),
                                badge = option.badge?.let { stringResource(it.labelRes) },
                                sizeText = estimatedBytes?.toFileSizeText(),
                                selected = selectedOption.id == option.id,
                                onClick = { onSelectOption(option) },
                                testTag = "more_format_${option.id}",
                            )
                            if (index < musicOptions.lastIndex) {
                                HorizontalDivider(
                                    color = MaterialTheme.betterTubeColors.borderSubtle,
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }
                }
            }

            item(key = "divider_video") {
                Text(
                    text = stringResource(R.string.quality_section_video),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            item(key = "video_options_card") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.betterTubeColors.surfaceElevated,
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        videoOptions.forEachIndexed { index, option ->
                            FormatDetailRadioRow(
                                icon = Icons.Outlined.SmartDisplay,
                                title = stringResource(option.titleRes),
                                description = stringResource(option.descriptionRes),
                                badge = option.badge?.let { stringResource(it.labelRes) },
                                sizeText = option.estimatedBytes?.toFileSizeText(),
                                selected = selectedOption.id == option.id,
                                onClick = { onSelectOption(option) },
                                testTag = "more_format_${option.id}",
                            )
                            if (index < videoOptions.lastIndex) {
                                HorizontalDivider(
                                    color = MaterialTheme.betterTubeColors.borderSubtle,
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (showSubtitlesRow) {
                item(key = "row_subtitles") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.betterTubeColors.surfaceElevated,
                        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        SubtitlesEntryRow(
                            selectedCount = selectedSubtitlesCount,
                            subtitleHint = subtitlesHint,
                            onClick = onOpenSubtitles,
                        )
                    }
                }
            }
        }

        Surface(color = MaterialTheme.betterTubeColors.surfaceCard, tonalElevation = 0.dp) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(
                    color = MaterialTheme.betterTubeColors.borderSubtle,
                    thickness = 1.dp,
                )
                Box(
                    modifier =
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    PrimaryButton(
                        text = stringResource(R.string.download),
                        onClick = onDownloadClick,
                        testTag = "more_formats_download_button",
                    )
                }
            }
        }
    }
}

@Composable
private fun FormatDetailRadioRow(
    icon: ImageVector,
    title: String,
    description: String,
    badge: String?,
    sizeText: String?,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 66.dp)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint =
                if (selected) MaterialTheme.betterTubeColors.accent
                else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!badge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = badge,
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                            color = MaterialTheme.betterTubeColors.accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!sizeText.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = sizeText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        SelectionCircle(selected = selected)
    }
}

@Composable
internal fun SubtitlesEntryRow(
    selectedCount: Int,
    onClick: () -> Unit,
    subtitleHint: String? = null,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 12.dp)
                .testTag("more_formats_subtitles_row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.ClosedCaption,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.subtitles_cc),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitleHint.isNullOrBlank()) {
                Text(
                    text = subtitleHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selectedCount > 0) {
            Text(
                text = stringResource(R.string.subtitles_selected_count, selectedCount),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.betterTubeColors.accent,
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = stringResource(R.string.cd_chevron_right),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun SubtitlesPickerPageContent(
    catalog: SubtitleCatalog,
    selectedCodes: Set<String>,
    onToggleLanguage: (String) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .navigationBarsPadding()
    ) {
        SheetSubPageTopBar(
            title = stringResource(R.string.subtitles_cc),
            onBack = onBack,
            backTestTag = "subtitles_back",
            trailingAction = {
                if (selectedCodes.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier =
                            Modifier.heightIn(min = 48.dp).testTag("subtitles_clear_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.search_clear),
                            color = MaterialTheme.betterTubeColors.accent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            },
        )

        if (catalog.isEmpty) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.subtitles_none_available),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("subtitles_picker_list"),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (catalog.availableLanguages.isNotEmpty()) {
                    item(key = "header_available_subs") {
                        Text(
                            text = stringResource(R.string.subtitles_cc),
                            style =
                                MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    item(key = "available_subs_card") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.betterTubeColors.surfaceElevated,
                            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                catalog.availableLanguages.forEachIndexed { index, item ->
                                    val label =
                                        if (item.isAutoGenerated) {
                                            stringResource(
                                                R.string.subtitles_auto_generated,
                                                item.displayName,
                                            )
                                        } else {
                                            item.displayName
                                        }
                                    SubtitleCheckRow(
                                        label = label,
                                        checked = item.code in selectedCodes,
                                        onClick = { onToggleLanguage(item.code) },
                                        testTag = "subtitle_lang_${item.code}",
                                    )
                                    if (index < catalog.availableLanguages.lastIndex) {
                                        HorizontalDivider(
                                            color = MaterialTheme.betterTubeColors.borderSubtle,
                                            thickness = 0.5.dp,
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (catalog.autoTranslateLanguages.isNotEmpty()) {
                    item(key = "header_auto_translate") {
                        Text(
                            text = stringResource(R.string.subtitles_auto_translate),
                            style =
                                MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    item(key = "auto_translate_card") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.betterTubeColors.surfaceElevated,
                            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                catalog.autoTranslateLanguages.forEachIndexed { index, item ->
                                    SubtitleCheckRow(
                                        label = item.displayName,
                                        checked = item.code in selectedCodes,
                                        onClick = { onToggleLanguage(item.code) },
                                        testTag = "subtitle_auto_lang_${item.code}",
                                    )
                                    if (index < catalog.autoTranslateLanguages.lastIndex) {
                                        HorizontalDivider(
                                            color = MaterialTheme.betterTubeColors.borderSubtle,
                                            thickness = 0.5.dp,
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleCheckRow(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 54.dp)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onClick() })
                .padding(horizontal = 18.dp, vertical = 12.dp)
                .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(16.dp))
        SelectionCircle(selected = checked)
    }
}

@Composable
private fun SheetSubPageTopBar(
    title: String,
    onBack: () -> Unit,
    backTestTag: String,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag(backTestTag),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = stringResource(R.string.back),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        trailingAction?.invoke()
    }
}

@Composable
private fun SelectionCircle(selected: Boolean) {
    val accent = MaterialTheme.betterTubeColors.accent
    val onAccent = MaterialTheme.betterTubeColors.onAccent
    val outline = MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier =
            Modifier.size(24.dp)
                .clip(CircleShape)
                .then(
                    if (selected) Modifier.background(accent)
                    else Modifier.border(width = 1.75.dp, color = outline, shape = CircleShape)
                ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = stringResource(R.string.cd_subtitles_selected),
                tint = onAccent,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MoreFormatsPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            MoreFormatsPageContent(
                info = null,
                selectedOption = FormatCatalog.AudioM4a128,
                selectedSubtitlesCount = 2,
                onSelectOption = {},
                onOpenSubtitles = {},
                onBack = {},
                onDownloadClick = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SubtitlesPickerPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            SubtitlesPickerPageContent(
                catalog =
                    SubtitleCatalog(
                        availableLanguages =
                            listOf(
                                SubtitleLanguageOption("en", "English", false, false),
                                SubtitleLanguageOption("ja", "Japanese", false, false),
                                SubtitleLanguageOption("en-orig", "English", true, false),
                            ),
                        autoTranslateLanguages =
                            listOf(
                                SubtitleLanguageOption("fr", "French", false, true),
                                SubtitleLanguageOption("es", "Spanish", false, true),
                            ),
                    ),
                selectedCodes = setOf("en", "ja"),
                onToggleLanguage = {},
                onClearAll = {},
                onBack = {},
            )
        }
    }
}
