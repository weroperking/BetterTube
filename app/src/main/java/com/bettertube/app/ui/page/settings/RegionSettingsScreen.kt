package com.bettertube.app.ui.page.settings

import android.content.res.Resources
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bettertube.app.R
import com.bettertube.app.ui.components.GroupedCardSlice
import com.bettertube.app.ui.components.RadioRow
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.ContentRegionOption
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.RegionCatalog
import com.bettertube.app.util.regionPreferenceDisplayName
import java.util.Locale

@Composable
fun RegionSettingsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appSettings by PreferenceUtil.AppSettingsStateFlow.collectAsStateWithLifecycle()
    val selectedCode = appSettings.contentRegion

    val suggestedCodes = remember {
        buildSuggestedRegionCodes()
    }

    val otherRegions = remember(suggestedCodes) {
        val suggestedSet = suggestedCodes.filter { it.isNotEmpty() }.toSet()
        RegionCatalog.supportedRegions
            .filterNot { it.code in suggestedSet }
            .sortedBy { RegionCatalog.displayNameForCode(it.code).lowercase(Locale.US) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.settings_region),
            onNavigateBack = onNavigateBack,
            backTestTag = "region_back_button",
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize().weight(1f).testTag("region_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            itemsIndexed(
                items = suggestedCodes,
                key = { _, code -> code.ifEmpty { "auto_system" } },
            ) { index, code ->
                val tagSuffix = code.ifEmpty { "auto" }.lowercase(Locale.US)
                GroupedCardSlice(
                    isFirst = index == 0,
                    isLast = index == suggestedCodes.lastIndex,
                    headerLabel = if (index == 0) stringResource(R.string.region_suggested) else null,
                ) {
                    RadioRow(
                        title = regionPreferenceDisplayName(code),
                        selected = selectedCode.equals(code, ignoreCase = true),
                        onClick = { PreferenceUtil.modifyContentRegion(code) },
                        testTag = "region_option_$tagSuffix",
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }

            itemsIndexed(
                items = otherRegions,
                key = { _, region -> region.code },
            ) { index, region: ContentRegionOption ->
                GroupedCardSlice(
                    isFirst = index == 0,
                    isLast = index == otherRegions.lastIndex,
                    headerLabel = if (index == 0) stringResource(R.string.region_all) else null,
                ) {
                    RadioRow(
                        title = regionPreferenceDisplayName(region.code),
                        selected = selectedCode.equals(region.code, ignoreCase = true),
                        onClick = { PreferenceUtil.modifyContentRegion(region.code) },
                        testTag = "region_option_${region.code.lowercase(Locale.US)}",
                    )
                }
            }
        }
    }
}

private fun buildSuggestedRegionCodes(): List<String> {
    val result = mutableListOf("")
    val deviceLocales = ConfigurationCompat.getLocales(Resources.getSystem().configuration)
    for (i in 0 until deviceLocales.size()) {
        val country = deviceLocales[i]?.country?.trim()?.uppercase(Locale.US).orEmpty()
        if (country.length == 2 && RegionCatalog.findByCode(country) != null && country !in result) {
            result.add(country)
        }
    }
    listOf("US", "GB", "EG", "DE", "JP", "IN").forEach { candidate ->
        if (candidate !in result && result.size < 6) {
            result.add(candidate)
        }
    }
    return result
}

@Preview(showBackground = true)
@Composable
private fun RegionSettingsScreenPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            RegionSettingsScreen(onNavigateBack = {})
        }
    }
}
