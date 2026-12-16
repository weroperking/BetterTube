package com.bettertube.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bettertube.app.R
import com.bettertube.app.ui.theme.BetterTubeColors
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class MascotPose {
    /** Full hero rising from bottom of Onboarding or App-Open Splash (~55% screen). */
    Hero,

    /** Compact scalloped dome peeking above search bars, cards, or headers. */
    Peeking,

    /** Peeking dome with cute tangerine paws gripping the top edge of a bottom sheet. */
    GrippingSheet,

    /** Full dome with paws covering lower cheeks + interactive eyes + orange lock badge (Vault). */
    EyesCovered,

    /** Smiling full mascot with circular download badge (Download Started modal). */
    DownloadBadge,

    /** Full scalloped face badge with signature one-eyebrow-up, one-down smirk smile (App Logo). */
    SmirkBadge,
}

@Stable
class MascotGazeController(
    initialX: Float = 0f,
    initialY: Float = 0f,
) {
    var targetX by mutableFloatStateOf(initialX)
        private set

    var targetY by mutableFloatStateOf(initialY)
        private set

    var lastInteractionMillis by mutableFloatStateOf(0f)
        private set

    fun lookAtNormalized(x: Float, y: Float) {
        targetX = x.coerceIn(-1f, 1f)
        targetY = y.coerceIn(-1f, 1f)
        lastInteractionMillis = System.nanoTime().toFloat()
    }

    fun reset() {
        targetX = 0f
        targetY = 0f
    }
}

@Composable
fun rememberMascotGazeController(
    initialX: Float = 0f,
    initialY: Float = 0f,
): MascotGazeController = remember { MascotGazeController(initialX, initialY) }

fun Modifier.trackMascotGaze(controller: MascotGazeController): Modifier = composed {
    var containerWidth by remember { mutableFloatStateOf(1f) }
    var containerHeight by remember { mutableFloatStateOf(1f) }
    this
        .onSizeChanged { size: IntSize ->
            containerWidth = size.width.coerceAtLeast(1).toFloat()
            containerHeight = size.height.coerceAtLeast(1).toFloat()
        }
        .pointerInput(controller) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull() ?: continue
                    if (change.pressed) {
                        val nx = ((change.position.x / containerWidth) * 2f) - 1f
                        val ny = ((change.position.y / containerHeight) * 2f) - 1f
                        controller.lookAtNormalized(nx, ny)
                    }
                }
            }
        }
}

/**
 * Interactive Rive-style Jetpack Compose vector rig for the BetterTube mascot.
 * Runs look-around choreography on mount (Right -> Left -> Up -> Down -> Smirk Smile),
 * natural idle blinking & curiosity glances, direct drag gaze tracking, and tap/boop
 * spring squash-and-stretch with eyebrow smirk + sparkle micro-animations.
 */
@Composable
fun BetterTubeMascot(
    pose: MascotPose,
    modifier: Modifier = Modifier,
    gazeX: Float = 0f,
    gazeY: Float = 0f,
    interactive: Boolean = true,
    playEntranceChoreography: Boolean = true,
    reactionTrigger: Int = 0,
    isErrorState: Boolean = false,
    onTap: (() -> Unit)? = null,
    contentDescription: String? = null,
) {
    val scope = rememberCoroutineScope()

    // Core rig animatables (Compose spring state machine)
    val autoGazeX = remember { Animatable(0f) }
    val autoGazeY = remember { Animatable(0f) }
    val blinkAnim = remember { Animatable(0f) } // 0 = open, 1 = closed
    val smirkAnim = remember { Animatable(if (pose == MascotPose.SmirkBadge) 1f else 0.25f) }
    val smileBoostAnim = remember { Animatable(if (pose == MascotPose.SmirkBadge) 0.5f else 0f) }
    val bounceScaleX = remember { Animatable(1f) }
    val bounceScaleY = remember { Animatable(1f) }
    val tiltDegrees = remember { Animatable(0f) }
    val sparkleBurst = remember { Animatable(0f) }
    val pawPeekAnim = remember { Animatable(0f) } // Used on EyesCovered tap/peek

    // Direct touch tracking state relative to this mascot canvas
    var localTouchGazeX by remember { mutableFloatStateOf(0f) }
    var localTouchGazeY by remember { mutableFloatStateOf(0f) }
    var hasLocalTouch by remember { mutableIntStateOf(0) }
    var canvasSize by remember { mutableStateOfSize() }

    fun triggerBoopReaction() {
        scope.launch {
            launch {
                bounceScaleX.snapTo(1.16f)
                bounceScaleY.snapTo(0.84f)
                bounceScaleX.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 360f))
            }
            launch {
                bounceScaleY.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 360f))
            }
            launch {
                tiltDegrees.animateTo(-7f, spring(stiffness = 700f))
                tiltDegrees.animateTo(6f, spring(stiffness = 650f))
                tiltDegrees.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 380f))
            }
            launch {
                smirkAnim.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 420f))
                smileBoostAnim.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 420f))
                delay(1100)
                if (pose != MascotPose.SmirkBadge) {
                    smirkAnim.animateTo(0.45f, tween(450, easing = FastOutSlowInEasing))
                }
                smileBoostAnim.animateTo(
                    if (pose == MascotPose.SmirkBadge) 0.45f else 0f,
                    tween(450, easing = FastOutSlowInEasing),
                )
            }
            launch {
                blinkAnim.animateTo(0.95f, tween(70))
                blinkAnim.animateTo(0f, tween(110))
            }
            launch {
                sparkleBurst.snapTo(0.05f)
                sparkleBurst.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                sparkleBurst.snapTo(0f)
            }
            if (pose == MascotPose.EyesCovered) {
                launch {
                    pawPeekAnim.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 400f))
                    delay(700)
                    pawPeekAnim.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 300f))
                }
            }
        }
    }

    // Entrance choreography: Right -> Left -> Up -> Down -> Smirk Smile
    LaunchedEffect(pose, playEntranceChoreography) {
        if (playEntranceChoreography) {
            val lookSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 340f)
            bounceScaleX.snapTo(0.88f)
            bounceScaleY.snapTo(0.88f)
            launch { bounceScaleX.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 320f)) }
            launch { bounceScaleY.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 320f)) }

            delay(140)
            // Look Right
            launch { autoGazeX.animateTo(0.85f, lookSpring) }
            autoGazeY.animateTo(0.04f, lookSpring)
            delay(230)

            // Look Left
            launch { autoGazeX.animateTo(-0.85f, lookSpring) }
            autoGazeY.animateTo(0.04f, lookSpring)
            delay(250)

            // Look Up
            launch { autoGazeX.animateTo(0f, lookSpring) }
            autoGazeY.animateTo(-0.82f, lookSpring)
            delay(210)

            // Look Down
            autoGazeY.animateTo(0.82f, lookSpring)
            delay(210)

            // Center + natural blink + signature eyebrow-up/eyebrow-down smirk smile
            launch { autoGazeX.animateTo(0f, lookSpring) }
            launch { autoGazeY.animateTo(0f, lookSpring) }
            delay(110)
            blinkAnim.animateTo(1f, tween(75))
            blinkAnim.animateTo(0f, tween(115))
            launch { smirkAnim.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 380f)) }
            launch { smileBoostAnim.animateTo(0.9f, spring(dampingRatio = 0.5f, stiffness = 380f)) }
            delay(900)
            if (pose != MascotPose.SmirkBadge) {
                launch { smirkAnim.animateTo(0.45f, tween(500, easing = FastOutSlowInEasing)) }
            }
            smileBoostAnim.animateTo(
                if (pose == MascotPose.SmirkBadge) 0.45f else 0f,
                tween(500, easing = FastOutSlowInEasing),
            )
        }
    }

    // Ongoing subtle idle life: natural blinks & gentle curiosity glances when not actively tracked
    LaunchedEffect(pose, interactive) {
        if (!interactive) return@LaunchedEffect
        var cycle = 0
        delay(2200)
        while (true) {
            blinkAnim.animateTo(1f, tween(75))
            blinkAnim.animateTo(0f, tween(110))
            if (cycle % 2 == 0) {
                val glanceX = if (cycle % 4 == 0) 0.45f else -0.45f
                val glanceY = if (cycle % 3 == 0) -0.25f else 0.12f
                launch { autoGazeX.animateTo(glanceX, spring(stiffness = 220f)) }
                launch { autoGazeY.animateTo(glanceY, spring(stiffness = 220f)) }
                delay(700)
                launch { autoGazeX.animateTo(0f, spring(stiffness = 180f)) }
                launch { autoGazeY.animateTo(0f, spring(stiffness = 180f)) }
            }
            cycle++
            delay(2700L + (cycle % 3) * 450L)
        }
    }

    // External reaction trigger (e.g. PIN digits pressed or error shake in Vault)
    LaunchedEffect(reactionTrigger, isErrorState) {
        if (reactionTrigger > 0) {
            if (isErrorState) {
                launch {
                    tiltDegrees.animateTo(-9f, spring(stiffness = 800f))
                    tiltDegrees.animateTo(9f, spring(stiffness = 800f))
                    tiltDegrees.animateTo(-6f, spring(stiffness = 800f))
                    tiltDegrees.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 420f))
                }
                launch {
                    smirkAnim.animateTo(-0.4f, spring(stiffness = 450f))
                    delay(800)
                    smirkAnim.animateTo(0.45f, tween(350))
                }
            } else {
                launch {
                    bounceScaleY.snapTo(0.92f)
                    bounceScaleX.snapTo(1.06f)
                    launch { bounceScaleY.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 420f)) }
                    bounceScaleX.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 420f))
                }
            }
        }
    }

    // Gentle idle breathing motion
    val infiniteTransition = rememberInfiniteTransition(label = "mascot_idle")
    val breathScale by
        infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 1.018f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "mascot_breath",
        )

    val combinedTargetX =
        when {
            hasLocalTouch > 0 -> localTouchGazeX
            gazeX != 0f -> (gazeX + autoGazeX.value * 0.25f).coerceIn(-1f, 1f)
            else -> autoGazeX.value
        }
    val combinedTargetY =
        when {
            hasLocalTouch > 0 -> localTouchGazeY
            gazeY != 0f -> (gazeY + autoGazeY.value * 0.25f).coerceIn(-1f, 1f)
            else -> autoGazeY.value
        }

    val springSpec = spring<Float>(dampingRatio = 0.72f, stiffness = 340f)
    val animatedGazeX by
        animateFloatAsState(
            targetValue = combinedTargetX.coerceIn(-1f, 1f),
            animationSpec = springSpec,
            label = "mascot_gaze_x",
        )
    val animatedGazeY by
        animateFloatAsState(
            targetValue = combinedTargetY.coerceIn(-1f, 1f),
            animationSpec = springSpec,
            label = "mascot_gaze_y",
        )

    val mascotOrange = MaterialTheme.betterTubeColors.accent
    val canvasBlack = MaterialTheme.colorScheme.background
    val eyeWhite = BetterTubeColors.MascotEyeWhite
    val pupilBlack = BetterTubeColors.MascotPupilBlack

    val semanticsModifier =
        if (contentDescription != null) {
            Modifier.semantics { this.contentDescription = contentDescription }
        } else {
            Modifier
        }

    val touchModifier =
        if (interactive) {
            Modifier
                .onSizeChanged { canvasSize = it }
                .pointerInput(pose, onTap) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        var maxTravel = 0f
                        val w = canvasSize.width.coerceAtLeast(1).toFloat()
                        val h = canvasSize.height.coerceAtLeast(1).toFloat()
                        hasLocalTouch = 1
                        localTouchGazeX = ((startPos.x / w) * 2f - 1f).coerceIn(-1f, 1f)
                        localTouchGazeY = ((startPos.y / h) * 2f - 1f).coerceIn(-1f, 1f)

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            val dist = hypot(change.position.x - startPos.x, change.position.y - startPos.y)
                            if (dist > maxTravel) maxTravel = dist
                            localTouchGazeX = ((change.position.x / w) * 2f - 1f).coerceIn(-1f, 1f)
                            localTouchGazeY = ((change.position.y / h) * 2f - 1f).coerceIn(-1f, 1f)
                            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                if (maxTravel < 28f) {
                                    triggerBoopReaction()
                                    onTap?.invoke()
                                }
                                break
                            }
                        }
                        scope.launch {
                            delay(550)
                            hasLocalTouch = 0
                        }
                    }
                }
        } else {
            Modifier
        }

    Canvas(
        modifier =
            modifier
                .then(semanticsModifier)
                .then(touchModifier)
    ) {
        val sx = bounceScaleX.value * breathScale
        val sy = bounceScaleY.value * breathScale
        val pivot =
            when (pose) {
                MascotPose.Hero,
                MascotPose.Peeking,
                MascotPose.GrippingSheet -> Offset(size.width * 0.5f, size.height)
                else -> Offset(size.width * 0.5f, size.height * 0.5f)
            }

        if (sparkleBurst.value > 0.01f) {
            drawTapSparkles(
                accent = mascotOrange,
                progress = sparkleBurst.value,
                center = Offset(size.width * 0.5f, size.height * 0.42f),
                radius = minOf(size.width, size.height) * 0.52f,
            )
        }

        rotate(degrees = tiltDegrees.value + (animatedGazeX * 2.2f), pivot = pivot) {
            scale(scaleX = sx, scaleY = sy, pivot = pivot) {
                when (pose) {
                    MascotPose.Hero ->
                        drawHeroMascot(
                            bodyColor = mascotOrange,
                            eyeWhite = eyeWhite,
                            pupilColor = pupilBlack,
                            gazeX = animatedGazeX,
                            gazeY = animatedGazeY,
                            blink = blinkAnim.value,
                            smirk = smirkAnim.value,
                            smileBoost = smileBoostAnim.value,
                        )

                    MascotPose.Peeking ->
                        drawPeekingMascot(
                            bodyColor = mascotOrange,
                            eyeWhite = eyeWhite,
                            pupilColor = pupilBlack,
                            gazeX = animatedGazeX,
                            gazeY = animatedGazeY,
                            blink = blinkAnim.value,
                            smirk = smirkAnim.value,
                            smileBoost = smileBoostAnim.value,
                            withPaws = false,
                        )

                    MascotPose.GrippingSheet ->
                        drawPeekingMascot(
                            bodyColor = mascotOrange,
                            eyeWhite = eyeWhite,
                            pupilColor = pupilBlack,
                            gazeX = animatedGazeX,
                            gazeY = animatedGazeY,
                            blink = blinkAnim.value,
                            smirk = smirkAnim.value,
                            smileBoost = smileBoostAnim.value,
                            withPaws = true,
                        )

                    MascotPose.EyesCovered ->
                        drawEyesCoveredMascot(
                            bodyColor = mascotOrange,
                            eyeWhite = eyeWhite,
                            pupilColor = pupilBlack,
                            outlineDark = canvasBlack,
                            gazeX = animatedGazeX,
                            gazeY = animatedGazeY,
                            blink = blinkAnim.value,
                            smirk = smirkAnim.value,
                            pawPeek = pawPeekAnim.value,
                        )

                    MascotPose.DownloadBadge ->
                        drawBadgeMascot(
                            bodyColor = mascotOrange,
                            eyeWhite = eyeWhite,
                            pupilColor = pupilBlack,
                            badgeBg = canvasBlack,
                            gazeX = animatedGazeX,
                            gazeY = animatedGazeY,
                            blink = blinkAnim.value,
                            smirk = smirkAnim.value,
                            smileBoost = smileBoostAnim.value,
                        )

                    MascotPose.SmirkBadge ->
                        drawSmirkLogoMascot(
                            bodyColor = mascotOrange,
                            eyeWhite = eyeWhite,
                            pupilColor = pupilBlack,
                            gazeX = animatedGazeX,
                            gazeY = animatedGazeY,
                            blink = blinkAnim.value,
                            smirk = smirkAnim.value.coerceAtLeast(0.85f),
                            smileBoost = smileBoostAnim.value,
                        )
                }
            }
        }
    }
}

private fun mutableStateOfSize() = androidx.compose.runtime.mutableStateOf(IntSize.Zero)

/**
 * Full-screen OLED App-Open Mascot Showcase.
 * Appears smoothly when the app opens: the hero mascot executes a dynamic
 * Look Right -> Look Left -> Look Up -> Look Down -> One-Eyebrow Smirk Smile sequence,
 * tracks touch/taps, and then smoothly dissolves into the main app.
 */
@Composable
fun AppOpenMascotOverlay(
    visible: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(visible) {
        if (visible) {
            delay(2050L)
            onFinished()
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(340)) + scaleOut(targetScale = 1.06f, animationSpec = tween(340)),
        modifier = modifier,
    ) {
        val gazeController = rememberMascotGazeController()
        val accent = MaterialTheme.betterTubeColors.accent

        Box(
            modifier =
                Modifier.fillMaxSize()
                    .background(MaterialTheme.betterTubeColors.canvas)
                    .trackMascotGaze(gazeController)
                    .testTag("app_open_mascot_splash"),
            contentAlignment = Alignment.Center,
        ) {
            // Subtle warm tangerine radial halo on pure OLED black
            Box(
                modifier =
                    Modifier.size(340.dp)
                        .background(
                            Brush.radialGradient(
                                colors =
                                    listOf(
                                        accent.copy(alpha = 0.22f),
                                        accent.copy(alpha = 0.05f),
                                        Color.Transparent,
                                    )
                            )
                        )
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(24.dp),
            ) {
                BetterTubeMascot(
                    pose = MascotPose.SmirkBadge,
                    gazeX = gazeController.targetX,
                    gazeY = gazeController.targetY,
                    playEntranceChoreography = true,
                    onTap = onFinished,
                    contentDescription = stringResource(R.string.cd_mascot_hero),
                    modifier = Modifier.size(188.dp).testTag("app_open_mascot_character"),
                )

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text =
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) {
                                append("Better")
                            }
                            withStyle(SpanStyle(color = accent)) {
                                append("Tube")
                            }
                        },
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.6).sp,
                )
            }
        }
    }
}

private fun DrawScope.drawTapSparkles(
    accent: Color,
    progress: Float,
    center: Offset,
    radius: Float,
) {
    val alpha = (1f - progress).coerceIn(0f, 1f)
    val count = 8
    val innerR = radius * (0.65f + progress * 0.45f)
    val outerR = innerR + radius * 0.16f * (1f - progress * 0.4f)
    for (i in 0 until count) {
        val angle = (i * (360f / count) + 15f) * (PI / 180.0)
        val start = Offset(
            center.x + (innerR * cos(angle)).toFloat(),
            center.y + (innerR * sin(angle)).toFloat(),
        )
        val end = Offset(
            center.x + (outerR * cos(angle)).toFloat(),
            center.y + (outerR * sin(angle)).toFloat(),
        )
        drawLine(
            color = accent.copy(alpha = alpha * 0.85f),
            start = start,
            end = end,
            strokeWidth = (radius * 0.045f).coerceAtLeast(2f),
            cap = StrokeCap.Round,
        )
    }
}

private fun buildScallopedArcPath(
    centerX: Float,
    centerY: Float,
    baseRadiusX: Float,
    baseRadiusY: Float,
    scallopDepth: Float,
    scallopCount: Int,
    startAngleDeg: Float,
    endAngleDeg: Float,
    closeToBottom: Boolean,
    bottomY: Float,
): Path {
    val path = Path()
    val totalSteps = scallopCount * 16
    for (i in 0..totalSteps) {
        val t = i.toFloat() / totalSteps
        val angleDeg = startAngleDeg + (endAngleDeg - startAngleDeg) * t
        val angleRad = angleDeg * (PI / 180.0)
        val wave = (1f + cos(t * scallopCount * 2.0 * PI).toFloat()) * 0.5f
        val rX = baseRadiusX + scallopDepth * wave
        val rY = baseRadiusY + scallopDepth * wave
        val x = centerX + (rX * cos(angleRad)).toFloat()
        val y = centerY + (rY * sin(angleRad)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    if (closeToBottom) {
        path.lineTo(centerX + baseRadiusX + scallopDepth, bottomY)
        path.lineTo(centerX - baseRadiusX - scallopDepth, bottomY)
        path.close()
    } else {
        path.close()
    }
    return path
}

private fun DrawScope.drawMascotEyes(
    leftEyeCenter: Offset,
    rightEyeCenter: Offset,
    eyeWidth: Float,
    eyeHeight: Float,
    eyeWhite: Color,
    pupilColor: Color,
    gazeX: Float,
    gazeY: Float,
    blink: Float = 0f,
    smirk: Float = 0.5f,
    drawBrows: Boolean = true,
    eyeOutlineColor: Color? = null,
) {
    val openFactor = (1f - blink.coerceIn(0f, 0.94f)).coerceAtLeast(0.08f)
    val effectiveEyeH = eyeHeight * openFactor
    val pupilW = eyeWidth * 0.52f
    val pupilH = (effectiveEyeH * 0.56f).coerceAtLeast(pupilW * 0.25f)
    val maxOffsetX = (eyeWidth - pupilW) * 0.36f
    val maxOffsetY = ((eyeHeight - eyeHeight * 0.56f) * 0.34f) * openFactor
    val dx = gazeX * maxOffsetX
    val dy = gazeY * maxOffsetY

    listOf(leftEyeCenter, rightEyeCenter).forEachIndexed { index, center ->
        val topLeft = Offset(center.x - eyeWidth / 2f, center.y - effectiveEyeH / 2f)
        drawOval(
            color = eyeWhite,
            topLeft = topLeft,
            size = Size(eyeWidth, effectiveEyeH),
        )
        if (eyeOutlineColor != null) {
            drawOval(
                color = eyeOutlineColor,
                topLeft = topLeft,
                size = Size(eyeWidth, effectiveEyeH),
                style = Stroke(width = eyeWidth * 0.06f),
            )
        }
        val pupilTopLeft =
            Offset(
                center.x - pupilW / 2f + dx,
                center.y - pupilH / 2f + dy,
            )
        drawOval(
            color = pupilColor,
            topLeft = pupilTopLeft,
            size = Size(pupilW, pupilH),
        )
        if (openFactor > 0.35f) {
            drawCircle(
                color = eyeWhite.copy(alpha = 0.9f),
                radius = pupilW * 0.16f,
                center = Offset(pupilTopLeft.x + pupilW * 0.34f, pupilTopLeft.y + pupilH * 0.30f),
            )
        }

        if (drawBrows) {
            val browStroke = (eyeWidth * 0.15f).coerceAtLeast(1.8f)
            val isLeft = index == 0
            // Signature smirk: one eyebrow raised up, one eyebrow tilted gently down!
            val smirkVal = smirk.coerceIn(-0.6f, 1.2f)
            val lift = if (isLeft) smirkVal * eyeHeight * 0.16f else -smirkVal * eyeHeight * 0.04f
            val arch = if (isLeft) eyeHeight * (0.16f + smirkVal * 0.12f) else eyeHeight * (0.12f - smirkVal * 0.10f)
            val tilt = if (isLeft) -eyeHeight * 0.04f else smirkVal * eyeHeight * 0.12f
            val baseY = center.y - eyeHeight * 0.58f - lift
            val halfW = eyeWidth * 0.44f
            val browPath =
                Path().apply {
                    moveTo(center.x - halfW, baseY + tilt)
                    quadraticTo(
                        center.x,
                        baseY - arch,
                        center.x + halfW,
                        baseY - tilt,
                    )
                }
            drawPath(
                path = browPath,
                color = pupilColor,
                style = Stroke(width = browStroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

private fun DrawScope.drawMascotSmile(
    centerX: Float,
    mouthY: Float,
    mouthWidth: Float,
    strokeWidth: Float,
    color: Color,
    smirk: Float,
    smileBoost: Float,
) {
    val boost = smileBoost.coerceIn(0f, 1.2f)
    val curveDepth = mouthWidth * (0.34f + boost * 0.18f)
    val leftShift = if (smirk >= 0f) -mouthWidth * 0.45f else -mouthWidth * 0.5f
    val rightLift = mouthWidth * (0.10f + smirk.coerceAtLeast(0f) * 0.14f)
    val smilePath =
        Path().apply {
            moveTo(centerX + leftShift, mouthY + mouthWidth * 0.04f)
            quadraticTo(
                centerX + mouthWidth * 0.04f,
                mouthY + curveDepth,
                centerX + mouthWidth * 0.52f,
                mouthY - rightLift,
            )
        }
    drawPath(
        path = smilePath,
        color = color,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawHeroMascot(
    bodyColor: Color,
    eyeWhite: Color,
    pupilColor: Color,
    gazeX: Float,
    gazeY: Float,
    blink: Float,
    smirk: Float,
    smileBoost: Float,
) {
    val w = size.width
    val h = size.height
    val centerX = w * 0.5f
    val centerY = h * 0.56f
    val radiusX = w * 0.45f
    val radiusY = h * 0.45f
    val scallopDepth = w * 0.036f

    val bodyPath =
        buildScallopedArcPath(
            centerX = centerX,
            centerY = centerY,
            baseRadiusX = radiusX,
            baseRadiusY = radiusY,
            scallopDepth = scallopDepth,
            scallopCount = 15,
            startAngleDeg = 185f,
            endAngleDeg = 355f,
            closeToBottom = true,
            bottomY = h * 1.05f,
        )
    drawPath(path = bodyPath, color = bodyColor)

    val eyeW = w * 0.165f
    val eyeH = w * 0.245f
    val eyeY = centerY - radiusY * 0.22f
    val eyeSpread = w * 0.108f
    drawMascotEyes(
        leftEyeCenter = Offset(centerX - eyeSpread, eyeY),
        rightEyeCenter = Offset(centerX + eyeSpread, eyeY),
        eyeWidth = eyeW,
        eyeHeight = eyeH,
        eyeWhite = eyeWhite,
        pupilColor = pupilColor,
        gazeX = gazeX,
        gazeY = gazeY,
        blink = blink,
        smirk = smirk,
        drawBrows = true,
    )

    drawMascotSmile(
        centerX = centerX + w * 0.03f,
        mouthY = centerY + radiusY * 0.08f,
        mouthWidth = w * 0.21f,
        strokeWidth = w * 0.025f,
        color = pupilColor,
        smirk = smirk,
        smileBoost = smileBoost,
    )
}

private fun DrawScope.drawPeekingMascot(
    bodyColor: Color,
    eyeWhite: Color,
    pupilColor: Color,
    gazeX: Float,
    gazeY: Float,
    blink: Float,
    smirk: Float,
    smileBoost: Float,
    withPaws: Boolean,
) {
    val w = size.width
    val h = size.height
    val centerX = w * 0.5f
    val domeBottom = if (withPaws) h * 0.90f else h
    val radiusX = w * 0.37f
    val radiusY = domeBottom * 0.78f
    val scallopDepth = w * 0.034f

    val domePath =
        buildScallopedArcPath(
            centerX = centerX,
            centerY = domeBottom,
            baseRadiusX = radiusX,
            baseRadiusY = radiusY,
            scallopDepth = scallopDepth,
            scallopCount = 13,
            startAngleDeg = 182f,
            endAngleDeg = 358f,
            closeToBottom = true,
            bottomY = domeBottom,
        )
    drawPath(path = domePath, color = bodyColor)

    val eyeW = w * 0.135f
    val eyeH = domeBottom * 0.32f
    val eyeY = domeBottom - radiusY * 0.44f
    val eyeSpread = w * 0.088f
    drawMascotEyes(
        leftEyeCenter = Offset(centerX - eyeSpread, eyeY),
        rightEyeCenter = Offset(centerX + eyeSpread, eyeY),
        eyeWidth = eyeW,
        eyeHeight = eyeH,
        eyeWhite = eyeWhite,
        pupilColor = pupilColor,
        gazeX = gazeX,
        gazeY = gazeY,
        blink = blink,
        smirk = smirk,
        drawBrows = true,
    )

    drawMascotSmile(
        centerX = centerX + w * 0.02f,
        mouthY = domeBottom - radiusY * 0.16f,
        mouthWidth = w * 0.15f,
        strokeWidth = w * 0.022f,
        color = pupilColor,
        smirk = smirk,
        smileBoost = smileBoost,
    )

    if (withPaws) {
        val pawW = w * 0.15f
        val pawH = h * 0.24f
        val pawY = domeBottom - pawH * 0.42f
        val leftPawX = centerX - radiusX * 0.82f
        val rightPawX = centerX + radiusX * 0.82f - pawW
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(leftPawX, pawY),
            size = Size(pawW, pawH),
            cornerRadius = CornerRadius(pawW * 0.48f, pawW * 0.48f),
        )
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(rightPawX, pawY),
            size = Size(pawW, pawH),
            cornerRadius = CornerRadius(pawW * 0.48f, pawW * 0.48f),
        )
        listOf(leftPawX, rightPawX).forEach { px ->
            drawLine(
                color = pupilColor.copy(alpha = 0.55f),
                start = Offset(px + pawW * 0.35f, pawY + pawH * 0.30f),
                end = Offset(px + pawW * 0.35f, pawY + pawH * 0.75f),
                strokeWidth = w * 0.014f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = pupilColor.copy(alpha = 0.55f),
                start = Offset(px + pawW * 0.65f, pawY + pawH * 0.30f),
                end = Offset(px + pawW * 0.65f, pawY + pawH * 0.75f),
                strokeWidth = w * 0.014f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawEyesCoveredMascot(
    bodyColor: Color,
    eyeWhite: Color,
    pupilColor: Color,
    outlineDark: Color,
    gazeX: Float,
    gazeY: Float,
    blink: Float,
    smirk: Float,
    pawPeek: Float,
) {
    val w = size.width
    val h = size.height
    val centerX = w * 0.48f
    val centerY = h * 0.54f
    val radius = minOf(w, h) * 0.40f
    val scallopDepth = radius * 0.095f

    val bodyPath =
        buildScallopedArcPath(
            centerX = centerX,
            centerY = centerY,
            baseRadiusX = radius,
            baseRadiusY = radius * 0.94f,
            scallopDepth = scallopDepth,
            scallopCount = 18,
            startAngleDeg = 180f,
            endAngleDeg = 360f,
            closeToBottom = true,
            bottomY = centerY + radius * 0.56f,
        )
    drawPath(path = bodyPath, color = bodyColor)

    val eyeW = radius * 0.38f
    val eyeH = radius * 0.52f
    val eyeY = centerY - radius * 0.16f
    val eyeSpread = radius * 0.25f
    drawMascotEyes(
        leftEyeCenter = Offset(centerX - eyeSpread, eyeY),
        rightEyeCenter = Offset(centerX + eyeSpread, eyeY),
        eyeWidth = eyeW,
        eyeHeight = eyeH,
        eyeWhite = eyeWhite,
        pupilColor = pupilColor,
        gazeX = gazeX,
        gazeY = gazeY,
        blink = blink,
        smirk = smirk,
        drawBrows = true,
    )

    // Raised paws covering lower cheeks while eyes playfully peek above (spreads slightly on tap!)
    val pawW = radius * 0.42f
    val pawH = radius * 0.44f
    val pawTop = eyeY + eyeH * (0.24f + pawPeek * 0.16f)
    val leftPawX = centerX - eyeSpread - pawW * 0.56f - pawPeek * radius * 0.14f
    val rightPawX = centerX + eyeSpread - pawW * 0.44f + pawPeek * radius * 0.14f
    listOf(leftPawX, rightPawX).forEach { px ->
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(px, pawTop),
            size = Size(pawW, pawH),
            cornerRadius = CornerRadius(pawW * 0.45f, pawW * 0.45f),
        )
        drawRoundRect(
            color = outlineDark,
            topLeft = Offset(px, pawTop),
            size = Size(pawW, pawH),
            cornerRadius = CornerRadius(pawW * 0.45f, pawW * 0.45f),
            style = Stroke(width = w * 0.018f),
        )
    }

    // Crisp orange circular lock badge at bottom-right
    val badgeCenter = Offset(centerX + radius * 0.72f, centerY + radius * 0.38f)
    val badgeRadius = radius * 0.30f
    drawCircle(color = outlineDark, radius = badgeRadius * 1.18f, center = badgeCenter)
    drawCircle(color = bodyColor, radius = badgeRadius, center = badgeCenter)

    val lockW = badgeRadius * 0.86f
    val lockH = badgeRadius * 0.68f
    drawArc(
        color = eyeWhite,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(badgeCenter.x - lockW * 0.34f, badgeCenter.y - lockH * 0.85f),
        size = Size(lockW * 0.68f, lockH * 0.75f),
        style = Stroke(width = badgeRadius * 0.16f, cap = StrokeCap.Round),
    )
    drawRoundRect(
        color = eyeWhite,
        topLeft = Offset(badgeCenter.x - lockW * 0.5f, badgeCenter.y - lockH * 0.25f),
        size = Size(lockW, lockH),
        cornerRadius = CornerRadius(lockW * 0.18f, lockW * 0.18f),
    )
}

private fun DrawScope.drawBadgeMascot(
    bodyColor: Color,
    eyeWhite: Color,
    pupilColor: Color,
    badgeBg: Color,
    gazeX: Float,
    gazeY: Float,
    blink: Float,
    smirk: Float,
    smileBoost: Float,
) {
    val w = size.width
    val h = size.height
    val centerX = w * 0.46f
    val centerY = h * 0.52f
    val radius = minOf(w, h) * 0.38f
    val scallopDepth = radius * 0.09f

    val bodyPath =
        buildScallopedArcPath(
            centerX = centerX,
            centerY = centerY,
            baseRadiusX = radius,
            baseRadiusY = radius,
            scallopDepth = scallopDepth,
            scallopCount = 20,
            startAngleDeg = 0f,
            endAngleDeg = 360f,
            closeToBottom = false,
            bottomY = centerY + radius,
        )
    drawPath(path = bodyPath, color = bodyColor)

    val eyeW = radius * 0.34f
    val eyeH = radius * 0.46f
    val eyeY = centerY - radius * 0.14f
    val eyeSpread = radius * 0.22f
    drawMascotEyes(
        leftEyeCenter = Offset(centerX - eyeSpread, eyeY),
        rightEyeCenter = Offset(centerX + eyeSpread, eyeY),
        eyeWidth = eyeW,
        eyeHeight = eyeH,
        eyeWhite = eyeWhite,
        pupilColor = pupilColor,
        gazeX = gazeX,
        gazeY = gazeY,
        blink = blink,
        smirk = smirk,
        drawBrows = true,
    )

    drawMascotSmile(
        centerX = centerX + radius * 0.04f,
        mouthY = centerY + radius * 0.24f,
        mouthWidth = radius * 0.46f,
        strokeWidth = radius * 0.088f,
        color = pupilColor,
        smirk = smirk,
        smileBoost = smileBoost,
    )

    // Download badge circle on bottom-right
    val badgeCenter = Offset(centerX + radius * 0.72f, centerY + radius * 0.42f)
    val badgeRadius = radius * 0.34f
    drawCircle(color = badgeBg, radius = badgeRadius * 1.15f, center = badgeCenter)
    drawCircle(color = bodyColor, radius = badgeRadius, center = badgeCenter)
    drawCircle(
        color = eyeWhite,
        radius = badgeRadius * 0.86f,
        center = badgeCenter,
        style = Stroke(width = badgeRadius * 0.12f),
    )
    val arrowLen = badgeRadius * 0.44f
    drawLine(
        color = eyeWhite,
        start = Offset(badgeCenter.x, badgeCenter.y - arrowLen),
        end = Offset(badgeCenter.x, badgeCenter.y + arrowLen * 0.85f),
        strokeWidth = badgeRadius * 0.16f,
        cap = StrokeCap.Round,
    )
    val chevron =
        Path().apply {
            moveTo(badgeCenter.x - arrowLen * 0.65f, badgeCenter.y + arrowLen * 0.25f)
            lineTo(badgeCenter.x, badgeCenter.y + arrowLen * 0.90f)
            lineTo(badgeCenter.x + arrowLen * 0.65f, badgeCenter.y + arrowLen * 0.25f)
        }
    drawPath(
        path = chevron,
        color = eyeWhite,
        style = Stroke(width = badgeRadius * 0.16f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawSmirkLogoMascot(
    bodyColor: Color,
    eyeWhite: Color,
    pupilColor: Color,
    gazeX: Float,
    gazeY: Float,
    blink: Float,
    smirk: Float,
    smileBoost: Float,
) {
    val w = size.width
    val h = size.height
    val centerX = w * 0.5f
    val centerY = h * 0.5f
    val radius = minOf(w, h) * 0.43f
    val scallopDepth = radius * 0.11f

    val bodyPath =
        buildScallopedArcPath(
            centerX = centerX,
            centerY = centerY,
            baseRadiusX = radius,
            baseRadiusY = radius,
            scallopDepth = scallopDepth,
            scallopCount = 16,
            startAngleDeg = 0f,
            endAngleDeg = 360f,
            closeToBottom = false,
            bottomY = centerY + radius,
        )
    drawPath(path = bodyPath, color = bodyColor)

    val eyeW = radius * 0.34f
    val eyeH = radius * 0.44f
    val eyeY = centerY - radius * 0.10f
    val eyeSpread = radius * 0.23f
    drawMascotEyes(
        leftEyeCenter = Offset(centerX - eyeSpread, eyeY),
        rightEyeCenter = Offset(centerX + eyeSpread, eyeY),
        eyeWidth = eyeW,
        eyeHeight = eyeH,
        eyeWhite = eyeWhite,
        pupilColor = pupilColor,
        gazeX = gazeX,
        gazeY = gazeY,
        blink = blink,
        smirk = smirk,
        drawBrows = true,
    )

    drawMascotSmile(
        centerX = centerX + radius * 0.03f,
        mouthY = centerY + radius * 0.28f,
        mouthWidth = radius * 0.48f,
        strokeWidth = (radius * 0.095f).coerceAtLeast(1.8f),
        color = pupilColor,
        smirk = smirk,
        smileBoost = smileBoost,
    )
}

@Preview(showBackground = true)
@Composable
private fun BetterTubeMascotPosesPreview() {
    BetterTubeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Box(modifier = Modifier.fillMaxSize()) {
                BetterTubeMascot(
                    pose = MascotPose.SmirkBadge,
                    modifier = Modifier.size(220.dp),
                )
            }
        }
    }
}
