package com.openbili.pad.debug

/**
 * 调试注入规则的匹配逻辑（纯函数，便于 JVM 单测）。
 *
 * 与旧版「URL 子串」匹配相比，这里支持 host、path、独立查询参数和命中次数，
 * 可以只命中 `qn=80` 而不误伤同一 URL 上的其它参数。
 */
data class DebugRule(
    val match: String = "",
    val host: String = "",
    val path: String = "",
    val params: Map<String, String> = emptyMap(),
    val delayMs: Long = 0L,
    val fail: Boolean = false,
    /** 0 = 无限次；>0 表示最多命中次数 */
    val hits: Int = 0,
)

object DebugRuleMatcher {

    /** 规则是否匹配该 URL；空字段不参与限制。 */
    fun matches(rule: DebugRule, url: String): Boolean {
        if (rule.match.isNotEmpty() && !url.contains(rule.match)) return false
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        if (rule.host.isNotEmpty()) {
            val host = uri.host ?: return false
            if (!host.equals(rule.host, ignoreCase = true) &&
                !host.endsWith("." + rule.host, ignoreCase = true)
            ) return false
        }
        if (rule.path.isNotEmpty()) {
            val path = uri.path ?: return false
            if (!path.equals(rule.path, ignoreCase = true) && !path.startsWith(rule.path)) return false
        }
        if (rule.params.isNotEmpty()) {
            val query = parseQuery(uri.rawQuery)
            for ((key, value) in rule.params) {
                if (query[key] != value) return false
            }
        }
        return true
    }

    /**
     * 命中第一条规则并消耗一次命中次数。
     * @return 命中的规则（已按剩余次数处理）与更新后的规则表
     */
    fun take(rules: List<DebugRule>, url: String): Pair<DebugRule?, List<DebugRule>> {
        val index = rules.indexOfFirst { matches(it, url) }
        if (index < 0) return null to rules
        val rule = rules[index]
        val effective = if (rule.hits > 0) rule.copy(hits = rule.hits - 1) else rule
        val next = when {
            rule.hits == 1 -> rules.filterIndexed { i, _ -> i != index }
            rule.hits > 1 -> rules.toMutableList().also { it[index] = effective }
            else -> rules
        }
        return effective to next
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        return rawQuery.split('&').mapNotNull { part ->
            if (part.isEmpty()) return@mapNotNull null
            val i = part.indexOf('=')
            if (i < 0) java.net.URLDecoder.decode(part, "UTF-8") to ""
            else java.net.URLDecoder.decode(part.substring(0, i), "UTF-8") to
                java.net.URLDecoder.decode(part.substring(i + 1), "UTF-8")
        }.toMap()
    }
}
