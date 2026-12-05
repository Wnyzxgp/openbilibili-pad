package com.openbili.pad.ui.player

import android.view.MotionEvent
import kotlin.math.abs

/**
 * 播放器手势识别：在 Android View 层接收触摸（Compose 覆盖层会被 PlayerSurface 吃掉）。
 *
 * 判定顺序：
 * 1. 按下后先累计位移，超过 touchSlop 时按**方向**判定
 *    - 纵向（|dy| >= |dx|）：左半屏亮度、右半屏音量
 *    - 横向：进度预览，松手后提交
 * 2. 未产生位移：单击（切换控制条）/ 双击（左 1/3 快退 10s、右 1/3 快进 10s、中间暂停）
 *
 * 所有回调都在主线程被 View 的 onTouchEvent 直接调用，再由 Compose 更新状态。
 */
class PlayerGestureHandler {

    var onTap: () -> Unit = {}
    /** 双击：参数是相对宽度的比例（0~1），调用方按左/中/右 1/3 判定 */
    var onDoubleTap: (ratio: Float) -> Unit = {}
    /** 纵向拖动开始：参数是否在左半屏（用于快照起始亮度/音量） */
    var onVerticalStart: (isLeft: Boolean) -> Unit = {}
    /** 纵向拖动中：参数是相对高度的总位移比例（向下为正） */
    var onVerticalDrag: (isLeft: Boolean, totalFraction: Float) -> Unit = { _, _ -> }
    var onSeekPreview: (seconds: Int) -> Unit = {}
    var onSeekCommit: (seconds: Int) -> Unit = {}
    /** 横向手势结束（无论有没有实际快进秒数），用于收起预览窗 */
    var onSeekEnd: () -> Unit = {}
    /** 长按开始（原生的「2 倍速」） */
    var onLongPressStart: () -> Unit = {}
    /** 长按结束，恢复原速 */
    var onLongPressEnd: () -> Unit = {}

    /** 底部控制条区域高度占比：落在这里的手势不接管，交给控制条 */
    var bottomBarRatio: Float = 0.8f

    /** 控制条是否可见：不可见时整个画面都能接管 */
    var controlsVisible: Boolean = true

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var totalX = 0f
    private var totalY = 0f
    private var mode = MODE_NONE
    private var lastTapAt = 0L
    private var lastTapX = 0f
    private var previewSeconds = 0
    private var longPressed = false
    private var downTime = 0L
    private val uiHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pressed = false

    /** 底部控制区点击回调：(x, y) -> 是否已处理 */
    var onBottomBarTap: ((Float, Float) -> Boolean)? = null
    private val longPressRunnable = Runnable {
        // 只有还按着且没有产生滑动时才进入长按（避免和亮度/音量/进度调节冲突）
        if (pressed && mode == MODE_NONE) {
            longPressed = true
            onLongPressStart()
        }
    }

    private companion object {
        const val MODE_NONE = 0
        const val MODE_VERTICAL = 1
        const val MODE_HORIZONTAL = 2
        const val TAP_TIMEOUT_MS = 320L
        const val DOUBLE_TAP_DISTANCE_PX = 200f
        /** 整屏宽度拖动对应的秒数（原生约 90s；原来 120s 太灵敏） */
    const val HORIZONTAL_SEEK_RANGE_SECONDS = 90f
    /** 横向手势需要比纵向更明确的位移才生效，避免上下滑动时误触发快进 */
    const val HORIZONTAL_TRIGGER_MULTIPLIER = 2.5f
    /** 方向优势：横向位移要明显大于纵向才判定为快进 */
    const val HORIZONTAL_DOMINANCE = 1.5f
    /** 横向起步死区（占宽度的比例），避免一点就跳好几秒 */
    const val HORIZONTAL_DEAD_ZONE_RATIO = 0.03f
    }

    /** @return true 表示本次事件已被手势层消费 */
    fun handle(event: MotionEvent, width: Int, height: Int, touchSlop: Float): Boolean {
        if (width <= 0 || height <= 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                totalX = 0f
                totalY = 0f
                mode = MODE_NONE
                previewSeconds = 0
                longPressed = false
                pressed = true
                downTime = event.eventTime
                uiHandler.removeCallbacks(longPressRunnable)
                uiHandler.postDelayed(longPressRunnable, 450L)

                // 控制条区域：自己命中（Compose 覆盖层在 AndroidView 上收不到触摸）
                if (controlsVisible && event.y > height * bottomBarRatio) {
                    val handled = onBottomBarTap?.invoke(event.x, event.y) ?: false
                    return handled
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (mode == MODE_NONE && longPressed) return true
                if (event.y > height * bottomBarRatio && mode == MODE_NONE && controlsVisible) {
                    return false
                }
                totalX += event.x - lastX
                totalY += event.y - lastY
                lastX = event.x
                lastY = event.y

                if (mode == MODE_NONE) {
                    val slopX = touchSlop * HORIZONTAL_TRIGGER_MULTIPLIER
                    val horizontal = abs(totalX) > slopX &&
                        abs(totalX) > abs(totalY) * HORIZONTAL_DOMINANCE
                    val vertical = abs(totalY) > touchSlop && !horizontal
                    if (horizontal) {
                        mode = MODE_HORIZONTAL
                        uiHandler.removeCallbacks(longPressRunnable)
                    } else if (vertical) {
                        mode = MODE_VERTICAL
                        uiHandler.removeCallbacks(longPressRunnable)
                        onVerticalStart(downX < width / 2f)
                    }
                }

                when (mode) {
                    MODE_VERTICAL -> {
                        onVerticalDrag(downX < width / 2f, totalY / height)
                    }

                    MODE_HORIZONTAL -> {
                        val deadZone = width * HORIZONTAL_DEAD_ZONE_RATIO
                        val effective = (abs(totalX) - deadZone).coerceAtLeast(0f) *
                            (if (totalX >= 0f) 1f else -1f)
                        previewSeconds = (effective / width * HORIZONTAL_SEEK_RANGE_SECONDS).toInt()
                        onSeekPreview(previewSeconds)
                    }
                }
                return mode != MODE_NONE
            }

            MotionEvent.ACTION_UP -> {

                pressed = false
                uiHandler.removeCallbacks(longPressRunnable)
                if (longPressed) {
                    longPressed = false
                    onLongPressEnd()
                    mode = MODE_NONE
                    return true
                }
                when (mode) {
                    MODE_HORIZONTAL -> {
                        // 注意：previewSeconds 可能是 0（死区内小幅拖动），
                        // 这种情况也必须通知外部收起预览，否则会「卡住」
                        val seconds = previewSeconds
                        previewSeconds = 0
                        if (seconds != 0) onSeekCommit(seconds)
                        onSeekEnd()
                    }

                    MODE_NONE -> {
                        val now = System.currentTimeMillis()
                        val doubleTap = now - lastTapAt < TAP_TIMEOUT_MS &&
                            abs(event.x - lastTapX) < DOUBLE_TAP_DISTANCE_PX
                        if (doubleTap) {
                            lastTapAt = 0L
                            onDoubleTap(event.x / width)
                        } else {
                            lastTapAt = now
                            lastTapX = event.x
                            onTap()
                        }
                    }
                }
                mode = MODE_NONE
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                pressed = false
                uiHandler.removeCallbacks(longPressRunnable)
                val wasHorizontal = mode == MODE_HORIZONTAL
                mode = MODE_NONE
                previewSeconds = 0
                // 手势被系统/父容器取消时也要收起预览
                if (wasHorizontal) onSeekEnd()
            }
        }
        return false
    }
}
