package com.openbili.pad.data.local

import android.content.Context
import android.content.SharedPreferences

/**
 * 番剧收藏状态的本地缓存。
 *
 * 服务端的 `fav/resource/ids?type=24` 对番剧经常查不到（返回空），
 * 所以「已收藏」状态在本地记一份，重启 App 后按钮不会退回去。
 */
object BangumiFavStore {

    private const val PREFS = "bangumi_fav"
    private const val KEY_SET = "season_ids"

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    fun contains(seasonId: Long): Boolean {
        if (seasonId <= 0) return false
        return prefs?.getStringSet(KEY_SET, emptySet())?.contains(seasonId.toString()) == true
    }

    fun set(seasonId: Long, favorited: Boolean) {
        if (seasonId <= 0) return
        val current = prefs?.getStringSet(KEY_SET, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (favorited) current.add(seasonId.toString()) else current.remove(seasonId.toString())
        prefs?.edit()?.putStringSet(KEY_SET, current)?.apply()
    }
}
