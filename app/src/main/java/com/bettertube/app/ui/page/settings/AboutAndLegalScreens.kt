package com.bettertube.app.ui.page.settings

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterTubeBadge
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.UpdateUtil

@Composable
fun AboutScreen(
    updateCheckResult: UpdateUtil.UpdateCheckResult,
    ytDlpVersion: String,
    isUpdatingYtDlp: Boolean,
    onCheckForUpdates: () -> Unit,
    onUpdateYtDlp: () -> Unit,
    onOpenPolicies: () -> Unit,
    onOpenCredits: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var showUpdateDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (updateCheckResult is UpdateUtil.UpdateCheckResult.Idle) {
            onCheckForUpdates()
        }
    }

    val versionInfo = remember(context) {
        val pkg =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
        val name = pkg.versionName ?: "1.2.3"
        val code =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkg.longVersionCode
            else @Suppress("DEPRECATION") pkg.versionCode.toLong()
        name to code
    }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.about_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "about_back_button",
        )

        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(24.dp))
            BetterTubeBadge(modifier = Modifier.size(76.dp))
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text =
                    stringResource(
                        R.string.about_version_format,
                        versionInfo.first,
                        versionInfo.second,
                    ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = UpdateUtil.PROJECT_REPO_URL,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.betterTubeColors.link,
                textDecoration = TextDecoration.Underline,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier.clip(RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button) {
                            uriHandler.openUri(UpdateUtil.PROJECT_REPO_URL)
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("about_project_link"),
            )

            Spacer(modifier = Modifier.height(28.dp))
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.betterTubeColors.divider,
            )

            // Check for updates row
            val updateStatusLabel =
                when (updateCheckResult) {
                    UpdateUtil.UpdateCheckResult.Idle,
                    UpdateUtil.UpdateCheckResult.Checking ->
                        stringResource(R.string.about_checking_updates)
                    is UpdateUtil.UpdateCheckResult.UpToDate ->
                        stringResource(R.string.about_up_to_date)
                    is UpdateUtil.UpdateCheckResult.UpdateAvailable ->
                        stringResource(
                            R.string.about_update_available,
                            updateCheckResult.release.name
                                ?: updateCheckResult.release.tagName
                                ?: "",
                        )
                    is UpdateUtil.UpdateCheckResult.Error ->
                        stringResource(R.string.about_update_check_failed)
                }

            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clickable(role = Role.Button) {
                            if (updateCheckResult is UpdateUtil.UpdateCheckResult.UpdateAvailable) {
                                showUpdateDialog = true
                            } else {
                                onCheckForUpdates()
                            }
                        }
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .testTag("about_check_updates_row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.about_check_for_updates),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = updateStatusLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color =
                            if (updateCheckResult is UpdateUtil.UpdateCheckResult.UpdateAvailable) {
                                MaterialTheme.betterTubeColors.accent
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (updateCheckResult is UpdateUtil.UpdateCheckResult.Checking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.betterTubeColors.accent,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.cd_chevron_right),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            // yt-dlp version + Update yt-dlp action
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .testTag("about_ytdlp_row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.about_ytdlp_version),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = ytDlpVersion.ifBlank { stringResource(R.string.unknown) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = onUpdateYtDlp,
                    enabled = !isUpdatingYtDlp,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("about_update_ytdlp_button"),
                ) {
                    if (isUpdatingYtDlp) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.betterTubeColors.accent,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.about_updating_ytdlp),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdateAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.about_update_ytdlp),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(R.string.about_policies_and_guidelines),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.betterTubeColors.link,
                    modifier =
                        Modifier.clip(RoundedCornerShape(6.dp))
                            .clickable(role = Role.Button, onClick = onOpenPolicies)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("about_policies_button"),
                )
                Text(
                    text = "|",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.about_credits),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.betterTubeColors.link,
                    modifier =
                        Modifier.clip(RoundedCornerShape(6.dp))
                            .clickable(role = Role.Button, onClick = onOpenCredits)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("about_credits_button"),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.about_copyright),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showUpdateDialog && updateCheckResult is UpdateUtil.UpdateCheckResult.UpdateAvailable) {
        val release = updateCheckResult.release
        val versionName = release.name ?: release.tagName ?: ""
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.about_update_dialog_title),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text =
                            release.body?.takeIf { it.isNotBlank() }
                                ?: stringResource(
                                    R.string.about_update_dialog_default_notes,
                                    versionName,
                                ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showUpdateDialog = false }) {
                    Text(
                        text = stringResource(R.string.dialog_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUpdateDialog = false
                        UpdateUtil.startMandatoryApkDownload(context)
                    },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.betterTubeColors.accent,
                            contentColor = MaterialTheme.betterTubeColors.onAccent,
                        ),
                ) {
                    Text(text = stringResource(R.string.ota_update_now_button))
                }
            },
        )
    }
}

@Composable
fun PoliciesScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.about_policies_and_guidelines),
            onNavigateBack = onNavigateBack,
            backTestTag = "policies_back_button",
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize().weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                PolicyInfoCard(
                    heading = stringResource(R.string.policies_license_heading),
                    body = stringResource(R.string.policies_license_body),
                )
            }
            item {
                PolicyInfoCard(
                    heading = stringResource(R.string.policies_privacy_heading),
                    body = stringResource(R.string.policies_privacy_body),
                )
            }
            item {
                PrimaryButton(
                    text = stringResource(R.string.policies_view_license),
                    onClick = { uriHandler.openUri(UpdateUtil.PROJECT_REPO_URL) },
                    testTag = "policies_open_repo_button",
                )
            }
        }
    }
}

@Composable
private fun PolicyInfoCard(
    heading: String,
    body: String,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
            Text(
                text = heading,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class CreditEntry(
    val name: String,
    val descriptionRes: Int,
    val url: String,
)

private val creditEntries =
    listOf(
        CreditEntry("Seal", R.string.credits_seal_desc, "https://github.com/JunkFood02/Seal"),
        CreditEntry("yt-dlp", R.string.credits_ytdlp_desc, "https://github.com/yt-dlp/yt-dlp"),
        CreditEntry(
            "youtubedl-android",
            R.string.credits_youtubedl_android_desc,
            "https://github.com/yausername/youtubedl-android",
        ),
        CreditEntry("FFmpeg", R.string.credits_ffmpeg_desc, "https://ffmpeg.org"),
        CreditEntry("aria2", R.string.credits_aria2_desc, "https://aria2.github.io"),
        CreditEntry(
            "Jetpack Compose & Material 3",
            R.string.credits_jetpack_desc,
            "https://developer.android.com/compose",
        ),
        CreditEntry(
            "OkHttp, Coil, Koin, MMKV",
            R.string.credits_networking_desc,
            "https://square.github.io/okhttp",
        ),
    )

@Composable
fun CreditsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.about_credits),
            onNavigateBack = onNavigateBack,
            backTestTag = "credits_back_button",
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize().weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.credits_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            items(creditEntries, key = { it.name }) { entry ->
                Surface(
                    onClick = { uriHandler.openUri(entry.url) },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = entry.name,
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(entry.descriptionRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = entry.url,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.betterTubeColors.link,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AboutScreenPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            AboutScreen(
                updateCheckResult = UpdateUtil.UpdateCheckResult.UpToDate("1.2.3"),
                ytDlpVersion = "2026.01.01",
                isUpdatingYtDlp = false,
                onCheckForUpdates = {},
                onUpdateYtDlp = {},
                onOpenPolicies = {},
                onOpenCredits = {},
                onNavigateBack = {},
            )
        }
    }
}
