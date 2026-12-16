package com.bettertube.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bettertube.app.ui.theme.betterTubeColors

/**
 * OLED structural card (`#161618`) with subtle `1dp #262629` hairline border,
 * top-right tactile wireframe paperclip accent, and optional non-destructive
 * search-filter highlight (`#FF5A00` border) or dimming (`0.35f` opacity).
 */
@Composable
fun PaperclipCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    isSearchHighlighted: Boolean = false,
    isSearchDimmed: Boolean = false,
    showPaperclip: Boolean = true,
    cornerRadius: Dp = 20.dp,
    containerColor: Color = MaterialTheme.betterTubeColors.surfaceCard,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val springSpec = spring<Float>(dampingRatio = 0.75f, stiffness = 320f)
    val cardAlpha by animateFloatAsState(
        targetValue = if (isSearchDimmed) 0.35f else 1f,
        animationSpec = springSpec,
        label = "paperclip_card_alpha",
    )
    val borderColor by animateColorAsState(
        targetValue =
            if (isSearchHighlighted) MaterialTheme.betterTubeColors.accent
            else MaterialTheme.betterTubeColors.borderSubtle,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 320f),
        label = "paperclip_card_border",
    )
    val borderWidth = if (isSearchHighlighted) 1.5.dp else 1.dp
    val shape = RoundedCornerShape(cornerRadius)

    val cardContent: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(contentPadding),
                content = content,
            )
            if (showPaperclip) {
                WireframePaperclip(
                    tint =
                        if (isSearchHighlighted) MaterialTheme.betterTubeColors.accent
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .padding(top = 10.dp, end = 12.dp)
                            .size(18.dp),
                )
            }
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = shape,
            color = containerColor,
            border = BorderStroke(borderWidth, borderColor),
            tonalElevation = 0.dp,
            modifier = modifier.alpha(cardAlpha),
        ) {
            cardContent()
        }
    } else {
        Surface(
            shape = shape,
            color = containerColor,
            border = BorderStroke(borderWidth, borderColor),
            tonalElevation = 0.dp,
            modifier = modifier.alpha(cardAlpha),
        ) {
            cardContent()
        }
    }
}

@Composable
fun WireframePaperclip(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path =
            Path().apply {
                moveTo(w * 0.72f, h * 0.16f)
                lineTo(w * 0.26f, h * 0.62f)
                cubicTo(
                    w * 0.10f,
                    h * 0.78f,
                    w * 0.28f,
                    h * 0.96f,
                    w * 0.44f,
                    h * 0.80f,
                )
                lineTo(w * 0.86f, h * 0.38f)
                cubicTo(
                    w * 0.96f,
                    h * 0.28f,
                    w * 0.82f,
                    h * 0.12f,
                    w * 0.70f,
                    h * 0.24f,
                )
                lineTo(w * 0.34f, h * 0.60f)
                cubicTo(
                    w * 0.27f,
                    h * 0.67f,
                    w * 0.36f,
                    h * 0.76f,
                    w * 0.43f,
                    h * 0.69f,
                )
                lineTo(w * 0.70f, h * 0.42f)
            }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/**
 * Stepped-shoulder notched hero card silhouette seen in IMG-00 (`Active Queue`) and
 * IMG-01 (`UserJot Community Hub`). Renders a raised top-left shoulder tab joined
 * seamlessly into a full-width `#161618` card with a hairline `#262629` outline.
 */
@Composable
fun NotchedHeroCard(
    badgeContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.betterTubeColors.surfaceCard,
    borderColor: Color = MaterialTheme.betterTubeColors.borderSubtle,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        // Raised shoulder tab
        Row(verticalAlignment = Alignment.Bottom) {
            Surface(
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 18.dp),
                color = containerColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.padding(start = 0.dp),
            ) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    badgeContent()
                }
            }
            Spacer(modifier = Modifier.weight(1f))
        }
        // Main card body tucked seamlessly against the raised tab
        Surface(
            shape =
                RoundedCornerShape(
                    topStart = 0.dp,
                    topEnd = 22.dp,
                    bottomStart = 22.dp,
                    bottomEnd = 22.dp,
                ),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth().offset(y = (-1).dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                content = content,
            )
        }
    }
}

/**
 * Tilted sticker headline badge with optional dashed corner bracket frame,
 * matching `Save media` (-3 deg) and `right here` (+2 deg) in IMG-00.
 */
@Composable
fun StickerHeadlineBadge(
    text: String,
    backgroundColor: Color,
    rotationDegrees: Float,
    modifier: Modifier = Modifier,
    textColor: Color = Color.White,
    showDashedCornerBracket: Boolean = false,
) {
    val dashColor = Color.White.copy(alpha = 0.65f)
    Box(
        modifier =
            modifier
                .rotate(rotationDegrees)
                .then(
                    if (showDashedCornerBracket) {
                        Modifier.drawBehind {
                            val stroke =
                                Stroke(
                                    width = 1.4.dp.toPx(),
                                    pathEffect =
                                        PathEffect.dashPathEffect(
                                            floatArrayOf(5.dp.toPx(), 4.dp.toPx()),
                                            0f,
                                        ),
                                )
                            drawRoundRect(
                                color = dashColor,
                                topLeft = Offset(size.width * 0.62f, size.height * 0.56f),
                                size = Size(size.width * 0.42f, size.height * 0.54f),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                                style = stroke,
                            )
                        }
                    } else {
                        Modifier
                    }
                )
    ) {
        Box(
            modifier =
                Modifier.clip(RoundedCornerShape(10.dp))
                    .background(backgroundColor)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = textColor,
                fontSize = 31.sp,
                lineHeight = 35.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp,
            )
        }
    }
}

/**
 * Subtle hand-drawn sketch download tray doodle seen in the top-right of IMG-00 Onboarding.
 */
@Composable
fun SketchDownloadDoodle(
    modifier: Modifier = Modifier,
    strokeColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f),
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Downward arrow shaft + head
        drawLine(
            color = strokeColor,
            start = Offset(w * 0.50f, h * 0.14f),
            end = Offset(w * 0.50f, h * 0.60f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round,
        )
        val head =
            Path().apply {
                moveTo(w * 0.34f, h * 0.46f)
                lineTo(w * 0.50f, h * 0.63f)
                lineTo(w * 0.66f, h * 0.46f)
            }
        drawPath(path = head, color = strokeColor, style = stroke)

        // Sketch tray
        val tray =
            Path().apply {
                moveTo(w * 0.18f, h * 0.58f)
                lineTo(w * 0.24f, h * 0.82f)
                lineTo(w * 0.76f, h * 0.82f)
                lineTo(w * 0.82f, h * 0.58f)
            }
        drawPath(path = tray, color = strokeColor, style = stroke)

        // Subtle outer sketch rays
        drawLine(
            color = strokeColor.copy(alpha = 0.55f),
            start = Offset(w * 0.10f, h * 0.30f),
            end = Offset(w * 0.20f, h * 0.36f),
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = strokeColor.copy(alpha = 0.55f),
            start = Offset(w * 0.88f, h * 0.26f),
            end = Offset(w * 0.78f, h * 0.34f),
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

/**
 * Reusable pill chip styled in the OLED `#161618` / `#FF5A00` / `#FFFFFF` system.
 */
@Composable
fun BetterPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    useWhiteSelectedStyle: Boolean = false,
) {
    val containerColor =
        when {
            selected && useWhiteSelectedStyle -> Color.White
            selected -> MaterialTheme.betterTubeColors.accent
            else -> MaterialTheme.betterTubeColors.surfaceCard
        }
    val textColor =
        when {
            selected && useWhiteSelectedStyle -> Color.Black
            selected -> MaterialTheme.betterTubeColors.onAccent
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val border =
        if (selected) null
        else BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = border,
        modifier = modifier,
    ) {
        Text(
            text = label,
            style =
                MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
            color = textColor,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
        )
    }
}
