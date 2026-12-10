package com.bettertube.app.ui.page.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Brightness2
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.bettertube.app.ui.common.LocalDarkTheme
import com.bettertube.app.ui.components.BetterBottomSheet
import com.bettertube.app.ui.components.BetterTubeBadge
import com.bettertube.app.ui.components.SettingsRow
import com.bettertube.app.ui.components.UserJotFooterLinksRow
import com.bettertube.app.ui.theme.BetterTubeColors
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.UpdateUtil
import com.bettertube.app.util.UserJotManager
import com.bettertube.app.util.getCurrentAppLocale
import com.bettertube.app.util.regionPreferenceDisplayName
import com.bettertube.app.util.toDisplayName

@Composable
fun MainSettingsScreen(
    trashedCount: Int,
    vaultedCount: Int,
    accountLabel: String,
    onNavigate: (SettingsRoute) -> Unit,
    onOpenShareSheet: () -> Unit,
    modifier: Modifier = Modifier,
    contentRegion: String = "",
) {
    val context = LocalContext.current
    val currentThemeDesc = LocalDarkTheme.current.getDarkThemeDesc()
    val currentLanguageName = remember { getCurrentAppLocale() }.toDisplayName()
    val currentRegionName = regionPreferenceDisplayName(contentRegion)

    LazyColumn(
        modifier = modifier.fillMaxSize().statusBarsPadding().testTag("settings_main_list"),
        contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.settings),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }

        // Section: General
        item { SettingsSectionHeader(title = stringResource(R.string.general_settings)) }
        item {
            SettingsRow(
                icon = Icons.Outlined.Download,
                title = stringResource(R.string.settings_download_settings),
                onClick = { onNavigate(SettingsRoute.DownloadSettings) },
                testTag = "settings_download_row",
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Notifications,
                title = stringResource(R.string.settings_notification_settings),
                onClick = { onNavigate(SettingsRoute.NotificationSettings) },
                testTag = "settings_notifications_row",
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Brightness2,
                title = stringResource(R.string.theme),
                value = currentThemeDesc,
                onClick = { onNavigate(SettingsRoute.Theme) },
                testTag = "settings_theme_row",
            )
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }

        // Section: Download tools (Recover deleted files, Vault)
        item {
            SettingsSectionHeader(title = stringResource(R.string.settings_section_download_tools))
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.RestoreFromTrash,
                title = stringResource(R.string.settings_recover_deleted),
                value = if (trashedCount > 0) trashedCount.toString() else null,
                onClick = { onNavigate(SettingsRoute.RecoverDeleted) },
                testTag = "settings_recover_row",
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Lock,
                title = stringResource(R.string.settings_vault),
                value = null,
                onClick = { onNavigate(SettingsRoute.Vault) },
                testTag = "settings_vault_row",
            )
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }

        // Section: Info
        item { SettingsSectionHeader(title = stringResource(R.string.settings_section_info)) }
        item {
            SettingsRow(
                icon = Icons.Outlined.AccountCircle,
                title = stringResource(R.string.account_title),
                value = accountLabel,
                onClick = { onNavigate(SettingsRoute.Account) },
                testTag = "settings_account_row",
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Language,
                title = stringResource(R.string.settings_language),
                value = currentLanguageName,
                onClick = { onNavigate(SettingsRoute.Language) },
                testTag = "settings_language_row",
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Public,
                title = stringResource(R.string.settings_region),
                value = currentRegionName,
                onClick = { onNavigate(SettingsRoute.Region) },
                testTag = "settings_region_row",
            )
        }
        item {
            SettingsRow(
                icon = Icons.AutoMirrored.Outlined.HelpOutline,
                title = stringResource(R.string.settings_feedback),
                onClick = { onNavigate(SettingsRoute.SendFeedback) },
                testTag = "settings_feedback_row",
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.AltRoute,
                title = stringResource(R.string.userjot_roadmap_title),
                onClick = { UserJotManager.openRoadmap(context) },
                testTag = "settings_roadmap_row",
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Campaign,
                title = stringResource(R.string.userjot_updates_title),
                onClick = { UserJotManager.openUpdates(context) },
                testTag = "settings_updates_row",
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Share,
                title = stringResource(R.string.settings_share_app),
                onClick = onOpenShareSheet,
                testTag = "settings_share_app_row",
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Info,
                title = stringResource(R.string.settings_about),
                onClick = { onNavigate(SettingsRoute.About) },
                testTag = "settings_about_row",
            )
        }
        item {
            Spacer(modifier = Modifier.height(16.dp))
            UserJotFooterLinksRow(
                modifier = Modifier.padding(horizontal = 20.dp),
                onOpenFeedback = { onNavigate(SettingsRoute.SendFeedback) },
            )
        }
    }
}

private data class ShareAppTarget(
    val labelRes: Int,
    val icon: ImageVector,
    val badgeColor: Color,
    val iconTint: Color,
    val testTag: String,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareAppBottomSheet(
    onDismiss: () -> Unit,
    onShareApk: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val projectUrl = UpdateUtil.PROJECT_REPO_URL
    val shareMessage = stringResource(R.string.share_app_message, projectUrl)
    val copiedToast = stringResource(R.string.share_link_copied)
    val chooserTitle = stringResource(R.string.share_app_heading)

    fun launchSystemShare() {
        val intent =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.app_name))
                putExtra(Intent.EXTRA_TEXT, shareMessage)
            }
        runCatching { context.startActivity(Intent.createChooser(intent, chooserTitle)) }
        onDismiss()
    }

    fun launchSmsShare() {
        val smsIntent =
            Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:")
                putExtra("sms_body", shareMessage)
            }
        val launched = runCatching { context.startActivity(smsIntent) }.isSuccess
        if (!launched) {
            launchSystemShare()
        } else {
            onDismiss()
        }
    }

    fun launchEmailShare() {
        val mailIntent =
            Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:")
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.app_name))
                putExtra(Intent.EXTRA_TEXT, shareMessage)
            }
        val launched = runCatching { context.startActivity(mailIntent) }.isSuccess
        if (!launched) {
            launchSystemShare()
        } else {
            onDismiss()
        }
    }

    val targets =
        listOf(
            ShareAppTarget(
                labelRes = R.string.share_target_email,
                icon = Icons.Outlined.Email,
                badgeColor = BetterTubeColors.LinkBlue,
                iconTint = Color.White,
                testTag = "share_target_email",
                onClick = ::launchEmailShare,
            ),
            ShareAppTarget(
                labelRes = R.string.share_target_messages,
                icon = Icons.Outlined.Sms,
                badgeColor = BetterTubeColors.SuccessGreen,
                iconTint = Color.White,
                testTag = "share_target_messages",
                onClick = ::launchSmsShare,
            ),
            ShareAppTarget(
                labelRes = R.string.share_target_copy_link,
                icon = Icons.Outlined.ContentCopy,
                badgeColor = MaterialTheme.colorScheme.surfaceVariant,
                iconTint = MaterialTheme.colorScheme.onSurface,
                testTag = "share_target_copy_link",
                onClick = {
                    val clipboard =
                        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("BetterTube", projectUrl))
                    Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
            ),
            ShareAppTarget(
                labelRes = R.string.share_target_apk,
                icon = Icons.Outlined.Android,
                badgeColor = MaterialTheme.betterTubeColors.warningOrange,
                iconTint = Color.White,
                testTag = "share_target_apk",
                onClick = onShareApk,
            ),
            ShareAppTarget(
                labelRes = R.string.share_target_more,
                icon = Icons.Outlined.MoreHoriz,
                badgeColor = MaterialTheme.betterTubeColors.accent,
                iconTint = MaterialTheme.betterTubeColors.onAccent,
                testTag = "share_target_more",
                onClick = ::launchSystemShare,
            ),
        )

    BetterBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
        ) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                BetterTubeBadge(modifier = Modifier.size(52.dp))
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style =
                            MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.share_app_project_host),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.betterTubeColors.link,
                        textDecoration = TextDecoration.Underline,
                        modifier =
                            Modifier.clip(RoundedCornerShape(6.dp))
                                .clickable { uriHandler.openUri(projectUrl) }
                                .padding(vertical = 2.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.betterTubeColors.divider)
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.share_app_heading),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(modifier = Modifier.height(16.dp))

            targets.chunked(4).forEachIndexed { rowIndex, rowTargets ->
                if (rowIndex > 0) Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowTargets.forEach { target ->
                        Column(
                            modifier =
                                Modifier.weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.Button, onClick = target.onClick)
                                    .padding(vertical = 6.dp)
                                    .testTag(target.testTag),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier =
                                    Modifier.size(48.dp)
                                        .clip(CircleShape)
                                        .background(target.badgeColor),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = target.icon,
                                    contentDescription = stringResource(target.labelRes),
                                    tint = target.iconTint,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(target.labelRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    repeat(4 - rowTargets.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MainSettingsScreenPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            MainSettingsScreen(
                trashedCount = 2,
                vaultedCount = 1,
                accountLabel = "Sign in",
                onNavigate = {},
                onOpenShareSheet = {},
            )
        }
    }
}
