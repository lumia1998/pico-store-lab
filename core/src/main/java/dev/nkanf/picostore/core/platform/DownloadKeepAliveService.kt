package dev.nkanf.picostore.core.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight foreground service keeping large VR APK downloads alive when the user
 * switches windows or puts the headset to sleep briefly.
 */
class DownloadKeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            running.set(false)
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf()
            return START_NOT_STICKY
        }
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "PICO Store 下载中" }
        val detail = intent?.getStringExtra(EXTRA_DETAIL).orEmpty().ifBlank { "正在下载并校验安装包..." }
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, -1) ?: -1
        ensureChannel(this)
        val notification = buildNotification(this, title, detail, progress)
        running.set(true)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure {
            running.set(false)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running.set(false)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "pico_store_downloads"
        private const val NOTIFICATION_ID = 4109
        private const val ACTION_START = "dev.nkanf.picostore.action.DOWNLOAD_START"
        private const val ACTION_STOP = "dev.nkanf.picostore.action.DOWNLOAD_STOP"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_DETAIL = "extra_detail"
        private const val EXTRA_PROGRESS = "extra_progress"

        private val running = AtomicBoolean(false)
        private val lastNotifyMs = AtomicLong(0L)

        fun start(context: Context, title: String, detail: String = "正在下载安装包...") {
            val appCtx = context.applicationContext
            lastNotifyMs.set(System.currentTimeMillis())
            val intent = Intent(appCtx, DownloadKeepAliveService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_DETAIL, detail)
                .putExtra(EXTRA_PROGRESS, -1)
            runCatching { ContextCompat.startForegroundService(appCtx, intent) }
        }

        fun updateProgress(context: Context, title: String, detail: String, progressPercent: Int?) {
            if (!running.get()) return
            val now = System.currentTimeMillis()
            val prev = lastNotifyMs.get()
            if (now - prev < 500L && progressPercent != 100) return
            if (!lastNotifyMs.compareAndSet(prev, now)) return
            val appCtx = context.applicationContext
            runCatching {
                ensureChannel(appCtx)
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                nm.notify(NOTIFICATION_ID, buildNotification(appCtx, title, detail, progressPercent ?: -1))
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            running.set(false)
            runCatching {
                appCtx.stopService(Intent(appCtx, DownloadKeepAliveService::class.java))
            }
            runCatching {
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIFICATION_ID)
            }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "应用下载任务",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "用于保持 VR 安装包在后台稳定下载"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }

        private fun buildNotification(
            context: Context,
            title: String,
            detail: String,
            progressPercent: Int,
        ): Notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .apply {
                if (progressPercent in 0..100) {
                    setProgress(100, progressPercent, false)
                } else {
                    setProgress(100, 0, true)
                }
            }
            .build()
    }
}
