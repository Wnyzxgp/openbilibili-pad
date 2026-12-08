package com.openbili.pad.data.repo

import com.google.gson.reflect.TypeToken
import com.openbili.pad.data.model.Account
import com.openbili.pad.data.model.BiliResponse
import com.openbili.pad.data.model.NavData
import com.openbili.pad.data.model.QrGenerateData
import com.openbili.pad.data.model.QrPoll
import com.openbili.pad.data.model.QrPollData
import com.openbili.pad.data.model.QrTicket
import com.openbili.pad.data.model.TvPollData
import com.openbili.pad.data.model.TvQrData
import com.openbili.pad.data.model.httpsify
import com.openbili.pad.data.network.AppAuth
import com.openbili.pad.data.network.BiliClient
import com.openbili.pad.data.network.CookieStore
import com.openbili.pad.data.prefs.AuthPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

class AuthRepository(
    private val client: BiliClient,
    private val cookieStore: CookieStore,
) {

    private val _account = MutableStateFlow<Account?>(null)
    val account: StateFlow<Account?> = _account.asStateFlow()

    /** 拉取当前登录态；未登录或接口异常返回 null（不抛异常，避免拖垮 UI） */
    suspend fun refreshAccount(): Account? {
        val account = runCatching {
            val json = client.get(NAV_URL)
            val type = object : TypeToken<BiliResponse<NavData>>() {}.type
            val response: BiliResponse<NavData> = client.gson.fromJson(json, type)
            val data = response.data
            if (data != null && data.isLogin) {
                Account(
                    mid = data.mid,
                    name = data.uname,
                    face = httpsify(data.face),
                    level = data.level_info?.current_level ?: 0,
                    vipStatus = data.vipStatus,
                )
            } else {
                null
            }
        }.getOrNull()
        // 注意：登录失效时要清掉本地账号态，不能保留旧的
        _account.value = account
        return account
    }

    suspend fun createQr(): QrTicket {
        val json = client.get("https://passport.bilibili.com/x/passport-login/web/qrcode/generate")
        val type = object : TypeToken<BiliResponse<QrGenerateData>>() {}.type
        val response: BiliResponse<QrGenerateData> = client.gson.fromJson(json, type)
        val data = response.data
        if (response.code != 0 || data == null || data.qrcode_key.isBlank()) {
            throw IOException(response.message ?: "二维码获取失败")
        }
        return QrTicket(key = data.qrcode_key, url = data.url)
    }

    suspend fun pollQr(key: String): QrPoll {
        val json = runCatching {
            client.get(
                "https://passport.bilibili.com/x/passport-login/web/qrcode/poll" +
                    "?qrcode_key=$key&source=main-fe-header",
            )
        }.getOrElse { return QrPoll.Failure(com.openbili.pad.data.network.Errors.friendly(it, "网络异常")) }

        val response = runCatching {
            val type = object : TypeToken<BiliResponse<QrPollData>>() {}.type
            client.gson.fromJson<BiliResponse<QrPollData>>(json, type)
        }.getOrElse { return QrPoll.Failure("响应解析失败") }

        val data = response.data ?: return QrPoll.Failure("轮询失败")
        return when (data.code) {
            0 -> {
                refreshAccount()
                QrPoll.Success
            }
            86090 -> QrPoll.Scanned
            86038 -> QrPoll.Expired
            86101 -> QrPoll.Waiting
            else -> QrPoll.Failure(data.message.ifBlank { "未知状态 ${data.code}" })
        }
    }

    /** 尝试用登录 Cookie 换取 App 端 access_key（不同接口逐个试，成功则落盘） */
    suspend fun exchangeAccessKeyFromCookie(): String? {
        // 用户在设置里主动取消过授权：不再自动换取，避免进直播间时又把 access_key 写回来
        if (AuthPrefs.appAuthOptOut) return null
        val existing = cookieStore.value("access_key").orEmpty()
        val urls = listOf(
            "https://passport.bilibili.com/x/passport-login/oauth2/access_token/info",
            "https://passport.bilibili.com/x/passport-login/oauth2/info",
            "https://api.bilibili.com/x/passport-login/oauth2/access_token/info",
        )
        for (url in urls) {
            val json = runCatching { client.get(url) }.getOrNull() ?: continue
            android.util.Log.i("BiliProfile", "exchange $url -> ${json.take(160)}")
            val obj = runCatching {
                com.google.gson.JsonParser.parseString(json).asJsonObject
            }.getOrNull() ?: continue
            val code = obj.get("code")?.asInt ?: -1
            if (code != 0) continue
            val data = obj.getAsJsonObject("data") ?: continue
            val token = listOf("access_token", "access_key").firstNotNullOfOrNull { key ->
                data.get(key)?.asString?.takeIf { it.isNotBlank() }
            } ?: continue
            // 取消授权与自动换取可能并发：拿到 token 时再确认一次，避免把用户刚删掉的授权写回来
            if (AuthPrefs.appAuthOptOut) return null
            cookieStore.put("access_key", token)
            return token
        }
        return existing.takeIf { it.isNotBlank() }
    }

    fun logout() {
        cookieStore.clear()
        // 退出登录 = 本机授权状态整体清空；下一个账号从未取消授权的状态开始
        AuthPrefs.appAuthOptOut = false
        _account.value = null
    }

    /** 取消 App 授权：删除本机 access_key，并阻止下次进直播间时用 Cookie 自动换回。 */
    fun cancelAppAuth() {
        // 先落标记再删：即使自动换取正在请求中，也不会把 access_key 写回
        AuthPrefs.appAuthOptOut = true
        cookieStore.remove("access_key")
    }

    // ------------------------------------------------------------ TV 扫码（换 access_key）

    /** 申请 TV 登录二维码，返回 (二维码内容, auth_code) */
    suspend fun createTvQr(): Pair<String, String> {
        val json = client.postForm(
            "https://passport.bilibili.com/x/passport-tv-login/qrcode/auth_code",
            AppAuth.tvForm(emptyMap()),
        )
        val type = object : TypeToken<BiliResponse<TvQrData>>() {}.type
        val response: BiliResponse<TvQrData> = client.gson.fromJson(json, type)
        val data = response.data
        if (response.code != 0 || data == null || data.authCode.isBlank()) {
            throw IOException(response.message ?: "TV 二维码获取失败")
        }
        return data.url to data.authCode
    }

    /** 轮询 TV 扫码状态；成功时把 access_key 存下来 */
    suspend fun pollTvQr(authCode: String): QrPoll {
        val json = runCatching {
            client.postForm(
                "https://passport.bilibili.com/x/passport-tv-login/qrcode/poll",
                AppAuth.tvForm(mapOf("auth_code" to authCode)),
            )
        }.getOrElse { return QrPoll.Failure(com.openbili.pad.data.network.Errors.friendly(it, "网络异常")) }

        val response = runCatching {
            val type = object : TypeToken<BiliResponse<TvPollData>>() {}.type
            client.gson.fromJson<BiliResponse<TvPollData>>(json, type)
        }.getOrElse { return QrPoll.Failure("响应解析失败") }

        val data = response.data ?: return QrPoll.Failure("轮询失败")
        return when (data.code) {
            0 -> {
                if (data.accessToken.isNotBlank()) {
                    cookieStore.put("access_key", data.accessToken)
                    AuthPrefs.appAuthOptOut = false
                }
                QrPoll.Success
            }
            86090 -> QrPoll.Scanned
            86038 -> QrPoll.Expired
            86101 -> QrPoll.Waiting
            else -> QrPoll.Failure(data.message.ifBlank { "未知状态 ${data.code}" })
        }
    }

    private companion object {
        const val NAV_URL = "https://api.bilibili.com/x/web-interface/nav"
    }
}
