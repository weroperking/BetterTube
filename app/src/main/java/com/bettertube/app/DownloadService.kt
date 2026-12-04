package com.bettertube.app

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import com.bettertube.app.download.DownloaderV2
import com.bettertube.app.util.NotificationUtil
import com.bettertube.app.util.NotificationUtil.SERVICE_NOTIFICATION_ID
import org.koin.core.context.GlobalContext

private const val TAG = "DownloadService"

class DownloadService : Service() {

    override fun onBind(intent: Intent): IBinder {
        val pendingIntent: PendingIntent =
            Intent(this, MainActivity::class.java).let { notificationIntent ->
                PendingIntent.getActivity(this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE)
            }
        val notification = NotificationUtil.makeServiceNotification(pendingIntent)
        val foregroundType =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
        runCatching {
                ServiceCompat.startForeground(
                    this,
                    SERVICE_NOTIFICATION_ID,
                    notification,
                    foregroundType,
                )
            }
            .onFailure { throwable ->
                Log.w(TAG, "Unable to enter foreground service mode", throwable)
                GlobalContext.getOrNull()?.get<DownloaderV2>()?.onForegroundServiceTimeout()
                App.isServiceRunning = false
            }
        return DownloadServiceBinder()
    }

    override fun onTimeout(startId: Int) {
        handleForegroundTimeout(startId)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        handleForegroundTimeout(startId)
    }

    private fun handleForegroundTimeout(startId: Int) {
        Log.w(TAG, "dataSync foreground service timeout; saving queue state and re-queuing tasks")
        runCatching {
            GlobalContext.getOrNull()?.get<DownloaderV2>()?.onForegroundServiceTimeout()
        }
        App.isServiceRunning = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Log.d(TAG, "onUnbind")
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        return super.onUnbind(intent)
    }

    inner class DownloadServiceBinder : Binder() {
        fun getService(): DownloadService = this@DownloadService
    }
}
