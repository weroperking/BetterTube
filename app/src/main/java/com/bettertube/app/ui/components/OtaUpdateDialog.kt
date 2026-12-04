package com.bettertube.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bettertube.app.R
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.UpdateUtil
import com.bettertube.app.util.toFileSizeText
import java.io.File

@Composable
fun OtaUpdateDialog(
    state: UpdateUtil.MandatoryUpdateUiState.Available,
    onStartUpdate: () -> Unit,
    onInstallOrGrantPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Dialog(
        onDismissRequest = {},
        properties =
            DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = true,
            ),
    ) {
        BackHandler(enabled = true) {}

        Surface(
            modifier = modifier.fillMaxWidth().testTag("ota_mandatory_update_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BetterTubeBadge(modifier = Modifier.size(56.dp))

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = stringResource(R.string.ota_update_required_title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.ota_update_required_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.14f),
                ) {
                    Text(
                        text =
                            stringResource(
                                R.string.ota_version_transition,
                                state.currentVersion,
                                state.latestVersion,
                            ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.betterTubeColors.accent,
                        modifier =
                            Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                .testTag("ota_version_badge"),
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.ota_whats_new_label),
                            style =
                                MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(max = 150.dp)
                                    .verticalScroll(rememberScrollState()),
                        ) {
                            Text(
                                text =
                                    state.release.body?.trim()?.takeIf { it.isNotBlank() }
                                        ?: stringResource(R.string.ota_default_release_notes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (state.isDownloading || state.readyApkFile != null) {
                    Spacer(modifier = Modifier.height(16.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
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
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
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

                Spacer(modifier = Modifier.height(20.dp))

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
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun OtaUpdateDialogDownloadingPreview() {
    BetterTubeTheme(darkTheme = true) {
        OtaUpdateDialog(
            state =
                UpdateUtil.MandatoryUpdateUiState.Available(
                    release =
                        UpdateUtil.Release(
                            tagName = "v1.1.0",
                            name = "v1.1.0",
                            body =
                                "- Mandatory OTA in-app updates\n- Extraction stability improvements",
                        ),
                    currentVersion = "1.0.0",
                    latestVersion = "1.1.0",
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
private fun OtaUpdateDialogPermissionPreview() {
    BetterTubeTheme(darkTheme = true) {
        OtaUpdateDialog(
            state =
                UpdateUtil.MandatoryUpdateUiState.Available(
                    release = UpdateUtil.Release(tagName = "v1.1.0", name = "v1.1.0"),
                    currentVersion = "1.0.0",
                    latestVersion = "1.1.0",
                    readyApkFile = File("latest.apk"),
                    needsInstallPermission = true,
                ),
            onStartUpdate = {},
            onInstallOrGrantPermission = {},
        )
    }
}
