package com.bettertube.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.bettertube.app.R

val PlusJakartaSansFamily =
    FontFamily(
        Font(R.font.plus_jakarta_sans, FontWeight.Normal),
        Font(R.font.plus_jakarta_sans, FontWeight.Medium),
        Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
        Font(R.font.plus_jakarta_sans, FontWeight.Bold),
        Font(R.font.plus_jakarta_sans, FontWeight.ExtraBold),
    )

val CaveatHandwritingFamily =
    FontFamily(
        Font(R.font.caveat, FontWeight.Normal),
        Font(R.font.caveat, FontWeight.Medium),
        Font(R.font.caveat, FontWeight.Bold),
    )

object BetterTubeColors {
    // Pure OLED Dark Design Identity tokens
    val CanvasBlack = Color(0xFF000000)
    val SurfaceCard = Color(0xFF161618)
    val SurfaceElevated = Color(0xFF1E1E22)
    val BorderSubtle = Color(0xFF262629)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextMuted = Color(0xFF8E8E93)

    // Backwards-compatible aliases pointing to OLED tokens
    val BackgroundDark = CanvasBlack
    val SurfaceDark = SurfaceCard
    val SurfaceVariantDark = SurfaceElevated
    val OnSurfaceDark = TextPrimary
    val OnSurfaceVariantDark = TextMuted
    val OutlineDark = BorderSubtle
    val OutlineVariantDark = BorderSubtle

    val BackgroundLight = CanvasBlack
    val SurfaceLight = SurfaceCard
    val SurfaceVariantLight = SurfaceElevated
    val OnSurfaceLight = TextPrimary
    val OnSurfaceVariantLight = TextMuted
    val OutlineLight = BorderSubtle
    val OutlineVariantLight = BorderSubtle

    // Shared brand & semantic tokens
    val Accent = Color(0xFFFF5A00)
    val AccentSecondary = Color(0xFFF5A623)
    val OnAccent = Color.White
    val MascotEyeWhite = Color(0xFFFFFFFF)
    val MascotPupilBlack = Color(0xFF0B0B0D)
    val ProgressBlue = Color(0xFFFF5A00)
    val SuccessGreen = Color(0xFF22C55E)
    val WarningOrange = Color(0xFFF5A623)
    val LinkBlue = Color(0xFFFF7A33)
    val ErrorRed = Color(0xFFFF453A)
    val Scrim = Color(0xCC000000)
    val BadgeOverlay = Color(0xD9000000)

    // Platform mark & illustration tokens (centralized here)
    val BrandYouTube = Color(0xFFFF0033)
    val BrandInstagramStart = Color(0xFFF58529)
    val BrandInstagramMid = Color(0xFFDD2A7B)
    val BrandInstagramEnd = Color(0xFF8134AF)
    val BrandTikTokCyan = Color(0xFF25F4EE)
    val BrandTikTokPink = Color(0xFFFE2C55)
    val BrandFacebook = Color(0xFF1877F2)
    val BrandPinterest = Color(0xFFE60023)
    val BrandTwitterX = Color(0xFFE5E5E5)
    val BrandKwai = Color(0xFFFF6B00)
    val BrandThreads = Color(0xFFDCDCDC)
    val BrandSnapchat = Color(0xFFFFFC00)
    val BrandDailyMotionStart = Color(0xFFEC4899)
    val BrandDailyMotionEnd = Color(0xFF9333EA)
    val BrandSoundCloud = Color(0xFFFF5500)
    val BrandBlueSky = Color(0xFF1185FE)
    val BrandOkRu = Color(0xFFEE8208)
    val BrandReddit = Color(0xFFFF4500)
    val BrandVimeo = Color(0xFF1AB7EA)
    val BrandTwitch = Color(0xFF9146FF)
    val BrandCastr = Color(0xFF6366F1)
    val BrandKick = Color(0xFF53FC18)
    val BrandRumble = Color(0xFF85C742)
    val BrandBilibili = Color(0xFF00AEEC)
    val BrandVk = Color(0xFF0077FF)
    val BrandVkVideo = Color(0xFFFF3347)
    val BrandStreamable = Color(0xFF0F90FA)
    val BrandBandcamp = Color(0xFF1DA0C3)
    val BrandMixcloud = Color(0xFF5000FF)
    val BrandTelegram = Color(0xFF26A5E4)
    val BrandTumblr = Color(0xFF36465D)
    val BrandPeriscope = Color(0xFF40A4C4)
    val IllustrationCardLight = Color(0xFF1E1E22)
    val IllustrationCardInk = Color(0xFFFFFFFF)
    val IllustrationCardMuted = Color(0xFF8E8E93)
    val IllustrationHighlightRing = Color(0xFFFF5A00)

    // Search shortcut & playlist sync tokens
    val SiteYoutubeRed = Color(0xFFFF0000)
    val SiteInstagramStart = Color(0xFF833AB4)
    val SiteInstagramMid = Color(0xFFFD1D1D)
    val SiteInstagramEnd = Color(0xFFF77737)
    val SiteStatusGreen = Color(0xFF25D366)
    val SiteViewAllAmber = Color(0xFFFF5A00)
    val MetroListPink = Color(0xFFFF4D6D)
    val MetroListMagenta = Color(0xFFD63384)
    val MetroListViolet = Color(0xFF8A2BE2)
    val MetroListPurple = Color(0xFF7209B7)
    val MetroListCyan = Color(0xFF4CC9F0)
    val MetroListTeal = Color(0xFF2EC4B6)
}

@Immutable
data class BetterTubeExtendedColors(
    val canvas: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val borderSubtle: Color,
    val accent: Color,
    val secondaryAccent: Color,
    val onAccent: Color,
    val progressBlue: Color,
    val successGreen: Color,
    val warningOrange: Color,
    val link: Color,
    val divider: Color,
    val scrim: Color,
    val badgeOverlay: Color,
    val badgeContent: Color,
    val disabledContainer: Color,
    val disabledContent: Color,
)

private val OledExtendedColors =
    BetterTubeExtendedColors(
        canvas = BetterTubeColors.CanvasBlack,
        surfaceCard = BetterTubeColors.SurfaceCard,
        surfaceElevated = BetterTubeColors.SurfaceElevated,
        borderSubtle = BetterTubeColors.BorderSubtle,
        accent = BetterTubeColors.Accent,
        secondaryAccent = BetterTubeColors.AccentSecondary,
        onAccent = BetterTubeColors.OnAccent,
        progressBlue = BetterTubeColors.ProgressBlue,
        successGreen = BetterTubeColors.SuccessGreen,
        warningOrange = BetterTubeColors.WarningOrange,
        link = BetterTubeColors.LinkBlue,
        divider = BetterTubeColors.BorderSubtle,
        scrim = BetterTubeColors.Scrim,
        badgeOverlay = BetterTubeColors.BadgeOverlay,
        badgeContent = BetterTubeColors.TextPrimary,
        disabledContainer = BetterTubeColors.SurfaceElevated,
        disabledContent = BetterTubeColors.TextMuted,
    )

val LocalBetterTubeColors = staticCompositionLocalOf { OledExtendedColors }

val MaterialTheme.betterTubeColors: BetterTubeExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalBetterTubeColors.current

private val OledColorScheme =
    darkColorScheme(
        primary = BetterTubeColors.Accent,
        onPrimary = BetterTubeColors.OnAccent,
        primaryContainer = BetterTubeColors.Accent,
        onPrimaryContainer = BetterTubeColors.OnAccent,
        secondary = BetterTubeColors.AccentSecondary,
        onSecondary = Color.Black,
        secondaryContainer = BetterTubeColors.SurfaceElevated,
        onSecondaryContainer = BetterTubeColors.TextPrimary,
        tertiary = BetterTubeColors.AccentSecondary,
        onTertiary = Color.Black,
        background = BetterTubeColors.CanvasBlack,
        onBackground = BetterTubeColors.TextPrimary,
        surface = BetterTubeColors.SurfaceCard,
        onSurface = BetterTubeColors.TextPrimary,
        surfaceVariant = BetterTubeColors.SurfaceElevated,
        onSurfaceVariant = BetterTubeColors.TextMuted,
        surfaceContainerLowest = BetterTubeColors.CanvasBlack,
        surfaceContainerLow = BetterTubeColors.SurfaceCard,
        surfaceContainer = BetterTubeColors.SurfaceCard,
        surfaceContainerHigh = BetterTubeColors.SurfaceElevated,
        surfaceContainerHighest = BetterTubeColors.BorderSubtle,
        outline = BetterTubeColors.BorderSubtle,
        outlineVariant = BetterTubeColors.BorderSubtle,
        error = BetterTubeColors.ErrorRed,
        onError = Color.White,
        scrim = BetterTubeColors.Scrim,
    )

val BetterTubeTypography =
    Typography(
        displaySmall =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                letterSpacing = (-0.5).sp,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.25).sp,
            ),
        headlineSmall =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                lineHeight = 23.sp,
                letterSpacing = (-0.2).sp,
            ),
        titleLarge =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            ),
        titleMedium =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                lineHeight = 20.sp,
            ),
        titleSmall =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 19.sp,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
            ),
        bodySmall =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            ),
        labelLarge =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
            ),
        labelMedium =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            ),
        labelSmall =
            TextStyle(
                fontFamily = PlusJakartaSansFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 10.sp,
                lineHeight = 13.sp,
            ),
    )

object BetterTubeHandwriting {
    val Subtitle =
        TextStyle(
            fontFamily = CaveatHandwritingFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 22.sp,
            lineHeight = 26.sp,
        )
    val Annotation =
        TextStyle(
            fontFamily = CaveatHandwritingFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 18.sp,
            lineHeight = 22.sp,
        )
}

val BetterTubeShapes =
    Shapes(
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(24.dp),
    )

@Suppress("UNUSED_PARAMETER")
@Composable
fun BetterTubeTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    CompositionLocalProvider(
        LocalBetterTubeColors provides OledExtendedColors,
        LocalLayoutDirection provides LayoutDirection.Ltr,
    ) {
        MaterialTheme(
            colorScheme = OledColorScheme,
            typography = BetterTubeTypography,
            shapes = BetterTubeShapes,
            content = content,
        )
    }
}
