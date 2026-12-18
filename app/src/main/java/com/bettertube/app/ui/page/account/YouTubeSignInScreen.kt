package com.bettertube.app.ui.page.account

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bettertube.app.R
import com.bettertube.app.ui.theme.betterTubeColors
import com.bettertube.app.util.AccountAuthManager
import java.util.Locale
import org.json.JSONObject

private const val YOUTUBE_SIGNIN_URL =
    "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com"

private const val EXTRACT_PROFILE_JS =
    """
    (function() {
        try {
            var name = '';
            var avatar = '';
            var imgs = document.querySelectorAll(
                'img[alt*="Avatar"], img#avatar, ytm-topbar-menu-button-renderer img, ytd-topbar-menu-button-renderer img, button[aria-label*="Account"] img, yt-img-shadow img'
            );
            for (var i = 0; i < imgs.length; i++) {
                var img = imgs[i];
                var src = img.getAttribute('src') || '';
                if (!avatar && src && (src.indexOf('yt3.ggpht') !== -1 || src.indexOf('googleusercontent.com') !== -1 || src.indexOf('http') === 0)) {
                    avatar = src;
                }
                var alt = (img.getAttribute('alt') || '').trim();
                var low = alt.toLowerCase();
                if (!name && alt && low !== 'avatar image' && low !== 'avatar' && low !== 'profile image' && low !== 'account') {
                    name = alt;
                }
            }
            if (!name) {
                var accountBtn = document.querySelector('button[aria-label*="Account"], a[aria-label*="Account"]');
                if (accountBtn) {
                    var lbl = (accountBtn.getAttribute('aria-label') || '').replace(/^Account\s*[-:]?\s*/i, '').trim();
                    if (lbl && lbl.toLowerCase() !== 'account' && lbl.toLowerCase() !== 'account menu') {
                        name = lbl;
                    }
                }
            }
            if (!name && window.yt && window.yt.config_) {
                name = window.yt.config_.USER_DISPLAY_NAME || '';
            }
            if (!name) {
                var headerTitle = document.querySelector('#account-name, yt-formatted-string#account-name, #channel-title');
                if (headerTitle && headerTitle.textContent) name = headerTitle.textContent.trim();
            }
            return JSON.stringify({name: name || '', avatar: avatar || ''});
        } catch (e) {
            return JSON.stringify({name: '', avatar: ''});
        }
    })();
    """

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeSignInScreen(
    clearExistingSession: Boolean,
    isSavingSession: Boolean,
    onCompleteSignIn: (displayName: String?, avatarUrl: String?) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pageProgress by remember { mutableIntStateOf(0) }
    var authCookieDetected by remember {
        mutableStateOf(
            if (clearExistingSession) false else AccountAuthManager.hasYouTubeAuthCookiesInWebView()
        )
    }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var renderProcessCrashed by remember { mutableStateOf(false) }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var clearOnCurrentGeneration by remember { mutableStateOf(clearExistingSession) }
    var completionDispatched by remember { mutableStateOf(false) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    fun finishWithProfileExtraction() {
        if (completionDispatched || isSavingSession) return
        val wv = webViewRef
        if (wv == null || renderProcessCrashed) {
            completionDispatched = true
            onCompleteSignIn(null, null)
            return
        }
        var callbackHandled = false
        val timeoutRunnable = Runnable {
            if (!callbackHandled && !completionDispatched) {
                callbackHandled = true
                completionDispatched = true
                onCompleteSignIn(null, null)
            }
        }
        mainHandler.postDelayed(timeoutRunnable, 1500L)
        val evaluated =
            runCatching {
                wv.evaluateJavascript(EXTRACT_PROFILE_JS) { raw ->
                    if (callbackHandled || completionDispatched) return@evaluateJavascript
                    callbackHandled = true
                    mainHandler.removeCallbacks(timeoutRunnable)
                    completionDispatched = true
                    val cleaned =
                        raw?.takeIf { it != "null" }?.let { jsonEncoded ->
                            runCatching {
                                val unwrapped = JSONObject("{\"v\":$jsonEncoded}").getString("v")
                                val obj = JSONObject(unwrapped)
                                val parsedName = obj.optString("name").takeIf { it.isNotBlank() }
                                val parsedAvatar = obj.optString("avatar").takeIf { it.isNotBlank() }
                                parsedName to parsedAvatar
                            }.getOrNull()
                        }
                    onCompleteSignIn(cleaned?.first, cleaned?.second)
                }
            }.isSuccess
        if (!evaluated) {
            mainHandler.removeCallbacks(timeoutRunnable)
            completionDispatched = true
            onCompleteSignIn(null, null)
        }
    }

    BackHandler {
        val wv = webViewRef
        if (!renderProcessCrashed && wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onClose()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            webViewRef?.apply {
                stopLoading()
                webChromeClient = null
                webViewClient = WebViewClient()
                (parent as? ViewGroup)?.removeView(this)
                destroy()
            }
            webViewRef = null
        }
    }

    Surface(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(48.dp).testTag("yt_signin_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.account_signin_webview_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text =
                            stringResource(
                                if (authCookieDetected) R.string.account_signin_ready_hint
                                else R.string.account_signin_cookie_hint
                            ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isSavingSession) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 16.dp).size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.betterTubeColors.accent,
                    )
                } else {
                    TextButton(
                        onClick = {
                            completionDispatched = false
                            finishWithProfileExtraction()
                        },
                        enabled = authCookieDetected,
                        modifier = Modifier.testTag("yt_signin_done_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.account_signin_done),
                            color =
                                if (authCookieDetected) MaterialTheme.betterTubeColors.accent
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            if (pageProgress in 1..99 && !renderProcessCrashed) {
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

            Box(modifier = Modifier.fillMaxSize().weight(1f)) {
                if (renderProcessCrashed) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.betterTubeColors.accent,
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.account_signin_page_crashed_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.account_signin_page_crashed_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = {
                                clearOnCurrentGeneration = false
                                renderProcessCrashed = false
                                pageProgress = 0
                                completionDispatched = false
                                webViewGeneration++
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.betterTubeColors.accent,
                                    contentColor = MaterialTheme.betterTubeColors.onAccent,
                                ),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.account_signin_reload))
                        }
                    }
                } else {
                    key(webViewGeneration) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val manager = CookieManager.getInstance()
                                manager.setAcceptCookie(true)
                                val webView = WebView(ctx)
                                webView.apply {
                                    layoutParams =
                                        ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                        )
                                    manager.setAcceptThirdPartyCookies(this, true)
                                    settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        @Suppress("DEPRECATION")
                                        savePassword = false
                                        saveFormData = false
                                    }
                                    webChromeClient =
                                        object : WebChromeClient() {
                                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                                pageProgress = newProgress
                                            }
                                        }
                                    webViewClient =
                                        object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                            ): Boolean {
                                                val scheme =
                                                    request?.url?.scheme?.lowercase(Locale.US).orEmpty()
                                                return scheme != "http" && scheme != "https"
                                            }

                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                super.onPageFinished(view, url)
                                                val detected =
                                                    AccountAuthManager.hasYouTubeAuthCookiesInWebView()
                                                authCookieDetected = detected
                                                val host =
                                                    runCatching { Uri.parse(url.orEmpty()).host.orEmpty() }
                                                        .getOrDefault("")
                                                        .lowercase(Locale.US)
                                                val onYouTubeSite =
                                                    host == "m.youtube.com" ||
                                                        host == "www.youtube.com" ||
                                                        host == "music.youtube.com" ||
                                                        host == "youtube.com"
                                                if (
                                                    detected &&
                                                        onYouTubeSite &&
                                                        pageProgress >= 85 &&
                                                        !isSavingSession &&
                                                        !completionDispatched
                                                ) {
                                                    mainHandler.postDelayed(
                                                        { finishWithProfileExtraction() },
                                                        600L,
                                                    )
                                                }
                                            }

                                            override fun onRenderProcessGone(
                                                view: WebView?,
                                                detail: RenderProcessGoneDetail?,
                                            ): Boolean {
                                                val detected =
                                                    AccountAuthManager.hasYouTubeAuthCookiesInWebView()
                                                authCookieDetected = detected
                                                view?.apply {
                                                    stopLoading()
                                                    webChromeClient = null
                                                    webViewClient = WebViewClient()
                                                    (parent as? ViewGroup)?.removeView(this)
                                                    destroy()
                                                }
                                                webViewRef = null
                                                renderProcessCrashed = true
                                                if (detected && !completionDispatched && !isSavingSession) {
                                                    completionDispatched = true
                                                    onCompleteSignIn(null, null)
                                                }
                                                return true
                                            }
                                        }
                                    webViewRef = this
                                    if (clearOnCurrentGeneration) {
                                        clearOnCurrentGeneration = false
                                        manager.removeAllCookies {
                                            post { loadUrl(YOUTUBE_SIGNIN_URL) }
                                        }
                                    } else {
                                        loadUrl(YOUTUBE_SIGNIN_URL)
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
