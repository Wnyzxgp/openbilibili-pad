package com.openbili.pad.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import com.openbili.pad.R

/**
 * 鲸鱼尾巴刷新动画：素材来自 `whale-tail-twist.gif`
 * （150 帧 / 20ms，已按每 3 帧抽 1 帧、白底转透明、打成 8 列的雪碧图）。
 *
 * - `refreshing = false` 时停在第一帧（静态鲸尾图标）
 * - `refreshing = true` 时每 60ms 换一帧，3 秒完成一圈
 */
@Composable
fun WhaleRefreshIcon(
    refreshing: Boolean,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    val sheet = remember {
        android.graphics.BitmapFactory.decodeResource(resources, R.drawable.whale_refresh_sheet)
            .asImageBitmap()
    }
    var frame by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshing) {
        if (!refreshing) {
            frame = 0
            return@LaunchedEffect
        }
        var next = 0
        while (true) {
            frame = next % FRAME_COUNT
            next++
            delay(FRAME_DELAY_MS)
        }
    }

    Canvas(modifier = modifier) {
        val src = FRAME_PX
        drawImage(
            image = sheet,
            srcOffset = IntOffset((frame % COLS) * src, (frame / COLS) * src),
            srcSize = IntSize(src, src),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            filterQuality = FilterQuality.Low,
        )
    }
}

private const val FRAME_PX = 96
private const val COLS = 8
private const val FRAME_COUNT = 50
private const val FRAME_DELAY_MS = 60L
