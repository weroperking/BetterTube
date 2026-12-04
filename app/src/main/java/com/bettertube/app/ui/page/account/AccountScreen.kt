package com.bettertube.app.ui.page.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.PrimaryButton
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

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = if (accountState.isSignedIn) "" else stringResource(R.string.account_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "account_back_button",
        )

        Column(
            modifier =
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .widthIn(max = 600.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            AccountAvatar(
                displayName = accountState.displayName,
                avatarUrl = accountState.avatarUrl,
                isSignedIn = accountState.isSignedIn,
            )

            Spacer(modifier = Modifier.height(14.dp))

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
                modifier = Modifier.padding(horizontal = 24.dp).testTag("account_display_name"),
            )

            if (!accountState.isSignedIn) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.account_signin_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
                PrimaryButton(
                    text = stringResource(R.string.account_sign_in),
                    onClick = { onOpenSignIn(false) },
                    modifier = Modifier.padding(horizontal = 32.dp).widthIn(max = 260.dp),
                    testTag = "account_signin_button",
                )
                Spacer(modifier = Modifier.height(24.dp))
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.betterTubeColors.divider,
                )
            } else {
                Spacer(modifier = Modifier.height(34.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.account_youtube_library),
                        style =
                            MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                    SettingsRow(
                        icon = Icons.Outlined.History,
                        title = stringResource(R.string.account_library_history),
                        onClick = { onOpenLibrary(YouTubeLibraryType.History) },
                        testTag = "account_library_history_row",
                    )
                    SettingsRow(
                        icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
                        title = stringResource(R.string.account_library_playlists),
                        onClick = { onOpenLibrary(YouTubeLibraryType.Playlists) },
                        testTag = "account_library_playlists_row",
                    )
                    SettingsRow(
                        icon = Icons.Outlined.BookmarkBorder,
                        title = stringResource(R.string.account_library_watch_later),
                        onClick = { onOpenLibrary(YouTubeLibraryType.WatchLater) },
                        testTag = "account_library_watch_later_row",
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.betterTubeColors.divider,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            ToggleRow(
                title = stringResource(R.string.account_restricted_mode),
                leadingIcon = Icons.Outlined.Block,
                checked = accountState.restrictedModeEnabled,
                onCheckedChange = onToggleRestrictedMode,
                testTag = "account_restricted_mode_row",
            )

            if (accountState.isSignedIn) {
                SettingsRow(
                    icon = Icons.Outlined.AccountCircle,
                    title = stringResource(R.string.account_switch_account),
                    onClick = { onOpenSignIn(true) },
                    testTag = "account_switch_button",
                )
                SettingsRow(
                    icon = Icons.AutoMirrored.Outlined.ExitToApp,
                    title = stringResource(R.string.account_sign_out),
                    onClick = { showSignOutDialog = true },
                    testTag = "account_signout_button",
                )
            }
        }
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text(text = stringResource(R.string.account_sign_out_confirm_title)) },
            text = { Text(text = stringResource(R.string.account_sign_out_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutDialog = false
                        onSignOut()
                    },
                    modifier = Modifier.testTag("account_signout_confirm"),
                ) {
                    Text(
                        text = stringResource(R.string.account_sign_out),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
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
        modifier = modifier.size(82.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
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
                        modifier = Modifier.size(36.dp),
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
