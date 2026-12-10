package com.bettertube.app.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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

@Composable
fun PlatformLogo(
    platformId: PlatformId,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        when (platformId) {
            PlatformId.YouTube -> {
                rotate(-10f) {
                    drawRoundRect(
                        color = BetterTubeColors.BrandYouTube,
                        topLeft = Offset(w * 0.08f, h * 0.20f),
                        size = Size(w * 0.84f, h * 0.60f),
                        cornerRadius = CornerRadius(w * 0.18f, h * 0.18f),
                        style = Stroke(width = stroke),
                    )
                    val play =
                        Path().apply {
                            moveTo(w * 0.42f, h * 0.36f)
                            lineTo(w * 0.65f, h * 0.50f)
                            lineTo(w * 0.42f, h * 0.64f)
                            close()
                        }
                    drawPath(play, color = BetterTubeColors.BrandYouTube)
                }
            }

            PlatformId.Instagram -> {
                val brush =
                    Brush.linearGradient(
                        listOf(
                            BetterTubeColors.BrandInstagramStart,
                            BetterTubeColors.BrandInstagramMid,
                            BetterTubeColors.BrandInstagramEnd,
                        )
                    )
                rotate(-12f) {
                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset(w * 0.12f, h * 0.12f),
                        size = Size(w * 0.76f, h * 0.76f),
                        cornerRadius = CornerRadius(w * 0.22f, h * 0.22f),
                        style = Stroke(width = stroke),
                    )
                    drawCircle(
                        brush = brush,
                        radius = w * 0.18f,
                        center = Offset(w * 0.50f, h * 0.50f),
                        style = Stroke(width = stroke * 0.9f),
                    )
                    drawCircle(
                        brush = brush,
                        radius = w * 0.045f,
                        center = Offset(w * 0.70f, h * 0.30f),
                    )
                }
            }

            PlatformId.TikTok -> {
                val noteCyan =
                    Path().apply {
                        moveTo(w * 0.56f, h * 0.18f)
                        lineTo(w * 0.56f, h * 0.66f)
                        moveTo(w * 0.56f, h * 0.22f)
                        quadraticTo(w * 0.64f, h * 0.36f, w * 0.78f, h * 0.38f)
                    }
                drawPath(
                    noteCyan,
                    color = BetterTubeColors.BrandTikTokCyan,
                    style = Stroke(width = stroke * 1.1f, cap = StrokeCap.Round),
                )
                drawArc(
                    color = BetterTubeColors.BrandTikTokCyan,
                    startAngle = 35f,
                    sweepAngle = 295f,
                    useCenter = false,
                    topLeft = Offset(w * 0.24f, h * 0.50f),
                    size = Size(w * 0.32f, h * 0.32f),
                    style = Stroke(width = stroke * 1.1f, cap = StrokeCap.Round),
                )
                val notePink =
                    Path().apply {
                        moveTo(w * 0.60f, h * 0.21f)
                        lineTo(w * 0.60f, h * 0.69f)
                        moveTo(w * 0.60f, h * 0.25f)
                        quadraticTo(w * 0.68f, h * 0.39f, w * 0.81f, h * 0.41f)
                    }
                drawPath(
                    notePink,
                    color = BetterTubeColors.BrandTikTokPink,
                    style = Stroke(width = stroke * 1.1f, cap = StrokeCap.Round),
                )
                drawArc(
                    color = BetterTubeColors.BrandTikTokPink,
                    startAngle = 35f,
                    sweepAngle = 295f,
                    useCenter = false,
                    topLeft = Offset(w * 0.28f, h * 0.53f),
                    size = Size(w * 0.32f, h * 0.32f),
                    style = Stroke(width = stroke * 1.1f, cap = StrokeCap.Round),
                )
            }

            PlatformId.Facebook -> {
                rotate(-10f) {
                    drawRoundRect(
                        color = BetterTubeColors.BrandFacebook,
                        topLeft = Offset(w * 0.14f, h * 0.14f),
                        size = Size(w * 0.72f, h * 0.72f),
                        cornerRadius = CornerRadius(w * 0.18f, h * 0.18f),
                        style = Stroke(width = stroke),
                    )
                    val fPath =
                        Path().apply {
                            moveTo(w * 0.56f, h * 0.84f)
                            lineTo(w * 0.56f, h * 0.44f)
                            quadraticTo(w * 0.56f, h * 0.30f, w * 0.70f, h * 0.30f)
                            moveTo(w * 0.42f, h * 0.54f)
                            lineTo(w * 0.68f, h * 0.54f)
                        }
                    drawPath(
                        fPath,
                        color = BetterTubeColors.BrandFacebook,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }

            PlatformId.Pinterest -> {
                drawCircle(
                    color = BetterTubeColors.BrandPinterest,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke),
                )
                val pPath =
                    Path().apply {
                        moveTo(w * 0.46f, h * 0.84f)
                        lineTo(w * 0.52f, h * 0.38f)
                        moveTo(w * 0.40f, h * 0.56f)
                        cubicTo(w * 0.32f, h * 0.36f, w * 0.68f, h * 0.28f, w * 0.68f, h * 0.48f)
                        cubicTo(w * 0.68f, h * 0.64f, w * 0.50f, h * 0.64f, w * 0.48f, h * 0.58f)
                    }
                drawPath(
                    pPath,
                    color = BetterTubeColors.BrandPinterest,
                    style = Stroke(width = stroke * 0.9f, cap = StrokeCap.Round),
                )
            }

            PlatformId.TwitterX -> {
                drawCircle(
                    color = BetterTubeColors.BrandTwitterX,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke * 0.8f),
                )
                drawLine(
                    color = BetterTubeColors.BrandTwitterX,
                    start = Offset(w * 0.33f, h * 0.33f),
                    end = Offset(w * 0.67f, h * 0.67f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = BetterTubeColors.BrandTwitterX,
                    start = Offset(w * 0.67f, h * 0.33f),
                    end = Offset(w * 0.33f, h * 0.67f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }

            PlatformId.Kwai -> {
                rotate(-8f) {
                    drawCircle(
                        color = BetterTubeColors.BrandKwai,
                        radius = w * 0.13f,
                        center = Offset(w * 0.35f, h * 0.32f),
                        style = Stroke(width = stroke * 0.85f),
                    )
                    drawCircle(
                        color = BetterTubeColors.BrandKwai,
                        radius = w * 0.15f,
                        center = Offset(w * 0.62f, h * 0.28f),
                        style = Stroke(width = stroke * 0.85f),
                    )
                    drawRoundRect(
                        color = BetterTubeColors.BrandKwai,
                        topLeft = Offset(w * 0.22f, h * 0.48f),
                        size = Size(w * 0.46f, h * 0.34f),
                        cornerRadius = CornerRadius(w * 0.10f, h * 0.10f),
                        style = Stroke(width = stroke * 0.85f),
                    )
                    val lens =
                        Path().apply {
                            moveTo(w * 0.70f, h * 0.56f)
                            lineTo(w * 0.84f, h * 0.48f)
                            lineTo(w * 0.84f, h * 0.80f)
                            lineTo(w * 0.70f, h * 0.72f)
                            close()
                        }
                    drawPath(
                        lens,
                        color = BetterTubeColors.BrandKwai,
                        style = Stroke(width = stroke * 0.85f, join = StrokeJoin.Round),
                    )
                }
            }

            PlatformId.Threads -> {
                drawArc(
                    color = BetterTubeColors.BrandThreads,
                    startAngle = 35f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(w * 0.14f, h * 0.14f),
                    size = Size(w * 0.72f, h * 0.72f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                drawArc(
                    color = BetterTubeColors.BrandThreads,
                    startAngle = 0f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(w * 0.32f, h * 0.34f),
                    size = Size(w * 0.36f, h * 0.34f),
                    style = Stroke(width = stroke * 0.9f, cap = StrokeCap.Round),
                )
            }

            PlatformId.SnapChat -> {
                drawCircle(
                    color = BetterTubeColors.BrandSnapchat,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke),
                )
                val ghost =
                    Path().apply {
                        moveTo(w * 0.33f, h * 0.68f)
                        lineTo(w * 0.38f, h * 0.42f)
                        quadraticTo(w * 0.50f, h * 0.24f, w * 0.62f, h * 0.42f)
                        lineTo(w * 0.67f, h * 0.68f)
                        quadraticTo(w * 0.50f, h * 0.76f, w * 0.33f, h * 0.68f)
                    }
                drawPath(
                    ghost,
                    color = BetterTubeColors.BrandSnapchat,
                    style = Stroke(width = stroke * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            PlatformId.DailyMotion -> {
                val brush =
                    Brush.linearGradient(
                        listOf(
                            BetterTubeColors.BrandDailyMotionStart,
                            BetterTubeColors.BrandDailyMotionEnd,
                        )
                    )
                drawCircle(
                    brush = brush,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke),
                )
                val dPath =
                    Path().apply {
                        moveTo(w * 0.58f, h * 0.28f)
                        lineTo(w * 0.58f, h * 0.70f)
                        moveTo(w * 0.58f, h * 0.50f)
                        cubicTo(w * 0.32f, h * 0.42f, w * 0.32f, h * 0.74f, w * 0.58f, h * 0.66f)
                    }
                drawPath(
                    dPath,
                    brush = brush,
                    style = Stroke(width = stroke * 1.05f, cap = StrokeCap.Round),
                )
            }

            PlatformId.SoundCloud -> {
                rotate(-10f) {
                    drawRoundRect(
                        color = BetterTubeColors.BrandSoundCloud,
                        topLeft = Offset(w * 0.14f, h * 0.16f),
                        size = Size(w * 0.72f, h * 0.68f),
                        cornerRadius = CornerRadius(w * 0.20f, h * 0.20f),
                        style = Stroke(width = stroke * 0.9f),
                    )
                    val heights = listOf(0.18f, 0.28f, 0.34f, 0.24f)
                    heights.forEachIndexed { idx, barHeight ->
                        val x = w * (0.28f + idx * 0.10f)
                        drawLine(
                            color = BetterTubeColors.BrandSoundCloud,
                            start = Offset(x, h * 0.64f),
                            end = Offset(x, h * (0.64f - barHeight)),
                            strokeWidth = stroke * 0.65f,
                            cap = StrokeCap.Round,
                        )
                    }
                    drawArc(
                        color = BetterTubeColors.BrandSoundCloud,
                        startAngle = 210f,
                        sweepAngle = 220f,
                        useCenter = false,
                        topLeft = Offset(w * 0.56f, h * 0.44f),
                        size = Size(w * 0.20f, h * 0.20f),
                        style = Stroke(width = stroke * 0.7f, cap = StrokeCap.Round),
                    )
                }
            }

            PlatformId.BlueSky -> {
                drawCircle(
                    color = BetterTubeColors.BrandBlueSky,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke),
                )
                val wings =
                    Path().apply {
                        moveTo(w * 0.50f, h * 0.48f)
                        cubicTo(w * 0.32f, h * 0.28f, w * 0.26f, h * 0.48f, w * 0.44f, h * 0.54f)
                        cubicTo(w * 0.30f, h * 0.60f, w * 0.38f, h * 0.74f, w * 0.50f, h * 0.56f)
                        cubicTo(w * 0.62f, h * 0.74f, w * 0.70f, h * 0.60f, w * 0.56f, h * 0.54f)
                        cubicTo(w * 0.74f, h * 0.48f, w * 0.68f, h * 0.28f, w * 0.50f, h * 0.48f)
                    }
                drawPath(
                    wings,
                    color = BetterTubeColors.BrandBlueSky,
                    style = Stroke(width = stroke * 0.75f, join = StrokeJoin.Round),
                )
            }

            PlatformId.OkRu -> {
                drawCircle(
                    color = BetterTubeColors.BrandOkRu,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke),
                )
                drawCircle(
                    color = BetterTubeColors.BrandOkRu,
                    radius = w * 0.11f,
                    center = Offset(w * 0.50f, h * 0.36f),
                    style = Stroke(width = stroke * 0.85f),
                )
                drawArc(
                    color = BetterTubeColors.BrandOkRu,
                    startAngle = 25f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(w * 0.32f, h * 0.40f),
                    size = Size(w * 0.36f, h * 0.24f),
                    style = Stroke(width = stroke * 0.85f, cap = StrokeCap.Round),
                )
                drawLine(
                    color = BetterTubeColors.BrandOkRu,
                    start = Offset(w * 0.50f, h * 0.64f),
                    end = Offset(w * 0.38f, h * 0.76f),
                    strokeWidth = stroke * 0.85f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = BetterTubeColors.BrandOkRu,
                    start = Offset(w * 0.50f, h * 0.64f),
                    end = Offset(w * 0.62f, h * 0.76f),
                    strokeWidth = stroke * 0.85f,
                    cap = StrokeCap.Round,
                )
            }

            PlatformId.Reddit -> {
                drawCircle(
                    color = BetterTubeColors.BrandReddit,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.54f),
                    style = Stroke(width = stroke),
                )
                drawCircle(
                    color = BetterTubeColors.BrandReddit,
                    radius = w * 0.055f,
                    center = Offset(w * 0.38f, h * 0.52f),
                )
                drawCircle(
                    color = BetterTubeColors.BrandReddit,
                    radius = w * 0.055f,
                    center = Offset(w * 0.62f, h * 0.52f),
                )
                drawArc(
                    color = BetterTubeColors.BrandReddit,
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.36f, h * 0.52f),
                    size = Size(w * 0.28f, h * 0.18f),
                    style = Stroke(width = stroke * 0.75f, cap = StrokeCap.Round),
                )
                drawLine(
                    color = BetterTubeColors.BrandReddit,
                    start = Offset(w * 0.50f, h * 0.28f),
                    end = Offset(w * 0.64f, h * 0.16f),
                    strokeWidth = stroke * 0.75f,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = BetterTubeColors.BrandReddit,
                    radius = w * 0.055f,
                    center = Offset(w * 0.67f, h * 0.16f),
                )
            }

            PlatformId.Vimeo -> {
                drawCircle(
                    color = BetterTubeColors.BrandVimeo,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke),
                )
                val vPath =
                    Path().apply {
                        moveTo(w * 0.32f, h * 0.38f)
                        lineTo(w * 0.48f, h * 0.68f)
                        lineTo(w * 0.68f, h * 0.34f)
                    }
                drawPath(
                    vPath,
                    color = BetterTubeColors.BrandVimeo,
                    style = Stroke(width = stroke * 1.05f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            PlatformId.Twitch -> {
                val box =
                    Path().apply {
                        moveTo(w * 0.22f, h * 0.18f)
                        lineTo(w * 0.80f, h * 0.18f)
                        lineTo(w * 0.80f, h * 0.58f)
                        lineTo(w * 0.60f, h * 0.74f)
                        lineTo(w * 0.44f, h * 0.74f)
                        lineTo(w * 0.32f, h * 0.84f)
                        lineTo(w * 0.32f, h * 0.74f)
                        lineTo(w * 0.22f, h * 0.74f)
                        close()
                    }
                drawPath(
                    box,
                    color = BetterTubeColors.BrandTwitch,
                    style = Stroke(width = stroke, join = StrokeJoin.Round),
                )
                drawLine(
                    color = BetterTubeColors.BrandTwitch,
                    start = Offset(w * 0.46f, h * 0.34f),
                    end = Offset(w * 0.46f, h * 0.50f),
                    strokeWidth = stroke * 0.9f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = BetterTubeColors.BrandTwitch,
                    start = Offset(w * 0.62f, h * 0.34f),
                    end = Offset(w * 0.62f, h * 0.50f),
                    strokeWidth = stroke * 0.9f,
                    cap = StrokeCap.Round,
                )
            }

            PlatformId.Castr -> {
                drawCircle(
                    color = BetterTubeColors.BrandCastr,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke),
                )
                drawArc(
                    color = BetterTubeColors.BrandCastr,
                    startAngle = 315f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(w * 0.24f, h * 0.24f),
                    size = Size(w * 0.52f, h * 0.52f),
                    style = Stroke(width = stroke * 0.75f, cap = StrokeCap.Round),
                )
                drawArc(
                    color = BetterTubeColors.BrandCastr,
                    startAngle = 135f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(w * 0.24f, h * 0.24f),
                    size = Size(w * 0.52f, h * 0.52f),
                    style = Stroke(width = stroke * 0.75f, cap = StrokeCap.Round),
                )
                drawCircle(
                    color = BetterTubeColors.BrandCastr,
                    radius = w * 0.11f,
                    center = Offset(w * 0.50f, h * 0.50f),
                )
            }

            PlatformId.Kick -> {
                rotate(-8f) {
                    drawRoundRect(
                        color = BetterTubeColors.BrandKick,
                        topLeft = Offset(w * 0.14f, h * 0.14f),
                        size = Size(w * 0.72f, h * 0.72f),
                        cornerRadius = CornerRadius(w * 0.16f, h * 0.16f),
                        style = Stroke(width = stroke),
                    )
                    val kPath =
                        Path().apply {
                            moveTo(w * 0.34f, h * 0.28f)
                            lineTo(w * 0.34f, h * 0.72f)
                            moveTo(w * 0.66f, h * 0.28f)
                            lineTo(w * 0.40f, h * 0.50f)
                            lineTo(w * 0.66f, h * 0.72f)
                        }
                    drawPath(
                        kPath,
                        color = BetterTubeColors.BrandKick,
                        style = Stroke(width = stroke * 1.1f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }

            PlatformId.Rumble -> {
                drawCircle(
                    color = BetterTubeColors.BrandRumble,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke),
                )
                val play =
                    Path().apply {
                        moveTo(w * 0.40f, h * 0.33f)
                        lineTo(w * 0.68f, h * 0.50f)
                        lineTo(w * 0.40f, h * 0.67f)
                        close()
                    }
                drawPath(
                    play,
                    color = BetterTubeColors.BrandRumble,
                    style = Stroke(width = stroke * 0.9f, join = StrokeJoin.Round),
                )
            }

            PlatformId.Bilibili -> {
                // Classic TV frame with dual antennas
                drawLine(
                    color = BetterTubeColors.BrandBilibili,
                    start = Offset(w * 0.36f, h * 0.26f),
                    end = Offset(w * 0.26f, h * 0.14f),
                    strokeWidth = stroke * 0.85f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = BetterTubeColors.BrandBilibili,
                    start = Offset(w * 0.64f, h * 0.26f),
                    end = Offset(w * 0.74f, h * 0.14f),
                    strokeWidth = stroke * 0.85f,
                    cap = StrokeCap.Round,
                )
                drawRoundRect(
                    color = BetterTubeColors.BrandBilibili,
                    topLeft = Offset(w * 0.12f, h * 0.26f),
                    size = Size(w * 0.76f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.16f, h * 0.16f),
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = BetterTubeColors.BrandBilibili,
                    start = Offset(w * 0.32f, h * 0.48f),
                    end = Offset(w * 0.42f, h * 0.54f),
                    strokeWidth = stroke * 0.85f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = BetterTubeColors.BrandBilibili,
                    start = Offset(w * 0.68f, h * 0.48f),
                    end = Offset(w * 0.58f, h * 0.54f),
                    strokeWidth = stroke * 0.85f,
                    cap = StrokeCap.Round,
                )
            }

            PlatformId.VK -> {
                drawRoundRect(
                    color = BetterTubeColors.BrandVk,
                    topLeft = Offset(w * 0.14f, h * 0.14f),
                    size = Size(w * 0.72f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.22f, h * 0.22f),
                    style = Stroke(width = stroke),
                )
                val vkPath =
                    Path().apply {
                        moveTo(w * 0.28f, h * 0.36f)
                        quadraticTo(w * 0.38f, h * 0.66f, w * 0.52f, h * 0.64f)
                        lineTo(w * 0.52f, h * 0.36f)
                        moveTo(w * 0.72f, h * 0.36f)
                        lineTo(w * 0.54f, h * 0.52f)
                        lineTo(w * 0.74f, h * 0.66f)
                    }
                drawPath(
                    vkPath,
                    color = BetterTubeColors.BrandVk,
                    style = Stroke(width = stroke * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            PlatformId.VKVideo -> {
                drawRoundRect(
                    color = BetterTubeColors.BrandVkVideo,
                    topLeft = Offset(w * 0.14f, h * 0.18f),
                    size = Size(w * 0.72f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.20f, h * 0.20f),
                    style = Stroke(width = stroke),
                )
                val play =
                    Path().apply {
                        moveTo(w * 0.42f, h * 0.36f)
                        lineTo(w * 0.65f, h * 0.50f)
                        lineTo(w * 0.42f, h * 0.64f)
                        close()
                    }
                drawPath(play, color = BetterTubeColors.BrandVkVideo)
            }

            PlatformId.Streamable -> {
                drawCircle(
                    color = BetterTubeColors.BrandStreamable,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke),
                )
                val wave =
                    Path().apply {
                        moveTo(w * 0.30f, h * 0.50f)
                        cubicTo(w * 0.40f, h * 0.30f, w * 0.60f, h * 0.70f, w * 0.70f, h * 0.50f)
                    }
                drawPath(
                    wave,
                    color = BetterTubeColors.BrandStreamable,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }

            PlatformId.Bandcamp -> {
                drawCircle(
                    color = BetterTubeColors.BrandBandcamp,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke * 0.85f),
                )
                val parallelogram =
                    Path().apply {
                        moveTo(w * 0.26f, h * 0.64f)
                        lineTo(w * 0.40f, h * 0.36f)
                        lineTo(w * 0.74f, h * 0.36f)
                        lineTo(w * 0.60f, h * 0.64f)
                        close()
                    }
                drawPath(parallelogram, color = BetterTubeColors.BrandBandcamp)
            }

            PlatformId.Mixcloud -> {
                drawRoundRect(
                    color = BetterTubeColors.BrandMixcloud,
                    topLeft = Offset(w * 0.12f, h * 0.24f),
                    size = Size(w * 0.76f, h * 0.52f),
                    cornerRadius = CornerRadius(w * 0.20f, h * 0.20f),
                    style = Stroke(width = stroke),
                )
                val wave =
                    Path().apply {
                        moveTo(w * 0.28f, h * 0.58f)
                        lineTo(w * 0.38f, h * 0.40f)
                        lineTo(w * 0.50f, h * 0.56f)
                        lineTo(w * 0.62f, h * 0.40f)
                        lineTo(w * 0.72f, h * 0.58f)
                    }
                drawPath(
                    wave,
                    color = BetterTubeColors.BrandMixcloud,
                    style = Stroke(width = stroke * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            PlatformId.Telegram -> {
                drawCircle(
                    color = BetterTubeColors.BrandTelegram,
                    radius = w * 0.38f,
                    center = Offset(w * 0.50f, h * 0.50f),
                    style = Stroke(width = stroke * 0.9f),
                )
                val plane =
                    Path().apply {
                        moveTo(w * 0.28f, h * 0.50f)
                        lineTo(w * 0.70f, h * 0.34f)
                        lineTo(w * 0.58f, h * 0.68f)
                        lineTo(w * 0.46f, h * 0.56f)
                        close()
                    }
                drawPath(
                    plane,
                    color = BetterTubeColors.BrandTelegram,
                    style = Stroke(width = stroke * 0.85f, join = StrokeJoin.Round),
                )
            }

            PlatformId.Tumblr -> {
                drawRoundRect(
                    color = BetterTubeColors.BrandTumblr,
                    topLeft = Offset(w * 0.16f, h * 0.14f),
                    size = Size(w * 0.68f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.20f, h * 0.20f),
                    style = Stroke(width = stroke),
                )
                val tPath =
                    Path().apply {
                        moveTo(w * 0.46f, h * 0.28f)
                        lineTo(w * 0.46f, h * 0.64f)
                        quadraticTo(w * 0.46f, h * 0.72f, w * 0.60f, h * 0.70f)
                        moveTo(w * 0.36f, h * 0.42f)
                        lineTo(w * 0.58f, h * 0.42f)
                    }
                drawPath(
                    tPath,
                    color = BetterTubeColors.BrandTumblr,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }

            PlatformId.Periscope -> {
                val pin =
                    Path().apply {
                        moveTo(w * 0.50f, h * 0.16f)
                        cubicTo(w * 0.74f, h * 0.16f, w * 0.78f, h * 0.52f, w * 0.50f, h * 0.84f)
                        cubicTo(w * 0.22f, h * 0.52f, w * 0.26f, h * 0.16f, w * 0.50f, h * 0.16f)
                        close()
                    }
                drawPath(
                    pin,
                    color = BetterTubeColors.BrandPeriscope,
                    style = Stroke(width = stroke, join = StrokeJoin.Round),
                )
                drawCircle(
                    color = BetterTubeColors.BrandPeriscope,
                    radius = w * 0.11f,
                    center = Offset(w * 0.50f, h * 0.42f),
                )
            }
        }
    }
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
