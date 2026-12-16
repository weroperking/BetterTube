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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import com.bettertube.app.R
import com.bettertube.app.ui.components.GroupedCardSlice
import com.bettertube.app.ui.components.RadioRow
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.util.LocaleLanguageCodeMap
import com.bettertube.app.util.PreferenceUtil
import com.bettertube.app.util.getCurrentAppLocale
import com.bettertube.app.util.setLanguage
import com.bettertube.app.util.toDisplayName
import java.util.Locale

@Composable
fun LanguageSettingsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val supportedLocales = remember { LocaleLanguageCodeMap.keys.toList() }

    val initialSelected = remember(supportedLocales) {
        matchSupportedLocale(getCurrentAppLocale(), supportedLocales)
    }
    var selectedLocale by remember { mutableStateOf(initialSelected) }

    val suggestedLocales = remember(supportedLocales) {
        buildSuggestedLocales(supportedLocales)
    }

    val otherLocales = remember(supportedLocales, suggestedLocales) {
        val suggestedSet = suggestedLocales.filterNotNull().toSet()
        supportedLocales
            .filterNot { it in suggestedSet }
            .sortedBy { it.getDisplayName(it).lowercase() }
    }

    fun selectLocale(locale: Locale?) {
        selectedLocale = locale
        PreferenceUtil.saveLocalePreference(locale)
        setLanguage(locale)
    }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.settings_language),
            onNavigateBack = onNavigateBack,
            backTestTag = "language_back_button",
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize().weight(1f).testTag("language_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            itemsIndexed(
                items = suggestedLocales,
                key = { _, locale -> locale?.toLanguageTag() ?: "system_default" },
            ) { index, locale ->
                val tag = locale?.toLanguageTag() ?: "system"
                GroupedCardSlice(
                    isFirst = index == 0,
                    isLast = index == suggestedLocales.lastIndex,
                    headerLabel = if (index == 0) stringResource(R.string.language_suggested) else null,
                ) {
                    RadioRow(
                        title = locale.toDisplayName(),
                        selected = localesMatch(selectedLocale, locale),
                        onClick = { selectLocale(locale) },
                        testTag = "language_option_$tag",
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }

            itemsIndexed(
                items = otherLocales,
                key = { _, locale -> locale.toLanguageTag() },
            ) { index, locale ->
                GroupedCardSlice(
                    isFirst = index == 0,
                    isLast = index == otherLocales.lastIndex,
                    headerLabel = if (index == 0) stringResource(R.string.language_all) else null,
                ) {
                    RadioRow(
                        title = locale.toDisplayName(),
                        selected = localesMatch(selectedLocale, locale),
                        onClick = { selectLocale(locale) },
                        testTag = "language_option_${locale.toLanguageTag()}",
                    )
                }
            }
        }
    }
}

private fun buildSuggestedLocales(supported: List<Locale>): List<Locale?> {
    val result = mutableListOf<Locale?>(null)
    val deviceLocales = ConfigurationCompat.getLocales(Resources.getSystem().configuration)
    for (i in 0 until deviceLocales.size()) {
        val deviceLocale = deviceLocales[i] ?: continue
        val matched = matchSupportedLocale(deviceLocale, supported)
        if (matched != null && matched !in result) {
            result.add(matched)
        }
    }
    val extras =
        listOfNotNull(
            matchSupportedLocale(Locale("en", "US"), supported),
            matchSupportedLocale(Locale("ar"), supported),
            matchSupportedLocale(Locale("de"), supported),
        )
    extras.forEach { candidate ->
        if (candidate !in result && result.size < 5) {
            result.add(candidate)
        }
    }
    return result
}

private fun matchSupportedLocale(target: Locale?, supported: List<Locale>): Locale? {
    if (target == null) return null
    val tag = target.toLanguageTag()
    return supported.firstOrNull { it.toLanguageTag().equals(tag, ignoreCase = true) }
        ?: supported.firstOrNull {
            it.language.equals(target.language, ignoreCase = true) &&
                it.country.equals(target.country, ignoreCase = true)
        }
        ?: supported.firstOrNull { it.language.equals(target.language, ignoreCase = true) }
}

private fun localesMatch(a: Locale?, b: Locale?): Boolean {
    if (a == null && b == null) return true
    if (a == null || b == null) return false
    return a.toLanguageTag().equals(b.toLanguageTag(), ignoreCase = true) ||
        (a.language.equals(b.language, ignoreCase = true) &&
            a.country.equals(b.country, ignoreCase = true))
}

@Preview(showBackground = true)
@Composable
private fun LanguageSettingsScreenPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            LanguageSettingsScreen(onNavigateBack = {})
        }
    }
}
