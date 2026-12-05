package com.openbili.pad.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * 后台播放前台服务：让进程在离开 App 后继续存活，并提供通知栏播放/暂停/关闭。
 *
 * 播放器实例仍由页面持有（见 [PlaybackController]），
 * 所以退出播放页依旧会停止播放；只有「按 Home 退到后台」会继续播放声音。
 */
class PlaybackService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 只要是被 startForegroundService 拉起来的，就必须在 5 秒内调用 startForeground，
        // 否则会抛 ForegroundServiceDidNotStartInTimeException（STOP 分支也一样）。
        running = true
        startForegroundCompat(buildNotification(this, PlaybackController.isPlaying()))

        when (intent?.action) {
            ACTION_STOP -> {
                PlaybackController.current()?.pause()
                PlaybackController.onServiceStopped()
                running = false
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_TOGGLE -> {
                PlaybackController.togglePlayPause()
                refresh(this, PlaybackController.isPlaying())
                return START_STICKY
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        PlaybackController.onServiceStopped()
        // 从最近任务划掉 App：停播 + 移除通知，避免残留声音/通知
        PlaybackController.current()?.pause()
        running = false
        runCatching { stopForegroundCompat() }
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        PlaybackController.onServiceStopped()
        running = false
        runCatching { stopForegroundCompat() }
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    companion object {
        const val ACTION_START = "com.openbili.pad.playback.START"
        const val ACTION_TOGGLE = "com.openbili.pad.playback.TOGGLE"
        const val ACTION_STOP = "com.openbili.pad.playback.STOP"

        private const val CHANNEL_ID = "playback"
        private const val NOTIFICATION_ID = 1001

        @Volatile
        private var running = false

        fun start(context: Context) {
            running = true
            val intent = Intent(context, PlaybackService::class.java).setAction(ACTION_START)
            runCatching {
                context.startForegroundService(intent)
            }
        }

        /** 播放/暂停状态变化时刷新通知（服务没在跑就忽略） */
        fun refresh(context: Context, playing: Boolean) {
            if (!running) return
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
            runCatching { manager.notify(NOTIFICATION_ID, buildNotification(context, playing)) }
        }

        fun stop(context: Context) {
            running = false
            // 不要用 startForegroundService 发 STOP：服务在后台时会被系统判超时并崩溃。
            // 直接 stopService，服务没在跑时是 no-op。
            runCatching { context.stopService(Intent(context, PlaybackService::class.java)) }
        }

        private fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "后台播放",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "离开 App 后声音继续播放"
                    setShowBadge(false)
                },
            )
        }

        private fun buildNotification(context: Context, playing: Boolean): Notification {
            ensureChannel(context)
            val openIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val contentIntent = openIntent?.let {
                PendingIntent.getActivity(
                    context,
                    0,
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            val toggleIntent = PendingIntent.getService(
                context,
                1,
                Intent(context, PlaybackService::class.java).setAction(ACTION_TOGGLE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val stopIntent = PendingIntent.getService(
                context,
                2,
                Intent(context, PlaybackService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(PlaybackController.title)
                .setContentText(if (playing) "正在播放（离开 App 也会继续）" else "已暂停")
                .setContentIntent(contentIntent)
                .setOngoing(playing)
                .setSilent(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .addAction(
                    if (playing) {
                        android.R.drawable.ic_media_pause
                    } else {
                        android.R.drawable.ic_media_play
                    },
                    if (playing) "暂停" else "播放",
                    toggleIntent,
                )
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "关闭", stopIntent)
                .build()
        }
    }
}
