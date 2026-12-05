package com.openbili.pad.ui.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/**
 * 播放器内的命中区域（窗口坐标）。
 *
 * 为什么需要：`PlayerView` 是 `AndroidView`，Compose 覆盖在它上面的控件**收不到触摸事件**
 * （项目早期已踩过这个坑）。所以控制条上的按钮/进度条把自身矩形登记到这里，
 * 由 View 层的手势处理器做命中判断后回调动作，布局与视觉完全不变。
 */
class PlayerHitTargets {

    private val targets = LinkedHashMap<String, Rect>()

    fun put(key: String, rect: Rect) {
        targets[key] = rect
    }

    /** @return 命中的 (key, rect)，未命中返回 null */
    fun hit(x: Float, y: Float): Pair<String, Rect>? {
        val point = Offset(x, y)
        targets.forEach { (key, rect) ->
            if (rect.contains(point)) return key to rect
        }
        return null
    }
}
