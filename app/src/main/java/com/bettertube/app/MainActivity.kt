package com.bettertube.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bettertube.app.download.DownloaderV2
import com.bettertube.app.ui.BetterTubeAppShell
import com.bettertube.app.ui.BottomTab
import com.bettertube.app.ui.common.LocalDarkTheme
import com.bettertube.app.ui.common.SettingsProvider
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.telemetry.BetterTubeTelemetry
import org.koin.core.context.GlobalContext

class MainActivity : AppCompatActivity() {

    private var requestedTabName by mutableStateOf<String?>(null)
    private var requestedUrl by mutableStateOf<String?>(null)
    private var requestedVaultToken by mutableIntStateOf(0)
    private var requestedVaultCategory by mutableStateOf<MediaItemCategory?>(null)
    private var requestedOpenAudioPlayerToken by mutableIntStateOf(0)
    private var lastEntrySource: String = "launcher"

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyIncomingIntent(intent)

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val requestedTab = BottomTab.entries.find { it.name == requestedTabName }
            SettingsProvider(windowWidthSizeClass = windowSizeClass.widthSizeClass) {
                BetterTubeTheme(darkTheme = LocalDarkTheme.current.isDarkTheme()) {
                    BetterTubeAppShell(
                        requestedTab = requestedTab,
                        onRequestedTabConsumed = { requestedTabName = null },
                        requestedUrl = requestedUrl,
                        onRequestedUrlConsumed = { requestedUrl = null },
                        requestedVaultToken = requestedVaultToken,
                        requestedVaultCategory = requestedVaultCategory,
                        onRequestedVaultConsumed = {
                            requestedVaultToken = 0
                            requestedVaultCategory = null
                        },
                        requestedOpenAudioPlayerToken = requestedOpenAudioPlayerToken,
                        onRequestedOpenAudioPlayerConsumed = { requestedOpenAudioPlayerToken = 0 },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIncomingIntent(intent)
    }

    private fun applyIncomingIntent(incomingIntent: Intent?) {
        if (incomingIntent == null) return
        val openVault = incomingIntent.getBooleanExtra(EXTRA_OPEN_VAULT, false)
        val openAudioPlayer = incomingIntent.getBooleanExtra(EXTRA_OPEN_AUDIO_PLAYER, false)
        val vaultCategory =
            incomingIntent.getStringExtra(EXTRA_VAULT_CATEGORY)?.let { raw ->
                MediaItemCategory.entries.find { it.name == raw }
            }
        val openTab = incomingIntent.getStringExtra(EXTRA_OPEN_TAB)
        val openUrl = incomingIntent.getStringExtra(EXTRA_OPEN_URL)

        if (openAudioPlayer) {
            lastEntrySource = "notification"
            requestedOpenAudioPlayerToken += 1
            incomingIntent.removeExtra(EXTRA_OPEN_AUDIO_PLAYER)
        }

        if (openVault) {
            lastEntrySource = "shortcut"
            requestedTabName = BottomTab.Settings.name
            requestedVaultCategory = vaultCategory
            requestedVaultToken += 1
            incomingIntent.removeExtra(EXTRA_OPEN_VAULT)
            incomingIntent.removeExtra(EXTRA_VAULT_CATEGORY)
        } else if (openTab != null) {
            lastEntrySource = "notification"
            requestedTabName = openTab
            incomingIntent.removeExtra(EXTRA_OPEN_TAB)
        }

        if (openUrl != null) {
            lastEntrySource = "share_intent"
            requestedUrl = openUrl
            incomingIntent.removeExtra(EXTRA_OPEN_URL)
        }
    }

    override fun onResume() {
        super.onResume()
        BetterTubeTelemetry.onAppForegrounded(lastEntrySource)
        lastEntrySource = "launcher"
        GlobalContext.getOrNull()?.get<DownloaderV2>()?.resumeQueuedTasks()
    }

    override fun onStop() {
        super.onStop()
        BetterTubeTelemetry.onAppBackgrounded()
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_OPEN_URL = "extra_open_url"
        const val EXTRA_OPEN_VAULT = "extra_open_vault"
        const val EXTRA_VAULT_CATEGORY = "extra_vault_category"
        const val EXTRA_OPEN_AUDIO_PLAYER = "extra_open_audio_player"
    }
}
