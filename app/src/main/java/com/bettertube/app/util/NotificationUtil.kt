package com.bettertube.app.util

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE
import com.bettertube.app.App.Companion.context
import com.bettertube.app.MainActivity
import com.bettertube.app.NotificationActionReceiver
import com.bettertube.app.NotificationActionReceiver.Companion.ACTION_CANCEL_TASK
import com.bettertube.app.NotificationActionReceiver.Companion.ACTION_ERROR_REPORT
import com.bettertube.app.NotificationActionReceiver.Companion.ACTION_KEY
import com.bettertube.app.NotificationActionReceiver.Companion.ERROR_REPORT_KEY
import com.bettertube.app.NotificationActionReceiver.Companion.NOTIFICATION_ID_KEY
import com.bettertube.app.NotificationActionReceiver.Companion.TASK_ID_KEY
import com.bettertube.app.R
import com.bettertube.app.util.PreferenceUtil.getBoolean
import com.bettertube.app.util.PreferenceUtil.getLong
import com.bettertube.app.util.PreferenceUtil.updateLong

private const val TAG = "NotificationUtil"

@SuppressLint("StaticFieldLeak")
object NotificationUtil {
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private const val PROGRESS_MAX = 100
    private const val PROGRESS_INITIAL = 0
    private const val CHANNEL_ID = "download_notification"
    private const val SERVICE_CHANNEL_ID = "download_service"
    private const val PUSH_CHANNEL_ID = "push_notifications"
    private const val TOOLBAR_CHANNEL_ID = "quick_toolbar"
    private const val NOTIFICATION_GROUP_ID = "bettertube.download.notification"
    private const val DEFAULT_NOTIFICATION_ID = 100
    const val SERVICE_NOTIFICATION_ID = 123
    private const val TOOL_UPDATE_NOTIFICATION_ID = 201
    private const val ENGINE_UPDATE_NOTIFICATION_ID = 202
    private const val RECOMMENDED_NOTIFICATION_ID = 203
    private const val TOOLBAR_NOTIFICATION_ID = 204
    private const val RECOMMENDED_COOLDOWN_MS = 12 * 3_600_000L
    private const val COLOR_BRAND_ORANGE = 0xFFFF5A00.toInt()
    private const val COLOR_DARK_BADGE_BG = 0xFF141417.toInt()
    private const val COLOR_SUCCESS_GREEN = 0xFF22C55E.toInt()
    @Volatile private var cachedBrandBadge: Bitmap? = null
    private lateinit var serviceNotification: Notification

    @RequiresApi(Build.VERSION_CODES.O)
    fun createNotificationChannel() {
        val name = context.getString(R.string.channel_name)
        val descriptionText = context.getString(R.string.channel_description)
        val importance = NotificationManager.IMPORTANCE_LOW
        val channelGroup =
            NotificationChannelGroup(NOTIFICATION_GROUP_ID, context.getString(R.string.download))
        val channel =
            NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                group = NOTIFICATION_GROUP_ID
            }
        val serviceChannel =
            NotificationChannel(SERVICE_CHANNEL_ID, name, importance).apply {
                description = context.getString(R.string.service_title)
                group = NOTIFICATION_GROUP_ID
            }
        val pushChannel =
            NotificationChannel(
                    PUSH_CHANNEL_ID,
                    context.getString(R.string.push_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
                .apply {
                    description = context.getString(R.string.push_channel_description)
                }
        val toolbarChannel =
            NotificationChannel(
                    TOOLBAR_CHANNEL_ID,
                    context.getString(R.string.toolbar_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                )
                .apply {
                    description = context.getString(R.string.toolbar_channel_description)
                    setShowBadge(false)
                }
        notificationManager.createNotificationChannelGroup(channelGroup)
        notificationManager.createNotificationChannel(channel)
        notificationManager.createNotificationChannel(serviceChannel)
        notificationManager.createNotificationChannel(pushChannel)
        notificationManager.createNotificationChannel(toolbarChannel)
    }

    fun notifyProgress(
        title: String,
        notificationId: Int = DEFAULT_NOTIFICATION_ID,
        progress: Int = PROGRESS_INITIAL,
        taskId: String? = null,
        text: String? = null,
    ) {
        if (!NOTIFICATION.getBoolean() || !NOTIFICATION_PROGRESS.getBoolean()) return
        val pendingIntent =
            taskId?.let {
                Intent(context.applicationContext, NotificationActionReceiver::class.java)
                    .putExtra(TASK_ID_KEY, taskId)
                    .putExtra(NOTIFICATION_ID_KEY, notificationId)
                    .putExtra(ACTION_KEY, ACTION_CANCEL_TASK)
                    .run {
                        PendingIntent.getBroadcast(
                            context.applicationContext,
                            notificationId,
                            this,
                            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
                        )
                    }
            }

        val compactStatus = formatCompactProgressStatus(progress = progress, rawLine = text)

        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bettertube)
            .setColor(COLOR_BRAND_ORANGE)
            .setSubText(context.getString(R.string.app_name))
            .setContentTitle(title)
            .setContentText(compactStatus)
            .setLargeIcon(brandBadgeLargeIcon())
            .setProgress(PROGRESS_MAX, progress, progress <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setStyle(NotificationCompat.BigTextStyle().bigText(compactStatus ?: text))
            .run {
                pendingIntent?.let {
                    addAction(R.drawable.outline_cancel_24, context.getString(R.string.cancel), it)
                }
                notificationManager.notify(notificationId, build())
            }
    }

    internal fun formatCompactProgressStatus(progress: Int, rawLine: String?): String? {
        if (rawLine.isNullOrBlank()) {
            return if (progress > 0) context.getString(R.string.downloading_progress_format, progress)
            else null
        }
        val speedMatch =
            Regex("""(?:at\s+)?([0-9]+(?:\.[0-9]+)?\s*[KMGTP]?i?B/s)""", RegexOption.IGNORE_CASE)
                .find(rawLine)
                ?.groupValues
                ?.getOrNull(1)
                ?.replace(" ", "")
        val etaMatch =
            Regex("""ETA\s+([0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?)""", RegexOption.IGNORE_CASE)
                .find(rawLine)
                ?.groupValues
                ?.getOrNull(1)
                ?.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }

        return when {
            progress > 0 && !speedMatch.isNullOrBlank() && !etaMatch.isNullOrBlank() ->
                context.getString(
                    R.string.notification_progress_speed_eta,
                    progress,
                    speedMatch,
                    etaMatch,
                )
            progress > 0 && !speedMatch.isNullOrBlank() ->
                context.getString(
                    R.string.notification_progress_pct_speed,
                    progress,
                    speedMatch,
                )
            progress > 0 -> context.getString(R.string.downloading_progress_format, progress)
            !speedMatch.isNullOrBlank() -> speedMatch
            else -> rawLine.trim()
        }
    }

    fun finishNotification(
        notificationId: Int = DEFAULT_NOTIFICATION_ID,
        title: String? = null,
        text: String? = null,
        intent: PendingIntent? = null,
        largeIcon: Bitmap? = null,
    ) {
        Log.d(TAG, "finishNotification: ")
        notificationManager.cancel(notificationId)
        if (!NOTIFICATION.getBoolean() || !NOTIFICATION_COMPLETED.getBoolean()) return

        val resolvedText = text?.takeIf { it.isNotBlank() } ?: context.getString(R.string.notification_download_saved_to)
        val builder =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_check)
                .setColor(COLOR_BRAND_ORANGE)
                .setContentText(resolvedText)
                .setSubText(context.getString(R.string.notification_download_saved_to))
                .setStyle(NotificationCompat.BigTextStyle().bigText(resolvedText))
                .setProgress(PROGRESS_MAX, PROGRESS_MAX, false)
                .setLargeIcon(withCompletedCheckBadge(largeIcon))
                .setOngoing(false)
                .setAutoCancel(true)
        title?.let { builder.setContentTitle(title) }
        intent?.let { builder.setContentIntent(intent) }
        notificationManager.notify(notificationId, builder.build())
    }

    private fun withCompletedCheckBadge(sourceBitmap: Bitmap?): Bitmap {
        val size = 128
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val circlePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_SUCCESS_GREEN
                style = Paint.Style.FILL
            }
        val checkPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

        if (sourceBitmap != null && !sourceBitmap.isRecycled) {
            val scaled = Bitmap.createScaledBitmap(sourceBitmap, size, size, true)
            canvas.drawBitmap(scaled, 0f, 0f, null)
            val badgeRadius = size * 0.22f
            val cx = size - badgeRadius - 6f
            val cy = size - badgeRadius - 6f
            val borderPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.FILL
                }
            canvas.drawCircle(cx, cy, badgeRadius + 3f, borderPaint)
            canvas.drawCircle(cx, cy, badgeRadius, circlePaint)
            checkPaint.strokeWidth = 6f
            val checkPath =
                Path().apply {
                    moveTo(cx - badgeRadius * 0.45f, cy + badgeRadius * 0.02f)
                    lineTo(cx - badgeRadius * 0.1f, cy + badgeRadius * 0.36f)
                    lineTo(cx + badgeRadius * 0.48f, cy - badgeRadius * 0.30f)
                }
            canvas.drawPath(checkPath, checkPaint)
        } else {
            val base = brandBadgeLargeIcon()
            canvas.drawBitmap(base, 0f, 0f, null)
            val badgeRadius = size * 0.21f
            val cx = size - badgeRadius - 6f
            val cy = size - badgeRadius - 6f
            val borderPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = COLOR_DARK_BADGE_BG
                    style = Paint.Style.FILL
                }
            canvas.drawCircle(cx, cy, badgeRadius + 3.5f, borderPaint)
            canvas.drawCircle(cx, cy, badgeRadius, circlePaint)
            checkPaint.strokeWidth = 6f
            val checkPath =
                Path().apply {
                    moveTo(cx - badgeRadius * 0.44f, cy + badgeRadius * 0.02f)
                    lineTo(cx - badgeRadius * 0.10f, cy + badgeRadius * 0.36f)
                    lineTo(cx + badgeRadius * 0.46f, cy - badgeRadius * 0.30f)
                }
            canvas.drawPath(checkPath, checkPaint)
        }
        return output
    }

    private fun brandBadgeLargeIcon(): Bitmap {
        cachedBrandBadge?.takeIf { !it.isRecycled }?.let { return it }
        val size = 128
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = size / 2f
        val cy = size / 2f
        val outerRadius = size * 0.45f

        val bgPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_DARK_BADGE_BG
                style = Paint.Style.FILL
            }
        val ringPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_BRAND_ORANGE
                style = Paint.Style.STROKE
                strokeWidth = 7f
            }
        val accentPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_BRAND_ORANGE
                style = Paint.Style.FILL
            }
        canvas.drawCircle(cx, cy, outerRadius, bgPaint)
        canvas.drawCircle(cx, cy, outerRadius - 3.5f, ringPaint)

        // Crisp centered BetterTube play glyph inside the emblem
        val playPath =
            Path().apply {
                moveTo(cx - size * 0.11f, cy - size * 0.16f)
                lineTo(cx + size * 0.19f, cy)
                lineTo(cx - size * 0.11f, cy + size * 0.16f)
                close()
            }
        canvas.drawPath(playPath, accentPaint)
        cachedBrandBadge = bitmap
        return bitmap
    }

    fun finishNotificationForCustomCommands(
        notificationId: Int = DEFAULT_NOTIFICATION_ID,
        title: String? = null,
        text: String? = null,
    ) {
        val builder =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_check)
                .setColor(COLOR_BRAND_ORANGE)
                .setContentText(text)
                .setProgress(PROGRESS_MAX, PROGRESS_MAX, false)
                .setLargeIcon(withCompletedCheckBadge(null))
                .setAutoCancel(true)
                .setOngoing(false)
                .setStyle(null)
        title?.let { builder.setContentTitle(title) }

        notificationManager.notify(notificationId, builder.build())
    }

    fun makeServiceNotification(intent: PendingIntent, text: String? = null): Notification {
        serviceNotification =
            NotificationCompat.Builder(context, SERVICE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_bettertube)
                .setColor(COLOR_BRAND_ORANGE)
                .setContentTitle(context.getString(R.string.service_title))
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(intent)
                .setForegroundServiceBehavior(FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        return serviceNotification
    }

    fun updateServiceNotificationForPlaylist(index: Int, itemCount: Int) {
        serviceNotification =
            NotificationCompat.Builder(context, serviceNotification)
                .setContentTitle(context.getString(R.string.service_title) + " ($index/$itemCount)")
                .build()
        notificationManager.notify(SERVICE_NOTIFICATION_ID, serviceNotification)
    }

    fun cancelNotification(notificationId: Int) {
        notificationManager.cancel(notificationId)
    }

    fun notifyError(
        title: String,
        textId: Int = R.string.download_error_msg,
        notificationId: Int,
        report: String,
    ) {
        if (!NOTIFICATION.getBoolean() || !NOTIFICATION_COMPLETED.getBoolean()) return

        val intent =
            Intent()
                .setClass(context, NotificationActionReceiver::class.java)
                .putExtra(NOTIFICATION_ID_KEY, notificationId)
                .putExtra(ERROR_REPORT_KEY, report)
                .putExtra(ACTION_KEY, ACTION_ERROR_REPORT)

        val pendingIntent =
            PendingIntent.getBroadcast(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_ONE_SHOT or
                    PendingIntent.FLAG_IMMUTABLE or
                    PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val fallbackMessage = context.getString(textId)
        val conciseReport =
            report.lineSequence()
                .map { it.trim() }
                .firstOrNull { line ->
                    line.isNotBlank() &&
                        !line.startsWith("App version", ignoreCase = true) &&
                        !line.startsWith("Device info", ignoreCase = true)
                }
                ?.take(200)
                ?: fallbackMessage
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bettertube)
            .setColor(COLOR_BRAND_ORANGE)
            .setSubText(context.getString(R.string.app_name))
            .setContentTitle(title)
            .setContentText(conciseReport)
            .setStyle(NotificationCompat.BigTextStyle().bigText(conciseReport))
            .setOngoing(false)
            .setAutoCancel(true)
            .addAction(
                R.drawable.outline_content_copy_24,
                context.getString(R.string.copy_error_report),
                pendingIntent,
            )
            .run {
                notificationManager.cancel(notificationId)
                notificationManager.notify(notificationId, build())
            }
    }

    fun notifyToolUpdate(
        title: String,
        text: String,
        isEngineUpdate: Boolean = false,
    ) {
        if (!NOTIFICATION.getBoolean() || !NOTIFICATION_TOOLS.getBoolean()) return
        val openAppIntent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, "Settings")
            }
        val pendingIntent =
            PendingIntent.getActivity(
                context,
                if (isEngineUpdate) ENGINE_UPDATE_NOTIFICATION_ID else TOOL_UPDATE_NOTIFICATION_ID,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat.Builder(context, PUSH_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_bettertube)
                .setColor(COLOR_BRAND_ORANGE)
                .setLargeIcon(brandBadgeLargeIcon())
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
        notificationManager.notify(
            if (isEngineUpdate) ENGINE_UPDATE_NOTIFICATION_ID else TOOL_UPDATE_NOTIFICATION_ID,
            notification,
        )
    }

    fun notifyRecommendedContent(
        title: String,
        text: String,
        targetUrl: String? = null,
    ) {
        if (!NOTIFICATION.getBoolean() || !NOTIFICATION_RECOMMENDED.getBoolean()) return
        val now = System.currentTimeMillis()
        val lastSent = NOTIFICATION_LAST_RECOMMENDED_AT.getLong(0L)
        if (lastSent > 0L && now - lastSent < RECOMMENDED_COOLDOWN_MS) return
        NOTIFICATION_LAST_RECOMMENDED_AT.updateLong(now)

        val openIntent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, "Download")
                if (!targetUrl.isNullOrBlank()) {
                    putExtra(MainActivity.EXTRA_OPEN_URL, targetUrl)
                }
            }
        val pendingIntent =
            PendingIntent.getActivity(
                context,
                RECOMMENDED_NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat.Builder(context, PUSH_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_bettertube)
                .setColor(COLOR_BRAND_ORANGE)
                .setLargeIcon(brandBadgeLargeIcon())
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
        notificationManager.notify(RECOMMENDED_NOTIFICATION_ID, notification)
    }

    fun syncToolbarNotification(enabled: Boolean = NOTIFICATION_TOOLBAR.getBoolean()) {
        if (!enabled || !NOTIFICATION.getBoolean()) {
            notificationManager.cancel(TOOLBAR_NOTIFICATION_ID)
            return
        }
        val searchIntent =
            PendingIntent.getActivity(
                context,
                TOOLBAR_NOTIFICATION_ID + 1,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_OPEN_TAB, "Download")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val libraryIntent =
            PendingIntent.getActivity(
                context,
                TOOLBAR_NOTIFICATION_ID + 2,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_OPEN_TAB, "Play")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat.Builder(context, TOOLBAR_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_bettertube)
                .setColor(COLOR_BRAND_ORANGE)
                .setLargeIcon(brandBadgeLargeIcon())
                .setContentTitle(context.getString(R.string.notification_toolbar_title))
                .setContentText(context.getString(R.string.notification_toolbar_body))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(searchIntent)
                .addAction(
                    0,
                    context.getString(R.string.notification_toolbar_action_search),
                    searchIntent,
                )
                .addAction(
                    0,
                    context.getString(R.string.notification_toolbar_action_library),
                    libraryIntent,
                )
                .build()
        notificationManager.notify(TOOLBAR_NOTIFICATION_ID, notification)
    }

    fun makeNotificationForCustomCommand(
        notificationId: Int,
        taskId: String,
        progress: Int,
        text: String? = null,
        templateName: String,
        taskUrl: String,
    ) {
        if (!NOTIFICATION.getBoolean()) return

        val intent =
            Intent(context.applicationContext, NotificationActionReceiver::class.java)
                .putExtra(TASK_ID_KEY, taskId)
                .putExtra(NOTIFICATION_ID_KEY, notificationId)
                .putExtra(ACTION_KEY, ACTION_CANCEL_TASK)

        val pendingIntent =
            PendingIntent.getBroadcast(
                context.applicationContext,
                notificationId,
                intent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
            )

        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bettertube)
            .setColor(COLOR_BRAND_ORANGE)
            .setContentTitle(
                "[${templateName}_${taskUrl}] " +
                    context.getString(R.string.execute_command_notification)
            )
            .setContentText(text)
            .setOngoing(true)
            .setProgress(PROGRESS_MAX, progress, progress == -1)
            .addAction(
                R.drawable.outline_cancel_24,
                context.getString(R.string.cancel),
                pendingIntent,
            )
            .run { notificationManager.notify(notificationId, build()) }
    }

    fun cancelAllNotifications() {
        notificationManager.cancelAll()
    }

    fun areNotificationsEnabled(): Boolean {
        return if (Build.VERSION.SDK_INT <= 24) true
        else notificationManager.areNotificationsEnabled()
    }
}
