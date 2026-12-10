package com.bettertube.app.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bettertube.app.R
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.AccountSessionState
import com.bettertube.app.util.BrokenSiteReportUtil
import com.bettertube.app.util.UserJotManager

/**
 * Dialog presenting the two bug reporting options:
 * 1) UserJot bug feedback (Recommended) - Styled with a comment card, border, and RECOMMENDED badge
 * 2) GitHub issues (Developer) - Styled with terminal/code icon for technical contributors
 */
@Composable
fun BugReportChoiceDialog(
    onDismiss: () -> Unit,
    failedUrl: String = "",
    errorMessage: String = "",
    onSelectUserJot: (() -> Unit)? = null,
    onSelectGitHub: (() -> Unit)? = null,
) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.bug_report_dialog_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.bug_report_dialog_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Option 1: UserJot Bug Feedback (Recommended - default choice)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.08f),
                    border = BorderStroke(1.5.dp, MaterialTheme.betterTubeColors.accent),
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    onDismiss()
                                    if (onSelectUserJot != null) {
                                        onSelectUserJot()
                                    } else {
                                        val url =
                                            UserJotManager.buildBugReportUserJotUrl(
                                                failedUrl = failedUrl,
                                                errorMessage = errorMessage,
                                            )
                                        UserJotManager.openUrl(context, url)
                                    }
                                },
                            )
                            .testTag("bug_report_userjot_option"),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.betterTubeColors.accent.copy(alpha = 0.22f),
                                modifier = Modifier.size(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.ChatBubbleOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.betterTubeColors.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.bug_report_userjot_title),
                                style =
                                    MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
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
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.bug_report_userjot_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Option 2: GitHub Issues (Developer)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    onDismiss()
                                    if (onSelectGitHub != null) {
                                        onSelectGitHub()
                                    } else {
                                        BrokenSiteReportUtil.openBrokenSiteIssue(
                                            context = context,
                                            failedUrl = failedUrl,
                                            errorMessage = errorMessage,
                                        )
                                    }
                                },
                            )
                            .testTag("bug_report_github_option"),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.size(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.Terminal,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.bug_report_github_title),
                                style =
                                    MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Text(
                                    text = stringResource(R.string.bug_report_developer_badge),
                                    style =
                                        MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.bug_report_github_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("bug_report_cancel_button"),
            ) {
                Text(
                    text = stringResource(R.string.dialog_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {},
    )
}

/**
 * Three prominent navigation/footer links:
 * - Feedback -> https://bettertube.userjot.com/feedback
 * - Roadmap -> https://bettertube.userjot.com/roadmap
 * - Updates -> https://bettertube.userjot.com/updates
 */
@Composable
fun UserJotFooterLinksRow(
    modifier: Modifier = Modifier,
    onOpenFeedback: (() -> Unit)? = null,
    onOpenRoadmap: (() -> Unit)? = null,
    onOpenUpdates: (() -> Unit)? = null,
) {
    val context = LocalContext.current

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UserJotPillButton(
            label = stringResource(R.string.userjot_footer_feedback),
            icon = Icons.AutoMirrored.Outlined.Comment,
            onClick = {
                if (onOpenFeedback != null) onOpenFeedback()
                else UserJotManager.openFeedback(context)
            },
            modifier = Modifier.weight(1f),
            testTag = "userjot_link_feedback",
        )
        UserJotPillButton(
            label = stringResource(R.string.userjot_footer_roadmap),
            icon = Icons.Outlined.AltRoute,
            onClick = {
                if (onOpenRoadmap != null) onOpenRoadmap()
                else UserJotManager.openRoadmap(context)
            },
            modifier = Modifier.weight(1f),
            testTag = "userjot_link_roadmap",
        )
        UserJotPillButton(
            label = stringResource(R.string.userjot_footer_updates),
            icon = Icons.Outlined.Campaign,
            onClick = {
                if (onOpenUpdates != null) onOpenUpdates()
                else UserJotManager.openUpdates(context)
            },
            modifier = Modifier.weight(1f),
            testTag = "userjot_link_updates",
        )
    }
}

@Composable
private fun UserJotPillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "",
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.betterTubeColors.accent,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Embedded UserJot widget WebView that loads the official UserJot script
 * with project ID cmxg9d3lo0f7r0kmwf8f9mpwk and updates user traits via uj.identify.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun UserJotWidgetView(
    accountState: AccountSessionState,
    modifier: Modifier = Modifier,
) {
    val webViewRef = remember { arrayOf<WebView?>(null) }

    LaunchedEffect(accountState) {
        val wv = webViewRef[0] ?: return@LaunchedEffect
        if (accountState.isSignedIn) {
            val identifyJson = UserJotManager.buildIdentifyJson(accountState)
            val js = "window.uj && window.uj('identify', $identifyJson);"
            wv.evaluateJavascript(js, null)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                webViewRef[0] = this
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = false
                    cacheMode = WebSettings.LOAD_DEFAULT
                    loadWithOverviewMode = true
                    useWideViewPort = true
                }
                webViewClient = WebViewClient()
                loadDataWithBaseURL(
                    "https://bettertube.userjot.com/",
                    UserJotManager.buildWidgetHtml(accountState),
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        },
        update = { wv ->
            webViewRef[0] = wv
        },
    )
}
