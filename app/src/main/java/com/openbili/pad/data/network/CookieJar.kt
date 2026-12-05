package com.openbili.pad.data.network

/**
 * 纯内存 Cookie 表：所有读写都在同一把锁内完成，供 [CookieStore] 复用。
 *
 * 拆出来是为了能在 JVM 单元测试里验证并发读写下不会抛
 * ConcurrentModificationException，并且 header 使用稳定快照。
 */
class CookieJar(initial: Map<String, String> = emptyMap()) {

    private val lock = Any()
    private val cookies = LinkedHashMap<String, String>()

    init {
        cookies.putAll(initial)
    }

    fun header(): String = synchronized(lock) {
        cookies.entries
            .filter { it.value.isNotBlank() }
            .joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun value(name: String): String? = synchronized(lock) { cookies[name] }

    fun hasLogin(): Boolean = synchronized(lock) { !cookies["SESSDATA"].isNullOrBlank() }

    /** value 为 null 表示删除该 Cookie */
    fun apply(updates: Map<String, String?>): Map<String, String> = synchronized(lock) {
        updates.forEach { (name, value) ->
            if (name.isBlank()) return@forEach
            if (value.isNullOrEmpty()) cookies.remove(name) else cookies[name] = value
        }
        LinkedHashMap(cookies)
    }

    fun clear() = synchronized(lock) {
        cookies.clear()
    }

    fun snapshot(): Map<String, String> = synchronized(lock) { LinkedHashMap(cookies) }
}
