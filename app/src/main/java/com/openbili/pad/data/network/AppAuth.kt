package com.openbili.pad.data.network

import java.net.URLEncoder
import java.security.MessageDigest

/**
 * App 授权（access_key）的使用范围文案：设置页与扫码弹窗共用一份，避免各写一份。
 * 用途有增减时同步更新这里，以及 [BiliClient.accessKey]、`BiliGrpc`、`BiliRepository.liveDanmuInfo` 的注释。
 */
object AppAuthScope {
    const val USES = "直播弹幕连接（App 通道）、视频清晰度列表（App 身份请求）"
    const val WITHOUT = "直播弹幕自动改用网页通道，其他功能不受影响"
    const val STORAGE = "仅保存在本机（不参与备份），退出登录时一并清除"
}

/**
 * B 站 App 端接口签名。
 *
 * App 端（含 TV 登录、app-room 直播接口）用 appkey + ts + sign 鉴权，
 * sign = md5(按 key 排序后的 query + appsecret)。
 */
object AppAuth {

    /** 手机端 App（用于直播 app-room 接口） */
    const val APP_KEY = "1d8b6e7d45233436"
    const val APP_SECRET = "560c52ccd288fed045859ed18bffd973"

    /** TV 端 App（用于扫码登录换 access_key） */
    const val TV_APP_KEY = "4409e2ce8ffd12b8"
    const val TV_APP_SECRET = "59b43e04ad6965f34319062b478f83dd"

    fun md5(value: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun signed(params: Map<String, String>, secret: String): Map<String, String> {
        val sorted = params.toSortedMap()
        val plain = sorted.entries.joinToString("&") { "${it.key}=${it.value}" }
        return sorted + ("sign" to md5(plain + secret))
    }

    /** 带 sign 的查询串（值做 URL 编码），用于 GET */
    fun query(params: Map<String, String>, secret: String): String =
        signed(params, secret).entries.joinToString("&") {
            "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}"
        }

    /** 手机端 App 的 GET 查询串 */
    fun appQuery(extra: Map<String, String>): String {
        val params = extra.toMutableMap()
        params["appkey"] = APP_KEY
        params["ts"] = (System.currentTimeMillis() / 1000).toString()
        params["mobi_app"] = "android"
        params["platform"] = "android"
        params["build"] = "8100000"
        return query(params, APP_SECRET)
    }

    /** TV 端 POST 表单（值不编码，交给 postForm） */
    fun tvForm(extra: Map<String, String>): Map<String, String> {
        val params = extra.toMutableMap()
        params["appkey"] = TV_APP_KEY
        params["local_id"] = "0"
        params["ts"] = (System.currentTimeMillis() / 1000).toString()
        return signed(params, TV_APP_SECRET)
    }
}
