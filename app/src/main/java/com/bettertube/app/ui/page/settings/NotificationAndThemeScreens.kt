package com.bettertube.app.ui.page.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bettertube.app.R
import com.bettertube.app.ui.common.LocalDarkTheme
import com.bettertube.app.ui.components.RadioRow
import com.bettertube.app.ui.components.ToggleRow
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.DarkThemePreference
import com.bettertube.app.util.NotificationUtil
import com.bettertube.app.util.PreferenceUtil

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
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            if (!systemNotificationsAllowed) {
                item {
                    Surface(
                        modifier =
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp)
                                .testTag("notifications_disabled_banner"),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = stringResource(R.string.notification_system_disabled_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = onOpenSystemNotificationSettings,
                                shape = RoundedCornerShape(50),
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.betterTubeColors.accent,
                                        contentColor = MaterialTheme.betterTubeColors.onAccent,
                                    ),
                                modifier = Modifier.testTag("notifications_open_system_settings"),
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
                SettingsSectionHeader(title = stringResource(R.string.download_notifications))
            }
            item {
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
            }
            item {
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
            item {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.betterTubeColors.divider,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            item {
                SettingsSectionHeader(title = stringResource(R.string.push_notifications))
            }
            item {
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
            }
            item {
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
            }
            item {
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

@Composable
fun ThemeSettingsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentTheme = LocalDarkTheme.current.darkThemeValue
    val themeChoices =
        listOf(
            Triple(
                DarkThemePreference.FOLLOW_SYSTEM,
                stringResource(R.string.theme_use_system),
                "theme_option_system",
            ),
            Triple(
                DarkThemePreference.OFF,
                stringResource(R.string.theme_light),
                "theme_option_light",
            ),
            Triple(
                DarkThemePreference.ON,
                stringResource(R.string.theme_dark),
                "theme_option_dark",
            ),
        )

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.theme),
            onNavigateBack = onNavigateBack,
            backTestTag = "theme_back_button",
        )

        SettingsSectionHeader(title = stringResource(R.string.app_theme))

        themeChoices.forEach { (value, label, tag) ->
            RadioRow(
                title = label,
                selected = currentTheme == value,
                onClick = { PreferenceUtil.modifyDarkThemePreference(darkThemeValue = value) },
                testTag = tag,
            )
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
