package com.bettertube.app.ui.page.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterTubeBadge
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.BugReportChoiceDialog
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.ui.components.NotchedHeroCard
import com.bettertube.app.ui.components.UserJotFooterLinksRow
import com.bettertube.app.ui.components.UserJotWidgetView
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.AccountAuthManager
import com.bettertube.app.util.UserJotManager

@Composable
fun SendFeedbackScreen(
    ytDlpVersion: String = "",
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accountState by AccountAuthManager.accountState.collectAsStateWithLifecycle()
    var showBugDialog by rememberSaveable { mutableStateOf(false) }

    if (showBugDialog) {
        BugReportChoiceDialog(
            onDismiss = { showBugDialog = false },
            errorMessage = if (ytDlpVersion.isNotBlank()) "yt-dlp: $ytDlpVersion" else "",
        )
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        SettingsTopBar(
            title = stringResource(R.string.send_feedback_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "feedback_back_button",
        )

        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Hero Notched Hub Card with Mascot peeking behind right shoulder
            Box(modifier = Modifier.fillMaxWidth()) {
                BetterTubeMascot(
                    pose = MascotPose.Peeking,
                    contentDescription = stringResource(R.string.cd_mascot_hero),
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .padding(end = 18.dp, top = 8.dp)
                            .size(width = 90.dp, height = 52.dp),
                )
                NotchedHeroCard(
                    badgeContent = {
                        BetterTubeBadge(modifier = Modifier.size(34.dp))
                    },
                    modifier = Modifier.testTag("userjot_hub_hero_card"),
                ) {
                    Text(
                        text = stringResource(R.string.userjot_hub_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.userjot_hub_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Action Card 1: Feedback board
            UserJotActionCard(
                title = stringResource(R.string.userjot_feedback_title),
                description = stringResource(R.string.userjot_feedback_desc),
                icon = Icons.AutoMirrored.Outlined.Comment,
                buttonLabel = stringResource(R.string.userjot_open_board),
                onClick = { UserJotManager.openFeedback(context) },
                testTag = "feedback_userjot_board_button",
            )

            // Action Card 2: Public Roadmap
            UserJotActionCard(
                title = stringResource(R.string.userjot_roadmap_title),
                description = stringResource(R.string.userjot_roadmap_desc),
                icon = Icons.Outlined.AltRoute,
                buttonLabel = stringResource(R.string.userjot_open_roadmap),
                onClick = { UserJotManager.openRoadmap(context) },
                testTag = "feedback_userjot_roadmap_button",
            )

            // Action Card 3: Product Updates
            UserJotActionCard(
                title = stringResource(R.string.userjot_updates_title),
                description = stringResource(R.string.userjot_updates_desc),
                icon = Icons.Outlined.Campaign,
                buttonLabel = stringResource(R.string.userjot_open_updates),
                onClick = { UserJotManager.openUpdates(context) },
                testTag = "feedback_userjot_updates_button",
            )

            // Bug reporting card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.08f),
                border = BorderStroke(1.5.dp, MaterialTheme.betterTubeColors.accent),
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(role = Role.Button, onClick = { showBugDialog = true })
                        .testTag("feedback_report_bug_button"),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.20f),
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.BugReport,
                                contentDescription = null,
                                tint = MaterialTheme.betterTubeColors.accent,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.bug_report_action),
                                style =
                                    MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.betterTubeColors.accent,
                            ) {
                                Text(
                                    text = stringResource(R.string.bug_report_userjot_badge),
                                    style =
                                        MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.ExtraBold
                                        ),
                                    color = MaterialTheme.betterTubeColors.onAccent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.bug_report_dialog_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Embedded UserJot Widget
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.betterTubeColors.surfaceCard,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth().testTag("userjot_embedded_widget_card"),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.userjot_widget_title),
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier.minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button) {
                                        UserJotManager.openFeedback(context)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.userjot_widget_open),
                                style =
                                    MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                color = MaterialTheme.betterTubeColors.link,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = MaterialTheme.betterTubeColors.link,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.userjot_widget_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.betterTubeColors.surfaceElevated,
                        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        UserJotWidgetView(
                            accountState = accountState,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .height(320.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .testTag("userjot_widget_webview"),
                        )
                    }
                }
            }

            // Footer Links Row (Feedback, Roadmap, Updates)
            Spacer(modifier = Modifier.height(4.dp))
            UserJotFooterLinksRow(
                modifier = Modifier.testTag("userjot_feedback_screen_footer"),
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
private fun UserJotActionCard(
    title: String,
    description: String,
    icon: ImageVector,
    buttonLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "",
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.betterTubeColors.surfaceCard,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth().testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.betterTubeColors.surfaceElevated,
                border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.betterTubeColors.accent,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SendFeedbackScreenPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            SendFeedbackScreen(ytDlpVersion = "2026.01.01", onNavigateBack = {})
        }
    }
}
