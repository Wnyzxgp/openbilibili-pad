package com.openbili.pad.data.network

/**
 * 登录 Cookie 的发送范围策略。
 *
 * 只有 B 站自己的 API 域名才需要登录凭据；CDN（hdslb）、字幕、第三方域名一律不带，
 * 避免请求把 SESSDATA / access_key 泄露给无关服务器。
 */
object BiliHostPolicy {

    private val allowedSuffixes = listOf(
        "bilibili.com",
        "bilibili.tv",
        "biliapi.net",
    )

    private val assetSuffixes = listOf(
        "hdslb.com",
        "bilivideo.com",
        "biliimg.com",
        "bilivideo.cn",
    )

    private val rateLimitedHosts = listOf(
        "api.bilibili.com",
        "api.live.bilibili.com",
        "app.bilibili.com",
        "api.vc.bilibili.com",
    )

    fun mayReceiveCookies(host: String): Boolean {
        val h = host.trim().lowercase()
        if (h.isEmpty()) return false
        return allowedSuffixes.any { suffix ->
            h == suffix || h.endsWith("." + suffix)
        }
    }

    /** 图片 / 字幕 / 弹幕 CDN：不上 Cookie，但明文地址可统一升级为 https。 */
    fun isBiliAsset(host: String): Boolean {
        val h = host.trim().lowercase()
        if (h.isEmpty()) return false
        return assetSuffixes.any { suffix -> h == suffix || h.endsWith("." + suffix) }
    }

    /** 只有接口域名参与 150ms / 令牌桶限速，CDN 不参与。 */
    fun isRateLimited(host: String): Boolean {
        val h = host.trim().lowercase()
        return rateLimitedHosts.any { it == h }
    }

    /**
     * 是否允许把服务端 Set-Cookie 写入登录存储。
     *
     * 除了响应来源必须是 B 站域名，Cookie 自带 Domain 时也必须落在允许范围，
     * 防止第三方响应借 Domain 属性覆盖 SESSDATA 等全局凭据。
     */
    fun mayPersistSetCookie(host: String, domain: String?): Boolean {
        if (!mayReceiveCookies(host)) return false
        if (domain.isNullOrBlank()) return true
        return mayReceiveCookies(domain.trim().removePrefix("."))
    }
}
