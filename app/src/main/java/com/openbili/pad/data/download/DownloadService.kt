package com.openbili.pad.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat

/**
 * 下载前台服务：退出 App 后下载不被系统杀掉，通知栏显示总进度。
 *
 * 只负责「保活 + 展示」，真正的下载循环在 [DownloadManager]（进程内协程）。
 */
class DownloadService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val tasks = DownloadStore.all()
            val active = tasks.filter {
                it.status == DownloadTask.STATUS_QUEUED || it.status == DownloadTask.STATUS_DOWNLOADING
            }
            if (active.isEmpty()) {
                running = false
                stopForegroundCompat()
                stopSelf()
                return
            }
            val totalDone = active.sumOf { it.downloadedBytes }
            val totalSize = active.sumOf { it.totalBytes }
            val progress = if (totalSize > 0) (totalDone * 100 / totalSize).toInt() else 0
            val notify = buildNotification(active.size, progress)
            runCatching {
                val manager = getSystemService(NotificationManager::class.java)
                manager?.notify(NOTIFICATION_ID, notify)
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        running = true
        startForegroundCompat(buildNotification(0, 0))
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(tick)
        DownloadStore.flush()
        runCatching { stopForegroundCompat() }
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun buildNotification(count: Int, percent: Int): Notification {
        val open = packageManager.getLaunchIntentForPackage(packageName)
        val contentIntent = open?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (count > 0) "正在下载 $count 个视频" else "准备下载…")
            .setContentText(if (count > 0) "$percent%" else "等待任务")
            .setContentIntent(contentIntent)
            .setOngoing(count > 0)
            .setSilent(true)
            .setProgress(100, percent.coerceIn(0, 100), count == 0)
            .build()
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "离线下载", NotificationManager.IMPORTANCE_LOW).apply {
                description = "视频下载进度"
                setShowBadge(false)
            },
        )
    }

    companion object {
        private const val CHANNEL_ID = "download"
        private const val NOTIFICATION_ID = 1002

        @Volatile
        private var running = false

        fun start(context: Context) {
            if (running) return
            running = true
            val intent = Intent(context, DownloadService::class.java)
            runCatching {
                context.startForegroundService(intent)
            }
        }

        fun stop(context: Context) {
            running = false
            runCatching { context.stopService(Intent(context, DownloadService::class.java)) }
        }
    }
}
