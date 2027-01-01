package com.bettertube.app.ui.page.tools

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterPillChip
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.ExtendedFab
import com.bettertube.app.ui.components.FabOption
import com.bettertube.app.ui.components.InternalMediaViewerDialog
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.components.MediaViewerItem
import com.bettertube.app.ui.components.PaperclipCard
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.SecondaryPillButton
import com.bettertube.app.ui.components.SelectionCircle
import com.bettertube.app.ui.components.SettingsGroupCard
import com.bettertube.app.ui.components.SettingsGroupDivider
import com.bettertube.app.ui.components.SettingsRow
import com.bettertube.app.ui.components.ToggleRow
import com.bettertube.app.ui.components.VaultEmptyIllustration
import com.bettertube.app.ui.components.rememberMascotGazeController
import com.bettertube.app.ui.components.trackMascotGaze
import com.bettertube.app.ui.page.settings.SettingsTopBar
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.VaultEccMirrorStatus
import com.bettertube.app.util.VaultMediaStreaming
import com.bettertube.app.util.VaultSecurityState
import com.bettertube.app.util.VaultSecurityUtil
import java.io.File
import kotlinx.coroutines.launch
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
    val isPinProcessing by viewModel.isPinProcessing.collectAsStateWithLifecycle()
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
    val pendingEccMirrorRestore by viewModel.pendingEccMirrorRestore.collectAsStateWithLifecycle()
    val eccMirrorStatus by viewModel.eccMirrorStatus.collectAsStateWithLifecycle()
    val restorePinError by viewModel.restorePinError.collectAsStateWithLifecycle()
    val biometricAutoPromptConsumed by
        viewModel.biometricAutoPromptConsumed.collectAsStateWithLifecycle()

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

    val scanMirrorFolderLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree()
        ) { uri ->
            if (uri != null) {
                viewModel.scanEccMirrorFromTreeUri(uri)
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
                eccMirrorStatus = eccMirrorStatus,
                onNavigateBack = onNavigateBack,
                onGetStarted = viewModel::startOnboardingPinSetup,
                onRestoreEccMirror = viewModel::requestRestoreFromEccMirror,
                onScanMirrorFolder = { scanMirrorFolderLauncher.launch(null) },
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
            val processingText =
                stringResource(
                    if (stage == VaultStage.EnterPin) {
                        R.string.vault_unlocking_progress
                    } else {
                        R.string.vault_securing_progress
                    }
                )
            VaultPinScreen(
                prompt = promptText,
                enteredLength = enteredPin.length,
                errorMessage = pinError,
                isProcessing = isPinProcessing,
                processingLabel = processingText,
                showBiometricButton =
                    stage == VaultStage.EnterPin &&
                        securityState.biometricEnabled &&
                        biometricAvailable,
                onNavigateBack = {
                    if (!viewModel.cancelPinChangeOrCreation()) {
                        onNavigateBack()
                    }
                },
                onDigit = viewModel::onDigitPressed,
                onBackspace = viewModel::onBackspacePressed,
                onBiometricClick = ::triggerBiometric,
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
                eccMirrorStatus = eccMirrorStatus,
                onNavigateBack = viewModel::closeSecuritySettings,
                onTogglePassword = viewModel::togglePasswordEnabled,
                onChangePassword = viewModel::startChangePassword,
                onToggleBiometric = viewModel::setBiometricEnabled,
                onExportBackup = { exportBackupLauncher.launch("BetterTube_Vault.btvault") },
                onRestoreBackup = { restoreBackupLauncher.launch(arrayOf("*/*")) },
                onScanMirrorFolder = { scanMirrorFolderLauncher.launch(null) },
                onRestoreEccMirror = viewModel::requestRestoreFromEccMirror,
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
                    val matches =
                        base.filter {
                            it.info.videoTitle.contains(trimmed, ignoreCase = true) ||
                                it.qualityTag.contains(trimmed, ignoreCase = true)
                        }
                    matches.ifEmpty { base }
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

    if (pendingRestoreUri != null || pendingEccMirrorRestore) {
        RestoreBackupPinDialog(
            isBusy = backupBusy,
            errorMessage = restorePinError,
            onDismiss = viewModel::dismissRestoreDialog,
            onConfirm = viewModel::confirmRestoreWithPin,
        )
    }
}

@Composable
internal fun VaultMascotOrbitalHalo(
    active: Boolean,
    modifier: Modifier = Modifier,
    ringSize: androidx.compose.ui.unit.Dp = 148.dp,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.size(ringSize), contentAlignment = Alignment.Center) {
        if (active) {
            val accent = MaterialTheme.betterTubeColors.accent
            val subtle = MaterialTheme.betterTubeColors.borderSubtle.copy(alpha = 0.45f)
            val transition = rememberInfiniteTransition(label = "vault_mascot_halo")
            val rotationDeg by
                transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 1050, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart,
                        ),
                    label = "halo_rotation",
                )
            val pulseAlpha by
                transition.animateFloat(
                    initialValue = 0.45f,
                    targetValue = 0.95f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 700, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                    label = "halo_pulse",
                )
            Canvas(
                modifier =
                    Modifier.fillMaxSize().testTag("vault_mascot_processing_halo")
            ) {
                val strokePx = 3.dp.toPx()
                val inset = strokePx * 1.5f
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val arcTopLeft = Offset(inset, inset)
                drawArc(
                    color = subtle,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx),
                )
                drawArc(
                    color = accent.copy(alpha = pulseAlpha),
                    startAngle = rotationDeg,
                    sweepAngle = 108f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                drawArc(
                    color = accent.copy(alpha = pulseAlpha * 0.45f),
                    startAngle = rotationDeg + 180f,
                    sweepAngle = 52f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx * 0.8f, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

@Composable
private fun VaultPinScreen(
    prompt: String,
    enteredLength: Int,
    errorMessage: String?,
    isProcessing: Boolean,
    processingLabel: String,
    showBiometricButton: Boolean,
    onNavigateBack: () -> Unit,
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit,
    onBiometricClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val gazeController = rememberMascotGazeController(initialX = 0f, initialY = 0.25f)

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .trackMascotGaze(gazeController)
                .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SettingsTopBar(
            title = stringResource(R.string.vault_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "vault_pin_back_button",
            trailingContent = {
                if (showBiometricButton) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            enabled = !isProcessing,
                            modifier = Modifier.testTag("vault_pin_menu_button"),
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
                            containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.vault_use_biometric)) },
                                onClick = {
                                    menuExpanded = false
                                    onBiometricClick()
                                },
                                modifier = Modifier.testTag("vault_menu_biometric"),
                            )
                        }
                    }
                }
            },
        )

        Spacer(modifier = Modifier.weight(0.28f))

        VaultMascotOrbitalHalo(
            active = isProcessing,
            ringSize = 148.dp,
        ) {
            BetterTubeMascot(
                pose = MascotPose.EyesCovered,
                gazeX = gazeController.targetX,
                gazeY = (0.28f + enteredLength * 0.08f).coerceAtMost(0.75f),
                interactive = !isProcessing,
                playEntranceChoreography = true,
                reactionTrigger = enteredLength + (if (errorMessage != null) 100 else 0),
                isErrorState = errorMessage != null,
                contentDescription = stringResource(R.string.cd_vault_locked_badge),
                modifier = Modifier.size(130.dp).testTag("vault_pin_mascot"),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = prompt,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.testTag("vault_pin_dots"),
        ) {
            repeat(4) { index ->
                val filled = index < enteredLength || isProcessing
                Box(
                    modifier =
                        Modifier.size(14.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    errorMessage != null -> MaterialTheme.colorScheme.error
                                    filled -> MaterialTheme.betterTubeColors.accent
                                    else -> MaterialTheme.betterTubeColors.borderSubtle
                                }
                            )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(modifier = Modifier.heightIn(min = 22.dp), contentAlignment = Alignment.Center) {
            when {
                isProcessing -> {
                    Text(
                        text = processingLabel,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.betterTubeColors.accent,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("vault_pin_processing_label"),
                    )
                }
                !errorMessage.isNullOrBlank() -> {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(0.24f))

        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .widthIn(max = 360.dp)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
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
                            enabled = !isProcessing,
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
                                .heightIn(min = 58.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(enabled = !isProcessing, role = Role.Button, onClick = onBiometricClick)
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
                    Spacer(modifier = Modifier.weight(1f).height(58.dp))
                }

                KeypadDigitButton(
                    digit = 0,
                    enabled = !isProcessing,
                    onClick = { onDigit(0) },
                    modifier = Modifier.weight(1f),
                )

                Box(
                    modifier =
                        Modifier.weight(1f)
                            .heightIn(min = 58.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(enabled = !isProcessing, role = Role.Button, onClick = onBackspace)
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

        Spacer(modifier = Modifier.weight(0.62f))
    }
}

@Composable
private fun KeypadDigitButton(
    digit: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        tonalElevation = 0.dp,
        modifier = modifier.heightIn(min = 58.dp).testTag("vault_keypad_$digit"),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = digit.toString(),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium),
                color =
                    if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.betterTubeColors.disabledContent,
            )
        }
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
                        modifier = Modifier.testTag("vault_multiselect_close"),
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
                                .clip(CircleShape)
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
                            modifier = Modifier.testTag("vault_lock_now_button"),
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
                            modifier = Modifier.testTag("vault_multiselect_button"),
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
                            modifier = Modifier.testTag("vault_search_button"),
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
                                modifier = Modifier.testTag("vault_menu_button"),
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
                                containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                                border =
                                    BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                                shape = RoundedCornerShape(18.dp),
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(stringResource(R.string.vault_security_settings))
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Security,
                                            contentDescription = null,
                                            tint = MaterialTheme.betterTubeColors.accent,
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
                            .background(MaterialTheme.betterTubeColors.surfaceCard)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier.weight(1f).height(4.dp),
                        color = MaterialTheme.betterTubeColors.accent,
                        trackColor = MaterialTheme.betterTubeColors.borderSubtle,
                        strokeCap = StrokeCap.Round,
                    )
                    Text(
                        text = stringResource(R.string.vault_importing_files),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!isMultiSelectMode && isSearchExpanded) {
                VaultSearchField(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onClearOrClose = {
                        if (searchQuery.isNotEmpty()) onSearchQueryChange("") else onToggleSearch()
                    },
                )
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

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isMultiSelectMode,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("vault_category_pager"),
            ) { pageIndex ->
                val pageCategory = categories[pageIndex]
                val trimmedQuery = if (isSearchExpanded) searchQuery.trim() else ""
                val isQueryActive = trimmedQuery.isNotEmpty()
                val categoryEntries =
                    remember(allItems, pageCategory, isQueryActive, trimmedQuery) {
                        val byCat = allItems.filter { it.category == pageCategory }
                        if (!isQueryActive) {
                            byCat.map { it to false }
                        } else {
                            val (matches, nonMatches) =
                                byCat.partition {
                                    it.info.videoTitle.contains(trimmedQuery, ignoreCase = true) ||
                                        it.qualityTag.contains(trimmedQuery, ignoreCase = true)
                                }
                            matches.map { it to true } + nonMatches.map { it to false }
                        }
                    }

                if (categoryEntries.isEmpty()) {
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
                        contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
                    ) {
                        items(items = categoryEntries, key = { it.first.info.id }) { (item, isMatch) ->
                            val isSelected = item.info.id in selectedIds
                            VaultMediaRow(
                                item = item,
                                isMultiSelectMode = isMultiSelectMode,
                                isSelected = isSelected,
                                isSearchHighlighted = isQueryActive && isMatch,
                                isSearchDimmed = isQueryActive && !isMatch,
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
                Column(
                    modifier =
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background),
                ) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.betterTubeColors.borderSubtle,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = onDeleteSelected,
                            enabled = selectedIds.isNotEmpty(),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                                    contentColor = MaterialTheme.colorScheme.error,
                                    disabledContainerColor =
                                        MaterialTheme.betterTubeColors.surfaceCard,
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
    @Suppress("UNUSED_PARAMETER") counts: Map<MediaItemCategory, Int>,
    onSelectCategory: (MediaItemCategory) -> Unit,
) {
    val tabs =
        listOf(
            MediaItemCategory.Video to stringResource(R.string.vault_tab_video),
            MediaItemCategory.Music to stringResource(R.string.vault_tab_music),
            MediaItemCategory.Picture to stringResource(R.string.vault_tab_photo),
        )
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { (category, label) ->
            val isTabSelected = activeCategory == category
            BetterPillChip(
                label = label,
                selected = isTabSelected,
                onClick = { onSelectCategory(category) },
                useWhiteSelectedStyle = true,
                modifier =
                    Modifier.minimumInteractiveComponentSize()
                        .semantics {
                            selected = isTabSelected
                            role = Role.Tab
                        }
                        .testTag("vault_tab_${category.name.lowercase()}"),
            )
        }
    }
}

@Composable
private fun VaultSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClearOrClose: () -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BetterTubeMascot(
            pose = MascotPose.Peeking,
            contentDescription = stringResource(R.string.cd_mascot_hero),
            modifier =
                Modifier.offset(y = 6.dp)
                    .size(width = 92.dp, height = 44.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border = BorderStroke(1.5.dp, MaterialTheme.betterTubeColors.accent),
            tonalElevation = 0.dp,
        ) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = stringResource(R.string.cd_search_button),
                    tint =
                        if (isFocused || query.isNotBlank()) MaterialTheme.betterTubeColors.accent
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.vault_search_hint),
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
                        modifier =
                            Modifier.fillMaxWidth()
                                .onFocusChanged { isFocused = it.isFocused }
                                .testTag("vault_search_input"),
                    )
                }
                IconButton(
                    onClick = onClearOrClose,
                    modifier = Modifier.testTag("vault_search_clear"),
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
}

@Composable
private fun VaultMediaRow(
    item: VaultMediaItem,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    isSearchHighlighted: Boolean,
    isSearchDimmed: Boolean,
    onClick: () -> Unit,
    onUnlockClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    PaperclipCard(
        onClick = onClick,
        isSearchHighlighted = isSearchHighlighted || isSelected,
        isSearchDimmed = isSearchDimmed,
        showPaperclip =
            !isMultiSelectMode &&
                (item.category != MediaItemCategory.Picture || isSearchHighlighted),
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 5.dp)
                .testTag("vault_row_${item.info.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isMultiSelectMode) {
                SelectionCircle(selected = isSelected)
                Spacer(modifier = Modifier.width(12.dp))
            }

            val rowContext = LocalContext.current
            val vaultImageLoader =
                remember(rowContext) { VaultMediaStreaming.getVaultImageLoader(rowContext) }
            val thumbModel: Any? =
                item.info.thumbnailUrl.takeIf { it.isNotBlank() }?.let { raw ->
                    if (raw.startsWith("http")) raw else File(raw)
                }
                    ?: if (item.category == MediaItemCategory.Picture) {
                        File(item.info.videoPath)
                    } else null

            when (item.category) {
                MediaItemCategory.Video -> {
                    Box(
                        modifier =
                            Modifier.size(width = 76.dp, height = 54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.betterTubeColors.surfaceElevated),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (thumbModel != null) {
                            AsyncImage(
                                model = thumbModel,
                                imageLoader = vaultImageLoader,
                                contentDescription = stringResource(R.string.cd_video_thumbnail),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Box(
                            modifier =
                                Modifier.size(26.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.betterTubeColors.badgeOverlay),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_video_thumbnail),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                MediaItemCategory.Music -> {
                    Box(
                        modifier =
                            Modifier.size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.betterTubeColors.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = stringResource(R.string.cd_video_thumbnail),
                            tint = MaterialTheme.betterTubeColors.onAccent,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                MediaItemCategory.Picture -> {
                    Box(
                        modifier =
                            Modifier.size(54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.betterTubeColors.surfaceElevated),
                        contentAlignment = Alignment.Center,
                    ) {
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
                                imageVector = Icons.Outlined.Image,
                                contentDescription = stringResource(R.string.cd_video_thumbnail),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier =
                    Modifier.weight(1f)
                        .padding(end = if (isMultiSelectMode) 8.dp else 10.dp),
            ) {
                val titleText =
                    if (item.qualityTag.isNotBlank()) "${item.info.videoTitle} (${item.qualityTag})"
                    else item.info.videoTitle
                Text(
                    text = titleText,
                    style =
                        MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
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
                        text = metaParts.joinToString(" | "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.category == MediaItemCategory.Music) {
                    Spacer(modifier = Modifier.height(8.dp))
                    VaultAudioWaveformStrip(
                        seed = item.info.id,
                        modifier = Modifier.fillMaxWidth().height(14.dp),
                    )
                }
            }

            if (!isMultiSelectMode) {
                Box(modifier = Modifier.padding(top = 8.dp)) {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("vault_item_more_${item.info.id}"),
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
                        containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                        shape = RoundedCornerShape(18.dp),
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
                                Icon(
                                    imageVector = Icons.Outlined.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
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
}

@Composable
private fun VaultAudioWaveformStrip(
    seed: Int,
    modifier: Modifier = Modifier,
) {
    val barColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
    Canvas(modifier = modifier) {
        val barCount = 30
        val barWidth = 2.dp.toPx()
        val gap = ((size.width - barCount * barWidth) / (barCount - 1).coerceAtLeast(1)).coerceAtLeast(1.5.dp.toPx())
        for (i in 0 until barCount) {
            val hash = ((seed * 31 + i * 17) xor (i * 13)) and 0xFF
            val ratio = 0.25f + (hash / 255f) * 0.75f
            val h = size.height * ratio
            val top = (size.height - h) * 0.5f
            val x = i * (barWidth + gap)
            if (x + barWidth <= size.width) {
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x, top),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                )
            }
        }
    }
}

@Composable
private fun VaultSecuritySettingsScreen(
    securityState: VaultSecurityState,
    biometricAvailable: Boolean,
    backupBusy: Boolean,
    eccMirrorStatus: VaultEccMirrorStatus?,
    onNavigateBack: () -> Unit,
    onTogglePassword: (Boolean) -> Unit,
    onChangePassword: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onExportBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onScanMirrorFolder: () -> Unit,
    onRestoreEccMirror: () -> Unit,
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
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = MaterialTheme.betterTubeColors.accent,
                trackColor = MaterialTheme.betterTubeColors.borderSubtle,
                strokeCap = StrokeCap.Round,
            )
        }

        Column(
            modifier =
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsGroupCard {
                ToggleRow(
                    title = stringResource(R.string.vault_password_title),
                    subtitle = stringResource(R.string.vault_password_subtitle),
                    checked = securityState.passwordEnabled,
                    onCheckedChange = onTogglePassword,
                    testTag = "vault_password_toggle",
                )

                if (securityState.hasPin && securityState.passwordEnabled) {
                    SettingsGroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Password,
                        title = stringResource(R.string.vault_change_password),
                        iconTint = MaterialTheme.betterTubeColors.accent,
                        onClick = onChangePassword,
                        testTag = "vault_change_password_row",
                    )
                }

                SettingsGroupDivider()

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
            }

            SettingsGroupCard {
                if (securityState.hasPin) {
                    SettingsRow(
                        icon = Icons.Outlined.UploadFile,
                        title = stringResource(R.string.vault_backup_export_title),
                        iconTint = MaterialTheme.betterTubeColors.accent,
                        onClick = { if (!backupBusy) onExportBackup() },
                        testTag = "vault_backup_export_row",
                    )
                    SettingsGroupDivider()
                }

                SettingsRow(
                    icon = Icons.Outlined.Restore,
                    title = stringResource(R.string.vault_backup_restore_title),
                    iconTint = MaterialTheme.betterTubeColors.accent,
                    onClick = { if (!backupBusy) onRestoreBackup() },
                    testTag = "vault_backup_restore_row",
                )

                SettingsGroupDivider()

                SettingsRow(
                    icon = Icons.Outlined.Security,
                    title = stringResource(R.string.vault_ecc_mirror_scan_cta),
                    iconTint = MaterialTheme.betterTubeColors.accent,
                    onClick = { if (!backupBusy) onScanMirrorFolder() },
                    testTag = "vault_security_ecc_scan_row",
                )

                if (eccMirrorStatus?.hasMirror == true && eccMirrorStatus.itemCount > 0) {
                    SettingsGroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.LockOpen,
                        title = stringResource(R.string.vault_ecc_mirror_unlock_cta),
                        iconTint = MaterialTheme.betterTubeColors.accent,
                        onClick = { if (!backupBusy) onRestoreEccMirror() },
                        testTag = "vault_security_ecc_restore_row",
                    )
                }
            }
        }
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

    Dialog(onDismissRequest = { if (!isBusy) onDismiss() }) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.vault_backup_restore_dialog_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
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
                    shape = RoundedCornerShape(14.dp),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.betterTubeColors.accent,
                            unfocusedBorderColor = MaterialTheme.betterTubeColors.borderSubtle,
                            focusedContainerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                            unfocusedContainerColor = MaterialTheme.betterTubeColors.surfaceElevated,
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
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SecondaryPillButton(
                        text = stringResource(R.string.dialog_cancel),
                        onClick = onDismiss,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f),
                    )
                    PrimaryButton(
                        text = stringResource(R.string.vault_backup_restore_confirm),
                        onClick = { onConfirm(pin) },
                        enabled = valid && !isBusy,
                        testTag = "vault_restore_confirm_button",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultOnboardingIntroScreen(
    eccMirrorStatus: VaultEccMirrorStatus?,
    onNavigateBack: () -> Unit,
    onGetStarted: () -> Unit,
    onRestoreEccMirror: () -> Unit,
    onScanMirrorFolder: () -> Unit,
    onRestoreBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gazeController = rememberMascotGazeController(initialX = 0f, initialY = 0.2f)
    val mirrorItemCount = eccMirrorStatus?.takeIf { it.hasMirror && it.itemCount > 0 }?.itemCount
    val mirrorDetected = mirrorItemCount != null

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .trackMascotGaze(gazeController)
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
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (mirrorDetected) Arrangement.Top else Arrangement.Center,
        ) {
            BetterTubeMascot(
                pose = MascotPose.EyesCovered,
                gazeX = gazeController.targetX,
                gazeY = gazeController.targetY,
                interactive = true,
                playEntranceChoreography = true,
                contentDescription = stringResource(R.string.cd_vault_locked_badge),
                modifier = Modifier.size(if (mirrorDetected) 80.dp else 112.dp),
            )

            Spacer(modifier = Modifier.height(if (mirrorDetected) 8.dp else 14.dp))

            Text(
                text = stringResource(R.string.vault_onboarding_title),
                style =
                    if (mirrorDetected) MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    else MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.vault_onboarding_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(if (mirrorDetected) 14.dp else 20.dp))

            if (mirrorItemCount != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("vault_ecc_mirror_card"),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.accent),
                    tonalElevation = 0.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Security,
                                contentDescription = null,
                                tint = MaterialTheme.betterTubeColors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.vault_ecc_mirror_detected_title),
                                style =
                                    MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text =
                                stringResource(
                                    R.string.vault_ecc_mirror_detected_desc,
                                    mirrorItemCount,
                                ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        PrimaryButton(
                            text = stringResource(R.string.vault_ecc_mirror_unlock_cta),
                            onClick = onRestoreEccMirror,
                            leadingIcon = Icons.Outlined.LockOpen,
                            testTag = "vault_ecc_restore_button",
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            VaultOnboardingStepCard(
                icon = Icons.Outlined.Password,
                title = stringResource(R.string.vault_onboarding_pin_only_title),
                subtitle = stringResource(R.string.vault_onboarding_step_pin_desc),
            )

            Spacer(modifier = Modifier.height(12.dp))

            SecondaryPillButton(
                text = stringResource(R.string.vault_ecc_mirror_scan_cta),
                onClick = onScanMirrorFolder,
                leadingIcon = Icons.Outlined.Security,
                testTag = "vault_ecc_scan_folder_button",
            )

            Spacer(modifier = Modifier.height(4.dp))

            TextButton(
                onClick = onRestoreBackup,
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("vault_onboarding_restore_backup"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Restore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.vault_backup_restore_button),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            if (!mirrorDetected) {
                PrimaryButton(
                    text = stringResource(R.string.vault_onboarding_get_started),
                    onClick = onGetStarted,
                    testTag = "vault_onboarding_get_started",
                )
            } else {
                SecondaryPillButton(
                    text = stringResource(R.string.vault_onboarding_get_started),
                    onClick = onGetStarted,
                    testTag = "vault_onboarding_get_started",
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
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = CircleShape,
                color = MaterialTheme.betterTubeColors.surfaceElevated,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.betterTubeColors.accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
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
