package com.bettertube.app.ui.page.settings

import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.documentfile.provider.DocumentFile
import com.bettertube.app.App
import com.bettertube.app.R
import com.bettertube.app.ui.components.RadioRow
import com.bettertube.app.ui.components.SettingsGroupCard
import com.bettertube.app.ui.components.SettingsGroupDivider
import com.bettertube.app.ui.components.ToggleRow
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.DOWNLOAD_TREE_URI
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.MediaLibraryRestoreUtil
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.PreferenceUtil.getString
import kotlinx.coroutines.launch

private data class SpeedLimitPreset(
    val rateLimitEnabled: Boolean,
    val maxRateKbps: String,
    val testTag: String,
)

private val speedLimitPresets =
    listOf(
        SpeedLimitPreset(false, "1000", "speed_limit_unlimited"),
        SpeedLimitPreset(true, "512", "speed_limit_512k"),
        SpeedLimitPreset(true, "1024", "speed_limit_1m"),
        SpeedLimitPreset(true, "2048", "speed_limit_2m"),
        SpeedLimitPreset(true, "5120", "speed_limit_5m"),
        SpeedLimitPreset(true, "10240", "speed_limit_10m"),
    )

@Composable
fun DownloadSettingsScreen(
    appSettings: PreferenceUtil.AppSettings,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMaxTasksDialog by rememberSaveable { mutableStateOf(false) }
    var showSpeedLimitDialog by rememberSaveable { mutableStateOf(false) }

    val rootDisplayPath =
        appSettings.downloadPathDisplay.ifBlank {
            FileUtil.getBetterTubeRootDirectory().absolutePath
        }

    val speedLimitSummary = formatSpeedLimitLabel(appSettings.rateLimit, appSettings.maxRate)

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.settings_download_settings),
            onNavigateBack = onNavigateBack,
            backTestTag = "download_settings_back_button",
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize().weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            item {
                SettingsGroupCard {
                    OrganizedStorageLocationSection(
                        rootPath = rootDisplayPath,
                        modifier = Modifier.testTag("download_path_row"),
                    )
                    SettingsGroupDivider()
                    DownloadSettingDetailRow(
                        title = stringResource(R.string.max_download_tasks),
                        subtitle =
                            stringResource(
                                R.string.max_download_tasks_summary,
                                appSettings.maxWifiTasks,
                                appSettings.maxMobileTasks,
                            ),
                        onClick = { showMaxTasksDialog = true },
                        testTag = "max_download_tasks_row",
                    )
                    SettingsGroupDivider()
                    DownloadSettingDetailRow(
                        title = stringResource(R.string.download_speed_limit),
                        subtitle = speedLimitSummary,
                        onClick = { showSpeedLimitDialog = true },
                        testTag = "download_speed_limit_row",
                    )
                    SettingsGroupDivider()
                    ToggleRow(
                        title = stringResource(R.string.download_via_mobile_data),
                        subtitle = stringResource(R.string.download_via_mobile_data_desc),
                        checked = appSettings.cellularDownload,
                        onCheckedChange = { PreferenceUtil.modifyCellularDownload(it) },
                        testTag = "download_mobile_data_toggle",
                    )
                }
            }
        }
    }

    if (showMaxTasksDialog) {
        MaxDownloadTasksDialog(
            initialWifi = appSettings.maxWifiTasks,
            initialMobile = appSettings.maxMobileTasks,
            onDismiss = { showMaxTasksDialog = false },
            onConfirm = { wifi, mobile ->
                PreferenceUtil.modifyMaxDownloadTasks(wifiTasks = wifi, mobileTasks = mobile)
                showMaxTasksDialog = false
            },
        )
    }

    if (showSpeedLimitDialog) {
        SpeedLimitDialog(
            rateLimitEnabled = appSettings.rateLimit,
            currentMaxRate = appSettings.maxRate,
            onDismiss = { showSpeedLimitDialog = false },
            onSelect = { enabled, maxRate ->
                PreferenceUtil.modifySpeedLimit(enabled = enabled, maxRateKbps = maxRate)
                showSpeedLimitDialog = false
            },
        )
    }
}

@Composable
private fun DownloadSettingDetailRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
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
private fun OrganizedStorageLocationSection(
    rootPath: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDirectWritable =
        remember(rootPath) {
            FileUtil.isWritableDirectory(FileUtil.getBetterTubeRootDirectory())
        }
    var hasSafGrant by
        remember(rootPath) {
            val saved = DOWNLOAD_TREE_URI.getString()
            val valid =
                saved.isNotBlank() &&
                    runCatching {
                        val doc = DocumentFile.fromTreeUri(context, Uri.parse(saved))
                        doc != null && doc.exists() && doc.canWrite()
                    }.getOrDefault(false)
            mutableStateOf(valid)
        }
    val folderGrantLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree()
        ) { pickedUri ->
            if (pickedUri != null) {
                scope.launch {
                    MediaLibraryRestoreUtil.restoreFromTreeUri(context, pickedUri)
                    PreferenceUtil.encodeString(DOWNLOAD_TREE_URI, pickedUri.toString())
                    hasSafGrant = true
                }
            }
        }

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.storage_location_fixed_title),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.14f),
                border =
                    BorderStroke(
                        1.dp,
                        MaterialTheme.betterTubeColors.accent.copy(alpha = 0.4f),
                    ),
            ) {
                Text(
                    text = stringResource(R.string.storage_location_locked_badge),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = rootPath,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.betterTubeColors.accent,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.storage_location_fixed_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val folders =
                listOf(
                    FileUtil.BETTERTUBE_VIDEOS_FOLDER,
                    FileUtil.BETTERTUBE_AUDIOS_FOLDER,
                    FileUtil.BETTERTUBE_IMAGES_FOLDER,
                )
            folders.forEach { folderName ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.betterTubeColors.surfaceElevated,
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = folderName,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !isDirectWritable) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text =
                    stringResource(
                        if (hasSafGrant) R.string.storage_location_folder_granted
                        else R.string.storage_location_saf_desc
                    ),
                style = MaterialTheme.typography.bodySmall,
                color =
                    if (hasSafGrant) MaterialTheme.betterTubeColors.accent
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!hasSafGrant) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val initialUri =
                            runCatching {
                                DocumentsContract.buildTreeDocumentUri(
                                    "com.android.externalstorage.documents",
                                    "primary:BetterTube",
                                )
                            }.getOrNull()
                        folderGrantLauncher.launch(initialUri)
                    },
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.accent),
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.betterTubeColors.accent,
                        ),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("grant_bettertube_folder_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.storage_location_grant_folder_access),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
    }
}

@Composable
private fun MaxDownloadTasksDialog(
    initialWifi: Int,
    initialMobile: Int,
    onDismiss: () -> Unit,
    onConfirm: (wifi: Int, mobile: Int) -> Unit,
) {
    var wifiCount by remember(initialWifi) { mutableIntStateOf(initialWifi.coerceIn(1, 12)) }
    var mobileCount by remember(initialMobile) { mutableIntStateOf(initialMobile.coerceIn(1, 12)) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("max_tasks_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            tonalElevation = 0.dp,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = stringResource(R.string.max_download_tasks),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(16.dp))
                TaskStepperRow(
                    label = stringResource(R.string.max_tasks_wifi_label),
                    value = wifiCount,
                    onDecrease = { if (wifiCount > 1) wifiCount-- },
                    onIncrease = { if (wifiCount < 12) wifiCount++ },
                    testTagPrefix = "wifi_tasks",
                )
                Spacer(modifier = Modifier.height(12.dp))
                TaskStepperRow(
                    label = stringResource(R.string.max_tasks_mobile_label),
                    value = mobileCount,
                    onDecrease = { if (mobileCount > 1) mobileCount-- },
                    onIncrease = { if (mobileCount < 12) mobileCount++ },
                    testTagPrefix = "mobile_tasks",
                )
                Spacer(modifier = Modifier.height(24.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(999.dp),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        modifier =
                            Modifier.weight(1f).heightIn(min = 48.dp).testTag("max_tasks_cancel"),
                    ) {
                        Text(
                            text = stringResource(R.string.dialog_cancel),
                            style =
                                MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                        )
                    }
                    Button(
                        onClick = { onConfirm(wifiCount, mobileCount) },
                        shape = RoundedCornerShape(999.dp),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.betterTubeColors.accent,
                                contentColor = MaterialTheme.betterTubeColors.onAccent,
                            ),
                        modifier =
                            Modifier.weight(1f).heightIn(min = 48.dp).testTag("max_tasks_confirm"),
                    ) {
                        Text(
                            text = stringResource(R.string.dialog_confirm),
                            style =
                                MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskStepperRow(
    label: String,
    value: Int,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    testTagPrefix: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.betterTubeColors.surfaceElevated,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        ) {
            IconButton(
                onClick = onDecrease,
                enabled = value > 1,
                modifier = Modifier.testTag("${testTagPrefix}_decrease"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Remove,
                    contentDescription = stringResource(R.string.cd_decrease),
                    tint =
                        if (value > 1) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                )
            }
        }
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(40.dp).testTag("${testTagPrefix}_value"),
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.betterTubeColors.surfaceElevated,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        ) {
            IconButton(
                onClick = onIncrease,
                enabled = value < 10,
                modifier = Modifier.testTag("${testTagPrefix}_increase"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = stringResource(R.string.cd_increase),
                    tint =
                        if (value < 10) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                )
            }
        }
    }
}

@Composable
private fun SpeedLimitDialog(
    rateLimitEnabled: Boolean,
    currentMaxRate: String,
    onDismiss: () -> Unit,
    onSelect: (enabled: Boolean, maxRate: String) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("speed_limit_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            tonalElevation = 0.dp,
        ) {
            Column(modifier = Modifier.padding(vertical = 18.dp)) {
                Text(
                    text = stringResource(R.string.download_speed_limit),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
                speedLimitPresets.forEachIndexed { index, preset ->
                    val selected =
                        if (!preset.rateLimitEnabled) !rateLimitEnabled
                        else rateLimitEnabled && currentMaxRate == preset.maxRateKbps
                    RadioRow(
                        title = formatSpeedLimitLabel(preset.rateLimitEnabled, preset.maxRateKbps),
                        selected = selected,
                        onClick = { onSelect(preset.rateLimitEnabled, preset.maxRateKbps) },
                        testTag = preset.testTag,
                    )
                    if (index < speedLimitPresets.lastIndex) {
                        SettingsGroupDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun formatSpeedLimitLabel(rateLimitEnabled: Boolean, maxRateKbps: String): String {
    if (!rateLimitEnabled) return stringResource(R.string.speed_limit_unlimited)
    return when (maxRateKbps) {
        "1024" -> stringResource(R.string.speed_limit_mbps, "1")
        "2048" -> stringResource(R.string.speed_limit_mbps, "2")
        "5120" -> stringResource(R.string.speed_limit_mbps, "5")
        "10240" -> stringResource(R.string.speed_limit_mbps, "10")
        else -> stringResource(R.string.speed_limit_kbps, maxRateKbps)
    }
}

@Preview(showBackground = true)
@Composable
private fun DownloadSettingsScreenPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            DownloadSettingsScreen(
                appSettings =
                    PreferenceUtil.AppSettings(
                        downloadPathDisplay = "/storage/emulated/0/BetterTube",
                        maxWifiTasks = 5,
                        maxMobileTasks = 2,
                        cellularDownload = true,
                    ),
                onNavigateBack = {},
            )
        }
    }
}
