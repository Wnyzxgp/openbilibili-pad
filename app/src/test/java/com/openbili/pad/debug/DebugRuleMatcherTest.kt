package com.openbili.pad.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugRuleMatcherTest {

    private val playUrl =
        "https://api.bilibili.com/x/player/wbi/playurl?bvid=BV1xx&cid=123&qn=80&fnval=4048"

    @Test
    fun hostAndPathMatch() {
        assertTrue(DebugRuleMatcher.matches(DebugRule(host = "api.bilibili.com", path = "/x/player/wbi/playurl"), playUrl))
        assertFalse(DebugRuleMatcher.matches(DebugRule(host = "api.bilibili.com", path = "/x/web-interface/view"), playUrl))
        assertFalse(DebugRuleMatcher.matches(DebugRule(host = "api.vc.bilibili.com"), playUrl))
    }

    @Test
    fun queryParamIsIndependent() {
        assertTrue(DebugRuleMatcher.matches(DebugRule(params = mapOf("qn" to "80")), playUrl))
        assertFalse(DebugRuleMatcher.matches(DebugRule(params = mapOf("qn" to "64")), playUrl))
        // 只命中 qn=80，不会误命中同 URL 上的 cid
        assertFalse(DebugRuleMatcher.matches(DebugRule(params = mapOf("qn" to "80", "cid" to "999")), playUrl))
    }

    @Test
    fun urlDecodingAndSubstringStillWork() {
        val url = "https://api.bilibili.com/x/test?key=%E4%BD%A0%E5%A5%BD&x=1"
        assertTrue(DebugRuleMatcher.matches(DebugRule(params = mapOf("key" to "你好")), url))
        assertTrue(DebugRuleMatcher.matches(DebugRule(match = "x/test"), url))
        assertFalse(DebugRuleMatcher.matches(DebugRule(match = "fetch_session_msgs"), url))
    }

    @Test
    fun firstMatchingRuleWinsAndNonMatchReturnsNull() {
        val rules = listOf(
            DebugRule(params = mapOf("qn" to "64"), delayMs = 1),
            DebugRule(params = mapOf("qn" to "80"), delayMs = 2),
        )
        val (hit, next) = DebugRuleMatcher.take(rules, playUrl)
        assertEquals(2L, hit?.delayMs)
        assertEquals(2, next.size)
        assertNull(DebugRuleMatcher.take(rules, "https://api.bilibili.com/x/web-interface/view?aid=1").first)
    }

    @Test
    fun hitsDecrementAndRuleIsRemoved() {
        val rule = DebugRule(params = mapOf("qn" to "80"), hits = 2)
        val (first, afterFirst) = DebugRuleMatcher.take(listOf(rule), playUrl)
        assertEquals(1, first?.hits)
        val (second, afterSecond) = DebugRuleMatcher.take(afterFirst, playUrl)
        assertEquals(0, second?.hits)
        assertTrue(afterSecond.isEmpty())
        assertNull(DebugRuleMatcher.take(afterSecond, playUrl).first)
    }

    @Test
    fun unlimitedRuleRemains() {
        val rule = DebugRule(host = "api.bilibili.com", hits = 0)
        val (_, next) = DebugRuleMatcher.take(listOf(rule), playUrl)
        assertEquals(1, next.size)
        assertTrue(DebugRuleMatcher.matches(next[0], playUrl))
    }
}
