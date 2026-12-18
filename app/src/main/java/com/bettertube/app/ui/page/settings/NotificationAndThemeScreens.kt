package com.bettertube.app.ui.page.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterBottomSheet
import com.bettertube.app.ui.components.SettingsGroupCard
import com.bettertube.app.ui.components.SettingsGroupDivider
import com.bettertube.app.ui.components.ToggleRow
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.DarkThemePreference
import com.bettertube.app.util.NotificationUtil
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.UserJotManager

@Composable
fun NotificationSettingsScreen(
    appSettings: PreferenceUtil.AppSettings,
    onOpenSystemNotificationSettings: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkSystemNotificationsAllowed(): Boolean {
        val managerEnabled = NotificationUtil.areNotificationsEnabled()
        val runtimeGranted =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        return managerEnabled && runtimeGranted
    }

    var systemNotificationsAllowed by remember { mutableStateOf(checkSystemNotificationsAllowed()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemNotificationsAllowed = checkSystemNotificationsAllowed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            systemNotificationsAllowed = granted && NotificationUtil.areNotificationsEnabled()
        }

    fun requestPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted =
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.notifications_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "notifications_back_button",
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize().weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!systemNotificationsAllowed) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth().testTag("notifications_disabled_banner"),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.betterTubeColors.surfaceCard,
                        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.accent),
                        tonalElevation = 0.dp,
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text(
                                text = stringResource(R.string.notification_system_disabled_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onOpenSystemNotificationSettings,
                                shape = RoundedCornerShape(999.dp),
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.betterTubeColors.accent,
                                        contentColor = MaterialTheme.betterTubeColors.onAccent,
                                    ),
                                modifier =
                                    Modifier.heightIn(min = 48.dp)
                                        .testTag("notifications_open_system_settings"),
                            ) {
                                Text(
                                    text =
                                        stringResource(
                                            R.string.notification_open_system_settings
                                        ),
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

            item {
                SettingsGroupCard {
                    Text(
                        text = stringResource(R.string.download_notifications),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 6.dp),
                    )
                    ToggleRow(
                        title = stringResource(R.string.notification_download_progress),
                        subtitle = stringResource(R.string.notification_download_progress_desc),
                        checked = appSettings.notificationProgress,
                        onCheckedChange = { enabled ->
                            if (enabled) requestPermissionIfNeeded()
                            PreferenceUtil.modifyNotificationProgress(enabled)
                        },
                        testTag = "notification_progress_toggle",
                    )
                    SettingsGroupDivider()
                    ToggleRow(
                        title = stringResource(R.string.notification_download_completed),
                        subtitle = stringResource(R.string.notification_download_completed_desc),
                        checked = appSettings.notificationCompleted,
                        onCheckedChange = { enabled ->
                            if (enabled) requestPermissionIfNeeded()
                            PreferenceUtil.modifyNotificationCompleted(enabled)
                        },
                        testTag = "notification_completed_toggle",
                    )
                }
            }

            item {
                SettingsGroupCard {
                    Text(
                        text = stringResource(R.string.push_notifications),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 6.dp),
                    )
                    ToggleRow(
                        title = stringResource(R.string.notification_recommended),
                        subtitle = stringResource(R.string.notification_recommended_desc),
                        checked = appSettings.notificationRecommended,
                        onCheckedChange = { enabled ->
                            if (enabled) requestPermissionIfNeeded()
                            PreferenceUtil.modifyNotificationRecommended(enabled)
                        },
                        testTag = "notification_recommended_toggle",
                    )
                    SettingsGroupDivider()
                    ToggleRow(
                        title = stringResource(R.string.notification_tools),
                        subtitle = stringResource(R.string.notification_tools_desc),
                        checked = appSettings.notificationTools,
                        onCheckedChange = { enabled ->
                            if (enabled) requestPermissionIfNeeded()
                            PreferenceUtil.modifyNotificationTools(enabled)
                        },
                        testTag = "notification_tools_toggle",
                    )
                    SettingsGroupDivider()
                    ToggleRow(
                        title = stringResource(R.string.notification_toolbar),
                        subtitle = stringResource(R.string.notification_toolbar_desc),
                        checked = appSettings.notificationToolbar,
                        onCheckedChange = { enabled ->
                            if (enabled) requestPermissionIfNeeded()
                            PreferenceUtil.modifyNotificationToolbar(enabled)
                            NotificationUtil.syncToolbarNotification(enabled)
                        },
                        testTag = "notification_toolbar_toggle",
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeSettingsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showLightUnsupportedSheet by rememberSaveable { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.theme),
            onNavigateBack = onNavigateBack,
            backTestTag = "theme_back_button",
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize().weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.app_theme),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }

            item {
                ThemePreviewChoiceCard(
                    title = stringResource(R.string.theme_dark),
                    description = stringResource(R.string.theme_oled_dark_desc),
                    badgeText = stringResource(R.string.theme_dark_locked_badge),
                    selected = true,
                    previewBackground = Color(0xFF000000),
                    previewCard = Color(0xFF15171C),
                    previewAccent = MaterialTheme.betterTubeColors.accent,
                    onClick = {
                        PreferenceUtil.modifyDarkThemePreference(DarkThemePreference.ON)
                    },
                    testTag = "theme_option_dark",
                )
            }

            item {
                ThemePreviewChoiceCard(
                    title = stringResource(R.string.theme_light),
                    description = stringResource(R.string.theme_light_not_supported_title),
                    badgeText = stringResource(R.string.theme_light_beta_badge),
                    selected = false,
                    previewBackground = Color(0xFFF3F4F6),
                    previewCard = Color(0xFFFFFFFF),
                    previewAccent = Color(0xFF3B82F6),
                    onClick = { showLightUnsupportedSheet = true },
                    testTag = "theme_option_light",
                )
            }
        }
    }

    if (showLightUnsupportedSheet) {
        BetterBottomSheet(
            onDismissRequest = { showLightUnsupportedSheet = false },
        ) {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp)
                        .padding(bottom = 24.dp)
                        .testTag("light_theme_unsupported_sheet"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.14f),
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.betterTubeColors.accent,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.theme_light_not_supported_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.theme_light_not_supported_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = {
                        showLightUnsupportedSheet = false
                        UserJotManager.openFeedback(context)
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.betterTubeColors.accent,
                            contentColor = MaterialTheme.betterTubeColors.onAccent,
                        ),
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("light_theme_feedback_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Feedback,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.theme_light_feedback_cta),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemePreviewChoiceCard(
    title: String,
    description: String,
    badgeText: String,
    selected: Boolean,
    previewBackground: Color,
    previewCard: Color,
    previewAccent: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val accent = MaterialTheme.betterTubeColors.accent
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border =
            BorderStroke(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else MaterialTheme.betterTubeColors.borderSubtle,
            ),
        tonalElevation = 0.dp,
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Mini phone theme preview swatch
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = previewBackground,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                modifier = Modifier.size(width = 58.dp, height = 78.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(7.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier =
                            Modifier.fillMaxWidth()
                                .height(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(previewCard)
                    )
                    Box(
                        modifier =
                            Modifier.fillMaxWidth(0.7f)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(previewAccent)
                    )
                    Box(
                        modifier =
                            Modifier.fillMaxWidth()
                                .height(14.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(previewCard)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color =
                            if (selected) accent.copy(alpha = 0.16f)
                            else MaterialTheme.betterTubeColors.surfaceElevated,
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color =
                                if (selected) accent
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (selected) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NotificationAndThemePreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            NotificationSettingsScreen(
                appSettings =
                    PreferenceUtil.AppSettings(
                        notificationProgress = true,
                        notificationCompleted = false,
                    ),
                onOpenSystemNotificationSettings = {},
                onNavigateBack = {},
            )
        }
    }
}
