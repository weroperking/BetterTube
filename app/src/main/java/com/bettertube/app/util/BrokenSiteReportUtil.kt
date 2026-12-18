package com.bettertube.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.bettertube.app.App
import com.bettertube.app.R
import com.bettertube.app.util.PreferenceUtil.getBoolean
import com.bettertube.app.util.PreferenceUtil.getString
import com.tencent.mmkv.MMKV

object BrokenSiteReportUtil {

    private val FULL_URL_REGEX = Regex("""https?://[^\s\)\]"'<>]+""", RegexOption.IGNORE_CASE)

    fun extractHostOnly(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return "unknown"
        val normalized = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val javaHost = runCatching { java.net.URI(normalized).host }.getOrNull()?.trim()
        if (!javaHost.isNullOrEmpty()) return javaHost
        val host = runCatching { Uri.parse(normalized).host }.getOrNull()?.trim()
        return host?.takeIf { it.isNotEmpty() } ?: "unknown"
    }

    fun isCancellationNoise(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        return message.contains("LazyStandaloneCoroutine", ignoreCase = true) ||
            message.contains("DiagnosticCoroutineContextException", ignoreCase = true) ||
            message.contains("JobCancellationException", ignoreCase = true) ||
            message.contains("kotlinx.coroutines.CancellationException", ignoreCase = true) ||
            message.contains("Cancelling", ignoreCase = false) &&
            message.contains("Coroutine", ignoreCase = true)
    }

    fun sanitizeErrorExcerpt(errorMessage: String, host: String): String {
        val rawLines =
            errorMessage
                .lines()
                .filterNot { line -> isCancellationNoise(line) }
        val filteredRaw = rawLines.joinToString("\n").trim()
        val cleaned =
            filteredRaw
                .replace(FULL_URL_REGEX) { match ->
                    val matchedHost = extractHostOnly(match.value)
                    if (matchedHost != "unknown") "https://$matchedHost/..." else "https://$host/..."
                }
                .trim()
        if (cleaned.isEmpty()) {
            val hostHint = if (host != "unknown" && host.isNotBlank()) " ($host)" else ""
            return "Extraction or download failed$hostHint. Try retrying or switching player client."
        }
        if (cleaned.length <= 600) return cleaned

        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val errorLines = lines.filter { line ->
            line.startsWith("ERROR:", ignoreCase = true) || line.contains("ERROR:")
        }
        if (errorLines.isEmpty()) {
            return "..." + cleaned.takeLast(580)
        }
        val errorBlock = errorLines.joinToString("\n")
        if (errorBlock.length >= 560) {
            return errorBlock.take(580) + "..."
        }
        val prefixBudget = (580 - errorBlock.length - 6).coerceAtLeast(0)
        val firstWarning = lines.firstOrNull { it !in errorLines }.orEmpty()
        return if (prefixBudget > 40 && firstWarning.isNotEmpty()) {
            firstWarning.take(prefixBudget) + "\n...\n" + errorBlock
        } else {
            errorBlock
        }
    }

    fun isPartialYouTubeFormatWarning(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return lower.contains("n challenge solving failed") ||
            lower.contains("nsig extraction failed") ||
            (lower.contains("some formats may be missing") &&
                lower.contains("javascript runtime")) ||
            lower.contains("ensure you have a supported javascript runtime") ||
            lower.contains("only images are available for download")
    }

    fun isImpersonationBlockedError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return lower.contains("attempting impersonation") ||
            lower.contains("no impersonate target is available") ||
            lower.contains("unable to extract webpage") ||
            lower.contains("blocked by cloudflare") ||
            lower.contains("http error 403")
    }

    fun isAuthenticationOrCookieError(errorMessage: String): Boolean {
        val lower = errorMessage.lowercase()
        return lower.contains("--cookies") ||
            lower.contains("cookies-from-browser") ||
            lower.contains("login page") ||
            lower.contains("authentication is required") ||
            lower.contains("account authentication") ||
            lower.contains("sign in to confirm") ||
            lower.contains("instagram api is not granting access") ||
            lower.contains("rate-limit for accessing") ||
            lower.contains("http error 401") ||
            (lower.contains("login") && lower.contains("required"))
    }

    fun isDrmProtectedError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return lower.contains("[drm]") ||
            lower.contains("known to use drm protection") ||
            lower.contains("drm protection") ||
            lower.contains("drm-protected") ||
            lower.contains("drm protected") ||
            lower.contains("widevine") ||
            lower.contains("fairplay") ||
            lower.contains("playready")
    }

    fun shouldOfferBrowserFallback(errorMessage: String): Boolean {
        if (isDrmProtectedError(errorMessage)) return false
        val lower = errorMessage.lowercase()
        return isAuthenticationOrCookieError(errorMessage) ||
            isImpersonationBlockedError(errorMessage) ||
            lower.contains("unsupported url") ||
            lower.contains("no video formats found") ||
            lower.contains("requested format is not available") ||
            lower.contains("unable to extract") ||
            lower.contains("redirected to")
    }

    fun suggestedBrowserUrl(failedUrl: String, errorMessage: String = ""): String {
        val trimmed = failedUrl.trim()
        val hasHttp =
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
        if (hasHttp && !isAuthenticationOrCookieError(errorMessage)) {
            return trimmed
        }
        return suggestedLoginUrl(failedUrl)
    }

    fun isMembersOnlyError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase()
        return lower.contains("join this channel to get access") ||
            lower.contains("members-only content") ||
            lower.contains("members only content") ||
            lower.contains("available to this channel's members")
    }

    fun formatUserFriendlyError(
        context: Context,
        rawMessage: String?,
        isDownload: Boolean = false,
        url: String = "",
    ): String {
        val raw = rawMessage?.trim().orEmpty()
        if (raw.isEmpty() || isCancellationNoise(raw)) {
            return context.getString(
                if (isDownload) R.string.error_generic_download else R.string.error_generic_extraction
            )
        }
        val lower = raw.lowercase()
        return when {
            isDrmProtectedError(raw) -> {
                context.getString(R.string.error_drm_protected)
            }
            isMembersOnlyError(raw) -> {
                context.getString(R.string.error_youtube_members_only)
            }
            isPartialYouTubeFormatWarning(raw) && !lower.contains("error:") -> {
                context.getString(R.string.warning_partial_formats_notice)
            }
            lower.contains("instagram api is not granting access") ||
                (lower.contains("instagram") && lower.contains("login")) -> {
                context.getString(R.string.error_instagram_login_required)
            }
            isImpersonationBlockedError(raw) -> {
                context.getString(R.string.error_site_impersonation_blocked)
            }
            isAuthenticationOrCookieError(raw) -> {
                val signedInYouTube =
                    FastMediaExtractor.isLikelyYouTubeUrl(url) &&
                        runCatching { YOUTUBE_SIGNED_IN.getBoolean(false) }.getOrDefault(false)
                context.getString(
                    if (signedInYouTube) R.string.error_youtube_session_verify
                    else R.string.error_auth_required
                )
            }
            isPartialYouTubeFormatWarning(raw) -> {
                context.getString(R.string.error_yt_partial_formats)
            }
            lower.contains("private video") ||
                lower.contains("video unavailable") ||
                lower.contains("this video is unavailable") ||
                lower.contains("account has been terminated") ||
                lower.contains("removed by the uploader") ||
                lower.contains("not available in your country") -> {
                context.getString(R.string.error_media_unavailable)
            }
            lower.contains("unsupported url") || lower.contains("no extractor") -> {
                context.getString(R.string.error_unsupported_url)
            }
            lower.contains("timed out") ||
                lower.contains("unable to resolve host") ||
                lower.contains("failed to connect") ||
                lower.contains("network is unreachable") ||
                lower.contains("connection reset") -> {
                context.getString(R.string.error_network_timeout)
            }
            else -> {
                context.getString(
                    if (isDownload) R.string.error_generic_download
                    else R.string.error_generic_extraction
                )
            }
        }
    }

    fun suggestedLoginUrl(failedUrl: String): String {
        val host = extractHostOnly(failedUrl).lowercase()
        return when {
            host.contains("instagram.com") -> "https://www.instagram.com/accounts/login/"
            host.contains("reddit.com") -> "https://www.reddit.com/login/"
            host.contains("tiktok.com") -> "https://www.tiktok.com/login"
            host.contains("twitter.com") || host.contains("x.com") -> "https://x.com/i/flow/login"
            host.contains("facebook.com") -> "https://www.facebook.com/login/"
            failedUrl.startsWith("http://", ignoreCase = true) ||
                failedUrl.startsWith("https://", ignoreCase = true) -> failedUrl
            host != "unknown" -> "https://$host/"
            else -> "https://www.youtube.com/"
        }
    }

    fun buildIssueIntent(
        context: Context,
        failedUrl: String,
        errorMessage: String,
    ): Intent {
        val host = extractHostOnly(failedUrl)
        val ytDlpVersion = YT_DLP_VERSION.getString().ifBlank { "unknown" }
        val deviceInfo = buildDeviceInfo(context)
        val errorExcerpt = sanitizeErrorExcerpt(errorMessage, host)

        val title = "Broken site: $host"
        val body =
            buildString {
                appendLine("### Site host")
                appendLine(host)
                appendLine()
                appendLine("### yt-dlp version")
                appendLine(ytDlpVersion)
                appendLine()
                appendLine("### Error excerpt")
                appendLine("```")
                appendLine(errorExcerpt)
                appendLine("```")
                appendLine()
                appendLine("### Device info")
                appendLine(deviceInfo)
            }

        val issueUri =
            Uri.parse(UpdateUtil.PROJECT_ISSUES_URL)
                .buildUpon()
                .appendQueryParameter("title", title)
                .appendQueryParameter("body", body)
                .build()

        return Intent(Intent.ACTION_VIEW, issueUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun openBrokenSiteIssue(
        context: Context,
        failedUrl: String,
        errorMessage: String,
    ) {
        val intent = buildIssueIntent(context, failedUrl, errorMessage)
        runCatching { context.startActivity(intent) }
            .onFailure { context.makeToast(R.string.report_broken_site_open_failed) }
    }

    private fun buildDeviceInfo(context: Context): String {
        val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val release =
            if (Build.VERSION.SDK_INT >= 30) Build.VERSION.RELEASE_OR_CODENAME
            else Build.VERSION.RELEASE
        val appVer =
            runCatching {
                val pkg = App.packageInfo
                val code =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkg.longVersionCode
                    else @Suppress("DEPRECATION") pkg.versionCode.toLong()
                "${pkg.versionName} ($code)"
            }.getOrDefault(context.packageName)
        return "App: $appVer\nDevice: $model\nAndroid: $release (API ${Build.VERSION.SDK_INT})"
    }
}
