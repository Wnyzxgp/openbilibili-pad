package com.openbili.pad.debug

import com.openbili.pad.BuildConfig
import kotlinx.coroutines.delay

/**
 * 仅 debug 构建生效的请求延迟注入，用来在真机稳定复现并发/逆序响应。
 *
 * release 构建里 [rules] 永远为空：方法第一行判 DEBUG，且没有入口能写入规则。
 * 通过 `adb shell am broadcast -a com.openbili.pad.DEBUG -p com.openbili.pad ...` 控制。
 */
object DebugHooks {

    private val lock = Any()

    @Volatile
    private var rules: List<DebugRule> = emptyList()

    fun addRule(match: String, delayMs: Long, fail: Boolean = false) {
        addRule(DebugRule(match = match, delayMs = delayMs, fail = fail))
    }

    fun addRule(rule: DebugRule) {
        if (!BuildConfig.DEBUG) return
        synchronized(lock) { rules = rules + rule }
    }

    fun clear() {
        if (!BuildConfig.DEBUG) return
        synchronized(lock) { rules = emptyList() }
    }

    fun currentRules(): List<DebugRule> = rules

    /** 按 host/path/参数命中第一条规则；命中次数 > 0 时每次消耗一次。 */
    suspend fun maybeDelay(url: String) {
        if (!BuildConfig.DEBUG) return
        val rule = synchronized(lock) {
            val (hit, next) = DebugRuleMatcher.take(rules, url)
            rules = next
            hit
        } ?: return
        if (rule.delayMs > 0) delay(rule.delayMs)
        if (rule.fail) throw java.io.IOException("debug injected failure: ${rule.describe()}")
    }

    private fun DebugRule.describe(): String = buildString {
        if (host.isNotEmpty()) append("host=$host ")
        if (path.isNotEmpty()) append("path=$path ")
        if (match.isNotEmpty()) append("match=$match ")
        if (params.isNotEmpty()) append("params=$params")
    }.trim()
}
