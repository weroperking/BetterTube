package com.bettertube.app.ui.components.player

import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterTubeMascot
import com.bettertube.app.ui.components.MascotPose
import com.bettertube.app.util.FileUtil
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.VaultMediaStreaming
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun ImageViewerContent(
    itemId: String = "",
    mediaPath: String,
    title: String,
    pageCounterLabel: String?,
    isCurrentPage: Boolean,
    canHideToVault: Boolean = true,
    onZoomStateChanged: (Boolean) -> Unit,
    onShareMedia: () -> Unit,
    onItemRenamed: (newTitle: String, newPath: String) -> Unit = { _, _ -> },
    onItemRemoved: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val imageLoader = remember(context) { VaultMediaStreaming.getVaultImageLoader(context) }

    val model =
        remember(mediaPath) {
            if (mediaPath.startsWith("content://")) Uri.parse(mediaPath) else File(mediaPath)
        }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var chromeVisible by remember { mutableStateOf(true) }
    var fileSizeLabel by remember(mediaPath) { mutableStateOf<String?>(null) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }

    LaunchedEffect(mediaPath) {
        fileSizeLabel = PlayerRuntimeBridge.loadImageDimensionsLabel(context, mediaPath)
    }

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && scale != 1f) {
            scale = 1f
            offsetX = 0f
            offsetY = 0f
            onZoomStateChanged(false)
        }
    }

    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(Color.Black)
                .pointerInput(isCurrentPage) {
                    detectTapGestures(
                        onTap = { chromeVisible = !chromeVisible },
                        onDoubleTap = {
                            if (scale > 1.02f) {
                                scale = 1f
                                offsetX = 0f
                                offsetY = 0f
                                onZoomStateChanged(false)
                            } else {
                                scale = 2.5f
                                onZoomStateChanged(true)
                            }
                        },
                    )
                }
                .pointerInput(isCurrentPage) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount > 1 || scale > 1.02f) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                                scale = nextScale
                                if (nextScale > 1.02f) {
                                    offsetX += panChange.x
                                    offsetY += panChange.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                                onZoomStateChanged(nextScale > 1.02f)
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) change.consume()
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context).data(model).crossfade(true).build(),
            imageLoader = imageLoader,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            modifier =
                Modifier.fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY,
                    ),
        )

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Lark Top Bar
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Black.copy(alpha = 0.88f), Color.Transparent)
                                )
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("image_viewer_close_button"),
                    ) {
                        Icon(
                            imageVector = LarkIcons.BackChevron,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = fileSizeLabel ?: stringResource(R.string.player_image_viewer),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    BetterTubeMascot(
                        pose = MascotPose.SmirkBadge,
                        playEntranceChoreography = false,
                        modifier = Modifier.padding(end = 6.dp).size(22.dp),
                    )

                    if (pageCounterLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = LarkPalette.DarkButtonBg,
                            border = BorderStroke(1.dp, LarkPalette.DarkButtonBorder),
                            modifier = Modifier.padding(end = 4.dp).testTag("media_viewer_counter_badge"),
                        ) {
                            Text(
                                text = pageCounterLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = { showMoreSheet = true },
                        modifier = Modifier.testTag("image_viewer_more_button"),
                    ) {
                        Icon(
                            imageVector = LarkIcons.MoreDots,
                            contentDescription = stringResource(R.string.player_more_cd),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                // Lark Bottom Dark Action Bar
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = onShareMedia,
                        shape = CircleShape,
                        color = LarkPalette.DarkButtonBg,
                        border = BorderStroke(1.dp, LarkPalette.DarkButtonBorder),
                        modifier = Modifier.size(48.dp).testTag("image_viewer_share_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = LarkIcons.ShareModern,
                                contentDescription = stringResource(R.string.player_share_media),
                                tint = Color.White,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }

                    if (canHideToVault) {
                        Surface(
                            onClick = {
                                coroutineScope.launch {
                                    PlayerRuntimeBridge.hideToVault(
                                        context = context,
                                        mediaPath = mediaPath,
                                        idHint = itemId,
                                        title = title,
                                        category = MediaItemCategory.Picture,
                                    ).onSuccess { moved ->
                                        if (moved) onItemRemoved()
                                    }
                                }
                            },
                            shape = CircleShape,
                            color = LarkPalette.DarkButtonBg,
                            border = BorderStroke(1.dp, LarkPalette.DarkButtonBorder),
                            modifier = Modifier.size(48.dp).testTag("image_viewer_hide_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = LarkIcons.HideVaultEye,
                                    contentDescription = stringResource(R.string.player_hide_to_vault),
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = { FileUtil.openFile(mediaPath, hintTitle = title) {} },
                        shape = CircleShape,
                        color = LarkPalette.DarkButtonBg,
                        border = BorderStroke(1.dp, LarkPalette.DarkButtonBorder),
                        modifier = Modifier.size(48.dp).testTag("image_viewer_external_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = LarkIcons.OpenExternal,
                                contentDescription = stringResource(R.string.player_open_external),
                                tint = Color.White,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            coroutineScope.launch {
                                PlayerRuntimeBridge.deleteToTrash(context, mediaPath, itemId)
                                    .onSuccess { ok -> if (ok) onItemRemoved() }
                            }
                        },
                        shape = CircleShape,
                        color = LarkPalette.DarkButtonBg,
                        border = BorderStroke(1.dp, LarkPalette.DarkButtonBorder),
                        modifier = Modifier.size(48.dp).testTag("image_viewer_delete_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = LarkIcons.DeleteTrash,
                                contentDescription = stringResource(R.string.player_delete_file),
                                tint = Color(0xFFFF7A7A),
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                }
            }
        }

        if (showMoreSheet) {
            LarkMoreOptionsSheet(
                title = title,
                subtitle = fileSizeLabel,
                thumbnailUrl = mediaPath,
                mediaPath = mediaPath,
                isPicture = true,
                isVideoMode = false,
                canSwitchAudioVideo = false,
                canHideToVault = canHideToVault,
                isPowerSavingDim = false,
                onRename = { showRenameDialog = true },
                onSwitchAudioVideo = null,
                onOpenEqualizer = null,
                onShare = onShareMedia,
                onOpenSpeed = null,
                onOpenSleepTimer = null,
                onTogglePowerSaving = {},
                onHideToVault = {
                    coroutineScope.launch {
                        PlayerRuntimeBridge.hideToVault(
                            context = context,
                            mediaPath = mediaPath,
                            idHint = itemId,
                            title = title,
                            category = MediaItemCategory.Picture,
                        ).onSuccess { moved ->
                            if (moved) onItemRemoved()
                        }
                    }
                },
                onOpenExternal = { FileUtil.openFile(mediaPath, hintTitle = title) {} },
                onDelete = {
                    coroutineScope.launch {
                        PlayerRuntimeBridge.deleteToTrash(context, mediaPath, itemId)
                            .onSuccess { ok -> if (ok) onItemRemoved() }
                    }
                },
                onDismiss = { showMoreSheet = false },
            )
        }

        if (showRenameDialog) {
            LarkRenameDialog(
                initialTitle = title,
                onConfirmRename = { newName ->
                    showRenameDialog = false
                    coroutineScope.launch {
                        PlayerRuntimeBridge.renameMedia(context, mediaPath, itemId, newName)
                            .onSuccess { updatedPath ->
                                onItemRenamed(newName, updatedPath)
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.player_rename_success, newName),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            .onFailure {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.player_rename_failed),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                    }
                },
                onDismiss = { showRenameDialog = false },
            )
        }
    }
}
