package com.bettertube.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GppBad
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import kotlinx.coroutines.launch

private const val ONBOARDING_PAGE_COUNT = 5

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
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { ONBOARDING_PAGE_COUNT })
    val scope = rememberCoroutineScope()
    val gazeController = rememberMascotGazeController(initialX = 0.06f, initialY = -0.04f)
    val accent = MaterialTheme.betterTubeColors.accent

    Surface(
        modifier =
            modifier
                .fillMaxSize()
                .trackMascotGaze(gazeController)
                .testTag("first_launch_welcome_dialog"),
        color = MaterialTheme.betterTubeColors.canvas,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .widthIn(max = 600.dp)
                        .align(Alignment.Center)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Spacer(modifier = Modifier.height(4.dp))

                // Top segmented progress bar + step badge + Skip button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(ONBOARDING_PAGE_COUNT) { index ->
                            val isActive = index <= pagerState.currentPage
                            val barColor by
                                animateColorAsState(
                                    targetValue =
                                        if (isActive) accent else Color.White.copy(alpha = 0.16f),
                                    animationSpec = tween(220),
                                    label = "onboarding_step_color_$index",
                                )
                            Box(
                                modifier =
                                    Modifier.weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            scope.launch { pagerState.animateScrollToPage(index) }
                                        }
                                        .padding(vertical = 21.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(barColor)
                                )
                            }
                        }
                    }

                    TextButton(
                        onClick = onGetStarted,
                        modifier =
                            Modifier.heightIn(min = 48.dp).testTag("welcome_skip_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.welcome_skip),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier =
                        Modifier.fillMaxWidth()
                            .weight(1f)
                            .testTag("welcome_onboarding_pager"),
                ) { page ->
                    when (page) {
                        0 -> OnboardingOwnYourMediaPage(gazeController = gazeController)
                        1 -> OnboardingPlatformsPage()
                        2 -> OnboardingPlayStoreTruthPage()
                        3 -> OnboardingOrganizedVaultPage(gazeController = gazeController)
                        else -> OnboardingPlayerCommitmentPage(gazeController = gazeController)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Bottom navigation row
                val isLastPage = pagerState.currentPage == ONBOARDING_PAGE_COUNT - 1
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (pagerState.currentPage > 0) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        (pagerState.currentPage - 1).coerceAtLeast(0)
                                    )
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                            modifier =
                                Modifier.heightIn(min = 52.dp).testTag("welcome_back_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.welcome_back),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (isLastPage) {
                                onGetStarted()
                            } else {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = if (isLastPage) Color.White else accent,
                                contentColor = Color.Black,
                            ),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                        modifier =
                            Modifier.weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag(
                                    if (isLastPage) "welcome_get_started_button"
                                    else "welcome_next_button"
                                ),
                    ) {
                        Text(
                            text =
                                stringResource(
                                    if (isLastPage) R.string.welcome_get_started
                                    else R.string.welcome_next
                                ),
                            style =
                                MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!isLastPage) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.welcome_footer_tagline),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(bottom = 24.dp)
                            .testTag("welcome_footer_tagline"),
                )
            }
        }
    }
}

@Composable
private fun OnboardingPageScaffold(
    eyebrow: String,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.14f),
            border =
                BorderStroke(
                    1.dp,
                    MaterialTheme.betterTubeColors.accent.copy(alpha = 0.4f),
                ),
        ) {
            Text(
                text = eyebrow,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.betterTubeColors.accent,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 6.dp),
        )

        Spacer(modifier = Modifier.height(18.dp))

        content()
    }
}

/** Screen 1: Loss aversion & Endowment effect */
@Composable
private fun OnboardingOwnYourMediaPage(
    gazeController: MascotGazeController,
) {
    var mascotTapCount by remember { mutableIntStateOf(0) }
    var compareBetterTube by rememberSaveable { mutableStateOf(true) }

    OnboardingPageScaffold(
        eyebrow = stringResource(R.string.onboarding_step1_eyebrow),
        title = stringResource(R.string.onboarding_step1_title),
        subtitle = stringResource(R.string.onboarding_step1_subtitle),
    ) {
        BetterTubeMascot(
            pose = MascotPose.Hero,
            gazeX = gazeController.targetX,
            gazeY = gazeController.targetY,
            interactive = true,
            playEntranceChoreography = true,
            reactionTrigger = mascotTapCount,
            onTap = { mascotTapCount++ },
            contentDescription = stringResource(R.string.cd_mascot_hero),
            modifier = Modifier.size(164.dp).testTag("welcome_mascot_hero"),
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Interactive framing comparison (Loss aversion vs Ownership)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.betterTubeColors.canvas),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OnboardingSegmentPill(
                        label = stringResource(R.string.onboarding_compare_streaming),
                        selected = !compareBetterTube,
                        onClick = { compareBetterTube = false },
                        modifier = Modifier.weight(1f),
                    )
                    OnboardingSegmentPill(
                        label = stringResource(R.string.onboarding_compare_bettertube),
                        selected = compareBetterTube,
                        onClick = { compareBetterTube = true },
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                val points =
                    if (compareBetterTube) {
                        listOf(
                            Icons.Outlined.CheckCircle to stringResource(R.string.onboarding_gain_1),
                            Icons.Outlined.CheckCircle to stringResource(R.string.onboarding_gain_2),
                            Icons.Outlined.CheckCircle to stringResource(R.string.onboarding_gain_3),
                        )
                    } else {
                        listOf(
                            Icons.Outlined.GppBad to stringResource(R.string.onboarding_loss_1),
                            Icons.Outlined.GppBad to stringResource(R.string.onboarding_loss_2),
                            Icons.Outlined.GppBad to stringResource(R.string.onboarding_loss_3),
                        )
                    }
                val iconTint =
                    if (compareBetterTube) Color(0xFF4ADE80) else MaterialTheme.colorScheme.error

                points.forEach { (icon, text) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

/** Screen 2: Multi-platform capture with interactive quality selector */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingPlatformsPage() {
    var selectedMode by rememberSaveable { mutableIntStateOf(0) } // 0 Video, 1 Audio, 2 Image
    val platforms =
        remember {
            listOf(
                PlatformId.YouTube,
                PlatformId.Instagram,
                PlatformId.TikTok,
                PlatformId.Facebook,
                PlatformId.TwitterX,
                PlatformId.Reddit,
                PlatformId.Twitch,
                PlatformId.SoundCloud,
            )
        }

    OnboardingPageScaffold(
        eyebrow = stringResource(R.string.onboarding_step2_eyebrow),
        title = stringResource(R.string.onboarding_step2_title),
        subtitle = stringResource(R.string.onboarding_step2_subtitle),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            platforms.forEach { platform ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.betterTubeColors.surfaceCard,
                    border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        PlatformLogo(platformId = platform, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = stringResource(R.string.onboarding_format_preview_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val modes =
                        listOf(
                            Icons.Outlined.VideoLibrary to stringResource(R.string.onboarding_mode_video),
                            Icons.Outlined.MusicNote to stringResource(R.string.onboarding_mode_audio),
                            Icons.Outlined.Image to stringResource(R.string.onboarding_mode_images),
                        )
                    modes.forEachIndexed { idx, (icon, label) ->
                        val active = selectedMode == idx
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color =
                                if (active) MaterialTheme.betterTubeColors.accent.copy(alpha = 0.16f)
                                else MaterialTheme.betterTubeColors.canvas,
                            border =
                                BorderStroke(
                                    1.dp,
                                    if (active) MaterialTheme.betterTubeColors.accent
                                    else MaterialTheme.betterTubeColors.borderSubtle,
                                ),
                            modifier =
                                Modifier.weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { selectedMode = idx },
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint =
                                        if (active) MaterialTheme.betterTubeColors.accent
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                val detail =
                    when (selectedMode) {
                        0 -> stringResource(R.string.onboarding_mode_video_detail)
                        1 -> stringResource(R.string.onboarding_mode_audio_detail)
                        else -> stringResource(R.string.onboarding_mode_images_detail)
                    }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Screen 3: Why BetterTube is NOT on Google Play (conflict of interest + $50 wasted on 2 bans + open stores) */
@Composable
private fun OnboardingPlayStoreTruthPage() {
    var showOpenStoresDiagram by rememberSaveable { mutableStateOf(false) }

    OnboardingPageScaffold(
        eyebrow = stringResource(R.string.onboarding_playstore_eyebrow),
        title = stringResource(R.string.onboarding_playstore_title),
        subtitle = stringResource(R.string.onboarding_playstore_subtitle),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.betterTubeColors.canvas),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OnboardingSegmentPill(
                        label = stringResource(R.string.onboarding_diagram_tab_conflict),
                        selected = !showOpenStoresDiagram,
                        onClick = { showOpenStoresDiagram = false },
                        modifier = Modifier.weight(1f),
                    )
                    OnboardingSegmentPill(
                        label = stringResource(R.string.onboarding_diagram_tab_open),
                        selected = showOpenStoresDiagram,
                        onClick = { showOpenStoresDiagram = true },
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                PlayStoreRelationshipDiagram(
                    showOpenStores = showOpenStoresDiagram,
                    modifier =
                        Modifier.fillMaxWidth()
                            .testTag("welcome_play_store_diagram"),
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatCalloutChip(
                        value = stringResource(R.string.onboarding_stat_bans_value),
                        label = stringResource(R.string.onboarding_stat_bans_label),
                        highlightColor = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    StatCalloutChip(
                        value = stringResource(R.string.onboarding_stat_wasted_value),
                        label = stringResource(R.string.onboarding_stat_wasted_label),
                        highlightColor = MaterialTheme.betterTubeColors.accent,
                        modifier = Modifier.weight(1f),
                    )
                    StatCalloutChip(
                        value = stringResource(R.string.onboarding_stat_control_value),
                        label = stringResource(R.string.onboarding_stat_control_label),
                        highlightColor = Color(0xFF4ADE80),
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text =
                        if (!showOpenStoresDiagram) {
                            stringResource(R.string.onboarding_playstore_explanation_conflict)
                        } else {
                            stringResource(R.string.onboarding_playstore_explanation_open)
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PlayStoreRelationshipDiagram(
    showOpenStores: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.betterTubeColors.accent
    val errorColor = MaterialTheme.colorScheme.error
    val openGreen = MaterialTheme.betterTubeColors.successGreen
    val neutralNode = Color(0xFF9CA3AF)

    AnimatedContent(
        targetState = showOpenStores,
        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(180)) },
        label = "diagram_mode",
        modifier = modifier,
    ) { openStoresMode ->
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!openStoresMode) {
                DiagramPillNode(
                    text = "Google LLC",
                    borderColor = neutralNode,
                    textColor = Color.White,
                )

                // Dedicated 3-way ownership connector strip between top node and row
                Canvas(modifier = Modifier.fillMaxWidth().height(34.dp)) {
                    val topCenter = Offset(size.width * 0.5f, 0f)
                    val targets =
                        listOf(
                            Offset(size.width * 0.16f, size.height),
                            Offset(size.width * 0.5f, size.height),
                            Offset(size.width * 0.84f, size.height),
                        )
                    targets.forEach { end ->
                        drawLine(
                            color = neutralNode.copy(alpha = 0.55f),
                            start = topCenter,
                            end = end,
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawCircle(
                            color = neutralNode.copy(alpha = 0.8f),
                            radius = 3.dp.toPx(),
                            center = end.copy(y = size.height - 2.dp.toPx()),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DiagramPillNode(
                        text = "YouTube",
                        borderColor = errorColor,
                        textColor = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    DiagramPillNode(
                        text = "Android",
                        borderColor = openGreen,
                        textColor = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    DiagramPillNode(
                        text = "Play Store",
                        borderColor = accent,
                        textColor = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                }

                // Dashed conflict lines converging cleanly to bottom ban summary banner
                Canvas(modifier = Modifier.fillMaxWidth().height(26.dp)) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    val leftStart = Offset(size.width * 0.16f, 0f)
                    val rightStart = Offset(size.width * 0.84f, 0f)
                    val mergeEnd = Offset(size.width * 0.5f, size.height)
                    drawLine(
                        color = errorColor.copy(alpha = 0.9f),
                        start = leftStart,
                        end = mergeEnd,
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = dash,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = errorColor.copy(alpha = 0.9f),
                        start = rightStart,
                        end = mergeEnd,
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = dash,
                        cap = StrokeCap.Round,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = errorColor.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, errorColor.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_diagram_banned_caption),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = errorColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            } else {
                DiagramPillNode(
                    text = "BetterTube APK",
                    borderColor = accent,
                    textColor = Color.White,
                )

                // Dedicated 3-way distribution tree strip
                Canvas(modifier = Modifier.fillMaxWidth().height(34.dp)) {
                    val topCenter = Offset(size.width * 0.5f, 0f)
                    val targets =
                        listOf(
                            Offset(size.width * 0.16f, size.height),
                            Offset(size.width * 0.5f, size.height),
                            Offset(size.width * 0.84f, size.height),
                        )
                    targets.forEach { end ->
                        drawLine(
                            color = openGreen.copy(alpha = 0.8f),
                            start = topCenter,
                            end = end,
                            strokeWidth = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                        drawCircle(
                            color = openGreen,
                            radius = 3.dp.toPx(),
                            center = end.copy(y = size.height - 2.dp.toPx()),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DiagramPillNode(
                        text = "GitHub",
                        borderColor = openGreen,
                        textColor = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    DiagramPillNode(
                        text = "Direct Web",
                        borderColor = openGreen,
                        textColor = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    DiagramPillNode(
                        text = "Alt Stores",
                        borderColor = openGreen,
                        textColor = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(26.dp))

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = openGreen.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, openGreen.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_diagram_open_caption),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = openGreen,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagramPillNode(
    text: String,
    borderColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.betterTubeColors.canvas,
        border = BorderStroke(1.5.dp, borderColor),
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = textColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StatCalloutChip(
    value: String,
    label: String,
    highlightColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.betterTubeColors.canvas,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = highlightColor,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

/** Screen 4: Clean Organized Storage (/storage/emulated/0/BetterTube/...) + AES-256 Vault */
@Composable
private fun OnboardingOrganizedVaultPage(
    gazeController: MascotGazeController,
) {
    var vaultTapCount by remember { mutableIntStateOf(0) }

    OnboardingPageScaffold(
        eyebrow = stringResource(R.string.onboarding_step4_eyebrow),
        title = stringResource(R.string.onboarding_step4_title),
        subtitle = stringResource(R.string.onboarding_step4_subtitle),
    ) {
        BetterTubeMascot(
            pose = MascotPose.EyesCovered,
            gazeX = gazeController.targetX,
            gazeY = gazeController.targetY,
            interactive = true,
            reactionTrigger = vaultTapCount,
            onTap = { vaultTapCount++ },
            contentDescription = stringResource(R.string.cd_mascot_hero),
            modifier = Modifier.size(124.dp),
        )

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FolderTreeRow(
                    icon = Icons.Outlined.Folder,
                    title = "/storage/emulated/0/BetterTube",
                    subtitle = stringResource(R.string.onboarding_folder_root_desc),
                    highlight = true,
                )
                FolderTreeRow(
                    icon = Icons.Outlined.VideoLibrary,
                    title = "BetterTubeVideos",
                    subtitle = stringResource(R.string.onboarding_folder_videos_desc),
                )
                FolderTreeRow(
                    icon = Icons.Outlined.MusicNote,
                    title = "BetterTubeAudios",
                    subtitle = stringResource(R.string.onboarding_folder_audios_desc),
                )
                FolderTreeRow(
                    icon = Icons.Outlined.Image,
                    title = "BetterTubeImages",
                    subtitle = stringResource(R.string.onboarding_folder_images_desc),
                )
                FolderTreeRow(
                    icon = Icons.Outlined.Lock,
                    title = stringResource(R.string.onboarding_folder_vault_title),
                    subtitle = stringResource(R.string.onboarding_folder_vault_desc),
                )
            }
        }
    }
}

@Composable
private fun FolderTreeRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    highlight: Boolean = false,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (highlight) MaterialTheme.betterTubeColors.accent.copy(alpha = 0.12f)
                    else MaterialTheme.betterTubeColors.canvas
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint =
                if (highlight) MaterialTheme.betterTubeColors.accent
                else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Screen 5: Built-in Media Player + Personalization goal chips & final Get Started CTA */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingPlayerCommitmentPage(
    gazeController: MascotGazeController,
) {
    var smirkTap by remember { mutableIntStateOf(0) }
    var selectedGoal by rememberSaveable { mutableIntStateOf(0) }
    val goals =
        listOf(
            stringResource(R.string.onboarding_goal_music),
            stringResource(R.string.onboarding_goal_videos),
            stringResource(R.string.onboarding_goal_vault),
            stringResource(R.string.onboarding_goal_offline),
        )

    OnboardingPageScaffold(
        eyebrow = stringResource(R.string.onboarding_step5_eyebrow),
        title = stringResource(R.string.onboarding_step5_title),
        subtitle = stringResource(R.string.onboarding_step5_subtitle),
    ) {
        BetterTubeMascot(
            pose = MascotPose.SmirkBadge,
            gazeX = gazeController.targetX,
            gazeY = gazeController.targetY,
            interactive = true,
            reactionTrigger = smirkTap,
            onTap = { smirkTap++ },
            contentDescription = stringResource(R.string.cd_mascot_hero),
            modifier = Modifier.size(120.dp),
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HighlightFeatureMiniCard(
                icon = Icons.Outlined.Equalizer,
                title = stringResource(R.string.onboarding_player_eq_title),
                modifier = Modifier.weight(1f),
            )
            HighlightFeatureMiniCard(
                icon = Icons.Outlined.PlayCircleOutline,
                title = stringResource(R.string.onboarding_player_video_title),
                modifier = Modifier.weight(1f),
            )
            HighlightFeatureMiniCard(
                icon = Icons.Outlined.Shield,
                title = stringResource(R.string.onboarding_player_privacy_title),
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.onboarding_goal_prompt),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            goals.forEachIndexed { index, label ->
                val selected = selectedGoal == index
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color =
                        if (selected) MaterialTheme.betterTubeColors.accent.copy(alpha = 0.18f)
                        else MaterialTheme.betterTubeColors.surfaceCard,
                    border =
                        BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.betterTubeColors.accent
                            else MaterialTheme.betterTubeColors.borderSubtle,
                        ),
                    modifier =
                        Modifier.heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { selectedGoal = index },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color =
                                if (selected) MaterialTheme.betterTubeColors.accent
                                else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HighlightFeatureMiniCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier =
                    Modifier.size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.betterTubeColors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.betterTubeColors.accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OnboardingSegmentPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) MaterialTheme.betterTubeColors.accent else Color.Transparent,
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (selected) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
