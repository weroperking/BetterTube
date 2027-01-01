package com.bettertube.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.bettertube.app.App
import com.bettertube.app.R
import org.json.JSONObject

/**
 * Integration manager for UserJot (https://userjot.com).
 *
 * Manages the UserJot widget installation (project ID cmxg9d3lo0f7r0kmwf8f9mpwk),
 * user identification with traits (plan, monthlySpend, isTrialing) on user and company,
 * and direct links to Feedback, Roadmap, and Updates.
 */
object UserJotManager {

    const val PROJECT_ID = "cmxg9d3lo0f7r0kmwf8f9mpwk"
    const val FEEDBACK_URL = "https://bettertube.userjot.com/feedback"
    const val ROADMAP_URL = "https://bettertube.userjot.com/roadmap"
    const val UPDATES_URL = "https://bettertube.userjot.com/updates"

    fun buildIdentifyJson(
        accountState: AccountSessionState,
        companyId: String? = accountState.companyId,
        companyName: String? = accountState.companyName,
        plan: String = accountState.plan,
        monthlySpend: Number = accountState.monthlySpend,
        isTrialing: Boolean = accountState.isTrialing,
    ): String {
        val payload =
            buildIdentifyPayload(
                accountState = accountState,
                companyId = companyId,
                companyName = companyName,
                plan = plan,
                monthlySpend = monthlySpend,
                isTrialing = isTrialing,
            )
        return payload.toString()
    }

    fun buildIdentifyPayload(
        accountState: AccountSessionState,
        companyId: String? = accountState.companyId,
        companyName: String? = accountState.companyName,
        plan: String = accountState.plan,
        monthlySpend: Number = accountState.monthlySpend,
        isTrialing: Boolean = accountState.isTrialing,
    ): JSONObject {
        val payload = JSONObject()
        val userId =
            if (accountState.isSignedIn && accountState.displayName.isNotBlank()) {
                "yt_${accountState.displayName.hashCode().toUInt().toString(16)}"
            } else {
                "guest_${App.context.packageName.hashCode().toUInt().toString(16)}"
            }
        val displayName =
            if (accountState.isSignedIn && accountState.displayName.isNotBlank()) {
                accountState.displayName
            } else {
                "BetterTube User"
            }

        val traitsJson =
            JSONObject().apply {
                put("plan", plan)
                put("monthlySpend", monthlySpend)
                put("isTrialing", isTrialing)
            }

        val userObj =
            JSONObject().apply {
                put("id", userId)
                put("name", displayName)
                accountState.avatarUrl?.takeIf { it.isNotBlank() }?.let { put("avatar", it) }
                put("traits", traitsJson)
            }
        payload.put("user", userObj)

        val resolvedCompanyId = companyId?.trim()?.takeIf { it.isNotEmpty() }
        if (resolvedCompanyId != null) {
            val companyObj =
                JSONObject().apply {
                    put("id", resolvedCompanyId)
                    put("name", companyName?.trim()?.takeIf { it.isNotEmpty() } ?: resolvedCompanyId)
                    put(
                        "traits",
                        JSONObject().apply {
                            put("plan", plan)
                            put("monthlySpend", monthlySpend)
                            put("isTrialing", isTrialing)
                        },
                    )
                }
            payload.put("company", companyObj)
        }

        return payload
    }

    fun buildWidgetHtml(accountState: AccountSessionState): String {
        val identifyScript =
            if (accountState.isSignedIn) {
                val json = buildIdentifyJson(accountState)
                "window.uj && window.uj('identify', $json);"
            } else {
                ""
            }

        return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
          <style>
            html, body {
              margin: 0;
              padding: 0;
              background-color: transparent;
              color: #FFFFFF;
              font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
              overflow-x: hidden;
            }
          </style>
        </head>
        <body>
          <script>
            window.uj ||= new Proxy(
              {},
              {
                get: (_, p) => p == 'then' ? 0 : (...a) => {
                  (window['\u0024ujq'] ||= []).push([p, ...a]);
                }
              }
            );
            uj.init('$PROJECT_ID');
            $identifyScript
          </script>
          <script type="module" async src="https://cdn.userjot.com/sdk/v3/uj.js" data-project="$PROJECT_ID"></script>
        </body>
        </html>
        """.trimIndent()
    }

    fun buildBugReportUserJotUrl(failedUrl: String = "", errorMessage: String = ""): String {
        val builder = Uri.parse(FEEDBACK_URL).buildUpon()
        builder.appendQueryParameter("category", "bug")

        val host = if (failedUrl.isNotBlank()) BrokenSiteReportUtil.extractHostOnly(failedUrl) else ""
        if (host.isNotBlank() && host != "unknown") {
            builder.appendQueryParameter("title", "Bug: issue with $host")
        } else {
            builder.appendQueryParameter("title", "Bug report")
        }

        val details =
            buildString {
                if (failedUrl.isNotBlank()) {
                    append("URL: ").appendLine(failedUrl)
                }
                if (errorMessage.isNotBlank()) {
                    val excerpt = BrokenSiteReportUtil.sanitizeErrorExcerpt(errorMessage, host)
                    append("Error details: ").appendLine(excerpt)
                }
                append("App: BetterTube v").append(App.packageInfo.versionName ?: com.bettertube.app.BuildConfig.VERSION_NAME)
                append(" (Android ").append(Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT.toString()).append(")")
            }
        builder.appendQueryParameter("description", details)
        return builder.build().toString()
    }

    fun openUrl(context: Context, url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            context.makeToast(context.getString(R.string.feedback_open_failed))
        }
    }

    fun openFeedback(context: Context) = openUrl(context, FEEDBACK_URL)

    fun openRoadmap(context: Context) = openUrl(context, ROADMAP_URL)

    fun openUpdates(context: Context) = openUrl(context, UPDATES_URL)
}
