@file:OptIn(ExperimentalMaterial3Api::class)

package com.bettertube.app.ui.page.browser

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.bettertube.app.R
import com.bettertube.app.ui.components.BetterBottomSheet
import com.bettertube.app.ui.page.download.BrowserHeaderOverrides
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.toDurationText
import java.net.URLEncoder
import kotlinx.coroutines.delay
import org.json.JSONObject

private const val DEFAULT_BROWSER_HOME_URL = "https://duckduckgo.com"

private const val CHECK_EME_AND_MEDIA_JS =
    """
    (function() {
        try {
            var hasEme = false;
            var meta = function(sel) {
                var el = document.querySelector(sel);
                return el && el.content ? el.content.trim() : '';
            };
            var title = meta('meta[property="og:title"]') || meta('meta[name="twitter:title"]') || (document.title || '').trim();
            var poster = meta('meta[property="og:image"]') || meta('meta[name="twitter:image"]') || '';
            var media = [];
            var els = document.querySelectorAll('video, audio');
            for (var i = 0; i < els.length; i++) {
                var el = els[i];
                if (el.mediaKeys) { hasEme = true; }
                var elPoster = el.poster || poster || '';
                var dur = (isFinite(el.duration) && el.duration > 0) ? Math.round(el.duration) : 0;
                var srcs = [];
                if (el.currentSrc && el.currentSrc.indexOf('http') === 0) srcs.push({src: el.currentSrc, type: ''});
                if (el.src && el.src.indexOf('http') === 0) srcs.push({src: el.src, type: ''});
                var children = el.querySelectorAll('source');
                for (var j = 0; j < children.length; j++) {
                    if (children[j].src && children[j].src.indexOf('http') === 0) {
                        srcs.push({src: children[j].src, type: children[j].type || ''});
                    }
                }
                for (var k = 0; k < srcs.length; k++) {
                    media.push({src: srcs[k].src, type: srcs[k].type, poster: elPoster, duration: dur, title: title});
                }
            }
            return JSON.stringify({drm: hasEme, title: title, poster: poster, media: media});
        } catch (e) {
            return JSON.stringify({drm: false, title: '', poster: '', media: []});
        }
    })();
    """

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppBrowserScreen(
    initialUrl: String,
    onOpenQualitySheet: (url: String, preferAudio: Boolean, headers: BrowserHeaderOverrides) -> Unit,
    onDirectDownload: (item: SniffedMediaItem, headers: BrowserHeaderOverrides) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    val startUrl = remember(initialUrl) { normalizeAddressInput(initialUrl) }
    var addressText by rememberSaveable(initialUrl) { mutableStateOf(startUrl) }
    var pageProgress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var showMediaSheet by rememberSaveable { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val snifferEngine = remember(scope) { MediaSnifferEngine(scope) }
    val detectedItems by snifferEngine.detectedItems.collectAsStateWithLifecycle()
    val pulseTrigger by snifferEngine.pulseTrigger.collectAsStateWithLifecycle()

    var pulseBurstActive by remember { mutableStateOf(false) }
    LaunchedEffect(pulseTrigger) {
        if (pulseTrigger > 0) {
            pulseBurstActive = true
            delay(1_200L)
            pulseBurstActive = false
        }
    }

    val navigateToInput: (String) -> Unit = { raw ->
        keyboardController?.hide()
        val target = normalizeAddressInput(raw)
        addressText = target
        snifferEngine.clearForNewNavigation()
        webViewRef?.loadUrl(target)
    }

    BackHandler {
        if (showMediaSheet) {
            showMediaSheet = false
        } else {
            val wv = webViewRef
            if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else {
                onClose()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            BrowserDownloadFab(
                mediaCount = detectedItems.size,
                isBurstPulsing = pulseBurstActive,
                onClick = { showMediaSheet = true },
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(innerPadding)
                    .statusBarsPadding()
        ) {
            BrowserTopBar(
                addressText = addressText,
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                isLoading = isLoading,
                onAddressChange = { addressText = it },
                onSubmitAddress = { navigateToInput(addressText) },
                onBack = { webViewRef?.goBack() },
                onForward = { webViewRef?.goForward() },
                onReloadOrStop = {
                    val wv = webViewRef
                    if (wv != null) {
                        if (isLoading) wv.stopLoading() else wv.reload()
                    }
                },
                onClose = onClose,
            )

            if (pageProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { pageProgress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.betterTubeColors.accent,
                    trackColor = MaterialTheme.betterTubeColors.surfaceElevated,
                )
            } else {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.betterTubeColors.borderSubtle,
                )
            }

            AndroidView(
                modifier = Modifier.fillMaxSize().weight(1f).testTag("browser_webview"),
                factory = { ctx ->
                    CookieManager.getInstance().setAcceptCookie(true)
                    WebView(ctx).apply {
                        layoutParams =
                            ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            mediaPlaybackRequiresUserGesture = false
                            allowFileAccess = false
                            allowContentAccess = false
                            @Suppress("DEPRECATION")
                            savePassword = false
                            saveFormData = false
                        }
                        snifferEngine.updateUserAgent(settings.userAgentString)

                        webChromeClient =
                            object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    pageProgress = newProgress
                                    isLoading = newProgress in 1..99
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    super.onReceivedTitle(view, title)
                                    snifferEngine.onPageTitleUpdated(title)
                                }
                            }

                        webViewClient =
                            object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                    if (scheme != "http" && scheme != "https") {
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageStarted(
                                    view: WebView?,
                                    url: String?,
                                    favicon: android.graphics.Bitmap?,
                                ) {
                                    super.onPageStarted(view, url, favicon)
                                    isLoading = true
                                    if (!url.isNullOrBlank()) {
                                        addressText = url
                                        snifferEngine.onPageStarted(url)
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    isLoading = false
                                    if (!url.isNullOrBlank()) {
                                        addressText = url
                                        snifferEngine.onPageFinished(url)
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                    view?.evaluateJavascript(CHECK_EME_AND_MEDIA_JS) { raw ->
                                        parseDomScraperResult(raw, snifferEngine)
                                    }
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): WebResourceResponse? {
                                    snifferEngine.inspectInterceptedRequest(request)
                                    return super.shouldInterceptRequest(view, request)
                                }
                            }

                        webViewRef = this
                        loadUrl(startUrl)
                    }
                },
            )
        }
    }

    if (showMediaSheet) {
        DetectedMediaBottomSheet(
            items = detectedItems,
            onChooseQuality = { item ->
                if (item.isDrmProtected) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.browser_media_protected_notice),
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    showMediaSheet = false
                    val headers =
                        BrowserHeaderOverrides(
                            refererUrl = item.pageReferer.ifBlank { snifferEngine.currentPageUrl },
                            cookieHeader = item.cookieHeader,
                            userAgent = item.userAgent.ifBlank { snifferEngine.currentUserAgent },
                            originHeader = item.originHeader,
                        )
                    onOpenQualitySheet(
                        item.url,
                        item.mediaType.isAudioOnly,
                        headers,
                    )
                }
            },
            onDirectDownload = { item ->
                if (item.isDrmProtected) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.browser_media_protected_notice),
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    showMediaSheet = false
                    val headers =
                        BrowserHeaderOverrides(
                            refererUrl = item.pageReferer.ifBlank { snifferEngine.currentPageUrl },
                            cookieHeader = item.cookieHeader,
                            userAgent = item.userAgent.ifBlank { snifferEngine.currentUserAgent },
                            originHeader = item.originHeader,
                        )
                    onDirectDownload(item, headers)
                }
            },
            onDismiss = { showMediaSheet = false },
        )
    }
}

@Composable
private fun BrowserTopBar(
    addressText: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    isLoading: Boolean,
    onAddressChange: (String) -> Unit,
    onSubmitAddress: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onClose: () -> Unit,
) {
    var isAddressFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onClose,
            modifier = Modifier.testTag("browser_close_button"),
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.cd_close),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }

        IconButton(
            onClick = onBack,
            enabled = canGoBack,
            modifier = Modifier.testTag("browser_back_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = stringResource(R.string.browser_cd_back),
                tint =
                    if (canGoBack) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            )
        }

        Surface(
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.betterTubeColors.surfaceCard,
            border =
                BorderStroke(
                    width = if (isAddressFocused) 1.5.dp else 1.dp,
                    color =
                        if (isAddressFocused) MaterialTheme.betterTubeColors.accent
                        else MaterialTheme.betterTubeColors.borderSubtle,
                ),
            tonalElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Public,
                    contentDescription = null,
                    tint =
                        if (isAddressFocused) MaterialTheme.betterTubeColors.accent
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (addressText.isEmpty()) {
                        Text(
                            text = stringResource(R.string.browser_address_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = addressText,
                        onValueChange = onAddressChange,
                        singleLine = true,
                        textStyle =
                            MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                        cursorBrush = SolidColor(MaterialTheme.betterTubeColors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onSubmitAddress() }),
                        modifier =
                            Modifier.fillMaxWidth()
                                .onFocusChanged { isAddressFocused = it.isFocused }
                                .testTag("browser_address_input"),
                    )
                }
            }
        }

        if (canGoForward) {
            IconButton(
                onClick = onForward,
                modifier = Modifier.testTag("browser_forward_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = stringResource(R.string.browser_cd_forward),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        IconButton(
            onClick = onReloadOrStop,
            modifier = Modifier.testTag("browser_reload_button"),
        ) {
            Icon(
                imageVector = if (isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                contentDescription =
                    stringResource(
                        if (isLoading) R.string.browser_cd_stop else R.string.browser_cd_reload
                    ),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun BrowserDownloadFab(
    mediaCount: Int,
    isBurstPulsing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "media_fab_pulse")
    val idlePulseScale by
        infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = if (mediaCount > 0) 1.08f else 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "idle_scale",
        )
    val burstScale by
        animateFloatAsState(
            targetValue = if (isBurstPulsing) 1.15f else 1f,
            animationSpec = tween(durationMillis = 280),
            label = "burst_scale",
        )
    val effectiveScale = if (mediaCount > 0) maxOf(idlePulseScale, burstScale) else 1f

    FloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor =
            if (mediaCount > 0) MaterialTheme.betterTubeColors.accent
            else MaterialTheme.betterTubeColors.surfaceElevated,
        contentColor =
            if (mediaCount > 0) MaterialTheme.betterTubeColors.onAccent
            else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            modifier
                .size(60.dp)
                .scale(effectiveScale)
                .testTag("browser_download_fab"),
    ) {
        BadgedBox(
            badge = {
                if (mediaCount > 0) {
                    Badge(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.testTag("browser_media_count_badge"),
                    ) {
                        Text(
                            text = if (mediaCount > 99) "99+" else mediaCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        ) {
            Icon(
                imageVector = Icons.Filled.Download,
                contentDescription = stringResource(R.string.browser_cd_detected_media, mediaCount),
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun DetectedMediaBottomSheet(
    items: List<SniffedMediaItem>,
    onChooseQuality: (SniffedMediaItem) -> Unit,
    onDirectDownload: (SniffedMediaItem) -> Unit,
    onDismiss: () -> Unit,
) {
    BetterBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.browser_media_sheet_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.betterTubeColors.borderSubtle)

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.browser_media_sheet_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .testTag("browser_detected_media_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items = items, key = { it.id }) { item ->
                        DetectedMediaRow(
                            item = item,
                            onChooseQuality = { onChooseQuality(item) },
                            onDirectDownload = { onDirectDownload(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetectedMediaRow(
    item: SniffedMediaItem,
    onChooseQuality: () -> Unit,
    onDirectDownload: () -> Unit,
) {
    val sizeLabel =
        item.sizeBytes?.let { MediaLibraryActions.formatFileSizeText(it) }
            ?: stringResource(R.string.browser_media_unknown_size)

    Surface(
        onClick = onChooseQuality,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.betterTubeColors.surfaceElevated,
        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
        tonalElevation = 0.dp,
        modifier =
            Modifier.fillMaxWidth()
                .testTag("browser_media_item_${item.id.hashCode()}"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier =
                        Modifier.size(width = 76.dp, height = 52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.betterTubeColors.accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.thumbnailUrl.isNotBlank() && !item.isDrmProtected) {
                        AsyncImage(
                            model = item.thumbnailUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector =
                                when {
                                    item.isDrmProtected -> Icons.Outlined.Lock
                                    item.mediaType.isAudioOnly -> Icons.Outlined.MusicNote
                                    else -> Icons.Outlined.Videocam
                                },
                            contentDescription = null,
                            tint =
                                if (item.isDrmProtected) MaterialTheme.colorScheme.error
                                else MaterialTheme.betterTubeColors.accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    val dur = item.durationSeconds
                    if (dur != null && dur > 0) {
                        Box(
                            modifier =
                                Modifier.align(Alignment.BottomEnd)
                                    .padding(3.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.betterTubeColors.badgeOverlay)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = dur.toDurationText(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.betterTubeColors.badgeContent,
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            Text(
                                text = item.mediaType.badgeLabel,
                                style =
                                    MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = MaterialTheme.betterTubeColors.accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = sizeLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (item.isDrmProtected) {
                            Text(
                                text = stringResource(R.string.browser_media_protected_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            if (item.isDrmProtected) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.browser_media_protected_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onChooseQuality,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, MaterialTheme.betterTubeColors.borderSubtle),
                        colors =
                            ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.betterTubeColors.surfaceCard,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        modifier =
                            Modifier.weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("browser_media_quality_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.browser_media_choose_quality),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }

                    Button(
                        onClick = onDirectDownload,
                        shape = RoundedCornerShape(999.dp),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.betterTubeColors.accent,
                                contentColor = MaterialTheme.betterTubeColors.onAccent,
                            ),
                        modifier =
                            Modifier.weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("browser_media_direct_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.browser_media_direct_download),
                            style =
                                MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

internal fun normalizeAddressInput(rawInput: String): String {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return DEFAULT_BROWSER_HOME_URL
    if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        return trimmed
    }
    if (!trimmed.contains(" ") && trimmed.contains(".")) {
        return "https://$trimmed"
    }
    val encoded = URLEncoder.encode(trimmed, Charsets.UTF_8.name())
    return "https://duckduckgo.com/?q=$encoded"
}

private fun parseDomScraperResult(raw: String?, snifferEngine: MediaSnifferEngine) {
    val unquoted =
        raw?.trim()
            ?.takeIf { it.isNotEmpty() && it != "null" }
            ?.let { s ->
                if (s.startsWith("\"") && s.endsWith("\"")) {
                    runCatching { org.json.JSONTokener(s).nextValue() as? String }.getOrNull() ?: s
                } else {
                    s
                }
            }
            ?: return
    val json = runCatching { JSONObject(unquoted) }.getOrNull() ?: return
    if (json.optBoolean("drm", false)) {
        snifferEngine.markPageDrmProtected()
    }
    val pageTitle = json.optString("title").trim()
    val pagePoster = json.optString("poster").trim()
    snifferEngine.registerDomMetadata(pageTitle, pagePoster)
    val mediaArr = json.optJSONArray("media") ?: return
    for (i in 0 until mediaArr.length()) {
        val obj = mediaArr.optJSONObject(i) ?: continue
        val src = obj.optString("src").trim()
        if (src.isEmpty()) continue
        val durationSec = obj.optInt("duration", 0).takeIf { it > 0 }
        snifferEngine.registerDomMedia(
            mediaUrl = src,
            title = obj.optString("title").trim().ifBlank { pageTitle },
            posterUrl = obj.optString("poster").trim().ifBlank { pagePoster },
            durationSeconds = durationSec,
            mimeType = obj.optString("type").trim().ifBlank { null },
        )
    }
}
