package com.openbili.pad.playback

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import androidx.core.content.res.ResourcesCompat
import com.openbili.pad.R
import com.openbili.pad.ui.icons.BiliIcons

/**
 * 「展开」图标：直接用原生图标库（`bili_iconfont.ttf`）里的全屏/退出全屏字形，
 * 与页内播放器控制条的图标同源，不需要自己吭哧画歪。
 */
class ExpandIconView(context: Context) : View(context) {

    private val iconFont: Typeface? = runCatching {
        ResourcesCompat.getFont(context, R.font.bili_iconfont)
    }.getOrNull()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        typeface = iconFont
    }

    /** true = 已展开（显示「退出全屏」字形） */
    var expanded = false
        set(value) {
            field = value
            invalidate()
        }

    private val glyph: String
        get() = if (expanded) BiliIcons.ExitFullscreen else BiliIcons.Fullscreen

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.textSize = Math.min(width, height) * 0.78f
        val baseline = height / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(glyph, width / 2f, baseline, paint)
    }
}
