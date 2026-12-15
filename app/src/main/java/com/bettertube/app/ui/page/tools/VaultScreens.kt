package com.bettertube.app.ui.page.tools

import android.content.Intent
import android.util.Patterns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.ExtendedFab
import com.bettertube.app.ui.components.FabOption
import com.bettertube.app.ui.components.InternalMediaViewerDialog
import com.bettertube.app.ui.components.MediaViewerItem
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.SelectionCircle
import com.bettertube.app.ui.components.SettingsRow
import com.bettertube.app.ui.components.ToggleRow
import com.bettertube.app.ui.components.VaultEmptyIllustration
import com.bettertube.app.ui.page.settings.SettingsTopBar
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.VaultMediaStreaming
import com.bettertube.app.util.VaultSecurityState
import com.bettertube.app.util.VaultSecurityUtil
import java.io.File
import org.koin.androidx.compose.koinViewModel

@Composable
fun VaultRouteScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialCategory: MediaItemCategory? = null,
    deepLinkToken: Int = 0,
    viewModel: VaultViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val stage by viewModel.stage.collectAsStateWithLifecycle()
    val enteredPin by viewModel.enteredPin.collectAsStateWithLifecycle()
    val pinError by viewModel.pinError.collectAsStateWithLifecycle()
    val securityState by viewModel.securityState.collectAsStateWithLifecycle()
    val activeCategory by viewModel.activeCategory.collectAsStateWithLifecycle()
    val counts by viewModel.categoryCounts.collectAsStateWithLifecycle()
    val allItems by viewModel.allVaultItems.collectAsStateWithLifecycle()
    val visibleItems by viewModel.visibleVaultItems.collectAsStateWithLifecycle()
    val isSearchExpanded by viewModel.isSearchExpanded.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isMultiSelectMode by viewModel.isMultiSelectMode.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val backupBusy by viewModel.backupBusy.collectAsStateWithLifecycle()
    val pendingRestoreUri by viewModel.pendingRestoreUri.collectAsStateWithLifecycle()
    val restorePinError by viewModel.restorePinError.collectAsStateWithLifecycle()
    val biometricAutoPromptConsumed by
        viewModel.biometricAutoPromptConsumed.collectAsStateWithLifecycle()

    var showForgotPinDialog by rememberSaveable { mutableStateOf(false) }
    var showSecurityEmailDialog by rememberSaveable { mutableStateOf(false) }
    var fabExpanded by rememberSaveable { mutableStateOf(false) }
    var activeViewerItem by remember { mutableStateOf<Pair<Int, MediaItemCategory>?>(null) }

    val biometricAvailable = remember(context) { VaultSecurityUtil.canAuthenticateBiometric(context) }

    val pickVideosLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickMultipleVisualMedia()
        ) { uris ->
            viewModel.importFiles(uris, MediaItemCategory.Video)
        }

    val pickPhotosLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickMultipleVisualMedia()
        ) { uris ->
            viewModel.importFiles(uris, MediaItemCategory.Picture)
        }

    val pickMusicLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments()
        ) { uris ->
            viewModel.importFiles(uris, MediaItemCategory.Music)
        }

    val deleteOriginalLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartIntentSenderForResult()
        ) { _ -> }

    val exportBackupLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/octet-stream")
        ) { uri ->
            if (uri != null) {
                viewModel.exportEncryptedBackup(uri)
            }
        }

    val restoreBackupLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) {
                viewModel.requestRestoreFromUri(uri)
            }
        }

    LaunchedEffect(deepLinkToken) {
        viewModel.resetSessionOnEntry(initialCategory)
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.pendingDeleteRequests.collect { sender ->
            runCatching {
                deleteOriginalLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }
        }
    }

    fun triggerBiometric() {
        if (activity == null || !biometricAvailable) return
        VaultSecurityUtil.showBiometricPrompt(
            activity = activity,
            title = context.getString(R.string.vault_biometric_title),
            subtitle = context.getString(R.string.vault_biometric_subtitle),
            negativeButtonText = context.getString(R.string.vault_biometric_negative),
            onAuthenticated = viewModel::onBiometricSucceeded,
            onError = viewModel::onBiometricError,
        )
    }

    LaunchedEffect(stage, securityState.biometricEnabled, biometricAutoPromptConsumed) {
        if (
            stage == VaultStage.EnterPin &&
                securityState.biometricEnabled &&
                biometricAvailable &&
                !biometricAutoPromptConsumed
        ) {
            viewModel.markBiometricAutoPromptConsumed()
            triggerBiometric()
        }
    }

    BackHandler {
        when {
            fabExpanded -> fabExpanded = false
            isMultiSelectMode -> viewModel.exitMultiSelectMode()
            stage == VaultStage.SecuritySettings -> viewModel.closeSecuritySettings()
            stage == VaultStage.OnboardingEmail -> viewModel.skipOnboardingEmail()
            stage == VaultStage.ChangePin ||
                stage == VaultStage.ConfirmChangePin ||
                stage == VaultStage.CreatePin ||
                stage == VaultStage.ConfirmCreatePin -> {
                if (!viewModel.cancelPinChangeOrCreation()) {
                    onNavigateBack()
                }
            }
            else -> onNavigateBack()
        }
    }

    when (stage) {
        VaultStage.OnboardingIntro -> {
            VaultOnboardingIntroScreen(
                onNavigateBack = onNavigateBack,
                onGetStarted = viewModel::startOnboardingPinSetup,
                onRestoreBackup = { restoreBackupLauncher.launch(arrayOf("*/*")) },
                modifier = modifier,
            )
        }

        VaultStage.CreatePin,
        VaultStage.ConfirmCreatePin,
        VaultStage.EnterPin,
        VaultStage.ChangePin,
        VaultStage.ConfirmChangePin -> {
            val promptText =
                when (stage) {
                    VaultStage.CreatePin -> stringResource(R.string.vault_create_pin)
                    VaultStage.ConfirmCreatePin -> stringResource(R.string.vault_confirm_pin)
                    VaultStage.ChangePin -> stringResource(R.string.vault_change_pin_prompt)
                    VaultStage.ConfirmChangePin -> stringResource(R.string.vault_confirm_new_pin)
                    else -> stringResource(R.string.vault_enter_password)
                }
            val stepBadge =
                if (
                    (stage == VaultStage.CreatePin || stage == VaultStage.ConfirmCreatePin) &&
                        !securityState.onboardingCompleted
                ) {
                    stringResource(R.string.vault_onboarding_step_1_label)
                } else {
                    null
                }
            VaultPinScreen(
                prompt = promptText,
                stepLabel = stepBadge,
                enteredLength = enteredPin.length,
                errorMessage = pinError,
                showBiometricButton =
                    stage == VaultStage.EnterPin &&
                        securityState.biometricEnabled &&
                        biometricAvailable,
                showForgotPasswordOption =
                    stage == VaultStage.EnterPin && securityState.securityEmail.isNotBlank(),
                onNavigateBack = {
                    if (!viewModel.cancelPinChangeOrCreation()) {
                        onNavigateBack()
                    }
                },
                onDigit = viewModel::onDigitPressed,
                onBackspace = viewModel::onBackspacePressed,
                onBiometricClick = ::triggerBiometric,
                onForgotPasswordClick = { showForgotPinDialog = true },
                modifier = modifier,
            )
        }

        VaultStage.OnboardingEmail -> {
            VaultOnboardingEmailScreen(
                initialEmail = securityState.securityEmail,
                onSaveAndContinue = viewModel::completeOnboardingWithEmail,
                onSkip = viewModel::skipOnboardingEmail,
                onNavigateBack = viewModel::skipOnboardingEmail,
                modifier = modifier,
            )
        }

        VaultStage.Unlocked -> {
            VaultHomeScreen(
                activeCategory = activeCategory,
                counts = counts,
                allItems = allItems,
                items = visibleItems,
                isSearchExpanded = isSearchExpanded,
                searchQuery = searchQuery,
                isMultiSelectMode = isMultiSelectMode,
                selectedIds = selectedIds,
                isImporting = isImporting,
                fabExpanded = fabExpanded,
                onFabExpandedChange = { fabExpanded = it },
                onNavigateBack = onNavigateBack,
                onLockNow = viewModel::lockNow,
                onOpenSecuritySettings = viewModel::openSecuritySettings,
                onSelectCategory = viewModel::selectCategory,
                onToggleSearch = viewModel::toggleSearchExpanded,
                onSearchQueryChange = viewModel::onSearchQueryChanged,
                onEnterMultiSelect = viewModel::enterMultiSelectMode,
                onExitMultiSelect = viewModel::exitMultiSelectMode,
                onToggleSelectAll = viewModel::toggleSelectAllVisible,
                onToggleSelection = { item -> viewModel.toggleSelection(item.info.id) },
                onUnlockSelected = viewModel::unlockSelected,
                onDeleteSelected = viewModel::moveSelectedToTrash,
                onOpenItem = { item ->
                    activeViewerItem = item.info.id to item.category
                },
                onUnlockItem = viewModel::unlockItem,
                onShareItem = { item ->
                    val intent =
                        FileUtil.createIntentForSharingFile(
                            path = item.info.videoPath,
                            hintTitle = item.info.videoTitle,
                            hintQualityTag = item.qualityTag,
                        )
                    if (intent != null) {
                        context.startActivity(
                            Intent.createChooser(intent, context.getString(R.string.play_action_share))
                        )
                    } else {
                        Toast.makeText(
                                context,
                                context.getString(R.string.file_unavailable),
                                Toast.LENGTH_SHORT,
                            )
                            .show()
                    }
                },
                onDeleteItem = viewModel::moveItemToTrash,
                onPickVideos = {
                    pickVideosLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                    )
                },
                onPickMusic = { pickMusicLauncher.launch(arrayOf("audio/*")) },
                onPickPhotos = {
                    pickPhotosLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = modifier,
            )
        }

        VaultStage.SecuritySettings -> {
            VaultSecuritySettingsScreen(
                securityState = securityState,
                biometricAvailable = biometricAvailable,
                backupBusy = backupBusy,
                onNavigateBack = viewModel::closeSecuritySettings,
                onTogglePassword = viewModel::togglePasswordEnabled,
                onChangePassword = viewModel::startChangePassword,
                onToggleBiometric = viewModel::setBiometricEnabled,
                onEditSecurityEmail = { showSecurityEmailDialog = true },
                onExportBackup = { exportBackupLauncher.launch("BetterTube_Vault.btvault") },
                onRestoreBackup = { restoreBackupLauncher.launch(arrayOf("*/*")) },
                modifier = modifier,
            )
        }
    }

    activeViewerItem?.let { (openedId, openedCategory) ->
        val categoryItems =
            remember(allItems, openedCategory, isSearchExpanded, searchQuery) {
                val base = allItems.filter { it.category == openedCategory }
                val trimmed = if (isSearchExpanded) searchQuery.trim() else ""
                if (trimmed.isEmpty()) {
                    base
                } else {
                    base.filter {
                        it.info.videoTitle.contains(trimmed, ignoreCase = true) ||
                            it.qualityTag.contains(trimmed, ignoreCase = true)
                    }
                }
            }
        if (categoryItems.isNotEmpty()) {
            val viewerItems =
                remember(categoryItems) {
                    categoryItems.map { vItem ->
                        MediaViewerItem(
                            id = "vault_${vItem.info.id}",
                            mediaPath = vItem.info.videoPath,
                            title = vItem.info.videoTitle,
                            subtitle = vItem.info.videoAuthor.takeIf { it.isNotBlank() },
                            category = vItem.category,
                            thumbnailUrl = vItem.info.thumbnailUrl.takeIf { it.isNotBlank() },
                        )
                    }
                }
            val startIndex = categoryItems.indexOfFirst { it.info.id == openedId }.coerceAtLeast(0)
            InternalMediaViewerDialog(
                items = viewerItems,
                initialIndex = startIndex,
                onDismiss = { activeViewerItem = null },
            )
        } else {
            activeViewerItem = null
        }
    }

    if (showForgotPinDialog) {
        ForgotPinEmailDialog(
            onDismiss = { showForgotPinDialog = false },
            onVerify = { candidate ->
                val verified = viewModel.verifyRecoveryEmailAndStartReset(candidate)
                if (verified) {
                    showForgotPinDialog = false
                }
                verified
            },
        )
    }

    if (showSecurityEmailDialog) {
        SecurityEmailDialog(
            initialEmail = securityState.securityEmail,
            onDismiss = { showSecurityEmailDialog = false },
            onSave = { updated ->
                viewModel.saveSecurityEmail(updated)
                showSecurityEmailDialog = false
            },
        )
    }

    if (pendingRestoreUri != null) {
        RestoreBackupPinDialog(
            isBusy = backupBusy,
            errorMessage = restorePinError,
            onDismiss = viewModel::dismissRestoreDialog,
            onConfirm = viewModel::confirmRestoreWithPin,
        )
    }
}

@Composable
private fun VaultPinScreen(
    prompt: String,
    stepLabel: String? = null,
    enteredLength: Int,
    errorMessage: String?,
    showBiometricButton: Boolean,
    showForgotPasswordOption: Boolean,
    onNavigateBack: () -> Unit,
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit,
    onBiometricClick: () -> Unit,
    onForgotPasswordClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SettingsTopBar(
            title = stringResource(R.string.vault_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "vault_pin_back_button",
            trailingContent = {
                if (showBiometricButton || showForgotPasswordOption) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(48.dp).testTag("vault_pin_menu_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = stringResource(R.string.cd_more_options),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            if (showBiometricButton) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.vault_use_biometric)) },
                                    onClick = {
                                        menuExpanded = false
                                        onBiometricClick()
                                    },
                                    modifier = Modifier.testTag("vault_menu_biometric"),
                                )
                            }
                            if (showForgotPasswordOption) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.vault_forgot_pin)) },
                                    onClick = {
                                        menuExpanded = false
                                        onForgotPasswordClick()
                                    },
                                    modifier = Modifier.testTag("vault_menu_forgot_pin"),
                                )
                            }
                        }
                    }
                }
            },
        )

        Spacer(modifier = Modifier.weight(0.9f))

        if (!stepLabel.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp),
            ) {
                Text(
                    text = stepLabel,
                    style =
                        MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }

        Text(
            text = prompt,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )

        Spacer(modifier = Modifier.height(28.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.testTag("vault_pin_dots"),
        ) {
            repeat(4) { index ->
                val filled = index < enteredLength
                Box(
                    modifier =
                        Modifier.size(16.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    errorMessage != null -> MaterialTheme.colorScheme.error
                                    filled -> MaterialTheme.betterTubeColors.accent
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Box(modifier = Modifier.height(22.dp), contentAlignment = Alignment.Center) {
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }

        Spacer(modifier = Modifier.weight(1.1f))

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val rows = listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9))
            rows.forEach { rowDigits ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowDigits.forEach { digit ->
                        KeypadDigitButton(
                            digit = digit,
                            onClick = { onDigit(digit) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showBiometricButton) {
                    Box(
                        modifier =
                            Modifier.weight(1f)
                                .heightIn(min = 60.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(role = Role.Button, onClick = onBiometricClick)
                                .testTag("vault_keypad_biometric"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Fingerprint,
                            contentDescription = stringResource(R.string.vault_use_biometric),
                            tint = MaterialTheme.betterTubeColors.accent,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f).height(60.dp))
                }

                KeypadDigitButton(
                    digit = 0,
                    onClick = { onDigit(0) },
                    modifier = Modifier.weight(1f),
                )

                Box(
                    modifier =
                        Modifier.weight(1f)
                            .heightIn(min = 60.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(role = Role.Button, onClick = onBackspace)
                            .testTag("vault_keypad_backspace"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Backspace,
                        contentDescription = stringResource(R.string.vault_cd_backspace),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun KeypadDigitButton(
    digit: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .heightIn(min = 60.dp)
                .clip(RoundedCornerShape(18.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .testTag("vault_keypad_$digit"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = digit.toString(),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun VaultHomeScreen(
    activeCategory: MediaItemCategory,
    counts: Map<MediaItemCategory, Int>,
    allItems: List<VaultMediaItem>,
    items: List<VaultMediaItem>,
    isSearchExpanded: Boolean,
    searchQuery: String,
    isMultiSelectMode: Boolean,
    selectedIds: Set<Int>,
    isImporting: Boolean,
    fabExpanded: Boolean,
    onFabExpandedChange: (Boolean) -> Unit,
    onNavigateBack: () -> Unit,
    onLockNow: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onSelectCategory: (MediaItemCategory) -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onEnterMultiSelect: () -> Unit,
    onExitMultiSelect: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onToggleSelection: (VaultMediaItem) -> Unit,
    onUnlockSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onOpenItem: (VaultMediaItem) -> Unit,
    onUnlockItem: (VaultMediaItem) -> Unit,
    onShareItem: (VaultMediaItem) -> Unit,
    onDeleteItem: (VaultMediaItem) -> Unit,
    onPickVideos: () -> Unit,
    onPickMusic: () -> Unit,
    onPickPhotos: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var overflowExpanded by remember { mutableStateOf(false) }
    val categories = remember { MediaItemCategory.entries }
    val initialPage = remember(activeCategory) { categories.indexOf(activeCategory).coerceAtLeast(0) }
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { categories.size })
    val pagerScope = rememberCoroutineScope()

    LaunchedEffect(activeCategory) {
        val targetPage = categories.indexOf(activeCategory).coerceAtLeast(0)
        if (pagerState.currentPage != targetPage && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { settled ->
            val settledCategory = categories.getOrNull(settled)
            if (settledCategory != null && settledCategory != activeCategory) {
                onSelectCategory(settledCategory)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            if (isMultiSelectMode) {
                val allSelected = items.isNotEmpty() && items.all { it.info.id in selectedIds }
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onExitMultiSelect,
                        modifier = Modifier.size(48.dp).testTag("vault_multiselect_close"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = stringResource(R.string.play_select_files_title, selectedIds.size),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    )
                    Box(
                        modifier =
                            Modifier.size(48.dp)
                                .clickable(onClick = onToggleSelectAll)
                                .testTag("vault_multiselect_select_all"),
                        contentAlignment = Alignment.Center,
                    ) {
                        SelectionCircle(selected = allSelected)
                    }
                }
            } else {
                SettingsTopBar(
                    title = stringResource(R.string.vault_title),
                    onNavigateBack = onNavigateBack,
                    backTestTag = "vault_back_button",
                    trailingContent = {
                        IconButton(
                            onClick = onLockNow,
                            modifier = Modifier.size(48.dp).testTag("vault_lock_now_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = stringResource(R.string.vault_cd_lock_now),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(
                            onClick = onEnterMultiSelect,
                            enabled = items.isNotEmpty(),
                            modifier = Modifier.size(48.dp).testTag("vault_multiselect_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Checklist,
                                contentDescription = stringResource(R.string.cd_trash_mode),
                                tint =
                                    if (items.isNotEmpty()) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onToggleSearch,
                            modifier = Modifier.size(48.dp).testTag("vault_search_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = stringResource(R.string.cd_search_button),
                                tint =
                                    if (isSearchExpanded) MaterialTheme.betterTubeColors.accent
                                    else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { overflowExpanded = true },
                                modifier = Modifier.size(48.dp).testTag("vault_menu_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = stringResource(R.string.cd_more_options),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            DropdownMenu(
                                expanded = overflowExpanded,
                                onDismissRequest = { overflowExpanded = false },
                                containerColor = MaterialTheme.colorScheme.surface,
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(stringResource(R.string.vault_security_settings))
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Security,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        overflowExpanded = false
                                        onOpenSecuritySettings()
                                    },
                                    modifier = Modifier.testTag("vault_menu_security_settings"),
                                )
                            }
                        }
                    },
                )
            }

            if (isImporting) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier.weight(1f).height(3.dp),
                        color = MaterialTheme.betterTubeColors.accent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round,
                    )
                    Text(
                        text = stringResource(R.string.vault_importing_files),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            VaultCategoryTabRow(
                activeCategory = categories.getOrElse(pagerState.currentPage) { activeCategory },
                counts = counts,
                onSelectCategory = { selected ->
                    onSelectCategory(selected)
                    val targetPage = categories.indexOf(selected).coerceAtLeast(0)
                    if (pagerState.currentPage != targetPage) {
                        pagerScope.launch { pagerState.animateScrollToPage(targetPage) }
                    }
                },
            )

            if (!isMultiSelectMode && isSearchExpanded) {
                VaultSearchField(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onClearOrClose = {
                        if (searchQuery.isNotEmpty()) onSearchQueryChange("") else onToggleSearch()
                    },
                )
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isMultiSelectMode,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("vault_category_pager"),
            ) { pageIndex ->
                val pageCategory = categories[pageIndex]
                val pageItems =
                    remember(allItems, pageCategory, isSearchExpanded, searchQuery) {
                        val byCat = allItems.filter { it.category == pageCategory }
                        val trimmed = if (isSearchExpanded) searchQuery.trim() else ""
                        if (trimmed.isEmpty()) {
                            byCat
                        } else {
                            byCat.filter {
                                it.info.videoTitle.contains(trimmed, ignoreCase = true) ||
                                    it.qualityTag.contains(trimmed, ignoreCase = true)
                            }
                        }
                    }

                if (pageItems.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            VaultEmptyIllustration()
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = stringResource(R.string.vault_empty_title),
                                style =
                                    MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.vault_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier =
                            Modifier.fillMaxSize()
                                .testTag("vault_items_list_${pageCategory.name.lowercase()}"),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp),
                    ) {
                        items(items = pageItems, key = { it.info.id }) { item ->
                            val isSelected = item.info.id in selectedIds
                            VaultMediaRow(
                                item = item,
                                isMultiSelectMode = isMultiSelectMode,
                                isSelected = isSelected,
                                onClick = {
                                    if (isMultiSelectMode) onToggleSelection(item) else onOpenItem(item)
                                },
                                onUnlockClick = { onUnlockItem(item) },
                                onShareClick = { onShareItem(item) },
                                onDeleteClick = { onDeleteItem(item) },
                            )
                        }
                    }
                }
            }

            if (isMultiSelectMode) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = onDeleteSelected,
                            enabled = selectedIds.isNotEmpty(),
                            shape = RoundedCornerShape(50),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor =
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                    contentColor = MaterialTheme.colorScheme.error,
                                    disabledContainerColor =
                                        MaterialTheme.betterTubeColors.disabledContainer,
                                    disabledContentColor =
                                        MaterialTheme.betterTubeColors.disabledContent,
                                ),
                            modifier =
                                Modifier.weight(1f)
                                    .heightIn(min = 52.dp)
                                    .testTag("vault_delete_selected_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text =
                                    if (selectedIds.isNotEmpty()) {
                                        stringResource(R.string.play_delete_selected, selectedIds.size)
                                    } else {
                                        stringResource(R.string.recover_action_delete)
                                    },
                                style =
                                    MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                            )
                        }
                        PrimaryButton(
                            text = stringResource(R.string.vault_unlock_selected, selectedIds.size),
                            onClick = onUnlockSelected,
                            enabled = selectedIds.isNotEmpty(),
                            leadingIcon = Icons.Outlined.LockOpen,
                            testTag = "vault_unlock_selected_button",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (!isMultiSelectMode) {
            ExtendedFab(
                label = stringResource(R.string.vault_fab_lock),
                options =
                    listOf(
                        FabOption(
                            label = stringResource(R.string.vault_pick_video),
                            icon = Icons.Outlined.Videocam,
                            onClick = onPickVideos,
                            testTag = "vault_lock_video_option",
                        ),
                        FabOption(
                            label = stringResource(R.string.vault_pick_music),
                            icon = Icons.Outlined.MusicNote,
                            onClick = onPickMusic,
                            testTag = "vault_lock_music_option",
                        ),
                        FabOption(
                            label = stringResource(R.string.vault_pick_photo),
                            icon = Icons.Outlined.Image,
                            onClick = onPickPhotos,
                            testTag = "vault_lock_photo_option",
                        ),
                    ),
                expanded = fabExpanded,
                onExpandedChange = onFabExpandedChange,
                testTag = "vault_lock_fab",
                modifier = Modifier.navigationBarsPadding(),
            )
        }
    }
}

@Composable
private fun VaultCategoryTabRow(
    activeCategory: MediaItemCategory,
    counts: Map<MediaItemCategory, Int>,
    onSelectCategory: (MediaItemCategory) -> Unit,
) {
    val tabs =
        listOf(
            MediaItemCategory.Video to
                stringResource(R.string.vault_tab_video, counts[MediaItemCategory.Video] ?: 0),
            MediaItemCategory.Music to
                stringResource(R.string.vault_tab_music, counts[MediaItemCategory.Music] ?: 0),
            MediaItemCategory.Picture to
                stringResource(R.string.vault_tab_photo, counts[MediaItemCategory.Picture] ?: 0),
        )
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            tabs.forEach { (category, label) ->
                val selected = activeCategory == category
                Column(
                    modifier =
                        Modifier.weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .selectable(
                                selected = selected,
                                role = Role.Tab,
                                onClick = { onSelectCategory(category) },
                            )
                            .testTag("vault_tab_${category.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = label,
                        style =
                            MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                        color =
                            if (selected) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                    Box(
                        modifier =
                            Modifier.width(28.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) MaterialTheme.betterTubeColors.accent
                                    else MaterialTheme.colorScheme.background
                                )
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.betterTubeColors.divider)
    }
}

@Composable
private fun VaultSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClearOrClose: () -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = stringResource(R.string.cd_search_button),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.play_search_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle =
                        MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                    cursorBrush = SolidColor(MaterialTheme.betterTubeColors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions =
                        KeyboardActions(onSearch = { keyboardController?.hide() }),
                    modifier = Modifier.fillMaxWidth().testTag("vault_search_input"),
                )
            }
            IconButton(
                onClick = onClearOrClose,
                modifier = Modifier.size(48.dp).testTag("vault_search_clear"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun VaultMediaRow(
    item: VaultMediaItem,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onUnlockClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                .testTag("vault_row_${item.info.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isMultiSelectMode) {
            SelectionCircle(selected = isSelected)
            Spacer(modifier = Modifier.width(12.dp))
        }

        Box(
            modifier =
                Modifier.size(60.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val thumbModel: Any? =
                item.info.thumbnailUrl.takeIf { it.isNotBlank() }?.let { raw ->
                    if (raw.startsWith("http")) raw else File(raw)
                }
                    ?: if (item.category == MediaItemCategory.Picture) {
                        File(item.info.videoPath)
                    } else null

            val rowContext = LocalContext.current
            val vaultImageLoader =
                remember(rowContext) { VaultMediaStreaming.getVaultImageLoader(rowContext) }
            if (thumbModel != null) {
                AsyncImage(
                    model = thumbModel,
                    imageLoader = vaultImageLoader,
                    contentDescription = stringResource(R.string.cd_video_thumbnail),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector =
                        when (item.category) {
                            MediaItemCategory.Music -> Icons.Outlined.MusicNote
                            MediaItemCategory.Picture -> Icons.Outlined.Image
                            MediaItemCategory.Video -> Icons.Outlined.PlayCircle
                        },
                    contentDescription = stringResource(R.string.cd_video_thumbnail),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            val titleText =
                if (item.qualityTag.isNotBlank()) "${item.info.videoTitle} (${item.qualityTag})"
                else item.info.videoTitle
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector =
                        when (item.category) {
                            MediaItemCategory.Music -> Icons.Outlined.MusicNote
                            MediaItemCategory.Picture -> Icons.Outlined.Image
                            MediaItemCategory.Video -> Icons.Outlined.PlayCircle
                        },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                val metaParts = buildList {
                    if (item.category != MediaItemCategory.Picture && item.durationSeconds > 0) {
                        add(MediaLibraryActions.formatDurationText(item.durationSeconds))
                    }
                    if (item.fileSizeBytes > 0L) {
                        add(MediaLibraryActions.formatFileSizeText(item.fileSizeBytes))
                    }
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString("  |  "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (!isMultiSelectMode) {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(48.dp).testTag("vault_item_more_${item.info.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.vault_action_unlock)) },
                        leadingIcon = {
                            Icon(imageVector = Icons.Outlined.LockOpen, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onUnlockClick()
                        },
                        modifier = Modifier.testTag("vault_item_unlock_${item.info.id}"),
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.play_action_share)) },
                        leadingIcon = {
                            Icon(imageVector = Icons.Outlined.Share, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onShareClick()
                        },
                        modifier = Modifier.testTag("vault_item_share_${item.info.id}"),
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.play_action_delete_file)) },
                        leadingIcon = {
                            Icon(imageVector = Icons.Outlined.Delete, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onDeleteClick()
                        },
                        modifier = Modifier.testTag("vault_item_delete_${item.info.id}"),
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultSecuritySettingsScreen(
    securityState: VaultSecurityState,
    biometricAvailable: Boolean,
    backupBusy: Boolean,
    onNavigateBack: () -> Unit,
    onTogglePassword: (Boolean) -> Unit,
    onChangePassword: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onEditSecurityEmail: () -> Unit,
    onExportBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
    ) {
        SettingsTopBar(
            title = stringResource(R.string.vault_security_settings),
            onNavigateBack = onNavigateBack,
            backTestTag = "vault_security_back_button",
        )

        if (backupBusy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = MaterialTheme.betterTubeColors.accent,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = StrokeCap.Round,
            )
        }

        ToggleRow(
            title = stringResource(R.string.vault_password_title),
            subtitle = stringResource(R.string.vault_password_subtitle),
            checked = securityState.passwordEnabled,
            onCheckedChange = onTogglePassword,
            testTag = "vault_password_toggle",
        )

        if (securityState.hasPin && securityState.passwordEnabled) {
            SettingsRow(
                icon = Icons.Outlined.Password,
                title = stringResource(R.string.vault_change_password),
                onClick = onChangePassword,
                testTag = "vault_change_password_row",
            )
        }

        ToggleRow(
            title = stringResource(R.string.vault_biometric_toggle),
            subtitle =
                if (biometricAvailable) {
                    stringResource(R.string.vault_biometric_toggle_desc)
                } else {
                    stringResource(R.string.vault_biometric_unavailable)
                },
            checked = securityState.biometricEnabled && biometricAvailable,
            enabled = biometricAvailable && securityState.hasPin,
            onCheckedChange = onToggleBiometric,
            testTag = "vault_biometric_toggle",
        )

        SettingsRow(
            icon = Icons.Outlined.Email,
            title = stringResource(R.string.vault_security_email),
            value =
                securityState.securityEmail.ifBlank {
                    stringResource(R.string.vault_security_email_unset)
                },
            onClick = onEditSecurityEmail,
            testTag = "vault_security_email_row",
        )

        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.betterTubeColors.divider,
            modifier = Modifier.padding(vertical = 8.dp),
        )

        if (securityState.hasPin) {
            SettingsRow(
                icon = Icons.Outlined.UploadFile,
                title = stringResource(R.string.vault_backup_export_title),
                onClick = { if (!backupBusy) onExportBackup() },
                testTag = "vault_backup_export_row",
            )
        }

        SettingsRow(
            icon = Icons.Outlined.Restore,
            title = stringResource(R.string.vault_backup_restore_title),
            onClick = { if (!backupBusy) onRestoreBackup() },
            testTag = "vault_backup_restore_row",
        )
    }
}

@Composable
private fun RestoreBackupPinDialog(
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var pin by rememberSaveable { mutableStateOf("") }
    val valid = pin.length == 4 && pin.all { it.isDigit() }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.vault_backup_restore_dialog_title),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.vault_backup_restore_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { raw ->
                        pin = raw.filter { it.isDigit() }.take(4)
                    },
                    singleLine = true,
                    enabled = !isBusy,
                    isError = !errorMessage.isNullOrBlank(),
                    visualTransformation = PasswordVisualTransformation(),
                    placeholder = { Text(stringResource(R.string.vault_backup_pin_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.betterTubeColors.accent,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    modifier = Modifier.fillMaxWidth().testTag("vault_restore_pin_input"),
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(
                    text = stringResource(R.string.dialog_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(pin) },
                enabled = valid && !isBusy,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.betterTubeColors.accent,
                        contentColor = MaterialTheme.betterTubeColors.onAccent,
                    ),
                modifier = Modifier.testTag("vault_restore_confirm_button"),
            ) {
                Text(text = stringResource(R.string.vault_backup_restore_confirm))
            }
        },
    )
}

@Composable
private fun SecurityEmailDialog(
    initialEmail: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var email by rememberSaveable { mutableStateOf(initialEmail) }
    val trimmed = email.trim()
    val isValid = trimmed.isEmpty() || Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.vault_security_email),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.vault_security_email_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    singleLine = true,
                    isError = !isValid,
                    placeholder = { Text(stringResource(R.string.vault_security_email_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.betterTubeColors.accent,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    modifier = Modifier.fillMaxWidth().testTag("vault_security_email_input"),
                )
                if (!isValid) {
                    Text(
                        text = stringResource(R.string.vault_security_email_invalid),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.dialog_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(trimmed) },
                enabled = isValid,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.betterTubeColors.accent,
                        contentColor = MaterialTheme.betterTubeColors.onAccent,
                    ),
                modifier = Modifier.testTag("vault_security_email_save"),
            ) {
                Text(text = stringResource(R.string.play_save))
            }
        },
    )
}

@Composable
private fun ForgotPinEmailDialog(
    onDismiss: () -> Unit,
    onVerify: (String) -> Boolean,
) {
    var candidate by rememberSaveable { mutableStateOf("") }
    var showMismatchError by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.vault_reset_pin_title),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.vault_reset_pin_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = candidate,
                    onValueChange = {
                        candidate = it
                        if (showMismatchError) showMismatchError = false
                    },
                    singleLine = true,
                    isError = showMismatchError,
                    supportingText =
                        if (showMismatchError) {
                            {
                                Text(
                                    text = stringResource(R.string.vault_security_email_mismatch),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        } else null,
                    placeholder = { Text(stringResource(R.string.vault_security_email_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.betterTubeColors.accent,
                            errorBorderColor = MaterialTheme.colorScheme.error,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    modifier = Modifier.fillMaxWidth().testTag("vault_forgot_email_input"),
                )
                Text(
                    text = stringResource(R.string.vault_reset_pin_local_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.dialog_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { showMismatchError = !onVerify(candidate) },
                enabled = candidate.isNotBlank(),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.betterTubeColors.accent,
                        contentColor = MaterialTheme.betterTubeColors.onAccent,
                    ),
                modifier = Modifier.testTag("vault_forgot_email_verify"),
            ) {
                Text(text = stringResource(R.string.vault_reset_pin_confirm))
            }
        },
    )
}

@Composable
private fun VaultOnboardingIntroScreen(
    onNavigateBack: () -> Unit,
    onGetStarted: () -> Unit,
    onRestoreBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding(),
    ) {
        SettingsTopBar(
            title = stringResource(R.string.vault_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "vault_onboarding_back_button",
        )

        Column(
            modifier =
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            VaultEmptyIllustration()

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = stringResource(R.string.vault_onboarding_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.vault_onboarding_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(28.dp))

            VaultOnboardingStepCard(
                icon = Icons.Outlined.Password,
                title = stringResource(R.string.vault_onboarding_step_pin_title),
                subtitle = stringResource(R.string.vault_onboarding_step_pin_desc),
            )

            Spacer(modifier = Modifier.height(12.dp))

            VaultOnboardingStepCard(
                icon = Icons.Outlined.Email,
                title = stringResource(R.string.vault_onboarding_step_email_title),
                subtitle = stringResource(R.string.vault_onboarding_step_email_desc),
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryButton(
                text = stringResource(R.string.vault_onboarding_get_started),
                onClick = onGetStarted,
                testTag = "vault_onboarding_get_started",
            )
            OutlinedButton(
                onClick = onRestoreBackup,
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("vault_onboarding_restore_backup"),
                shape = RoundedCornerShape(50),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Restore,
                    contentDescription = null,
                    tint = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.vault_backup_restore_button),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun VaultOnboardingStepCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier =
                    Modifier.size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun VaultOnboardingEmailScreen(
    initialEmail: String,
    onSaveAndContinue: (String) -> Unit,
    onSkip: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var email by rememberSaveable { mutableStateOf(initialEmail) }
    val trimmed = email.trim()
    val isValidFormat = trimmed.isEmpty() || Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()
    val canSave = trimmed.isNotEmpty() && Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding(),
    ) {
        SettingsTopBar(
            title = stringResource(R.string.vault_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "vault_onboarding_email_back",
        )

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    text = stringResource(R.string.vault_onboarding_step_2_label),
                    style =
                        MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Box(
                modifier =
                    Modifier.size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Email,
                    contentDescription = null,
                    tint = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.size(32.dp),
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = stringResource(R.string.vault_onboarding_email_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.vault_onboarding_email_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(24.dp))

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                singleLine = true,
                isError = !isValidFormat,
                placeholder = { Text(stringResource(R.string.vault_security_email_hint)) },
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions =
                    KeyboardActions(onDone = { if (canSave) onSaveAndContinue(trimmed) }),
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.betterTubeColors.accent,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    ),
                modifier = Modifier.fillMaxWidth().testTag("vault_onboarding_email_input"),
            )

            if (!isValidFormat) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.vault_security_email_invalid),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.Start),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrimaryButton(
                text = stringResource(R.string.vault_onboarding_save_continue),
                onClick = { onSaveAndContinue(trimmed) },
                enabled = canSave,
                testTag = "vault_onboarding_email_save",
            )
            TextButton(
                onClick = onSkip,
                modifier = Modifier.heightIn(min = 48.dp).testTag("vault_onboarding_email_skip"),
            ) {
                Text(
                    text = stringResource(R.string.vault_onboarding_skip),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
