package com.openbili.pad.data.local

import android.content.Context
import android.content.SharedPreferences

/**
 * 番剧筛选条件本地记忆：`field -> keyword`。
 *
 * 值里可能带方括号/逗号（例如年份 `[2024,2025)`），所以存的时候做 URL 编码。
 */
object BangumiFilterStore {

    private const val PREFS = "bangumi_filter"
    private const val KEY = "selected"

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    fun load(): Map<String, String> {
        val raw = prefs?.getString(KEY, null) ?: return emptyMap()
        if (raw.isBlank()) return emptyMap()
        return raw.split("&").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val key = android.net.Uri.decode(part.substring(0, idx))
            val value = android.net.Uri.decode(part.substring(idx + 1))
            if (key.isBlank() || value.isBlank()) null else key to value
        }.toMap()
    }

    fun save(selected: Map<String, String>) {
        val store = prefs ?: return
        val raw = selected.entries.joinToString("&") {
            "${android.net.Uri.encode(it.key)}=${android.net.Uri.encode(it.value)}"
        }
        store.edit().putString(KEY, raw).apply()
    }
}
