package com.bettertube.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bettertube.app.download.DownloaderV2
import com.bettertube.app.ui.BetterTubeAppShell
import com.bettertube.app.ui.BottomTab
import com.bettertube.app.ui.common.LocalDarkTheme
import com.bettertube.app.ui.common.SettingsProvider
import com.bettertube.app.ui.theme.BetterTubeTheme
import org.koin.core.context.GlobalContext

class MainActivity : AppCompatActivity() {

    private var requestedTabName by mutableStateOf<String?>(null)
    private var requestedUrl by mutableStateOf<String?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestedTabName = intent?.getStringExtra(EXTRA_OPEN_TAB)
        requestedUrl = intent?.getStringExtra(EXTRA_OPEN_URL)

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
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN_TAB)?.let { tabName ->
            requestedTabName = tabName
        }
        intent.getStringExtra(EXTRA_OPEN_URL)?.let { openUrl ->
            requestedUrl = openUrl
        }
    }

    override fun onResume() {
        super.onResume()
        GlobalContext.getOrNull()?.get<DownloaderV2>()?.resumeQueuedTasks()
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_OPEN_URL = "extra_open_url"
    }
}
