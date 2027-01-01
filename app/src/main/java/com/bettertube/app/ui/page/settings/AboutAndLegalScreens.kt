package com.bettertube.app.ui.page.settings

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterBottomSheet
import com.bettertube.app.ui.components.BetterTubeBadge
import com.bettertube.app.ui.components.OtaUpdateDialog
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.SettingsGroupDivider
import com.bettertube.app.ui.components.UserJotFooterLinksRow
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.UpdateNotesFormatter
import com.bettertube.app.util.UpdateUtil

@Composable
@OptIn(ExperimentalMaterial3Api::class)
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
    onShareApk: () -> Unit = {},
    ytDlpUpdateStatus: Pair<Boolean, String>? = null,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var showUpdateDialog by rememberSaveable { mutableStateOf(false) }
    var showComponentsSheet by rememberSaveable { mutableStateOf(false) }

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
        val name = pkg.versionName ?: com.bettertube.app.BuildConfig.VERSION_NAME
        val code =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkg.longVersionCode
            else @Suppress("DEPRECATION") pkg.versionCode.toLong()
        name to code
    }

    val isUpdateAvailable = updateCheckResult is UpdateUtil.UpdateCheckResult.UpdateAvailable
    val isCheckingUpdates = updateCheckResult is UpdateUtil.UpdateCheckResult.Checking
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
    val componentsSummary =
        when {
            isUpdateAvailable -> updateStatusLabel
            isCheckingUpdates -> stringResource(R.string.about_checking_updates)
            updateCheckResult is UpdateUtil.UpdateCheckResult.UpToDate ->
                stringResource(
                    R.string.about_components_summary,
                    versionInfo.first,
                    ytDlpVersion.ifBlank { stringResource(R.string.unknown) },
                )
            else -> updateStatusLabel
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
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Minimal brand card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.betterTubeColors.surfaceCard,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BetterTubeBadge(modifier = Modifier.size(68.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text =
                                stringResource(
                                    R.string.about_version_format,
                                    versionInfo.first,
                                    versionInfo.second,
                                ),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.betterTubeColors.accent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.about_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // One compact row for everything update/engine/package related.
            // Tapping opens the full details bottom sheet instead of cluttering About.
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.betterTubeColors.surfaceCard,
                border =
                    BorderStroke(
                        width = if (isUpdateAvailable) 1.5.dp else 1.dp,
                        color =
                            if (isUpdateAvailable) MaterialTheme.betterTubeColors.accent
                            else MaterialTheme.betterTubeColors.borderSubtle,
                    ),
                tonalElevation = 0.dp,
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(role = Role.Button) {
                            showComponentsSheet = true
                            if (!isUpdateAvailable && !isCheckingUpdates) {
                                onCheckForUpdates()
                            }
                        }
                        .testTag("about_check_updates_row"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color =
                            if (isUpdateAvailable) {
                                MaterialTheme.betterTubeColors.accent.copy(alpha = 0.18f)
                            } else {
                                MaterialTheme.betterTubeColors.surfaceElevated
                            },
                        border =
                            if (isUpdateAvailable) null
                            else BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isCheckingUpdates) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.betterTubeColors.accent,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.NewReleases,
                                    contentDescription = null,
                                    tint =
                                        if (isUpdateAvailable) MaterialTheme.betterTubeColors.accent
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = stringResource(R.string.about_updates_components_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = componentsSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color =
                                when (updateCheckResult) {
                                    is UpdateUtil.UpdateCheckResult.UpdateAvailable ->
                                        MaterialTheme.betterTubeColors.accent
                                    is UpdateUtil.UpdateCheckResult.UpToDate ->
                                        MaterialTheme.betterTubeColors.successGreen
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = stringResource(R.string.about_components_sheet_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }

        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            UserJotFooterLinksRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(R.string.about_policies_and_guidelines),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.betterTubeColors.link,
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onOpenPolicies)
                            .padding(horizontal = 10.dp, vertical = 12.dp)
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
                        Modifier.minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onOpenCredits)
                            .padding(horizontal = 10.dp, vertical = 12.dp)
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

    if (showComponentsSheet) {
        BetterBottomSheet(onDismissRequest = { showComponentsSheet = false }) {
            AboutComponentsSheetContent(
                updateCheckResult = updateCheckResult,
                ytDlpVersion = ytDlpVersion,
                isUpdatingYtDlp = isUpdatingYtDlp,
                ytDlpUpdateStatus = ytDlpUpdateStatus,
                versionName = versionInfo.first,
                versionCode = versionInfo.second,
                packageName = context.packageName,
                onCheckForUpdates = onCheckForUpdates,
                onUpdateYtDlp = onUpdateYtDlp,
                onOpenProject = { uriHandler.openUri(UpdateUtil.PROJECT_REPO_URL) },
                onShareApk = onShareApk,
                onInstallUpdate = {
                    showComponentsSheet = false
                    showUpdateDialog = true
                },
                onDismiss = { showComponentsSheet = false },
            )
        }
    }

    if (showUpdateDialog && updateCheckResult is UpdateUtil.UpdateCheckResult.UpdateAvailable) {
        val release = updateCheckResult.release
        val parsedLatest =
            UpdateNotesFormatter.extractVersionLabel(
                release = release,
                fallback = versionInfo.first,
            )
        OtaUpdateDialog(
            state =
                UpdateUtil.MandatoryUpdateUiState.Available(
                    release = release,
                    currentVersion = versionInfo.first,
                    latestVersion = parsedLatest,
                ),
            onStartUpdate = {
                showUpdateDialog = false
                UpdateUtil.startMandatoryApkDownload(context)
            },
            onInstallOrGrantPermission = {
                showUpdateDialog = false
                UpdateUtil.triggerInstallOrRequestPermission(context)
            },
            onDismiss = { showUpdateDialog = false },
        )
    }
}

@Composable
private fun AboutComponentsSheetContent(
    updateCheckResult: UpdateUtil.UpdateCheckResult,
    ytDlpVersion: String,
    isUpdatingYtDlp: Boolean,
    ytDlpUpdateStatus: Pair<Boolean, String>?,
    versionName: String,
    versionCode: Long,
    packageName: String,
    onCheckForUpdates: () -> Unit,
    onUpdateYtDlp: () -> Unit,
    onOpenProject: () -> Unit,
    onShareApk: () -> Unit,
    onInstallUpdate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isUpdateAvailable = updateCheckResult is UpdateUtil.UpdateCheckResult.UpdateAvailable
    val isCheckingUpdates = updateCheckResult is UpdateUtil.UpdateCheckResult.Checking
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
    val fallbackNotes = stringResource(R.string.ota_default_release_notes)
    val previewSummary =
        if (updateCheckResult is UpdateUtil.UpdateCheckResult.UpdateAvailable) {
            val formattedNotes =
                remember(updateCheckResult.release, fallbackNotes) {
                    UpdateNotesFormatter.format(
                        release = updateCheckResult.release,
                        fallbackHighlight = fallbackNotes,
                    )
                }
            formattedNotes.highlights.take(3).joinToString(separator = "\n") { "• ${it.text}" }
        } else ""

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("about_components_sheet"),
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.about_updates_components_title),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.about_components_sheet_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(16.dp))
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.betterTubeColors.surfaceElevated,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                AboutMetaRow(
                    label = stringResource(R.string.about_meta_version_label),
                    value = "$versionName ($versionCode)",
                )
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.betterTubeColors.divider,
                )
                Spacer(modifier = Modifier.height(10.dp))
                AboutMetaRow(
                    label = stringResource(R.string.about_meta_package_label),
                    value = packageName,
                    valueTag = "about_package_name",
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border =
                BorderStroke(
                    width = if (isUpdateAvailable) 1.5.dp else 1.dp,
                    color =
                        if (isUpdateAvailable) MaterialTheme.betterTubeColors.accent
                        else MaterialTheme.betterTubeColors.borderSubtle,
                ),
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color =
                            if (isUpdateAvailable) {
                                MaterialTheme.betterTubeColors.accent.copy(alpha = 0.18f)
                            } else {
                                MaterialTheme.betterTubeColors.surfaceElevated
                            },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isCheckingUpdates) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.betterTubeColors.accent,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.NewReleases,
                                    contentDescription = null,
                                    tint =
                                        if (isUpdateAvailable) MaterialTheme.betterTubeColors.accent
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.about_check_for_updates),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = updateStatusLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color =
                                when (updateCheckResult) {
                                    is UpdateUtil.UpdateCheckResult.UpdateAvailable ->
                                        MaterialTheme.betterTubeColors.accent
                                    is UpdateUtil.UpdateCheckResult.UpToDate ->
                                        MaterialTheme.betterTubeColors.successGreen
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                        )
                    }
                }
                if (previewSummary.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.betterTubeColors.surfaceElevated,
                        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = previewSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                PrimaryButton(
                    text =
                        stringResource(
                            if (isUpdateAvailable) R.string.about_update_install_now
                            else R.string.about_update_check_now
                        ),
                    onClick = { if (isUpdateAvailable) onInstallUpdate() else onCheckForUpdates() },
                    enabled = !isCheckingUpdates,
                    leadingIcon =
                        if (isUpdateAvailable) Icons.Outlined.SystemUpdateAlt
                        else Icons.Outlined.Refresh,
                    testTag = "about_sheet_update_action",
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.about_engine_section_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 6.dp),
                )
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("about_native_engine_row"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.16f),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.betterTubeColors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.about_native_engine_title),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.about_native_engine_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                SettingsGroupDivider()
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("about_ytdlp_row"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.betterTubeColors.surfaceElevated,
                            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Terminal,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.about_ytdlp_version),
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text =
                                    stringResource(
                                        R.string.about_ytdlp_subtitle,
                                        ytDlpVersion.ifBlank { stringResource(R.string.unknown) },
                                    ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    val liveBannerText =
                        when {
                            isUpdatingYtDlp -> stringResource(R.string.about_ytdlp_updating_live)
                            ytDlpUpdateStatus != null -> ytDlpUpdateStatus.second
                            else -> null
                        }
                    if (!liveBannerText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val isOk = isUpdatingYtDlp || (ytDlpUpdateStatus?.first == true)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color =
                                if (isOk) MaterialTheme.betterTubeColors.accent.copy(alpha = 0.12f)
                                else MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                            border =
                                BorderStroke(
                                    1.dp,
                                    if (isOk) MaterialTheme.betterTubeColors.accent.copy(alpha = 0.35f)
                                    else MaterialTheme.colorScheme.error.copy(alpha = 0.4f),
                                ),
                            modifier =
                                Modifier.fillMaxWidth().testTag("about_ytdlp_status_banner"),
                        ) {
                            Text(
                                text = liveBannerText,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color =
                                    if (isOk) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onUpdateYtDlp,
                        enabled = !isUpdatingYtDlp,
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
                                .testTag("about_update_ytdlp_button"),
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
                                imageVector =
                                    if (ytDlpVersion.isBlank()) Icons.Outlined.SystemUpdateAlt
                                    else Icons.Outlined.Refresh,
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
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onOpenProject,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("about_project_link"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Code,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.about_github_repo),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Button(
                onClick = onShareApk,
                shape = RoundedCornerShape(999.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.betterTubeColors.accent,
                        contentColor = MaterialTheme.betterTubeColors.onAccent,
                    ),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("about_share_apk_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.about_share_apk),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onDismiss,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            colors =
                ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("about_sheet_close_button"),
        ) {
            Text(
                text = stringResource(R.string.about_sheet_done),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun AboutMetaRow(
    label: String,
    value: String,
    valueTag: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier =
                Modifier.weight(1f, fill = false).then(
                    if (valueTag != null) Modifier.testTag(valueTag) else Modifier
                ),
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        tonalElevation = 0.dp,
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
            "AndroidX Media3 (ExoPlayer)",
            R.string.credits_media3_desc,
            "https://developer.android.com/media/media3",
        ),
        CreditEntry(
            "Kotlin, Coroutines & Serialization",
            R.string.credits_kotlin_desc,
            "https://kotlinlang.org",
        ),
        CreditEntry(
            "OkHttp, Coil, Koin & MMKV",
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.credits_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
            items(creditEntries, key = { it.name }) { entry ->
                Surface(
                    onClick = { uriHandler.openUri(entry.url) },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.betterTubeColors.surfaceCard,
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                    tonalElevation = 0.dp,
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
