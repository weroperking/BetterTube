package com.bettertube.app.ui.page.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.SettingsGroupCard
import com.bettertube.app.ui.components.SettingsGroupDivider
import com.bettertube.app.ui.components.SettingsRow
import com.bettertube.app.ui.components.ToggleRow
import com.bettertube.app.ui.page.settings.SettingsTopBar
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.AccountSessionState

@Composable
fun AccountScreen(
    accountState: AccountSessionState,
    onNavigateBack: () -> Unit,
    onOpenSignIn: (clearExisting: Boolean) -> Unit,
    onOpenLibrary: (YouTubeLibraryType) -> Unit,
    onToggleRestrictedMode: (Boolean) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSignOutDialog by rememberSaveable { mutableStateOf(false) }
    val accentColor = MaterialTheme.betterTubeColors.accent

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title =
                if (accountState.isSignedIn) stringResource(R.string.settings_profile_title)
                else stringResource(R.string.account_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "account_back_button",
        )

        Column(
            modifier =
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .widthIn(max = 600.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // Avatar with mascot peeking behind top-right shoulder
            Box(contentAlignment = Alignment.Center) {
                BetterTubeMascot(
                    pose = MascotPose.Peeking,
                    contentDescription = stringResource(R.string.cd_mascot_hero),
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .offset(x = 18.dp, y = (-16).dp)
                            .size(width = 74.dp, height = 44.dp),
                )
                AccountAvatar(
                    displayName = accountState.displayName,
                    avatarUrl = accountState.avatarUrl,
                    isSignedIn = accountState.isSignedIn,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                Text(
                    text =
                        if (accountState.isSignedIn) {
                            accountState.displayName.ifBlank {
                                stringResource(R.string.account_default_display_name)
                            }
                        } else {
                            stringResource(R.string.account_not_signed_in)
                        },
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("account_display_name"),
                )
                if (accountState.isSignedIn) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = stringResource(R.string.account_verified_badge),
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (accountState.isSignedIn) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.account_active_user),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            if (!accountState.isSignedIn) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.account_signin_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
                PrimaryButton(
                    text = stringResource(R.string.account_sign_in),
                    onClick = { onOpenSignIn(false) },
                    modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 260.dp),
                    testTag = "account_signin_button",
                )
                Spacer(modifier = Modifier.height(24.dp))
            } else {
                Spacer(modifier = Modifier.height(24.dp))
                SettingsGroupCard {
                    Text(
                        text = stringResource(R.string.account_youtube_library),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 6.dp),
                    )
                    SettingsRow(
                        icon = Icons.Outlined.History,
                        iconTint = accentColor,
                        title = stringResource(R.string.account_library_history),
                        onClick = { onOpenLibrary(YouTubeLibraryType.History) },
                        testTag = "account_library_history_row",
                    )
                    SettingsGroupDivider()
                    SettingsRow(
                        icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
                        iconTint = accentColor,
                        title = stringResource(R.string.account_library_playlists),
                        onClick = { onOpenLibrary(YouTubeLibraryType.Playlists) },
                        testTag = "account_library_playlists_row",
                    )
                    SettingsGroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.BookmarkBorder,
                        iconTint = accentColor,
                        title = stringResource(R.string.account_library_watch_later),
                        onClick = { onOpenLibrary(YouTubeLibraryType.WatchLater) },
                        testTag = "account_library_watch_later_row",
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            SettingsGroupCard {
                ToggleRow(
                    title = stringResource(R.string.account_restricted_mode),
                    leadingIcon = Icons.Outlined.Block,
                    checked = accountState.restrictedModeEnabled,
                    onCheckedChange = onToggleRestrictedMode,
                    testTag = "account_restricted_mode_row",
                )

                if (accountState.isSignedIn) {
                    SettingsGroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.AccountCircle,
                        title = stringResource(R.string.account_switch_account),
                        onClick = { onOpenSignIn(true) },
                        testTag = "account_switch_button",
                    )
                    SettingsGroupDivider()
                    SettingsRow(
                        icon = Icons.AutoMirrored.Outlined.ExitToApp,
                        iconTint = MaterialTheme.colorScheme.error,
                        title = stringResource(R.string.account_sign_out),
                        titleColor = MaterialTheme.colorScheme.error,
                        showChevron = false,
                        onClick = { showSignOutDialog = true },
                        testTag = "account_signout_button",
                    )
                }
            }
        }
    }

    if (showSignOutDialog) {
        Dialog(
            onDismissRequest = { showSignOutDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.betterTubeColors.surfaceCard,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                tonalElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.account_sign_out_confirm_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.account_sign_out_confirm_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = { showSignOutDialog = false },
                            shape = RoundedCornerShape(999.dp),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.cancel),
                                style =
                                    MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                            )
                        }
                        Button(
                            onClick = {
                                showSignOutDialog = false
                                onSignOut()
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                            modifier =
                                Modifier.weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("account_signout_confirm"),
                        ) {
                            Text(
                                text = stringResource(R.string.account_sign_out),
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
}

@Composable
private fun AccountAvatar(
    displayName: String,
    avatarUrl: String?,
    isSignedIn: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.size(92.dp),
        shape = CircleShape,
        color = MaterialTheme.betterTubeColors.surfaceElevated,
        border = BorderStroke(1.5.dp, MaterialTheme.betterTubeColors.borderSubtle),
    ) {
        when {
            !avatarUrl.isNullOrBlank() -> {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = stringResource(R.string.cd_account_avatar),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            isSignedIn && displayName.isNotBlank() -> {
                Box(
                    modifier =
                        Modifier.fillMaxSize().background(MaterialTheme.betterTubeColors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = displayName.trim().take(1).uppercase(),
                        style =
                            MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Bold
                            ),
                        color = MaterialTheme.betterTubeColors.onAccent,
                    )
                }
            }
            else -> {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = stringResource(R.string.cd_account_avatar),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(38.dp),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AccountScreenSignedInPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            AccountScreen(
                accountState =
                    AccountSessionState(
                        isSignedIn = true,
                        displayName = "Alex Mercer",
                        avatarUrl = null,
                        restrictedModeEnabled = false,
                    ),
                onNavigateBack = {},
                onOpenSignIn = {},
                onOpenLibrary = {},
                onToggleRestrictedMode = {},
                onSignOut = {},
            )
        }
    }
}
