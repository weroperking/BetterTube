package com.bettertube.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.bettertube.app.ui.common.LocalDarkTheme

object BetterTubeColors {
    // Core dark tokens (default)
    val BackgroundDark = Color(0xFF161616)
    val SurfaceDark = Color(0xFF1E1E1E)
    val SurfaceVariantDark = Color(0xFF262626)
    val OnSurfaceDark = Color.White
    val OnSurfaceVariantDark = Color(0xFF9E9E9E)
    val OutlineDark = Color(0xFF333333)
    val OutlineVariantDark = Color(0xFF2B2B2B)

    // Core light tokens (harmonized light mode)
    val BackgroundLight = Color(0xFFF7F7F7)
    val SurfaceLight = Color.White
    val SurfaceVariantLight = Color(0xFFEBEBEB)
    val OnSurfaceLight = Color(0xFF161616)
    val OnSurfaceVariantLight = Color(0xFF666666)
    val OutlineLight = Color(0xFFD6D6D6)
    val OutlineVariantLight = Color(0xFFE5E5E5)

    // Shared brand & semantic tokens
    val Accent = Color(0xFFFFCC1F)
    val OnAccent = Color.Black
    val ProgressBlue = Color(0xFF2F6FEB)
    val SuccessGreen = Color(0xFF22C55E)
    val WarningOrange = Color(0xFFFFA000)
    val LinkBlue = Color(0xFF3B82F6)
    val ErrorRed = Color(0xFFEF4444)
    val Scrim = Color(0xB8000000)
    val BadgeOverlay = Color(0xCC000000)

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
    val IllustrationCardLight = Color(0xFFF3F4F6)
    val IllustrationCardInk = Color(0xFF1F2937)
    val IllustrationCardMuted = Color(0xFF6B7280)
    val IllustrationHighlightRing = Color(0xFFFF5A36)

    // Search shortcut & playlist sync tokens
    val SiteYoutubeRed = Color(0xFFFF0000)
    val SiteInstagramStart = Color(0xFF833AB4)
    val SiteInstagramMid = Color(0xFFFD1D1D)
    val SiteInstagramEnd = Color(0xFFF77737)
    val SiteStatusGreen = Color(0xFF25D366)
    val SiteViewAllAmber = Color(0xFFFFB800)
    val MetroListPink = Color(0xFFFF4D6D)
    val MetroListMagenta = Color(0xFFD63384)
    val MetroListViolet = Color(0xFF8A2BE2)
    val MetroListPurple = Color(0xFF7209B7)
    val MetroListCyan = Color(0xFF4CC9F0)
    val MetroListTeal = Color(0xFF2EC4B6)
}

@Immutable
data class BetterTubeExtendedColors(
    val accent: Color,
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

private val DarkExtendedColors =
    BetterTubeExtendedColors(
        accent = BetterTubeColors.Accent,
        onAccent = BetterTubeColors.OnAccent,
        progressBlue = BetterTubeColors.ProgressBlue,
        successGreen = BetterTubeColors.SuccessGreen,
        warningOrange = BetterTubeColors.WarningOrange,
        link = BetterTubeColors.LinkBlue,
        divider = BetterTubeColors.OutlineVariantDark,
        scrim = BetterTubeColors.Scrim,
        badgeOverlay = BetterTubeColors.BadgeOverlay,
        badgeContent = Color.White,
        disabledContainer = BetterTubeColors.SurfaceVariantDark,
        disabledContent = BetterTubeColors.OnSurfaceVariantDark,
    )

private val LightExtendedColors =
    BetterTubeExtendedColors(
        accent = BetterTubeColors.Accent,
        onAccent = BetterTubeColors.OnAccent,
        progressBlue = BetterTubeColors.ProgressBlue,
        successGreen = BetterTubeColors.SuccessGreen,
        warningOrange = BetterTubeColors.WarningOrange,
        link = BetterTubeColors.LinkBlue,
        divider = BetterTubeColors.OutlineVariantLight,
        scrim = BetterTubeColors.Scrim,
        badgeOverlay = BetterTubeColors.BadgeOverlay,
        badgeContent = Color.White,
        disabledContainer = BetterTubeColors.SurfaceVariantLight,
        disabledContent = BetterTubeColors.OnSurfaceVariantLight,
    )

val LocalBetterTubeColors = staticCompositionLocalOf { DarkExtendedColors }

val MaterialTheme.betterTubeColors: BetterTubeExtendedColors
    @Composable
    @ReadOnlyComposable
    get() = LocalBetterTubeColors.current

private val DarkColorScheme =
    darkColorScheme(
        primary = BetterTubeColors.Accent,
        onPrimary = BetterTubeColors.OnAccent,
        primaryContainer = BetterTubeColors.Accent,
        onPrimaryContainer = BetterTubeColors.OnAccent,
        secondary = BetterTubeColors.ProgressBlue,
        onSecondary = Color.White,
        secondaryContainer = BetterTubeColors.SurfaceVariantDark,
        onSecondaryContainer = BetterTubeColors.OnSurfaceDark,
        tertiary = BetterTubeColors.WarningOrange,
        onTertiary = BetterTubeColors.OnAccent,
        background = BetterTubeColors.BackgroundDark,
        onBackground = BetterTubeColors.OnSurfaceDark,
        surface = BetterTubeColors.SurfaceDark,
        onSurface = BetterTubeColors.OnSurfaceDark,
        surfaceVariant = BetterTubeColors.SurfaceVariantDark,
        onSurfaceVariant = BetterTubeColors.OnSurfaceVariantDark,
        surfaceContainerLowest = BetterTubeColors.BackgroundDark,
        surfaceContainerLow = BetterTubeColors.SurfaceDark,
        surfaceContainer = BetterTubeColors.SurfaceDark,
        surfaceContainerHigh = BetterTubeColors.SurfaceVariantDark,
        surfaceContainerHighest = BetterTubeColors.OutlineDark,
        outline = BetterTubeColors.OutlineDark,
        outlineVariant = BetterTubeColors.OutlineVariantDark,
        error = BetterTubeColors.ErrorRed,
        onError = Color.White,
        scrim = BetterTubeColors.Scrim,
    )

private val LightColorScheme =
    lightColorScheme(
        primary = BetterTubeColors.Accent,
        onPrimary = BetterTubeColors.OnAccent,
        primaryContainer = BetterTubeColors.Accent,
        onPrimaryContainer = BetterTubeColors.OnAccent,
        secondary = BetterTubeColors.ProgressBlue,
        onSecondary = Color.White,
        secondaryContainer = BetterTubeColors.SurfaceVariantLight,
        onSecondaryContainer = BetterTubeColors.OnSurfaceLight,
        tertiary = BetterTubeColors.WarningOrange,
        onTertiary = BetterTubeColors.OnAccent,
        background = BetterTubeColors.BackgroundLight,
        onBackground = BetterTubeColors.OnSurfaceLight,
        surface = BetterTubeColors.SurfaceLight,
        onSurface = BetterTubeColors.OnSurfaceLight,
        surfaceVariant = BetterTubeColors.SurfaceVariantLight,
        onSurfaceVariant = BetterTubeColors.OnSurfaceVariantLight,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = BetterTubeColors.BackgroundLight,
        surfaceContainer = BetterTubeColors.SurfaceLight,
        surfaceContainerHigh = BetterTubeColors.SurfaceVariantLight,
        surfaceContainerHighest = BetterTubeColors.OutlineLight,
        outline = BetterTubeColors.OutlineLight,
        outlineVariant = BetterTubeColors.OutlineVariantLight,
        error = BetterTubeColors.ErrorRed,
        onError = Color.White,
        scrim = BetterTubeColors.Scrim,
    )

val BetterTubeTypography =
    Typography(
        headlineMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 30.sp,
            ),
        headlineSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
            ),
        titleLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                lineHeight = 24.sp,
            ),
        titleMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            ),
        titleSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
        bodySmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            ),
        labelLarge =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
            ),
        labelMedium =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            ),
        labelSmall =
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 14.sp,
            ),
    )

val BetterTubeShapes =
    Shapes(
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(24.dp),
    )

@Composable
fun BetterTubeTheme(
    darkTheme: Boolean = LocalDarkTheme.current.isDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalBetterTubeColors provides extendedColors,
        LocalLayoutDirection provides LayoutDirection.Ltr,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BetterTubeTypography,
            shapes = BetterTubeShapes,
            content = content,
        )
    }
}
