@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.openbili.pad.ui.player

import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.exoplayer.ExoPlayer


import com.openbili.pad.ui.theme.LocalBiliPalette
import com.openbili.pad.ui.video.VideoUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
/**
 * 通用播放器舞台：点播（视频/番剧）与直播共用。
 *
 * 之前只有视频页有完整能力（手势、seek 预览、字幕、弹幕输入、控制条 View 层命中、真全屏），
 * 番剧与直播各自手搓了一套简化版。这里统一为一份实现，各模块只做状态映射。
 */
@Composable
internal fun PlayerStage(
    player: ExoPlayer?,
    isLive: Boolean = false,
    renderSurface: Boolean = true,
    settings: DanmakuSettings,
    onToggleDanmaku: () -> Unit,
    onOpenDanmakuSettings: () -> Unit,
    onFullscreen: () -> Unit = {},
    /** 非空时控制条显示「小窗」按钮 */
    onMinimize: (() -> Unit)? = null,
    /** 非空时控制条显示「听小窗」按钮 */
    onListenWindow: (() -> Unit)? = null,
    /** 点播弹幕列表（直播用 danmakuOverlay 传自己的实现） */
    danmaku: List<com.openbili.pad.data.model.DanmakuItem> = emptyList(),
    /** 自定义弹幕渲染（直播用），非空时优先于 [danmaku] */
    danmakuOverlay: (@Composable () -> Unit)? = null,
    /** 字幕（仅点播） */
    subtitleCues: List<com.openbili.pad.data.model.SubtitleCue> = emptyList(),
    subtitleOn: Boolean = false,
    onToggleSubtitle: () -> Unit = {},
    /** seek 预览素材（仅点播） */
    previewVideoUrl: String? = null,
    previewAid: Long = 0L,
    previewCid: Long = 0L,
    speed: Float = 1f,
    onSelectSpeed: (Float) -> Unit = {},
    /** 发弹幕（直播为 null，隐藏输入条） */
    onSendDanmaku: ((String, Int, Long, Int, Int) -> Unit)? = null,
    danmakuSending: Boolean = false,
    danmakuMessage: String? = null,
    /** 全屏模式：铺满、显示返回/标题、隐藏系统栏 */
    isFullscreen: Boolean = false,
    onExitFullscreen: () -> Unit = {},
    title: String = "",
    /** 调用方已经给定了尺寸（如番剧/直播的 16:9 容器），此时不再自行加比例裁切 */
    sizedByParent: Boolean = false,
) {
    val resizeModePref by
        com.openbili.pad.data.local.PlayerViewPrefs.resizeMode.collectAsStateWithLifecycle()
    var subtitleText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(player, subtitleOn, subtitleCues) {
        if (player == null || !subtitleOn) {
            subtitleText = null
            return@LaunchedEffect
        }
        while (true) {
            val seconds = player.currentPosition / 1000.0
            val next = subtitleCues
                .firstOrNull { seconds >= it.from && seconds <= it.to }
                ?.text
            if (next != subtitleText) {
                subtitleText = next
                android.util.Log.i(
                    "SubProbe",
                    "show='${next?.take(20)}' cues=${subtitleCues.size}",
                )
            }
            kotlinx.coroutines.delay(200)
        }
    }
    val palette = LocalBiliPalette.current
    var controlsVisible by remember { mutableStateOf(true) }
    val hitTargets = remember { com.openbili.pad.ui.player.PlayerHitTargets() }
    var boxOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var showInlineInput by remember { mutableStateOf(false) }
    if (isFullscreen) {
        // 真·全屏：隐藏状态栏/导航栏，退出时恢复
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.DisposableEffect(Unit) {
            val window = (view.context as? android.app.Activity)?.window
            val controller = window?.let {
                androidx.core.view.WindowCompat.getInsetsController(it, view)
            }
            controller?.let {
                it.systemBarsBehavior =
                    androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                it.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
            onDispose {
                controller?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    var hint by remember { mutableStateOf<String?>(null) }

    var hintTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val audio = remember {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
    }
    val gesture = remember { com.openbili.pad.ui.player.PlayerGestureHandler() }
    // 悬浮窗弹幕数据源：页面这一份直接共享过去（悬浮窗不再单独请求）
    androidx.compose.runtime.LaunchedEffect(danmaku) {
        com.openbili.pad.playback.FloatDanmakuStore.set(danmaku)
    }
    // 快进/快退预览窗：拖动进度时显示目标时间点的画面
    val previewer = com.openbili.pad.ui.player.rememberSeekPreviewer(previewVideoUrl)
    // 原生方案优先：videoshot 雪碧图切片（免解码、秒出）
    val shotPreviewer = com.openbili.pad.ui.player.rememberVideoShotPreviewer(
        aid = previewAid,
        cid = previewCid,
    )
    val previewScope = rememberCoroutineScope()
    var previewMs by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var previewDelta by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var previewBitmap by remember {
        mutableStateOf<android.graphics.Bitmap?>(null)
    }
    var previewJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var lastPreviewAt by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    // 每次拖动/提交都 +1：迟到的雪碧图帧不能覆盖已经结束的预览
    var previewGeneration by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // 收起预览的唯一入口：任何结束路径都走这里，避免「卡在屏幕中间」
    fun clearSeekPreview() {
        previewGeneration++
        previewJob?.cancel()
        previewJob = null
        previewBitmap = null
        previewMs = 0L
        previewDelta = 0
        lastPreviewAt = 0L
    }    // 兜底：预览位置变化但还没图时补拉一帧
    LaunchedEffect(previewMs) {
        val pv = previewer
        if (pv != null && previewMs > 0L && previewBitmap == null) {
            previewBitmap = shotPreviewer?.frame(previewMs) ?: pv.frame(previewMs)
        }
    }
    // 手势回调每次重组都刷新，避免闭包捕获旧状态
    gesture.controlsVisible = controlsVisible
    gesture.onTap = { controlsVisible = !controlsVisible }
    gesture.onBottomBarTap = { x, y ->
        val found = hitTargets.hit(boxOrigin.x + x, boxOrigin.y + y)
        val p = player


        when (found?.first) {
            "play" -> p?.let { if (it.isPlaying) it.pause() else it.play() }
            "danmaku" -> onToggleDanmaku()
            "settings" -> onOpenDanmakuSettings()
            "subtitle" -> onToggleSubtitle()
            "speed" -> speedMenuOpen = true
            "fullscreen" -> if (isFullscreen) onExitFullscreen() else onFullscreen()
            "minimize" -> onMinimize?.invoke()
            "listen" -> onListenWindow?.invoke()
            "progress" -> {
                val rect = found.second
                val ratio = ((boxOrigin.x + x) - rect.left) / rect.width
                p?.let { player2 ->
                    val dur = player2.duration
                    if (dur > 0) player2.seekTo((ratio.coerceIn(0f, 1f) * dur).toLong())
                }
            }

            else -> Unit
        }
        found != null
    }
    gesture.onDoubleTap = { ratio ->
        val p = player
        if (p != null && isLive) {
            if (p.isPlaying) p.pause() else p.play()
            hint = if (p.isPlaying) "播放中" else "已暂停"
            hintTick++
        } else if (p != null) {
            when {
                ratio < 0.35f -> {
                    p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L))
                    hint = "◀◀ 10 秒"
                }

                ratio > 0.65f -> {
                    p.seekTo(p.currentPosition + 10_000L)
                    hint = "10 秒 ▶▶"
                }

                else -> {
                    if (p.isPlaying) {
                        p.pause()
                        hint = "已暂停"
                    } else {
                        p.play()
                        hint = "播放中"
                    }
                }
            }
            hintTick++
        }
    }
    // 原生 TheseusPlayerGestureService：亮度灵敏度 0.5、音量 1.5；
    // LevelGestureTracker 在方向反转时重新锚定，等价于「按增量累加」
    val dragStartValue = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val dragLastFraction = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    gesture.onVerticalStart = { isLeft ->
        dragStartValue.floatValue = if (isLeft) readBrightness(context) else readVolume(audio)
        dragLastFraction.floatValue = 0f
    }
    gesture.onVerticalDrag = { isLeft, fraction ->
        val sensitivity = if (isLeft) 0.5f else 1.5f
        val delta = fraction - dragLastFraction.floatValue
        dragLastFraction.floatValue = fraction
        val value = (dragStartValue.floatValue - delta * sensitivity).coerceIn(0.02f, 1f)
        dragStartValue.floatValue = value
        if (isLeft) {
            writeBrightness(context, value)
            hint = "亮度 ${(value * 100).toInt()}%"
        } else {
            writeVolume(audio, value)
            hint = "音量 ${(value * 100).toInt()}%"
        }
        hintTick++
    }
    gesture.onSeekPreview = { seconds ->
        val p = player
        if (p != null && !isLive) {
            val duration = p.duration.coerceAtLeast(0L)
            val target = (p.currentPosition + seconds * 1000L).coerceIn(0L, duration)
            previewDelta = seconds
            previewMs = target
            val pv = previewer
            if (pv != null) {
                // 命中缓存直接显示，避免一帧都没有
                pv.nearestCached(target)?.let { previewBitmap = it }
                pv.prefetch(target, previewScope)
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastPreviewAt > 150L) {
                    lastPreviewAt = now
                    previewJob?.cancel()
                    val token = ++previewGeneration
                    previewJob = previewScope.launch {
                        val bmp = shotPreviewer?.frame(target) ?: pv.frame(target)
                        // 用户可能已经松手，迟到的帧不要再显示
                        if (token == previewGeneration) previewBitmap = bmp
                    }
                }
            }
            hint = if (seconds >= 0) "快进 ${seconds} 秒" else "快退 ${-seconds} 秒"
            hintTick++
        }
    }

    // 手势结束（含小幅拖动 previewSeconds=0、系统取消）也要收起预览
    gesture.onSeekEnd = { clearSeekPreview() }
    gesture.onLongPressStart = {
        val p = player
        if (p != null && !isLive) {
            val base = com.openbili.pad.data.local.PlayerPrefsStore.speed().takeIf { it > 0f } ?: 1.0f
            val boost = com.openbili.pad.data.local.PlayerPrefsStore.longPressSpeed()
            p.setPlaybackSpeed(boost)
            hint = "${formatSpeedLabel(boost)} 倍速播放中（松手恢复 ${formatSpeedLabel(base)}）"
            hintTick++
        }
    }
    gesture.onLongPressEnd = {
        if (!isLive) {
            val p = player
            val base = com.openbili.pad.data.local.PlayerPrefsStore.speed().takeIf { it > 0f } ?: 1.0f
            p?.setPlaybackSpeed(base)
            hint = "已恢复 ${formatSpeedLabel(base)} 播放"
            hintTick++
        }
    }
    gesture.onSeekCommit = { seconds ->
        if (!isLive) {
            player?.let { p ->
                val target = (p.currentPosition + seconds * 1000L)
                    .coerceIn(0L, p.duration.coerceAtLeast(0L))
                p.seekTo(target)
            }
            // 松手立刻收起预览（不再等 6 秒，也避免「卡在屏幕中间」）
            clearSeekPreview()
        }
    }
    LaunchedEffect(controlsVisible, player?.isPlaying) {
        if (controlsVisible && player?.isPlaying == true) {
            kotlinx.coroutines.delay(3500)

            controlsVisible = false
        }
    }
    LaunchedEffect(hintTick) {
        if (hint != null) {
            kotlinx.coroutines.delay(2500)
            hint = null
        }
    }
    Box(
        modifier = (if (isFullscreen || sizedByParent) {
            Modifier.fillMaxSize().background(Color.Black)
        } else {
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black)
        }).onGloballyPositioned { coords ->
            boxOrigin = coords.positionInWindow()
        },
        contentAlignment = Alignment.Center,
    ) {
        if (player != null && renderSurface) {
            PlayerSurface(
                player = player,
                modifier = Modifier.fillMaxSize(),
                showController = false,
                gestureHandler = gesture,
                resizeMode = when (resizeModePref) {
                    com.openbili.pad.data.local.PlayerViewPrefs.FILL -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                    com.openbili.pad.data.local.PlayerViewPrefs.ZOOM -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                },
            )
            if (settings.enabled) {
                if (danmakuOverlay != null) {
                    danmakuOverlay()
                } else {
                    DanmakuOverlay(
                        items = danmaku,
                        positionProvider = { player.currentPosition },
                        settings = settings,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        } else if (player != null && !renderSurface) {
            Text(
                text = "视频正在右下角小窗播放",
                color = Color.White.copy(alpha = 0.75f),
                fontSize = 13.sp,
            )
        } else {
            CircularProgressIndicator(color = palette.pink, modifier = Modifier.size(26.dp))
        }

        if (player != null && renderSurface) {
            // 自绘控制条：进度 + 时间 + 进度条右侧的全屏图标
            PlayerControls(
                player = player,
                isLive = isLive,
                isFullscreen = isFullscreen,
                onToggleFullscreen = if (isFullscreen) onExitFullscreen else onFullscreen,
                modifier = Modifier.fillMaxSize(),
                speed = speed,
                onSelectSpeed = onSelectSpeed,
                visible = controlsVisible,
                danmakuOn = settings.enabled,
                onToggleDanmaku = onToggleDanmaku,
                onOpenDanmakuSettings = onOpenDanmakuSettings,
                onMinimize = onMinimize,
                onListenWindow = onListenWindow,
                subtitleAvailable = subtitleCues.isNotEmpty(),
                subtitleOn = subtitleOn,
                onToggleSubtitle = onToggleSubtitle,
                hitTargets = hitTargets,
                speedMenuOpen = speedMenuOpen,
                onSpeedMenuOpenChange = { speedMenuOpen = it },
            )



        }

        // 快进预览窗（画面 + 目标时间）
        if (previewMs > 0L) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.82f)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 雪碧图还没加载好时只显示时间，加载完成后才显示画面
                val bmp = previewBitmap
                if (bmp != null) {
                    androidx.compose.foundation.Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.width(240.dp).height(135.dp),
                    )
                }
                Text(
                    text = com.openbili.pad.util.formatDuration((previewMs / 1000).toInt()) +
                        "  " + (if (previewDelta >= 0) "+" else "") + "${previewDelta}s",
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }






        // 字幕（底部居中，控制条之上）
        val cue = subtitleText
        if (!cue.isNullOrBlank()) {
            Text(
                text = cue,
                color = Color.White,
                fontSize = 15.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 24.dp, end = 24.dp, bottom = 108.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        // 全屏时弹幕输入条内嵌在播放器里（随控制条显隐）；非全屏走页面外置条
        // 全屏时弹幕输入条内嵌在播放器里（与控制条同一套淡入淡出）
        androidx.compose.animation.AnimatedVisibility(
            visible = isFullscreen && controlsVisible && onSendDanmaku != null,
            enter = androidx.compose.animation.fadeIn(
                androidx.compose.animation.core.tween(150),
            ),
            exit = androidx.compose.animation.fadeOut(
                androidx.compose.animation.core.tween(100),
            ),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, end = 12.dp, bottom = 76.dp),
        ) {
            DanmakuInputBar(
                onOpen = { showInlineInput = true },
            )
        }
        if (isFullscreen && showInlineInput && onSendDanmaku != null) {
            DanmakuInputPanel(
                sending = danmakuSending,
                message = danmakuMessage,
                onDismiss = { showInlineInput = false },
                onSend = { text, mode, color, fontSize ->
                    onSendDanmaku?.invoke(text, mode, player?.currentPosition ?: 0L, color, fontSize)
                    showInlineInput = false
                },
            )
        }

        // 全屏顶部：返回 + 标题（与控制条同一套淡入淡出）
        androidx.compose.animation.AnimatedVisibility(
            visible = isFullscreen && controlsVisible,
            enter = androidx.compose.animation.fadeIn(
                androidx.compose.animation.core.tween(150),
            ),
            exit = androidx.compose.animation.fadeOut(
                androidx.compose.animation.core.tween(100),
            ),
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent),
                        ),
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                com.openbili.pad.ui.icons.BiliIcon(
                    icon = com.openbili.pad.ui.icons.BiliIcons.Back,
                    size = 22.dp,
                    tint = Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onExitFullscreen() }
                        .padding(horizontal = 10.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }



        // 手势提示（音量 / 亮度 / 快进秒数）
        val hintText = hint
        if (hintText != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 18.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(text = hintText, color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

private fun activityOf(context: android.content.Context): android.app.Activity? {
    var current: android.content.Context? = context
    while (current is android.content.ContextWrapper) {
        if (current is android.app.Activity) return current
        current = current.baseContext
    }
    return current as? android.app.Activity
}

private fun readBrightness(context: android.content.Context): Float {
    val value = activityOf(context)?.window?.attributes?.screenBrightness ?: -1f
    return if (value < 0f) 0.5f else value
}

private fun writeBrightness(context: android.content.Context, value: Float) {
    val activity = activityOf(context) ?: return
    val attributes = activity.window.attributes
    attributes.screenBrightness = value
    activity.window.attributes = attributes
}

private fun readVolume(audio: android.media.AudioManager): Float {
    val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    return audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / max
}

private fun writeVolume(audio: android.media.AudioManager, value: Float) {
    val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    audio.setStreamVolume(
        android.media.AudioManager.STREAM_MUSIC,
        (value * max).roundToInt().coerceIn(0, max),
        0,
    )
}
/** 倍速文案：1.0 -> 1.0x，1.5 -> 1.5x */
private fun formatSpeedLabel(value: Float): String =
    if (value == value.toInt().toFloat()) "${value.toInt()}.0x" else "${value}x"

// ---------------------------------------------------------------------------
// 各模块适配器
// ---------------------------------------------------------------------------

/** 视频页适配器：保留原有调用签名 */
@Composable
internal fun PlayerArea(
    state: VideoUiState,
    player: ExoPlayer?,
    settings: DanmakuSettings,
    onToggleDanmaku: () -> Unit,
    onOpenDanmakuSettings: () -> Unit,
    onFullscreen: () -> Unit,
    renderSurface: Boolean = true,
    onMinimize: (() -> Unit)? = null,
    onListenWindow: (() -> Unit)? = null,
    onSelectSpeed: (Float) -> Unit = {},
    onSendDanmaku: (String, Int, Long, Int, Int) -> Unit = { _, _, _, _, _ -> },
    onToggleSubtitle: () -> Unit = {},
    isFullscreen: Boolean = false,
    onExitFullscreen: () -> Unit = {},
    title: String = "",
    /** 调用方已经给定了尺寸（如番剧/直播的 16:9 容器），此时不再自行加比例裁切 */
    sizedByParent: Boolean = false,
) {
    PlayerStage(
        player = player,
        renderSurface = renderSurface,
        settings = settings,
        onToggleDanmaku = onToggleDanmaku,
        onOpenDanmakuSettings = onOpenDanmakuSettings,
        onFullscreen = onFullscreen,
        onMinimize = onMinimize,
        onListenWindow = onListenWindow,
        danmaku = state.danmaku,
        subtitleCues = state.subtitleCues,
        subtitleOn = state.subtitleOn,
        onToggleSubtitle = onToggleSubtitle,
        previewVideoUrl = state.play?.videoUrl,
        previewAid = state.detail?.aid ?: 0L,
        previewCid = state.cid,
        speed = state.speed,
        onSelectSpeed = onSelectSpeed,
        onSendDanmaku = onSendDanmaku,
        danmakuSending = state.danmakuSending,
        danmakuMessage = state.danmakuMessage,
        isFullscreen = isFullscreen,
        onExitFullscreen = onExitFullscreen,
        title = title,
        sizedByParent = sizedByParent,
    )
}

/** 番剧页适配器：手势 / seek 预览 / 全屏 / 控制条命中全部复用视频页那份实现 */
@Composable
internal fun BangumiPlayerArea(
    state: com.openbili.pad.ui.bangumi.BangumiDetailState,
    player: ExoPlayer?,
    settings: DanmakuSettings,
    onToggleDanmaku: () -> Unit,
    onOpenDanmakuSettings: () -> Unit,
    onFullscreen: () -> Unit,
    onSelectSpeed: (Float) -> Unit = {},
    isFullscreen: Boolean = false,
    onExitFullscreen: () -> Unit = {},
    title: String = "",
    /** 调用方已经给定了尺寸（如番剧/直播的 16:9 容器），此时不再自行加比例裁切 */
    sizedByParent: Boolean = true,
    onListenWindow: (() -> Unit)? = null,
) {
    PlayerStage(
        player = player,
        settings = settings,
        onToggleDanmaku = onToggleDanmaku,
        onOpenDanmakuSettings = onOpenDanmakuSettings,
        onFullscreen = onFullscreen,
        onListenWindow = onListenWindow,
        danmaku = state.danmaku,
        previewVideoUrl = state.play?.videoUrl,
        previewAid = state.currentEpisode?.aid ?: 0L,
        previewCid = state.currentEpisode?.cid ?: 0L,
        speed = 1f,
        onSelectSpeed = onSelectSpeed,
        isFullscreen = isFullscreen,
        onExitFullscreen = onExitFullscreen,
        title = title,
        sizedByParent = sizedByParent,
    )
}

/** 直播页适配器：无进度/字幕/seek 预览，弹幕渲染交给调用方 */
@Composable
internal fun LivePlayerArea(
    player: ExoPlayer?,
    settings: DanmakuSettings,
    onToggleDanmaku: () -> Unit,
    onOpenDanmakuSettings: () -> Unit,
    onFullscreen: () -> Unit,
    danmakuOverlay: @Composable () -> Unit,
    isFullscreen: Boolean = false,
    onExitFullscreen: () -> Unit = {},
    title: String = "",
    /** 调用方已经给定了尺寸（如番剧/直播的 16:9 容器），此时不再自行加比例裁切 */
    sizedByParent: Boolean = true,
) {
    PlayerStage(
        player = player,
        isLive = true,
        settings = settings,
        onToggleDanmaku = onToggleDanmaku,
        onOpenDanmakuSettings = onOpenDanmakuSettings,
        onFullscreen = onFullscreen,
        danmakuOverlay = danmakuOverlay,
        isFullscreen = isFullscreen,
        onExitFullscreen = onExitFullscreen,
        title = title,
        sizedByParent = sizedByParent,
    )
}
