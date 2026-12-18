package com.bettertube.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.bettertube.app.ui.BottomTab
import com.bettertube.app.ui.common.LocalDarkTheme
import com.bettertube.app.ui.common.SettingsProvider
import com.bettertube.app.ui.components.BetterDialog
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.page.tools.VaultMascotOrbitalHalo
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.VaultShareHelper
import com.bettertube.app.util.makeToast
import kotlinx.coroutines.launch

class VaultShareReceiverActivity : AppCompatActivity() {

    private sealed interface VaultShareUiState {
        data object Importing : VaultShareUiState

        data object ConfirmingMove : VaultShareUiState

        data class RemovalRequired(
            val lockedCount: Int,
            val primaryCategory: MediaItemCategory,
            val canRetrySystemDelete: Boolean,
        ) : VaultShareUiState

        data class Completed(
            val lockedCount: Int,
            val primaryCategory: MediaItemCategory,
        ) : VaultShareUiState
    }

    private var uiState by mutableStateOf<VaultShareUiState>(VaultShareUiState.Importing)
    private var importGeneration = 0
    private var activeImportResult: com.bettertube.app.util.VaultShareImportResult? = null

    private val deleteOriginalLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { activityResult ->
            val result = activeImportResult ?: return@registerForActivityResult
            if (activityResult.resultCode == RESULT_OK) {
                lifecycleScope.launch {
                    MediaLibraryActions.cleanupNonVaultedRecordsAfterOriginalRemoval(
                        paths = result.resolvedOriginalPaths,
                        uris = result.pendingDeleteUris,
                    )
                    if (result.unresolvedUris.isEmpty()) {
                        uiState =
                            VaultShareUiState.Completed(
                                lockedCount = result.lockedCount,
                                primaryCategory = result.primaryCategory,
                            )
                    } else {
                        uiState =
                            VaultShareUiState.RemovalRequired(
                                lockedCount = result.lockedCount,
                                primaryCategory = result.primaryCategory,
                                canRetrySystemDelete = false,
                            )
                    }
                }
            } else {
                uiState =
                    VaultShareUiState.RemovalRequired(
                        lockedCount = result.lockedCount,
                        primaryCategory = result.primaryCategory,
                        canRetrySystemDelete = result.pendingDeleteUris.isNotEmpty(),
                    )
            }
        }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        startImportFromIntent(intent)

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            SettingsProvider(windowWidthSizeClass = windowSizeClass.widthSizeClass) {
                BetterTubeTheme(darkTheme = LocalDarkTheme.current.isDarkTheme()) {
                    Box(
                        modifier =
                            Modifier.fillMaxSize()
                                .background(MaterialTheme.betterTubeColors.scrim),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (val current = uiState) {
                            VaultShareUiState.Importing,
                            VaultShareUiState.ConfirmingMove -> {
                                val progressLabel =
                                    stringResource(
                                        if (current is VaultShareUiState.ConfirmingMove) {
                                            R.string.vault_share_confirming_move
                                        } else {
                                            R.string.vault_importing_progress
                                        }
                                    )
                                Surface(
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .widthIn(max = 420.dp)
                                            .padding(horizontal = 24.dp)
                                            .testTag("vault_share_importing_dialog"),
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        VaultMascotOrbitalHalo(
                                            active = true,
                                            ringSize = 112.dp,
                                        ) {
                                            BetterTubeMascot(
                                                pose = MascotPose.EyesCovered,
                                                contentDescription = stringResource(R.string.cd_vault_locked_badge),
                                                modifier = Modifier.size(92.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(14.dp))
                                        Text(
                                            text = progressLabel,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }

                            is VaultShareUiState.RemovalRequired -> {
                                val bodyText =
                                    stringResource(
                                        if (current.canRetrySystemDelete) {
                                            R.string.vault_share_remove_original_body
                                        } else {
                                            R.string.vault_share_readonly_original_body
                                        }
                                    )
                                BetterDialog(
                                    title = stringResource(R.string.vault_share_remove_original_title),
                                    message = bodyText,
                                    icon = Icons.Outlined.Lock,
                                    primaryText =
                                        stringResource(
                                            if (current.canRetrySystemDelete) {
                                                R.string.vault_share_remove_original_cta
                                            } else {
                                                R.string.vault_share_keep_anyway_cta
                                            }
                                        ),
                                    secondaryText = stringResource(R.string.vault_share_cancel_revert_cta),
                                    onPrimaryClick = {
                                        if (current.canRetrySystemDelete) {
                                            launchPendingDeleteRequestOrFallback()
                                        } else {
                                            uiState =
                                                VaultShareUiState.Completed(
                                                    lockedCount = current.lockedCount,
                                                    primaryCategory = current.primaryCategory,
                                                )
                                        }
                                    },
                                    onSecondaryClick = { cancelMoveAndRollbackVaultCopy() },
                                    onDismissRequest = { cancelMoveAndRollbackVaultCopy() },
                                    headerContent = {
                                        BetterTubeMascot(
                                            pose = MascotPose.EyesCovered,
                                            contentDescription = stringResource(R.string.cd_vault_locked_badge),
                                            modifier = Modifier.size(96.dp),
                                        )
                                    },
                                    modifier = Modifier.widthIn(max = 420.dp),
                                )
                            }

                            is VaultShareUiState.Completed -> {
                                val message =
                                    resources.getQuantityString(
                                        R.plurals.vault_share_locked_message,
                                        current.lockedCount,
                                        current.lockedCount,
                                    )
                                BetterDialog(
                                    title = stringResource(R.string.vault_share_locked_title),
                                    message = message,
                                    icon = Icons.Outlined.Lock,
                                    primaryText = stringResource(R.string.view_action),
                                    secondaryText = stringResource(R.string.not_now),
                                    onPrimaryClick = { openVaultInMainApp(current.primaryCategory) },
                                    onSecondaryClick = { finish() },
                                    onDismissRequest = { finish() },
                                    headerContent = {
                                        BetterTubeMascot(
                                            pose = MascotPose.EyesCovered,
                                            contentDescription = stringResource(R.string.cd_vault_locked_badge),
                                            modifier = Modifier.size(96.dp),
                                        )
                                    },
                                    modifier = Modifier.widthIn(max = 420.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        startImportFromIntent(intent)
    }

    private fun startImportFromIntent(incomingIntent: Intent?) {
        val uris = VaultShareHelper.extractSharedMediaUris(incomingIntent)
        if (uris.isEmpty()) {
            makeToast(R.string.vault_share_no_media)
            finish()
            return
        }

        val generation = ++importGeneration
        activeImportResult = null
        uiState = VaultShareUiState.Importing
        lifecycleScope.launch {
            val result = VaultShareHelper.importSharedMediaToVault(applicationContext, incomingIntent)
            if (generation != importGeneration || isFinishing || isDestroyed) return@launch
            if (result.lockedCount <= 0) {
                makeToast(R.string.vault_share_no_media)
                finish()
                return@launch
            }

            activeImportResult = result
            if (result.pendingDeleteUris.isNotEmpty()) {
                launchPendingDeleteRequestOrFallback()
            } else if (result.unresolvedUris.isEmpty()) {
                uiState =
                    VaultShareUiState.Completed(
                        lockedCount = result.lockedCount,
                        primaryCategory = result.primaryCategory,
                    )
            } else {
                uiState =
                    VaultShareUiState.RemovalRequired(
                        lockedCount = result.lockedCount,
                        primaryCategory = result.primaryCategory,
                        canRetrySystemDelete = false,
                    )
            }
        }
    }

    private fun launchPendingDeleteRequestOrFallback() {
        val result = activeImportResult ?: return
        val deleteSender =
            MediaLibraryActions.createMediaStoreDeleteIntentSender(
                applicationContext,
                result.pendingDeleteUris,
            )
        if (deleteSender != null) {
            uiState = VaultShareUiState.ConfirmingMove
            val launched =
                runCatching {
                    deleteOriginalLauncher.launch(IntentSenderRequest.Builder(deleteSender).build())
                    true
                }.getOrDefault(false)
            if (!launched) {
                uiState =
                    VaultShareUiState.RemovalRequired(
                        lockedCount = result.lockedCount,
                        primaryCategory = result.primaryCategory,
                        canRetrySystemDelete = false,
                    )
            }
        } else {
            uiState =
                VaultShareUiState.RemovalRequired(
                    lockedCount = result.lockedCount,
                    primaryCategory = result.primaryCategory,
                    canRetrySystemDelete = false,
                )
        }
    }

    private fun cancelMoveAndRollbackVaultCopy() {
        val result = activeImportResult
        lifecycleScope.launch {
            if (result != null && result.importedRecordIds.isNotEmpty()) {
                MediaLibraryActions.rollbackVaultImport(applicationContext, result.importedRecordIds)
            }
            makeToast(R.string.vault_share_reverted_toast)
            finish()
        }
    }

    private fun openVaultInMainApp(category: MediaItemCategory) {
        val launchIntent =
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_OPEN_TAB, BottomTab.Settings.name)
                putExtra(MainActivity.EXTRA_OPEN_VAULT, true)
                putExtra(MainActivity.EXTRA_VAULT_CATEGORY, category.name)
                flags =
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        startActivity(launchIntent)
        finish()
    }
}
