@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.openbili.pad.ui.player

import android.annotation.SuppressLint

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.openbili.pad.R
import com.openbili.pad.data.network.BiliClient

/**
 * 创建 ExoPlayer：B 站 DASH 是音视频分离的两个流，用 MergingMediaSource 合并播放。
 * B 站 CDN 需要带上 Referer 与 UA。
 */@Composable
fun rememberBiliPlayer(videoUrl: String?, audioUrl: String?): ExoPlayer? {
    val context = LocalContext.current
    if (videoUrl.isNullOrBlank()) return null

    val player = remember(videoUrl, audioUrl) {
        val headers = mapOf(
            "Referer" to "https://www.bilibili.com/",
            "User-Agent" to BiliClient.UA,
        )
        val httpFactory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
        val upstream = DefaultDataSource.Factory(context, httpFactory)
        if (videoUrl.startsWith("file://")) {
            // 离线下载的本地文件：直接用 DefaultDataSource，不要再套 CacheDataSource
            val localFactory = DefaultDataSource.Factory(context)
            val v = ProgressiveMediaSource.Factory(localFactory)
                .createMediaSource(MediaItem.fromUri(videoUrl))
            val source = if (audioUrl.isNullOrBlank()) v else {
                val a = ProgressiveMediaSource.Factory(localFactory)
                    .createMediaSource(MediaItem.fromUri(audioUrl))
                MergingMediaSource(v, a)
            }
            ExoPlayer.Builder(context).build().apply {
                setMediaSource(source)
                prepare()
                playWhenReady = true
            }
        } else {
        // 边播边写入本地缓存（512MB LRU），看过的片段可离线/秒回拖
        val cache = PlayerCache.get(context)
        // 默认 5MB 一片，小片能更快落盘（拖动回看/预览立即可用）
        val writeSink = CacheDataSink.Factory()
            .setCache(cache)
            .setFragmentSize(512 * 1024L)
        val dataSource = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setCacheWriteDataSinkFactory(writeSink)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val videoSource = ProgressiveMediaSource.Factory(dataSource)
            .createMediaSource(MediaItem.fromUri(videoUrl))
        val mediaSource = if (audioUrl.isNullOrBlank()) {
            videoSource
        } else {
            val audioSource = ProgressiveMediaSource.Factory(dataSource)
                .createMediaSource(MediaItem.fromUri(audioUrl))
            MergingMediaSource(videoSource, audioSource)
        }

        ExoPlayer.Builder(context).build().apply {
            setMediaSource(mediaSource)
            prepare()
            playWhenReady = true
        }
        }
    }

    DisposableEffect(player) {
        com.openbili.pad.playback.PlaybackController.attach(context, player)
        onDispose {
            com.openbili.pad.playback.PlaybackController.detach(context, player)
            player.release()
        }
    }
    return player
}

/** 直播：B 站给的是 HLS(m3u8)，用 HlsMediaSource 播放 */@Composable
fun rememberLivePlayer(url: String?): ExoPlayer? {
    val context = LocalContext.current
    if (url.isNullOrBlank()) return null

    val player = remember(url) {
        val headers = mapOf(
            "Referer" to "https://live.bilibili.com/",
            "User-Agent" to BiliClient.UA,
        )
        val httpFactory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
        val dataSource = DefaultDataSource.Factory(context, httpFactory)
        val mediaSource = HlsMediaSource.Factory(dataSource)
            .createMediaSource(MediaItem.fromUri(url))

        ExoPlayer.Builder(context).build().apply {
            setMediaSource(mediaSource)
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        com.openbili.pad.playback.PlaybackController.attach(context, player)
        onDispose {
            com.openbili.pad.playback.PlaybackController.detach(context, player)
            player.release()
        }
    }
    return player
}
@SuppressLint("ClickableViewAccessibility")
@Composable
fun PlayerSurface(
    player: ExoPlayer,
    modifier: Modifier = Modifier,
    showController: Boolean = true,
    onControllerVisibilityChanged: (Boolean) -> Unit = {},
    gestureHandler: PlayerGestureHandler? = null,
    /** 画面比例：0 适应 / 1 拉伸 / 2 裁切（对应 PlayerView.resizeMode） */
    resizeMode: Int = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT,

) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            PlayerView(context).apply {
                if (gestureHandler != null) {
                    val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat()
                    setOnTouchListener { view, event ->
                        gestureHandler.handle(event, view.width, view.height, slop)
                    }
                }
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                useController = showController
                setResizeMode(resizeMode)
                setShowNextButton(false)
                setShowPreviousButton(false)
                setControllerVisibilityListener(
                    PlayerView.ControllerVisibilityListener { visibility ->
                        android.util.Log.i("PlayerControls", "controller visibility=$visibility")
                        onControllerVisibilityChanged(visibility == android.view.View.VISIBLE)
                    },
                )
                setPlayer(player)

                com.openbili.pad.playback.PlaybackController.activitySurface =
                    (videoSurfaceView as? android.view.SurfaceView)
            }
        },
        update = { view ->
            if (view.player !== player) view.player = player
            view.resizeMode = resizeMode
        },
    )
}

/**
 * 悬浮小窗专用：用 TextureView 渲染。
 * SurfaceView 是独立的窗口图层，被 Compose 拖动（offset/translation）时画面不会跟着走，
 * 表现为小窗一移动就变透明；TextureView 作为普通 View 参与变换，能正常跟随。
 */@Composable
fun TexturePlayerSurface(player: ExoPlayer, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            (LayoutInflater.from(context)
                .inflate(
                    R.layout.view_texture_player,
                    android.widget.FrameLayout(context),
                    false,
                ) as PlayerView).apply {
                setPlayer(player)
                com.openbili.pad.playback.PlaybackController.miniTexture =
                    videoSurfaceView as? android.view.TextureView
                com.openbili.pad.playback.PlaybackController.activitySurface =
                    (videoSurfaceView as? android.view.SurfaceView)
            }
        },
        update = { view -> view.player = player },
    )
}
