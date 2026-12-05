package com.openbili.pad.ui.player

import androidx.compose.runtime.mutableFloatStateOf

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.openbili.pad.util.formatDuration
import kotlinx.coroutines.delay

/**
 * 自绘播放控制条：进度 + 时间 + 全屏图标。
 * 不再依赖 PlayerView 自带控制器（它的可见性回调在同一页面会出现多份，导致状态错乱）。
 *
 * - 点画面：显示/隐藏控制条
 * - 显示后 3.5 秒无操作自动隐藏
 * - 全屏图标固定在进度条右侧
 */
@Composable
fun PlayerControls(
    player: ExoPlayer,
    modifier: Modifier = Modifier,
    isLive: Boolean = false,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    speed: Float = 1.0f,
    onSelectSpeed: (Float) -> Unit = {},
    visible: Boolean = true,
    danmakuOn: Boolean = true,
    onToggleDanmaku: () -> Unit = {},
    onOpenDanmakuSettings: () -> Unit = {},
    /** 非空时在控制条显示「小窗」按钮（原生：展开小窗） */
    onMinimize: (() -> Unit)? = null,
    /** 非空时在控制条显示「听小窗」按钮（跨 App 音频小窗） */
    onListenWindow: (() -> Unit)? = null,
    subtitleAvailable: Boolean = false,
    subtitleOn: Boolean = false,
    onToggleSubtitle: () -> Unit = {},
    /** 命中区域登记（View 层手势用），布局不变 */
    hitTargets: PlayerHitTargets? = null,
    /** 倍速菜单显隐由外部控制（便于 View 层点击打开） */
    speedMenuOpen: Boolean = false,
    onSpeedMenuOpenChange: (Boolean) -> Unit = {},
) {
    // 倍速：直接读本地偏好，选中后写回并应用到播放器
    var currentSpeed by remember {
        mutableFloatStateOf(
            com.openbili.pad.data.local.PlayerPrefsStore.speed().takeIf { it > 0f } ?: 1.0f,
        )
    }
    LaunchedEffect(currentSpeed, player) {
        player.setPlaybackSpeed(currentSpeed)
    }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(player.isPlaying) }
    var dragging by remember { mutableStateOf(false) }
    var sliderValue by remember { mutableFloatStateOf(0f) }


    LaunchedEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        player.addListener(listener)
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.coerceAtLeast(0L)
            if (!dragging) {
                sliderValue = if (duration > 0) position.toFloat() / duration else 0f
            }
            delay(400)
        }
    }


    Box(modifier = modifier.fillMaxSize()) {
        androidx.compose.animation.AnimatedVisibility(
            visible = visible,
            // 只做透明度：尺寸始终按完整控制条计算，避免展开/收起过程中按钮被裁切
            enter = androidx.compose.animation.fadeIn(
                androidx.compose.animation.core.tween(150),
            ),
            exit = androidx.compose.animation.fadeOut(
                androidx.compose.animation.core.tween(100),
            ),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)),
                        ),
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                // 进度条独占一行（仿原生：先整条进度，再功能行）
                if (!isLive) {
                    Slider(
                        value = sliderValue,
                        onValueChange = {
                            dragging = true
                            sliderValue = it
                        },
                        onValueChangeFinished = {
                            if (duration > 0) {
                                player.seekTo((sliderValue * duration).toLong())
                            }
                            dragging = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .track(hitTargets, "progress"),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color(0xFFFB7299),
                            inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                        ),
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayPauseGlyph(
                        playing = playing,
                        modifier = if (hitTargets == null) {
                            Modifier
                        } else {
                            Modifier.track(hitTargets, "play")
                        },
                        onClick = {
                            if (player.isPlaying) player.pause() else player.play()
                        },
                    )
                    Spacer(Modifier.width(12.dp))

                    if (isLive) {
                        Text(
                            text = "直播",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xFFFB7299))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    } else {
                        Text(
                            text = "${formatDuration((position / 1000).toInt())} / " +
                                formatDuration((duration / 1000).toInt()),
                            color = Color.White,
                            fontSize = 12.sp,
                        )
                    }
                    Spacer(Modifier.weight(1f))

                    Box(Modifier.track(hitTargets, "danmaku")) {
                        ControlTextButton(
                            text = if (danmakuOn) "弹幕" else "弹幕",
                            active = danmakuOn,
                            icon = com.openbili.pad.ui.icons.BiliIcons.Danmaku,
                            onClick = onToggleDanmaku,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.track(hitTargets, "settings")) {
                        ControlTextButton(
                            text = "设置",
                            active = false,
                            icon = com.openbili.pad.ui.icons.BiliIcons.Settings,
                            onClick = onOpenDanmakuSettings,
                        )
                    }
                    if (subtitleAvailable) {
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.track(hitTargets, "subtitle")) {
                            ControlTextButton(
                                text = "字幕",
                                active = subtitleOn,
                                icon = com.openbili.pad.ui.icons.BiliIcons.Subtitle,
                                onClick = onToggleSubtitle,
                            )
                        }
                    }
                    if (!isLive) {
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.track(hitTargets, "speed")) {
                        SpeedButton(
                            speed = currentSpeed,
                            menuOpen = speedMenuOpen,
                            onMenuOpenChange = onSpeedMenuOpenChange,
                                onSelect = { rate ->
                                    currentSpeed = rate
                                    com.openbili.pad.data.local.PlayerPrefsStore.setSpeed(rate)
                                    onSelectSpeed(rate)
                                },
                            )
                        }
                    }
                    if (onListenWindow != null) {
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.track(hitTargets, "listen")) {
                            ControlTextButton(
                                text = "悬浮窗",
                                active = false,
                                onClick = onListenWindow,
                            )
                        }
                    }

                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.track(hitTargets, "fullscreen")) {
                        ExpandIcon(
                            expanded = isFullscreen,
                            onClick = onToggleFullscreen,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayPauseGlyph(
    playing: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(28.dp)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        com.openbili.pad.ui.icons.BiliIcon(
            icon = if (playing) {
                com.openbili.pad.ui.icons.BiliIcons.Pause
            } else {
                com.openbili.pad.ui.icons.BiliIcons.Play
            },
            size = 18.dp,
            tint = Color.White,
        )
    }
}

/** 兼容旧调用的空实现占位（保留以避免误用） */
@Composable
fun ProgressTick(positionMs: Long, durationMs: Long) {
    val fraction = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
    Canvas(modifier = Modifier.fillMaxWidth().height(2.dp)) {
        drawLine(
            color = Color.White.copy(alpha = 0.3f),
            start = Offset(0f, 1f),
            end = Offset(size.width, 1f),
            strokeWidth = 2f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color(0xFFFB7299),
            start = Offset(0f, 1f),
            end = Offset(size.width * fraction.coerceIn(0f, 1f), 1f),
            strokeWidth = 2f,
            cap = StrokeCap.Round,
        )
    }
}
/** 倍速按钮：点击弹出速度菜单 */
/** 控制条上的文字按钮（弹幕开关 / 设置） */
@Composable
private fun ControlTextButton(
    text: String,
    active: Boolean,
    icon: String? = null,
    onClick: () -> Unit,
) {
    val color = if (active) Color(0xFFFB7299) else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        if (icon != null) {
            com.openbili.pad.ui.icons.BiliIcon(icon = icon, size = 13.dp, tint = color)
            Spacer(Modifier.width(4.dp))
        }
        Text(text = text, color = color, fontSize = 12.sp)
    }
}

@Composable
private fun SpeedButton(
    speed: Float,
    menuOpen: Boolean = false,
    onMenuOpenChange: (Boolean) -> Unit = {},
    onSelect: (Float) -> Unit,
) {
    val open = menuOpen
    val options = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)
    Box {
        Text(
            text = formatSpeed(speed),
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 12.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .clickable { onMenuOpenChange(true) }
                .padding(horizontal = 7.dp, vertical = 3.dp),
        )
        androidx.compose.material3.DropdownMenu(
            expanded = open,
            onDismissRequest = { onMenuOpenChange(false) },
        ) {
            options.forEach { option ->
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Text(
                            text = formatSpeed(option),
                            fontSize = 13.sp,
                            color = if (option == speed) Color(0xFFFB7299) else Color.Unspecified,
                        )
                    },
                    onClick = {
                        onMenuOpenChange(false)
                        onSelect(option)
                    },
                )
            }
        }
    }
}

private fun formatSpeed(value: Float): String =
    if (value == value.toInt().toFloat()) "${value.toInt()}.0x" else "${value}x"

/** 登记命中区域（窗口坐标），供 View 层手势命中 */
private fun Modifier.track(targets: PlayerHitTargets?, key: String): Modifier {
    if (targets == null) return this
    return this.onGloballyPositioned { coords ->
        targets.put(key, coords.boundsInWindow())
    }
}