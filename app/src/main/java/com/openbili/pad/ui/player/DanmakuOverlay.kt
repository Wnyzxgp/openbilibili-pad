package com.openbili.pad.ui.player

import android.graphics.Paint
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import com.openbili.pad.data.model.DanmakuItem
import kotlin.math.max

private const val BASE_SCROLL_DURATION_MS = 8000L
private const val STATIC_DURATION_MS = 4000L

private data class Placed(
    val item: DanmakuItem,
    val track: Int,
    val durationMs: Long,
    val textWidthPx: Float,
)

/**
 * 点播弹幕层：滚动 + 顶部/底部固定，按时间分轨。
 * 位置由播放器 currentPosition 驱动；绘制在 draw 阶段完成，不触发重组。
 * 字号 / 透明度 / 显示区域 / 速度 / 类型过滤都来自 [DanmakuSettings]。
 */
@Composable
fun DanmakuOverlay(
    items: List<DanmakuItem>,
    positionProvider: () -> Long,
    modifier: Modifier = Modifier,

    settings: DanmakuSettings = DanmakuSettings(),
) {
    val visibleItems = remember(items, settings) {
        items.filter { settings.accepts(it.mode) }
    }
    if (!settings.enabled || visibleItems.isEmpty()) return

    val density = LocalDensity.current
    val textPx = with(density) { settings.textSizeSp.sp.toPx() }
    val laneHeightPx = textPx * 1.9f
    val scrollDuration = (BASE_SCROLL_DURATION_MS / settings.speedFactor.coerceIn(0.5f, 2f)).toLong()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() * settings.areaFraction.coerceIn(0.2f, 1f) }
        // 注意：在 verticalScroll 等无界约束下 maxHeight 可能是 Infinity，
        // 直接 toInt() 会得到 Int.MAX_VALUE → LongArray 申请十几 GB 直接 OOM。
        val rawLane = if (heightPx.isFinite() && laneHeightPx > 0f) {
            (heightPx / laneHeightPx).toInt() - 1
        } else {
            0
        }
        val laneCount = rawLane.coerceIn(3, 40)

        val paint = remember(textPx) {
            Paint().apply {
                isAntiAlias = true
                textSize = textPx
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }
        }
        val strokePaint = remember(paint) {
            Paint(paint).apply {
                style = Paint.Style.STROKE
                strokeWidth = textPx * 0.09f
                color = android.graphics.Color.BLACK
            }
        }

        val placed = remember(visibleItems, widthPx, laneCount, textPx, scrollDuration) {
            layout(visibleItems, laneCount, textPx, scrollDuration)
        }
        // 弹幕按时间有序：预先抽出时间轴，绘制时二分出「当前在屏」的小窗口，
        // 否则长视频（几千条）每帧都要遍历全部弹幕，播放久了会掉帧
        val placedTimes = remember(placed) { LongArray(placed.size) { placed[it].item.timeMs } }
        val maxDuration = remember(scrollDuration) {
            max(scrollDuration, STATIC_DURATION_MS)
        }

        val position = remember { mutableLongStateOf(0L) }
        LaunchedEffect(Unit) {
            while (true) {
                withFrameNanos { position.longValue = positionProvider() }
            }
        }

        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val now = position.longValue
                    if (now <= 0L) return@drawBehind
                    val alpha = (settings.opacity.coerceIn(0.1f, 1f) * 255).toInt()
                    val strokeAlpha = (settings.opacity.coerceIn(0.1f, 1f) * 200).toInt()

                    val startIndex = lowerBound(placedTimes, now - maxDuration)
                    val endIndex = upperBound(placedTimes, now)
                    for (index in startIndex until endIndex) {
                        val p = placed[index]
                        val elapsed = now - p.item.timeMs
                        if (elapsed < 0 || elapsed > p.durationMs) continue

                        // 注意：Paint.color 会把 alpha 一起重置成 255，所以必须先设颜色再设 alpha，
                        // 否则「不透明度」设置会被这里吃掉（实测失效的原因）
                        paint.color = p.item.color
                        paint.alpha = alpha
                        strokePaint.alpha = strokeAlpha
                        val text = p.item.text
                        if (p.item.isScroll) {
                            val progress = elapsed / p.durationMs.toFloat()
                            val x = size.width - progress * (size.width + p.textWidthPx)
                            val y = (p.track + 1) * laneHeightPx + textPx * 0.2f
                            drawContext.canvas.nativeCanvas.drawText(text, x, y, strokePaint)
                            drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
                        } else {
                            val x = (size.width - p.textWidthPx) / 2f
                            val y = if (p.item.mode == 5) {
                                (p.track + 1) * laneHeightPx + textPx * 0.2f
                            } else {
                                size.height - (p.track + 1) * laneHeightPx
                            }
                            drawContext.canvas.nativeCanvas.drawText(text, x, y, strokePaint)
                            drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
                        }
                    }
                },
        )
    }
}

/** 第一个 >= target 的下标 */
private fun lowerBound(times: LongArray, target: Long): Int {
    var lo = 0
    var hi = times.size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (times[mid] < target) lo = mid + 1 else hi = mid
    }
    return lo
}

/** 第一个 > target 的下标 */
private fun upperBound(times: LongArray, target: Long): Int {
    var lo = 0
    var hi = times.size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (times[mid] <= target) lo = mid + 1 else hi = mid
    }
    return lo
}

/** 按时间顺序贪心分轨：同一轨道上一条弹幕走完才允许下一条进入 */
private fun layout(
    items: List<DanmakuItem>,
    laneCount: Int,
    textPx: Float,
    scrollDurationMs: Long,
): List<Placed> {
    val sorted = items.sortedBy { it.timeMs }
    val scrollFreeAt = LongArray(laneCount) { Long.MIN_VALUE }
    val staticFreeAt = LongArray(laneCount) { Long.MIN_VALUE }
    val result = ArrayList<Placed>(sorted.size)

    for (item in sorted) {
        val width = item.text.length * textPx * 0.95f
        if (item.isScroll) {
            var track = -1
            for (i in 0 until laneCount) {
                if (scrollFreeAt[i] <= item.timeMs) {
                    track = i
                    break
                }
            }
            if (track < 0) continue
            scrollFreeAt[track] = item.timeMs + scrollDurationMs
            result += Placed(item, track, scrollDurationMs, width)
        } else {
            var track = -1
            for (i in 0 until laneCount) {
                if (staticFreeAt[i] <= item.timeMs) {
                    track = i
                    break
                }
            }
            if (track < 0) continue
            staticFreeAt[track] = item.timeMs + STATIC_DURATION_MS
            result += Placed(item, track, STATIC_DURATION_MS, width)
        }
    }
    return result
}
