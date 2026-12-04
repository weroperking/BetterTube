package com.bettertube.app.ui.page.tools

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.PrimaryButton
import com.bettertube.app.ui.page.settings.SettingsTopBar
import com.bettertube.app.ui.theme.BetterTubeColors
import com.bettertube.app.util.toDurationText
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.koin.androidx.compose.koinViewModel

@Composable
fun WhatsAppStatusScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WhatsAppStatusViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showHelpDialog by rememberSaveable { mutableStateOf(false) }
    var selectedViewerIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    val folderPickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                viewModel.onFolderPermissionGranted(uri)
            }
        }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is WhatsAppStatusEvent.ToastMessage -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    if (selectedViewerIndex != null && uiState is WhatsAppStatusUiState.Content) {
        val items = (uiState as WhatsAppStatusUiState.Content).items
        val initialIndex = selectedViewerIndex!!.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        WhatsAppStatusViewer(
            items = items,
            initialIndex = initialIndex,
            onClose = { selectedViewerIndex = null },
            onDownload = { item -> viewModel.downloadStatus(item) },
        )
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        SettingsTopBar(
            title = stringResource(R.string.whatsapp_status_saver_title),
            onNavigateBack = onNavigateBack,
            backTestTag = "whatsapp_status_back_button",
            trailingContent = {
                IconButton(
                    onClick = { showHelpDialog = true },
                    modifier = Modifier.testTag("whatsapp_status_help_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.HelpOutline,
                        contentDescription = stringResource(R.string.how_to_use),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
        )

        when (val state = uiState) {
            is WhatsAppStatusUiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = BetterTubeColors.BrandWhatsApp)
                }
            }

            is WhatsAppStatusUiState.Content -> {
                if (state.needsFolderPermission) {
                    GrantAccessPermissionBanner(
                        onGrantAccess = { folderPickerLauncher.launch(null) },
                        onShowHelp = { showHelpDialog = true },
                    )
                } else if (state.items.isEmpty()) {
                    EmptyStatusView(
                        onRefresh = { viewModel.loadStatuses() },
                        onShowHelp = { showHelpDialog = true },
                        onGrantAccess = { folderPickerLauncher.launch(null) },
                    )
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${state.items.size} statuses",
                                style =
                                    MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            OutlinedButton(
                                onClick = { viewModel.downloadAll() },
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("whatsapp_status_download_all"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = BetterTubeColors.BrandWhatsApp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.whatsapp_status_download_all),
                                    style =
                                        MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                    color = BetterTubeColors.BrandWhatsApp,
                                )
                            }
                        }

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize().testTag("whatsapp_status_grid"),
                        ) {
                            itemsIndexed(
                                items = state.items,
                                key = { _, item -> item.uri.toString() },
                            ) { index, item ->
                                StatusItemCard(
                                    item = item,
                                    onClick = { selectedViewerIndex = index },
                                    onDownload = { viewModel.downloadStatus(item) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHelpDialog) {
        HowToDownloadStatusDialog(onDismiss = { showHelpDialog = false })
    }
}

@Composable
private fun StatusItemCard(
    item: WhatsAppStatusItem,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(12.dp)
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(cardShape)
                .clickable(role = Role.Button, onClick = onClick)
                .testTag("status_card_${item.name}"),
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = item.uri,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            if (item.isVideo) {
                Surface(
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = item.durationText.ifBlank { "00:30" },
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                            color = Color.White,
                        )
                    }
                }
            }

            Box(
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (item.isDownloaded) BetterTubeColors.SuccessGreen
                            else Color.Black.copy(alpha = 0.6f)
                        )
                        .clickable(role = Role.Button, onClick = onDownload)
                        .testTag("status_download_btn_${item.name}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (item.isDownloaded) Icons.Filled.Check else Icons.Filled.Download,
                    contentDescription = stringResource(R.string.download),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun WhatsAppStatusViewer(
    items: List<WhatsAppStatusItem>,
    initialIndex: Int,
    onClose: () -> Unit,
    onDownload: (WhatsAppStatusItem) -> Unit,
) {
    BackHandler { onClose() }
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { items.size })
    val currentItem = items.getOrNull(pagerState.currentPage) ?: return

    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("whatsapp_status_viewer")
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val pageItem = items[page]
            if (pageItem.isVideo) {
                VideoStatusPlayer(uri = pageItem.uri)
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AsyncImage(
                        model = pageItem.uri,
                        contentDescription = pageItem.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose, modifier = Modifier.testTag("viewer_close_button")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = Color.White,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${pagerState.currentPage + 1} / ${items.size}",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
        }

        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Button(
                onClick = { onDownload(currentItem) },
                shape = RoundedCornerShape(50),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor =
                            if (currentItem.isDownloaded) BetterTubeColors.SuccessGreen
                            else BetterTubeColors.BrandWhatsApp,
                        contentColor = Color.White,
                    ),
                modifier =
                    Modifier.fillMaxWidth().height(52.dp).testTag("viewer_download_button"),
            ) {
                Icon(
                    imageVector =
                        if (currentItem.isDownloaded) Icons.Filled.Check else Icons.Filled.Download,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text =
                        if (currentItem.isDownloaded) stringResource(R.string.whatsapp_status_saved)
                        else stringResource(R.string.download),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

@Composable
private fun VideoStatusPlayer(uri: Uri, modifier: Modifier = Modifier) {
    var isPlaying by remember { mutableStateOf(true) }
    var durationMs by remember { mutableIntStateOf(0) }
    var currentPosMs by remember { mutableIntStateOf(0) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    LaunchedEffect(videoViewRef, isPlaying) {
        while (isActive) {
            videoViewRef?.let { vv ->
                if (vv.isPlaying) {
                    currentPosMs = vv.currentPosition
                    durationMs = vv.duration.coerceAtLeast(0)
                }
            }
            delay(250)
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoURI(uri)
                    setOnPreparedListener { mp ->
                        mp.isLooping = true
                        durationMs = mp.duration
                        start()
                        isPlaying = true
                    }
                    videoViewRef = this
                }
            },
            modifier = Modifier.fillMaxSize().clickable {
                videoViewRef?.let { vv ->
                    if (vv.isPlaying) {
                        vv.pause()
                        isPlaying = false
                    } else {
                        vv.start()
                        isPlaying = true
                    }
                }
            },
        )

        AnimatedVisibility(visible = !isPlaying) {
            Box(
                modifier =
                    Modifier.size(64.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(36.dp),
                )
            }
        }

        if (durationMs > 0) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 76.dp, start = 16.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val currentSec = (currentPosMs / 1000).toInt()
                val totalSec = (durationMs / 1000).toInt()
                Text(
                    text = "${currentSec.toDurationText()} / ${totalSec.toDurationText()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Slider(
                    value = currentPosMs.toFloat(),
                    onValueChange = { newVal ->
                        videoViewRef?.seekTo(newVal.toInt())
                        currentPosMs = newVal.toInt()
                    },
                    valueRange = 0f..durationMs.toFloat(),
                    colors =
                        SliderDefaults.colors(
                            thumbColor = BetterTubeColors.BrandWhatsApp,
                            activeTrackColor = BetterTubeColors.BrandWhatsApp,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                        ),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun GrantAccessPermissionBanner(
    onGrantAccess: () -> Unit,
    onShowHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = BetterTubeColors.BrandWhatsApp.copy(alpha = 0.15f),
            modifier = Modifier.size(80.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = BetterTubeColors.BrandWhatsApp,
                    modifier = Modifier.size(42.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.whatsapp_status_grant_access),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.whatsapp_status_grant_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(modifier = Modifier.height(24.dp))
        PrimaryButton(
            text = stringResource(R.string.whatsapp_status_grant_access),
            onClick = onGrantAccess,
            leadingIcon = Icons.Outlined.Folder,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            testTag = "whatsapp_grant_access_button",
        )
        Spacer(modifier = Modifier.height(12.dp))
        TextButton(onClick = onShowHelp) {
            Text(
                text = stringResource(R.string.how_to_use),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun EmptyStatusView(
    onRefresh: () -> Unit,
    onShowHelp: () -> Unit,
    onGrantAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.PlayCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(64.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.whatsapp_status_empty),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.whatsapp_status_empty_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(modifier = Modifier.height(24.dp))
        PrimaryButton(
            text = stringResource(R.string.retry),
            onClick = onRefresh,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            testTag = "whatsapp_empty_retry",
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onGrantAccess,
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(text = stringResource(R.string.whatsapp_status_change_folder))
        }
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onShowHelp) {
            Text(
                text = stringResource(R.string.how_to_use),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun HowToDownloadStatusDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.whatsapp_status_how_to_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HelpStepRow(
                    stepNumber = "1",
                    text = stringResource(R.string.whatsapp_status_how_to_step1),
                )
                HelpStepRow(
                    stepNumber = "2",
                    text = stringResource(R.string.whatsapp_status_how_to_step2),
                )
                HelpStepRow(
                    stepNumber = "3",
                    text = stringResource(R.string.whatsapp_status_how_to_step3),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("help_dialog_got_it")) {
                Text(text = stringResource(R.string.got_it))
            }
        },
    )
}

@Composable
private fun HelpStepRow(stepNumber: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Surface(
            shape = CircleShape,
            color = BetterTubeColors.BrandWhatsApp,
            modifier = Modifier.size(24.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stepNumber,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
