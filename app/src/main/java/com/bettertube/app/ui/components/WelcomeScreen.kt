package com.bettertube.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bettertube.app.R
import com.bettertube.app.data.PlatformCatalog
import com.bettertube.app.data.PlatformId
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors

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
    val showcasePlatforms =
        listOf(
            PlatformId.YouTube,
            PlatformId.Instagram,
            PlatformId.TikTok,
            PlatformId.Twitch,
            PlatformId.SoundCloud,
            PlatformId.Vimeo,
            PlatformId.Bandcamp,
            PlatformId.DailyMotion,
        )

    Surface(
        modifier = modifier.fillMaxSize().testTag("first_launch_welcome_dialog"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            EditorialPlatformBackdrop(modifier = Modifier.fillMaxSize())

            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .widthIn(max = 600.dp)
                        .align(Alignment.Center)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp),
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                // Top header: compact brand badge + ready-platforms pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BetterTubeBadge(modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text =
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onBackground)) {
                                    append("Better")
                                }
                                withStyle(SpanStyle(color = MaterialTheme.betterTubeColors.accent)) {
                                    append("Tube")
                                }
                            },
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.3).sp,
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.14f),
                        border =
                            BorderStroke(
                                1.dp,
                                MaterialTheme.betterTubeColors.accent.copy(alpha = 0.28f),
                            ),
                    ) {
                        Text(
                            text = stringResource(R.string.welcome_platforms_ready_badge),
                            style =
                                MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                            color = MaterialTheme.betterTubeColors.accent,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(26.dp))

                // Editorial hero headline
                Text(
                    text =
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = MaterialTheme.colorScheme.onBackground)) {
                                append(stringResource(R.string.welcome_headline_prefix))
                                append("\n")
                            }
                            withStyle(SpanStyle(color = MaterialTheme.betterTubeColors.accent)) {
                                append(stringResource(R.string.welcome_headline_brand))
                            }
                        },
                    style =
                        MaterialTheme.typography.displaySmall.copy(
                            fontSize = 34.sp,
                            lineHeight = 40.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.6).sp,
                        ),
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = stringResource(R.string.welcome_subtitle),
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Scrollable pillars + native platforms preview strip
                Column(
                    modifier =
                        Modifier.weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    WelcomePillarRow(
                        icon = Icons.Outlined.ContentPaste,
                        iconTint = MaterialTheme.betterTubeColors.accent,
                        title = stringResource(R.string.welcome_feature_1_title),
                        description = stringResource(R.string.welcome_feature_1_desc),
                    )
                    WelcomePillarRow(
                        icon = Icons.Outlined.Public,
                        iconTint = MaterialTheme.betterTubeColors.progressBlue,
                        title = stringResource(R.string.welcome_feature_2_title),
                        description = stringResource(R.string.welcome_feature_2_desc),
                    )
                    WelcomePillarRow(
                        icon = Icons.Outlined.Lock,
                        iconTint = MaterialTheme.betterTubeColors.successGreen,
                        title = stringResource(R.string.welcome_feature_3_title),
                        description = stringResource(R.string.welcome_feature_3_desc),
                    )

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border =
                            BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                            ),
                        modifier = Modifier.fillMaxWidth().testTag("welcome_platforms_strip"),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                showcasePlatforms.forEach { platform ->
                                    val platformLabel =
                                        PlatformCatalog.platforms
                                            .firstOrNull { it.id == platform }
                                            ?.let { stringResource(it.nameRes) }
                                            ?: platform.name
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier =
                                            Modifier.size(36.dp).semantics {
                                                contentDescription = platformLabel
                                            },
                                    ) {
                                        Box(
                                            modifier = Modifier.fillMaxSize().padding(7.dp),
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
                            Text(
                                text = stringResource(R.string.welcome_platforms_summary),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("welcome_platforms_summary"),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Bottom docked trust indicator + golden pill CTA
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.betterTubeColors.divider.copy(alpha = 0.6f),
                )
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.betterTubeColors.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.welcome_trust_line),
                        style =
                            MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium
                            ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                PrimaryButton(
                    text = stringResource(R.string.welcome_get_started),
                    onClick = onGetStarted,
                    testTag = "welcome_get_started_button",
                )

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun WelcomePillarRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = iconTint.copy(alpha = 0.16f),
            modifier = Modifier.padding(top = 2.dp).size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
