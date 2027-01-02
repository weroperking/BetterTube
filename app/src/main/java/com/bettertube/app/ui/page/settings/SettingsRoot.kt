package com.bettertube.app.ui.page.settings

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bettertube.app.R
import com.bettertube.app.ui.page.account.AccountScreen
import com.bettertube.app.ui.page.account.AccountViewModel
import com.bettertube.app.ui.page.account.YouTubeLibraryListScreen
import com.bettertube.app.ui.page.account.YouTubeLibraryType
import com.bettertube.app.ui.page.tools.RecoverDeletedScreen
import com.bettertube.app.ui.page.tools.VaultRouteScreen
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.telemetry.BetterTubeTelemetry
import org.koin.androidx.compose.koinViewModel

enum class SettingsRoute {
    Main,
    DownloadSettings,
    NotificationSettings,
    PlaybackSettings,
    Playtime,
    Theme,
    Language,
    Region,
    SendFeedback,
    About,
    Credits,
    Policies,
    RecoverDeleted,
    Vault,
    Account,
    YouTubeLibrary,
}

fun SettingsRoute.hidesBottomNav(): Boolean =
    when (this) {
        SettingsRoute.SendFeedback,
        SettingsRoute.About,
        SettingsRoute.Credits,
        SettingsRoute.Policies,
        SettingsRoute.PlaybackSettings,
        SettingsRoute.Playtime,
        SettingsRoute.RecoverDeleted,
        SettingsRoute.Vault,
        SettingsRoute.YouTubeLibrary -> true
        SettingsRoute.Main,
        SettingsRoute.DownloadSettings,
        SettingsRoute.NotificationSettings,
        SettingsRoute.Theme,
        SettingsRoute.Language,
        SettingsRoute.Region,
        SettingsRoute.Account -> false
    }

@Composable
fun SettingsTabRoot(
    onBottomBarVisibilityChanged: (Boolean) -> Unit,
    onOpenYouTubeSignIn: (clearExisting: Boolean) -> Unit,
    onOpenUrlForDownload: (String) -> Unit,
    modifier: Modifier = Modifier,
    requestedVaultToken: Int = 0,
    requestedVaultCategory: MediaItemCategory? = null,
    onRequestedVaultConsumed: () -> Unit = {},
    viewModel: SettingsViewModel = koinViewModel(),
    accountViewModel: AccountViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    var currentRoute by rememberSaveable { mutableStateOf(SettingsRoute.Main) }
    var activeLibraryType by rememberSaveable { mutableStateOf(YouTubeLibraryType.History) }
    var showShareSheet by rememberSaveable { mutableStateOf(false) }
    var vaultEntryToken by rememberSaveable { mutableIntStateOf(0) }
    var vaultInitialCategory by rememberSaveable { mutableStateOf<MediaItemCategory?>(null) }

    val appSettings by PreferenceUtil.AppSettingsStateFlow.collectAsStateWithLifecycle()
    val trashedCount by viewModel.trashedCount.collectAsStateWithLifecycle()
    val vaultedCount by viewModel.vaultedCount.collectAsStateWithLifecycle()
    val updateCheckResult by viewModel.updateCheckResult.collectAsStateWithLifecycle()
    val ytDlpVersion by viewModel.ytDlpVersion.collectAsStateWithLifecycle()
    val isUpdatingYtDlp by viewModel.isUpdatingYtDlp.collectAsStateWithLifecycle()
    val ytDlpUpdateStatus by viewModel.ytDlpUpdateStatus.collectAsStateWithLifecycle()
    val accountState by accountViewModel.accountState.collectAsStateWithLifecycle()
    val historyState by accountViewModel.historyState.collectAsStateWithLifecycle()
    val playlistsState by accountViewModel.playlistsState.collectAsStateWithLifecycle()
    val watchLaterState by accountViewModel.watchLaterState.collectAsStateWithLifecycle()

    LaunchedEffect(requestedVaultToken) {
        if (requestedVaultToken > 0) {
            vaultInitialCategory = requestedVaultCategory
            vaultEntryToken += 1
            currentRoute = SettingsRoute.Vault
            onRequestedVaultConsumed()
        }
    }

    LaunchedEffect(currentRoute) {
        onBottomBarVisibilityChanged(!currentRoute.hidesBottomNav())
        BetterTubeTelemetry.enterScreen("settings_${currentRoute.name.lowercase()}")
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsUiEvent.ToastMessage -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }

                is SettingsUiEvent.ShareApkReady -> {
                    val mime = "application/vnd.android.package-archive"
                    val shareIntent =
                        Intent(Intent.ACTION_SEND).apply {
                            type = mime
                            putExtra(Intent.EXTRA_STREAM, event.uri)
                            clipData = ClipData.newRawUri("APK", event.uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    runCatching {
                            context.startActivity(
                                Intent.createChooser(
                                    shareIntent,
                                    context.getString(R.string.share_apk_chooser_title),
                                )
                            )
                        }
                        .onFailure {
                            Toast.makeText(
                                    context,
                                    context.getString(R.string.share_apk_failed),
                                    Toast.LENGTH_SHORT,
                                )
                                .show()
                        }
                }
            }
        }
    }

    if (currentRoute != SettingsRoute.Main && currentRoute != SettingsRoute.Vault) {
        val backTarget =
            when (currentRoute) {
                SettingsRoute.Credits,
                SettingsRoute.Policies -> SettingsRoute.About
                SettingsRoute.YouTubeLibrary -> SettingsRoute.Account
                else -> SettingsRoute.Main
            }
        BackHandler { currentRoute = backTarget }
    }

    when (currentRoute) {
        SettingsRoute.Main -> {
            val accountLabel =
                if (accountState.isSignedIn) {
                    accountState.displayName.ifBlank {
                        stringResource(R.string.account_default_display_name)
                    }
                } else {
                    stringResource(R.string.account_sign_in)
                }
            MainSettingsScreen(
                trashedCount = trashedCount,
                vaultedCount = vaultedCount,
                accountLabel = accountLabel,
                contentRegion = appSettings.contentRegion,
                totalPlaytimeSeconds =
                    appSettings.playtimeMusicSeconds + appSettings.playtimeVideoSeconds,
                accountAvatarUrl = accountState.avatarUrl,
                isAccountSignedIn = accountState.isSignedIn,
                onNavigate = { route -> currentRoute = route },
                onOpenShareSheet = { showShareSheet = true },
                modifier = modifier,
            )
        }

        SettingsRoute.DownloadSettings -> {
            DownloadSettingsScreen(
                appSettings = appSettings,
                onNavigateBack = { currentRoute = SettingsRoute.Main },
                modifier = modifier,
            )
        }

        SettingsRoute.NotificationSettings -> {
            NotificationSettingsScreen(
                appSettings = appSettings,
                onOpenSystemNotificationSettings = viewModel::openNotificationSystemSettings,
                onNavigateBack = { currentRoute = SettingsRoute.Main },
                modifier = modifier,
            )
        }

        SettingsRoute.PlaybackSettings -> {
            PlaybackSettingsScreen(
                appSettings = appSettings,
                onNavigateBack = { currentRoute = SettingsRoute.Main },
                modifier = modifier,
            )
        }

        SettingsRoute.Playtime -> {
            PlaytimeScreen(
                appSettings = appSettings,
                onNavigateBack = { currentRoute = SettingsRoute.Main },
                modifier = modifier,
            )
        }

        SettingsRoute.Theme -> {
            ThemeSettingsScreen(
                onNavigateBack = { currentRoute = SettingsRoute.Main },
                modifier = modifier,
            )
        }

        SettingsRoute.Language -> {
            LanguageSettingsScreen(
                onNavigateBack = { currentRoute = SettingsRoute.Main },
                modifier = modifier,
            )
        }

        SettingsRoute.Region -> {
            RegionSettingsScreen(
                onNavigateBack = { currentRoute = SettingsRoute.Main },
                modifier = modifier,
            )
        }

        SettingsRoute.SendFeedback -> {
            SendFeedbackScreen(
                ytDlpVersion = ytDlpVersion,
                onNavigateBack = { currentRoute = SettingsRoute.Main },
                modifier = modifier,
            )
        }

        SettingsRoute.About -> {
            AboutScreen(
                updateCheckResult = updateCheckResult,
                ytDlpVersion = ytDlpVersion,
                isUpdatingYtDlp = isUpdatingYtDlp,
                ytDlpUpdateStatus = ytDlpUpdateStatus,
                onCheckForUpdates = viewModel::checkForUpdates,
                onUpdateYtDlp = viewModel::updateYtDlp,
                onShareApk = viewModel::prepareApkForShare,
                onOpenPolicies = { currentRoute = SettingsRoute.Policies },
                onOpenCredits = { currentRoute = SettingsRoute.Credits },
                onNavigateBack = { currentRoute = SettingsRoute.Main },
                modifier = modifier,
            )
        }

        SettingsRoute.Credits -> {
            CreditsScreen(
                onNavigateBack = { currentRoute = SettingsRoute.About },
                modifier = modifier,
            )
        }

        SettingsRoute.Policies -> {
            PoliciesScreen(
                onNavigateBack = { currentRoute = SettingsRoute.About },
                modifier = modifier,
            )
        }

        SettingsRoute.RecoverDeleted -> {
            RecoverDeletedScreen(
                onNavigateBack = { currentRoute = SettingsRoute.Main },
                modifier = modifier,
            )
        }

        SettingsRoute.Vault -> {
            VaultRouteScreen(
                onNavigateBack = {
                    vaultInitialCategory = null
                    currentRoute = SettingsRoute.Main
                },
                initialCategory = vaultInitialCategory,
                deepLinkToken = vaultEntryToken,
                modifier = modifier,
            )
        }

        SettingsRoute.Account -> {
            AccountScreen(
                accountState = accountState,
                onNavigateBack = { currentRoute = SettingsRoute.Main },
                onOpenSignIn = onOpenYouTubeSignIn,
                onOpenLibrary = { libraryType ->
                    activeLibraryType = libraryType
                    currentRoute = SettingsRoute.YouTubeLibrary
                },
                onToggleRestrictedMode = accountViewModel::setRestrictedMode,
                onSignOut = accountViewModel::signOut,
                modifier = modifier,
            )
        }

        SettingsRoute.YouTubeLibrary -> {
            val activeVideosState =
                if (activeLibraryType == YouTubeLibraryType.WatchLater) {
                    watchLaterState
                } else {
                    historyState
                }
            YouTubeLibraryListScreen(
                libraryType = activeLibraryType,
                videosState = activeVideosState,
                playlistsState = playlistsState,
                onEnsureLoaded = { accountViewModel.ensureLibraryLoaded(activeLibraryType) },
                onRefresh = { accountViewModel.refreshLibrary(activeLibraryType) },
                onOpenUrlForDownload = onOpenUrlForDownload,
                onNavigateBack = { currentRoute = SettingsRoute.Account },
                modifier = modifier,
            )
        }
    }

    if (showShareSheet) {
        ShareAppBottomSheet(
            onDismiss = { showShareSheet = false },
            onShareApk = {
                showShareSheet = false
                viewModel.prepareApkForShare()
            },
        )
    }
}

@Composable
internal fun SettingsTopBar(
    title: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    backTestTag: String = "settings_back_button",
    trailingContent: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.size(48.dp).testTag(backTestTag),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = stringResource(R.string.back),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        trailingContent()
    }
}

@Composable
internal fun SettingsSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 10.dp),
    )
}
