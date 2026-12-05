package com.openbili.pad.data.live

import android.util.Log
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * 直播弹幕的 HTTP 轮询客户端。
 *
 * 这台平板的 WebSocket 二进制帧会被链路拦截，所以弹幕由 PC 上的中间件
 * （`tools/danmaku_relay.py`，blivedm + 登录态）接收，App 通过 `adb reverse`
 * 访问 127.0.0.1:8899 轮询。
 */
class LiveDanmakuRelay {

    private val http = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    /** 持续轮询；第一次请求失败会抛出异常，调用方据此回退到直连方案 */
    fun stream(roomId: Long): Flow<RelayDanmaku> = flow {
        var since = 0L
        var first = true
        while (currentCoroutineContext().isActive) {
            val body = fetch(roomId, since)
            if (first) {
                Log.i("LiveDanmaku", "relay ok status=${body.optString("status")}")
                first = false
            }
            since = body.optLong("last", since)
            val messages = body.optJSONArray("messages") ?: JSONArray()
            for (index in 0 until messages.length()) {
                val item = messages.optJSONObject(index) ?: continue
                emit(
                    RelayDanmaku(
                        id = item.optLong("id"),
                        user = item.optString("user"),
                        text = item.optString("text"),
                    ),
                )
            }
            delay(POLL_INTERVAL_MS)
        }
    }.flowOn(Dispatchers.IO)

    private fun fetch(roomId: Long, since: Long): JSONObject {
        val url = "$BASE_URL/danmaku?room=$roomId&since=$since"
        val request = Request.Builder().url(url).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("relay HTTP ${response.code}")
            val text = response.body?.string().orEmpty()
            if (text.isBlank()) throw IOException("relay 空响应")
            return JSONObject(text)
        }
    }

    data class RelayDanmaku(val id: Long, val user: String, val text: String)

    companion object {
        /** 通过 `adb reverse tcp:8899 tcp:8899` 映射到 PC */
        private const val BASE_URL = "http://127.0.0.1:8899"
        private const val POLL_INTERVAL_MS = 2000L
    }
}
