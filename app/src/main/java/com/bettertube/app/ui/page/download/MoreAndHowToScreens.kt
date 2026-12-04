package com.bettertube.app.ui.page.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bettertube.app.R
import com.bettertube.app.data.PlatformCatalog
import com.bettertube.app.data.PlatformInfo
import com.bettertube.app.ui.components.HowToStepIllustration
import com.bettertube.app.ui.components.PlatformLogo
import com.bettertube.app.ui.components.PrimaryButton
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
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("more_platforms_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items = platforms, key = { it.id.name }) { platform ->
            PlatformGuideCard(
                platform = platform,
                onClick = { onPlatformClick(platform) },
                onBrowseClick = { onOpenPlatformInBrowser(platform) },
            )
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
    val cardShape = RoundedCornerShape(16.dp)

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(cardShape)
                .clickable(
                    role = Role.Button,
                    onClick = onBrowseClick,
                )
                .testTag("platform_card_$tagKey"),
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(132.dp)) {
            Column(
                modifier =
                    Modifier.align(Alignment.CenterStart)
                        .padding(start = 20.dp, end = 120.dp, top = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = platformName,
                        style =
                            MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Medium
                            ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.betterTubeColors.accent,
                        modifier =
                            Modifier.heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable(role = Role.Button, onClick = onClick)
                                .testTag("how_to_start_$tagKey"),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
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
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier =
                            Modifier.size(36.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable(role = Role.Button, onClick = onBrowseClick)
                                .testTag("browse_platform_$tagKey"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = stringResource(R.string.search_open_browser),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            PlatformLogo(
                platformId = platform.id,
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .offset(x = 10.dp, y = 14.dp)
                        .size(96.dp),
            )
        }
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.size(48.dp).testTag("how_to_back_button"),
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
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 0.dp,
            ) {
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
                            shape = RoundedCornerShape(50),
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("how_to_browse_in_app_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = null,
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
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = instruction,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        HowToStepIllustration(
            step = step,
            platformName = platformName,
        )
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
        Surface(color = MaterialTheme.colorScheme.background) {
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
