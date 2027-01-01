package com.bettertube.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bettertube.app.R
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.UpdateHighlight
import com.bettertube.app.util.UpdateHighlightCategory
import com.bettertube.app.util.UpdateNotesFormatter
import com.bettertube.app.util.UpdateTable
import com.bettertube.app.util.UpdateUtil
import com.bettertube.app.util.toFileSizeText
import java.io.File

@Composable
fun OtaUpdateDialog(
    state: UpdateUtil.MandatoryUpdateUiState.Available,
    onStartUpdate: () -> Unit,
    onInstallOrGrantPermission: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Dialog(
        onDismissRequest = { onDismiss?.invoke() },
        properties =
            DialogProperties(
                dismissOnBackPress = onDismiss != null,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        BackHandler(enabled = onDismiss == null) {}

        OtaUpdateScreen(
            state = state,
            onStartUpdate = onStartUpdate,
            onInstallOrGrantPermission = onInstallOrGrantPermission,
            onDismiss = onDismiss,
            modifier = modifier,
        )
    }
}

@Composable
fun OtaUpdateScreen(
    state: UpdateUtil.MandatoryUpdateUiState.Available,
    onStartUpdate: () -> Unit,
    onInstallOrGrantPermission: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.betterTubeColors
    val fallbackReleaseNotes = stringResource(R.string.ota_default_release_notes)
    var mascotTapCount by remember { mutableIntStateOf(0) }
    val formattedNotes =
        remember(state.release, fallbackReleaseNotes) {
            UpdateNotesFormatter.format(
                release = state.release,
                fallbackHighlight = fallbackReleaseNotes,
            )
        }

    Surface(
        modifier = modifier.fillMaxSize().testTag("ota_mandatory_update_dialog"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Angled platform icon mosaic fading smoothly down into the dark OLED canvas
            EditorialPlatformBackdrop(modifier = Modifier.fillMaxSize())

            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .widthIn(max = 600.dp)
                        .align(Alignment.Center)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp),
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                // Clean top-left brand row over the faded mosaic
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier.size(30.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Image,
                                ) {
                                    mascotTapCount++
                                }
                                .testTag("ota_mascot_badge"),
                        contentAlignment = Alignment.Center,
                    ) {
                        BetterTubeMascot(
                            pose = MascotPose.SmirkBadge,
                            interactive = false,
                            reactionTrigger = mascotTapCount,
                            contentDescription = stringResource(R.string.cd_mascot_hero),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text =
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onBackground)) {
                                    append("Better")
                                }
                                withStyle(SpanStyle(color = colors.accent)) {
                                    append("Tube")
                                }
                            },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.3).sp,
                    )
                }

                Spacer(modifier = Modifier.height(48.dp))

                // Large open display headline overlapping the lower edge of the mosaic
                Text(
                    text =
                        stringResource(
                            R.string.ota_discover_version_headline,
                            state.latestVersion,
                        ),
                    style =
                        MaterialTheme.typography.displaySmall.copy(
                            fontSize = 34.sp,
                            lineHeight = 40.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.6).sp,
                        ),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.testTag("ota_version_badge"),
                )

                Spacer(modifier = Modifier.height(30.dp))

                // Scrollable open release notes section (clean lines, no heavy card boxes)
                Column(
                    modifier =
                        Modifier.weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.ota_whats_new_banner),
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.94f),
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth().testTag("ota_highlight_list"),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        formattedNotes.highlights.forEach { highlight ->
                            OtaHighlightRow(highlight = highlight)
                        }

                        formattedNotes.tables.forEach { table ->
                            OtaReleaseTableCard(table = table)
                        }

                        if (formattedNotes.footerNotes.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = colors.successGreen,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = formattedNotes.footerNotes.joinToString(" "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                }

                // Live download progress / ready status (inline cleanly above bottom actions)
                if (state.isDownloading || state.readyApkFile != null) {
                    OtaInlineStatus(state = state)
                    Spacer(modifier = Modifier.height(14.dp))
                }

                if (!state.errorMessage.isNullOrBlank()) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f))
                                .padding(12.dp)
                                .testTag("ota_error_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                // Centered green shield verification text
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = colors.successGreen,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.ota_security_verified),
                        style =
                            MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Normal,
                            ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Clean full-width rounded pill CTA in BetterTube Accent
                when {
                    state.isDownloading -> {
                        PrimaryButton(
                            text = stringResource(R.string.ota_downloading_button),
                            onClick = {},
                            enabled = false,
                            testTag = "ota_downloading_button",
                        )
                    }
                    state.readyApkFile != null && state.needsInstallPermission -> {
                        PrimaryButton(
                            text = stringResource(R.string.ota_allow_and_install_button),
                            onClick = onInstallOrGrantPermission,
                            testTag = "ota_allow_install_button",
                        )
                    }
                    state.readyApkFile != null -> {
                        PrimaryButton(
                            text = stringResource(R.string.ota_install_update_button),
                            onClick = onInstallOrGrantPermission,
                            testTag = "ota_install_update_button",
                        )
                    }
                    !state.errorMessage.isNullOrBlank() -> {
                        PrimaryButton(
                            text = stringResource(R.string.ota_retry_download_button),
                            onClick = onStartUpdate,
                            testTag = "ota_retry_download_button",
                        )
                    }
                    else -> {
                        PrimaryButton(
                            text = stringResource(R.string.ota_update_now_button),
                            onClick = onStartUpdate,
                            testTag = "ota_update_now_button",
                        )
                    }
                }

                if (onDismiss != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = onDismiss,
                        modifier =
                            Modifier.fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("ota_not_now_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.ota_not_now),
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun OtaInlineStatus(state: UpdateUtil.MandatoryUpdateUiState.Available) {
    val colors = MaterialTheme.betterTubeColors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (state.isDownloading) {
            if (state.totalBytes > 0L || state.progressPercent > 0) {
                LinearProgressIndicator(
                    progress = { (state.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("ota_download_progress_bar"),
                    color = colors.accent,
                    trackColor = colors.surfaceElevated,
                    strokeCap = StrokeCap.Round,
                )
                val downloadedLabel = state.downloadedBytes.toFileSizeText()
                val totalLabel =
                    if (state.totalBytes > 0L) state.totalBytes.toFileSizeText()
                    else stringResource(R.string.unknown)
                Text(
                    text =
                        stringResource(
                            R.string.ota_downloading_progress_bytes,
                            state.progressPercent,
                            downloadedLabel,
                            totalLabel,
                        ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("ota_download_progress_text"),
                )
            } else {
                LinearProgressIndicator(
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("ota_download_progress_bar"),
                    color = colors.accent,
                    trackColor = colors.surfaceElevated,
                    strokeCap = StrokeCap.Round,
                )
                Text(
                    text =
                        stringResource(
                            R.string.ota_downloading_progress_indeterminate,
                            state.downloadedBytes.toFileSizeText(),
                        ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("ota_download_progress_text"),
                )
            }
        } else if (state.readyApkFile != null) {
            val statusColor =
                if (state.needsInstallPermission) colors.warningOrange else colors.successGreen
            LinearProgressIndicator(
                progress = { 1f },
                modifier =
                    Modifier.fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .testTag("ota_download_progress_bar"),
                color = statusColor,
                trackColor = colors.surfaceElevated,
                strokeCap = StrokeCap.Round,
            )
            Text(
                text =
                    stringResource(
                        if (state.needsInstallPermission) {
                            R.string.ota_install_permission_hint
                        } else {
                            R.string.ota_ready_to_install_hint
                        }
                    ),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = statusColor,
                modifier = Modifier.testTag("ota_install_status_hint"),
            )
            val downloadsFileName = state.downloadsFileName
            if (!downloadsFileName.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 1.dp).size(14.dp),
                    )
                    Text(
                        text =
                            stringResource(
                                R.string.ota_saved_to_downloads,
                                downloadsFileName,
                            ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("ota_downloads_saved_hint"),
                    )
                }
            }
        }
    }
}

@Composable
private fun OtaReleaseTableCard(table: UpdateTable) {
    val colors = MaterialTheme.betterTubeColors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth().testTag("ota_builds_table"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .background(colors.surfaceElevated)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Inventory2,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = table.headers.firstOrNull().orEmpty().ifBlank {
                        stringResource(R.string.ota_included_builds_header)
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                table.headers.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { secondHeader ->
                    Text(
                        text = secondHeader,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            table.rows.forEachIndexed { rowIndex, row ->
                val primaryText = row.firstOrNull().orEmpty()
                val parenStart = primaryText.indexOf('(')
                val titlePart =
                    if (parenStart > 0) primaryText.substring(0, parenStart).trim()
                    else primaryText
                val subtitlePart =
                    if (parenStart > 0) {
                        primaryText.substring(parenStart).trim().removePrefix("(").removeSuffix(")")
                    } else {
                        null
                    }
                val artifactText = row.drop(1).filter { it.isNotBlank() }.joinToString(" · ")

                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = titlePart,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!subtitlePart.isNullOrBlank()) {
                            Text(
                                text = subtitlePart,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (artifactText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.surfaceElevated,
                        ) {
                            Text(
                                text = artifactText,
                                style =
                                    MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                    ),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                if (rowIndex < table.rows.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colors.borderSubtle,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun OtaHighlightRow(highlight: UpdateHighlight) {
    val colors = MaterialTheme.betterTubeColors
    val (icon, tint) =
        when (highlight.category) {
            UpdateHighlightCategory.DOWNLOADS ->
                Icons.Outlined.SystemUpdateAlt to colors.accent
            UpdateHighlightCategory.PLATFORMS ->
                Icons.Outlined.Public to colors.secondaryAccent
            UpdateHighlightCategory.AUDIO ->
                Icons.Outlined.GraphicEq to colors.link
            UpdateHighlightCategory.IMPROVEMENTS ->
                Icons.Outlined.AutoAwesome to colors.accent
        }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.padding(top = 3.dp).size(18.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = highlight.text,
            style =
                MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                ),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f),
            modifier = Modifier.weight(1f),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun OtaUpdateScreenPreview() {
    BetterTubeTheme(darkTheme = true) {
        OtaUpdateScreen(
            state =
                UpdateUtil.MandatoryUpdateUiState.Available(
                    release =
                        UpdateUtil.Release(
                            tagName = "v1.2.9",
                            name = "v1.2.9",
                            htmlUrl = "https://github.com/weroperking/BetterTube-sync/releases/tag/v1.2.9",
                            body =
                                "* Big update for downloads! Playlists and albums now download in the right order, and batch downloads now support 1080p!\n" +
                                    "* We've also added download support for Twitch, Kick, and Bandcamp.\n" +
                                    "* Audio track switching is here! Watch or download in your preferred audio language!",
                        ),
                    currentVersion = "1.2.8",
                    latestVersion = "1.2.9",
                ),
            onStartUpdate = {},
            onInstallOrGrantPermission = {},
            onDismiss = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun OtaUpdateScreenDownloadingPreview() {
    BetterTubeTheme(darkTheme = true) {
        OtaUpdateScreen(
            state =
                UpdateUtil.MandatoryUpdateUiState.Available(
                    release =
                        UpdateUtil.Release(
                            tagName = "v1.2.9",
                            name = "v1.2.9",
                            body =
                                "- Faster parallel batch downloads\n- Improved extraction stability across 28+ platforms",
                        ),
                    currentVersion = "1.2.8",
                    latestVersion = "1.2.9",
                    isDownloading = true,
                    progressPercent = 48,
                    downloadedBytes = 14L * 1024L * 1024L,
                    totalBytes = 29L * 1024L * 1024L,
                ),
            onStartUpdate = {},
            onInstallOrGrantPermission = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun OtaUpdateScreenPermissionPreview() {
    BetterTubeTheme(darkTheme = true) {
        OtaUpdateScreen(
            state =
                UpdateUtil.MandatoryUpdateUiState.Available(
                    release = UpdateUtil.Release(tagName = "v1.2.9", name = "v1.2.9"),
                    currentVersion = "1.2.8",
                    latestVersion = "1.2.9",
                    readyApkFile = File("latest.apk"),
                    needsInstallPermission = true,
                ),
            onStartUpdate = {},
            onInstallOrGrantPermission = {},
        )
    }
}
