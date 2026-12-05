package com.openbili.pad.data.local

import android.content.Context
import android.content.SharedPreferences
import com.openbili.pad.ui.player.DanmakuSettings
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 弹幕显示设置的本地持久化。
 *
 * 之前每个页面各自 `remember { DanmakuSettings() }`，翻页就丢；原生是记住的，
 * 这里统一存到 SharedPreferences，播放器弹窗和「设置」页共用同一份。
 */
object DanmakuPrefsStore {

    private const val PREFS = "danmaku_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_OPACITY = "opacity"
    private const val KEY_TEXT_SIZE = "text_size"
    private const val KEY_AREA = "area"
    private const val KEY_SPEED = "speed"
    private const val KEY_SCROLL = "scroll"
    private const val KEY_TOP = "top"
    private const val KEY_BOTTOM = "bottom"

    private var prefs: SharedPreferences? = null

    /** 全局唯一的一份弹幕设置：设置页改了，正在播放的页面也能立刻生效 */
    private val _state = MutableStateFlow(DanmakuSettings())
    val state: StateFlow<DanmakuSettings> =
        _state.asStateFlow()

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _state.value = readFromPrefs()
        }
    }

    fun load(): DanmakuSettings = _state.value

    private fun readFromPrefs(): DanmakuSettings {
        val p = prefs ?: return DanmakuSettings()
        val defaults = DanmakuSettings()
        return DanmakuSettings(
            enabled = p.getBoolean(KEY_ENABLED, defaults.enabled),
            opacity = p.getFloat(KEY_OPACITY, defaults.opacity),
            textSizeSp = p.getFloat(KEY_TEXT_SIZE, defaults.textSizeSp),
            areaFraction = p.getFloat(KEY_AREA, defaults.areaFraction),
            speedFactor = p.getFloat(KEY_SPEED, defaults.speedFactor),
            showScroll = p.getBoolean(KEY_SCROLL, defaults.showScroll),
            showTop = p.getBoolean(KEY_TOP, defaults.showTop),
            showBottom = p.getBoolean(KEY_BOTTOM, defaults.showBottom),
        )
    }

    fun save(settings: DanmakuSettings) {
        _state.value = settings
        prefs?.edit()
            ?.putBoolean(KEY_ENABLED, settings.enabled)
            ?.putFloat(KEY_OPACITY, settings.opacity)
            ?.putFloat(KEY_TEXT_SIZE, settings.textSizeSp)
            ?.putFloat(KEY_AREA, settings.areaFraction)
            ?.putFloat(KEY_SPEED, settings.speedFactor)
            ?.putBoolean(KEY_SCROLL, settings.showScroll)
            ?.putBoolean(KEY_TOP, settings.showTop)
            ?.putBoolean(KEY_BOTTOM, settings.showBottom)
            ?.apply()
    }
}
