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
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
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
import com.bettertube.app.ui.theme.BetterTubeHandwriting
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun FirstLaunchWelcomeDialog(
    onGetStarted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Dialog(
        onDismissRequest = onGetStarted,
        properties =
            DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        WelcomeScreen(
            onGetStarted = onGetStarted,
            modifier = modifier,
        )
    }
}

@Composable
fun WelcomeScreen(
    onGetStarted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gazeController = rememberMascotGazeController(initialX = 0.08f, initialY = -0.05f)
    var mascotTapCount by remember { mutableIntStateOf(0) }
    val localeCode =
        remember {
            Locale.getDefault()
                .language
                .takeIf { it.isNotBlank() }
                ?.replaceFirstChar { it.uppercase() }
                ?: "En"
        }

    // Staggered spring micro-animations for stickers, subtitle, mascot rise, and CTA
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

            // Interactive hero mascot rising with spring physics + R/L/U/D look + tap boop/smirk
            BetterTubeMascot(
                pose = MascotPose.Hero,
                gazeX = gazeController.targetX,
                gazeY = gazeController.targetY,
                interactive = true,
                playEntranceChoreography = true,
                reactionTrigger = mascotTapCount,
                onTap = { mascotTapCount += 1 },
                contentDescription = stringResource(R.string.cd_mascot_hero),
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .size(mascotSize)
                        .offset(y = 14.dp)
                        .graphicsLayer {
                            translationY = (1f - mascotRiseProgress.value) * 90f
                            val scale = 0.9f + 0.1f * mascotRiseProgress.value
                            scaleX = scale
                            scaleY = scale
                        }
                        .testTag("welcome_mascot_hero"),
            )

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
                    modifier = Modifier.fillMaxWidth(),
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
                    modifier = Modifier.fillMaxWidth(),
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
                    onClick = onGetStarted,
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
                            .graphicsLayer {
                                val combined = (0.9f + 0.1f * ctaProgress.value) * ctaPulse
                                scaleX = combined
                                scaleY = combined
                                alpha = ctaProgress.value.coerceIn(0f, 1f)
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
                            .padding(bottom = if (isCompactHeight) 10.dp else 18.dp)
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
