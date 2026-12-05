package com.openbili.pad.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.exoplayer.ExoPlayer
import com.openbili.pad.data.local.PlaybackProgressStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * 给播放器接上"续播"能力。
 *
 * - 进入时如果本地有进度，自动跳到上次位置
 * - 每 5 秒保存一次进度（播放到结尾会清除）
 * - 页面销毁时再保存一次
 *
 * @return 本次续播到的位置（毫秒）；没有续播则为 null。UI 可据此显示提示。
 */
@Composable
fun rememberPlaybackProgress(
    player: ExoPlayer?,
    key: String?,
    serverPositionMs: Long = 0L,
    onReport: ((Long) -> Unit)? = null,
): Long? {
    var resumedAt by remember(key) { mutableStateOf<Long?>(null) }

    LaunchedEffect(player, key, serverPositionMs) {
        if (player == null || key == null) return@LaunchedEffect
        // 本地与云端取较大值：换设备也能续上
        val target = maxOf(PlaybackProgressStore.position(key), serverPositionMs)
        if (target > 0) {
            player.seekTo(target)
            resumedAt = target
            delay(3500)
            resumedAt = null
        }
    }

    LaunchedEffect(player, key) {
        if (player == null || key == null) return@LaunchedEffect
        var tick = 0
        while (isActive) {
            delay(5_000)
            tick += 1
            val duration = player.duration
            if (duration > 0) {
                PlaybackProgressStore.save(key, player.currentPosition, duration)
                // 每 15 秒向服务端上报一次
                if (onReport != null && tick % 3 == 0) {
                    onReport(player.currentPosition)
                }
            }
        }
    }

    DisposableEffect(player, key) {
        onDispose {
            if (player != null && key != null) {
                val duration = player.duration
                if (duration > 0) {
                    PlaybackProgressStore.save(key, player.currentPosition, duration)
                    onReport?.invoke(player.currentPosition)
                }
            }
        }
    }

    return resumedAt
}
