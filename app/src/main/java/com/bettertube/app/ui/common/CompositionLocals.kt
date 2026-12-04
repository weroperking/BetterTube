package com.bettertube.app.ui.common

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import com.bettertube.app.util.DarkThemePreference
import com.bettertube.app.util.PreferenceUtil

val LocalDarkTheme = compositionLocalOf { DarkThemePreference() }
val LocalWindowWidthState = staticCompositionLocalOf { WindowWidthSizeClass.Compact }

@Composable
fun SettingsProvider(windowWidthSizeClass: WindowWidthSizeClass, content: @Composable () -> Unit) {
    val settings = PreferenceUtil.AppSettingsStateFlow.collectAsState().value
    CompositionLocalProvider(
        LocalDarkTheme provides settings.darkTheme,
        LocalWindowWidthState provides windowWidthSizeClass,
        content = content,
    )
}
