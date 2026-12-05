package com.openbili.pad.data.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliHostPolicyTest {

    @Test
    fun `bilibili api hosts receive cookies`() {
        assertTrue(BiliHostPolicy.mayReceiveCookies("bilibili.com"))
        assertTrue(BiliHostPolicy.mayReceiveCookies("api.bilibili.com"))
        assertTrue(BiliHostPolicy.mayReceiveCookies("api.vc.bilibili.com"))
        assertTrue(BiliHostPolicy.mayReceiveCookies("API.BILIBILI.COM"))
        assertTrue(BiliHostPolicy.mayReceiveCookies("api.live.bilibili.com"))
        assertTrue(BiliHostPolicy.mayReceiveCookies("biliapi.net"))
        assertTrue(BiliHostPolicy.mayReceiveCookies("grpc.biliapi.net"))
        assertTrue(BiliHostPolicy.mayReceiveCookies("bilibili.tv"))
    }

    @Test
    fun `cdn and third party hosts must not receive cookies`() {
        assertFalse(BiliHostPolicy.mayReceiveCookies("i0.hdslb.com"))
        assertFalse(BiliHostPolicy.mayReceiveCookies("upos-sz-mirror08c.bilivideo.com"))
        assertFalse(BiliHostPolicy.mayReceiveCookies("evil-bilibili.com"))
        assertFalse(BiliHostPolicy.mayReceiveCookies("bilibili.com.evil.com"))
        assertFalse(BiliHostPolicy.mayReceiveCookies("example.com"))
        assertFalse(BiliHostPolicy.mayReceiveCookies(""))
    }

    @Test
    fun `set cookie from trusted host with bilibili domain is accepted`() {
        assertTrue(BiliHostPolicy.mayPersistSetCookie("api.bilibili.com", null))
        assertTrue(BiliHostPolicy.mayPersistSetCookie("api.bilibili.com", ""))
        assertTrue(BiliHostPolicy.mayPersistSetCookie("api.bilibili.com", ".bilibili.com"))
        assertTrue(BiliHostPolicy.mayPersistSetCookie("www.bilibili.com", "BILIBILI.COM"))
    }

    @Test
    fun `set cookie from foreign host or foreign domain is rejected`() {
        assertFalse(BiliHostPolicy.mayPersistSetCookie("evil.example.com", null))
        assertFalse(BiliHostPolicy.mayPersistSetCookie("i0.hdslb.com", null))
        assertFalse(BiliHostPolicy.mayPersistSetCookie("api.bilibili.com", ".evil.com"))
        assertFalse(BiliHostPolicy.mayPersistSetCookie("api.bilibili.com", "bilibili.com.evil.com"))
    }
}
