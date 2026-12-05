package com.openbili.pad.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugParamParserTest {

    @Test
    fun singleStringParamIsParsed() {
        assertEquals(mapOf("qn" to "80"), DebugParamParser.parse(listOf("qn=80")))
    }

    @Test
    fun stringArrayParamsAreMerged() {
        assertEquals(
            mapOf("qn" to "80", "foo" to "1"),
            DebugParamParser.parse(listOf("qn=80", "foo=1")),
        )
    }

    @Test
    fun commaAndSemicolonSeparatedPairsAreParsed() {
        assertEquals(
            mapOf("qn" to "80", "foo" to "1", "bar" to "2"),
            DebugParamParser.parse(listOf("qn=80,foo=1;bar=2")),
        )
    }

    @Test
    fun invalidTextYieldsNoParams() {
        assertEquals(emptyMap<String, String>(), DebugParamParser.parse(listOf("oops", "=x", "a=")))
    }

    @Test
    fun mixedValidAndInvalidKeepsValidPair() {
        assertEquals(mapOf("qn" to "80"), DebugParamParser.parse(listOf("qn=80", "oops")))
    }

    @Test
    fun parsedParamsFeedRuleMatcherPrecisely() {
        // 模拟 receiver：--es param "qn=80" 进入解析器后再构造规则
        val rule = DebugRule(
            host = "api.bilibili.com",
            path = "/x/player/wbi/playurl",
            params = DebugParamParser.parse(listOf("qn=80")),
        )
        val url80 = "https://api.bilibili.com/x/player/wbi/playurl?avid=1&cid=2&qn=80&fnval=4048"
        val url64 = "https://api.bilibili.com/x/player/wbi/playurl?avid=1&cid=2&qn=64&fnval=4048"
        assertTrue(DebugRuleMatcher.matches(rule, url80))
        assertFalse(DebugRuleMatcher.matches(rule, url64))
    }
}
