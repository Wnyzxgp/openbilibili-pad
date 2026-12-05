package com.openbili.pad.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 播放器画面比例（对应 PlayerView.resizeMode）。
 *
 * 0 = 适应（完整显示，留黑边）
 * 1 = 拉伸（填满容器，可能变形）
 * 2 = 裁切（填满容器，裁掉超出部分）
 *
 * 与弹幕设置一样用 StateFlow 暴露，设置页改完正在播放的页面立即生效。
 */
object PlayerViewPrefs {

    const val FIT = 0
    const val FILL = 1
    const val ZOOM = 2

    private const val PREFS = "player_view_prefs"
    private const val KEY_RESIZE = "resize_mode"

    private var prefs: SharedPreferences? = null

    private val _resizeMode = MutableStateFlow(FIT)
    val resizeMode: StateFlow<Int> = _resizeMode.asStateFlow()

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _resizeMode.value = prefs?.getInt(KEY_RESIZE, FIT) ?: FIT
        }
    }

    fun setResizeMode(mode: Int) {
        val safe = mode.coerceIn(FIT, ZOOM)
        _resizeMode.value = safe
        prefs?.edit()?.putInt(KEY_RESIZE, safe)?.apply()
    }
}
