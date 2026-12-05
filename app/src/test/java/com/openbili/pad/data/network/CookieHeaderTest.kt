package com.openbili.pad.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 重定向场景：同一请求第一跳是 B 站、302 到第三方域名时，
 * network interceptor 会拿新 host 重新计算一次 Cookie 头。
 */
class CookieHeaderTest {

    @Test
    fun bilibiliApiHostGetsStoreCookie() {
        assertEquals("SESSDATA=abc", cookieHeaderForHost("api.bilibili.com", "SESSDATA=abc"))
    }

    @Test
    fun wwwHostGetsStoreCookie() {
        assertEquals("SESSDATA=abc", cookieHeaderForHost("www.bilibili.com", "SESSDATA=abc"))
    }

    @Test
    fun thirdPartyRedirectTargetGetsNothing() {
        assertNull(cookieHeaderForHost("evil.example.com", "SESSDATA=abc"))
    }

    @Test
    fun unrelatedHostGetsNothing() {
        assertNull(cookieHeaderForHost("api.weibo.com", "SESSDATA=abc"))
    }

    @Test
    fun blankStoreHeaderYieldsNoHeader() {
        assertNull(cookieHeaderForHost("api.bilibili.com", ""))
    }
}
