package com.bettertube.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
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
    val uriHandler = LocalUriHandler.current
    val fallbackReleaseNotes = stringResource(R.string.ota_default_release_notes)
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

                // Top header: compact BetterTube brand + version transition pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BetterTubeBadge(modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text =
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onBackground)) {
                                    append("Better")
                                }
                                withStyle(SpanStyle(color = MaterialTheme.betterTubeColors.accent)) {
                                    append("Tube")
                                }
                            },
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.3).sp,
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.14f),
                        border =
                            BorderStroke(
                                1.dp,
                                MaterialTheme.betterTubeColors.accent.copy(alpha = 0.28f),
                            ),
                    ) {
                        Text(
                            text =
                                stringResource(
                                    R.string.ota_version_transition,
                                    state.currentVersion,
                                    state.latestVersion,
                                ),
                            style =
                                MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                            color = MaterialTheme.betterTubeColors.accent,
                            maxLines = 1,
                            softWrap = false,
                            modifier =
                                Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    .testTag("ota_version_badge"),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Editorial full-screen headline
                Text(
                    text =
                        stringResource(
                            R.string.ota_discover_version_headline,
                            state.latestVersion,
                        ),
                    style =
                        MaterialTheme.typography.displaySmall.copy(
                            fontSize = 32.sp,
                            lineHeight = 38.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp,
                        ),
                    color = MaterialTheme.colorScheme.onBackground,
                )

                Spacer(modifier = Modifier.height(26.dp))

                // Scrollable structured changelog + sleek GitHub release pill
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
                            tint = MaterialTheme.betterTubeColors.accent,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.ota_whats_new_banner),
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth().testTag("ota_highlight_list"),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        formattedNotes.highlights.forEach { highlight ->
                            OtaHighlightRow(highlight = highlight)
                        }
                    }

                    val githubUrl = formattedNotes.githubUrl
                    if (!githubUrl.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(22.dp))
                        Surface(
                            onClick = { uriHandler.openUri(githubUrl) },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            border =
                                BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant,
                                ),
                            modifier =
                                Modifier.heightIn(min = 48.dp)
                                    .testTag("ota_github_release_pill"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Code,
                                    contentDescription = null,
                                    tint = MaterialTheme.betterTubeColors.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text =
                                        stringResource(
                                            R.string.ota_view_github_release,
                                            formattedNotes.githubPillLabel ?: state.latestVersion,
                                        ),
                                    style =
                                        MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Live download progress / ready / error status strip
                if (state.isDownloading || state.readyApkFile != null) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (state.isDownloading) {
                            if (state.totalBytes > 0L || state.progressPercent > 0) {
                                LinearProgressIndicator(
                                    progress = { (state.progressPercent / 100f).coerceIn(0f, 1f) },
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(50))
                                            .testTag("ota_download_progress_bar"),
                                    color = MaterialTheme.betterTubeColors.accent,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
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
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(50))
                                            .testTag("ota_download_progress_bar"),
                                    color = MaterialTheme.betterTubeColors.accent,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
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
                            LinearProgressIndicator(
                                progress = { 1f },
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50))
                                        .testTag("ota_download_progress_bar"),
                                color = MaterialTheme.betterTubeColors.successGreen,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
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
                                style = MaterialTheme.typography.bodySmall,
                                color =
                                    if (state.needsInstallPermission) {
                                        MaterialTheme.betterTubeColors.warningOrange
                                    } else {
                                        MaterialTheme.betterTubeColors.successGreen
                                    },
                                modifier = Modifier.testTag("ota_install_status_hint"),
                            )
                        }
                    }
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

                // Bottom docked trust bar + Primary pill CTA + optional Not now
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.betterTubeColors.divider.copy(alpha = 0.6f),
                )
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.betterTubeColors.successGreen,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.ota_security_verified),
                        style =
                            MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium
                            ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                when {
                    state.isDownloading -> {
                        PrimaryButton(
                            text = stringResource(R.string.ota_downloading_button),
                            onClick = {},
                            enabled = false,
                            leadingIcon = Icons.Outlined.Download,
                            testTag = "ota_downloading_button",
                        )
                    }
                    state.readyApkFile != null && state.needsInstallPermission -> {
                        PrimaryButton(
                            text = stringResource(R.string.ota_allow_and_install_button),
                            onClick = onInstallOrGrantPermission,
                            leadingIcon = Icons.Outlined.Security,
                            testTag = "ota_allow_install_button",
                        )
                    }
                    state.readyApkFile != null -> {
                        PrimaryButton(
                            text = stringResource(R.string.ota_install_update_button),
                            onClick = onInstallOrGrantPermission,
                            leadingIcon = Icons.Outlined.InstallMobile,
                            testTag = "ota_install_update_button",
                        )
                    }
                    !state.errorMessage.isNullOrBlank() -> {
                        PrimaryButton(
                            text = stringResource(R.string.ota_retry_download_button),
                            onClick = onStartUpdate,
                            leadingIcon = Icons.Outlined.Refresh,
                            testTag = "ota_retry_download_button",
                        )
                    }
                    else -> {
                        PrimaryButton(
                            text = stringResource(R.string.ota_update_now_button),
                            onClick = onStartUpdate,
                            leadingIcon = Icons.Outlined.Download,
                            testTag = "ota_update_now_button",
                        )
                    }
                }

                if (onDismiss != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = onDismiss,
                        modifier =
                            Modifier.fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("ota_not_now_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.ota_not_now),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun OtaHighlightRow(highlight: UpdateHighlight) {
    val (icon, tint) =
        when (highlight.category) {
            UpdateHighlightCategory.DOWNLOADS ->
                Icons.Outlined.SystemUpdateAlt to MaterialTheme.betterTubeColors.accent
            UpdateHighlightCategory.PLATFORMS ->
                Icons.Outlined.Public to MaterialTheme.betterTubeColors.progressBlue
            UpdateHighlightCategory.AUDIO ->
                Icons.Outlined.GraphicEq to MaterialTheme.betterTubeColors.link
            UpdateHighlightCategory.IMPROVEMENTS ->
                Icons.Outlined.AutoAwesome to MaterialTheme.betterTubeColors.successGreen
        }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = tint.copy(alpha = 0.16f),
            modifier = Modifier.padding(top = 2.dp).size(32.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Text(
            text = highlight.text,
            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp),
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
                            tagName = "v1.2.4",
                            name = "v1.2.4",
                            htmlUrl = "https://github.com/weroperking/BetterTube-sync/releases/tag/v1.2.4",
                            body =
                                "## What's Changed\n" +
                                    "* feat: playlists and albums now download in ordered sequence by @dev in https://github.com/weroperking/BetterTube-sync/pull/42\n" +
                                    "* [a1b2c3d] add fast native extraction support for Twitch, Kick, and Bandcamp\n" +
                                    "* fix: faster audio track switching for music & multi-language streams\n" +
                                    "**Full Changelog**: https://github.com/weroperking/BetterTube-sync/compare/v1.2.3...v1.2.4",
                        ),
                    currentVersion = "1.2.3",
                    latestVersion = "1.2.4",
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
                            tagName = "v1.2.4",
                            name = "v1.2.4",
                            body =
                                "- Faster parallel batch downloads\n- Improved extraction stability across 28+ platforms",
                        ),
                    currentVersion = "1.2.3",
                    latestVersion = "1.2.4",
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
                    release = UpdateUtil.Release(tagName = "v1.2.4", name = "v1.2.4"),
                    currentVersion = "1.2.3",
                    latestVersion = "1.2.4",
                    readyApkFile = File("latest.apk"),
                    needsInstallPermission = true,
                ),
            onStartUpdate = {},
            onInstallOrGrantPermission = {},
        )
    }
}
