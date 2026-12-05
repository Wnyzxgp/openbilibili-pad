package com.openbili.pad.playback

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 听小窗开关（对齐原生 `live.mini_window_preference_opt`）。
 *
 * 开启后：离开 App 且正在播放时自动弹出悬浮小窗；回到 App 自动收起。
 */
object ListenWindowPrefs {

    private const val PREFS = "listen_window_prefs"
    private const val KEY_ENABLED = "enabled_v2" // v2：默认关闭（旧 key 的开启状态不再沿用）

    private var prefs: SharedPreferences? = null

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _enabled.value = prefs?.getBoolean(KEY_ENABLED, false) ?: false
        }
    }

    fun setEnabled(context: Context, value: Boolean) {
        init(context)
        _enabled.value = value
        prefs?.edit()?.putBoolean(KEY_ENABLED, value)?.apply()
    }

    fun isEnabled(): Boolean = _enabled.value

    // ---- 窗口尺寸与坐标（对齐原生 float_window_size / sp_mini_player_v2_coordinate）----

    private const val KEY_SIZE = "float_window_size"
    private const val KEY_X = "window_x"
    private const val KEY_Y = "window_y"

    /** 0=SMALL 1=DEFAULT 2=BIG 3=LARGE（原生 float_window_size，默认 1） */
    fun sizeIndex(context: Context): Int {
        init(context)
        return prefs?.getInt(KEY_SIZE, 1) ?: 1
    }

    fun setSizeIndex(context: Context, index: Int) {
        init(context)
        prefs?.edit()?.putInt(KEY_SIZE, index)?.apply()
    }

    /** 保存悬浮窗位置（对应原生坐标记忆） */
    fun savePosition(context: Context, x: Int, y: Int) {
        init(context)
        prefs?.edit()?.putInt(KEY_X, x)?.putInt(KEY_Y, y)?.apply()
    }

    /** 读取位置；没有记录时默认右上角附近 */
    fun position(context: Context): Pair<Int, Int> {
        init(context)
        val density = context.resources.displayMetrics.density
        val defaultX = (context.resources.displayMetrics.widthPixels -
            (240 * density).toInt()).toInt().coerceAtLeast(0)
        return (prefs?.getInt(KEY_X, defaultX) ?: defaultX) to
            (prefs?.getInt(KEY_Y, (120 * density).toInt()) ?: (120 * density).toInt())
    }
}
