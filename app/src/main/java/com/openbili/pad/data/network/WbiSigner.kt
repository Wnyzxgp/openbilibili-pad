package com.openbili.pad.data.network

import com.google.gson.JsonParser
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * B 站 WBI 签名：部分网页接口（推荐流、搜索等）要求带 w_rid + wts。
 * 密钥来自 nav 接口的 wbi_img，每天轮换；这里缓存 6 小时，遇到风控可主动失效。
 */
class WbiSigner(private val client: BiliClient) {

    private val mutex = Mutex()

    @Volatile
    private var mixinKey: String? = null

    @Volatile
    private var keyFetchedAt: Long = 0L

    suspend fun sign(params: Map<String, String>): String {
        val key = ensureKey()
        val wts = (System.currentTimeMillis() / 1000).toString()
        val all = (params + ("wts" to wts)).toSortedMap()
        val query = all.entries.joinToString("&") { (k, v) ->
            "${encode(k)}=${encode(v)}"
        }
        return "$query&w_rid=${md5(query + key)}"
    }

    fun invalidate() {
        mixinKey = null
        keyFetchedAt = 0L
    }

    private suspend fun ensureKey(): String {
        val cached = mixinKey
        val fresh = System.currentTimeMillis() - keyFetchedAt < KEY_TTL_MS
        if (cached != null && fresh) return cached

        return mutex.withLock {
            val again = mixinKey
            if (again != null && System.currentTimeMillis() - keyFetchedAt < KEY_TTL_MS) {
                again
            } else {
                val key = fetchKey()
                mixinKey = key
                keyFetchedAt = System.currentTimeMillis()
                key
            }
        }
    }

    private suspend fun fetchKey(): String {
        val json = client.get("https://api.bilibili.com/x/web-interface/nav")
        val root = JsonParser.parseString(json).asJsonObject
        val img = root.getAsJsonObject("data").getAsJsonObject("wbi_img")
            .get("img_url").asString.substringAfterLast('/').substringBefore('.')
        val sub = root.getAsJsonObject("data").getAsJsonObject("wbi_img")
            .get("sub_url").asString.substringAfterLast('/').substringBefore('.')
        val raw = img + sub
        val mixed = MIXIN_KEY_TAB.map { raw[it] }.joinToString("")
        return mixed.take(32)
    }

    companion object {
        private const val KEY_TTL_MS = 6 * 60 * 60 * 1000L

        private val MIXIN_KEY_TAB = intArrayOf(
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
            27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
            37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
            22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
        )

        private val STRIP = Regex("[!'()*]")

        private fun encode(value: String): String =
            URLEncoder.encode(STRIP.replace(value, ""), "UTF-8").replace("+", "%20")

        private fun md5(input: String): String {
            val bytes = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
