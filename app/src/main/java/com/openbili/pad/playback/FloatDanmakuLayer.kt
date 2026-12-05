package com.openbili.pad.playback

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import com.openbili.pad.data.model.DanmakuItem
import com.openbili.pad.ui.player.DanmakuSettings
import kotlin.math.max

/**
 * 小窗里的弹幕层：纯 Canvas 绘制（不依赖 Compose），消费 [FloatDanmakuStore] 提供的弹幕表，
 * 支持滚动 / 顶部 / 底部三种模式，并沿用弹幕设置（透明度、字号、显示区域、速度、类型开关）。
 */
class FloatDanmakuLayer(context: Context) : View(context) {

    private class Active(
        val text: String,
        val color: Int,
        val lane: Int,
        val mode: Int,
        val startedAt: Long,
        val textWidth: Float,
        val durationMs: Long,
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
    }

    private val active = mutableListOf<Active>()
    private var settings = DanmakuSettings()
    private var lastPos = -1L
    private var cursor = 0
    private var textSizePx = 36f

    private val items: List<DanmakuItem>
        get() = FloatDanmakuStore.items

    /** 换视频/拖动进度后重置（避免补发一大堆历史弹幕） */
    fun reset(positionMs: Long) {
        lastPos = positionMs
        cursor = indexAt(positionMs)
        active.clear()
        invalidate()
    }

    fun updateSettings() {
        settings = FloatDanmakuStore.settings()
        textSizePx = settings.textSizeSp * resources.displayMetrics.density * 0.55f
        invalidate()
    }

    /** 由服务每 ~100ms 调一次 */
    fun tick(positionMs: Long) {
        val list = items
        if (list.isEmpty()) {
            if (active.isNotEmpty()) active.clear()
            lastPos = positionMs
            return
        }
        if (lastPos < 0L || positionMs < lastPos - 500L) {
            reset(positionMs)
            return
        }
        // 向前拖动进度条：被跳过区间的弹幕不能一次性堆出来，直接以新位置重置
        if (positionMs - lastPos > 1000L) {
            reset(positionMs)
            return
        }
        if (settings.enabled) {
            spawnBetween(list, lastPos, positionMs)
        }
        lastPos = positionMs
        invalidate()
    }

    private fun indexAt(positionMs: Long): Int {
        val list = items
        var lo = 0
        var hi = list.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (list[mid].timeMs < positionMs) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun spawnBetween(list: List<DanmakuItem>, from: Long, to: Long) {
        if (to <= from) return
        while (cursor < list.size && list[cursor].timeMs <= from) cursor++
        val now = System.currentTimeMillis()
        while (cursor < list.size && list[cursor].timeMs <= to) {
            val item = list[cursor]
            cursor++
            if (active.size > MAX_ACTIVE) break
            if (!settings.accepts(item.mode)) continue
            paint.textSize = textSizePx
            val width = paint.measureText(item.text)
            val lane = pickLane()
            val duration = when {
                item.mode == 5 || item.mode == 4 -> 4000L
                else -> (8000L / settings.speedFactor.coerceAtLeast(0.3f)).toLong()
            }
            active.add(Active(item.text, item.color, lane, item.mode, now, width, duration))
        }
    }

    private fun pickLane(): Int {
        val lanes = laneCount()
        if (lanes <= 1) return 0
        // 找一个当前占用最少的轨道，避免弹幕叠在一起
        val counts = IntArray(lanes)
        for (a in active) counts[a.lane % lanes]++
        var best = 0
        for (i in counts.indices) if (counts[i] < counts[best]) best = i
        return best
    }

    private fun laneCount(): Int {
        val lineHeight = textSizePx * 1.35f
        val usable = height * settings.areaFraction.coerceIn(0.2f, 1f)
        return max(1, (usable / lineHeight).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!settings.enabled || active.isEmpty()) return
        val now = System.currentTimeMillis()
        val lanes = laneCount()
        val lineHeight = textSizePx * 1.35f
        paint.textSize = textSizePx
        val alpha = (settings.opacity.coerceIn(0f, 1f) * 255).toInt()
        val it = active.iterator()
        while (it.hasNext()) {
            val a = it.next()
            val elapsed = now - a.startedAt
            if (elapsed > a.durationMs) {
                it.remove()
                continue
            }
            val progress = elapsed.toFloat() / a.durationMs
            paint.color = a.color
            paint.alpha = alpha
            val y = when (a.mode) {
                4 -> height - (a.lane % lanes + 1) * lineHeight
                5 -> (a.lane % lanes) * lineHeight + textSizePx
                else -> (a.lane % lanes) * lineHeight + textSizePx
            }
            val x = when (a.mode) {
                4, 5 -> (width - a.textWidth) / 2f
                else -> width - progress * (width + a.textWidth)
            }
            canvas.drawText(a.text, x, y, paint)
        }
    }

    private companion object {
        const val MAX_ACTIVE = 80
    }
}
