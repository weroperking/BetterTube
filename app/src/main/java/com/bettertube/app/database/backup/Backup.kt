package com.bettertube.app.database.backup

import com.bettertube.app.database.objects.CommandTemplate
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.database.objects.OptionShortcut
import kotlinx.serialization.Serializable

@Serializable
data class Backup(
    val templates: List<CommandTemplate>? = null,
    val shortcuts: List<OptionShortcut>? = null,
    val downloadHistory: List<DownloadedVideoInfo>? = null,
)
