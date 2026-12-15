package com.bettertube.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bettertube.app.R
import com.bettertube.app.data.PlatformId
import com.bettertube.app.ui.theme.BetterTubeColors
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors

@Composable
fun BetterTubeWordmark(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.cd_brand_wordmark)
    Row(
        modifier = modifier.semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        BetterTubeBadge(modifier = Modifier.size(38.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text =
                buildAnnotatedString {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) {
                        append("Better")
                    }
                    withStyle(SpanStyle(color = MaterialTheme.betterTubeColors.accent)) {
                        append("Tube")
                    }
                },
            fontSize = 32.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.5).sp,
        )
    }
}

@Composable
fun BetterTubeBadge(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.betterTubeColors.accent
    val onAccent = MaterialTheme.betterTubeColors.onAccent
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = accent,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(w * 0.28f, h * 0.28f),
        )
        // Downward arrow shaft + arrowhead inside play silhouette
        val path =
            Path().apply {
                moveTo(w * 0.30f, h * 0.26f)
                lineTo(w * 0.78f, h * 0.50f)
                lineTo(w * 0.30f, h * 0.74f)
                close()
            }
        drawPath(path = path, color = onAccent)

        val arrowX = w * 0.46f
        drawLine(
            color = accent,
            start = Offset(arrowX, h * 0.38f),
            end = Offset(arrowX, h * 0.57f),
            strokeWidth = w * 0.085f,
            cap = StrokeCap.Round,
        )
        val chevron =
            Path().apply {
                moveTo(w * 0.38f, h * 0.51f)
                lineTo(arrowX, h * 0.60f)
                lineTo(w * 0.54f, h * 0.51f)
            }
        drawPath(
            path = chevron,
            color = accent,
            style = Stroke(width = w * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun SearchBackgroundMosaic(modifier: Modifier = Modifier) {
    val tileIds =
        listOf(
            PlatformId.Facebook,
            PlatformId.YouTube,
            PlatformId.TikTok,
            PlatformId.Instagram,
            PlatformId.TwitterX,
            PlatformId.SoundCloud,
            PlatformId.Pinterest,
            PlatformId.BlueSky,
            PlatformId.DailyMotion,
        )
    Box(modifier = modifier.fillMaxWidth().height(260.dp).alpha(0.09f)) {
        Column(
            modifier = Modifier.fillMaxSize().rotate(-16f),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            tileIds.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    row.forEach { platform ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(84.dp),
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                PlatformLogo(
                                    platformId = platform,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EditorialPlatformBackdrop(modifier: Modifier = Modifier) {
    val backgroundColor = MaterialTheme.colorScheme.background
    val tileSurfaceColor = MaterialTheme.colorScheme.surfaceVariant
    val tileBorderColor = MaterialTheme.colorScheme.outlineVariant
    val accentGlow = MaterialTheme.betterTubeColors.accent

    val rows =
        listOf(
            listOf(PlatformId.Facebook, PlatformId.YouTube, PlatformId.TikTok, PlatformId.Instagram),
            listOf(PlatformId.Twitch, PlatformId.SoundCloud, PlatformId.Vimeo, PlatformId.DailyMotion),
            listOf(PlatformId.Pinterest, PlatformId.Bandcamp, PlatformId.BlueSky, PlatformId.Kick),
        )

    Box(modifier = modifier.background(backgroundColor)) {
        // Subtle tilted tile mosaic anchored in the upper canvas
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(380.dp)
                    .align(Alignment.TopCenter)
                    .alpha(0.24f),
        ) {
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .padding(top = 18.dp, start = 24.dp)
                        .rotate(-18f),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                rows.forEachIndexed { rowIndex, rowPlatforms ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.padding(start = (rowIndex * 22).dp),
                    ) {
                        rowPlatforms.forEach { platform ->
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = tileSurfaceColor.copy(alpha = 0.86f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, tileBorderColor.copy(alpha = 0.45f)),
                                modifier = Modifier.size(76.dp),
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    PlatformLogo(
                                        platformId = platform,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Soft warm accent halo behind the brand and hero headline
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(280.dp)
                    .align(Alignment.TopStart)
                    .background(
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    accentGlow.copy(alpha = 0.11f),
                                    Color.Transparent,
                                ),
                            center = Offset(120f, 160f),
                            radius = 650f,
                        )
                    ),
        )

        // Smooth fade scrim into the solid editorial canvas below
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to backgroundColor.copy(alpha = 0.25f),
                            0.24f to backgroundColor.copy(alpha = 0.58f),
                            0.44f to backgroundColor.copy(alpha = 0.96f),
                            0.52f to backgroundColor,
                            1.0f to backgroundColor,
                        )
                    ),
        )
    }
}

@DrawableRes
fun platformIconRes(platformId: PlatformId): Int =
    when (platformId) {
        PlatformId.YouTube -> R.drawable.ic_platform_youtube
        PlatformId.Instagram -> R.drawable.ic_platform_instagram
        PlatformId.TikTok -> R.drawable.ic_platform_tiktok
        PlatformId.Facebook -> R.drawable.ic_platform_facebook
        PlatformId.Pinterest -> R.drawable.ic_platform_pinterest
        PlatformId.TwitterX -> R.drawable.ic_platform_twitterx
        PlatformId.Kwai -> R.drawable.ic_platform_kwai
        PlatformId.Threads -> R.drawable.ic_platform_threads
        PlatformId.SnapChat -> R.drawable.ic_platform_snapchat
        PlatformId.DailyMotion -> R.drawable.ic_platform_dailymotion
        PlatformId.SoundCloud -> R.drawable.ic_platform_soundcloud
        PlatformId.BlueSky -> R.drawable.ic_platform_bluesky
        PlatformId.OkRu -> R.drawable.ic_platform_okru
        PlatformId.Reddit -> R.drawable.ic_platform_reddit
        PlatformId.Vimeo -> R.drawable.ic_platform_vimeo
        PlatformId.Twitch -> R.drawable.ic_platform_twitch
        PlatformId.Castr -> R.drawable.ic_platform_castr
        PlatformId.Kick -> R.drawable.ic_platform_kick
        PlatformId.Rumble -> R.drawable.ic_platform_rumble
        PlatformId.Bilibili -> R.drawable.ic_platform_bilibili
        PlatformId.VK -> R.drawable.ic_platform_vk
        PlatformId.VKVideo -> R.drawable.ic_platform_vkvideo
        PlatformId.Streamable -> R.drawable.ic_platform_streamable
        PlatformId.Bandcamp -> R.drawable.ic_platform_bandcamp
        PlatformId.Mixcloud -> R.drawable.ic_platform_mixcloud
        PlatformId.Telegram -> R.drawable.ic_platform_telegram
        PlatformId.Tumblr -> R.drawable.ic_platform_tumblr
        PlatformId.Periscope -> R.drawable.ic_platform_periscope
    }

@Composable
fun PlatformLogo(
    platformId: PlatformId,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val isMonochrome =
        platformId == PlatformId.TwitterX || platformId == PlatformId.Threads
    val colorFilter =
        if (isMonochrome) ColorFilter.tint(MaterialTheme.colorScheme.onSurface) else null
    val isRasterRounded =
        platformId == PlatformId.Castr ||
            platformId == PlatformId.Kwai ||
            platformId == PlatformId.VKVideo ||
            platformId == PlatformId.Streamable
    Image(
        painter = painterResource(id = platformIconRes(platformId)),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        colorFilter = colorFilter,
        modifier =
            if (isRasterRounded) {
                modifier.clip(RoundedCornerShape(16.dp))
            } else {
                modifier
            },
    )
}

@Composable
fun HowToStepIllustration(
    step: Int,
    platformName: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp),
        shape = RoundedCornerShape(16.dp),
        color = BetterTubeColors.IllustrationCardLight,
    ) {
        when (step) {
            1 -> StepOneIllustration(platformName)
            2 -> StepTwoIllustration()
            else -> StepThreeIllustration()
        }
    }
}

@Composable
private fun StepOneIllustration(platformName: String) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BetterTubeColors.IllustrationCardInk.copy(alpha = 0.85f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(32.dp),
            )
            Box(
                modifier =
                    Modifier.align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(BetterTubeColors.IllustrationHighlightRing)
            )
        }
        Text(
            text = platformName,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = BetterTubeColors.IllustrationCardInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IllustrationChip(
                icon = Icons.Outlined.ThumbUp,
                label = stringResource(R.string.illust_like),
                highlighted = false,
            )
            IllustrationChip(
                icon = Icons.Filled.Share,
                label = stringResource(R.string.illust_share),
                highlighted = true,
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = BetterTubeColors.IllustrationCardInk,
            ) {
                Text(
                    text = stringResource(R.string.illust_follow),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun IllustrationChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color =
            if (highlighted) BetterTubeColors.Accent.copy(alpha = 0.25f)
            else BetterTubeColors.IllustrationCardInk.copy(alpha = 0.08f),
        border =
            if (highlighted) {
                androidx.compose.foundation.BorderStroke(
                    2.dp,
                    BetterTubeColors.IllustrationHighlightRing,
                )
            } else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = BetterTubeColors.IllustrationCardInk,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = BetterTubeColors.IllustrationCardInk,
            )
        }
    }
}

@Composable
private fun StepTwoIllustration() {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShareTargetDot(color = BetterTubeColors.LinkBlue, label = stringResource(R.string.illust_messages))
            ShareTargetDot(color = BetterTubeColors.ProgressBlue, label = stringResource(R.string.illust_chat))
            ShareTargetDot(color = BetterTubeColors.IllustrationCardMuted, label = stringResource(R.string.illust_mail))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    modifier = Modifier.size(44.dp),
                    shape = CircleShape,
                    color = BetterTubeColors.LinkBlue,
                    border =
                        androidx.compose.foundation.BorderStroke(
                            2.5.dp,
                            BetterTubeColors.IllustrationHighlightRing,
                        ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.MoreHoriz,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.illust_more),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = BetterTubeColors.IllustrationCardInk,
                )
            }
        }
    }
}

@Composable
private fun StepThreeIllustration() {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.illust_sharing),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = BetterTubeColors.IllustrationCardMuted,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShareTargetDot(color = BetterTubeColors.LinkBlue, label = stringResource(R.string.illust_nearby))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    color = BetterTubeColors.Accent,
                    border =
                        androidx.compose.foundation.BorderStroke(
                            2.5.dp,
                            BetterTubeColors.IllustrationHighlightRing,
                        ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            tint = BetterTubeColors.OnAccent,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = BetterTubeColors.IllustrationCardInk,
                )
            }
            ShareTargetDot(color = BetterTubeColors.BrandYouTube, label = stringResource(R.string.illust_browser))
            ShareTargetDot(color = BetterTubeColors.IllustrationCardMuted, label = stringResource(R.string.illust_copy))
        }
    }
}

@Composable
private fun ShareTargetDot(color: Color, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.85f))
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = BetterTubeColors.IllustrationCardMuted,
            maxLines = 1,
        )
    }
}

@Composable
fun VaultEmptyIllustration(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.betterTubeColors.accent
    val shieldBlue = MaterialTheme.betterTubeColors.progressBlue
    val onShield = Color.White
    val folderBack = accent.copy(alpha = 0.72f)
    Canvas(modifier = modifier.size(116.dp)) {
        val w = size.width
        val h = size.height

        // Folder back tab
        val tabPath =
            Path().apply {
                moveTo(w * 0.08f, h * 0.24f)
                quadraticTo(w * 0.08f, h * 0.16f, w * 0.16f, h * 0.16f)
                lineTo(w * 0.40f, h * 0.16f)
                lineTo(w * 0.48f, h * 0.26f)
                lineTo(w * 0.84f, h * 0.26f)
                quadraticTo(w * 0.92f, h * 0.26f, w * 0.92f, h * 0.34f)
                lineTo(w * 0.92f, h * 0.78f)
                quadraticTo(w * 0.92f, h * 0.86f, w * 0.84f, h * 0.86f)
                lineTo(w * 0.16f, h * 0.86f)
                quadraticTo(w * 0.08f, h * 0.86f, w * 0.08f, h * 0.78f)
                close()
            }
        drawPath(path = tabPath, color = folderBack)

        // Folder front body
        drawRoundRect(
            color = accent,
            topLeft = Offset(w * 0.08f, h * 0.31f),
            size = Size(w * 0.84f, h * 0.55f),
            cornerRadius = CornerRadius(w * 0.09f, w * 0.09f),
        )

        // Blue security shield in bottom-right
        val shield =
            Path().apply {
                moveTo(w * 0.67f, h * 0.46f)
                lineTo(w * 0.84f, h * 0.52f)
                lineTo(w * 0.84f, h * 0.66f)
                cubicTo(w * 0.84f, h * 0.78f, w * 0.74f, h * 0.85f, w * 0.67f, h * 0.88f)
                cubicTo(w * 0.60f, h * 0.85f, w * 0.50f, h * 0.78f, w * 0.50f, h * 0.66f)
                lineTo(w * 0.50f, h * 0.52f)
                close()
            }
        drawPath(path = shield, color = shieldBlue)

        // Tiny white padlock inside shield
        drawArc(
            color = onShield,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.61f, h * 0.57f),
            size = Size(w * 0.12f, h * 0.11f),
            style = Stroke(width = w * 0.025f, cap = StrokeCap.Round),
        )
        drawRoundRect(
            color = onShield,
            topLeft = Offset(w * 0.59f, h * 0.63f),
            size = Size(w * 0.16f, h * 0.12f),
            cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BetterTubeWordmarkPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BetterTubeWordmark()
                HowToStepIllustration(step = 1, platformName = "YouTube")
                HowToStepIllustration(step = 2, platformName = "YouTube")
                HowToStepIllustration(step = 3, platformName = "YouTube")
            }
        }
    }
}
