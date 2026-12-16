package com.bettertube.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bettertube.app.R
import com.bettertube.app.data.PlatformId
import com.bettertube.app.ui.theme.BetterTubeHandwriting
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun FirstLaunchWelcomeDialog(
    onGetStarted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFinishing by remember { mutableStateOf(false) }

    LaunchedEffect(isFinishing) {
        if (isFinishing) {
            // Let the mascot glide + platform burst sequence finish before dismissing the dialog.
            delay(1400L)
            onGetStarted()
        }
    }

    Dialog(
        onDismissRequest = { if (!isFinishing) onGetStarted() },
        properties =
            DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        WelcomeScreen(
            onGetStarted = { if (!isFinishing) isFinishing = true },
            modifier = modifier,
        )
    }
}

private val BURST_PLATFORMS =
    listOf(
        PlatformId.YouTube,
        PlatformId.Instagram,
        PlatformId.TikTok,
        PlatformId.Facebook,
        PlatformId.TwitterX,
        PlatformId.Pinterest,
        PlatformId.Reddit,
        PlatformId.Twitch,
        PlatformId.Bilibili,
        PlatformId.SoundCloud,
        PlatformId.Vimeo,
        PlatformId.Threads,
    )

private val BURST_DOWNLOAD_ICONS =
    listOf(
        Icons.Outlined.FileDownload,
        Icons.Outlined.CloudDownload,
        Icons.Outlined.DownloadDone,
        Icons.Outlined.MusicNote,
        Icons.Outlined.GraphicEq,
        Icons.Outlined.Image,
    )

@Composable
fun WelcomeScreen(
    onGetStarted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gazeController = rememberMascotGazeController(initialX = 0.08f, initialY = -0.05f)
    var mascotTapCount by remember { mutableIntStateOf(0) }
    var isTransitioning by remember { mutableStateOf(false) }
    val transitionProgress = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()

    val localeCode =
        remember {
            Locale.getDefault()
                .language
                .takeIf { it.isNotBlank() }
                ?.replaceFirstChar { it.uppercase() }
                ?: "En"
        }

    // Staggered spring entrance animations for stickers, subtitle, mascot rise, and CTA
    val topStickerProgress = remember { Animatable(0f) }
    val bottomStickerProgress = remember { Animatable(0f) }
    val subtitleProgress = remember { Animatable(0f) }
    val mascotRiseProgress = remember { Animatable(0f) }
    val ctaProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            topStickerProgress.animateTo(
                1f,
                spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
            )
        }
        launch {
            mascotRiseProgress.animateTo(
                1f,
                spring(dampingRatio = 0.72f, stiffness = 240f),
            )
        }
        delay(90L)
        launch {
            bottomStickerProgress.animateTo(
                1f,
                spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
            )
        }
        delay(80L)
        launch {
            subtitleProgress.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
        }
        delay(70L)
        ctaProgress.animateTo(
            1f,
            spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        )
    }

    // Interactive idle 1-second micro-animation loop matching the HTML specification
    LaunchedEffect(isTransitioning) {
        if (!isTransitioning) {
            var step = 0
            while (true) {
                delay(1200L)
                when (step % 5) {
                    0 -> gazeController.lookAtNormalized(0.38f, -0.12f)
                    1 -> gazeController.lookAtNormalized(-0.35f, -0.05f)
                    2 -> gazeController.lookAtNormalized(0f, 0.28f)
                    3 -> gazeController.lookAtNormalized(0f, -0.36f)
                    4 -> gazeController.reset()
                }
                step++
            }
        }
    }

    val idleMotion = rememberInfiniteTransition(label = "welcome_idle")
    val doodleBobY by
        idleMotion.animateFloat(
            initialValue = -3f,
            targetValue = 3f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "doodle_bob",
        )
    val ctaPulse by
        idleMotion.animateFloat(
            initialValue = 1f,
            targetValue = 1.022f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 1650, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "cta_pulse",
        )

    Surface(
        modifier =
            modifier
                .fillMaxSize()
                .trackMascotGaze(gazeController)
                .testTag("first_launch_welcome_dialog"),
        color = MaterialTheme.betterTubeColors.canvas,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompactHeight = maxHeight < 640.dp
            val mascotSize =
                when {
                    maxHeight < 580.dp -> 260.dp
                    maxWidth < 380.dp -> 340.dp
                    else -> 400.dp
                }

            val p = transitionProgress.value
            val fadeCopyAlpha =
                if (isTransitioning) (1f - (p / 0.22f)).coerceIn(0f, 1f) else 1f
            val fadeCopyOffsetY =
                if (isTransitioning) -36.dp * (p / 0.22f).coerceIn(0f, 1f) else 0.dp
            val fadeCtaOffsetY =
                if (isTransitioning) 36.dp * (p / 0.22f).coerceIn(0f, 1f) else 0.dp

            val centerGlideT =
                if (isTransitioning) (p / 0.35f).coerceIn(0f, 1f) else 0f
            val mascotTargetCenterOffset = (maxHeight * 0.38f).value

            // Interactive hero mascot with spring physics + center rise + exit animation
            BetterTubeMascot(
                pose = MascotPose.Hero,
                gazeX = gazeController.targetX,
                gazeY = gazeController.targetY,
                interactive = !isTransitioning,
                playEntranceChoreography = true,
                reactionTrigger = mascotTapCount,
                onTap = { mascotTapCount += 1 },
                contentDescription = stringResource(R.string.cd_mascot_hero),
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .size(mascotSize)
                        .offset(y = 14.dp)
                        .graphicsLayer {
                            val riseOffset = (1f - mascotRiseProgress.value) * 90f
                            val glideOffset = -mascotTargetCenterOffset * centerGlideT * density
                            translationY = riseOffset + glideOffset

                            val entranceScale = 0.9f + 0.1f * mascotRiseProgress.value
                            val morphScale = 1f - 0.52f * centerGlideT

                            if (p > 0.78f) {
                                val exitT = ((p - 0.78f) / 0.22f).coerceIn(0f, 1f)
                                val finalScale = entranceScale * morphScale * (1f - exitT * 0.85f)
                                scaleX = finalScale
                                scaleY = finalScale
                                alpha = (1f - exitT).coerceIn(0f, 1f)
                            } else {
                                val currentScale = entranceScale * morphScale
                                scaleX = currentScale
                                scaleY = currentScale
                                alpha = 1f
                            }
                        }
                        .testTag("welcome_mascot_hero"),
            )

            // Radial Glow Ring Pulse during Mascot center arrival
            if (p in 0.20f..0.72f) {
                val ringT = ((p - 0.20f) / 0.52f).coerceIn(0f, 1f)
                val ringScale = 0.8f + ringT * 4.6f
                val ringAlpha = (1f - ringT).coerceIn(0f, 1f) * 0.85f
                Box(
                    modifier =
                        Modifier.align(Alignment.Center)
                            .size(68.dp)
                            .graphicsLayer {
                                scaleX = ringScale
                                scaleY = ringScale
                                alpha = ringAlpha
                            }
                            .border(
                                width = 2.5.dp,
                                color = MaterialTheme.betterTubeColors.accent,
                                shape = CircleShape,
                            ),
                )
            }

            // Radial Social Platform Icons & Download Badges Burst Halo
            if (p >= 0.24f) {
                val burstT = ((p - 0.24f) / 0.46f).coerceIn(0f, 1f)
                val scatterT = if (p >= 0.74f) ((p - 0.74f) / 0.26f).coerceIn(0f, 1f) else 0f

                BURST_PLATFORMS.forEachIndexed { index, platformId ->
                    val stagger = (index * 0.025f).coerceAtMost(0.28f)
                    val itemT = ((burstT - stagger) / (1f - stagger)).coerceIn(0f, 1f)
                    val angle = (index.toFloat() / BURST_PLATFORMS.size.toFloat()) * (2f * PI.toFloat()) - (PI.toFloat() / 2f)
                    val baseRadius = if (index % 2 == 0) 130.dp else 96.dp
                    val currentRadius = baseRadius * itemT + 175.dp * scatterT
                    val offsetX = (cos(angle) * currentRadius.value).dp
                    val offsetY = (sin(angle) * currentRadius.value).dp

                    val itemScale = (itemT * 1.06f).coerceAtMost(1f) * (1f - scatterT * 0.65f)
                    val itemAlpha = itemT.coerceIn(0f, 1f) * (1f - scatterT).coerceIn(0f, 1f)

                    if (itemAlpha > 0.01f) {
                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = Color(0xFF141416),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                            shadowElevation = 8.dp,
                            modifier =
                                Modifier.align(Alignment.Center)
                                    .offset(x = offsetX, y = offsetY)
                                    .size(46.dp)
                                    .graphicsLayer {
                                        scaleX = itemScale
                                        scaleY = itemScale
                                        alpha = itemAlpha
                                        rotationZ = ((index % 5) - 2) * 6f
                                    },
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                PlatformLogo(
                                    platformId = platformId,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }
                }

                // Download Badges orbiting outer ring
                BURST_DOWNLOAD_ICONS.forEachIndexed { dIndex, iconVector ->
                    val dlStagger = (dIndex * 0.04f).coerceAtMost(0.25f)
                    val dlItemT = ((burstT - dlStagger) / (1f - dlStagger)).coerceIn(0f, 1f)
                    val dlAngle = (dIndex.toFloat() / BURST_DOWNLOAD_ICONS.size.toFloat()) * (2f * PI.toFloat()) + (PI.toFloat() / 6f)
                    val dlBaseRadius = if (dIndex % 2 == 0) 162.dp else 118.dp
                    val dlCurrentRadius = dlBaseRadius * dlItemT + 175.dp * scatterT
                    val dlOffsetX = (cos(dlAngle) * dlCurrentRadius.value).dp
                    val dlOffsetY = (sin(dlAngle) * dlCurrentRadius.value).dp

                    val dlScale = dlItemT.coerceIn(0f, 1f) * (1f - scatterT * 0.65f)
                    val dlAlpha = dlItemT.coerceIn(0f, 1f) * (1f - scatterT).coerceIn(0f, 1f)

                    if (dlAlpha > 0.01f) {
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = Color(0xFA18181B),
                            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.accent.copy(alpha = 0.5f)),
                            shadowElevation = 6.dp,
                            modifier =
                                Modifier.align(Alignment.Center)
                                    .offset(x = dlOffsetX, y = dlOffsetY)
                                    .size(34.dp)
                                    .graphicsLayer {
                                        scaleX = dlScale
                                        scaleY = dlScale
                                        alpha = dlAlpha
                                    },
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(
                                    imageVector = iconVector,
                                    contentDescription = null,
                                    tint = MaterialTheme.betterTubeColors.accent,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Foreground editorial stickers + top bar + bottom white pill CTA
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .widthIn(max = 600.dp)
                        .align(Alignment.Center)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp),
            ) {
                Spacer(modifier = Modifier.height(if (isCompactHeight) 8.dp else 14.dp))

                // Top utility row: subtle locale tag + floating hand-drawn sketch download tray doodle
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .offset(y = fadeCopyOffsetY)
                            .graphicsLayer { alpha = fadeCopyAlpha },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = localeCode,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SketchDownloadDoodle(
                        modifier =
                            Modifier.size(56.dp).graphicsLayer {
                                translationY = doodleBobY
                            },
                    )
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 8.dp else 20.dp))

                // Stacked tilted analog sticker headlines with spring pop
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .offset(y = fadeCopyOffsetY)
                            .graphicsLayer { alpha = fadeCopyAlpha },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    StickerHeadlineBadge(
                        text = stringResource(R.string.welcome_sticker_top),
                        backgroundColor = MaterialTheme.betterTubeColors.secondaryAccent,
                        rotationDegrees = -3.2f,
                        modifier =
                            Modifier.offset(x = (-14).dp)
                                .graphicsLayer {
                                    val s = 0.84f + 0.16f * topStickerProgress.value
                                    scaleX = s
                                    scaleY = s
                                    alpha = topStickerProgress.value.coerceIn(0f, 1f)
                                    translationY = (1f - topStickerProgress.value) * -28f
                                }
                                .testTag("welcome_sticker_top"),
                    )

                    StickerHeadlineBadge(
                        text = stringResource(R.string.welcome_sticker_bottom),
                        backgroundColor = MaterialTheme.betterTubeColors.accent,
                        rotationDegrees = 2.0f,
                        showDashedCornerBracket = true,
                        modifier =
                            Modifier.offset(x = 24.dp, y = (-6).dp)
                                .graphicsLayer {
                                    val s = 0.84f + 0.16f * bottomStickerProgress.value
                                    scaleX = s
                                    scaleY = s
                                    alpha = bottomStickerProgress.value.coerceIn(0f, 1f)
                                    translationY = (1f - bottomStickerProgress.value) * -22f
                                }
                                .testTag("welcome_sticker_bottom"),
                    )

                    Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 18.dp))

                    Text(
                        text = stringResource(R.string.welcome_handwritten_subtitle),
                        style = BetterTubeHandwriting.Subtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Start,
                        modifier =
                            Modifier.align(Alignment.Start)
                                .padding(start = 12.dp)
                                .rotate(-2.2f)
                                .graphicsLayer {
                                    alpha = subtitleProgress.value.coerceIn(0f, 1f)
                                    translationX = (1f - subtitleProgress.value) * -18f
                                }
                                .testTag("welcome_handwritten_subtitle"),
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                // High-contrast crisp white pill CTA floating over the lower mascot body
                Button(
                    onClick = {
                        if (isTransitioning) return@Button
                        isTransitioning = true
                        onGetStarted()
                        coroutineScope.launch {
                            transitionProgress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(durationMillis = 1350, easing = FastOutSlowInEasing),
                            )
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black,
                        ),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 15.dp),
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .offset(y = fadeCtaOffsetY)
                            .graphicsLayer {
                                val combined = (0.9f + 0.1f * ctaProgress.value) * ctaPulse
                                scaleX = combined
                                scaleY = combined
                                alpha = (ctaProgress.value.coerceIn(0f, 1f) * fadeCopyAlpha).coerceIn(0f, 1f)
                                translationY = (1f - ctaProgress.value) * 26f
                            }
                            .testTag("welcome_get_started_button"),
                ) {
                    Text(
                        text = stringResource(R.string.welcome_get_started),
                        style =
                            MaterialTheme.typography.labelLarge.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = stringResource(R.string.welcome_footer_tagline),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.84f),
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier.fillMaxWidth()
                            .offset(y = fadeCtaOffsetY)
                            .padding(bottom = if (isCompactHeight) 10.dp else 18.dp)
                            .graphicsLayer { alpha = fadeCopyAlpha }
                            .testTag("welcome_footer_tagline"),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun WelcomeScreenPreview() {
    BetterTubeTheme(darkTheme = true) {
        WelcomeScreen(onGetStarted = {})
    }
}
