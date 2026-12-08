package com.openbili.pad.data.network

import android.content.Context
import okhttp3.Headers

/**
 * 极简 Cookie 存储：把 B 站返回的 Cookie 落到私有 SharedPreferences，
 * 之后每个请求都拼回 Cookie 头，用于维持登录态。
 *
 * 内存部分交给 [CookieJar]（带锁），避免 accept/put/clear 与 header 并发时抛
 * ConcurrentModificationException。
 */
class CookieStore(context: Context) {

    private val prefs = context.getSharedPreferences("bili_cookie", Context.MODE_PRIVATE)

    private val jar = CookieJar(
        prefs.all.mapValues { (_, v) -> v as? String ?: "" },
    )

    /** 内存 jar 与 SharedPreferences 必须一起更新，避免并发 accept/put/clear 丢写 */
    private val lock = Any()

    fun header(): String = jar.header()

    fun value(name: String): String? = jar.value(name)

    fun hasLogin(): Boolean = jar.hasLogin()

    fun accept(host: String, headers: Headers) {
        // 只信任 B 站主机返回的 Set-Cookie；字幕/CDN 等第三方响应不得覆盖登录态
        if (!BiliHostPolicy.mayReceiveCookies(host)) return
        val raws = headers.values("Set-Cookie")
        if (raws.isEmpty()) return
        val updates = LinkedHashMap<String, String?>()
        for (raw in raws) {
            val domain = raw.split(';')
                .drop(1)
                .firstOrNull { it.trim().startsWith("domain=", ignoreCase = true) }
                ?.substringAfter('=', "")
                ?.trim()
            if (!BiliHostPolicy.mayPersistSetCookie(host, domain)) continue
            val pair = raw.substringBefore(';')
            val name = pair.substringBefore('=', "").trim()
            val value = pair.substringAfter('=', "").trim()
            if (name.isEmpty()) continue
            updates[name] = if (value.isEmpty()) null else value
        }
        if (updates.isEmpty()) return
        synchronized(lock) {
            jar.apply(updates)
            val editor = prefs.edit()
            updates.forEach { (name, value) ->
                if (value.isNullOrEmpty()) editor.remove(name) else editor.putString(name, value)
            }
            editor.apply()
        }
    }

    fun clear() {
        synchronized(lock) {
            jar.clear()
            prefs.edit().clear().apply()
        }
    }

    /** 主动写入一个 Cookie（例如设备指纹 buvid3） */
    fun put(name: String, value: String) {
        if (name.isBlank() || value.isBlank()) return
        synchronized(lock) {
            jar.apply(mapOf(name to value))
            prefs.edit().putString(name, value).apply()
        }
    }

    /** 删除单个 Cookie（例如取消 App 授权时移除 access_key），其他键保持不变。 */
    fun remove(name: String) {
        if (name.isBlank()) return
        synchronized(lock) {
            jar.apply(mapOf(name to null))
            prefs.edit().remove(name).apply()
        }
    }
}
