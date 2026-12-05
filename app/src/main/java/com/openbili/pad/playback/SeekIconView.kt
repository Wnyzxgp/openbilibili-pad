package com.openbili.pad.playback

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 后退/前进图标（⟲ / ⟳）：画一段圆弧 + 箭头。
 * [clockwise] = true 表示 ⟳（前进），false 表示 ⟲（后退）。
 */
class SeekIconView(context: Context, private val clockwise: Boolean) : View(context) {

    /** XML/工具预览用的单参构造 */
    constructor(context: Context) : this(context, true)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFFFFFFFF.toInt()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        val stroke = size * 0.11f
        paint.strokeWidth = stroke
        val cx = width / 2f
        val cy = height / 2f
        val r = size / 2f - stroke
        val start = if (clockwise) 100f else 80f
        val sweep = if (clockwise) 285f else -285f
        canvas.drawArc(cx - r, cy - r, cx + r, cy + r, start, sweep, false, paint)

        // 箭头：在圆弧终点沿切线方向画两撇
        val endDeg = start + sweep
        val rad = endDeg * PI / 180.0
        val ex = cx + r * cos(rad).toFloat()
        val ey = cy + r * sin(rad).toFloat()
        val head = size * 0.22f
        // 切线方向（顺时针 +90°，逆时针 -90°）
        val tangent = rad + if (clockwise) PI / 2 else -PI / 2
        val spread = PI / 5
        for (sign in listOf(1.0, -1.0)) {
            val a = tangent + sign * spread
            canvas.drawLine(
                ex,
                ey,
                ex - head * cos(a).toFloat(),
                ey - head * sin(a).toFloat(),
                paint,
            )
        }
    }
}
