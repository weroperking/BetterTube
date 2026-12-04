package com.bettertube.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bettertube.app.R
import com.bettertube.app.ui.theme.BetterTubeTheme
import com.bettertube.app.ui.theme.betterTubeColors

data class FabOption(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val testTag: String = "",
)

@Composable
fun ExtendedFab(
    label: String,
    options: List<FabOption>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "extended_fab",
) {
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(MaterialTheme.betterTubeColors.scrim)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onExpandedChange(false) },
                        )
            )
        }

        Column(
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    options.forEachIndexed { index, option ->
                        val resolvedTag =
                            option.testTag.ifEmpty { "${testTag}_option_$index" }
                        Button(
                            onClick = {
                                onExpandedChange(false)
                                option.onClick()
                            },
                            shape = RoundedCornerShape(50),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.betterTubeColors.accent,
                                    contentColor = MaterialTheme.betterTubeColors.onAccent,
                                ),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                            modifier = Modifier.heightIn(min = 48.dp).testTag(resolvedTag),
                        ) {
                            Icon(
                                imageVector = option.icon,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = option.label,
                                style =
                                    MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                            )
                        }
                    }
                }
            }

            if (expanded) {
                SmallFloatingActionButton(
                    onClick = { onExpandedChange(false) },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(48.dp).testTag("${testTag}_close"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_close),
                    )
                }
            } else {
                Button(
                    onClick = { onExpandedChange(true) },
                    shape = RoundedCornerShape(50),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.betterTubeColors.accent,
                            contentColor = MaterialTheme.betterTubeColors.onAccent,
                        ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    modifier = Modifier.heightIn(min = 52.dp).testTag(testTag),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.cd_expand_actions),
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = label,
                        style =
                            MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 320)
@Composable
private fun ExtendedFabCollapsedPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            ExtendedFab(
                label = "New",
                options =
                    listOf(
                        FabOption("New folder", Icons.Outlined.CreateNewFolder, {}),
                        FabOption("Lock files", Icons.Outlined.Lock, {}),
                    ),
                expanded = false,
                onExpandedChange = {},
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 320)
@Composable
private fun ExtendedFabExpandedPreview() {
    BetterTubeTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            ExtendedFab(
                label = "New",
                options =
                    listOf(
                        FabOption("New folder", Icons.Outlined.CreateNewFolder, {}),
                        FabOption("Lock files", Icons.Outlined.Lock, {}),
                    ),
                expanded = true,
                onExpandedChange = {},
            )
        }
    }
}
