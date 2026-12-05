package com.openbili.pad.playback

import android.annotation.SuppressLint

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * 当前正在播放的播放器（全局唯一）。
 *
 * 后台播放需要三件事：
 * 1. 播放器不能被 Activity 销毁/页面退出时回收 —— 由页面控制（现有逻辑：退出页面即 release）
 * 2. App 退到后台时进程要活着 —— [PlaybackService] 前台服务
 * 3. 通知栏能控制 —— 服务读这里的 player
 */
// 全局单例：只持有 applicationContext / 全局播放器与视图引用，随进程存活，属有意为之
@SuppressLint("StaticFieldLeak")
object PlaybackController {

    private var player: ExoPlayer? = null
    private var listening: Player? = null
    private var started = false

    /** 通知栏标题（页面拿到标题后可更新） */
    @Volatile
    var title: String = "BiliPad 正在播放"
        private set

    fun attach(context: Context, player: ExoPlayer, title: String? = null) {
        this.player = player
        if (!title.isNullOrBlank()) this.title = title
        listener?.let { old -> listening?.removeListener(old) }
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && !started) {
                    started = true
                    startService(context)
                }
                PlaybackService.refresh(context, isPlaying)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    PlaybackService.refresh(context, false)
                }
            }
        }
        listener = l
        listening = player
        player.addListener(l)
    }

    fun updateTitle(context: Context, title: String) {
        if (title.isBlank()) return
        this.title = title
        PlaybackService.refresh(context, player?.isPlaying == true)
    }

    fun detach(context: Context, player: ExoPlayer?) {
        if (player != null && this.player === player) {
            listener?.let { this.player?.removeListener(it) }
            listener = null
            listening = null
            this.player = null
            started = false
            // 离开播放页：停掉前台服务与通知
            PlaybackService.stop(context)
        }
    }

    fun current(): ExoPlayer? = player

    /** 服务被停止（通知关闭/任务划掉）时由 Service 回调，重置启动标记，下次播放才能重新拉服务 */
    fun onServiceStopped() {
        started = false
    }

    /** 页内小窗的 TextureView（复用同一个播放器输出） */
    var miniTexture: android.view.TextureView? = null

    /** Activity 里 PlayerView 的 SurfaceView（回到 App 时把画面还给它） */
    var activitySurface: android.view.SurfaceView? = null

    fun isPlaying(): Boolean = player?.isPlaying == true

    /**
     * 是否「正在看视频」：playWhenReady 且已 prepare。
     * 退到后台的瞬间 isPlaying 可能还是 false（切换窗口时短暂缓冲），用它判断更稳。
     */
    fun isActive(): Boolean {
        val p = player ?: return false
        return p.playWhenReady && p.playbackState != Player.STATE_IDLE
    }

    fun togglePlayPause() {
        val p = player ?: return
        if (p.isPlaying) {
            p.pause()
        } else {
            // 播完后再点播放键：从 0 重播，否则会停在结尾无法继续
            if (p.playbackState == Player.STATE_ENDED) {
                p.seekTo(0)
            }
            p.play()
        }
    }

    fun stopPlayback(context: Context) {
        player?.pause()
        PlaybackService.stop(context)
    }

    private var listener: Player.Listener? = null

    private fun startService(context: Context) {
        runCatching {
            val intent = Intent(context, PlaybackService::class.java)
                .setAction(PlaybackService.ACTION_START)
            context.startForegroundService(intent)
        }
    }
}
