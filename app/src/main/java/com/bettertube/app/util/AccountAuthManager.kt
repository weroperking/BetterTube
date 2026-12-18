package com.bettertube.app.util

import android.content.Context
import android.webkit.CookieManager
import com.bettertube.app.App
import com.bettertube.app.R
import com.bettertube.app.util.FileUtil.getCookiesFile
import com.bettertube.app.util.PreferenceUtil.COOKIE_HEADER
import com.bettertube.app.util.PreferenceUtil.getBoolean
import com.bettertube.app.util.PreferenceUtil.getString
import com.bettertube.app.util.PreferenceUtil.updateBoolean
import com.bettertube.app.util.PreferenceUtil.updateString
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class AccountSessionState(
    val isSignedIn: Boolean = false,
    val displayName: String = "",
    val avatarUrl: String? = null,
    val restrictedModeEnabled: Boolean = false,
    val companyId: String? = null,
    val companyName: String? = null,
    val plan: String = "free",
    val monthlySpend: Double = 0.0,
    val isTrialing: Boolean = false,
)

object AccountAuthManager {
    private val authCookieNames = setOf("SAPISID", "__Secure-3PAPISID", "SID", "__Secure-3PSID", "HSID", "SSID")
    private val cookieDomains =
        listOf(
            "https://www.youtube.com",
            "https://music.youtube.com",
            "https://m.youtube.com",
            "https://youtube.com",
            "https://accounts.youtube.com",
            "https://accounts.google.com",
            "https://www.google.com",
        )

    private val _accountState = MutableStateFlow(readInitialState())
    val accountState: StateFlow<AccountSessionState> = _accountState.asStateFlow()

    private fun readInitialState(): AccountSessionState {
        val cookiesExist = runCatching { App.context.getCookiesFile().exists() }.getOrDefault(false)
        val signedIn =
            runCatching {
                YOUTUBE_SIGNED_IN.getBoolean(false) && COOKIES.getBoolean(false) && cookiesExist
            }.getOrDefault(false)
        val name = runCatching { YOUTUBE_ACCOUNT_NAME.getString("") }.getOrDefault("")
        val avatar = runCatching { YOUTUBE_ACCOUNT_AVATAR.getString("") }.getOrNull()?.takeIf { it.isNotBlank() }
        val restricted = runCatching { YOUTUBE_RESTRICTED_MODE.getBoolean(false) }.getOrDefault(false)
        return AccountSessionState(
            isSignedIn = signedIn,
            displayName = name,
            avatarUrl = avatar,
            restrictedModeEnabled = restricted,
        )
    }

    fun hasYouTubeAuthCookiesInWebView(): Boolean {
        val manager = runCatching { CookieManager.getInstance() }.getOrNull() ?: return false
        val rawYoutube = runCatching { manager.getCookie("https://www.youtube.com") }.getOrNull().orEmpty()
        val rawMusic = runCatching { manager.getCookie("https://music.youtube.com") }.getOrNull().orEmpty()
        val rawMobile = runCatching { manager.getCookie("https://m.youtube.com") }.getOrNull().orEmpty()
        val combined = "$rawYoutube; $rawMusic; $rawMobile"
        return hasAuthTokensInCookieHeader(combined)
    }

    fun hasAuthTokensInCookieHeader(cookieHeader: String): Boolean {
        if (cookieHeader.isBlank()) return false
        return cookieHeader.split(';').any { entry ->
            val idx = entry.indexOf('=')
            if (idx <= 0) return@any false
            val name = entry.substring(0, idx).trim()
            val value = entry.substring(idx + 1).trim()
            name in authCookieNames && value.isNotEmpty()
        }
    }

    fun syncWebViewAuthCookiesIfNeeded(context: Context, force: Boolean = false) {
        val cookiesFile = context.getCookiesFile()
        if (!force && cookiesFile.exists() && cookiesFile.length() > 64L) {
            val ageMs = System.currentTimeMillis() - cookiesFile.lastModified()
            if (ageMs in 0L..600_000L && hasAuthTokensInNetscape(runCatching { cookiesFile.readText() }.getOrDefault(""))) {
                return
            }
        }
        val hasWebViewAuth = hasYouTubeAuthCookiesInWebView()
        if (!hasWebViewAuth && !YOUTUBE_SIGNED_IN.getBoolean(false)) return
        runCatching {
            val managerContent = buildNetscapeCookiesFromManager()
            val dbContent = DownloadUtil.getCookiesContentFromDatabase().getOrNull().orEmpty()
            val merged = mergeNetscapeCookieSources(primary = managerContent, secondary = dbContent)
            if (merged.isNotBlank() && hasAuthTokensInNetscape(merged)) {
                val withPref =
                    applyRestrictedModeToNetscapeContent(
                        content = merged,
                        restricted = _accountState.value.restrictedModeEnabled,
                    )
                FileUtil.writeContentToFile(withPref, cookiesFile)
                COOKIES.updateBoolean(true)
            }
        }
    }

    suspend fun exportCookiesAndCompleteSignIn(
        context: Context,
        extractedDisplayName: String?,
        extractedAvatarUrl: String?,
    ): Result<AccountSessionState> =
        withContext(Dispatchers.IO) {
            runCatching {
                runCatching { CookieManager.getInstance().flush() }
                syncRestrictedModeCookieToWebView(_accountState.value.restrictedModeEnabled)

                val managerContent = buildNetscapeCookiesFromManager()
                val dbContent = DownloadUtil.getCookiesContentFromDatabase().getOrNull().orEmpty()
                val rawContent =
                    mergeNetscapeCookieSources(
                        primary = managerContent,
                        secondary = dbContent,
                    )

                check(rawContent.isNotBlank() && hasAuthTokensInNetscape(rawContent)) {
                    context.getString(R.string.account_no_cookies_found)
                }

                val withPref =
                    applyRestrictedModeToNetscapeContent(
                        content = rawContent,
                        restricted = _accountState.value.restrictedModeEnabled,
                    )
                FileUtil.writeContentToFile(withPref, context.getCookiesFile())
                COOKIES.updateBoolean(true)
                YOUTUBE_SIGNED_IN.updateBoolean(true)

                val defaultDisplayName = context.getString(R.string.account_default_display_name)
                var cleanName =
                    extractedDisplayName?.trim()?.takeIf {
                        it.isNotBlank() && !it.equals(defaultDisplayName, ignoreCase = true)
                    }
                var cleanAvatar = extractedAvatarUrl?.trim()?.takeIf { it.isNotBlank() }

                val needsDataSyncId = YOUTUBE_DATA_SYNC_ID.getString("").isBlank()
                if (cleanName == null || cleanAvatar == null || needsDataSyncId) {
                    val fetched = fetchYouTubeProfileFromCookies(rawContent)
                    if (cleanName == null) cleanName = fetched.first
                    if (cleanAvatar == null) cleanAvatar = fetched.second
                }

                val finalName =
                    cleanName
                        ?: YOUTUBE_ACCOUNT_NAME.getString("").takeIf { it.isNotBlank() }
                        ?: defaultDisplayName
                val finalAvatar =
                    cleanAvatar
                        ?: YOUTUBE_ACCOUNT_AVATAR.getString("").takeIf { it.isNotBlank() }

                YOUTUBE_ACCOUNT_NAME.updateString(finalName)
                YOUTUBE_ACCOUNT_AVATAR.updateString(finalAvatar.orEmpty())

                val next =
                    AccountSessionState(
                        isSignedIn = true,
                        displayName = finalName,
                        avatarUrl = finalAvatar,
                        restrictedModeEnabled = _accountState.value.restrictedModeEnabled,
                    )
                _accountState.value = next
                next
            }
        }

    suspend fun syncProfileIfNeeded(context: Context) =
        withContext(Dispatchers.IO) {
            val state = _accountState.value
            if (!state.isSignedIn) return@withContext
            val defaultName = context.getString(R.string.account_default_display_name)
            val needsName = state.displayName.isBlank() || state.displayName == defaultName
            val needsAvatar = state.avatarUrl.isNullOrBlank()
            val needsSyncId = YOUTUBE_DATA_SYNC_ID.getString("").isBlank()
            if (!needsName && !needsAvatar && !needsSyncId) return@withContext

            val netscapeContent =
                runCatching {
                    val file = context.getCookiesFile()
                    if (file.exists()) file.readText() else ""
                }.getOrDefault("")
            if (netscapeContent.isBlank()) return@withContext

            val (fetchedName, fetchedAvatar) = fetchYouTubeProfileFromCookies(netscapeContent)
            val updatedName =
                if (needsName && !fetchedName.isNullOrBlank()) fetchedName else state.displayName
            val updatedAvatar =
                if (needsAvatar && !fetchedAvatar.isNullOrBlank()) fetchedAvatar
                else state.avatarUrl

            if (updatedName != state.displayName || updatedAvatar != state.avatarUrl) {
                YOUTUBE_ACCOUNT_NAME.updateString(updatedName)
                YOUTUBE_ACCOUNT_AVATAR.updateString(updatedAvatar.orEmpty())
                _accountState.update {
                    it.copy(displayName = updatedName, avatarUrl = updatedAvatar)
                }
            }
        }

    private fun fetchYouTubeProfileFromCookies(netscapeContent: String): Pair<String?, String?> {
        val cookieMap = parseYouTubeCookieMap(netscapeContent)
        if (cookieMap.isEmpty()) return null to null
        val cookieHeader = cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
        val sapisid =
            cookieMap["SAPISID"]
                ?: cookieMap["__Secure-3PAPISID"]
                ?: cookieMap["__Secure-1PAPISID"]
                ?: ""

        val client =
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()

        // 1. Try InnerTube account_menu endpoint when SAPISID is available
        var foundName: String? = null
        var foundAvatar: String? = null
        if (sapisid.isNotBlank()) {
            runCatching {
                val timestamp = System.currentTimeMillis() / 1000L
                val origin = "https://www.youtube.com"
                val digest =
                    MessageDigest.getInstance("SHA-1")
                        .digest("$timestamp $sapisid $origin".toByteArray(Charsets.UTF_8))
                        .joinToString("") { "%02x".format(it) }
                val bodyJson =
                    """{"context":{"client":{"clientName":"WEB","clientVersion":"2.20241126.01.00","hl":"en","gl":"US"}}}"""
                val req =
                    Request.Builder()
                        .url("https://www.youtube.com/youtubei/v1/account/account_menu?prettyPrint=false")
                        .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .header("Cookie", cookieHeader)
                        .header("Origin", origin)
                        .header("Referer", "https://www.youtube.com/")
                        .header("Authorization", "SAPISIDHASH ${timestamp}_$digest")
                        .header("X-Origin", origin)
                        .header("User-Agent", DESKTOP_UA)
                        .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val jsonStr = resp.body?.string().orEmpty()
                        if (jsonStr.isNotBlank()) {
                            val parsed = parseAccountMenuJson(jsonStr)
                            foundName = parsed.first
                            foundAvatar = parsed.second
                        }
                    }
                }
            }
        }

        // 2. HTML fallback & DATASYNC_ID extraction via authenticated https://www.youtube.com/feed/you
        val needsDataSyncId = YOUTUBE_DATA_SYNC_ID.getString("").isBlank()
        if (foundName.isNullOrBlank() || foundAvatar.isNullOrBlank() || needsDataSyncId) {
            runCatching {
                val req =
                    Request.Builder()
                        .url("https://www.youtube.com/feed/you")
                        .get()
                        .header("Cookie", cookieHeader)
                        .header("User-Agent", DESKTOP_UA)
                        .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val html = resp.body?.string().orEmpty()
                        val dataSyncId =
                            Regex(""""DATASYNC_ID"\s*:\s*"([^"]+)"""")
                                .find(html)
                                ?.groupValues
                                ?.getOrNull(1)
                                ?.unescapeJsonString()
                                ?.takeIf { it.isNotBlank() }
                                ?: Regex(""""datasyncId"\s*:\s*"([^"]+)"""")
                                    .find(html)
                                    ?.groupValues
                                    ?.getOrNull(1)
                                    ?.unescapeJsonString()
                                    ?.takeIf { it.isNotBlank() }
                        if (!dataSyncId.isNullOrBlank()) {
                            YOUTUBE_DATA_SYNC_ID.updateString(dataSyncId)
                        }
                        if (foundName.isNullOrBlank()) {
                            foundName =
                                Regex("\"accountName\"\\s*:\\s*\\{\"simpleText\"\\s*:\\s*\"([^\"]+)\"")
                                    .find(html)
                                    ?.groupValues
                                    ?.getOrNull(1)
                                    ?.unescapeJsonString()
                                    ?.takeIf { it.isNotBlank() }
                        }
                        if (foundAvatar.isNullOrBlank()) {
                            foundAvatar =
                                Regex("\"accountPhoto\"\\s*:\\s*\\{\"thumbnails\"\\s*:\\s*\\[\\s*\\{\"url\"\\s*:\\s*\"([^\"]+)\"")
                                    .find(html)
                                    ?.groupValues
                                    ?.getOrNull(1)
                                    ?.unescapeJsonString()
                                    ?.toHttpsUrl()
                                    ?.takeIf { it.isNotBlank() }
                        }
                    }
                }
            }
        }

        return foundName to foundAvatar
    }

    private fun parseAccountMenuJson(jsonStr: String): Pair<String?, String?> {
        val root = JSONObject(jsonStr)
        val header =
            root.optJSONArray("actions")
                ?.optJSONObject(0)
                ?.optJSONObject("openPopupAction")
                ?.optJSONObject("popup")
                ?.optJSONObject("multiPageMenuRenderer")
                ?.optJSONObject("header")
                ?.optJSONObject("activeAccountHeaderRenderer")
        if (header != null) {
            val name =
                header.optJSONObject("accountName")?.optString("simpleText")?.takeIf {
                    it.isNotBlank()
                }
                    ?: header.optJSONObject("accountName")
                        ?.optJSONArray("runs")
                        ?.optJSONObject(0)
                        ?.optString("text")
                        ?.takeIf { it.isNotBlank() }
            val thumbs = header.optJSONObject("accountPhoto")?.optJSONArray("thumbnails")
            val avatar =
                thumbs
                    ?.takeIf { it.length() > 0 }
                    ?.optJSONObject(thumbs.length() - 1)
                    ?.optString("url")
                    ?.toHttpsUrl()
                    ?.takeIf { it.isNotBlank() }
            return name to avatar
        }
        return null to null
    }

    private fun parseYouTubeCookieMap(netscapeContent: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        netscapeContent.lineSequence().forEach { line ->
            if (line.isBlank() || line.startsWith("#")) return@forEach
            val cols = line.split('\t')
            if (cols.size >= 7 &&
                (cols[0].contains("youtube.com", ignoreCase = true) ||
                    cols[0].contains("google.com", ignoreCase = true))
            ) {
                val k = cols[5].trim()
                val v = cols[6].trim()
                if (k.isNotEmpty()) map[k] = v
            }
        }
        return map
    }

    private fun String.unescapeJsonString(): String =
        runCatching { JSONObject("{\"v\":\"$this\"}").getString("v") }.getOrDefault(this)

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    suspend fun setRestrictedMode(context: Context, enabled: Boolean) =
        withContext(Dispatchers.IO) {
            YOUTUBE_RESTRICTED_MODE.updateBoolean(enabled)
            syncRestrictedModeCookieToWebView(enabled)
            val cookiesFile = context.getCookiesFile()
            if (cookiesFile.exists()) {
                val updated =
                    applyRestrictedModeToNetscapeContent(
                        content = cookiesFile.readText(),
                        restricted = enabled,
                    )
                FileUtil.writeContentToFile(updated, cookiesFile)
            }
            _accountState.update { it.copy(restrictedModeEnabled = enabled) }
        }

    suspend fun signOut(context: Context) =
        withContext(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                runCatching {
                    val manager = CookieManager.getInstance()
                    manager.removeAllCookies(null)
                    manager.flush()
                }
            }
            runCatching { context.getCookiesFile().delete() }
            COOKIES.updateBoolean(false)
            YOUTUBE_SIGNED_IN.updateBoolean(false)
            YOUTUBE_ACCOUNT_NAME.updateString("")
            YOUTUBE_ACCOUNT_AVATAR.updateString("")
            YOUTUBE_DATA_SYNC_ID.updateString("")
            _accountState.update {
                it.copy(
                    isSignedIn = false,
                    displayName = "",
                    avatarUrl = null,
                )
            }
        }

    private fun syncRestrictedModeCookieToWebView(restricted: Boolean) {
        val manager = runCatching { CookieManager.getInstance() }.getOrNull() ?: return
        val prefCookie =
            if (restricted) {
                "PREF=f2=8000000; Domain=.youtube.com; Path=/; Secure"
            } else {
                "PREF=f2=0; Domain=.youtube.com; Path=/; Secure"
            }
        manager.setCookie("https://www.youtube.com", prefCookie)
        manager.setCookie("https://music.youtube.com", prefCookie)
        manager.setCookie("https://m.youtube.com", prefCookie)
        manager.flush()
    }

    private fun hasAuthTokensInNetscape(content: String): Boolean =
        content.lineSequence().any { line ->
            if (line.isBlank() || line.startsWith("#")) return@any false
            val cols = line.split('\t')
            cols.size >= 7 && cols[5].trim() in authCookieNames && cols[6].trim().isNotEmpty()
        }

    private fun mergeNetscapeCookieSources(primary: String, secondary: String): String {
        val merged = LinkedHashMap<String, String>()
        fun absorb(content: String) {
            content.lineSequence().forEach { line ->
                if (line.isBlank() || line.startsWith("#")) return@forEach
                val cols = line.split('\t')
                if (cols.size >= 7 && cols[5].isNotBlank() && cols[6].trim().isNotEmpty()) {
                    val key = "${cols[0]}|${cols[5]}"
                    if (!merged.containsKey(key)) {
                        merged[key] = line
                    }
                }
            }
        }
        absorb(primary)
        absorb(secondary)
        if (merged.isEmpty()) return ""
        return buildString {
            append(COOKIE_HEADER)
            merged.values.forEach { append(it).append('\n') }
        }
    }

    private fun buildNetscapeCookiesFromManager(): String {
        val manager = runCatching { CookieManager.getInstance() }.getOrNull() ?: return ""
        val seen = LinkedHashMap<String, String>()
        val expiry = (System.currentTimeMillis() / 1000L) + 180L * 86_400L

        cookieDomains.forEach { domainUrl ->
            val domainHost =
                when {
                    domainUrl.contains("accounts.youtube.com") -> "accounts.youtube.com"
                    domainUrl.contains("accounts.google.com") -> "accounts.google.com"
                    domainUrl.contains("google.com") -> ".google.com"
                    else -> ".youtube.com"
                }
            val rawCookieHeader = runCatching { manager.getCookie(domainUrl) }.getOrNull().orEmpty()
            rawCookieHeader.split(';').forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) return@forEach
                val name = pair.substring(0, idx).trim()
                val value = pair.substring(idx + 1).trim()
                if (name.isEmpty() || value.isEmpty()) return@forEach
                val subdomainFlag = if (domainHost.startsWith(".")) "TRUE" else "FALSE"
                val isSecure = if (domainUrl.startsWith("https")) "TRUE" else "FALSE"
                val line = "$domainHost\t$subdomainFlag\t/\t$isSecure\t$expiry\t$name\t$value"
                seen["$domainHost|$name"] = line
            }
        }

        if (seen.isEmpty()) return ""
        return buildString {
            append(COOKIE_HEADER)
            seen.values.forEach { append(it).append('\n') }
        }
    }

    private fun applyRestrictedModeToNetscapeContent(
        content: String,
        restricted: Boolean,
    ): String {
        val lines = content.lines().filter { it.isNotEmpty() }.toMutableList()
        val expiry = (System.currentTimeMillis() / 1000L) + 180L * 86_400L
        var replaced = false
        for (i in lines.indices) {
            val line = lines[i]
            if (line.startsWith("#")) continue
            val cols = line.split('\t')
            if (cols.size >= 7 && cols[0].contains("youtube.com") && cols[5] == "PREF") {
                val updatedValue = updatePrefValue(cols[6], restricted)
                lines[i] =
                    "${cols[0]}\t${cols[1]}\t${cols[2]}\t${cols[3]}\t${cols[4]}\tPREF\t$updatedValue"
                replaced = true
            }
        }
        if (!replaced && lines.isNotEmpty()) {
            val prefVal = if (restricted) "f2=8000000" else "f2=0"
            lines.add(".youtube.com\tTRUE\t/\tTRUE\t$expiry\tPREF\t$prefVal")
        }
        return lines.joinToString("\n") + "\n"
    }

    private fun updatePrefValue(existing: String, restricted: Boolean): String {
        val parts =
            existing
                .split('&')
                .filter { it.isNotBlank() && !it.startsWith("f2=") }
                .toMutableList()
        parts.add(if (restricted) "f2=8000000" else "f2=0")
        return parts.joinToString("&")
    }
}
