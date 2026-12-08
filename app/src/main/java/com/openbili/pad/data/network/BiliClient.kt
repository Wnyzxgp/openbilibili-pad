package com.openbili.pad.data.network

import com.openbili.pad.BuildConfig
import com.openbili.pad.debug.DebugHooks
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 触发风控时抛出，UI 据此给出友好提示 */
class RiskControlException(message: String) : IOException(message)

/**
 * 每个真实网络请求（含 302 重定向后的每一跳）应携带的 Cookie：
 * 只允许 B 站域名，第三方域名一律返回 null（调用方移除请求头）。
 * 抽成纯函数便于单测覆盖重定向场景。
 */
internal fun cookieHeaderForHost(host: String, storeHeader: String): String? =
    if (BiliHostPolicy.mayReceiveCookies(host)) storeHeader.ifBlank { null } else null

/**
 * B 站网页端 HTTP 客户端：统一 UA / Referer / Cookie，返回原始 JSON 文本。
 *
 * 限速策略：
 * 1. 只有 B 站 API 域名参与限速；图片、字幕、弹幕 CDN 直接放行；
 * 2. 读请求走令牌桶（容量 4，每秒补 6 个，允许小突发）；
 * 3. 写请求保持 150ms 串行；
 * 4. 风控冷却期间所有域名、所有请求都等待。
 */
class BiliClient(private val cookieStore: CookieStore) {

    val gson = Gson()

    private val rateLock = Mutex()
    private var lastWriteAt = 0L
    private val readBucket = TokenBucket()

    @Volatile
    private var cooldownUntil = 0L

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val original = chain.request()
            val host = original.url.host
            // 接口偶尔返回 http:// 的资源地址；对 B 站域名统一升级，避免明文与混合内容。
            val upgraded = if (!original.url.isHttps &&
                (BiliHostPolicy.mayReceiveCookies(host) || BiliHostPolicy.isBiliAsset(host))
            ) {
                original.newBuilder().url(original.url.newBuilder().scheme("https").build()).build()
            } else {
                original
            }
            val builder = upgraded.newBuilder()
                .header("User-Agent", UA)
                .header("Referer", upgraded.header("Referer") ?: "https://www.bilibili.com/")
                .header("Origin", upgraded.header("Origin") ?: "https://www.bilibili.com")
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "zh-CN,zh;q=0.9")
            chain.proceed(builder.build())
        }
        // 重定向由 OkHttp 核心逐跳处理，应用拦截器只跑一次；Cookie 必须放在
        // network interceptor 里，才能对每一跳实际请求重新做域名白名单判断，
        // 避免可信域名 302 到第三方时把 SESSDATA 等凭据一起带过去。
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder()
            val cookie = cookieHeaderForHost(request.url.host, cookieStore.header())
            if (cookie != null) builder.header("Cookie", cookie)
            else builder.removeHeader("Cookie")
            chain.proceed(builder.build())
        }
        .build()

    suspend fun get(url: String, referer: String? = null): String =
        call(
            method = "GET",
            request = request(url, referer),
        ) { it.string() }

    /** 表单 POST：点赞这类写操作需要，且必须带 csrf（即 Cookie 里的 bili_jct） */
    suspend fun postForm(
        url: String,
        form: Map<String, String>,
        referer: String? = null,
    ): String {
        val encoded = form.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val body = encoded.toRequestBody("application/x-www-form-urlencoded".toMediaType())
        return call(
            method = "POST",
            request = request(url, referer).newBuilder().post(body).build(),
        ) { it.string() }
    }

    /**
     * JSON POST：动态点赞等接口要求 body 是 JSON，且 csrf 放在 **query**（放 body 会 -111）。
     */
    suspend fun postJson(url: String, json: String, referer: String? = null): String {
        val body = json.toRequestBody("application/json".toMediaType())
        return call(
            method = "POST",
            request = request(url, referer).newBuilder().post(body).build(),
        ) { it.string() }
    }

    /** 原始字节（弹幕 XML 这类非 JSON 接口用） */
    suspend fun getBytes(url: String, referer: String? = null): ByteArray =
        call(
            method = "GET",
            request = request(url, referer),
        ) { it.bytes() }

    private fun request(url: String, referer: String?): Request =
        Request.Builder().url(url).apply {
            if (referer != null) header("Referer", referer)
        }.build()

    private suspend fun <T> call(
        method: String,
        request: Request,
        read: (okhttp3.ResponseBody) -> T,
    ): T {
        DebugHooks.maybeDelay(request.url.toString())
        awaitSlot(request.url.host, write = method != "GET")
        val response = okHttp.newCall(request).await()
        return withContext(Dispatchers.IO) {
            response.use { r ->
                cookieStore.accept(r.request.url.host, r.headers)
                logHttp(method, r.request.url.toString(), r.code)
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                val body = r.body ?: throw IOException("空响应体")
                read(body)
            }
        }
    }

    private fun logHttp(method: String, url: String, code: Int) {
        if (!BuildConfig.DEBUG) return
        android.util.Log.d("BiliHttp", "$method ${url.take(160)} -> $code")
    }

    /** 收到风控信号后进入冷却，期间所有请求排队等待 */
    fun coolDown(millis: Long) {
        val until = System.currentTimeMillis() + millis
        if (until > cooldownUntil) cooldownUntil = until
    }

    /** 设备指纹 Cookie，直播弹幕握手需要 */
    fun buvid(): String = cookieStore.value("buvid3").orEmpty()

    /**
     * TV 扫码登录换来的 App 端 access_key。
     * 新增 access_key 用途时同步更新 [AppAuthScope]（data/network/AppAuth.kt）。
     */
    fun accessKey(): String = cookieStore.value("access_key").orEmpty()

    /** 当前登录用户 UID（弹幕认证需要与 Cookie 匹配） */
    fun uid(): Long = cookieStore.value("DedeUserID")?.toLongOrNull() ?: 0L

    /** CSRF token（写操作如上报进度、点赞需要） */
    fun csrf(): String = cookieStore.value("bili_jct").orEmpty()

    /** 只用于 WebSocket 的干净客户端：不带 Cookie 等拦截器头，便于排查握手问题 */
    val wsClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    /** 首次启动时补一个 buvid3，很多接口（尤其直播）会校验它 */
    suspend fun ensureBuvid() {
        if (cookieStore.value("buvid3").orEmpty().isNotBlank()) return
        runCatching {
            val json = get("https://api.bilibili.com/x/frontend/finger/spi")
            val data = com.google.gson.JsonParser.parseString(json).asJsonObject
                .getAsJsonObject("data") ?: return
            val b3 = data.get("b_3")?.asString.orEmpty()
            val b4 = data.get("b_4")?.asString.orEmpty()
            if (b3.isNotBlank()) cookieStore.put("buvid3", b3)
            if (b4.isNotBlank()) cookieStore.put("buvid4", b4)
        }
    }

    private suspend fun awaitSlot(host: String, write: Boolean) {
        val limited = BiliHostPolicy.isRateLimited(host)
        if (limited) {
            rateLock.withLock {
                val now = System.currentTimeMillis()
                if (now < cooldownUntil) delay(cooldownUntil - now)
                if (write) {
                    val gap = System.currentTimeMillis() - lastWriteAt
                    if (gap < MIN_INTERVAL_MS) delay(MIN_INTERVAL_MS - gap)
                    lastWriteAt = System.currentTimeMillis()
                }
            }
            if (write) return
        } else {
            // CDN / 图片 / 字幕只受风控冷却约束，不受 150ms 串行影响。
            val wait = cooldownUntil - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            return
        }
        readBucket.acquire()
    }

    companion object {
        const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        /** 写请求最小间隔：约 6 req/s，远低于网页端正常浏览频率 */
        private const val MIN_INTERVAL_MS = 150L

        /** 触发风控后的冷却时长 */
        const val RISK_COOLDOWN_MS = 30_000L
    }
}

/**
 * 把 OkHttp 的异步回调转成可取消的挂起函数：协程取消时同时 cancel 网络请求，
 * 避免离开页面后请求仍占用连接和限速名额。
 */
private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            cont.resume(response) { _, _, _ -> response.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
}
