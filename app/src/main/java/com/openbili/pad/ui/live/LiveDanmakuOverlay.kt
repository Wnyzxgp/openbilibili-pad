package com.openbili.pad.ui.live

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import com.openbili.pad.data.live.LiveDanmaku

private const val LIVE_DANMAKU_DURATION_MS = 8000L

/**
 * 直播弹幕的屏幕叠加层：全屏时铺在画面上。
 * 按到达时间做右→左滚动，同一条弹幕的轨道由 id 决定，列表增长时不会跳轨。
 */
@Composable
fun LiveDanmakuOverlay(
    messages: List<LiveDanmaku>,
    modifier: Modifier = Modifier,
    settings: com.openbili.pad.ui.player.DanmakuSettings = com.openbili.pad.ui.player.DanmakuSettings(),
) {
    val chats = messages.filter { it.kind == com.openbili.pad.data.live.LiveMessageKind.CHAT }
    if (chats.isEmpty() || !settings.enabled) return

    val density = LocalDensity.current
    val textPx = with(density) { settings.textSizeSp.sp.toPx() }
    val durationMs = (8000L / settings.speedFactor.coerceIn(0.5f, 2f))

    val paint = remember(textPx) {
        Paint().apply {
            isAntiAlias = true
            textSize = textPx
            typeface = Typeface.DEFAULT_BOLD
            color = android.graphics.Color.WHITE
        }
    }
    val strokePaint = remember(paint) {
        Paint(paint).apply {
            style = Paint.Style.STROKE
            strokeWidth = textPx * 0.1f
            color = android.graphics.Color.BLACK
        }
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { now = System.currentTimeMillis() }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val alpha = settings.opacity.coerceIn(0.1f, 1f)
        paint.alpha = (alpha * 255).toInt()
        strokePaint.alpha = (alpha * 200).toInt()

        val laneHeight = textPx * 2.1f
        val usableHeight = size.height * settings.areaFraction.coerceIn(0.2f, 1f)
        val laneCount = (usableHeight / laneHeight).toInt().coerceAtLeast(1)

        for (message in chats) {
            val elapsed = now - message.at
            if (elapsed < 0 || elapsed > durationMs) continue

            val textWidth = paint.measureText(message.text)
            val progress = elapsed / durationMs.toFloat()
            val x = size.width - progress * (size.width + textWidth)
            val lane = (message.id.hashCode() and 0x7FFFFFFF) % laneCount
            val y = (lane + 1) * laneHeight

            drawContext.canvas.nativeCanvas.drawText(message.text, x, y, strokePaint)
            drawContext.canvas.nativeCanvas.drawText(message.text, x, y, paint)
        }
    }
}
