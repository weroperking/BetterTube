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

        data class Completed(
            val lockedCount: Int,
            val primaryCategory: MediaItemCategory,
        ) : VaultShareUiState
    }

    private var uiState by mutableStateOf<VaultShareUiState>(VaultShareUiState.Importing)
    private var importGeneration = 0

    private val deleteOriginalLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { _ ->
            // After user confirms or declines MediaStore original removal, completion card stays interactive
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
                            VaultShareUiState.Importing -> {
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
                                        BetterTubeMascot(
                                            pose = MascotPose.EyesCovered,
                                            contentDescription = stringResource(R.string.cd_vault_locked_badge),
                                            modifier = Modifier.size(92.dp),
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(24.dp),
                                                color = MaterialTheme.betterTubeColors.accent,
                                                strokeWidth = 3.dp,
                                            )
                                            Text(
                                                text = stringResource(R.string.vault_share_locking_progress),
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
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
        uiState = VaultShareUiState.Importing
        lifecycleScope.launch {
            val result = VaultShareHelper.importSharedMediaToVault(applicationContext, incomingIntent)
            if (generation != importGeneration || isFinishing || isDestroyed) return@launch
            if (result.lockedCount <= 0) {
                makeToast(R.string.vault_share_no_media)
                finish()
            } else {
                uiState =
                    VaultShareUiState.Completed(
                        lockedCount = result.lockedCount,
                        primaryCategory = result.primaryCategory,
                    )
                val deleteSender =
                    MediaLibraryActions.createMediaStoreDeleteIntentSender(
                        applicationContext,
                        result.pendingDeleteUris,
                    )
                if (deleteSender != null) {
                    runCatching {
                        deleteOriginalLauncher.launch(IntentSenderRequest.Builder(deleteSender).build())
                    }
                }
            }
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
