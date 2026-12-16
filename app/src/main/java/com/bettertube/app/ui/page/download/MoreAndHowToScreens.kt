package com.bettertube.app.ui.page.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bettertube.app.R
import com.bettertube.app.data.PlatformCatalog
import com.bettertube.app.data.PlatformInfo
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.HowToStepIllustration
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.components.PlatformLogo
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.components.rememberMascotGazeController
import com.bettertube.app.ui.components.trackMascotGaze
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.makeToast

@Composable
fun MorePlatformsTab(
    platforms: List<PlatformInfo>,
    onPlatformClick: (PlatformInfo) -> Unit,
    onOpenPlatformInBrowser: (PlatformInfo) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val gazeController = rememberMascotGazeController(initialX = 0f, initialY = 0.08f)

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.betterTubeColors.canvas)
                .trackMascotGaze(gazeController),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            BetterTubeMascot(
                pose = MascotPose.Peeking,
                gazeX = gazeController.targetX,
                gazeY = gazeController.targetY,
                contentDescription = stringResource(R.string.cd_mascot_hero),
                modifier =
                    Modifier.size(width = 96.dp, height = 46.dp)
                        .offset(y = 3.dp)
                        .testTag("more_platforms_mascot_header"),
            )
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.betterTubeColors.borderSubtle,
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().weight(1f).testTag("more_platforms_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "more_subtitle_banner") {
                Text(
                    text = stringResource(R.string.more_header_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
            items(items = platforms, key = { it.id.name }) { platform ->
                PlatformGuideCard(
                    platform = platform,
                    onClick = { onPlatformClick(platform) },
                    onBrowseClick = { onOpenPlatformInBrowser(platform) },
                )
            }
        }
    }
}

@Composable
private fun PlatformGuideCard(
    platform: PlatformInfo,
    onClick: () -> Unit,
    onBrowseClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val platformName = stringResource(platform.nameRes)
    val tagKey = platform.id.name.lowercase()
    val cardShape = RoundedCornerShape(20.dp)

    Surface(
        onClick = onBrowseClick,
        shape = cardShape,
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth().testTag("platform_card_$tagKey"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = platformName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (platform.supportsLive || platform.isNew) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (platform.isNew) {
                            PlatformStatusPill(
                                label = stringResource(R.string.more_badge_new),
                                containerColor = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.16f),
                                contentColor = MaterialTheme.betterTubeColors.accent,
                            )
                        }
                        if (platform.supportsLive) {
                            PlatformStatusPill(
                                label = stringResource(R.string.more_badge_live_vod),
                                containerColor = MaterialTheme.betterTubeColors.surfaceElevated,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        onClick = onClick,
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.betterTubeColors.accent,
                        tonalElevation = 0.dp,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("how_to_start_$tagKey"),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.how_to_start),
                                style =
                                    MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.betterTubeColors.onAccent,
                                maxLines = 1,
                            )
                        }
                    }

                    Surface(
                        onClick = onBrowseClick,
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.betterTubeColors.surfaceElevated,
                        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                        tonalElevation = 0.dp,
                        modifier = Modifier.size(48.dp).testTag("browse_platform_$tagKey"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = stringResource(R.string.search_open_browser),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.betterTubeColors.surfaceElevated,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                modifier = Modifier.size(64.dp),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    PlatformLogo(
                        platformId = platform.id,
                        contentDescription = platformName,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlatformStatusPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun HowToDownloadScreen(
    platform: PlatformInfo,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenInBrowser: ((PlatformInfo) -> Unit)? = null,
    onOpenPlatform: ((PlatformInfo, String) -> Unit)? = null,
) {
    BackHandler(onBack = onNavigateBack)
    val context = LocalContext.current
    val platformName = stringResource(platform.nameRes)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.betterTubeColors.canvas,
        topBar = {
            Column {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("how_to_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.how_to_download_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.betterTubeColors.borderSubtle,
                )
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.betterTubeColors.canvas,
                tonalElevation = 0.dp,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.betterTubeColors.borderSubtle,
                    )
                    Column(
                        modifier =
                            Modifier.fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (onOpenInBrowser != null) {
                            OutlinedButton(
                                onClick = { onOpenInBrowser(platform) },
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                                colors =
                                    ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.betterTubeColors.surfaceCard,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    ),
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                        .testTag("how_to_browse_in_app_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Public,
                                    contentDescription = null,
                                    tint = MaterialTheme.betterTubeColors.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.how_to_browse_in_app),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                        PrimaryButton(
                            text = stringResource(R.string.open_platform_button, platformName),
                            onClick = {
                                if (onOpenPlatform != null) {
                                    onOpenPlatform(platform, platformName)
                                } else {
                                    openPlatformApp(context, platform, platformName)
                                }
                            },
                            testTag = "how_to_open_platform_button",
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HowToStepSection(
                step = 1,
                instruction = stringResource(R.string.how_to_step_1, platformName),
                platformName = platformName,
            )

            HowToStepSection(
                step = 2,
                instruction = stringResource(R.string.how_to_step_2),
                platformName = platformName,
            )

            HowToStepSection(
                step = 3,
                instruction = stringResource(R.string.how_to_step_3),
                platformName = platformName,
            )

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun HowToStepSection(
    step: Int,
    instruction: String,
    platformName: String,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = instruction,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
            HowToStepIllustration(
                step = step,
                platformName = platformName,
            )
        }
    }
}

fun openPlatformApp(
    context: Context,
    platform: PlatformInfo,
    displayName: String,
) {
    val launchedApp =
        runCatching {
                val launchIntent =
                    context.packageManager.getLaunchIntentForPackage(platform.packageName)?.apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                if (launchIntent != null) {
                    context.startActivity(launchIntent)
                    true
                } else {
                    false
                }
            }
            .getOrDefault(false)

    if (launchedApp) return

    val openedBrowser =
        runCatching {
                val browserIntent =
                    Intent(Intent.ACTION_VIEW, Uri.parse(platform.fallbackUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                context.startActivity(browserIntent)
                true
            }
            .getOrDefault(false)

    if (!openedBrowser) {
        context.makeToast(context.getString(R.string.open_platform_failed, displayName))
    }
}

@Preview(showBackground = true)
@Composable
private fun MorePlatformsTabPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.betterTubeColors.canvas) {
            MorePlatformsTab(
                platforms = PlatformCatalog.platforms,
                onPlatformClick = {},
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HowToDownloadScreenPreview() {
    BetterTubeTheme(darkTheme = true) {
        HowToDownloadScreen(
            platform = PlatformCatalog.platforms.first(),
            onNavigateBack = {},
            onOpenPlatform = { _, _ -> },
        )
    }
}
