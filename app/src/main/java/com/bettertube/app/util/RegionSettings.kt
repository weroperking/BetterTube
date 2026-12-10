package com.bettertube.app.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bettertube.app.R
import java.util.Locale

data class ContentRegionOption(
    val code: String,
    val fallbackName: String,
)

object RegionCatalog {
    val supportedRegions: List<ContentRegionOption> =
        listOf(
            ContentRegionOption("AR", "Argentina"),
            ContentRegionOption("AU", "Australia"),
            ContentRegionOption("AT", "Austria"),
            ContentRegionOption("BE", "Belgium"),
            ContentRegionOption("BR", "Brazil"),
            ContentRegionOption("CA", "Canada"),
            ContentRegionOption("CL", "Chile"),
            ContentRegionOption("CO", "Colombia"),
            ContentRegionOption("CZ", "Czechia"),
            ContentRegionOption("DK", "Denmark"),
            ContentRegionOption("EG", "Egypt"),
            ContentRegionOption("FI", "Finland"),
            ContentRegionOption("FR", "France"),
            ContentRegionOption("DE", "Germany"),
            ContentRegionOption("GR", "Greece"),
            ContentRegionOption("HK", "Hong Kong"),
            ContentRegionOption("HU", "Hungary"),
            ContentRegionOption("IN", "India"),
            ContentRegionOption("ID", "Indonesia"),
            ContentRegionOption("IE", "Ireland"),
            ContentRegionOption("IT", "Italy"),
            ContentRegionOption("JP", "Japan"),
            ContentRegionOption("KE", "Kenya"),
            ContentRegionOption("KW", "Kuwait"),
            ContentRegionOption("MY", "Malaysia"),
            ContentRegionOption("MX", "Mexico"),
            ContentRegionOption("MA", "Morocco"),
            ContentRegionOption("NL", "Netherlands"),
            ContentRegionOption("NZ", "New Zealand"),
            ContentRegionOption("NG", "Nigeria"),
            ContentRegionOption("NO", "Norway"),
            ContentRegionOption("PK", "Pakistan"),
            ContentRegionOption("PE", "Peru"),
            ContentRegionOption("PH", "Philippines"),
            ContentRegionOption("PL", "Poland"),
            ContentRegionOption("PT", "Portugal"),
            ContentRegionOption("QA", "Qatar"),
            ContentRegionOption("RO", "Romania"),
            ContentRegionOption("SA", "Saudi Arabia"),
            ContentRegionOption("SG", "Singapore"),
            ContentRegionOption("ZA", "South Africa"),
            ContentRegionOption("KR", "South Korea"),
            ContentRegionOption("ES", "Spain"),
            ContentRegionOption("SE", "Sweden"),
            ContentRegionOption("CH", "Switzerland"),
            ContentRegionOption("TW", "Taiwan"),
            ContentRegionOption("TH", "Thailand"),
            ContentRegionOption("TR", "Türkiye"),
            ContentRegionOption("UA", "Ukraine"),
            ContentRegionOption("AE", "United Arab Emirates"),
            ContentRegionOption("GB", "United Kingdom"),
            ContentRegionOption("US", "United States"),
            ContentRegionOption("VN", "Vietnam"),
        )

    private val byCode: Map<String, ContentRegionOption> =
        supportedRegions.associateBy { it.code }

    fun displayNameForCode(regionCode: String): String {
        val normalized = regionCode.trim().uppercase(Locale.US)
        if (normalized.length != 2) return "United States"
        val fromLocale =
            runCatching { Locale("", normalized).getDisplayCountry(Locale.getDefault()) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() && !it.equals(normalized, ignoreCase = true) }
        return fromLocale ?: byCode[normalized]?.fallbackName ?: normalized
    }

    fun findByCode(regionCode: String): ContentRegionOption? {
        val normalized = regionCode.trim().uppercase(Locale.US)
        return byCode[normalized]
    }
}

@Composable
fun regionPreferenceDisplayName(savedRegionCode: String): String {
    val clean = savedRegionCode.trim().uppercase(Locale.US)
    return if (clean.isEmpty()) {
        stringResource(R.string.region_auto)
    } else {
        "${RegionCatalog.displayNameForCode(clean)} ($clean)"
    }
}
