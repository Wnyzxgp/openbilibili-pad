package com.openbili.pad.data.local

import android.content.Context
import android.content.SharedPreferences

/**
 * 搜索历史（本地，最多 [MAX] 条，最新在前）。
 */
object SearchHistoryStore {

    private const val PREFS = "search_history"
    private const val KEY = "items"
    private const val MAX = 10

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    fun items(): List<String> =
        prefs?.getString(KEY, null)
            ?.split("\n")
            ?.filter { it.isNotBlank() }
            ?: emptyList()

    fun add(keyword: String) {
        val word = keyword.trim()
        if (word.isEmpty()) return
        val next = (listOf(word) + items().filter { it != word }).take(MAX)
        prefs?.edit()?.putString(KEY, next.joinToString("\n"))?.apply()
    }

    /** 删除单条历史（关键词完全匹配） */
    fun remove(keyword: String) {
        val next = items().filter { it != keyword }
        prefs?.edit()?.putString(KEY, next.joinToString("\n"))?.apply()
    }

    fun clear() {
        prefs?.edit()?.remove(KEY)?.apply()
    }
}
