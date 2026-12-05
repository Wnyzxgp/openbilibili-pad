package com.openbili.pad.data.local

import android.content.Context
import android.content.SharedPreferences

/**
 * 播放器偏好：倍速、自动连播、上次选择的清晰度。
 *
 * 全部是本地偏好，不上传服务端（B 站没有公开的"默认清晰度"接口）。
 */
object PlayerPrefsStore {

    private const val PREFS = "player_prefs"
    private const val KEY_SPEED = "speed"
    private const val KEY_AUTO_NEXT = "auto_next"
    private const val KEY_LAST_QN = "last_qn"
    private const val KEY_LONG_PRESS_SPEED = "long_press_speed"
    private const val KEY_DEFAULT_QN = "default_qn"
    private const val KEY_AI_SUBTITLE = "ai_subtitle"

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    fun speed(): Float = prefs?.getFloat(KEY_SPEED, 1.0f) ?: 1.0f

    fun setSpeed(value: Float) {
        prefs?.edit()?.putFloat(KEY_SPEED, value)?.apply()
    }

    fun autoNext(): Boolean = prefs?.getBoolean(KEY_AUTO_NEXT, false) ?: false

    fun setAutoNext(value: Boolean) {
        prefs?.edit()?.putBoolean(KEY_AUTO_NEXT, value)?.apply()
    }

    /** 长按临时倍速（原生默认 3.0x，可选 1.5 / 2 / 3） */
    fun longPressSpeed(): Float = prefs?.getFloat(KEY_LONG_PRESS_SPEED, 3.0f) ?: 3.0f

    fun setLongPressSpeed(value: Float) {
        prefs?.edit()?.putFloat(KEY_LONG_PRESS_SPEED, value)?.apply()
    }

    /** 默认清晰度：0 = 自动（沿用上次选择），>0 固定为该 qn */
    fun defaultQn(): Int = prefs?.getInt(KEY_DEFAULT_QN, 0) ?: 0

    fun setDefaultQn(qn: Int) {
        prefs?.edit()?.putInt(KEY_DEFAULT_QN, qn)?.apply()
    }

    /** AI 字幕（实验性）：B站 ai-zh 轨道可能返回其他视频的字幕，默认关闭 */
    fun aiSubtitle(): Boolean = prefs?.getBoolean(KEY_AI_SUBTITLE, false) ?: false

    fun setAiSubtitle(value: Boolean) {
        prefs?.edit()?.putBoolean(KEY_AI_SUBTITLE, value)?.apply()
    }

    /** 每个视频最后播放的分P cid（多P合集从上次退出的P继续） */
    fun lastCid(bvid: String): Long =
        prefs?.getLong("last_cid_$bvid", 0L) ?: 0L

    fun setLastCid(bvid: String, cid: Long) {
        if (bvid.isBlank() || cid <= 0) return
        prefs?.edit()?.putLong("last_cid_$bvid", cid)?.apply()
    }

    fun lastQn(): Int = prefs?.getInt(KEY_LAST_QN, 0) ?: 0

    fun setLastQn(qn: Int) {
        if (qn > 0) prefs?.edit()?.putInt(KEY_LAST_QN, qn)?.apply()
    }
}
