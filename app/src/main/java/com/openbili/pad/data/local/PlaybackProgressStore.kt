package com.openbili.pad.data.local

import android.content.Context
import android.content.SharedPreferences

/**
 * 播放进度本地存储。
 *
 * 键：`video:<bvid>`、`bangumi:<epId>`；值：位置与时长（毫秒）。
 * 播到结尾附近（剩余 < 15 秒）视为看完，下次从头开始。
 */
object PlaybackProgressStore {

    private const val PREFS = "playback_progress"
    private const val KEY_POS = "pos_"
    private const val KEY_DUR = "dur_"
    private const val FINISH_MARGIN_MS = 15_000L
    private const val MIN_RESUME_MS = 5_000L

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    /** 读取上次位置；无效或已看完返回 0 */
    fun position(key: String): Long {
        val store = prefs ?: return 0L
        val pos = store.getLong(KEY_POS + key, 0L)
        val dur = store.getLong(KEY_DUR + key, 0L)
        if (pos < MIN_RESUME_MS) return 0L
        if (dur > 0 && pos > dur - FINISH_MARGIN_MS) return 0L
        return pos
    }

    fun save(key: String, positionMs: Long, durationMs: Long) {
        val store = prefs ?: return
        if (durationMs <= 0) return
        if (positionMs > durationMs - FINISH_MARGIN_MS) {
            // 看完了，清掉记录
            store.edit().remove(KEY_POS + key).remove(KEY_DUR + key).apply()
            return
        }
        if (positionMs < MIN_RESUME_MS) return
        store.edit()
            .putLong(KEY_POS + key, positionMs)
            .putLong(KEY_DUR + key, durationMs)
            .apply()
    }

    fun clear(key: String) {
        prefs?.edit()?.remove(KEY_POS + key)?.remove(KEY_DUR + key)?.apply()
    }
}
